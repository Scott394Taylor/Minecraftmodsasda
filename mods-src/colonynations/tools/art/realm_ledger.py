#!/usr/bin/env python3
"""Draws the Realm Ledger item texture (16x16 RGBA PNG) for Factions spec 09 (docs/ledger/design.md section 5, D-L7).
Original pixel art, written by hand as a character grid, the same method as crown.py and outpost.py: a closed book in
dark red leather with gold corner fittings, a gold emerald-set clasp and cream page edges on the right.

Run from the mod folder:
  python3 -I tools/art/realm_ledger.py src/main/resources/assets/colonynations/textures/item/realm_ledger.png
With --check instead of an output path, exits 1 when the committed texture differs from this grid.
"""
import os
import struct
import sys
import zlib

PALETTE = {
    ".": (0, 0, 0, 0),
    "o": (43, 22, 16, 255),      # outline
    "r": (122, 32, 30, 255),     # leather
    "h": (156, 52, 44, 255),     # leather, light
    "k": (88, 22, 22, 255),      # leather, shade
    "y": (214, 172, 60, 255),    # gold
    "Y": (246, 214, 110, 255),   # gold, light
    "e": (40, 170, 90, 255),     # emerald
    "E": (120, 230, 150, 255),   # emerald, light
    "p": (234, 222, 190, 255),   # page edge
    "q": (196, 182, 148, 255),   # page edge, shade
}

ROWS = [
    "................",
    "..oooooooooooo..",
    ".oyyhhhhhhhhyyo.",
    ".oyhrrrrrrrrrhpo",
    ".ohrrrrrrrrrrrpo",
    ".ohrrrryyyrrrrqo",
    ".ohrrrryEyrrrrpo",
    ".ohrrryeeeyrrrqo",
    ".ohrrryeeeyrrrpo",
    ".ohrrrryeyrrrrqo",
    ".ohrrrrryrrrrrpo",
    ".ohrrrrrrrrrrrqo",
    ".oykrrrrrrrrrkpo",
    ".oyykkkkkkkkyyqo",
    "..oooooooooooooo",
    "................",
]


def png(rows):
    size = len(rows)
    assert size == 16 and all(len(r) == size for r in rows), "texture must be 16x16"
    raw = b"".join(b"\x00" + b"".join(bytes(PALETTE[c]) for c in row) for row in rows)

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


TARGET = os.path.join("src", "main", "resources", "assets", "colonynations", "textures", "item", "realm_ledger.png")

if __name__ == "__main__":
    if sys.argv[1:] == ["--check"]:
        with open(TARGET, "rb") as fh:
            same = fh.read() == png(ROWS)
        print("realm_ledger.png " + ("up to date" if same else "is stale: rerun tools/art/realm_ledger.py"))
        sys.exit(0 if same else 1)
    os.makedirs(os.path.dirname(sys.argv[1]) or ".", exist_ok=True)
    with open(sys.argv[1], "wb") as out:
        out.write(png(ROWS))
