"""Capitals Phase 3 (docs/capitals/design.md section 8): the capital building generator.

Usage (from mods-src/colonynations): python3 -I tools/capitalgen/gen_capitals.py . [--check]

Part 1 (this file's first version) writes the shared random-number vectors (tools/capitalgen/vectors.json, read by the
Java port's test) and runs the self-tests of the generator's parts; --check fails when vectors.json is stale or a
self-test fails. Palettes come from extract_palettes.py (they need the MineColonies jar).
"""

import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import rng  # noqa: E402
import selftest  # noqa: E402

GENERATOR_VERSION = "1"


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


def outputs():
    return {"tools/capitalgen/vectors.json": vectors()}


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
