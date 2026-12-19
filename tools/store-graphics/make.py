"""Writes the Google Play icon and feature graphic from the launcher icon.

    python3 tools/store-graphics/make.py
    python3 tools/store-graphics/make.py --screenshots-only

Reads the adaptive launcher icon (res/drawable/ic_launcher_foreground.xml and
the ic_launcher_background color), turns it into SVG, draws it with Chromium
through Playwright, and saves:

- store/icon-512.png: 512 x 512, 32-bit PNG. The launcher background and mark,
  cropped to the middle two thirds (72 of the 108 dp adaptive icon), which is
  what a launcher shows. Play rounds the corners itself.
- store/feature-graphic.png: 1024 x 500, 24-bit PNG. The same icon on a tile,
  centered on the launcher background color with a soft glow of the slide
  mark's blue title bar. No text. Everything that matters is inside the
  middle 70%, because Play may crop 15% from each edge.

It also copies the icon, the feature graphic and the screenshots into
fastlane/metadata/android/en-US/images/, where fastlane looks for them, and
makes the site's images in site/assets/: the icon at 192 x 192, the feature
graphic as the social preview, and each screenshot at 540 x 960 in 256
colours, so a phone loads little.

It also saves the phone screenshots in store/screenshots/ as 24-bit PNG when
they have an alpha channel that is fully opaque, so no pixel changes. Play
does not accept screenshots with alpha. scripts/fetch-screenshots.sh runs it
with --screenshots-only after each capture.

Needs Python with Pillow, and Node with Playwright and its Chromium.
"""

import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ElementTree

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"
STORE = ROOT / "store"
ANDROID = "{http://schemas.android.com/apk/res/android}"

FASTLANE = ROOT / "fastlane/metadata/android/en-US/images"
SITE = ROOT / "site/assets"

# The title bar of the slide in the LeanSlides mark.
BLUE = "#2554D6"


def launcher_background():
    colors = ElementTree.parse(RES / "values/colors.xml").getroot()
    for color in colors.iter("color"):
        if color.get("name") == "ic_launcher_background":
            return color.text.strip()
    raise SystemExit("no ic_launcher_background color")


def svg_of(element):
    """The SVG for one element of an Android vector drawable."""
    if element.tag == "group":
        sx = element.get(ANDROID + "scaleX", "1")
        sy = element.get(ANDROID + "scaleY", "1")
        tx = element.get(ANDROID + "translateX", "0")
        ty = element.get(ANDROID + "translateY", "0")
        px = element.get(ANDROID + "pivotX", "0")
        py = element.get(ANDROID + "pivotY", "0")
        inner = "".join(svg_of(child) for child in element)
        # Android scales about the pivot, then translates.
        return (f'<g transform="translate({tx} {ty}) translate({px} {py}) scale({sx} {sy}) '
                f'translate(-{px} -{py})">{inner}</g>')
    if element.tag == "path":
        attributes = {
            "d": element.get(ANDROID + "pathData"),
            "fill": element.get(ANDROID + "fillColor", "none"),
            "stroke": element.get(ANDROID + "strokeColor"),
            "stroke-width": element.get(ANDROID + "strokeWidth"),
            "stroke-linecap": element.get(ANDROID + "strokeLineCap"),
            "stroke-linejoin": element.get(ANDROID + "strokeLineJoin"),
        }
        text = " ".join(f'{name}="{value}"' for name, value in attributes.items() if value is not None)
        return f"<path {text}/>"
    raise SystemExit(f"unexpected element in the launcher icon: {element.tag}")


def foreground():
    """The mark as SVG and the side of its square viewport."""
    vector = ElementTree.parse(RES / "drawable/ic_launcher_foreground.xml").getroot()
    if vector.get(ANDROID + "width") != "108dp" or vector.get(ANDROID + "height") != "108dp":
        raise SystemExit("the launcher foreground is not a 108 dp adaptive icon")
    side = vector.get(ANDROID + "viewportWidth")
    if side != vector.get(ANDROID + "viewportHeight"):
        raise SystemExit("the launcher foreground viewport is not square")
    return "".join(svg_of(child) for child in vector), float(side)


def shown(side):
    """The viewBox of the middle two thirds, which is what a launcher shows."""
    return f"{side / 6:g} {side / 6:g} {side * 2 / 3:g} {side * 2 / 3:g}"


def icon_svg(size, background, mark, side):
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="{shown(side)}">'
        f'<rect x="0" y="0" width="{side:g}" height="{side:g}" fill="{background}"/>{mark}</svg>'
    )


