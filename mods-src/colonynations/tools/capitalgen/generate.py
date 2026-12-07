"""Capitals Phase 3 part 2: the seven steps for one hut, one form and one theme (docs/capitals/design.md 8.2, 8.5).

Seeds (8.5): seed(L) = FNV-1a-64("<pack name>|<pack version>|<form>|<hut>|<L>|<generator version>"). The building's
materials come from level 1's numbers (all five levels share one look, so an upgrade does not change material), each
level's items are shuffled by that level's own numbers. Attempt a uses seed + a for every level; after
MAX_ATTEMPTS failed attempts the hut has no blueprint and the generator stops with the failed checks (the shipped
files must all pass; the runtime fallback of 8.6 is Phase 7).
"""

import archetypes as A
import blocks as B
import huts as H
import layout
import nbt
import rng
import validate as V
from grammar import build, materialize
from model import Model, is_air

MASK = (1 << 64) - 1
MAX_ATTEMPTS = 5
PACK_VERSION = "1"
KEEP = "structurize:blocksubstitution"  # Structurize's placeholder, keeps what is there (blocks/ModBlocks.java:52)
REQUIRED = ("blockhut", "blockminecoloniesrack", "_bed", "minecraft:lectern", "minecraft:barrel", "minecraft:loom",
            "minecraft:smoker", "minecraft:blast_furnace", "minecraft:cartography_table", "minecraft:crafting_table",
            "minecraft:smithing_table", "minecraft:stonecutter", "minecraft:composter", "minecraft:cauldron",
            "minecraft:target")


def required(st):
    return any(t in st[0] for t in REQUIRED)


def cost_of(st, _texture):
    return 1


class Level:
    def __init__(self, level, model, origin, columns):
        self.level, self.model, self.origin, self.columns = level, model, origin, columns


def _frame(parts):
    """Shift the parts so the level-5 building starts at x = z = 0; returns the frame size."""
    shell = build(parts, 5)
    xs = [x for (x, _y, _z) in shell.cells] + [x for (x, _z) in shell.columns]
    zs = [z for (_x, _y, z) in shell.cells] + [z for (_x, z) in shell.columns]
    ys = [y for (_x, y, _z) in shell.cells]
    dx, dz = -min(xs), -min(zs)
    for p in parts:
        p.x += dx
        p.z += dz
    return (max(xs) + dx + 3, max(ys) + 4, max(zs) + dz + 3)


def _crop(m, columns, level):
    """The level's own box: its columns and the blocks above them."""
    xs = [x for (x, _z) in columns]
    zs = [z for (_x, z) in columns]
    ys = [y for (_x, y, _z), st in m.blocks.items() if not is_air(st)]
    x0, z0 = min(xs), min(zs)
    w, d, h = max(xs) - x0 + 1, max(zs) - z0 + 1, max(ys) + 1
    out = Model(w, h, d)
    for (x, y, z), st in m.blocks.items():
        if x0 <= x < x0 + w and z0 <= z < z0 + d and y < h:
            out.set(x - x0, y, z - z0, st)
    sh = lambda c: (c[0] - x0, c[1], c[2] - z0)  # noqa: E731
    hut = [p for p, st in m.blocks.items() if "blockhut" in st[0]]
    out.anchor = sh(hut[0]) if hut else None
    out.entrances = [sh(c) for c in m.entrances]
    out.work_points = [sh(c) for c in m.work_points]
    out.racks = [sh(c) for c in m.racks]
    out.beds = [sh(c) for c in m.beds]
    cols = {(x - x0, z - z0) for (x, z) in columns}
    return Level(level, out, (x0, z0), cols)


def attempt(theme, palette, hut, form, a):
    parts = A.parts(form, hut)
    frame = _frame(parts)
    pack = pack_name(theme)
    seeds = {L: (rng.seed_of(pack, PACK_VERSION, form, hut, L, GENERATOR_VERSION) + a) & MASK for L in H.LEVELS}
    look = B.Look(palette, rng.SplitMix64(seeds[1]), A.materials(form, hut))
    main = A.main_part(parts)
    earlier = []
    levels = {}
    failures = []
    for L in H.LEVELS:
        shell = build(parts, L)
        m = materialize(shell, look, frame)
        m.entrances = [c for c in shell.entrances if c[1] == 1]
        present = [p for p in parts if p.level <= L]
        try:
            earlier = layout.place_items(m, shell, hut, L, present, main, earlier, rng.SplitMix64(seeds[L]))
            layout.light_up(m, look)
        except ValueError as e:
            return None, [f"level {L}: {e}"]
        lv = _crop(m, shell.columns, L)
        levels[L] = lv
        failures += [f"level {L}: {f}" for f in check(lv, hut)]
    for L in H.LEVELS[:-1]:
        failures += [f"level {L}->{L + 1}: {f}" for f in V.v6_upgrade(levels[L].model, levels[L + 1].model, required)]
    return levels, failures


