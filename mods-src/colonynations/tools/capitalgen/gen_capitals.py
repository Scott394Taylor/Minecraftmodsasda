"""Capitals Phase 3 (docs/capitals/design.md section 8): the capital building generator.

Usage (from mods-src/colonynations): python3 -I tools/capitalgen/gen_capitals.py . [--check]

Part 1 writes the shared random-number vectors (tools/capitalgen/vectors.json, read by the Java port's test) and runs
the self-tests of the generator's parts. Part 2 generates every blueprint (each archetype of archetypes.py, three style
packs, five levels), checks each against V1 to V7 (a hut with no passing attempt stops the run), and writes their
digests (tools/capitalgen/digests.json: SHA-256 of the uncompressed NBT, size, blocks, the attempt used). Phase 4
(design 15.7) also writes the three Structurize style packs into the jar's resources:
src/main/resources/blueprints/colonynations/capitals_<theme>/ with pack.json, icon.png and
capitals/<hut>/<form>/cn_<hut><level>.blueprint (gzip NBT). Phase 6 part 1 (design 15.17) adds the 15 core buildings
of design 7.3, each in its neutral `default` plan, as core/<building>/default/cn_<building><level>.blueprint in the same
packs (225 more blueprints); part 2 (design 15.19) adds 21 government forms of core buildings that Historical Basis 21
documents (315 more). --check fails when a self-test fails, a blueprint fails or
a written file is stale (blueprints compared uncompressed, the icon by its pixels), or a capitals_* pack holds a file the
generator no longer writes; a generator change that moves any block shows up as a digest change. Palettes come from
extract_palettes.py (they need the MineColonies jar).
"""

import gzip
import json
import os
import struct
import sys
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import archetypes  # noqa: E402
import generate  # noqa: E402
import hashlib  # noqa: E402
import nbt  # noqa: E402
import rng  # noqa: E402
import selftest  # noqa: E402

GENERATOR_VERSION = generate.GENERATOR_VERSION


def vectors():
    fnv = {t: str(rng.fnv1a64(t)) for t in ["", "a", "foobar", "Medieval Oak|1|monarchy|palace|1|1"]}
    seeds = {}
    for s in [0, 1234567, rng.seed_of("Medieval Oak", "1", "monarchy", "palace", 1, GENERATOR_VERSION)]:
        r = rng.SplitMix64(s)
        seeds[str(s)] = [str(r.next_long()) for _ in range(5)]
    r = rng.SplitMix64(42)
    ints = [r.next_int(7) for _ in range(8)]
    r = rng.SplitMix64(42)
    doubles = [repr(r.next_double()) for _ in range(3)]
    data = {
        "note": "Shared test vectors for tools/capitalgen/rng.py and capital/gen/GenRandom.java; unsigned 64-bit values "
                "as decimal strings. Written by tools/capitalgen/gen_capitals.py; do not edit by hand.",
        "fnv1a64": fnv,
        "splitmix64": seeds,
        "nextInt7_seed42": ints,
        "nextDouble_seed42": doubles,
    }
    return (json.dumps(data, indent=2) + "\n").encode("utf-8")


def blueprints():
    """{served path in its pack: (raw NBT bytes, info)} for every theme, archetype and level."""
    out = {}
    for theme in sorted(generate.THEMES):
        with open(os.path.join(HERE, "palettes", theme + ".json"), encoding="utf-8") as fh:
            palette = json.load(fh)
        for (form, hut) in sorted(archetypes.FORMS):
            levels, attempt = generate.generate(theme, palette, hut, form)
            for level, lv in sorted(levels.items()):
                raw = nbt.raw_bytes(generate.blueprint(theme, hut, form, lv))
                m = lv.model
                key = generate.pack_dir(theme) + "/" + generate.path_of(hut, form, level)
                out[key] = (raw, {"sha256": hashlib.sha256(raw).hexdigest(), "size": [m.w, m.h, m.d],
                                  "blocks": len(m.blocks), "attempt": attempt})
    return out


def digests(bps):
    data = {
        "note": "Digests of the capital blueprints (uncompressed NBT). Written by tools/capitalgen/gen_capitals.py; "
                "do not edit by hand. A change here means the generator places different blocks.",
        "generator": GENERATOR_VERSION,
        "pack_version": generate.PACK_VERSION,
        "count": len(bps),
        "blueprints": {k: info for k, (_raw, info) in sorted(bps.items())},
    }
    return (json.dumps(data, indent=1, sort_keys=True) + "\n").encode("utf-8")


PACKS_DIR = "src/main/resources/blueprints/colonynations"

ICON_COLOURS = {"medievaloak": (176, 140, 90), "nordic": (120, 90, 60), "original": (200, 190, 170)}


