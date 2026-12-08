"""Capitals Phase 3 part 2, generator step 4 (docs/capitals/design.md 8.2, 8.3): what goes inside.

On a materialized level (a Model in the level-5 frame) this places the hut block, the work blocks, racks and beds of
the level (huts.py), keeping every item placed at an earlier level where it was (V6), then adds lights until every
walkable cell under a roof has block light >= LIGHT_TARGET (V3).

Rules (game choices, design 15.6):
- the hut stands in the main part, two cells in from the main door and one to the side, facing the door;
- an item stands on a floor cell against a wall, facing into the room; the cell in front of it stays free and must be
  reached from an entrance (V4); a bed is two cells, head against the wall, and its free cell is in front of its foot;
- no item takes a cell next to a door or doorway, the arcade's corridor, a ladder or a colonnade;
- new items of a level go first into the parts added most recently (beds first into living parts), in an order
  shuffled by the level's random numbers;
- lights: the darkest cell (first in y, z, x order) gets a wall torch on the nearest wall within 6 blocks at head
  height when the pack lights with torches, else (or when no wall is near) a lantern hanging under the ceiling; a cell
  with room for neither (a doorway) is lit from the nearest interior cell, within 4 blocks, that has.
"""

import huts as H
from grammar import OPPOSITE, SIDES
from model import LIGHT_TARGET, is_air, state


class Placed:
    def __init__(self, kind, cells, front):
        self.kind, self.cells, self.front = kind, cells, front   # cells: {(x, y, z): state}


def _shuffle(items, r):
    items = list(items)
    for i in range(len(items) - 1, 0, -1):
        j = r.next_int(i + 1)
        items[i], items[j] = items[j], items[i]
    return items


