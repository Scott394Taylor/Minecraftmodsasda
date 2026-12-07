"""Capitals Phase 3: a building model, block light and walkable paths (docs/capitals/design.md 8.2 steps 4-6, 8.3).

A Model is a box of w x h x d cells; a cell holds a block state (name, properties) or nothing (air). It also carries
what the validation needs: the hut anchor, entrances, work points, rack and bed positions, and Domum Ornamentum
texture data.

Block facts used here, for the blocks the generator places (vanilla Minecraft 1.21.1 values; the generator places
nothing outside these tables, and anything unknown is treated as an opaque full block, which can only ask for more
light, never less):
- light emission: torch and wall torch 14, lantern, glowstone and sea lantern 15, soul lantern 10 (Minecraft Wiki
  "Light", table of light-emitting blocks, https://minecraft.wiki/w/Light, read 2026-12-07);
- block light "decreases by one for each meter (block) of taxicab distance from the light source", spreading by flood
  fill (same page);
- most hostile mobs need "a block light level of 0 to spawn" (same page, the current Java Edition text). The 1.21.1
  game source itself was not read (R-C29), so the light target is a parameter (LIGHT_TARGET, default 1).
"""

from collections import deque

AIR = ("minecraft:air", ())
LIGHT_TARGET = 1

EMISSION = {
    "minecraft:torch": 14, "minecraft:wall_torch": 14, "minecraft:lantern": 15, "minecraft:soul_lantern": 10,
    "minecraft:glowstone": 15, "minecraft:sea_lantern": 15,
}
# Blocks light passes through (without loss beyond the 1 per step). Air is matched by is_air(), never by a name part:
# "air" is inside "stairs".
TRANSPARENT_PARTS = ("glass", "pane", "torch", "lantern", "_door", "trapdoor", "_fence", "fence_gate", "carpet",
                     "_bed", "ladder", "_button", "pressure_plate", "flower_pot", "chain", "iron_bars", "rail",
                     "blocksubstitution")
# Blocks a citizen walks through (doors open for them).
PASSABLE_PARTS = ("torch", "_door", "carpet", "_button", "pressure_plate", "rail", "blocksubstitution")
# Blocks that need a neighbour to hold them, and which side: "below", "above" or "behind" (opposite of facing).
ATTACHED = {"minecraft:torch": "below", "minecraft:wall_torch": "behind", "minecraft:lantern": "below_or_above",
            "minecraft:soul_lantern": "below_or_above", "_door": "below", "carpet": "below",
            "minecraft:ladder": "behind"}
FACING = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}


def state(name, **props):
    return (name, tuple(sorted(props.items())))


def props_of(st):
    return dict(st[1])


def is_air(st):
    return st is None or st[0] in ("minecraft:air", "minecraft:cave_air")


def transparent(st):
    return is_air(st) or any(p in st[0] for p in TRANSPARENT_PARTS)


def passable(st):
    if is_air(st):
        return True
    name = st[0]
    if name.endswith("_door") and props_of(st).get("half") in ("lower", "upper"):
        return True
    return any(p in name for p in PASSABLE_PARTS)


def solid(st):
    """Holds what stands on it: not air, not passable, not a lantern and not water."""
    return not is_air(st) and not passable(st) and "lantern" not in st[0] and st[0] != "minecraft:water"


def attach_rule(name):
    if name in ATTACHED:
        return ATTACHED[name]
    if name.endswith("_door"):
        return ATTACHED["_door"]
    if name.endswith("carpet"):
        return ATTACHED["carpet"]
    return None


def emission(st):
    if is_air(st):
        return 0
    return EMISSION.get(st[0], 0)


