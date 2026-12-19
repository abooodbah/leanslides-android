# LeanSlides for Android site

A static page for GitHub Pages: `index.html`, `styles.css`, and the files in
`assets/`. There is no build step, no script, no cookie, and no font or style
from another host. `.github/workflows/pages.yml` checks it on every pull
request that touches it, and deploys this folder to
https://abooodbah.github.io/leanslides-android/ when run by hand, once GitHub
Pages is turned on for the repository.

Since v0.1.0 the page signs people up for the closed test on Google Play and
links the releases page, which has the APK. `validate.mjs` holds
`RELEASED = true` and checks the sign-up order.

## Preview

```sh
python3 -m http.server 8080 --directory site
```

Then open `http://localhost:8080/`.

## Validate

```sh
node site/validate.mjs
```

It checks the page structure, that there is no download before a release
(and the sign-up order after one), the links the page must keep, same-page
and local links, image sizes and alt text, that nothing is loaded from
another host, and the writing rules. It does not replace a look in a browser
at phone and desktop widths.

## Images

`python3 tools/store-graphics/make.py` makes them from `store/`:

- `assets/leanslides-phone-light.png`, `-dark.png` and `-rtl.png` are
  `store/screenshots/light.png`, `dark.png` and `rtl.png` (the Play listing
  screenshots) scaled to 540x960 and reduced to 256 colours.
- `assets/social-preview.png` is `store/feature-graphic.png` (1024x500).
- `assets/leanslides-icon.png` is `store/icon-512.png` scaled to 192x192.
