"""Prints raw screen bands (scripts/on-screen.sh) as small PNGs in base64.

    python3 -I scripts/band-pictures.py FILE...

Each file is 1080 pixels wide, 4 bytes a pixel. CI artifacts cannot be fetched
from everywhere, a log can.
"""

import base64
import pathlib
import struct
import sys
import zlib

WIDTH, STEP = 1080, 3


def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def png(raw, width, step):
    rows = []
    for top in range(0, len(raw) // (width * 4), step):
        line = raw[top * width * 4:(top + 1) * width * 4]
        rows.append(b"\0" + b"".join(line[x * 4:x * 4 + 3] for x in range(0, width, step)))
    header = struct.pack(">IIBBBBB", len(range(0, width, step)), len(rows), 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(b"".join(rows), 9)) + chunk(b"IEND", b"")


for name in sys.argv[1:]:
    path = pathlib.Path(name)
    print(f"BAND {path.name} {base64.b64encode(png(path.read_bytes(), WIDTH, STEP)).decode()}")
