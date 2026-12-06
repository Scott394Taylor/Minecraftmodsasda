#!/usr/bin/env python3
"""Draws the Wedding Ring item texture (16x16 RGBA PNG). Original pixel art, written by hand as a character grid.

Run from this folder:  python3 -I wedding_ring.py ../../src/main/resources/assets/colonyrelations/textures/item/wedding_ring.png
"""
import struct
import sys
import zlib

PALETTE = {
    ".": (0, 0, 0, 0),
    "o": (92, 58, 12, 255),      # outline
    "d": (176, 116, 20, 255),    # gold, shade
    "g": (232, 176, 40, 255),    # gold
    "l": (255, 226, 110, 255),   # gold, light
    "w": (255, 250, 214, 255),   # highlight
    "k": (20, 70, 52, 255),      # gem outline
    "e": (38, 176, 120, 255),    # emerald
    "t": (150, 240, 196, 255),   # emerald, light
}

ROWS = [
    "................",
    "......kkkk......",
    ".....kteeek.....",
    ".....keeeek.....",
    "....ookeekoo....",
    "...olllkkgggo...",
    "..olwlo..oggdo..",
    "..olgo....ogdo..",
    ".olgo......ogdo.",
    ".olgo......ogdo.",
    ".olgo......ogdo.",
    "..ogdo....odgo..",
    "..ogddo..oddgo..",
    "...ogdddddddo...",
    "....oodddoo.....",
    "......ooo.......",
]


def png(rows):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), "texture must be 16x16"
    raw = b"".join(b"\x00" + b"".join(bytes(PALETTE[c]) for c in row) for row in rows)

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


if __name__ == "__main__":
    with open(sys.argv[1], "wb") as out:
        out.write(png(ROWS))
