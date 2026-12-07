"""Capitals Phase 3: self-tests of the generator's parts, run by gen_capitals.py (also in CI with --check).

Each test builds a small model by hand and checks one rule of design 8.3 / 8.4; a failure raises AssertionError.
"""

import io

import nbt
import rng
import validate as V
from model import Model, state

STONE = state("minecraft:cobblestone")
PLANKS = state("minecraft:oak_planks")
HUT = "colonynations:blockhutpalace"


def room():
    """7 x 6 x 7: stone floor, plank walls 3 high, plank roof, a door in the north wall, a torch inside, the hut."""
    m = Model(7, 6, 7)
    for x in range(7):
        for z in range(7):
            m.set(x, 0, z, STONE)
            m.set(x, 4, z, PLANKS)
    for y in range(1, 4):
        for x in range(7):
            for z in range(7):
                if x in (0, 6) or z in (0, 6):
                    m.set(x, y, z, PLANKS)
    door = dict(facing="south", hinge="left", open="false", powered="false")
    m.set(3, 1, 0, state("minecraft:oak_door", half="lower", **door))
    m.set(3, 2, 0, state("minecraft:oak_door", half="upper", **door))
    m.set(3, 1, 5, state(HUT, facing="north"))
    m.anchor = (3, 1, 5)
    m.set(1, 3, 1, state("minecraft:wall_torch", facing="south"))
    m.entrances = [(3, 1, 1)]
    m.work_points = [(3, 1, 4)]
    return m


def test_a_lit_closed_room_passes():
    m = room()
    assert V.v1_floating(m) == [], V.v1_floating(m)
    assert V.v2_required(m, {"hut": HUT}) == []
    assert V.v3_light(m) == [], V.v3_light(m)
    assert V.v4_paths(m) == [], V.v4_paths(m)
    assert V.v5_footprint(m, (7, 7, 6)) == []


def test_light_falls_one_per_block():
    m = room()
    light = m.block_light()
    assert light[(1, 3, 1)] == 14
    assert light[(2, 3, 1)] == 13
    assert light[(5, 1, 5)] == 14 - (4 + 2 + 4)
    m.set(1, 3, 1, state("minecraft:air"))
    assert len([c for c in V.v3_light(m) if c.startswith("V3 dark")]) > 0


def test_unsupported_and_floating_blocks_fail():
    m = room()
    m.set(1, 3, 1, state("minecraft:wall_torch", facing="north"))
    assert V.v1_floating(m) == ["V1 floating block at (1, 3, 1)"]
    m = room()
    m.set(3, 2, 3, PLANKS)
    assert V.v1_floating(m) == ["V1 floating block at (3, 2, 3)"]


def test_a_walled_in_work_point_is_unreachable():
    m = room()
    m.work_points = [(5, 1, 5)]
    assert V.v4_paths(m) == []
    for y in (1, 2):
        m.set(4, y, 5, PLANKS)
        m.set(5, y, 4, PLANKS)
    assert V.v4_paths(m) == ["V4 work point (5, 1, 5) not reached from an entrance"]


def test_upgrade_keeps_required_blocks():
    lower, upper = room(), room()
    required = lambda st: st[0] == HUT  # noqa: E731
    assert V.v6_upgrade(lower, upper, required) == []
    upper.set(3, 1, 5, state("minecraft:air"))
    upper.set(2, 1, 5, state(HUT, facing="north"))
    assert len(V.v6_upgrade(lower, upper, required)) == 1


def test_cost_budget():
    m = room()
    cost = lambda st, tex: 1  # noqa: E731
    n = len(m.blocks)
    assert V.v7_cost(m, n, cost) == []
    assert V.v7_cost(m, n - 1, cost) == [f"V7 cost {n} over budget {n - 1}"]


def test_nbt_round_trip():
    root = {"a": nbt.Byte(1), "b": nbt.Short(-2), "c": nbt.Int(70000), "d": "x", "e": nbt.NbtList(8, ["p", "q"]),
            "f": {"g": nbt.IntArray([1, -1])}, "h": nbt.Long(-5)}
    data = nbt.to_bytes(root)
    assert nbt.read(data) == root
    assert nbt.to_bytes(root) == data, "the same model gives the same bytes"


def test_random_numbers_match_java():
    # java.util.SplittableRandom(1234567).nextLong(), three values (checked 2026-12-07 with JDK 21).
    r = rng.SplitMix64(1234567)
    assert [r.next_long() for _ in range(3)] == [6457827717110365317, 3203168211198807973, 9817491932198370423]
    assert rng.fnv1a64("a") == 0xAF63DC4C8601EC8C