def icon_png(colour):
    """16x16 icon: a palace front (pediment, four columns, door) in the theme's colour on sky blue. Our own pixels."""
    size = 16
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            pediment = 2 <= y <= 5 and abs(x - 7.5) <= 2 * (y - 1) - 0.5
            beam = y == 6 and 1 <= x <= 14
            column = 7 <= y <= 12 and x in (2, 5, 10, 13)
            wall = 7 <= y <= 12 and 3 <= x <= 12 and x not in (5, 10)
            door = 9 <= y <= 12 and 7 <= x <= 8
            step = y == 13 and 1 <= x <= 14
            if door:
                px = (60, 40, 25)
            elif pediment or beam or step:
                px = (230, 200, 90)
            elif column:
                px = (235, 235, 225)
            elif wall:
                px = colour
            else:
                px = (150, 190, 220)
            row += bytes(px)
        rows.append(bytes(row))
    raw = b"".join(rows)

    def chunk(kind, payload):
        return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


def pack_json(theme):
    desc = ("Colony Nations capital-only huts (Capitals, spec 08), style theme " + generate.THEMES[theme] + ": Palace, Envoy "
            "Hall, Treasury, Exchange, Luxury Workshop and Feast Hall, each in a default form and the government forms of "
            "Colony Nations docs/capitals/historical-basis.md (section 21, Forms), under capitals/; and the 15 core "
            "buildings under core/, each in a neutral plan that follows from its use and, where the Historical Basis describes "
            "one, in its government's documented form. Layouts follow the documented "
            "forms where there is one; sizes, materials and interiors are game choices. Only in your faction's "
            "capital. Generated by tools/capitalgen/gen_capitals.py.")
    data = {
        "name": generate.pack_name(theme),
        "icon": "icon.png",
        "authors": ["Colony Nations generator"],
        "desc": desc,
        "mods": ["structurize", "minecolonies", "colonynations"],
        "version": generate.PACK_VERSION,
        "pack-format": "1",
    }
    return (json.dumps(data, indent=2) + "\n").encode("utf-8")


def packs(bps):
    """{path under PACKS_DIR: bytes}: per theme pack.json, icon.png and every blueprint (gzip, modification time 0)."""
    out = {}
    for theme in sorted(generate.THEMES):
        base = generate.pack_dir(theme)
        out[f"{base}/pack.json"] = pack_json(theme)
        out[f"{base}/icon.png"] = icon_png(ICON_COLOURS[theme])
    for key, (raw, _info) in sorted(bps.items()):
        out[key] = gzip.compress(raw, mtime=0)
    return out


def canonical(rel, data):
    """What --check compares: blueprints uncompressed, PNG chunks with the pixel data inflated (zlib output may differ)."""
    if rel.endswith(".blueprint"):
        return gzip.decompress(data)
    if rel.endswith(".png"):
        out, i = b"", 8
        while i < len(data):
            length = struct.unpack(">I", data[i:i + 4])[0]
            kind, payload = data[i + 4:i + 8], data[i + 8:i + 8 + length]
            out += kind + (zlib.decompress(payload) if kind == b"IDAT" else payload)
            i += 12 + length
        return out
    return data


RUNTIME_DIR = "src/main/resources/capitalgen"
PART_FIELDS = ("name", "level", "kind", "x", "z", "w", "d", "y", "storeys", "storey_h", "roof", "door", "windows", "arcade",
               "pattern", "living", "jamb", "eaves", "dome_ratio", "colonnade", "crest", "gate", "wall_h", "items", "well")


def forms_json():
    """Phase 7 (design 15.21): every archetype's parts, materials and basis, the huts' needs and the generator's
    constants, for the Java port (capital/gen) to generate the same buildings at runtime. Parts are as built, before the
    generator shifts them into the level-5 frame; `eaves` is the value the Part constructor settled on."""
    import huts as H
    forms = {}
    for (form, hut) in sorted(archetypes.FORMS):
        f = archetypes.FORMS[(form, hut)]
        parts = []
        for p in archetypes.parts(form, hut):
            parts.append({k: getattr(p, k) for k in PART_FIELDS})
        forms[form + "|" + hut] = {"form": form, "hut": hut, "basis": f["basis"], "materials": dict(f.get("materials", {})),
                                   "parts": parts}
    huts = {}
    for hut in H.HUTS:
        h = H.HUTS[hut]
        huts[hut] = {"workers": h["workers"], "work": [H.work_block(hut, i) for i in range(3)], "beds": h["beds"],
                     "racks": h["racks"], "plots": [list(x) for x in h["plots"]], "budget": h["budget"],
                     "bed": H.BED.get(hut, "minecraft:white_bed"), "core": H.is_core(hut)}
    data = {
        "note": "Capital building archetypes for the Java generator (capital/gen). Written by tools/capitalgen/gen_capitals.py "
                "from archetypes.py and huts.py; do not edit by hand.",
        "generator": GENERATOR_VERSION,
        "packVersion": generate.PACK_VERSION,
        "maxAttempts": generate.MAX_ATTEMPTS,
        "rack": H.RACK,
        "huts": huts,
        "forms": forms,
    }
    return (json.dumps(data, sort_keys=True, separators=(",", ":")) + "\n").encode("utf-8")


