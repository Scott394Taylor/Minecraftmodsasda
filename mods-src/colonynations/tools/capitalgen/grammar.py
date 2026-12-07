"""Capitals Phase 3 part 2, generator step 3 (docs/capitals/design.md 8.2): the shape grammar.

A building is a list of parts, each with the level it is added at, placed in the frame of its largest level (5).
Level L is every part whose level is <= L; parts are never moved or resized between levels, so an upgrade reads as
growth (8.2 step 3) and the required blocks of level L stay where they were (V6).

Part kinds:
- box: a rectangular building of one or more storeys (foundation and floor, walls with framed corners, windows, a
  door, a roof); options: an arcade (loggia) on one side of the ground storey, a patterned upper facade, a framed
  ("multiple-jamb") door, eaves;
- round: the same on a circular plan (door on its side, cone or dome roof);
- yard: an open court: floor, a low wall and a gate, no roof;
- platform: a solid raised platform with broad stairs on one side; parts with y = its height stand on it;
- pond: water in a rim, inside a yard.

The grammar writes roles, not blocks: a cell holds (role, shape, ...) and materialize() turns it into a block with
the building's Look (blocks.py). Roof shapes come from one height map per roof (gable, hip, cone, dome, flat), each
column filled from its lowest neighbour's height up to its own, so every roof block is joined by faces to the walls
(V1) without a solid attic.
"""

import math

from model import AIR, Model, state

SIDES = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}
OPPOSITE = {"north": "south", "south": "north", "west": "east", "east": "west"}


