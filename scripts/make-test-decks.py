"""Writes the Android app's own test decks, next to the desktop's fixtures:

  features/long-300-slides.pptx  300 slides with a title, four bullets and
                                 speaker notes: the big file for measurements
  features/objects.pptx          what the desktop draws as a labelled box: a
                                 chart without a stored picture, SmartArt
                                 without a stored drawing, a video, a sound,
                                 an embedded object, an EMF picture; also a
                                 slide hidden in the show and links
  features/arabic.pptx           right-to-left Arabic text with notes
  features/numbers.pptx          values the core turns into fractions:
                                 rotation, gradient angles and stops,
                                 transparency, colour changes, autofit,
                                 custom shapes, line spacing, half-point
                                 sizes, table widths. The golden check needs
                                 them to see a change in rounding.
  kinds/                         the six PowerPoint kinds, a legacy .ppt, an
                                 encrypted file, a Word file, plain text and
                                 a deck with no slides
  damaged/                       files the core must refuse with its plain
                                 message, never a crash

Every deck is built from the desktop's own generator
(fixtures/desktop/tests/hosts/fixtures/make-host-fixtures.py, v0.2.0), so it
has the same theme, master and layout as smoke.pptx.

Run with `python3 -I scripts/make-test-decks.py OUTPUT_FOLDER`. The output is
byte-for-byte the same on every run (fixed timestamps, fixed order)."""

import importlib.util
import io
import struct
import sys
import zipfile
from pathlib import Path

sys.dont_write_bytecode = True

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location(
    "host_fixtures", ROOT / "fixtures" / "desktop" / "tests" / "hosts" / "fixtures" / "make-host-fixtures.py")
fx = importlib.util.module_from_spec(spec)
spec.loader.exec_module(fx)

MAIN = "application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"
KINDS = {
    "pptx": MAIN,
    "ppsx": "application/vnd.openxmlformats-officedocument.presentationml.slideshow.main+xml",
    "potx": "application/vnd.openxmlformats-officedocument.presentationml.template.main+xml",
    "pptm": "application/vnd.ms-powerpoint.presentation.macroEnabled.main+xml",
    "ppsm": "application/vnd.ms-powerpoint.slideshow.macroEnabled.main+xml",
    "potm": "application/vnd.ms-powerpoint.template.macroEnabled.main+xml",
}
TYPES = "application/vnd.openxmlformats-officedocument."
EMU = 12700


