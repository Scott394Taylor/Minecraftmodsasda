"""Capitals Phase 3: write (or --check) tools/capitalgen/palettes/<folder>.json from MineColonies' style packs.

Usage: python3 -I tools/capitalgen/extract_palettes.py <minecolonies jar, or its blueprints/minecolonies folder> [--check]

The source of record is the pinned MineColonies jar (CurseForge file 9624268, version 1.1.1420); CI runs --check
against the jar Gradle downloaded. The committed files were first written from the same tag's source tree
(ldtteam/minecolonies, tag v1.21.1-1.1.1420, src/main/resources/blueprints/minecolonies). Only block names and counts
are read (palette.py).
"""

import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from palette import extract  # noqa: E402

# The three themes of Q-C4 (docs/capitals/risks-and-questions.md): MineColonies' folder names.
PACKS = ("medievaloak", "nordic", "original")
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "palettes")
SOURCE_NOTE = "MineColonies 1.1.1420 (CurseForge file 9624268; tag v1.21.1-1.1.1420), blueprints/minecolonies/<folder>"


def render(folder, source):
    data = extract(source, folder)
    data = {"source": SOURCE_NOTE, **data}
    return (json.dumps(data, indent=2, ensure_ascii=False, sort_keys=False) + "\n").encode("utf-8")


def main(argv):
    if not argv or argv[0].startswith("-"):
        raise SystemExit(__doc__)
    source = argv[0]
    check = "--check" in argv[1:]
    stale = []
    for folder in PACKS:
        out = render(folder, source)
        path = os.path.join(OUT, folder + ".json")
        if check:
            have = open(path, "rb").read() if os.path.exists(path) else b""
            if have != out:
                stale.append(folder)
                print(f"--- {folder}.json from {source} ---")
                print(out.decode("utf-8"))
        else:
            os.makedirs(OUT, exist_ok=True)
            with open(path, "wb") as fh:
                fh.write(out)
    if check:
        print(f"checked {len(PACKS)} palettes, {len(stale)} differ{': ' + ', '.join(stale) if stale else ''}")
        if stale:
            raise SystemExit(1)


if __name__ == "__main__":
    main(sys.argv[1:])