def hut_place(main, shell):
    """(position, facing, front) of the hut in the main part."""
    side = main.door if not main.arcade else main.arcade
    dx, dz = SIDES[side]
    if main.arcade:
        cells = main.side_cells(main.arcade)
        mx, mz = cells[len(cells) // 2]
        door = (mx - dx * 3, mz - dz * 3)
    else:
        door = main.door_cell()
    px, pz = (1, 0) if side in ("north", "south") else (0, 1)
    hx, hz = door[0] - dx * 2 + px, door[1] - dz * 2 + pz
    pos = (hx, main.y + 1, hz)
    front = (hx + dx, main.y + 1, hz + dz)
    return pos, side, front


def _slots(shell, parts_present, taken):
    """Candidate wall slots per room: (part, cell, inward side)."""
    out = []
    for part, gy, room in shell.rooms:
        if not part.items or part not in parts_present:
            continue
        per = part.perimeter()
        for (x, z) in sorted(room):
            if (x, gy, z) in shell.reserved or (x, gy, z) in taken:
                continue
            for side, (dx, dz) in SIDES.items():
                if (x - dx, z - dz) in per:
                    out.append((part, (x, gy, z), side))
                    break
    return out


def _free(m, shell, cell, taken):
    return is_air(m.get(*cell)) and cell not in taken and m.walkable(*cell)


def place_items(m, shell, hut, level, parts_present, main, earlier, r):
    """Puts earlier items back, then adds this level's; returns the full list of Placed (or raises ValueError)."""
    placed = list(earlier)
    taken = set()
    for p in placed:
        for c, st in p.cells.items():
            if not is_air(m.get(*c)):
                raise ValueError(f"item cell {c} of an earlier level is taken at level {level}")
            m.set(*c, st)
            taken.add(c)
        taken.add(p.front)
    if not any(p.kind == "hut" for p in placed):
        pos, facing, front = hut_place(main, shell)
        st = state(H.hut_block(hut), facing=facing)
        if not is_air(m.get(*pos)) or not m.walkable(*front):
            raise ValueError(f"hut spot {pos} not free")
        m.set(*pos, st)
        placed.append(Placed("hut", {pos: st}, front))
        taken.update({pos, front})
    spec = H.HUTS[hut]
    i = level - 1
    want = {"work": spec["workers"][i], "rack": spec["racks"][i], "bed": spec["beds"][i]}
    have = {k: sum(1 for p in placed if p.kind == k) for k in want}
    order = sorted(parts_present, key=lambda p: -p.level)
    for kind in ("work", "rack", "bed"):
        need = want[kind] - have[kind]
        if need <= 0:
            continue
        slots = _slots(shell, parts_present, taken)
        ranked = []
        for rank, part in enumerate(order):
            first = (kind == "bed" and part.living)
            for s in slots:
                if s[0] is part:
                    ranked.append((0 if first else 1, rank, s))
        ranked.sort(key=lambda t: (t[0], t[1]))
        groups = {}
        for g in ranked:
            groups.setdefault((g[0], g[1]), []).append(g[2])
        candidates = []
        for key in sorted(groups):
            candidates.extend(_shuffle(groups[key], r))
        for part, cell, side in candidates:
            if need <= 0:
                break
            dx, dz = SIDES[side]
            if cell in taken:
                continue
            x, y, z = cell
            if kind == "bed":
                foot = (x + dx, y, z + dz)
                front = (x + 2 * dx, y, z + 2 * dz)
                if foot in shell.reserved or not _free(m, shell, foot, taken) or not _free(m, shell, front, set()):
                    continue
                if not _free(m, shell, cell, taken):
                    continue
                name = H.BED.get(hut, "minecraft:white_bed")
                facing = OPPOSITE[side]
                cells = {cell: state(name, facing=facing, occupied="false", part="head"),
                         foot: state(name, facing=facing, occupied="false", part="foot")}
            else:
                front = (x + dx, y, z + dz)
                if not _free(m, shell, cell, taken) or not _free(m, shell, front, set()):
                    continue
                if kind == "work":
                    st = H.work_state(H.work_block(hut, sum(1 for q in placed if q.kind == "work")), side)
                else:
                    st = state(H.RACK, facing=side, variant="blockrackemptysingle")
                cells = {cell: st}
            for c, st in cells.items():
                m.set(*c, st)
            item = Placed(kind, cells, front)
            fronts = [p.front for p in placed] + [front]
            reach = m.reachable(m.entrances)
            if all(f in reach for f in fronts):
                placed.append(item)
                taken.update(cells)
                taken.add(front)
                need -= 1
            else:
                for c in cells:
                    m.set(*c, ("minecraft:air", ()))
        if need > 0:
            raise ValueError(f"level {level}: no room for {need} more {kind}")
    m.work_points = [p.front for p in placed if p.kind in ("hut", "work")]
    m.racks = [p.front for p in placed if p.kind == "rack"]
    m.beds = [p.front for p in placed if p.kind == "bed"]
    return placed


def _wall_spot(m, cell, reach=6):
    """Nearest air cell at head height next to a solid wall, scanning out from the cell in four directions."""
    x, y, z = cell
    best = None
    for side, (dx, dz) in SIDES.items():
        for k in range(0, reach + 1):
            q = (x + dx * k, y + 1, z + dz * k)
            if not m.inside(*q) or not is_air(m.get(*q)):
                break
            behind = (q[0] + dx, q[1], q[2] + dz)
            b = m.get(*behind)
            if b is not None and not is_air(b) and not any(t in b[0] for t in
                                                            ("door", "pane", "glass", "ladder", "torch", "lantern",
                                                             "bed", "rack", "lectern", "blockhut", "slab", "stairs")):
                if best is None or k < best[0]:
                    best = (k, q, OPPOSITE[side])
                break
    return best


def _ceiling_spot(m, cell):
    x, y, z = cell
    for yy in range(y + 2, m.h):
        st = m.get(x, yy, z)
        if not is_air(st):
            if yy - 1 >= y + 2 and "slab" not in st[0] and "stairs" not in st[0] and "pane" not in st[0]:
                return (x, yy - 1, z)
            return None
    return None


NEAR = 4   # how far (taxicab) a doorway cell looks for a place to light it from


def _dist(a, b):
    return abs(a[0] - b[0]) + abs(a[1] - b[1]) + abs(a[2] - b[2])


def _spot(m, look, c):
    """(cell, light state) for a light serving cell c: a wall torch first where the pack lights with torches, else a
    hanging lantern under the ceiling, else a wall light; None when c has neither a wall nor a ceiling near."""
    if look.torch_like():
        ws = _wall_spot(m, c)
        if ws is not None:
            return (ws[1], look.wall_light(ws[2]))
    cs = _ceiling_spot(m, c)
    if cs is not None:
        return (cs, look.hanging_light())
    ws = _wall_spot(m, c)
    if ws is not None:
        return (ws[1], look.wall_light(ws[2]))
    return None


def light_up(m, look, limit=400):
    """Adds lights until V3 holds; returns how many were added (raises ValueError when it cannot)."""
    interior = m.interior_cells()
    added = 0
    tried = set()
    while True:
        light = m.block_light()
        dark = sorted((c for c in interior if light.get(c, 0) < LIGHT_TARGET and c not in tried),
                      key=lambda c: (c[1], c[2], c[0]))
        if not dark:
            left = [c for c in interior if light.get(c, 0) < LIGHT_TARGET]
            if left:
                raise ValueError(f"{len(left)} interior cells stay dark, first {left[0]}")
            return added
        c = dark[0]
        spot = _spot(m, look, c)
        if spot is None:
            # A cell with no place for a light of its own (a doorway): the nearest interior cell that has one.
            near = sorted((q for q in interior if q != c and _dist(q, c) <= NEAR),
                          key=lambda q: (_dist(q, c), q[1], q[2], q[0]))
            for q in near:
                spot = _spot(m, look, q)
                if spot is not None:
                    break
        if spot is None:
            tried.add(c)
            continue
        m.set(*spot[0], spot[1])
        added += 1
        if added > limit:
            raise ValueError("too many lights")
