"""Capitals Phase 3: validation of a generated building (docs/capitals/design.md 8.4, V1 to V7).

Each check returns a list of failures (empty = passed). The generator rejects a model with any failure and tries the
next attempt (8.5); the shipped files must all pass (CI and GameTest 8).
"""

from model import LIGHT_TARGET, is_air


def v1_floating(m):
    return [f"V1 floating block at {p}" for p in m.floating()]


def v2_required(m, spec):
    """spec: hut block name, racks R(L), beds B(L), work block names with counts."""
    out = []
    huts = [p for p, st in m.blocks.items() if st[0] == spec["hut"]]
    if len(huts) != 1:
        out.append(f"V2 {len(huts)} hut blocks, want 1")
    elif huts[0] != m.anchor:
        out.append(f"V2 hut at {huts[0]}, anchor {m.anchor}")
    racks = sum(1 for st in m.blocks.values() if st[0] == spec.get("rack", "minecolonies:blockminecoloniesrack"))
    if racks < spec.get("racks", 0):
        out.append(f"V2 {racks} racks, want {spec['racks']}")
    beds = sum(1 for st in m.blocks.values() if st[0].endswith("_bed") and dict(st[1]).get("part") == "head")
    if beds < spec.get("beds", 0):
        out.append(f"V2 {beds} beds, want {spec['beds']}")
    for name, n in sorted(spec.get("work", {}).items()):
        have = sum(1 for st in m.blocks.values() if st[0] == name)
        if have < n:
            out.append(f"V2 {have} {name}, want {n}")
    return out


def v3_light(m, target=LIGHT_TARGET):
    light = m.block_light()
    dark = [c for c in m.interior_cells() if light.get(c, 0) < target]
    return [f"V3 dark interior cell {c}" for c in dark[:20]] + ([f"V3 ... {len(dark) - 20} more"] if len(dark) > 20 else [])


def v4_paths(m):
    reach = m.reachable(m.entrances)
    out = []
    if not reach:
        return ["V4 no walkable entrance"]
    for kind, cells in (("work point", m.work_points), ("rack front", m.racks), ("bed side", m.beds)):
        for c in cells:
            if c not in reach:
                out.append(f"V4 {kind} {c} not reached from an entrance")
    return out


def v5_footprint(m, plot):
    """plot: (long, short, h) the level's plot; the model's longer ground side is compared with `long`, so a building
    may run either way."""
    out = []
    pl, ps, ph = plot
    ml, ms = max(m.w, m.d), min(m.w, m.d)
    if ml > pl or ms > ps or m.h > ph:
        out.append(f"V5 size {m.w}x{m.h}x{m.d} exceeds the plot {pl}x{ps}, height {ph}")
    if m.anchor is None or not m.inside(*m.anchor):
        out.append(f"V5 anchor {m.anchor} outside the model")
    return out


def v6_upgrade(lower, upper, required):
    """Level L+1 contains level L: same anchor offset, every required block of L at the same position (from the anchor)."""
    out = []
    if lower.anchor is None or upper.anchor is None:
        return ["V6 missing anchor"]
    ox = upper.anchor[0] - lower.anchor[0]
    oy = upper.anchor[1] - lower.anchor[1]
    oz = upper.anchor[2] - lower.anchor[2]
    for p, st in sorted(lower.blocks.items()):
        if not required(st):
            continue
        q = (p[0] + ox, p[1] + oy, p[2] + oz)
        if upper.get(*q) != st:
            out.append(f"V6 required {st[0]} at {p} of level L is not at {q} of level L+1")
    return out


def v7_cost(m, budget, cost_of):
    total = sum(cost_of(st, m.textures.get(p)) for p, st in m.blocks.items() if not is_air(st))
    return [] if total <= budget else [f"V7 cost {total} over budget {budget}"]