def feature_svg(background, mark, side):
    tile = 300
    x = (1024 - tile) // 2
    y = (500 - tile) // 2
    radius = round(tile * 0.22)
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="500" viewBox="0 0 1024 500">
  <defs>
    <radialGradient id="glow" cx="512" cy="250" r="420" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="{BLUE}" stop-opacity="0.42"/>
      <stop offset="0.55" stop-color="{BLUE}" stop-opacity="0.10"/>
      <stop offset="1" stop-color="{BLUE}" stop-opacity="0"/>
    </radialGradient>
    <filter id="shadow" x="-30%" y="-30%" width="160%" height="160%">
      <feDropShadow dx="0" dy="14" stdDeviation="22" flood-color="#000000" flood-opacity="0.45"/>
    </filter>
    <clipPath id="tile"><rect x="{x}" y="{y}" width="{tile}" height="{tile}" rx="{radius}"/></clipPath>
  </defs>
  <rect width="1024" height="500" fill="{background}"/>
  <rect width="1024" height="500" fill="url(#glow)"/>
  <rect x="{x}" y="{y}" width="{tile}" height="{tile}" rx="{radius}" fill="{background}" filter="url(#shadow)"/>
  <g clip-path="url(#tile)">
    <svg x="{x}" y="{y}" width="{tile}" height="{tile}" viewBox="{shown(side)}">
      <rect x="0" y="0" width="{side:g}" height="{side:g}" fill="{background}"/>{mark}
    </svg>
  </g>
  <rect x="{x + 0.5}" y="{y + 0.5}" width="{tile - 1}" height="{tile - 1}" rx="{radius}" fill="none"
        stroke="#FFFFFF" stroke-opacity="0.10"/>
</svg>"""


RENDER = r"""
const { chromium } = require('playwright');
(async () => {
  const jobs = JSON.parse(process.argv[1]);
  const browser = await chromium.launch();
  const page = await browser.newPage({ deviceScaleFactor: 1 });
  for (const job of jobs) {
    await page.setViewportSize({ width: job.width, height: job.height });
    await page.setContent('<!doctype html><html><body style="margin:0;background:transparent">' + job.svg + '</body></html>');
    await page.screenshot({ path: job.out, omitBackground: true, clip: { x: 0, y: 0, width: job.width, height: job.height } });
  }
  await browser.close();
})().catch((error) => { console.error(error); process.exit(1); });
"""


def render(jobs):
    subprocess.run(["node", "-e", RENDER, json.dumps(jobs)], check=True)


def opaque_screenshots():
    for shot in sorted((STORE / "screenshots").glob("*.png")):
        image = Image.open(shot)
        if image.mode != "RGBA":
            continue
        if image.getchannel("A").getextrema() != (255, 255):
            raise SystemExit(f"{shot} has transparent pixels; it needs a new capture, not a conversion")
        # Every pixel is fully opaque, so dropping the alpha channel keeps the
        # colors exactly.
        image.convert("RGB").save(shot, optimize=True)
        print(f"{shot.relative_to(ROOT)}: saved as 24-bit PNG, pixels unchanged")


def copy_to_fastlane():
    pairs = [("icon-512.png", "icon.png"), ("feature-graphic.png", "featureGraphic.png")]
    pairs += [(f"screenshots/{name}.png", f"phoneScreenshots/{index}.png")
              for index, name in enumerate(("light", "dark", "rtl"), start=1)]
    for source, target in pairs:
        if (STORE / source).is_file():
            (FASTLANE / target).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(STORE / source, FASTLANE / target)
            print(f"{(FASTLANE / target).relative_to(ROOT)}: copied from store/{source}")


def site_assets():
    SITE.mkdir(parents=True, exist_ok=True)
    if (STORE / "icon-512.png").is_file():
        Image.open(STORE / "icon-512.png").resize((192, 192), Image.LANCZOS).save(SITE / "leanslides-icon.png", optimize=True)
    if (STORE / "feature-graphic.png").is_file():
        shutil.copyfile(STORE / "feature-graphic.png", SITE / "social-preview.png")
    for name in ("light", "dark", "rtl"):
        shot = STORE / "screenshots" / f"{name}.png"
        if shot.is_file():
            small = Image.open(shot).convert("RGB").resize((540, 960), Image.LANCZOS)
            small.quantize(colors=256, dither=Image.Dither.NONE).save(SITE / f"leanslides-phone-{name}.png", optimize=True)
    for path in sorted(SITE.glob("*.png")):
        print(f"{path.relative_to(ROOT)}: {path.stat().st_size:,} bytes")


def main():
    if "--screenshots-only" in sys.argv[1:]:
        opaque_screenshots()
        copy_to_fastlane()
        site_assets()
        return
    background = launcher_background()
    if not re.fullmatch(r"#[0-9A-Fa-f]{6}", background):
        raise SystemExit(f"unexpected launcher background {background}")
    mark, side = foreground()
    with tempfile.TemporaryDirectory() as work:
        icon = pathlib.Path(work) / "icon.png"
        feature = pathlib.Path(work) / "feature.png"
        render([
            {"svg": icon_svg(512, background, mark, side), "width": 512, "height": 512, "out": str(icon)},
            {"svg": feature_svg(background, mark, side), "width": 1024, "height": 500, "out": str(feature)},
        ])
        Image.open(icon).convert("RGBA").save(STORE / "icon-512.png", optimize=True)
        Image.open(feature).convert("RGB").save(STORE / "feature-graphic.png", optimize=True)
    for name in ("icon-512.png", "feature-graphic.png"):
        path = STORE / name
        image = Image.open(path)
        print(f"{path.relative_to(ROOT)}: {image.size[0]} x {image.size[1]} {image.mode}, {path.stat().st_size:,} bytes")
    opaque_screenshots()
    copy_to_fastlane()
    site_assets()


if __name__ == "__main__":
    main()