def check(lv, hut):
    m = lv.model
    spec = H.HUTS[hut]
    i = lv.level - 1
    out = []
    out += V.v1_floating(m)
    out += V.v2_required(m, H.spec(hut, lv.level))
    out += V.v3_light(m)
    out += V.v4_paths(m)
    out += V.v5_footprint(m, spec["plots"][i])
    out += V.v7_cost(m, spec["budget"][i], cost_of)
    for st in set(m.blocks.values()):
        if st[0].startswith("minecraft:") or st[0].startswith("minecolonies:"):
            if not B.is_attested(st):
                out.append(f"block {st} is not attested")
    return out


def generate(theme, palette, hut, form):
    """{level: Level} of the first attempt that passes every check."""
    last = []
    for a in range(MAX_ATTEMPTS):
        levels, failures = attempt(theme, palette, hut, form, a)
        if levels is not None and not failures:
            return levels, a
        last = failures
    raise SystemExit(f"{theme}/{form}/{hut}: no attempt passed; last failures: " + "; ".join(last[:12]))


# Export (step 7) ---------------------------------------------------------------------------------------------------

THEMES = {"medievaloak": "Medieval Oak", "nordic": "Nordic Spruce", "original": "Minecolonies Original"}
GENERATOR_VERSION = "1"


def pack_name(theme):
    return "Colony Nations Capitals: " + THEMES[theme]


def pack_dir(theme):
    return "capitals_" + theme


def path_of(hut, form, level):
    """Served path in the pack: the six capital huts under capitals/, the 15 core buildings under core/."""
    top = "core" if H.is_core(hut) else "capitals"
    return f"{top}/{H.folder(hut)}/{form}/{H.schematic(hut)}{level}.blueprint"


def _pos(x, y, z):
    return {"x": nbt.Int(x), "y": nbt.Int(y), "z": nbt.Int(z)}


def blueprint(theme, hut, form, lv):
    """The level as Structurize blueprint NBT (design 8.2 step 7; same layout as the temple packs, gen_temples.py)."""
    m = lv.model
    keep = (KEEP, ())
    air = ("minecraft:air", ())
    used_keep = False
    cells = []
    for y in range(m.h):
        for z in range(m.d):
            for x in range(m.w):
                st = m.blocks.get((x, y, z))
                if st is None:
                    if (x, z) in lv.columns:
                        st = air
                    else:
                        st = keep
                        used_keep = True
                cells.append(st)
    palette, index = [], {}
    for st in [air] + sorted(set(cells) - {air}):
        index[st] = len(palette)
        palette.append(st)
    flat = [index[st] for st in cells]
    if len(flat) % 2:
        flat.append(0)
    ints = nbt.IntArray()
    for i in range(0, len(flat), 2):
        v = (flat[i] << 16) | flat[i + 1]
        ints.append(v - (1 << 32) if v >= (1 << 31) else v)
    pal = nbt.NbtList(10, [])
    for name, props in palette:
        entry = {"Name": name}
        if props:
            entry["Properties"] = {k: v for k, v in props}
        pal.append(entry)
    hx, hy, hz = m.anchor
    path = path_of(hut, form, lv.level)
    pack = pack_name(theme)
    te_id = "colonynations:" + H.schematic(hut)
    hut_te = {
        "id": te_id,
        "x": nbt.Short(hx), "y": nbt.Short(hy), "z": nbt.Short(hz),
        "type": te_id,
        "pack": pack,
        "path": path,
        "blueprintDataProvider": {
            "schematicName": f"{H.schematic(hut)}{lv.level}",
            "corner1": _pos(-hx, -hy, -hz),
            "corner2": _pos(m.w - 1 - hx, m.h - 1 - hy, m.d - 1 - hz),
            "pack": pack,
            "path": path,
            "posTagMap": nbt.NbtList(10, []),
        },
    }
    mods = ["minecolonies", "colonynations"] + (["structurize"] if used_keep else [])
    root = {
        "version": nbt.Byte(1),
        "size_x": nbt.Short(m.w), "size_y": nbt.Short(m.h), "size_z": nbt.Short(m.d),
        "palette": pal,
        "blocks": ints,
        "tile_entities": nbt.NbtList(10, [hut_te]),
        "entities": nbt.NbtList(10, []),
        "required_mods": nbt.NbtList(8, mods),
        "name": f"{H.schematic(hut)}{lv.level}.blueprint",
        "architects": nbt.NbtList(8, ["Colony Nations generator"]),
        "mcversion": nbt.Int(3955),
        "optional_data": {"structurize": {"primary_offset": _pos(hx, hy, hz)}},
    }
    return root