class Model:
    def __init__(self, w, h, d):
        self.w, self.h, self.d = w, h, d
        self.blocks = {}
        self.textures = {}
        self.anchor = None
        self.hut = None
        self.entrances = []
        self.work_points = []
        self.racks = []
        self.beds = []

    def inside(self, x, y, z):
        return 0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d

    def get(self, x, y, z):
        if not self.inside(x, y, z):
            return None
        return self.blocks.get((x, y, z), AIR)

    def set(self, x, y, z, st, texture=None):
        if not self.inside(x, y, z):
            raise ValueError(f"block outside the model at {x},{y},{z}")
        if is_air(st):
            self.blocks.pop((x, y, z), None)
            self.textures.pop((x, y, z), None)
            return
        self.blocks[(x, y, z)] = st
        if texture:
            self.textures[(x, y, z)] = texture
        else:
            self.textures.pop((x, y, z), None)

    # ------------------------------------------------------------------ light (8.3)

    def block_light(self):
        """Block light per cell after propagation (cells outside the model are dark)."""
        light = {}
        queue = deque()
        for pos, st in self.blocks.items():
            e = emission(st)
            if e > 0:
                light[pos] = e
                queue.append(pos)
        while queue:
            x, y, z = queue.popleft()
            lv = light[(x, y, z)]
            if lv <= 1:
                continue
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                n = (x + dx, y + dy, z + dz)
                if not self.inside(*n) or not transparent(self.get(*n)):
                    continue
                if light.get(n, 0) < lv - 1:
                    light[n] = lv - 1
                    queue.append(n)
        return light

    # ------------------------------------------------------------------ paths (8.3)

    def walkable(self, x, y, z):
        """A citizen can stand at (x, y, z): solid below, the cell and the one above passable."""
        if not self.inside(x, y, z) or y < 1:
            return False
        below = self.get(x, y - 1, z)
        head = self.get(x, y + 1, z) if y + 1 < self.h else AIR
        return solid(below) and passable(self.get(x, y, z)) and passable(head)

    def roofed(self, x, y, z):
        return any(solid(self.get(x, yy, z)) for yy in range(y + 2, self.h))

    def reachable(self, starts):
        """Walkable cells reached from the start cells (4 directions, one block up or down)."""
        seen = set(p for p in starts if self.walkable(*p))
        queue = deque(seen)
        while queue:
            x, y, z = queue.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (0, 1, -1):
                    n = (x + dx, y + dy, z + dz)
                    if n in seen or not self.walkable(*n):
                        continue
                    if dy == 1 and y + 2 < self.h and not passable(self.get(x, y + 2, z)):
                        continue
                    if dy == -1 and not passable(self.get(x + dx, y + 1, z + dz)):
                        continue
                    seen.add(n)
                    queue.append(n)
        return seen

    def interior_cells(self):
        """Walkable cells under a roof."""
        out = []
        for y in range(1, self.h):
            for z in range(self.d):
                for x in range(self.w):
                    if self.walkable(x, y, z) and self.roofed(x, y, z):
                        out.append((x, y, z))
        return out

    # ------------------------------------------------------------------ support (V1)

    def supported(self, pos, st):
        """An attached block has its holder."""
        x, y, z = pos
        name = st[0]
        rule = attach_rule(name)
        if rule is None:
            return True
        if name.endswith("_door") and props_of(st).get("half") == "upper":
            below = self.get(x, y - 1, z)
            return below is not None and below[0] == name
        if rule == "below":
            return solid(self.get(x, y - 1, z) or AIR)
        if rule == "below_or_above":
            hanging = props_of(st).get("hanging") == "true"
            return solid(self.get(x, y + 1, z) or AIR) if hanging else solid(self.get(x, y - 1, z) or AIR)
        if rule == "behind":
            fx, fy, fz = FACING[props_of(st).get("facing", "north")]
            return solid(self.get(x - fx, y - fy, z - fz) or AIR)
        return True

    def floating(self):
        """Blocks not held: unsupported attached blocks, and solid blocks not joined by faces to the ground layer."""
        out = []
        ground = set(p for p, st in self.blocks.items() if p[1] == 0 and not is_air(st))
        seen = set(ground)
        queue = deque(ground)
        while queue:
            x, y, z = queue.popleft()
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                n = (x + dx, y + dy, z + dz)
                if n in seen or n not in self.blocks:
                    continue
                seen.add(n)
                queue.append(n)
        for pos, st in sorted(self.blocks.items()):
            if pos not in seen or not self.supported(pos, st):
                out.append(pos)
        return out
