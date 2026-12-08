"""Settlement and Diplomacy Overhaul (spec 10), Phase 1: region generation data and the overhaul commands' lang keys.

Writes data/colonynations/colonynations/region_gen/*.json (docs/overhaul/design.md sections 1.1 and 14.3). Called by
gen_content.py; never hand-edit the generated files.

Everything here is game balance (design 1.1), not a historical claim: the suitability weights, the biome habitability
and resource values, and the neutral name parts. Biome tags are the ones Colony Nations already uses (NeoForge's `c:`
tags checked in Government Phase 0, docs/government/ground-truth.md, and the vanilla `minecraft:is_*` tags of
terrain_costs); the validator refuses any other. A biome without these tags gets the fallback profile.
"""
import os

# Design 1.1 step 1: suit = 0.35 flat + 0.25 water + 0.20 biome + 0.20 resources (weights add up to 1);
# flat = 1 - min(1, roughness / roughnessFull).
WEIGHTS = dict(flat=0.35, water=0.25, biome=0.20, resources=0.20, roughnessFull=8.0)

# Biome profiles, first match by priority (lowest first). habitability 0..1 (design 1.1: plains 1.0, forest 0.8, ...);
# farmland, timber, stone, ore of dry land, fish of water parcels (a lake in plains, a river, the sea), each 0..1.
# Plains carry no ore, so design 1.1's worked example reads farmland 0.9 + timber 0.3 + stone 0.2 = 1.4.
BIOMES = {
    "ocean": dict(priority=10, tags=["c:is_ocean", "minecraft:is_ocean", "c:is_deep_ocean", "c:is_shallow_ocean"],
                  habitability=0.0, farmland=0.0, timber=0.0, stone=0.0, ore=0.0, fish=0.8),
    "river": dict(priority=20, tags=["c:is_river", "minecraft:is_river"],
                  habitability=0.9, farmland=0.7, timber=0.2, stone=0.2, ore=0.0, fish=1.0),
    "shore": dict(priority=25, tags=["c:is_beach", "c:is_stony_shores"],
                  habitability=0.6, farmland=0.2, timber=0.0, stone=0.2, ore=0.0, fish=0.8),
    "mushroom": dict(priority=30, tags=["c:is_mushroom"],
                     habitability=0.3, farmland=0.1, timber=0.0, stone=0.2, ore=0.1, fish=0.6),
    "frozen": dict(priority=35, tags=["c:is_icy", "c:is_snowy_plains", "c:is_aquatic_icy"],
                   habitability=0.2, farmland=0.05, timber=0.1, stone=0.3, ore=0.2, fish=0.4),
    "mountain": dict(priority=40, tags=["c:is_mountain", "minecraft:is_mountain", "c:is_mountain/peak", "c:is_mountain/slope"],
                     habitability=0.3, farmland=0.1, timber=0.3, stone=1.0, ore=0.8, fish=0.3),
    "swamp": dict(priority=50, tags=["c:is_swamp"],
                  habitability=0.4, farmland=0.3, timber=0.6, stone=0.1, ore=0.1, fish=0.7),
    "jungle": dict(priority=52, tags=["c:is_jungle", "minecraft:is_jungle", "c:is_tree/jungle"],
                   habitability=0.5, farmland=0.4, timber=1.0, stone=0.2, ore=0.2, fish=0.6),
    "dry": dict(priority=60, tags=["c:is_desert", "c:is_badlands", "minecraft:is_badlands"],
                habitability=0.3, farmland=0.1, timber=0.0, stone=0.6, ore=0.5, fish=0.3),
    "savanna": dict(priority=65, tags=["c:is_savanna"],
                    habitability=0.7, farmland=0.6, timber=0.4, stone=0.3, ore=0.2, fish=0.5),
    "hills": dict(priority=70, tags=["c:is_hill", "minecraft:is_hill", "c:is_windswept", "c:is_plateau"],
                  habitability=0.6, farmland=0.4, timber=0.4, stone=0.8, ore=0.6, fish=0.4),
    "taiga": dict(priority=75, tags=["c:is_taiga", "minecraft:is_taiga"],
                  habitability=0.6, farmland=0.3, timber=1.0, stone=0.4, ore=0.3, fish=0.6),
    "forest": dict(priority=80, tags=["c:is_forest", "minecraft:is_forest", "c:is_birch_forest"],
                   habitability=0.8, farmland=0.4, timber=1.0, stone=0.4, ore=0.3, fish=0.6),
    "plains": dict(priority=90, tags=["c:is_plains"],
                   habitability=1.0, farmland=0.9, timber=0.3, stone=0.2, ore=0.0, fish=0.6),
    "other": dict(priority=1000, tags=[],
                  habitability=0.6, farmland=0.5, timber=0.5, stone=0.4, ore=0.3, fish=0.5),
}

# Neutral name parts (design 1.1 "Names"): region = first + second ("Ashvale"), province = first + second
# ("Westmarch"). Not tied to any culture; a settled region takes its settlement's culture name instead.
REGION_FIRST = ["Ash", "Birch", "Bram", "Brook", "Cold", "Crane", "Dun", "Elder", "Elm", "Fair", "Fern", "Glen", "Gold", "Green",
                "Grey", "Hart", "Hazel", "Heath", "Holly", "Kings", "Lark", "Linden", "Mill", "Moss", "Oak", "Otter", "Pike", "Raven",
                "Red", "Reed", "Rowan", "Rush", "Salt", "Sedge", "Shep", "Silver", "Stag", "Stone", "Swan", "Thorn", "Wal", "Willow",
                "Wolf", "Yew"]
