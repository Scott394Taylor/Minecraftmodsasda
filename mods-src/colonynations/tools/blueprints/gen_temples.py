"""Generates Colony Nations' temple blueprints (spec 07 Phase 2a; docs/religion/design.md section 4.3).

Writes one Structurize style pack per culture theme into src/main/resources/blueprints/colonynations/:
  temples_<theme>/pack.json, icon.png, religion/<form>/cn_temple1.blueprint .. cn_temple5.blueprint
for the 11 form-and-theme pairs of design 4.3 (5 levels each, 55 blueprints). A jar cannot add blueprints to another
pack (ground-truth Q4.7), so the module ships its own packs; religion/Temples.java names the same packs and paths.

Layouts follow the documented forms of design 4.3 (sources in docs/religion/historical-basis.md, section 20); sizes,
materials and decoration are game choices, not historical claims. Every block is vanilla Minecraft except the hut
(colonynations:blockhuttemple). Mosque decoration is aniconic (risk R-R14): patterns only, no images.

Rules every blueprint keeps (checked by check_rules):
  - the hut stands at HUT = (1, 1, 1) at every level, and each level's footprint contains the level below
    (the building grows towards +x and +z only), so MineColonies' upgrade of the same hut fits;
  - the front (entrance) is the z = 0 side; the hut faces north.

The .blueprint format is Structurize 1.0.840's BlueprintUtil.writeBlueprintToNBT, written the same way as Colony
Freight's tools/blueprints/gen_blueprints.py (gzip NBT, version 1, palette, blocks packed two per int in y, z, x order,
the hut block entity with blueprintDataProvider, optional_data.structurize.primary_offset). Output is deterministic;
--check compares the uncompressed content.

Usage: python3 -I tools/blueprints/gen_temples.py <mod dir> [--check]
"""
import gzip
import io
import pathlib
import struct
import sys
import zlib

MC_DATA_VERSION = 3955  # Minecraft 1.21.1, as in MineColonies 1.1.1420's own blueprints
HUT_BLOCK = "colonynations:blockhuttemple"
HUT_TE = "colonynations:cn_temple"
SCHEMATIC = "cn_temple"
HUT = (1, 1, 1)
LEVELS = (1, 2, 3, 4, 5)

THEME_NAMES = {
    "valeborn": "Valeborn",
    "northfolk": "Northfolk",
    "stonehold": "Stonehold",
    "sunreach": "Sunreach",
    "jadecourt": "Jadecourt",
}

# Form -> themes whose pack holds it (religion/Temples.java FORM_THEMES; design 4.3).
FORM_THEMES = {
    "parish_church": ["valeborn", "northfolk", "stonehold", "sunreach"],
    "hall_and_cult_house": ["northfolk"],
    "temple_and_shrine": ["jadecourt"],
    "mud_brick_shrine": ["sunreach"],
    "sun_temple": ["jadecourt"],
    "temenos": ["sunreach"],
    "pyramid_and_plaza": ["jadecourt"],
    "mosque": ["sunreach"],
}

# What each form shows and its sources (design 4.3), for the packs' descriptions.
FORM_NOTES = {
    "parish_church": "parish church, nave and chancel, a bell tower from level 4 (F18, F20, F21, F40, F58)",
    "hall_and_cult_house": "hall with a small fenced cult house beside it (F77, F79, F82)",
    "temple_and_shrine": "Buddhist main hall and priests' quarters, a shrine with worship hall, main hall and torii from level 3 (F100-F104)",
    "mud_brick_shrine": "small mud-brick shrine at levels 1-3, walled temple precinct with pylon gate at levels 4-5 (F116-F119)",
    "sun_temple": "courtyard temple, buildings round a court (F131, F132, F140)",
    "temenos": "temple in a walled precinct with the altar outside in front of it (F158)",
    "pyramid_and_plaza": "temple-pyramid on a plaza with stelae (F178, F180)",
    "mosque": "prayer hall with mihrab and minbar; portico and minaret, medrese cells and a fountain at level 5 (F206, F216, F218)",
}

# Materials per theme (design 4.3: northfolk spruce, stonehold stone, sunreach sandstone, valeborn oak, jadecourt jungle).
THEMES = {
    "valeborn": {
        "base": "minecraft:cobblestone", "floor": "minecraft:spruce_planks", "wall": "minecraft:oak_planks",
        "frame": ("minecraft:stripped_oak_log", {"axis": "y"}), "roof": "minecraft:dark_oak", "door": "minecraft:oak_door",
        "window": "minecraft:glass", "accent": "minecraft:stone_bricks", "pew": "minecraft:oak_stairs",
    },
    "northfolk": {
        "base": "minecraft:cobblestone", "floor": "minecraft:spruce_planks", "wall": "minecraft:spruce_planks",
        "frame": ("minecraft:spruce_log", {"axis": "y"}), "roof": "minecraft:dark_oak", "door": "minecraft:spruce_door",
        "window": "minecraft:glass", "accent": "minecraft:stone_bricks", "pew": "minecraft:spruce_stairs",
    },
    "stonehold": {
        "base": "minecraft:cobblestone", "floor": "minecraft:smooth_stone", "wall": "minecraft:stone_bricks",
        "frame": ("minecraft:chiseled_stone_bricks", {}), "roof": "minecraft:deepslate_tile", "door": "minecraft:spruce_door",
        "window": "minecraft:glass", "accent": "minecraft:polished_andesite", "pew": "minecraft:spruce_stairs",
    },
    "sunreach": {
        "base": "minecraft:sandstone", "floor": "minecraft:smooth_sandstone", "wall": "minecraft:smooth_sandstone",
        "frame": ("minecraft:cut_sandstone", {}), "roof": "minecraft:brick", "door": "minecraft:acacia_door",
        "window": "minecraft:glass", "accent": "minecraft:chiseled_sandstone", "pew": "minecraft:dark_oak_stairs",
    },
    "jadecourt": {
        "base": "minecraft:stone_bricks", "floor": "minecraft:jungle_planks", "wall": "minecraft:jungle_planks",
        "frame": ("minecraft:stripped_jungle_log", {"axis": "y"}), "roof": "minecraft:deepslate_tile", "door": "minecraft:jungle_door",
        "window": "minecraft:glass", "accent": "minecraft:red_terracotta", "pew": "minecraft:jungle_stairs",
    },
}