def zip_bytes(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data, compress in entries:
            info = zipfile.ZipInfo(name, fx.STAMP)
            info.compress_type = zipfile.ZIP_DEFLATED if compress else zipfile.ZIP_STORED
            archive.writestr(info, data.encode("utf-8") if isinstance(data, str) else data)
    return buffer.getvalue()


def deck(slides, main_type=MAIN, title="", extra_types="", extra_entries=(), presentation_extra=""):
    """A package with the desktop generator's theme, master and layout.

    slides: list of dicts with "xml", optional "rels" (extra relationship
    tuples from rId2), "notes" (text) and "show" (False hides the slide)."""
    overrides = (
        f'<Override PartName="/ppt/presentation.xml" ContentType="{main_type}"/>'
        f'<Override PartName="/ppt/theme/theme1.xml" ContentType="{TYPES}theme+xml"/>'
        f'<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="{TYPES}'
        'presentationml.slideMaster+xml"/>'
        f'<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="{TYPES}'
        'presentationml.slideLayout+xml"/>'
        '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.'
        'core-properties+xml"/>' + extra_types)
    for index, item in enumerate(slides, 1):
        overrides += (f'<Override PartName="/ppt/slides/slide{index}.xml" ContentType="{TYPES}'
                      'presentationml.slide+xml"/>')
        if item.get("notes"):
            overrides += (f'<Override PartName="/ppt/notesSlides/notesSlide{index}.xml" ContentType="{TYPES}'
                          'presentationml.notesSlide+xml"/>')
    entries = [
        ("[Content_Types].xml",
         fx.HEAD + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
         '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
         '<Default Extension="xml" ContentType="application/xml"/>'
         '<Default Extension="png" ContentType="image/png"/>'
         '<Default Extension="emf" ContentType="image/x-emf"/>'
         '<Default Extension="mp4" ContentType="video/mp4"/>'
         '<Default Extension="m4a" ContentType="audio/mp4"/>'
         '<Default Extension="bin" ContentType="application/vnd.openxmlformats-officedocument.oleObject"/>'
         + overrides + "</Types>", True),
        ("_rels/.rels", fx.rels([("rId1", "officeDocument", "ppt/presentation.xml"),
                                 ("rId2", "metadata/core-properties", "docProps/core.xml")]), True),
        ("docProps/core.xml",
         fx.HEAD + '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/'
         f'core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>{title}</dc:title>'
         '<dc:creator>LeanSlides tests</dc:creator></cp:coreProperties>', True),
        ("ppt/presentation.xml",
         fx.part("presentation",
                 '<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>' +
                 ("<p:sldIdLst>" + "".join(f'<p:sldId id="{256 + i}" r:id="rId{i + 2}"/>'
                                           for i in range(len(slides))) + "</p:sldIdLst>" if slides else "") +
                 '<p:sldSz cx="12192000" cy="6858000"/><p:notesSz cx="6858000" cy="9144000"/>' +
                 presentation_extra +
                 '<p:defaultTextStyle><a:lvl1pPr><a:defRPr sz="1800"><a:solidFill><a:schemeClr val="tx1"/>'
                 '</a:solidFill><a:latin typeface="+mn-lt"/></a:defRPr></a:lvl1pPr></p:defaultTextStyle>'),
         True),
        ("ppt/_rels/presentation.xml.rels",
         fx.rels([("rId1", "slideMaster", "slideMasters/slideMaster1.xml")] +
                 [(f"rId{i + 2}", "slide", f"slides/slide{i + 1}.xml") for i in range(len(slides))] +
                 [(f"rId{len(slides) + 2}", "theme", "theme/theme1.xml")]), True),
        ("ppt/theme/theme1.xml", fx.theme(), True),
        ("ppt/slideMasters/slideMaster1.xml", fx.master(), True),
        ("ppt/slideMasters/_rels/slideMaster1.xml.rels",
         fx.rels([("rId1", "slideLayout", "../slideLayouts/slideLayout1.xml"),
                  ("rId2", "theme", "../theme/theme1.xml")]), True),
        ("ppt/slideLayouts/slideLayout1.xml", fx.layout(), True),
        ("ppt/slideLayouts/_rels/slideLayout1.xml.rels",
         fx.rels([("rId1", "slideMaster", "../slideMasters/slideMaster1.xml")]), True),
    ]
    for index, item in enumerate(slides, 1):
        xml = item["xml"]
        if item.get("show") is False:
            xml = xml.replace("<p:sld" + fx.NS + ">", "<p:sld" + fx.NS + ' show="0">', 1)
        items = [("rId1", "slideLayout", "../slideLayouts/slideLayout1.xml")] + list(item.get("rels", []))
        if item.get("notes"):
            items.append((f"rId{len(items) + 10}", "notesSlide", f"../notesSlides/notesSlide{index}.xml"))
        entries.append((f"ppt/slides/slide{index}.xml", xml, True))
        entries.append((f"ppt/slides/_rels/slide{index}.xml.rels", fx.rels(items), True))
        if item.get("notes"):
            entries.append((f"ppt/notesSlides/notesSlide{index}.xml", fx.notes(item["notes"]), True))
    entries.extend(extra_entries)
    return zip_bytes(entries)


def title_and_body(title, paragraphs):
    return fx.slide(fx.sp(2, '<p:ph type="title"/>', "", fx.para(title)) +
                    fx.sp(3, '<p:ph idx="1"/>', "", "".join(paragraphs)))


def frame(shape_id, name, uri, inner, box):
    x, y, w, h = box
    return (f'<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id="{shape_id}" name="{name}"/>'
            '<p:cNvGraphicFramePr/><p:nvPr/></p:nvGraphicFramePr>'
            f'<p:xfrm><a:off x="{x}" y="{y}"/><a:ext cx="{w}" cy="{h}"/></p:xfrm>'
            f'<a:graphic><a:graphicData uri="{uri}">{inner}</a:graphicData></a:graphic></p:graphicFrame>')


def picture(shape_id, name, rel, box, nv_pr=""):
    return (f'<p:pic><p:nvPicPr><p:cNvPr id="{shape_id}" name="{name}"/><p:cNvPicPr/><p:nvPr>{nv_pr}</p:nvPr>'
            f'</p:nvPicPr><p:blipFill><a:blip r:embed="{rel}"/><a:stretch><a:fillRect/></a:stretch>'
            f'</p:blipFill><p:spPr>{fx.xfrm(*box)}<a:prstGeom prst="rect"><a:avLst/></a:prstGeom>'
            '</p:spPr></p:pic>')


def long_deck(count):
    slides = []
    for number in range(1, count + 1):
        slides.append({
            "xml": title_and_body(f"Slide {number} of {count}",
                                  [fx.para(f"Point {point} of slide {number}") for point in range(1, 5)]),
            "notes": f"Speaker notes for slide {number}.",
        })
    return deck(slides, title=f"{count} slides")


def objects_deck():
    left = (838200, 1825625, 4800600, 3600000)
    right = (6553200, 1825625, 4800600, 3600000)
    chart = frame(10, "Chart 10", "http://schemas.openxmlformats.org/drawingml/2006/chart",
                  '<c:chart xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" r:id="rId2"/>', left)
    smartart = frame(11, "Diagram 11", "http://schemas.openxmlformats.org/drawingml/2006/diagram",
                     '<dgm:relIds xmlns:dgm="http://schemas.openxmlformats.org/drawingml/2006/diagram" '
                     'r:dm="rId3" r:lo="rId4" r:qs="rId5" r:cs="rId6"/>', right)
    video = picture(12, "Video 12", "rId2", left, '<a:videoFile r:link="rId3"/>')
    audio = picture(13, "Sound 13", "rId2", right, '<a:audioFile r:link="rId4"/>')
    ole = frame(14, "Object 14", "http://schemas.openxmlformats.org/presentationml/2006/ole",
                '<p:oleObj progId="Package" r:id="rId2"><p:embed/></p:oleObj>', left)
    emf = picture(15, "Picture 15", "rId3", right)
    blue = fx.png(32, 18, (37, 84, 214))
    slides = [
        {"xml": fx.slide(fx.sp(2, '<p:ph type="title"/>', "", fx.para("A chart and SmartArt")) + chart + smartart),
         "rels": [("rId2", "chart", "../charts/chart1.xml"),
                  ("rId3", "diagramData", "../diagrams/data1.xml"),
                  ("rId4", "diagramLayout", "../diagrams/layout1.xml"),
                  ("rId5", "diagramQuickStyle", "../diagrams/quickStyle1.xml"),
                  ("rId6", "diagramColors", "../diagrams/colors1.xml")],
         "notes": "Neither has a stored picture, so both are labelled boxes."},
        {"xml": fx.slide(fx.sp(2, '<p:ph type="title"/>', "", fx.para("A video and a sound")) + video + audio),
         "rels": [("rId2", "image", "../media/poster.png"),
                  ("rId3", "video", "../media/clip.mp4"),
                  ("rId4", "audio", "../media/sound.m4a")],
         "notes": "Media is never played."},
        {"xml": fx.slide(fx.sp(2, '<p:ph type="title"/>', "", fx.para("An object and an EMF picture")) + ole + emf),
         "rels": [("rId2", "oleObject", "../embeddings/object1.bin"),
                  ("rId3", "image", "../media/drawing.emf")]},
        {"xml": title_and_body("Hidden in the show", [fx.para("Present passes over this slide.")]),
         "show": False, "notes": "This slide is hidden."},
        {"xml": fx.slide(
            fx.sp(2, '<p:ph type="title"/>', "", fx.para("Links")) +
            fx.sp(3, '<p:ph idx="1"/>', "",
                  '<a:p><a:r><a:rPr lang="en-US"><a:hlinkClick r:id="rId2"/></a:rPr><a:t>A web page</a:t></a:r></a:p>'
                  '<a:p><a:r><a:rPr lang="en-US"><a:hlinkClick r:id="rId3"/></a:rPr><a:t>A mail address</a:t></a:r></a:p>'
                  '<a:p><a:r><a:rPr lang="en-US"><a:hlinkClick r:id="rId4"/></a:rPr><a:t>A script link</a:t></a:r></a:p>')),
         "rels": [("rId2", "hyperlink", "https://example.com/slides", "External"),
                  ("rId3", "hyperlink", "mailto:someone@example.com?subject=Slides&amp;attach=x", "External"),
                  ("rId4", "hyperlink", "javascript:alert(1)", "External")]},
    ]
    emf_bytes = struct.pack("<II", 1, 88) + bytes(80)  # an EMR_HEADER record and nothing else
    extra = (f'<Override PartName="/ppt/charts/chart1.xml" ContentType="{TYPES}drawingml.chart+xml"/>'
             f'<Override PartName="/ppt/diagrams/data1.xml" ContentType="{TYPES}drawingml.diagramData+xml"/>')
    entries = [
        ("ppt/charts/chart1.xml",
         fx.HEAD + '<c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart"/>', True),
        ("ppt/diagrams/data1.xml",
         fx.HEAD + '<dgm:dataModel xmlns:dgm="http://schemas.openxmlformats.org/drawingml/2006/diagram"/>', True),
        ("ppt/media/poster.png", blue, False),
        ("ppt/media/clip.mp4", b"\x00\x00\x00\x18ftypmp42", False),
        ("ppt/media/sound.m4a", b"\x00\x00\x00\x18ftypM4A ", False),
        ("ppt/embeddings/object1.bin", b"not run", False),
        ("ppt/media/drawing.emf", emf_bytes, False),
    ]
    return deck(slides, title="Objects LeanSlides does not draw", extra_types=extra, extra_entries=entries)


def arabic_deck():
    def rtl(text, level=0):
        lvl = f' lvl="{level}"' if level else ""
        return f'<a:p><a:pPr rtl="1" algn="r"{lvl}/><a:r><a:rPr lang="ar-SA"/><a:t>{text}</a:t></a:r></a:p>'

    slides = [
        {"xml": fx.slide(fx.sp(2, '<p:ph type="title"/>', "", rtl("خطة حديقة الحي")) +
                         fx.sp(3, '<p:ph idx="1"/>', "", rtl("اجتماع الجيران، الربيع"))),
         "notes": "ملاحظات المتحدث للشريحة الأولى."},
        {"xml": fx.slide(fx.sp(2, '<p:ph type="title"/>', "", rtl("ما نزرعه")) +
                         fx.sp(3, '<p:ph idx="1"/>', "", rtl("الطماطم والفلفل") + rtl("النعناع والريحان", 1) +
                               rtl("أشجار الليمون"))),
         "notes": "نبدأ بالأحواض القريبة من الماء."},
    ]
    return deck(slides, title="خطة حديقة الحي")


def numbers_deck():
    def shape(shape_id, sp_pr, text="", body_pr="<a:bodyPr/>"):
        tx = f"<p:txBody>{body_pr}<a:lstStyle/>{text}</p:txBody>" if text else ""
        return (f'<p:sp><p:nvSpPr><p:cNvPr id="{shape_id}" name="Shape {shape_id}"/><p:cNvSpPr/><p:nvPr/>'
                f"</p:nvSpPr><p:spPr>{sp_pr}</p:spPr>{tx}</p:sp>")

    def box(x, y, w, h, rot=0):
        turn = f' rot="{rot}"' if rot else ""
        return f'<a:xfrm{turn}><a:off x="{x}" y="{y}"/><a:ext cx="{w}" cy="{h}"/></a:xfrm>'

    rect = '<a:prstGeom prst="rect"><a:avLst/></a:prstGeom>'
    gradient = ('<a:gradFill rotWithShape="1"><a:gsLst>'
                '<a:gs pos="0"><a:srgbClr val="1F4E79"><a:alpha val="33333"/></a:srgbClr></a:gs>'
                '<a:gs pos="33333"><a:schemeClr val="accent1"><a:lumMod val="66667"/><a:lumOff val="12345"/>'
                '</a:schemeClr></a:gs>'
                '<a:gs pos="100000"><a:srgbClr val="F4B183"><a:shade val="47123"/><a:satMod val="123457"/>'
                '</a:srgbClr></a:gs></a:gsLst><a:lin ang="2700001" scaled="0"/></a:gradFill>')
    tinted = ('<a:solidFill><a:schemeClr val="accent2"><a:tint val="61234"/><a:alpha val="71111"/>'
              '</a:schemeClr></a:solidFill><a:ln w="12701"><a:solidFill><a:srgbClr val="7030A0">'
              '<a:alpha val="45678"/></a:srgbClr></a:solidFill></a:ln>')
    custom = ('<a:custGeom><a:avLst/><a:gdLst><a:gd name="third" fmla="*/ w 1 3"/>'
              '<a:gd name="seventh" fmla="*/ h 1 7"/></a:gdLst><a:pathLst><a:path w="333" h="777">'
              '<a:moveTo><a:pt x="0" y="0"/></a:moveTo><a:lnTo><a:pt x="111" y="259"/></a:lnTo>'
              '<a:cubicBezTo><a:pt x="150" y="300"/><a:pt x="222" y="333"/><a:pt x="333" y="777"/></a:cubicBezTo>'
              '<a:close/></a:path></a:pathLst></a:custGeom>')
    fitted = ('<a:p><a:pPr><a:lnSpc><a:spcPct val="115000"/></a:lnSpc><a:spcBef><a:spcPts val="450"/>'
              '</a:spcBef></a:pPr><a:r><a:rPr lang="en-US" sz="1050" spc="-15"><a:solidFill><a:srgbClr val="2E75B6">'
              '<a:lumMod val="75000"/></a:srgbClr></a:solidFill></a:rPr><a:t>Ten and a half points, 115% lines'
              '</a:t></a:r></a:p>'
              '<a:p><a:r><a:rPr lang="en-US" sz="2350"/><a:t>Shrunk to fit</a:t></a:r></a:p>')
    table = ('<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id="9" name="Table 9"/><p:cNvGraphicFramePr/><p:nvPr/>'
             '</p:nvGraphicFramePr><p:xfrm><a:off x="838200" y="4000000"/><a:ext cx="7000001" cy="1111111"/>'
             '</p:xfrm><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table">'
             '<a:tbl><a:tblPr firstRow="1"/><a:tblGrid><a:gridCol w="2333334"/><a:gridCol w="2333333"/>'
             '<a:gridCol w="2333334"/></a:tblGrid>' +
             "".join('<a:tr h="370370">' + "".join(
                 f'<a:tc><a:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="en-US" sz="1150"/>'
                 f'<a:t>Cell {row}.{column}</a:t></a:r></a:p></a:txBody><a:tcPr marL="45721" marR="45719">'
                 f'<a:solidFill><a:schemeClr val="accent{column + 1}"><a:lumMod val="{20000 + row * 13333}"/>'
                 f'<a:lumOff val="{80000 - row * 13333}"/></a:schemeClr></a:solidFill></a:tcPr></a:tc>'
                 for column in range(3)) + "</a:tr>" for row in range(3)) +
             '</a:tbl></a:graphicData></a:graphic></p:graphicFrame>')
    first = fx.slide(
        shape(2, box(838200, 365125, 3333333, 1111111, rot=1234567) + rect + gradient, fx.para("Turned")) +
        shape(3, box(4500001, 365125, 2222222, 1777777, rot=-2345678) + rect + tinted) +
        shape(4, box(7100000, 365125, 3000000, 2000000) + custom +
              '<a:solidFill><a:srgbClr val="70AD47"><a:hueOff val="1234567"/><a:satOff val="-23456"/>'
              '</a:srgbClr></a:solidFill>') +
        shape(5, box(838200, 2200000, 5000000, 1500000) + rect, fitted,
              '<a:bodyPr lIns="91441" tIns="45719" rIns="91439" bIns="45721" rot="-5400000">'
              '<a:normAutofit fontScale="92500" lnSpcReduction="10000"/></a:bodyPr>') +
        table)
    second = fx.slide(
        "".join(shape(10 + index, box(400000 + index * 1111111, 1000000 + index * 333333, 1000001, 777777,
                                      rot=index * 1388889) + rect +
                      f'<a:solidFill><a:schemeClr val="accent{index % 6 + 1}"><a:alpha val="{100000 - index * 7777}"/>'
                      f'</a:schemeClr></a:solidFill>')
                for index in range(9)))
    return deck([{"xml": first}, {"xml": second}], title="Numbers")


def word_package():
    return zip_bytes([
        ("[Content_Types].xml",
         fx.HEAD + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
         '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
         '<Default Extension="xml" ContentType="application/xml"/>'
         f'<Override PartName="/word/document.xml" ContentType="{TYPES}wordprocessingml.document.main+xml"/>'
         '</Types>', True),
        ("_rels/.rels", fx.rels([("rId1", "officeDocument", "word/document.xml")]), True),
        ("word/document.xml",
         fx.HEAD + '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
         '<w:body><w:p><w:r><w:t>A Word document named like a presentation.</w:t></w:r></w:p></w:body>'
         '</w:document>', True),
    ])


def compound_file(stream_names):
    """A minimal OLE compound file: header, one FAT sector, one directory
    sector with the root entry and empty streams of the given names."""
    free, end, fat_sector = 0xFFFFFFFF, 0xFFFFFFFE, 0xFFFFFFFD
    header = bytearray(512)
    header[0:8] = bytes([0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1])
    struct.pack_into("<HHHHH", header, 24, 0x3E, 3, 0xFFFE, 9, 6)
    struct.pack_into("<I", header, 44, 1)          # FAT sectors
    struct.pack_into("<I", header, 48, 1)          # first directory sector
    struct.pack_into("<I", header, 56, 4096)       # mini stream cutoff
    struct.pack_into("<IIII", header, 60, end, 0, end, 0)
    struct.pack_into("<I", header, 76, 0)          # DIFAT[0]: sector 0 holds the FAT
    for index in range(1, 109):
        struct.pack_into("<I", header, 76 + index * 4, free)
    fat = bytearray(b"\xff" * 512)
    struct.pack_into("<II", fat, 0, fat_sector, end)
    directory = bytearray(512)

    def entry(slot, name, kind, child=free, right=free):
        base = slot * 128
        encoded = name.encode("utf-16-le") + b"\x00\x00"
        directory[base:base + len(encoded)] = encoded
        struct.pack_into("<HBB", directory, base + 64, len(encoded), kind, 1)
        struct.pack_into("<III", directory, base + 68, free, right, child)
        struct.pack_into("<I", directory, base + 116, end)

    entry(0, "Root Entry", 5, child=1 if stream_names else free)
    for slot, name in enumerate(stream_names[:3], 1):
        entry(slot, name, 2, right=slot + 1 if slot < len(stream_names) else free)
    return bytes(header + fat + directory)


def raw_zip(entries, flags=None, method=None):
    """A ZIP built by hand: (name, data) entries, stored, with optional
    general-purpose flags or a compression method per entry."""
    import zlib
    local, central, offset = b"", b"", 0
    for index, (name, data) in enumerate(entries):
        encoded = name.encode("utf-8")
        crc = zlib.crc32(data) & 0xFFFFFFFF
        flag = (flags or {}).get(index, 0)
        kind = (method or {}).get(index, 0)
        header = struct.pack("<IHHHHHIIIHH", 0x04034B50, 20, flag, kind, 0, 0x21, crc, len(data), len(data),
                             len(encoded), 0)
        local_entry = header + encoded + data
        central += struct.pack("<IHHHHHHIIIHHHHHII", 0x02014B50, 20, 20, flag, kind, 0, 0x21, crc, len(data),
                               len(data), len(encoded), 0, 0, 0, 0, 0, offset) + encoded
        local += local_entry
        offset += len(local_entry)
    end = struct.pack("<IHHHHIIH", 0x06054B50, 0, 0, len(entries), len(entries), len(central), offset, 0)
    return local + central + end


def kinds():
    files = {}
    files["kinds/legacy.ppt"] = compound_file(["PowerPoint Document", "Current User"])
    files["kinds/encrypted.pptx"] = compound_file(["EncryptionInfo", "EncryptedPackage"])
    files["kinds/word-named.pptx"] = word_package()
    files["kinds/text-named.pptx"] = b"This is plain text with a presentation's name.\n"
    files["kinds/no-slides.pptx"] = deck([], title="No slides")
    return files


def damaged(smoke_bytes):
    files = {}
    files["damaged/truncated.pptx"] = smoke_bytes[: len(smoke_bytes) // 2]
    files["damaged/empty.pptx"] = b""
    broken = bytearray(smoke_bytes)
    end = broken.rfind(b"PK\x05\x06")
    struct.pack_into("<I", broken, end + 16, len(smoke_bytes) + 1000)  # central directory past the end
    files["damaged/corrupt-directory.pptx"] = bytes(broken)
    with zipfile.ZipFile(io.BytesIO(smoke_bytes)) as source:
        parts = [(info.filename, source.read(info.filename)) for info in source.infolist()]

    def replaced(name, data):
        return zip_bytes([(n, data if n == name else d, True) for n, d in parts])

    files["damaged/zip-bomb.pptx"] = zip_bytes(
        [(n, d, True) for n, d in parts if n != "ppt/presentation.xml"] +
        [("ppt/presentation.xml", fx.part("presentation", " " * (8 * 1024 * 1024)), True)])
    files["damaged/unsafe-name.pptx"] = raw_zip(parts + [("../outside.xml", b"<a/>")])
    files["damaged/duplicate-entry.pptx"] = raw_zip(parts + [p for p in parts if p[0] == "ppt/presentation.xml"])
    files["damaged/encrypted-entry.pptx"] = raw_zip(parts, flags={2: 1})
    files["damaged/unknown-method.pptx"] = raw_zip(parts, method={2: 99})
    presentation = dict(parts)["ppt/presentation.xml"].decode("utf-8")
    files["damaged/doctype.pptx"] = replaced(
        "ppt/presentation.xml",
        presentation.replace(fx.HEAD, fx.HEAD + '<!DOCTYPE p [<!ENTITY a "aaaaaaaaaa">'
                             '<!ENTITY b "&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;">]>', 1))
    files["damaged/malformed-xml.pptx"] = replaced("ppt/presentation.xml", presentation[:-40])
    slide = dict(parts)["ppt/slides/slide1.xml"].decode("utf-8")
    deep = "<a:p>" * 400 + "</a:p>" * 400
    files["damaged/deep-slide.pptx"] = replaced(
        "ppt/slides/slide1.xml", slide.replace("</p:spTree>", deep + "</p:spTree>", 1))
    files["damaged/missing-slide.pptx"] = zip_bytes(
        [(n, d, True) for n, d in parts if n != "ppt/slides/slide2.xml"])
    files["damaged/not-a-zip.pptx"] = b"PK\x03\x04" + bytes(range(256)) * 4
    return files


def smoke_slides_with_notes():
    slides = fx.smoke_slides()
    return [
        {"xml": slides[0]},
        {"xml": slides[1], "rels": [("rId3", "image", "../media/image1.png"),
                                    ("rId4", "hyperlink", "https://example.com/", "External")],
         "notes": "Mention that the picture is a plain PNG served from memory."},
        {"xml": slides[2]},
    ]


def main(folder):
    smoke = smoke_slides_with_notes()
    picture = [("ppt/media/image1.png", fx.png(64, 64, (68, 114, 196)), False)]
    files = {
        "features/long-300-slides.pptx": long_deck(300),
        "features/objects.pptx": objects_deck(),
        "features/arabic.pptx": arabic_deck(),
        "features/numbers.pptx": numbers_deck(),
    }
    for name, data in kinds().items():
        files[name] = data
    smoke_bytes = deck(smoke, title="LeanSlides smoke test", extra_entries=picture)
    files["kinds/deck.pptx"] = smoke_bytes
    for extension in ("ppsx", "potx", "pptm", "ppsm", "potm"):
        name = f"kinds/deck.{extension}"
        extra_types, entries = "", list(picture)
        if extension.endswith("m"):
            extra_types = ('<Override PartName="/ppt/vbaProject.bin" '
                           'ContentType="application/vnd.ms-office.vbaProject"/>')
            entries.append(("ppt/vbaProject.bin", compound_file(["VBA", "PROJECT"]), False))
        files[name] = deck(smoke, main_type=KINDS[extension], title=f"A .{extension} file",
                           extra_types=extra_types, extra_entries=entries)
    for name, data in damaged(smoke_bytes).items():
        files[name] = data
    for name, data in sorted(files.items()):
        path = folder / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: make-test-decks.py OUTPUT_FOLDER")
    main(Path(sys.argv[1]).resolve())
