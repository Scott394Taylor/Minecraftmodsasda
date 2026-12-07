"""Capitals Phase 3 part 2: what each capital-only hut needs inside (docs/capitals/design.md 6.1, 8.2 step 4, 8.4 V2).

Game balance, not historical claims (Rule 9 sizes are the design's; the counts below are labeled game choices,
design 15.6):
- workers W(L): design 6.1 (steward 1, 2 from level 3; artisan 1, 2 from level 3; the others 1); one work block per
  worker slot, so every worker has a place to stand;
- beds B(L): design 6.1 (Palace 2 x L, Envoy Hall L), the others none;
- racks R(L): 1, 1, 2, 2, 3 (the Treasury 2 x L: it holds a player faction's emeralds, design 6.4);
- plot caps (long side, short side, height) per level: the most ground and height a level may use (V5); the long
  side allows the long halls some sources describe (a longhouse, a council chamber) without widening every hut;
- budget(L): the most blocks a level may have (V7), counted from the generated blocks.

Hut block and block entity ids follow the Religion temple's pattern (clergy/ClergyBuildings: block `blockhut<x>`,
block entity `colonynations:cn_<x>`, schematic `cn_<x>`); Phase 4 registers them under these names.
"""

RACK = "minecolonies:blockminecoloniesrack"   # attested in MineColonies' own blueprints (palettes/attested.json)

LEVELS = (1, 2, 3, 4, 5)

_PLOTS = {
    "large": [(25, 19, 22), (33, 25, 24), (43, 31, 28), (51, 35, 32), (59, 41, 36)],
    "medium": [(19, 15, 18), (27, 21, 20), (33, 25, 22), (39, 29, 26), (45, 33, 30)],
}

HUTS = {
    "palace": {
        "workers": [1, 1, 2, 2, 2], "work": "minecraft:lectern", "beds": [2, 4, 6, 8, 10],
        "racks": [1, 1, 2, 2, 3], "plots": _PLOTS["large"], "budget": [2200, 3600, 5200, 7000, 9000],
    },
    "envoy_hall": {
        "workers": [1, 1, 1, 1, 1], "work": "minecraft:lectern", "beds": [1, 2, 3, 4, 5],
        "racks": [1, 1, 2, 2, 3], "plots": _PLOTS["medium"], "budget": [1600, 2600, 3800, 5000, 6400],
    },
    "treasury": {
        "workers": [1, 1, 1, 1, 1], "work": "minecraft:lectern", "beds": [0, 0, 0, 0, 0],
        "racks": [2, 4, 6, 8, 10], "plots": _PLOTS["medium"], "budget": [1600, 2600, 3800, 5000, 6400],
    },
    "exchange": {
        "workers": [1, 1, 1, 1, 1], "work": "minecraft:barrel", "beds": [0, 0, 0, 0, 0],
        "racks": [1, 1, 2, 2, 3], "plots": _PLOTS["medium"], "budget": [1600, 2600, 3800, 5000, 6400],
    },
    "luxury_workshop": {
        "workers": [1, 1, 2, 2, 2], "work": "minecraft:loom", "beds": [0, 0, 0, 0, 0],
        "racks": [1, 1, 2, 2, 3], "plots": _PLOTS["medium"], "budget": [1600, 2600, 3800, 5000, 6400],
    },
    "feast_hall": {
        "workers": [1, 1, 1, 1, 1], "work": "minecraft:smoker", "beds": [0, 0, 0, 0, 0],
        "racks": [1, 1, 2, 2, 3], "plots": _PLOTS["medium"], "budget": [1600, 2600, 3800, 5000, 6400],
    },
}

BED = {"palace": "minecraft:red_bed", "envoy_hall": "minecraft:white_bed"}


def folder(hut):
    return hut.replace("_", "")


def hut_block(hut):
    return "colonynations:blockhut" + folder(hut)


def schematic(hut):
    return "cn_" + hut


def work_state(name, facing):
    """A work block as attested (lectern, barrel, loom, smoker)."""
    from model import state
    if name == "minecraft:lectern":
        return state(name, facing=facing, has_book="false", powered="false")
    if name == "minecraft:barrel":
        return state(name, facing="up", open="false")
    if name == "minecraft:smoker":
        return state(name, facing=facing, lit="false")
    return state(name, facing=facing)


def spec(hut, level):
    """The V2 requirement of one level."""
    h = HUTS[hut]
    i = level - 1
    return {"hut": hut_block(hut), "racks": h["racks"][i], "beds": h["beds"][i], "work": {h["work"]: h["workers"][i]},
            "rack": RACK}