# Stair and slab block ids of a roof material ("minecraft:dark_oak" -> dark_oak_stairs, dark_oak_slab, dark_oak_planks).
ROOF_BLOCKS = {
    "minecraft:dark_oak": ("minecraft:dark_oak_stairs", "minecraft:dark_oak_slab", "minecraft:dark_oak_planks"),
    "minecraft:deepslate_tile": ("minecraft:deepslate_tile_stairs", "minecraft:deepslate_tile_slab", "minecraft:deepslate_tiles"),
    "minecraft:brick": ("minecraft:brick_stairs", "minecraft:brick_slab", "minecraft:bricks"),
    "minecraft:stone_brick": ("minecraft:stone_brick_stairs", "minecraft:stone_brick_slab", "minecraft:stone_bricks"),
    "minecraft:sandstone": ("minecraft:smooth_sandstone_stairs", "minecraft:smooth_sandstone_slab", "minecraft:smooth_sandstone"),
    "minecraft:mud_brick": ("minecraft:mud_brick_stairs", "minecraft:mud_brick_slab", "minecraft:mud_bricks"),
}


# ---------------------------------------------------------------- block states

def st(name, **props):
    return (name, tuple(sorted((k, str(v).lower() if isinstance(v, bool) else str(v)) for k, v in props.items())))


AIR = st("minecraft:air")


def frame_state(th):
    name, props = th["frame"]
    return st(name, **props)


def stairs(name, facing, half="bottom"):
    return st(name, facing=facing, half=half, shape="straight", waterlogged=False)


def slab(name, kind="bottom"):
    return st(name, type=kind, waterlogged=False)


def log(name, axis="y"):
    return st(name, axis=axis)


def candle(n=3):
    return st("minecraft:candle", candles=n, lit=False, waterlogged=False)


def lantern():
    return st("minecraft:lantern", hanging=False, waterlogged=False)


# ---------------------------------------------------------------- model

class Model:
    """A building as a dict of (x, y, z) -> state; size grows with what is placed. Unset cells inside are air."""

    def __init__(self, w, h, d):
        self.w, self.h, self.d = w, h, d
        self.blocks = {}

    def set(self, x, y, z, state):
        if not (0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d):
            raise ValueError(f"block {(x, y, z)} outside {self.w}x{self.h}x{self.d}")
        self.blocks[(x, y, z)] = state

    def get(self, x, y, z):
        return self.blocks.get((x, y, z), AIR)

    def fill(self, x0, x1, y0, y1, z0, z1, state):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.set(x, y, z, state)

    def walls(self, x0, x1, z0, z1, y0, y1, wall, corner=None):
        """Hollow rectangle of walls from y0 to y1, corner pillars of another block when given."""
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                for z in (z0, z1):
                    self.set(x, y, z, wall)
            for z in range(z0, z1 + 1):
                for x in (x0, x1):
                    self.set(x, y, z, wall)
            if corner is not None:
                for x in (x0, x1):
                    for z in (z0, z1):
                        self.set(x, y, z, corner)

    def clear(self, x0, x1, y0, y1, z0, z1):
        self.fill(x0, x1, y0, y1, z0, z1, AIR)

    def door(self, x, y, z, door, facing="south"):
        self.set(x, y, z, st(door, facing=facing, half="lower", hinge="left", open=False, powered=False))
        self.set(x, y + 1, z, st(door, facing=facing, half="upper", hinge="left", open=False, powered=False))

    def gable_z(self, x0, x1, z0, z1, y, roof, gable_fill):
        """Gable roof with the ridge along z over walls x0..x1; the gable ends (z0, z1) are filled with gable_fill."""
        stair, half_slab, full = ROOF_BLOCKS[roof]
        k = 0
        while x0 + k <= x1 - k:
            left, right = x0 + k, x1 - k
            for z in range(z0, z1 + 1):
                if left == right:
                    self.set(left, y + k, z, slab(half_slab))
                else:
                    self.set(left, y + k, z, stairs(stair, "east"))
                    self.set(right, y + k, z, stairs(stair, "west"))
            for x in range(left + 1, right):
                for z in (z0, z1):
                    self.set(x, y + k, z, gable_fill)
            k += 1
        return y + k - 1

    def gable_x(self, x0, x1, z0, z1, y, roof, gable_fill):
        """Gable roof with the ridge along x over walls z0..z1 (for side buildings)."""
        stair, half_slab, full = ROOF_BLOCKS[roof]
        k = 0
        while z0 + k <= z1 - k:
            front, back = z0 + k, z1 - k
            for x in range(x0, x1 + 1):
                if front == back:
                    self.set(x, y + k, front, slab(half_slab))
                else:
                    self.set(x, y + k, front, stairs(stair, "south"))
                    self.set(x, y + k, back, stairs(stair, "north"))
            for z in range(front + 1, back):
                for x in (x0, x1):
                    self.set(x, y + k, z, gable_fill)
            k += 1
        return y + k - 1

    def flat_roof(self, x0, x1, z0, z1, y, block, edge=None):
        self.fill(x0, x1, y, y, z0, z1, block)
        if edge is not None:
            for x in range(x0, x1 + 1):
                for z in (z0, z1):
                    self.set(x, y + 1, z, edge)
            for z in range(z0, z1 + 1):
                for x in (x0, x1):
                    self.set(x, y + 1, z, edge)

    def stepped_dome(self, cx, cz, r, y, block, top):
        """A dome stand-in: rings of blocks shrinking by one each layer, a slab at the top."""
        layer = 0
        while r - layer >= 1:
            rr = r - layer
            for x in range(cx - rr, cx + rr + 1):
                for z in range(cz - rr, cz + rr + 1):
                    if (x - cx) ** 2 + (z - cz) ** 2 <= rr * rr + rr:
                        self.set(x, y + layer, z, block)
            layer += 1
        self.set(cx, y + layer, cz, top)

    def fences(self):
        """Sets the connection properties of every fence from its neighbours (a placed blueprint keeps its states)."""
        out = {}
        for (x, y, z), (name, props) in self.blocks.items():
            if not name.endswith("_fence"):
                continue
            conn = {}
            for side, (dx, dz) in {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}.items():
                other = self.get(x + dx, y, z + dz)[0]
                conn[side] = other.endswith("_fence") or other.endswith("_fence_gate")
            out[(x, y, z)] = st(name, waterlogged=False, **conn)
        self.blocks.update(out)


def pews(m, x0, x1, z0, z1, y, stair_block, aisle_x):
    """Rows of stair seats facing the altar at +z, every other row, leaving the aisle column free."""
    for z in range(z0, z1 + 1, 2):
        for x in range(x0, x1 + 1):
            if x != aisle_x:
                m.set(x, y, z, stairs(stair_block, "north"))


def hut(m):
    x, y, z = HUT
    m.set(x, y, z, st(HUT_BLOCK, facing="north"))


# ---------------------------------------------------------------- forms

