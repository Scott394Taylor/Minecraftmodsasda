"""Capitals Phase 3: write (or --check) tools/capitalgen/palettes/<folder>.json from MineColonies' style packs.

Usage: python3 -I tools/capitalgen/extract_palettes.py <minecolonies jar, or its blueprints/minecolonies folder> [--check]

Also writes palettes/attested.json: every block name (minecraft and minecolonies namespaces) used in any of the jar's
style packs, with its property names; the generator writes only those blocks (blocks.py).

The source of record is the pinned MineColonies jar (CurseForge file 9624268, version 1.1.1420); CI runs --check
against the jar Gradle downloaded. The committed files were first written from the same tag's source tree
(ldtteam/minecolonies, tag v1.21.1-1.1.1420, src/main/resources/blueprints/minecolonies). Only block names and counts
are read (palette.py).
"""

import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from palette import attested, extract  # noqa: E402

# The three themes of Q-C4 (docs/capitals/risks-and-questions.md): MineColonies' folder names.
PACKS = ("medievaloak", "nordic", "original")
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "palettes")
SOURCE_NOTE = "MineColonies 1.1.1420 (CurseForge file 9624268; tag v1.21.1-1.1.1420), blueprints/minecolonies/<folder>"


def render(folder, source):
    data = extract(source, folder)
    data = {"source": SOURCE_NOTE, **data}
    return (json.dumps(data, indent=2, ensure_ascii=False, sort_keys=False) + "\n").encode("utf-8")


def render_attested(source):
    data = {"source": "MineColonies 1.1.1420 (CurseForge file 9624268; tag v1.21.1-1.1.1420), every pack in "
                      "blueprints/minecolonies/", **attested(source)}
    head = {k: v for k, v in data.items() if k != "blocks"}
    lines = [f"  {json.dumps(k)}: {json.dumps(v)}" for k, v in data["blocks"].items()]
    text = json.dumps(head, ensure_ascii=False)[:-1] + ', "blocks": {\n' + ",\n".join(lines) + "\n}}\n"
    return text.encode("utf-8")


def main(argv):
    if not argv or argv[0].startswith("-"):
        raise SystemExit(__doc__)
    source = argv[0]
    check = "--check" in argv[1:]
    stale = []
    for folder in PACKS + ("attested",):
        out = render_attested(source) if folder == "attested" else render(folder, source)
        path = os.path.join(OUT, folder + ".json")
        if check:
            have = open(path, "rb").read() if os.path.exists(path) else b""
            if have != out:
                stale.append(folder)
                print(f"--- {folder}.json from {source} ---")
                if folder == "attested":
                    old = json.loads(have.decode("utf-8"))["blocks"] if have else {}
                    new = json.loads(out.decode("utf-8"))["blocks"]
                    print("only in the jar:", sorted(set(new) - set(old)))
                    print("only in the committed file:", sorted(set(old) - set(new)))
                else:
                    print(out.decode("utf-8"))
        else:
            os.makedirs(OUT, exist_ok=True)
            with open(path, "wb") as fh:
                fh.write(out)
    if check:
        print(f"checked {len(PACKS) + 1} files, {len(stale)} differ{': ' + ', '.join(stale) if stale else ''}")
        if stale:
            raise SystemExit(1)


if __name__ == "__main__":
    main(sys.argv[1:])