REGION_SECOND = ["bourne", "brook", "by", "combe", "dale", "den", "field", "ford", "gate", "hithe", "holm", "hurst", "ley", "mere",
                 "moor", "mouth", "ness", "ridge", "stead", "thorpe", "vale", "wick", "wold", "worth"]
PROVINCE_FIRST = ["North", "South", "East", "West", "High", "Low", "Fair", "Green", "Grey", "Red", "White", "Black", "Long", "Broad",
                  "Middle", "Far", "Old", "Stone", "River", "Lake", "Wood", "Hill", "Sea", "Sun"]
PROVINCE_SECOND = [" March", " Reach", " Marches", " Downs", " Vales", " Lands", " Weald", " Fells", " Moors", " Shires", " Coast",
                   " Uplands"]

LANG = {
    # /colonynations overhaul region | perf (design 14.5)
    "colonynations.command.overhaul.off": "The Settlement and Diplomacy Overhaul is off (overhaul.enabled) or its regions are off (overhaul.regions).",
    "colonynations.command.overhaul.not_generated": "The region here is not generated yet (cell %1$s, %2$s). It will be once the region thread gets to it.",
    "colonynations.command.overhaul.no_region": "No region here: open ocean, or land no region site reaches.",
    "colonynations.command.overhaul.region": "Region %1$s (%2$s), province %3$s (%4$s)%5$s",
    "colonynations.command.overhaul.region_island": ", an island",
    "colonynations.command.overhaul.region_site": "  Site at chunk %1$s, %2$s (block %3$s, %4$s); suitability %5$s; climate %6$s",
    "colonynations.command.overhaul.region_owner": "  Owned by %1$s through %2$s",
    "colonynations.command.overhaul.region_neutral": "  Neutral: no settlement yet",
    "colonynations.command.overhaul.region_resources": "  Resources (mean over %1$s parcels): farmland %2$s, timber %3$s, stone %4$s, ore %5$s, fish %6$s, emerald %7$s",
    "colonynations.command.overhaul.province": "  Province: %1$s regions, capital site in %2$s; owner %3$s",
    "colonynations.command.overhaul.province_none": "nobody (no faction holds every region)",
    "colonynations.command.overhaul.perf_head": "Overhaul in %1$s: %2$s cells, %3$s regions, %4$s provinces generated; %5$s cells waiting",
    "colonynations.command.overhaul.perf_worker": "  Region thread: %1$s cells in %2$s s, %3$s parcel estimates (%4$s ms each), %5$s errors%6$s",
    "colonynations.command.overhaul.perf_broken": ", stopped for this session",
    "colonynations.command.overhaul.perf_unit": "  %1$s: %2$s runs, %3$s ms in all, worst %4$s ms",
    "colonynations.command.overhaul.perf_none": "  No overhaul work has run yet.",
    "colonynations.command.overhaul.perf_tick": "  Server thread: %1$s ticks with overhaul work, worst %2$s ms, mean %3$s ms",
    "colonynations.command.overhaul.perf_sync": "  Map layer: %1$s blocks sent to players (%2$s KB), %3$s blocks checked",
    "colonynations.command.overhaul.found_ok": "  A new settlement for %1$s may stand here: %2$s",
    "colonynations.command.overhaul.found_no": "  A new settlement for %1$s may not stand here: %2$s",
    # where a new settlement may stand under regions (design 1.2 and 1.6, D-V17)
    "colonynations.overhaul.found.settled": "%1$s is already settled: %2$s stands in this region, and a region holds one settlement.",
    "colonynations.overhaul.found.not_adjacent": "%1$s may only found a new settlement in a neutral region next to one it holds or one "
                                                 "holding its outpost, and %2$s is not.",
    "colonynations.overhaul.found.reason.unknown": "this region is not generated yet",
    "colonynations.overhaul.found.reason.no_region": "no region here",
    "colonynations.overhaul.found.reason.first": "the first settlement in this dimension may stand in any neutral region",
    "colonynations.overhaul.found.reason.adjacent": "the region is neutral and next to one already held",
    "colonynations.overhaul.found.reason.outpost": "the region is neutral and holds an outpost of the same faction",
    "colonynations.overhaul.found.reason.settled": "%1$s already stands in this region",
    "colonynations.overhaul.found.reason.not_adjacent": "the region is not next to one already held",
    # region and province names on the maps' tooltips (design 1.3)
    "colonynations.overhaul.map.tooltip.region": "Region: %1$s",
    "colonynations.overhaul.map.tooltip.island": "Island: %1$s",
    "colonynations.overhaul.map.tooltip.province": "Province: %1$s",
}


def write(data, lang, write_json):
    write_json(os.path.join(data, "region_gen", "weights.json"), dict(type="weights", **WEIGHTS))
    for bid, b in BIOMES.items():
        write_json(os.path.join(data, "region_gen", "biome_" + bid + ".json"), dict(type="biome", **b))
    write_json(os.path.join(data, "region_gen", "names_region.json"),
               dict(type="names", kind="region", first=REGION_FIRST, second=REGION_SECOND))
    write_json(os.path.join(data, "region_gen", "names_province.json"),
               dict(type="names", kind="province", first=PROVINCE_FIRST, second=PROVINCE_SECOND))
    lang.update(LANG)