VECTOR_FILES = ("capitals_medievaloak/capitals/feasthall/default/cn_feast_hall1.blueprint",
                "capitals_medievaloak/capitals/feasthall/default/cn_feast_hall3.blueprint",
                "capitals_nordic/capitals/palace/default/cn_palace2.blueprint",
                "capitals_original/core/observatory/default/cn_observatory1.blueprint")


def palette_vector(bps):
    """Phase 7 (design 15.22): a shared test vector for the Java palette reader (capital/gen/GenPalette). Three of our own
    blueprints with the hut block renamed into MineColonies' namespace (so they count as hut blueprints) and one left
    as it is (not a hut, skipped), read by palette.extract_files."""
    import palette
    files = []
    for i, key in enumerate(VECTOR_FILES):
        root = nbt.read(bps[key][0])
        hut = i < 3
        if hut:
            for entry in root["palette"]:
                if entry["Name"].startswith("colonynations:blockhut"):
                    entry["Name"] = "minecolonies:" + entry["Name"].split(":", 1)[1]
        files.append((f"v{i}/{key.rsplit('/', 1)[1]}", nbt.raw_bytes(root)))
    data = {
        "note": "Shared test vector for tools/capitalgen/palette.py and capital/gen/GenPalette.java: palette.extract_files over "
                "the files listed (hut block renamed to minecolonies: in the first three). Written by gen_capitals.py; do not "
                "edit by hand.",
        "files": [{"key": k, "rel": rel, "renamed": i < 3} for i, (k, (rel, _b)) in enumerate(zip(VECTOR_FILES, files))],
        "palette": palette.extract_files("Vector Pack", "vector", files),
    }
    return (json.dumps(data, indent=1) + "\n").encode("utf-8")


def runtime_files():
    """{path: bytes} the Java generator reads from the jar: forms.json, the attested block list and the three themes'
    palettes (the GameTest compares the Java palette extraction with them)."""
    out = {RUNTIME_DIR + "/forms.json": forms_json()}
    for name in ["attested.json"] + [t + ".json" for t in sorted(generate.THEMES)]:
        with open(os.path.join(HERE, "palettes", name), "rb") as fh:
            out[RUNTIME_DIR + "/" + name] = fh.read()
    return out


def outputs():
    bps = blueprints()
    files = {"tools/capitalgen/vectors.json": vectors(), "tools/capitalgen/digests.json": digests(bps),
             "tools/capitalgen/palette_vector.json": palette_vector(bps)}
    files.update(runtime_files())
    for rel, data in packs(bps).items():
        files[PACKS_DIR + "/" + rel] = data
    return files


def main(argv):
    if not argv or argv[0].startswith("-"):
        raise SystemExit(__doc__)
    root = argv[0]
    check = "--check" in argv[1:]
    print(selftest.run(), end="")
    files = outputs()
    stale = []
    for rel, data in sorted(files.items()):
        path = os.path.join(root, rel)
        if check:
            have = open(path, "rb").read() if os.path.exists(path) else None
            if have is None or canonical(rel, have) != canonical(rel, data):
                stale.append(rel)
        else:
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "wb") as fh:
                fh.write(data)
    # Files in our own capitals_* packs that the generator no longer writes are out of date too (the temple and wall
    # packs under the same folder belong to other generators). Without --check they are deleted.
    packs_root = os.path.join(root, PACKS_DIR)
    extra = []
    if os.path.isdir(packs_root):
        for name in sorted(os.listdir(packs_root)):
            if not name.startswith("capitals_"):
                continue
            for dirpath, _dirs, names in os.walk(os.path.join(packs_root, name)):
                for n in names:
                    rel = os.path.relpath(os.path.join(dirpath, n), root).replace(os.sep, "/")
                    if rel not in files:
                        extra.append(rel)
    if check:
        stale += extra
        print(f"checked {len(files)} files, {len(stale)} out of date{': ' + ', '.join(stale[:20]) if stale else ''}")
        if stale:
            raise SystemExit(1)
    else:
        for rel in extra:
            os.remove(os.path.join(root, rel))
        print(f"wrote {len(files)} files{', removed ' + str(len(extra)) if extra else ''}")


if __name__ == "__main__":
    main(sys.argv[1:])
