#!/usr/bin/env python3
"""Draws the walled-outpost glyph (8x8 RGBA PNG) for the font colonynations:icons (spec 05, outposts design 13: "a
walled-outpost icon; the icon must be an original texture"). Original pixel art, written by hand as a character grid,
the same method as crown.py: a crenellated stone wall with a dark gate and a small flag on the tower.

The font (assets/colonynations/font/icons.json) maps U+E001 to this texture with a bitmap provider (height 8, ascent 7).
The last column stays empty: Minecraft sizes a bitmap glyph by its right-most column that has any alpha.

Run from this folder:  python3 -I outpost.py ../../src/main/resources/assets/colonynations/textures/font/outpost.png
"""
import struct
import sys
import zlib

PALETTE = {
    ".": (0, 0, 0, 0),
    "f": (200, 40, 50, 255),     # flag
    "p": (120, 84, 52, 255),     # flag pole
    "l": (196, 196, 188, 255),   # stone, light
    "s": (150, 150, 144, 255),   # stone
    "d": (96, 96, 92, 255),      # stone, shade
    "g": (48, 34, 22, 255),      # gate
}

ROWS = [
    "...ff...",
    "...p....",
    "l.lsl.l.",
    "sssssss.",
    "slssssl.",
    "ssgggss.",
    "ddgggdd.",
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
