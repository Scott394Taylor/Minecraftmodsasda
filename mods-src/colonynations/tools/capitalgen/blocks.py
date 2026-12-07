"""Capitals Phase 3 part 2, generator step 5 (docs/capitals/design.md 8.2): materials and block shapes.

A palette role (palette.py) offers candidate blocks; the generator picks one per role and building, deterministically
(8.5), and asks this module for the shapes it needs: a full block, stairs, a slab, a log, a window, a door, a light.

Every block this module returns is attested: its name appears, with the same property names, in the blueprints of
MineColonies 1.1.1420's own style packs (attested.json, written by extract_palettes.py from every pack of the pinned jar
and checked in CI). That is how the generator avoids inventing block names (CLAUDE.md). The table below only maps a
material's full block to the "<base>_stairs" and "<base>_slab" names; a shape whose name is not attested is not used
(the full block or the fallback material is used instead).
"""

import json
import os

from model import state

HERE = os.path.dirname(os.path.abspath(__file__))

# Full block of each stairs/slab base name (vanilla naming: "<base>_stairs", "<base>_slab").
WOODS = ("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "bamboo", "crimson", "warped")
FULL_OF_BASE = {w: f"{w}_planks" for w in WOODS}
FULL_OF_BASE.update({
    "cobblestone": "cobblestone", "mossy_cobblestone": "mossy_cobblestone", "stone": "stone",
    "stone_brick": "stone_bricks", "mossy_stone_brick": "mossy_stone_bricks", "brick": "bricks",
    "mud_brick": "mud_bricks", "sandstone": "sandstone", "red_sandstone": "red_sandstone",
    "smooth_sandstone": "smooth_sandstone", "smooth_red_sandstone": "smooth_red_sandstone", "quartz": "quartz_block",
    "smooth_quartz": "smooth_quartz", "andesite": "andesite", "polished_andesite": "polished_andesite",
    "diorite": "diorite", "polished_diorite": "polished_diorite", "granite": "granite",
    "polished_granite": "polished_granite", "cobbled_deepslate": "cobbled_deepslate",
    "polished_deepslate": "polished_deepslate", "deepslate_brick": "deepslate_bricks",
    "deepslate_tile": "deepslate_tiles", "blackstone": "blackstone", "polished_blackstone": "polished_blackstone",
    "polished_blackstone_brick": "polished_blackstone_bricks", "nether_brick": "nether_bricks",
    "red_nether_brick": "red_nether_bricks", "end_stone_brick": "end_stone_bricks", "prismarine": "prismarine",
    "prismarine_brick": "prismarine_bricks", "dark_prismarine": "dark_prismarine", "purpur": "purpur_block",
    "tuff": "tuff", "polished_tuff": "polished_tuff", "tuff_brick": "tuff_bricks",
})
BASE_OF_FULL = {full: base for base, full in FULL_OF_BASE.items()}

NOT_FULL_PARTS = ("_stairs", "_slab", "_wall", "_fence", "fence_gate", "pane", "glass", "_door", "trapdoor", "torch",
                  "lantern", "carpet", "button", "pressure_plate", "sign", "banner", "bed", "path", "farmland",
                  "leaves", "chest", "barrel", "rail", "ladder", "bars", "chain", "snow", "water", "lava", "grass_block",
                  "sand", "gravel", "concrete_powder", "head", "skull", "pot", "candle", "slime", "honey", "scaffold")

# The fallback of design 8.2 step 5, by role (a material name or block).
FALLBACK = {"foundation": "minecraft:cobblestone", "wall": "minecraft:oak_planks", "floor": "minecraft:oak_planks",
            "frame": "minecraft:oak_log", "roof": "spruce", "trim": "spruce", "window": "minecraft:glass_pane",
            "door": "minecraft:oak_door", "light": "minecraft:lantern", "decoration": "minecraft:oak_planks"}

_ATTESTED = None


def attested():
    """{block name: [property names]} from attested.json."""
    global _ATTESTED
    if _ATTESTED is None:
        with open(os.path.join(HERE, "palettes", "attested.json"), "r", encoding="utf-8") as fh:
            _ATTESTED = json.load(fh)["blocks"]
    return _ATTESTED


def is_attested(st):
    """The block name is attested and every property it sets is one the attested block has."""
    props = attested().get(st[0])
    return props is not None and all(k in props for k, _v in st[1])


def mc(name):
    return name if ":" in name else "minecraft:" + name


def base_of(name):
    """The stairs/slab base of a block name (oak for oak_stairs, oak_slab or oak_planks), or None."""
    short = name.split(":", 1)[1] if ":" in name else name
    for suffix in ("_stairs", "_slab"):
        if short.endswith(suffix) and short[: -len(suffix)] in FULL_OF_BASE:
            return short[: -len(suffix)]
    return BASE_OF_FULL.get(short)


def full_ok(name):
    """A plain full block usable for foundation, wall and floor: attested, no properties or only an axis."""
    if not name.startswith("minecraft:"):
        return False
    props = attested().get(name)
    if props is None or any(p for p in props if p != "axis"):
        return False
    return not any(p in name for p in NOT_FULL_PARTS)


class Material:
    """The blocks of one role: full, stairs, slab, log axis and the rest, as attested."""

    def __init__(self, role, name):
        self.role = role
        self.name = name
        base = base_of(name)
        self.base = base
        if base is not None:
            self.full_name = mc(FULL_OF_BASE[base])
        else:
            self.full_name = name
        self.has_axis = "axis" in attested().get(self.full_name, [])

    def full(self, axis="y"):
        if self.has_axis:
            return state(self.full_name, axis=axis)
        return state(self.full_name)

    def stairs(self, facing, half="bottom"):
        if self.base is not None:
            st = state(mc(self.base + "_stairs"), facing=facing, half=half, shape="straight", waterlogged="false")
            if is_attested(st):
                return st
        return self.full()

    def slab(self, kind="bottom"):
        if self.base is not None:
            st = state(mc(self.base + "_slab"), type=kind, waterlogged="false")
            if is_attested(st):
                return st
        return self.full()


def usable(role, name):
    """Can this candidate serve the role? (Vanilla only; Domum Ornamentum is left for a later part, D-C33.)"""
    if not name.startswith("minecraft:") or name not in attested():
        return False
    if role in ("foundation", "wall", "floor", "decoration"):
        return full_ok(name)
    if role == "frame":
        return full_ok(name) and ("_log" in name or "_wood" in name or "pillar" in name)
    if role in ("roof", "trim"):
        b = base_of(name)
        return b is not None and full_ok(mc(FULL_OF_BASE[b])) and mc(b + "_stairs") in attested() \
            and mc(b + "_slab") in attested()
    if role == "window":
        return "glass" in name
    if role == "door":
        return name.endswith("_door") and "trapdoor" not in name
    if role == "light":
        return name in ("minecraft:wall_torch", "minecraft:torch", "minecraft:lantern", "minecraft:soul_lantern")
    return False


def pick(role, palette, r):
    """The role's material for one building: a weighted pick among the usable candidates (f as weight), else the
    fallback. Exactly one random draw when there are candidates, none otherwise (same on every run)."""
    cands = [c for c in palette["roles"].get(role, {}).get("candidates", []) if usable(role, c["block"])]
    if cands:
        name = r.weighted([c["block"] for c in cands], [c["f"] for c in cands])
    else:
        fb = FALLBACK[role]
        name = mc(FULL_OF_BASE[fb]) if fb in FULL_OF_BASE else fb
    if role in ("roof", "trim"):
        return Material(role, mc(FULL_OF_BASE[base_of(name)]))
    return Material(role, name)


class Look:
    """The materials of one building (all levels share them, so an upgrade keeps its look)."""

    ROLES = ("foundation", "wall", "frame", "roof", "floor", "trim", "window", "door", "light")

    def __init__(self, palette, r, hints=None):
        self.m = {role: pick(role, palette, r) for role in self.ROLES}
        # A second wall material for patterned facades (the next usable wall candidate, else the trim's full block).
        walls = [c["block"] for c in palette["roles"].get("wall", {}).get("candidates", []) if usable("wall", c["block"])]
        alt = [w for w in walls if w != self.m["wall"].name]
        self.m["wall2"] = Material("wall", alt[0]) if alt else Material("wall", self.m["trim"].full_name)
        for role, name in (hints or {}).items():
            # A documented material (archetype "materials"), used only when attested as a plain full block.
            if full_ok(name):
                self.m[role] = Material(role, name)

    def __getitem__(self, role):
        return self.m[role]

    # Shapes ------------------------------------------------------------------------------------------------------

    def window(self, axis):
        name = self.m["window"].name
        if name.endswith("pane"):
            along_x = axis == "x"
            return state(name, east=str(along_x).lower(), west=str(along_x).lower(),
                         north=str(not along_x).lower(), south=str(not along_x).lower(), waterlogged="false")
        return state(name)

    def door(self, facing, half):
        return state(self.m["door"].name, facing=facing, half=half, hinge="left", open="false", powered="false")

    def torch_like(self):
        """Wall torches when the pack lights with torches (soul torches are not used: their light level was not read)."""
        return "torch" in self.m["light"].name and "soul" not in self.m["light"].name

    def wall_light(self, facing):
        return state("minecraft:wall_torch", facing=facing)

    def hanging_light(self):
        soul = "soul" in self.m["light"].name
        return state("minecraft:soul_lantern" if soul else "minecraft:lantern", hanging="true", waterlogged="false")
