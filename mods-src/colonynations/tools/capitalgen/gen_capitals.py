"""Capitals Phase 3 (docs/capitals/design.md section 8): the capital building generator.

Usage (from mods-src/colonynations): python3 -I tools/capitalgen/gen_capitals.py . [--check]

Part 1 writes the shared random-number vectors (tools/capitalgen/vectors.json, read by the Java port's test) and runs
the self-tests of the generator's parts. Part 2 generates every blueprint (each archetype of archetypes.py, three style
packs, five levels), checks each against V1 to V7 (a hut with no passing attempt stops the run), and writes their
digests (tools/capitalgen/digests.json: SHA-256 of the uncompressed NBT, size, blocks, the attempt used). The packs
themselves ship in Phase 4. --check fails when a self-test fails, a blueprint fails or a written file is stale, so a
generator change that moves any block shows up as a digest change. Palettes come from extract_palettes.py (they need
the MineColonies jar).
"""

import json
import os
import sys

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


def outputs():
    return {"tools/capitalgen/vectors.json": vectors(), "tools/capitalgen/digests.json": digests(blueprints())}


def main(argv):
    if not argv or argv[0].startswith("-"):
        raise SystemExit(__doc__)
    root = argv[0]
    check = "--check" in argv[1:]
    print(selftest.run(), end="")
    stale = []
    for rel, data in sorted(outputs().items()):
        path = os.path.join(root, rel)
        if check:
            have = open(path, "rb").read() if os.path.exists(path) else b""
            if have != data:
                stale.append(rel)
        else:
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "wb") as fh:
                fh.write(data)
    if check:
        print(f"checked {len(outputs())} files, {len(stale)} out of date{': ' + ', '.join(stale) if stale else ''}")
        if stale:
            raise SystemExit(1)


if __name__ == "__main__":
    main(sys.argv[1:])