def test_stairs_are_solid_and_block_light():
    # "air" is a part of the name "stairs": a stair must still hold what stands on it and stop light.
    st = state("minecraft:oak_stairs", facing="north", half="bottom", shape="straight", waterlogged="false")
    m = Model(3, 3, 1)
    m.set(1, 0, 0, st)
    assert m.walkable(1, 1, 0)
    m = Model(3, 1, 1)
    m.set(0, 0, 0, state("minecraft:torch"))
    m.set(1, 0, 0, st)
    assert m.block_light().get((2, 0, 0), 0) == 0


def test_an_arcade_is_open_in_its_middle_bay():
    from grammar import Part, build
    p = Part("range", 1, 0, 0, 11, 9, arcade="south")
    sh = build([p], 1)
    cells = p.side_cells("south")
    mid = len(cells) // 2
    (x, z), (x1, z1) = cells[mid], cells[mid + 1]
    assert sh.cells.get((x, 1, z)) is None           # the way in
    assert sh.cells.get((x1, 1, z1))[0] == "frame"   # a pillar beside it


def test_a_round_dome_reaches_down_to_its_wall():
    from grammar import Part, build
    p = Part("silo", 1, 0, 0, 5, 5, kind="round", roof="dome")
    sh = build([p], 1)
    top = p.top()
    for (x, z) in p.perimeter():
        assert sh.cells.get((x, top + 1, z)) is not None, (x, z)


def test_the_plot_compares_the_long_side():
    m = Model(10, 5, 4)
    assert V.v5_footprint(m, (10, 4, 5)) == ["V5 anchor None outside the model"]
    assert len(V.v5_footprint(m, (9, 4, 5))) == 2


def test_every_documented_form_cites_the_historical_basis():
    # Rule 1: a government's form is used only with a source in Historical Basis section 21; the ids must exist there.
    import os
    import archetypes as A
    here = os.path.dirname(os.path.abspath(__file__))
    with open(os.path.join(here, "..", "..", "docs", "capitals", "historical-basis.md"), encoding="utf-8") as fh:
        text = fh.read()
    for (form, hut), f in A.FORMS.items():
        if form == "default":
            assert f["basis"] is None
            continue
        assert form in A.GOVERNMENTS, form
        assert f["basis"], (form, hut)
        for ref in f["basis"]:
            assert ("(" + ref) in text or (ref + ")") in text or (ref + ",") in text, (form, hut, ref)


def test_the_core_buildings_match_the_datapack():
    # Phase 6 (design 15.17): the 15 core buildings, their jobs and job slots are the datapack's
    # (core_buildings/<id>.json, written by tools/textgen/capitals_core.py); each has a neutral default plan with no
    # historical basis claimed, and a work block for every slot (a two-job building: first, second, first).
    import json
    import os
    import archetypes as A
    import generate as G
    import huts as H
    here = os.path.dirname(os.path.abspath(__file__))
    folder = os.path.join(here, "..", "..", "src", "main", "resources", "data", "colonynations", "colonynations",
                          "core_buildings")
    assert sorted(n[:-5] for n in os.listdir(folder) if n.endswith(".json")) == sorted(H.CORE)
    for b in H.CORE:
        with open(os.path.join(folder, b + ".json"), encoding="utf-8") as fh:
            d = json.load(fh)
        assert d["jobs"] == [j for j, _w in H.CORE_WORK[b]], b
        assert d["slots"] == H.HUTS[b]["workers"], b
        assert A.FORMS[("default", b)]["basis"] is None, b
        for (gov, hut) in A.CORE_FORMS:
            if hut == b:
                # a government form only for a building that government unlocks (core_unlocks/<gov>.json, D-C73)
                with open(os.path.join(folder, "..", "core_unlocks", gov + ".json"), encoding="utf-8") as fh:
                    unlocks = json.load(fh)["unlocks"]
                assert any(u["building"] == b for u in unlocks), (gov, b)
        for level in H.LEVELS:
            assert sum(H.work_blocks(b, level).values()) == d["slots"][level - 1], (b, level)
            assert all(any(t in name for t in G.REQUIRED) for name in H.work_blocks(b, level)), (b, level)
        assert G.path_of(b, "default", 1).startswith("core/" + H.folder(b) + "/default/cn_" + b + "1"), b
    assert H.HUTS["arsenal"]["work"] == ["minecraft:crafting_table", "minecraft:smithing_table",
                                         "minecraft:crafting_table"]
    assert H.work_blocks("arsenal", 5) == {"minecraft:crafting_table": 2, "minecraft:smithing_table": 1}
    assert H.work_block("palace", 1) == "minecraft:lectern"          # a capital hut keeps its one work block
    assert G.path_of("palace", "default", 1) == "capitals/palace/default/cn_palace1.blueprint"
    assert not set(H.CAPITAL) & set(H.CORE) and len(H.CORE) == 15 and len(H.CAPITAL) == 6


TESTS = [v for k, v in sorted(globals().items()) if k.startswith("test_")]


def run():
    out = io.StringIO()
    for t in TESTS:
        t()
        out.write(f"ok {t.__name__}\n")
    return out.getvalue()
