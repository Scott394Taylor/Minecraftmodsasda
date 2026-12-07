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

Phase 6 (design 15.17) adds the 15 core buildings of design 7.3 (CORE below, merged into HUTS). Their job slots are
the design's W(L) = 1, 1, 2, 2, 3; a building with two jobs shares them as capital/CoreHuts does (the first job takes
the odd slot), so the work blocks come in the order first, second, first. Which block a job works at is a game
choice (D-C71): each is a vanilla block MineColonies' own blueprints use (palettes/attested.json), none is a claim
about how the work was done. Racks 1, 1, 2, 2, 3 (the Royal Storehouse 2 x L: it holds the reserve); no beds; the
Monument Complex gets the Palace's plots and budget (its fee is three times the others', design 7.3), the rest the
medium ones.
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

CAPITAL = tuple(HUTS)

# Core buildings (design 7.3, in table order): the work block of each job, in the jobs' order of the datapack's
# core_buildings/<id>.json (a self-test compares the two; capital/CoreHutsTest holds CoreHuts.JOBS to the same data).
CORE_SLOTS = [1, 1, 2, 2, 3]
CORE_WORK = {
    "grand_market": [("merchant", "minecraft:barrel")],
    "treasury_mint": [("minter", "minecraft:blast_furnace")],
    "merchant_harbor": [("harbourmaster", "minecraft:cartography_table"), ("sailor", "minecraft:barrel")],
    "royal_storehouse": [("storekeeper", "minecraft:barrel")],
    "relay_hub": [("runner", "minecraft:lectern"), ("caravaneer", "minecraft:cartography_table")],
    "arsenal": [("shipwright", "minecraft:crafting_table"), ("armourer", "minecraft:smithing_table")],
    "great_mine": [("miner", "minecraft:stonecutter"), ("smelter", "minecraft:blast_furnace")],
    "agricultural_works": [("farmer", "minecraft:composter"), ("herder", "minecraft:cauldron")],
    "craft_quarter": [("master_artisan", "minecraft:smithing_table")],
    "garrison": [("drillmaster", "minecraft:target")],
    "great_temple": [("clergy", "minecraft:lectern")],
    "monastery_school": [("teacher", "minecraft:lectern")],
    "ritual_site": [("keeper", "minecraft:lectern")],
    "monument": [("mason", "minecraft:stonecutter")],
    "observatory": [("astronomer", "minecraft:cartography_table")],
}
CORE = tuple(CORE_WORK)


def _core_order(jobs):
    """Work blocks slot by slot: the first job takes the odd slot (first, second, first)."""
    if len(jobs) == 1:
        return [jobs[0][1]] * 3
    return [jobs[0][1], jobs[1][1], jobs[0][1]]


for _b, _jobs in CORE_WORK.items():
    _big = _b == "monument"
    HUTS[_b] = {
        "workers": list(CORE_SLOTS), "work": _core_order(_jobs), "beds": [0, 0, 0, 0, 0],
        "racks": [2, 4, 6, 8, 10] if _b == "royal_storehouse" else [1, 1, 2, 2, 3],
        "plots": _PLOTS["large" if _big else "medium"],
        "budget": [2200, 3600, 5200, 7000, 9000] if _big else [1600, 2600, 3800, 5000, 6400],
    }


def is_core(hut):
    return hut in CORE_WORK


def work_block(hut, slot):
    """The work block of worker slot `slot` (0-based)."""
    w = HUTS[hut]["work"]
    return w if isinstance(w, str) else w[slot]


def work_blocks(hut, level):
    """{block name: how many} at a level."""
    out = {}
    for i in range(HUTS[hut]["workers"][level - 1]):
        name = work_block(hut, i)
        out[name] = out.get(name, 0) + 1
    return out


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
    if name in ("minecraft:smoker", "minecraft:blast_furnace"):
        return state(name, facing=facing, lit="false")
    if name == "minecraft:composter":
        return state(name, level="0")
    if name == "minecraft:target":
        return state(name, power="0")
    if name in ("minecraft:cauldron", "minecraft:smithing_table", "minecraft:cartography_table",
                "minecraft:crafting_table"):
        return state(name)
    return state(name, facing=facing)


def spec(hut, level):
    """The V2 requirement of one level."""
    h = HUTS[hut]
    i = level - 1
    return {"hut": hut_block(hut), "racks": h["racks"][i], "beds": h["beds"][i], "work": work_blocks(hut, level),
            "rack": RACK}
