#!/usr/bin/env python3
"""Draws the capital crown glyph (8x8 RGBA PNG) for the font colonynations:icons (spec 08, capitals design 9.1).
Original pixel art, written by hand as a character grid; same method as Colony Relations' tools/art/wedding_ring.py.

The font (assets/colonynations/font/icons.json) maps U+E000 to this texture with a bitmap provider (height 8, ascent 7).
The last column stays empty: Minecraft sizes a bitmap glyph by its right-most column that has any alpha.

Run from this folder:  python3 -I crown.py ../../src/main/resources/assets/colonynations/textures/font/crown.png
"""
import struct
import sys
import zlib

PALETTE = {
    ".": (0, 0, 0, 0),
    "l": (255, 226, 110, 255),   # gold, light
    "g": (232, 176, 40, 255),    # gold
    "d": (150, 98, 16, 255),     # gold, shade
    "r": (200, 40, 50, 255),     # ruby
}

ROWS = [
    "l..l..l.",
    "g..g..g.",
    "gg.g.gg.",
    "ggggggg.",
    "grgrgrg.",
    "ggggggg.",
    "ddddddd.",
    "........",
]


def png(rows):
    size = len(rows)
    assert size == 8 and all(len(r) == size for r in rows), "glyph must be 8x8"
    raw = b"".join(b"\x00" + b"".join(bytes(PALETTE[c]) for c in row) for row in rows)

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


if __name__ == "__main__":
    with open(sys.argv[1], "wb") as out:
        out.write(png(ROWS))