def parish_church(th, level):
    """Nave and chancel (F18); level 4-5 add a bell tower; level 5 a wider nave with aisle columns (F40 cathedral-like)."""
    nave_w = {1: 7, 2: 7, 3: 9, 4: 9, 5: 11}[level]
    nave_l = {1: 9, 2: 11, 3: 13, 4: 13, 5: 17}[level]
    ch_w = {1: 0, 2: 5, 3: 5, 4: 5, 5: 7}[level]
    ch_l = {1: 0, 2: 3, 3: 4, 4: 4, 5: 5}[level]
    wall_h = {1: 5, 2: 5, 3: 6, 4: 6, 5: 7}[level]
    tower = level >= 4
    tower_h = {4: 13, 5: 16}.get(level, 0)
    w = nave_w + (3 if tower else 0)
    d = nave_l + ch_l
    roof_h = nave_w // 2 + 1
    h = max(wall_h + roof_h + 1, tower_h + 1)
    m = Model(w, h, d)
    stair_block, half_slab, full = ROOF_BLOCKS[th["roof"]]
    wall = st(th["wall"])
    frame = frame_state(th)
    m.fill(0, nave_w - 1, 0, 0, 0, nave_l - 1, st(th["base"]))
    m.fill(1, nave_w - 2, 0, 0, 1, nave_l - 2, st(th["floor"]))
    m.walls(0, nave_w - 1, 0, nave_l - 1, 1, wall_h - 1, wall, frame)
    m.clear(1, nave_w - 2, 1, wall_h - 1, 1, nave_l - 2)
    mid = nave_w // 2
    m.door(mid, 1, 0, th["door"])
    for z in range(2, nave_l - 2, 3):
        for x in (0, nave_w - 1):
            m.set(x, 2, z, st(th["window"]))
            m.set(x, 3, z, st(th["window"]))
    m.set(mid, wall_h - 2, 0, st(th["window"]))
    m.gable_z(0, nave_w - 1, 0, nave_l - 1, wall_h, th["roof"], wall)
    if ch_l:
        cx0 = (nave_w - ch_w) // 2
        cx1 = cx0 + ch_w - 1
        ch_h = wall_h - 1
        m.fill(cx0, cx1, 0, 0, nave_l - 1, d - 1, st(th["base"]))
        m.walls(cx0, cx1, nave_l - 1, d - 1, 1, ch_h - 1, wall, frame)
        m.clear(cx0 + 1, cx1 - 1, 1, ch_h - 1, nave_l - 1, d - 2)
        m.fill(cx0 + 1, cx1 - 1, 0, 0, nave_l - 1, d - 2, st(th["accent"]))
        m.gable_z(cx0, cx1, nave_l - 1, d - 1, ch_h, th["roof"], wall)
        # The nave's back gable keeps an arch into the chancel.
        m.clear(cx0 + 1, cx1 - 1, 1, ch_h - 1, nave_l - 1, nave_l - 1)
        altar_z = d - 2
        m.set(mid, 1, altar_z, st(th["accent"]))
        m.set(mid, 2, altar_z, candle(3))
        m.set(mid - 1, 1, altar_z, lantern())
        m.set(mid + 1, 1, altar_z, lantern())
    else:
        altar_z = nave_l - 2
        m.set(mid, 1, altar_z, st(th["accent"]))
        m.set(mid, 2, altar_z, candle(3))
    m.set(mid + 1 if nave_w > 7 else mid - 2, 1, altar_z - 2, st("minecraft:lectern", facing="north", has_book=False, powered=False))
    pews(m, 1, nave_w - 2, 3, nave_l - (5 if not ch_l else 4), 1, th["pew"], mid)
    if level == 5:
        for z in range(3, nave_l - 2, 3):
            for x in (2, nave_w - 3):
                m.fill(x, x, 1, wall_h - 1, z, z, frame)
    if tower:
        tx0 = nave_w
        m.fill(tx0, tx0 + 2, 0, 0, 0, 2, st(th["base"]))
        m.walls(tx0, tx0 + 2, 0, 2, 1, tower_h - 2, st(th["accent"]) if th["wall"].endswith("planks") else wall, frame)
        m.clear(tx0 + 1, tx0 + 1, 1, tower_h - 2, 1, 1)
        m.set(tx0 + 1, tower_h - 5, 1, st(full))
        m.set(tx0 + 1, tower_h - 4, 1, st("minecraft:bell", attachment="floor", facing="north", powered=False))
        for y in (tower_h - 4, tower_h - 3):
            m.set(tx0 + 1, y, 0, AIR)
            m.set(tx0 + 2, y, 1, AIR)
        m.fill(tx0, tx0 + 2, tower_h - 1, tower_h - 1, 0, 2, slab(half_slab))
        m.set(tx0 + 1, tower_h - 1, 1, st(full))
        m.door(tx0 + 1, 1, 0, th["door"])
    hut(m)
    return m