class Part:
    def __init__(self, name, level, x, z, w, d, kind="box", y=0, storeys=1, storey_h=4, roof="gable", door=None,
                 windows=3, arcade=None, pattern=None, living=False, jamb=False, eaves=True, dome_ratio=1.0,
                 colonnade=False, crest=False, gate=None, wall_h=3, items=True, well=False):
        self.name, self.level, self.kind = name, level, kind
        self.x, self.z, self.w, self.d, self.y = x, z, w, d, y
        self.storeys, self.storey_h = storeys, storey_h
        self.roof, self.door, self.windows = roof, door, windows
        self.arcade, self.pattern, self.living, self.jamb = arcade, pattern, living, jamb
        self.eaves = eaves and roof in ("gable", "hip")
        self.dome_ratio, self.colonnade, self.crest = dome_ratio, colonnade, crest
        self.gate, self.wall_h, self.items, self.well = gate, wall_h, items, well
        if roof == "tiers":
            self.eaves = True

    # Geometry -----------------------------------------------------------------------------------------------------

    def footprint(self):
        if self.kind == "round":
            r = (self.w - 1) / 2.0
            cx, cz = self.x + r, self.z + r
            out = set()
            for x in range(self.x, self.x + self.w):
                for z in range(self.z, self.z + self.d):
                    if (x - cx) ** 2 + (z - cz) ** 2 <= r * r + r:
                        out.add((x, z))
            return out
        return {(x, z) for x in range(self.x, self.x + self.w) for z in range(self.z, self.z + self.d)}

    def perimeter(self, fp=None):
        fp = fp if fp is not None else self.footprint()
        return {(x, z) for (x, z) in fp if any((x + dx, z + dz) not in fp for dx, dz in SIDES.values())}

    def top(self):
        """The y of the last wall course."""
        if self.kind in ("yard", "pond"):
            return self.y + self.wall_h
        if self.kind == "platform":
            return self.y + self.storey_h - 1
        return self.y + self.storeys * self.storey_h - 1

    def side_cells(self, side):
        """Perimeter cells on one side, in order along it (corners excluded)."""
        x0, x1, z0, z1 = self.x, self.x + self.w - 1, self.z, self.z + self.d - 1
        if side == "north":
            return [(x, z0) for x in range(x0 + 1, x1)]
        if side == "south":
            return [(x, z1) for x in range(x0 + 1, x1)]
        if side == "west":
            return [(x0, z) for z in range(z0 + 1, z1)]
        return [(x1, z) for z in range(z0 + 1, z1)]

    def door_cell(self):
        """(x, z) of the main door in the perimeter, or None."""
        if self.door is None:
            return None
        if self.kind == "round":
            r = (self.w - 1) // 2
            cx, cz = self.x + r, self.z + r
            dx, dz = SIDES[self.door]
            return (cx + dx * r, cz + dz * r)
        cells = self.side_cells(self.door)
        return cells[len(cells) // 2]

    def is_corner(self, x, z):
        return self.kind != "round" and x in (self.x, self.x + self.w - 1) and z in (self.z, self.z + self.d - 1)


class Shell:
    """Role cells of one level in the level-5 frame, plus what the layout needs."""

    def __init__(self):
        self.cells = {}          # (x, y, z) -> role tuple
        self.columns = set()     # (x, z) columns that belong to the building (air there is cleared, else kept)
        self.entrances = []      # outside cells in front of the main door (walkable)
        self.reserved = set()    # interior cells no item may take (door fronts, ladders, arcade)
        self.rooms = []          # (part, ground y, set of interior (x, z)) for item slots
        self.doorways = []       # (x, y, z) door/doorway cells

    def set(self, x, y, z, role):
        self.cells[(x, y, z)] = role
        self.columns.add((x, z))

    def clear(self, x, y, z):
        self.cells.pop((x, y, z), None)
        self.columns.add((x, z))


# Roofs ------------------------------------------------------------------------------------------------------------

def _heights(part, fp):
    """Height of the roof surface over each column, by roof kind (0 = the eave line)."""
    x0, x1, z0, z1 = part.x, part.x + part.w - 1, part.z, part.z + part.d - 1
    h = {}
    if part.roof == "gable":
        along_x = part.w >= part.d
        for (x, z) in fp:
            h[(x, z)] = min(z - z0, z1 - z) if along_x else min(x - x0, x1 - x)
    elif part.roof in ("hip", "tiers"):
        for (x, z) in fp:
            h[(x, z)] = min(x - x0, x1 - x, z - z0, z1 - z)
    elif part.roof == "dome" and part.kind == "box":
        # A dome over the circle inscribed in the box; the corners outside it are a flat roof.
        r = (min(part.w, part.d) - 1) / 2.0
        cx, cz = part.x + (part.w - 1) / 2.0, part.z + (part.d - 1) / 2.0
        for (x, z) in fp:
            rad = math.sqrt((x - cx) ** 2 + (z - cz) ** 2)
            h[(x, z)] = 0 if rad > r + 0.5 else \
                max(0, int(round(math.sqrt(max(0.0, (r + 0.5) ** 2 - rad * rad)) * part.dome_ratio)))
    elif part.roof in ("cone", "dome"):
        r = (part.w - 1) / 2.0
        cx, cz = part.x + r, part.z + r
        for (x, z) in fp:
            rad = math.sqrt((x - cx) ** 2 + (z - cz) ** 2)
            if part.roof == "cone":
                h[(x, z)] = max(0, int(math.floor(r - rad + 0.5)))
            else:
                h[(x, z)] = max(0, int(round(math.sqrt(max(0.0, (r + 0.5) ** 2 - rad * rad)) * part.dome_ratio)))
    else:  # flat
        for c in fp:
            h[c] = 0
    return h


def _roof(shell, part, fp, base_y):
    """Columns filled from min(own, lowest neighbour) to own height; the top cell is stairs where the column has
    exactly one lower side (facing up the slope), a slab on a one-row ridge, else a full block."""
    h = _heights(part, fp)
    if part.eaves:
        ring = set()
        for (x, z) in fp:
            for dx, dz in SIDES.values():
                n = (x + dx, z + dz)
                if n not in fp:
                    ring.add(n)
        h = {c: v + 1 for c, v in h.items()}
        along_x = part.w >= part.d
        for (x, z) in ring:
            h[(x, z)] = 0
            if part.roof == "gable":
                # The verge over a gable end follows the slope of the end column next to it.
                end = (x + 1, z) if (x + 1, z) in fp else (x - 1, z) if (x - 1, z) in fp else None
                if not along_x:
                    end = (x, z + 1) if (x, z + 1) in fp else (x, z - 1) if (x, z - 1) in fp else None
                if end is not None and ((along_x and part.z <= z < part.z + part.d) or
                                        (not along_x and part.x <= x < part.x + part.w)):
                    h[(x, z)] = h[end]
        base_y -= 1
    cols = set(h)
    for (x, z), hv in sorted(h.items()):
        lower = []
        lo = hv
        for side, (dx, dz) in SIDES.items():
            n = (x + dx, z + dz)
            nh = h.get(n, -1)
            lo = min(lo, max(nh, 0) if n in cols else 0)   # at the roof's edge the column reaches down to the wall
            slope_side = side in (("north", "south") if part.w >= part.d else ("east", "west"))
            if nh < hv and (part.roof != "gable" or slope_side):
                lower.append(side)
        for y in range(base_y + lo, base_y + hv):
            shell.set(x, y, z, ("roof", "full"))
        if len(lower) == 1:
            role = ("roof", "stairs", OPPOSITE[lower[0]], "bottom")
        elif len(lower) == 2 and set(lower) in ({"north", "south"}, {"east", "west"}) and part.roof == "gable":
            role = ("roof", "slab", "bottom")
        else:
            role = ("roof", "full")
        shell.set(x, base_y + hv, z, role)
    # Gable ends: wall up to the roof line on the two short sides.
    if part.roof == "gable":
        along_x = part.w >= part.d
        ends = [(part.x, z) for z in range(part.z, part.z + part.d)] + \
               [(part.x + part.w - 1, z) for z in range(part.z, part.z + part.d)] if along_x else \
               [(x, part.z) for x in range(part.x, part.x + part.w)] + \
               [(x, part.z + part.d - 1) for x in range(part.x, part.x + part.w)]
        for (x, z) in ends:
            hv = h[(x, z)]
            top_y = base_y + hv
            start = part.top() + 1
            for y in range(start, top_y):
                shell.set(x, y, z, ("wall", "full"))
    if part.crest:
        # Pierced roof crest along the long axis (holy_lordship, C236): every other block of a 3-high wall left open.
        along_x = part.w >= part.d
        y0 = base_y + max(h.values()) + 1
        if along_x:
            zc = part.z + part.d // 2
            run = [(x, zc) for x in range(part.x + 1, part.x + part.w - 1)]
        else:
            xc = part.x + part.w // 2
            run = [(xc, z) for z in range(part.z + 1, part.z + part.d - 1)]
        for i, (x, z) in enumerate(run):
            shell.set(x, y0, z, ("wall", "full"))
            shell.set(x, y0 + 2, z, ("wall", "full"))
            if i % 2 == 0:
                shell.set(x, y0 + 1, z, ("wall", "full"))
    return h


# Parts ------------------------------------------------------------------------------------------------------------

def _box(shell, part):
    fp = part.footprint()
    per = part.perimeter(fp)
    y0, top = part.y, part.top()
    for (x, z) in fp:
        shell.set(x, y0, z, ("foundation", "full") if (x, z) in per else ("floor", "full"))
        for y in range(y0 + 1, top + 1):
            if (x, z) in per:
                if part.is_corner(x, z):
                    shell.set(x, y, z, ("frame", "log", "y"))
                else:
                    shell.set(x, y, z, ("wall", "full"))
            elif (y - y0) % part.storey_h == 0:
                shell.set(x, y, z, ("floor", "full"))
            else:
                shell.clear(x, y, z)
    # Windows: every `windows` cells on each side, one per storey at the storey's second course.
    if part.windows and part.kind == "box":
        for side in SIDES:
            cells = part.side_cells(side)
            axis = "x" if side in ("north", "south") else "z"
            for i, (x, z) in enumerate(cells):
                if i == 0 or i == len(cells) - 1 or i % part.windows != part.windows // 2:
                    continue
                for s in range(part.storeys):
                    shell.set(x, y0 + s * part.storey_h + 2, z, ("window", axis))
    elif part.windows and part.kind == "round":
        r = (part.w - 1) // 2
        cx, cz = part.x + r, part.z + r
        for (x, z) in sorted(per):
            if (x == cx) != (z == cz) and (x, z) != part.door_cell():
                axis = "z" if x != cx else "x"
                for s in range(part.storeys):
                    shell.set(x, y0 + s * part.storey_h + 2, z, ("window", axis))
    # Patterned upper facade (merchant_republic, C96: a diamond pattern of coloured stone on the upper storey).
    if part.pattern == "diamond":
        for side in SIDES:
            for i, (x, z) in enumerate(part.side_cells(side)):
                for y in range(y0 + part.storey_h + 1, top + 1):
                    role = shell.cells.get((x, y, z))
                    if role and role[0] == "wall" and ((i + y) % 4 == 0 or (i - y) % 4 == 0):
                        shell.set(x, y, z, ("wall2", "full"))
    # Arcade (loggia) on one side of the ground storey: pillars every other cell, a corridor two deep behind it and an
    # inner wall with the door (merchant_republic, C96).
    if part.arcade:
        side = part.arcade
        cells = part.side_cells(side)
        mid = len(cells) // 2
        dx, dz = SIDES[OPPOSITE[side]]
        for i, (x, z) in enumerate(cells):
            for y in range(y0 + 1, y0 + part.storey_h):
                if (i - mid) % 2 == 1:   # pillars between openings; the middle bay is open (the way in)
                    shell.set(x, y, z, ("frame", "log", "y"))
                elif y == y0 + part.storey_h - 1:
                    shell.set(x, y, z, ("trim", "slab", "top"))
                else:
                    shell.clear(x, y, z)
            shell.set(x, y0, z, ("floor", "full"))
            # Corridor floor and the inner wall three cells in.
            for k in (1, 2):
                shell.reserved.add((x + dx * k, y0 + 1, z + dz * k))
            wx, wz = x + dx * 3, z + dz * 3
            for y in range(y0 + 1, y0 + part.storey_h):
                shell.set(wx, y, wz, ("wall", "full"))
        # Inner door in the middle of the inner wall.
        mx, mz = cells[len(cells) // 2]
        ix, iz = mx + dx * 3, mz + dz * 3
        shell.set(ix, y0 + 1, iz, ("door", side, "lower"))
        shell.set(ix, y0 + 2, iz, ("door", side, "upper"))
        shell.doorways.append((ix, y0 + 1, iz))
        shell.reserved.add((ix + dx, y0 + 1, iz + dz))
        shell.reserved.add((ix - dx, y0 + 1, iz - dz))
    # Interior colonnade (polis Tholos, C120: "an interior collonade").
    if part.colonnade and part.kind == "round":
        r = (part.w - 1) / 2.0
        cx, cz = part.x + r, part.z + r
        ring = r - 2.5
        for (x, z) in sorted(fp):
            rad = math.sqrt((x - cx) ** 2 + (z - cz) ** 2)
            if abs(rad - ring) < 0.5 and (x + z) % 2 == 0:
                for y in range(y0 + 1, top + 1):
                    shell.set(x, y, z, ("frame", "log", "y"))
                shell.reserved.add((x, y0 + 1, z))
    # Tiered eaves (shogunate keep, C166: a five-storey keep): a ring of roof stairs outside the wall at every storey.
    if part.roof == "tiers" and part.kind == "box":
        for s_ in range(1, part.storeys):
            y = y0 + s_ * part.storey_h
            for side, (dx, dz) in SIDES.items():
                for (x, z) in part.side_cells(side):
                    shell.set(x + dx, y, z + dz, ("roof", "stairs", OPPOSITE[side], "bottom"))
            for cx_ in (part.x - 1, part.x + part.w):
                for cz_ in (part.z - 1, part.z + part.d):
                    shell.set(cx_, y, cz_, ("roof", "slab", "bottom"))
            for (x, z) in ((part.x, part.z - 1), (part.x + part.w - 1, part.z - 1), (part.x, part.z + part.d),
                           (part.x + part.w - 1, part.z + part.d), (part.x - 1, part.z), (part.x - 1, part.z + part.d - 1),
                           (part.x + part.w, part.z), (part.x + part.w, part.z + part.d - 1)):
                shell.set(x, y, z, ("roof", "slab", "bottom"))
    # Piers in a box (sultanate Bedesten, C154: "a brick dome sitting on 8 pedestals"): eight pillars on the ring three
    # cells in, at its corners and the middles of its sides.
    if part.colonnade and part.kind == "box":
        xa, xb, za, zb = part.x + 3, part.x + part.w - 4, part.z + 3, part.z + part.d - 4
        xm, zm = (xa + xb) // 2, (za + zb) // 2
        for (x, z) in ((xa, za), (xm, za), (xb, za), (xa, zm), (xb, zm), (xa, zb), (xm, zb), (xb, zb)):
            for y in range(y0 + 1, y0 + part.storey_h):
                shell.set(x, y, z, ("frame", "log", "y"))
            for dx, dz in list(SIDES.values()) + [(0, 0)]:
                shell.reserved.add((x + dx, y0 + 1, z + dz))
    # A well: water in the middle of the floor (ecclesiastical_principality, C24: "the well house with a cistern").
    if part.well:
        wx, wz = part.x + part.w // 2, part.z + part.d // 2
        shell.set(wx, y0, wz, ("water",))
        for dx, dz in list(SIDES.values()) + [(0, 0)]:
            shell.reserved.add((wx + dx, y0 + 1, wz + dz))
    # Ladder in the first inside corner for upper storeys.
    if part.storeys > 1 and part.kind == "box" and not part.arcade:
        lx, lz = part.x + 1, part.z + 1
        for y in range(y0 + 1, top):
            shell.set(lx, y, lz, ("ladder", "east"))
        shell.reserved.update({(lx, y0 + 1, lz), (lx + 1, y0 + 1, lz), (lx, y0 + 1, lz + 1)})
    _roof(shell, part, fp, top + 1)
    # Main door.
    dc = part.door_cell()
    if dc is not None and part.door != part.arcade:
        _door(shell, part, dc, part.door)
    if part.arcade:
        # Entrances: the middle of the arcade, outside.
        cells = part.side_cells(part.arcade)
        mx, mz = cells[len(cells) // 2]
        dx, dz = SIDES[part.arcade]
        _apron(shell, mx + dx, y0, mz + dz)
        shell.entrances.append((mx + dx, y0 + 1, mz + dz))
    room = {(x, z) for (x, z) in fp if (x, z) not in per}
    for s in range(part.storeys if part.kind == "box" else 1):
        if s == 0:
            shell.rooms.append((part, y0 + 1, room))
    return fp


def _apron(shell, x, y0, z):
    shell.set(x, y0, z, ("foundation", "full"))
    shell.clear(x, y0 + 1, z)
    shell.clear(x, y0 + 2, z)


def _door(shell, part, cell, side):
    x, z = cell
    y0 = part.y
    shell.set(x, y0 + 1, z, ("door", side, "lower"))
    shell.set(x, y0 + 2, z, ("door", side, "upper"))
    shell.doorways.append((x, y0 + 1, z))
    dx, dz = SIDES[side]
    ox, oz = x + dx, z + dz
    _apron(shell, ox, y0, oz)
    shell.entrances.append((ox, y0 + 1, oz))
    shell.reserved.add((x - dx, y0 + 1, z - dz))
    if part.jamb:
        # A framed doorway (sapa_empire, C204: "multiple-jammed doors"): one more frame of trim blocks outside the door.
        px, pz = (1, 0) if side in ("north", "south") else (0, 1)
        for y in range(y0 + 1, y0 + 4):
            shell.set(ox + px, y, oz + pz, ("trim", "full"))
            shell.set(ox - px, y, oz - pz, ("trim", "full"))
        shell.set(ox, y0 + 3, oz, ("trim", "full"))
        shell.set(ox + px, y0, oz + pz, ("foundation", "full"))
        shell.set(ox - px, y0, oz - pz, ("foundation", "full"))


def _yard(shell, part):
    fp = part.footprint()
    per = part.perimeter(fp)
    y0 = part.y
    for (x, z) in fp:
        shell.set(x, y0, z, ("foundation", "full"))
        for y in range(y0 + 1, y0 + part.wall_h + 1):
            if (x, z) in per:
                if y == y0 + part.wall_h:
                    shell.set(x, y, z, ("trim", "slab", "bottom"))
                else:
                    shell.set(x, y, z, ("frame", "log", "y") if part.is_corner(x, z) else ("wall", "full"))
            else:
                shell.clear(x, y, z)
    if part.gate:
        cells = part.side_cells(part.gate)
        mid = len(cells) // 2
        dx, dz = SIDES[part.gate]
        for (x, z) in cells[mid - 1: mid + 1]:
            for y in range(y0 + 1, y0 + part.wall_h + 1):
                shell.clear(x, y, z)
            shell.set(x, y0, z, ("foundation", "full"))
            _apron(shell, x + dx, y0, z + dz)
        gx, gz = cells[mid]
        shell.entrances.append((gx + dx, y0 + 1, gz + dz))
    return fp


def _platform(shell, part):
    """A solid platform part.storey_h high with broad stairs (width part.windows) in front on part.door's side."""
    fp = part.footprint()
    hgt = part.storey_h
    for (x, z) in fp:
        for y in range(part.y, part.y + hgt):
            shell.set(x, y, z, ("foundation", "full"))
    side = part.door or "south"
    cells = part.side_cells(side)
    mid = len(cells) // 2
    half = max(1, part.windows // 2)
    run = cells[max(0, mid - half): mid + half + 1]
    dx, dz = SIDES[side]
    for (x, z) in run:
        for k in range(hgt):
            sx, sz = x + dx * (hgt - k), z + dz * (hgt - k)
            for y in range(part.y, part.y + k):
                shell.set(sx, y, sz, ("foundation", "full"))
            shell.set(sx, part.y + k, sz, ("trim", "stairs", OPPOSITE[side], "bottom"))
    mx, mz = cells[mid]
    ex, ez = mx + dx * (hgt + 1), mz + dz * (hgt + 1)
    _apron(shell, ex, part.y, ez)
    shell.entrances.append((ex, part.y + 1, ez))
    return fp


def _pond(shell, part):
    fp = part.footprint()
    per = part.perimeter(fp)
    for (x, z) in fp:
        if (x, z) in per:
            shell.set(x, part.y, z, ("trim", "slab", "bottom"))
            shell.set(x, part.y - 1, z, ("foundation", "full")) if part.y > 0 else None
        else:
            shell.set(x, part.y, z, ("water",))
        shell.clear(x, part.y + 1, z)
    return fp


def _connect(shell, a, b, present):
    """A doorway (two high) through the wall two boxes share, in the middle of the shared run; none if they share
    fewer than 3 cells in a straight line or stand at different heights."""
    if a.kind != b.kind or a.kind not in ("box", "yard") or a.y != b.y:
        return
    pa, pb = a.perimeter(), b.perimeter()
    shared = sorted(pa & pb)
    shared = [c for c in shared if not a.is_corner(*c) and not b.is_corner(*c)]
    if len(shared) < 3:
        return
    xs = {c[0] for c in shared}
    zs = {c[1] for c in shared}
    if len(xs) != 1 and len(zs) != 1:
        return
    x, z = shared[len(shared) // 2]
    y0 = a.y
    for y in (y0 + 1, y0 + 2):
        shell.clear(x, y, z)
    shell.set(x, y0, z, ("floor", "full"))
    shell.doorways.append((x, y0 + 1, z))
    for dx, dz in SIDES.values():
        shell.reserved.add((x + dx, y0 + 1, z + dz))


def build(parts, level):
    """The role shell of one level: parts of level <= L, in order; then doorways between touching boxes."""
    shell = Shell()
    present = [p for p in parts if p.level <= level]
    rank = {"platform": 0, "yard": 1, "pond": 2, "box": 3, "round": 3}
    present = sorted(present, key=lambda p: rank[p.kind])  # stable: grounds first, then buildings in list order
    for p in present:
        if p.kind in ("box", "round"):
            _box(shell, p)
        elif p.kind == "yard":
            _yard(shell, p)
        elif p.kind == "platform":
            _platform(shell, p)
        elif p.kind == "pond":
            _pond(shell, p)
    # Interiors again (a later roof or eave never fills an earlier room), then the doorways.
    for p in present:
        if p.kind not in ("box", "round"):
            continue
        fp = p.footprint()
        per = p.perimeter(fp)
        for (x, z) in fp:
            if (x, z) in per:
                continue
            for y in range(p.y + 1, p.top() + 1):
                role = shell.cells.get((x, y, z))
                if role is not None and role[0] == "roof":
                    shell.clear(x, y, z)
    for i, a in enumerate(present):
        for b in present[i + 1:]:
            _connect(shell, a, b, present)
    return shell


def materialize(shell, look, frame):
    """Blocks from roles (step 5). frame = (w, h, d) of the level-5 frame; returns a Model in that frame."""
    w, h, d = frame
    m = Model(w, h, d)
    for (x, y, z), role in shell.cells.items():
        kind = role[0]
        if kind in ("foundation", "wall", "wall2", "floor"):
            st = look[kind].full()
        elif kind == "frame":
            st = look["frame"].full(axis=role[2]) if role[1] == "log" else look["frame"].full()
        elif kind in ("roof", "trim"):
            mat = look[kind]
            if role[1] == "stairs":
                st = mat.stairs(role[2], role[3])
            elif role[1] == "slab":
                st = mat.slab(role[2])
            else:
                st = mat.full()
        elif kind == "window":
            st = look.window(role[1])
        elif kind == "door":
            st = look.door(role[1], role[2])
        elif kind == "ladder":
            st = state("minecraft:ladder", facing=role[1], waterlogged="false")
        elif kind == "water":
            st = state("minecraft:water", level="0")
        elif kind == "block":
            st = role[1]
        else:
            raise ValueError(f"unknown role {role}")
        if st is not None and st != AIR:
            m.set(x, y, z, st)
    m.entrances = list(shell.entrances)
    return m