def hall_and_cult_house(th, level):
    """Hall (F77) with a small fenced cult house beside it (F79, F82, the Danish parallel)."""
    hw = {1: 7, 2: 7, 3: 9, 4: 9, 5: 11}[level]
    hl = {1: 11, 2: 13, 3: 15, 4: 17, 5: 19}[level]
    cult = level >= 2
    cw, cl = {2: (5, 5), 3: (5, 5), 4: (5, 7), 5: (7, 7)}.get(level, (0, 0))
    gap = 1
    yard = 1
    w = hw + ((gap + yard * 2 + cw) if cult else 0)
    d = hl
    h = 4 + hw // 2 + 2
    m = Model(w, h, d)
    wall = st(th["wall"])
    frame = frame_state(th)
    m.fill(0, hw - 1, 0, 0, 0, hl - 1, st(th["base"]))
    m.fill(1, hw - 2, 0, 0, 1, hl - 2, st(th["floor"]))
    m.walls(0, hw - 1, 0, hl - 1, 1, 3, wall, frame)
    m.clear(1, hw - 2, 1, 3, 1, hl - 2)
    for z in range(3, hl - 1, 4):
        for x in (0, hw - 1):
            m.fill(x, x, 1, 3, z, z, frame)
    mid = hw // 2
    m.door(mid, 1, 0, th["door"])
    m.gable_z(0, hw - 1, 0, hl - 1, 4, th["roof"], wall)
    # Central hearth (an unlit campfire) and benches along the long walls.
    for z in range(hl // 2 - 1, hl // 2 + 2):
        m.set(mid, 0, z, st("minecraft:stone_bricks"))
    m.set(mid, 1, hl // 2, st("minecraft:campfire", facing="north", lit=False, signal_fire=False, waterlogged=False))
    for z in range(3, hl - 2):
        m.set(1, 1, z, slab("minecraft:spruce_slab"))
        m.set(hw - 2, 1, z, slab("minecraft:spruce_slab"))
    m.set(mid, 1, hl - 2, st(th["accent"]))
    m.set(mid, 2, hl - 2, candle(2))
    if cult:
        fx0 = hw + gap
        fx1 = fx0 + cw + yard * 2 - 1
        fz0 = (hl - cl) // 2 - yard
        fz1 = fz0 + cl + yard * 2 - 1
        m.fill(fx0, fx1, 0, 0, fz0, fz1, st("minecraft:grass_block", snowy=False))
        for x in range(fx0, fx1 + 1):
            for z in (fz0, fz1):
                m.set(x, 1, z, st("minecraft:spruce_fence"))
        for z in range(fz0, fz1 + 1):
            for x in (fx0, fx1):
                m.set(x, 1, z, st("minecraft:spruce_fence"))
        gate_z = (fz0 + fz1) // 2
        m.set(fx0, 1, gate_z, st("minecraft:spruce_fence_gate", facing="east", in_wall=False, open=False, powered=False))
        hx0, hx1 = fx0 + yard, fx1 - yard
        hz0, hz1 = fz0 + yard, fz1 - yard
        m.fill(hx0, hx1, 0, 0, hz0, hz1, st(th["base"]))
        m.walls(hx0, hx1, hz0, hz1, 1, 2, wall, frame)
        m.clear(hx0 + 1, hx1 - 1, 1, 2, hz0 + 1, hz1 - 1)
        m.door(hx0, 1, (hz0 + hz1) // 2, th["door"], facing="east")
        m.gable_x(hx0, hx1, hz0, hz1, 3, th["roof"], wall)
        m.set(hx1 - 1, 1, (hz0 + hz1) // 2, st("minecraft:polished_andesite"))
        m.fences()
    hut(m)
    return m


def temple_and_shrine(th, level):
    """Buddhist main hall (hondo) and priests' quarters (kuri); from level 3 a shrine with worship hall (haiden),
    main hall (honden) and torii (F100-F104)."""
    hs = {1: 7, 2: 9, 3: 9, 4: 11, 5: 13}[level]
    kuri = level >= 2
    kw, kl = {2: (5, 5), 3: (5, 5), 4: (5, 7), 5: (7, 7)}.get(level, (0, 0))
    shrine = level >= 3
    w = hs + (1 + kw if kuri else 0) + (8 if shrine else 0)
    d = max(hs + 1, 13 if shrine else 0)
    h = 3 + 4 + hs // 2 + 2
    m = Model(w, h, d)
    wall = st(th["wall"])
    frame = frame_state(th)
    stone = st("minecraft:stone_bricks")
    # Main hall on a stone podium (y 0-1), steps at the front.
    m.fill(0, hs - 1, 0, 1, 1, hs, stone)
    m.fill(1, hs - 2, 1, 1, 2, hs - 1, st(th["floor"]))
    m.walls(1, hs - 2, 2, hs - 1, 2, 5, wall, frame)
    m.clear(2, hs - 3, 2, 5, 3, hs - 2)
    mid = hs // 2
    for x in range(mid - 1, mid + 2):
        m.set(x, 1, 0, stairs("minecraft:stone_brick_stairs", "south"))
        m.set(x, 0, 0, stone)
    m.door(mid, 2, 2, th["door"])
    for z in range(4, hs - 2, 2):
        m.set(1, 3, z, st(th["window"]))
        m.set(hs - 2, 3, z, st(th["window"]))
    m.gable_z(0, hs - 1, 1, hs, 6, th["roof"], wall)
    m.set(mid, 2, hs - 3, st(th["accent"]))
    m.set(mid, 3, hs - 3, lantern())
    m.set(mid - 1, 2, hs - 3, candle(2))
    m.set(mid + 1, 2, hs - 3, candle(2))
    # The hut keeps HUT = (1, 1, 1): a notch cut into the podium's front left corner.
    m.clear(1, 1, 1, 2, 1, 1)
    if kuri:
        kx0 = hs + 1
        m.fill(kx0, kx0 + kw - 1, 0, 0, 1, kl, stone)
        m.walls(kx0, kx0 + kw - 1, 1, kl, 1, 3, wall, frame)
        m.clear(kx0 + 1, kx0 + kw - 2, 1, 3, 2, kl - 1)
        m.fill(kx0 + 1, kx0 + kw - 2, 0, 0, 2, kl - 1, st(th["floor"]))
        m.door(kx0 + kw // 2, 1, 1, th["door"])
        m.gable_z(kx0, kx0 + kw - 1, 1, kl, 4, th["roof"], wall)
        m.set(kx0 + 1, 1, kl - 1, st("minecraft:barrel", facing="up", open=False))
    if shrine:
        sx0 = w - 7
        red = st("minecraft:red_terracotta")
        # Torii at the front of the shrine path.
        for x in (sx0 + 1, sx0 + 5):
            m.fill(x, x, 1, 4, 0, 0, red)
        m.fill(sx0, sx0 + 6, 5, 5, 0, 0, slab("minecraft:dark_oak_slab"))
        m.fill(sx0 + 1, sx0 + 5, 4, 4, 0, 0, red)
        m.fill(sx0 + 2, sx0 + 4, 3, 3, 0, 0, st("minecraft:dark_oak_planks"))
        m.fill(sx0 + 2, sx0 + 4, 0, 0, 0, 12, st("minecraft:gravel"))
        # Worship hall (haiden) and main hall (honden) behind it.
        m.fill(sx0 + 1, sx0 + 5, 0, 0, 4, 8, stone)
        m.walls(sx0 + 1, sx0 + 5, 4, 8, 1, 3, wall, frame)
        m.clear(sx0 + 2, sx0 + 4, 1, 3, 5, 7)
        m.fill(sx0 + 2, sx0 + 4, 0, 0, 5, 7, st(th["floor"]))
        m.clear(sx0 + 3, sx0 + 3, 1, 2, 4, 4)
        m.gable_z(sx0 + 1, sx0 + 5, 4, 8, 4, th["roof"], wall)
        m.fill(sx0 + 2, sx0 + 4, 0, 1, 10, 12, stone)
        m.walls(sx0 + 2, sx0 + 4, 10, 12, 2, 3, wall, frame)
        m.set(sx0 + 3, 2, 11, st("minecraft:polished_andesite"))
        m.gable_z(sx0 + 2, sx0 + 4, 10, 12, 4, th["roof"], wall)
    hut(m)
    return m


def mud_brick_shrine(th, level):
    """Small mud-brick shrine at levels 1-3; a walled precinct with a pylon gate, court, columned hall and sanctuary
    only at levels 4-5 (F116-F119: royal temples)."""
    mud = st("minecraft:mud_bricks")
    mud_slab = slab("minecraft:mud_brick_slab")
    sand = st("minecraft:smooth_sandstone")
    if level <= 3:
        sw, sl = {1: (5, 7), 2: (7, 9), 3: (9, 11)}[level]
        m = Model(sw, 6, sl)
        m.fill(0, sw - 1, 0, 0, 0, sl - 1, st("minecraft:packed_mud"))
        m.walls(0, sw - 1, 0, sl - 1, 1, 3, mud)
        m.clear(1, sw - 2, 1, 3, 1, sl - 2)
        m.flat_roof(0, sw - 1, 0, sl - 1, 4, mud, mud_slab)
        mid = sw // 2
        m.clear(mid, mid, 1, 2, 0, 0)
        if level >= 2:
            # Inner sanctuary: a cross wall with an opening near the back.
            for x in range(1, sw - 1):
                m.set(x, 1, sl - 4, mud)
                m.set(x, 2, sl - 4, mud)
                m.set(x, 3, sl - 4, mud)
            m.clear(mid, mid, 1, 2, sl - 4, sl - 4)
        m.set(mid, 1, sl - 2, st("minecraft:chiseled_sandstone"))
        m.set(mid, 2, sl - 2, candle(1))
        hut(m)
        return m
    pw, pl = {4: (15, 21), 5: (17, 25)}[level]
    m = Model(pw, 9, pl)
    m.fill(0, pw - 1, 0, 0, 0, pl - 1, st("minecraft:sandstone"))
    m.walls(0, pw - 1, 0, pl - 1, 1, 4, mud)
    mid = pw // 2
    # Pylon: two towers flanking the gate in the front wall.
    for x0 in (mid - 5, mid + 2):
        m.fill(x0, x0 + 3, 1, 7, 0, 1, sand)
    m.clear(mid - 1, mid + 1, 1, 4, 0, 1)
    m.fill(mid - 1, mid + 1, 5, 5, 0, 1, sand)
    # Court, columned hall and sanctuary on the axis.
    hall_z0 = pl // 2 - 1
    tw0, tw1 = 3, pw - 4
    m.walls(tw0, tw1, hall_z0, pl - 3, 1, 5, sand, st("minecraft:cut_sandstone"))
    m.clear(tw0 + 1, tw1 - 1, 1, 5, hall_z0 + 1, pl - 4)
    m.clear(mid - 1, mid + 1, 1, 3, hall_z0, hall_z0)
    m.flat_roof(tw0, tw1, hall_z0, pl - 3, 6, sand, slab("minecraft:smooth_sandstone_slab"))
    for z in range(hall_z0 + 2, pl - 7, 2):
        for x in (mid - 2, mid + 2):
            m.fill(x, x, 1, 5, z, z, st("minecraft:cut_sandstone"))
    sanct_z = pl - 7
    for x in range(tw0 + 1, tw1):
        m.fill(x, x, 1, 5, sanct_z, sanct_z, sand)
    m.clear(mid, mid, 1, 2, sanct_z, sanct_z)
    m.set(mid, 1, pl - 5, st("minecraft:chiseled_sandstone"))
    m.set(mid, 2, pl - 5, candle(2))
    for z in (3, 5):
        m.set(mid - 3, 1, z, st("minecraft:chiseled_sandstone"))
        m.set(mid + 3, 1, z, st("minecraft:chiseled_sandstone"))
    hut(m)
    return m


def sun_temple(th, level):
    """Courtyard temple: rectangular stone buildings round a court (F131, F132, F140), thatched roofs."""
    stone = st("minecraft:polished_andesite")
    thatch = st("minecraft:hay_block", axis="y")
    size = {1: (7, 9), 2: (11, 11), 3: (13, 13), 4: (15, 15), 5: (17, 17)}[level]
    w, d = size
    m = Model(w, 9, d)
    m.fill(0, w - 1, 0, 0, 0, d - 1, st("minecraft:stone_bricks"))
    if level == 1:
        m.walls(0, w - 1, 0, d - 1, 1, 3, stone)
        m.clear(1, w - 2, 1, 3, 1, d - 2)
        m.clear(w // 2, w // 2, 1, 2, 0, 0)
        m.fill(0, w - 1, 4, 4, 0, d - 1, thatch)
        m.fill(1, w - 2, 5, 5, 1, d - 2, thatch)
        m.set(w // 2, 1, d - 2, st("minecraft:chiseled_stone_bricks"))
        m.set(w // 2, 2, d - 2, candle(2))
        hut(m)
        return m
    # Enclosure wall round the court, one building on each side but the front (two at level 2).
    m.walls(0, w - 1, 0, d - 1, 1, 2, stone)
    mid = w // 2
    m.clear(mid - 1, mid + 1, 1, 2, 0, 0)
    depth = 4
    sides = ["back", "left"] + (["right"] if level >= 3 else [])
    for side in sides:
        if side == "back":
            x0, x1, z0, z1 = 1, w - 2, d - 1 - depth, d - 2
        elif side == "left":
            x0, x1, z0, z1 = 1, depth, 3, d - 2 - depth
        else:
            x0, x1, z0, z1 = w - 1 - depth, w - 2, 3, d - 2 - depth
        m.walls(x0, x1, z0, z1, 1, 3, stone)
        m.clear(x0 + 1, x1 - 1, 1, 3, z0 + 1, z1 - 1)
        if side == "back":
            m.clear(mid, mid, 1, 2, z0, z0)
            m.fill(x0, x1, 4, 4, z0, z1, thatch)
            m.fill(x0 + 1, x1 - 1, 5, 5, z0 + 1, z1 - 1, thatch)
            m.set(mid, 1, z1 - 1, st("minecraft:chiseled_stone_bricks"))
            m.set(mid, 2, z1 - 1, candle(3))
        else:
            door_x = x1 if side == "left" else x0
            m.clear(door_x, door_x, 1, 2, (z0 + z1) // 2, (z0 + z1) // 2)
            m.fill(x0, x1, 4, 4, z0, z1, thatch)
            m.fill(x0 + 1, x1 - 1, 5, 5, z0 + 1, z1 - 1, thatch)
    if level >= 4:
        # A front building beside the gate.
        m.walls(w - 1 - depth, w - 2, 1, 3 + (level - 4), 1, 3, stone)
        m.clear(w - depth, w - 3, 1, 3, 2, 2 + (level - 4))
        m.clear(w - 1 - depth, w - 1 - depth, 1, 2, 2, 2)
        m.fill(w - 1 - depth, w - 2, 4, 4, 1, 3 + (level - 4), thatch)
    # The court: paved, with a stone basin at its centre from level 3.
    if level >= 3:
        cz = (3 + d - 2 - depth) // 2
        m.set(mid, 0, cz, st("minecraft:chiseled_stone_bricks"))
        m.set(mid, 1, cz, st("minecraft:cauldron"))
    hut(m)
    return m


def temenos(th, level):
    """Temple in a precinct (temenos) with the altar outside, in front of the entrance (F158)."""
    pw, pl = {1: (9, 13), 2: (11, 15), 3: (13, 19), 4: (15, 21), 5: (17, 25)}[level]
    tw, tl = {1: (5, 7), 2: (7, 9), 3: (7, 11), 4: (9, 13), 5: (11, 15)}[level]
    peristyle = level >= 4
    m = Model(pw, 6 + tw // 2 + 2, pl)
    stone = st("minecraft:smooth_sandstone")
    column = st("minecraft:cut_sandstone")
    capital = st("minecraft:chiseled_sandstone")
    m.fill(0, pw - 1, 0, 0, 0, pl - 1, st("minecraft:sandstone"))
    # Low precinct wall with a gate.
    m.walls(0, pw - 1, 0, pl - 1, 1, 1, st("minecraft:cut_sandstone"))
    mid = pw // 2
    m.clear(mid - 1, mid + 1, 1, 1, 0, 0)
    # The altar stands outside the temple, before its door.
    altar_z = 3
    m.fill(mid - 1, mid + 1, 1, 1, altar_z, altar_z, st("minecraft:smooth_stone"))
    m.set(mid, 2, altar_z, candle(1))
    # The temple on a stepped platform at the back of the precinct.
    tx0 = (pw - tw) // 2
    tx1 = tx0 + tw - 1
    tz0 = pl - 1 - tl
    tz1 = pl - 2
    m.fill(tx0, tx1, 1, 1, tz0, tz1, stone)
    cella_x0, cella_x1 = (tx0 + 1, tx1 - 1) if peristyle else (tx0, tx1)
    cella_z0 = tz0 + (3 if peristyle else 2)
    cella_z1 = tz1 - (1 if peristyle else 0)
    m.walls(cella_x0, cella_x1, cella_z0, cella_z1, 2, 4, stone)
    m.clear(cella_x0 + 1, cella_x1 - 1, 2, 4, cella_z0 + 1, cella_z1 - 1)
    m.clear(mid, mid, 2, 3, cella_z0, cella_z0)
    # Porch columns (in antis) or a full colonnade round the cella.
    cols = []
    if peristyle:
        for x in range(tx0, tx1 + 1, 2):
            cols += [(x, tz0), (x, tz1)]
        for z in range(tz0, tz1 + 1, 2):
            cols += [(tx0, z), (tx1, z)]
    else:
        cols = [(x, tz0) for x in sorted({cella_x0, cella_x1, mid - 2, mid + 2}) if cella_x0 <= x <= cella_x1]
    for (x, z) in cols:
        if m.get(x, 2, z) == AIR:
            m.fill(x, x, 2, 3, z, z, column)
            m.set(x, 4, z, capital)
    roof_x0, roof_x1 = tx0, tx1
    m.fill(roof_x0, roof_x1, 5, 5, tz0, tz1, stone)
    m.gable_z(roof_x0, roof_x1, tz0, tz1, 6, "minecraft:brick", stone)
    m.set(mid, 2, cella_z1 - 1, st("minecraft:chiseled_sandstone"))
    m.set(mid, 3, cella_z1 - 1, candle(2))
    for x in range(tx0, tx1 + 1):
        if m.get(x, 1, tz0 - 1) == AIR:
            m.set(x, 1, tz0 - 1, stairs("minecraft:smooth_sandstone_stairs", "south"))
    hut(m)
    return m


def pyramid_and_plaza(th, level):
    """Temple-pyramid on a plaza with stelae (F178, F180): stepped tiers, a stairway projecting from the front up to a
    shrine room on the top tier."""
    ps = {1: 9, 2: 11, 3: 13, 4: 15, 5: 17}[level]
    base = {1: 5, 2: 7, 3: 9, 4: 9, 5: 11}[level]
    tiers = {1: 1, 2: 2, 3: 2, 4: 3, 5: 4}[level]
    plaza_front = tiers + 3
    w = ps
    d = plaza_front + base + 1
    top_y = 1 + 2 * tiers
    h = top_y + 5
    m = Model(w, h, d)
    stone = st("minecraft:stone_bricks")
    mossy = st("minecraft:mossy_stone_bricks")
    carved = st("minecraft:chiseled_stone_bricks")
    m.fill(0, w - 1, 0, 0, 0, d - 1, st("minecraft:smooth_stone"))
    x0 = (w - base) // 2
    z0 = plaza_front
    mid = w // 2
    for t in range(tiers):
        m.fill(x0 + t, x0 + base - 1 - t, 1 + 2 * t, 2 + 2 * t, z0 + t, z0 + base - 1 - t, stone if t % 2 == 0 else mossy)
    # Stairway: one step up for each block forward, its last step against the top tier's front face.
    last_z = z0 + tiers - 2
    steps = 2 * tiers
    for i in range(steps):
        y = 1 + i
        z = last_z - (steps - 1 - i)
        for x in range(mid - 1, mid + 2):
            if y > 1:
                m.fill(x, x, 1, y - 1, z, z, stone)
            m.set(x, y, z, stairs("minecraft:stone_brick_stairs", "south"))
            if y + 1 <= top_y:
                m.clear(x, x, y + 1, top_y, z, z)
    # Shrine room on the top tier, behind a landing.
    tx0, tx1 = x0 + tiers - 1, x0 + base - tiers
    sx0, sx1 = max(tx0, mid - 2), min(tx1, mid + 2)
    sz0, sz1 = z0 + tiers, z0 + base - tiers
    m.walls(sx0, sx1, sz0, sz1, top_y, top_y + 2, carved)
    m.clear(sx0 + 1, sx1 - 1, top_y, top_y + 2, sz0 + 1, sz1 - 1)
    m.clear(mid, mid, top_y, top_y + 1, sz0, sz0)
    m.fill(sx0, sx1, top_y + 3, top_y + 3, sz0, sz1, slab("minecraft:stone_brick_slab"))
    m.set(mid, top_y, sz1 - 1, candle(2))
    # Stelae on the plaza.
    stelae = [(2, 2)] + ([(w - 3, 2)] if level >= 3 else []) + ([(2, d - 3), (w - 3, d - 3)] if level == 5 else [])
    for (x, z) in stelae:
        if m.get(x, 1, z) == AIR:
            m.fill(x, x, 1, 3, z, z, carved)
    hut(m)
    return m


def mosque(th, level):
    """Prayer hall with mihrab and minbar (F206); portico and minaret; medrese cells and an ablution fountain at
    level 5 (kulliye pieces, F216, F218). Aniconic decoration only (R-R14). The qibla wall is the back wall."""
    hw = {1: 7, 2: 9, 3: 11, 4: 13, 5: 13}[level]
    hl = {1: 7, 2: 9, 3: 11, 4: 11, 5: 13}[level]
    portico = level >= 3
    court = 4 if portico else 0
    minaret = level >= 2
    cells = level == 5
    w = hw + (3 if minaret else 0) + (5 if cells else 0)
    d = court + hl + 1
    h = 18 if minaret else 10
    m = Model(w, h, d)
    wall = st("minecraft:smooth_sandstone")
    trim = st("minecraft:cut_sandstone")
    m.fill(0, w - 1, 0, 0, 0, d - 1, st("minecraft:sandstone"))
    z0 = court
    z1 = court + hl - 1
    wall_h = 4 if level <= 2 else 5
    m.walls(0, hw - 1, z0, z1, 1, wall_h, wall, trim)
    m.clear(1, hw - 2, 1, wall_h, z0 + 1, z1 - 1)
    m.fill(1, hw - 2, 0, 0, z0 + 1, z1 - 1, st("minecraft:smooth_sandstone"))
    mid = hw // 2
    m.door(mid, 1, z0, th["door"])
    for z in range(z0 + 2, z1 - 1, 2):
        m.set(0, 3, z, st(th["window"]))
        m.set(hw - 1, 3, z, st(th["window"]))
    # Mihrab: a niche in the qibla (back) wall, closed behind by an extra block.
    m.set(mid, 1, z1, AIR)
    m.set(mid, 2, z1, AIR)
    m.set(mid, 1, z1 + 1, st("minecraft:chiseled_sandstone"))
    m.set(mid, 2, z1 + 1, st("minecraft:chiseled_sandstone"))
    m.set(mid, 3, z1 + 1, trim)
    m.set(mid - 1, 3, z1, st("minecraft:chiseled_sandstone"))
    m.set(mid + 1, 3, z1, st("minecraft:chiseled_sandstone"))
    # Minbar: a stair rising towards the qibla wall, right of the mihrab.
    for i, z in enumerate(range(z1 - 3, z1)):
        m.set(mid + 2, 1, z, stairs("minecraft:dark_oak_stairs", "south") if i < 2 else st("minecraft:dark_oak_planks"))
    m.set(mid + 2, 2, z1 - 1, slab("minecraft:dark_oak_slab"))
    # Carpets as prayer rows (plain colours, no images).
    for z in range(z0 + 2, z1 - 3, 2):
        for x in range(1, hw - 1):
            if m.get(x, 1, z) == AIR:
                m.set(x, 1, z, st("minecraft:red_carpet"))
    # Roof and dome.
    m.flat_roof(0, hw - 1, z0, z1, wall_h + 1, wall, slab("minecraft:smooth_sandstone_slab"))
    if level >= 2:
        r = (min(hw, hl) - 3) // 2
        m.stepped_dome(mid, (z0 + z1) // 2, r, wall_h + 2, st("minecraft:smooth_sandstone"), st("minecraft:chiseled_sandstone"))
    if portico:
        # Portico columns in front of the hall, a forecourt before it.
        for x in range(0, hw, 2):
            m.fill(x, x, 1, 3, z0 - 2, z0 - 2, trim)
        m.fill(0, hw - 1, 4, 4, z0 - 2, z0 - 1, slab("minecraft:smooth_sandstone_slab"))
        for x in range(0, hw):
            m.set(x, 4, z0 - 1, wall)
    if minaret:
        mx = hw + 1
        mz = z0 if portico else 0
        top = wall_h + 8 + (level - 2)
        m.fill(mx - 1, mx + 1, top - 2, top - 2, mz - 1 if mz > 0 else mz, mz + 1, slab("minecraft:smooth_sandstone_slab", "top"))
        m.fill(mx, mx, 1, top, mz, mz, wall)
        m.set(mx, top + 1, mz, st("minecraft:chiseled_sandstone"))
    if cells:
        cx0 = hw + 3
        for i in range(3):
            cz0 = z0 + i * 4
            m.walls(cx0, cx0 + 4, cz0, cz0 + 4, 1, 3, wall, trim)
            m.clear(cx0 + 1, cx0 + 3, 1, 3, cz0 + 1, cz0 + 3)
            m.clear(cx0, cx0, 1, 2, cz0 + 2, cz0 + 2)
            m.flat_roof(cx0, cx0 + 4, cz0, cz0 + 4, 4, wall)
        # Ablution fountain in the forecourt.
        m.set(hw // 2, 1, 1, st("minecraft:water_cauldron", level=3))
    hut(m)
    return m


FORMS = {
    "parish_church": parish_church,
    "hall_and_cult_house": hall_and_cult_house,
    "temple_and_shrine": temple_and_shrine,
    "mud_brick_shrine": mud_brick_shrine,
    "sun_temple": sun_temple,
    "temenos": temenos,
    "pyramid_and_plaza": pyramid_and_plaza,
    "mosque": mosque,
}


# ---------------------------------------------------------------- minimal NBT writer (as gen_blueprints.py)

class Byte(int): pass
class Short(int): pass
class Int(int): pass
class IntArray(list): pass


class NbtList(list):
    def __init__(self, tag_type, items):
        super().__init__(items)
        self.tag_type = tag_type


def tag_type(v):
    if isinstance(v, Byte): return 1
    if isinstance(v, Short): return 2
    if isinstance(v, Int): return 3
    if isinstance(v, str): return 8
    if isinstance(v, NbtList): return 9
    if isinstance(v, dict): return 10
    if isinstance(v, IntArray): return 11
    raise TypeError(f"untyped NBT value {v!r}")


def write_payload(out, v):
    t = tag_type(v)
    if t == 1: out.write(struct.pack(">b", v))
    elif t == 2: out.write(struct.pack(">h", v))
    elif t == 3: out.write(struct.pack(">i", v))
    elif t == 8:
        b = v.encode("utf-8")
        out.write(struct.pack(">H", len(b))); out.write(b)
    elif t == 9:
        out.write(struct.pack(">b", v.tag_type))
        out.write(struct.pack(">i", len(v)))
        for item in v:
            write_payload(out, item)
    elif t == 10:
        for k, item in v.items():
            out.write(struct.pack(">b", tag_type(item)))
            kb = k.encode("utf-8")
            out.write(struct.pack(">H", len(kb))); out.write(kb)
            write_payload(out, item)
        out.write(b"\x00")
    elif t == 11:
        out.write(struct.pack(">i", len(v)))
        for i in v:
            out.write(struct.pack(">i", i))


def nbt_bytes(root):
    out = io.BytesIO()
    out.write(b"\x0a"); out.write(struct.pack(">H", 0))
    write_payload(out, root)
    return gzip.compress(out.getvalue(), mtime=0)


def pos(x, y, z):
    return {"x": Int(x), "y": Int(y), "z": Int(z)}


def folder(form):
    return form.replace("_", "")


def pack_dir(theme):
    return "temples_" + theme


def pack_name(theme):
    return "Colony Nations Temples: " + THEME_NAMES[theme]


def path_of(form, level):
    return f"religion/{folder(form)}/{SCHEMATIC}{level}.blueprint"


def blueprint(theme, form, level, m):
    w, h, d = m.w, m.h, m.d
    palette, index = [], {}
    for key in [AIR] + sorted(set(m.blocks.values())):
        if key not in index:
            index[key] = len(palette)
            palette.append(key)
    flat = []
    for y in range(h):
        for z in range(d):
            for x in range(w):
                flat.append(index[m.get(x, y, z)])
    if len(flat) % 2:
        flat.append(0)
    ints = IntArray()
    for i in range(0, len(flat), 2):
        v = (flat[i] << 16) | flat[i + 1]
        ints.append(v - (1 << 32) if v >= (1 << 31) else v)
    pal = NbtList(10, [])
    for name, props in palette:
        entry = {"Name": name}
        if props:
            entry["Properties"] = {k: v for k, v in props}
        pal.append(entry)
    hx, hy, hz = HUT
    path = path_of(form, level)
    pack = pack_name(theme)
    hut_te = {
        "id": HUT_TE,
        "x": Short(hx), "y": Short(hy), "z": Short(hz),
        "type": HUT_TE,
        "pack": pack,
        "path": path,
        "blueprintDataProvider": {
            "schematicName": f"{SCHEMATIC}{level}",
            "corner1": pos(-hx, -hy, -hz),
            "corner2": pos(w - 1 - hx, h - 1 - hy, d - 1 - hz),
            "pack": pack,
            "path": path,
            "posTagMap": NbtList(10, []),
        },
    }
    root = {
        "version": Byte(1),
        "size_x": Short(w), "size_y": Short(h), "size_z": Short(d),
        "palette": pal,
        "blocks": ints,
        "tile_entities": NbtList(10, [hut_te]),
        "entities": NbtList(10, []),
        "required_mods": NbtList(8, ["minecolonies", "colonynations"]),
        "name": f"{SCHEMATIC}{level}.blueprint",
        "architects": NbtList(8, ["Colony Nations generator"]),
        "mcversion": Int(MC_DATA_VERSION),
        "optional_data": {"structurize": {"primary_offset": pos(hx, hy, hz)}},
    }
    return nbt_bytes(root)


# ---------------------------------------------------------------- checks

def check_rules(theme, form, models):
    prev = None
    for level in LEVELS:
        m = models[level]
        where = f"{theme}/{form}/{SCHEMATIC}{level}"
        if m.get(*HUT)[0] != HUT_BLOCK:
            raise SystemExit(f"{where}: no hut at {HUT}")
        huts = [p for p, s in m.blocks.items() if s[0] == HUT_BLOCK]
        if len(huts) != 1:
            raise SystemExit(f"{where}: {len(huts)} huts")
        for (x, y, z), (name, _props) in m.blocks.items():
            if not (name.startswith("minecraft:") or name == HUT_BLOCK):
                raise SystemExit(f"{where}: block {name} is not vanilla")
        if prev is not None and (m.w < prev.w or m.d < prev.d or m.h < prev.h):
            raise SystemExit(f"{where}: size {m.w}x{m.h}x{m.d} smaller than level {level - 1} ({prev.w}x{prev.h}x{prev.d})")
        # The hut's own cell and the cell above it stay free of walls so the hut is reachable.
        if m.get(HUT[0], HUT[1] + 1, HUT[2]) != AIR:
            raise SystemExit(f"{where}: the hut is walled in above")
        if m.get(HUT[0], HUT[1] - 1, HUT[2]) == AIR:
            raise SystemExit(f"{where}: the hut floats")
        prev = m


# ---------------------------------------------------------------- packs

def icon_png(colour):
    """16x16 icon: a simple gable house in the theme's colour. Our own pixels, no third-party asset."""
    size = 16
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            roof = 2 <= y <= 7 and abs(x - 7.5) <= y - 1
            body = 8 <= y <= 13 and 3 <= x <= 12
            door = 10 <= y <= 13 and 7 <= x <= 8
            if door:
                row += bytes((60, 40, 25))
            elif roof:
                row += bytes((110, 50, 40))
            elif body:
                row += bytes(colour)
            else:
                row += bytes((150, 190, 220))
        rows.append(bytes(row))
    raw = b"".join(rows)

    def chunk(kind, payload):
        return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


ICON_COLOURS = {
    "valeborn": (176, 140, 90), "northfolk": (120, 90, 60), "stonehold": (140, 140, 140),
    "sunreach": (220, 205, 150), "jadecourt": (150, 110, 70),
}


def pack_json(theme):
    forms = [f for f, themes in FORM_THEMES.items() if theme in themes]
    desc = ("Colony Nations temples (Religion, spec 07), culture theme " + THEME_NAMES[theme] + ": "
            + "; ".join(FORM_NOTES[f] for f in forms)
            + ". Layouts follow the documented forms; sizes and materials are game choices. Sources: Colony Nations "
              "docs/religion/historical-basis.md. Generated by tools/blueprints/gen_temples.py.")
    lines = [
        "{",
        f'  "name": "{pack_name(theme)}",',
        '  "icon": "icon.png",',
        '  "authors": ["Colony Nations generator"],',
        f'  "desc": "{desc}",',
        '  "mods": ["structurize", "minecolonies", "colonynations"],',
        '  "version": "1",',
        '  "pack-format": "1"',
        "}",
        "",
    ]
    return "\n".join(lines).encode("utf-8")


def outputs():
    files = {}
    for theme in THEMES:
        base = pack_dir(theme)
        files[f"{base}/pack.json"] = pack_json(theme)
        files[f"{base}/icon.png"] = icon_png(ICON_COLOURS[theme])
        for form, themes in FORM_THEMES.items():
            if theme not in themes:
                continue
            models = {level: FORMS[form](THEMES[theme], level) for level in LEVELS}
            check_rules(theme, form, models)
            for level in LEVELS:
                files[f"{base}/{path_of(form, level)}"] = blueprint(theme, form, level, models[level])
    return files


def canonical(rel, data):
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


def main(argv):
    root = pathlib.Path(argv[1] if len(argv) > 1 else ".")
    check = "--check" in argv
    target = root / "src/main/resources/blueprints/colonynations"
    files = outputs()
    bad = []
    for rel, data in files.items():
        f = target / rel
        if check:
            if not f.exists() or canonical(rel, f.read_bytes()) != canonical(rel, data):
                bad.append(rel)
        else:
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(data)
    if check:
        # Files in our own temples_* packs that the generator no longer writes are out of date too. Other packs under
        # blueprints/colonynations/ (Outposts' walls/, gen_walls.py) belong to other generators and are left alone.
        if target.exists():
            for pack in target.glob("temples_*"):
                for f in pack.rglob("*"):
                    if f.is_file() and f.relative_to(target).as_posix() not in files:
                        bad.append(f.relative_to(target).as_posix())
        for b in bad:
            print("OUT OF DATE", b)
        print(f"checked {len(files)} files, {len(bad)} out of date")
        return 1 if bad else 0
    blueprints = sum(1 for r in files if r.endswith(".blueprint"))
    print(f"wrote {len(files)} files ({blueprints} blueprints) to {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
