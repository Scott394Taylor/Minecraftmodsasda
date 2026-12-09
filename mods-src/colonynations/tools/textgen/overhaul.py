"""Settlement and Diplomacy Overhaul (spec 10), Phase 1: region generation data and the overhaul commands' lang keys.

Writes data/colonynations/colonynations/region_gen/*.json (docs/overhaul/design.md sections 1.1 and 14.3) and, since Phase 3
part 1, settlement_tiers/*.json (design 3.1 and 3.3), and since Phase 3 part 4, governor_offices/*.json (design 6 and
6.1). Called by gen_content.py; never hand-edit the generated files.

Everything here is game design and balance (design 1.1; spec 10 is exempt from Rule 1, design 0.1): the suitability weights, the biome habitability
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

# Culture borders (design 2.2), game balance. Culture per day: Town Hall 1, +1 per level of religious buildings, +3 on a
# festival day, +2 per core building, +2 more for a Monument, +1 per luxury workshop (08's capital hut luxury_workshop),
# +2 x max(0, (H - 5) / 5) for happiness H 0..10, +3 for the faction capital, x 1.25 with a Culture governor (Phase 3).
# Thresholds T(n) = 2.0 x (1 + n / 200). Next chunk: 1.0 R - 0.6 K - d / 16 + 0.8 G, G = clamp((owned 8-neighbours - 3) / 5).
CULTURE = dict(townHall=1.0, templeLevel=1.0, festival=3.0, core=2.0, monument=2.0, luxury=1.0,
               happinessWeight=2.0, happinessFloor=5.0, happinessSpan=5.0, capital=3.0, governor=1.25,
               thresholdBase=2.0, thresholdScale=200.0,
               wResource=1.0, wCost=0.6, distanceScale=16.0, wConcave=0.8, concaveFrom=3, concaveSpan=5,
               # Buying a chunk (design 2.3): price = ceil(buyBase x (1 + d / buyDistanceScale)^2 x (1 + N / buyOwnedScale)),
               # d Chebyshev chunks from the Town Hall (at most buyRadius), N chunks held. An AI faction buys at most
               # aiBuysPerDay a day per settlement, a chunk with growth score above aiBuyScore and price under
               # aiBuyFundsShare of its funds.
               buyBase=2.0, buyDistanceScale=4.0, buyOwnedScale=400.0, buyRadius=6, aiBuyScore=0.5, aiBuyFundsShare=0.1,
               aiBuysPerDay=1)

# R of a chunk = the best land resource (farmland, timber, stone, ore) of the biome profile(s) its terrain rule stands for
# (D-V25, a game reading: the terrain cache keeps the rule, not the biome). Rules of terrain_costs/ -> BIOMES profiles.
RULE_PROFILES = {
    "plains": ["plains"], "forest": ["forest"], "hills": ["hills"], "mountain": ["mountain"], "jungle_swamp": ["jungle", "swamp"],
    "desert_badlands": ["dry"], "river": ["river"], "lake": ["river"], "ocean": ["ocean"],
}


def land_value(profile):
    b = BIOMES[profile]
    return max(b["farmland"], b["timber"], b["stone"], b["ore"])


def rule_resources():
    return {rule: round(sum(land_value(p) for p in profiles) / len(profiles), 3) for rule, profiles in RULE_PROFILES.items()}


# Site tiers (design 3.1 and 3.3; spec 10 section 3.1): hutCap = counted huts (as outposts count them) a settlement of the
# tier may hold, -1 for no cap; outposts keep 05's own cap. walls = an AI settlement of the tier is walled (Phase 3 part 2).
# Spec 10's starting values, game balance. Phase 3 part 5 (design 3.4): wallMaxLevel = the highest wall level an AI
# settlement of the tier raises once it is a Town (05's levels: 1 palisade, 2 stone, 3 towers; 0 = none here, outposts
# keep 05's own walls), wallPiecesPerDay = wall pieces its builders put up a simulated day (05's outposts: 2).
SETTLEMENT_TIERS = {
    "faction_capital": dict(hutCap=-1, walls=True, wallMaxLevel=3, wallPiecesPerDay=4),
    "province_capital": dict(hutCap=-1, walls=True, wallMaxLevel=2, wallPiecesPerDay=4),
    "minor": dict(hutCap=15, walls=False, wallMaxLevel=0, wallPiecesPerDay=0),
    "outpost": dict(hutCap=-1, walls=True, wallMaxLevel=0, wallPiecesPerDay=0),
}

# Governors (design 6 and 6.1): each government's office name and the two specialisations it favours (the other four stay
# available). Game design defined in datapack: spec 10 (corrected 2026-12-08) exempts this module from Rule 1, so no
# historical sources or labels (design 0.1). The effects are game balance (design 6).
GOVERNOR_SPECS = ["economy", "order", "military", "faith", "growth", "culture"]
GOVERNOR_OFFICES = {
    "monarchy": dict(office="sheriff", specialisations=["economy", "order"]),
    "jarldom": dict(office="jarl", specialisations=["military", "order"]),
    "shogunate": dict(office="daikan", specialisations=["economy", "order"]),
    "pharaonic_throne": dict(office="nomarch", specialisations=["economy", "order"]),
    "sapa_empire": dict(office="toqrikoq", specialisations=["economy", "order"]),
    "polis": dict(office="episkopos", specialisations=["order", "military"]),
    "merchant_republic": dict(office="rettore", specialisations=["order", "military"]),
    "clan_chiefdom": dict(office="uirri", specialisations=["military", "economy"]),
    "holy_lordship": dict(office="sajal", specialisations=["military", "economy"]),
    "ecclesiastical_principality": dict(office="amtmann", specialisations=["order", "economy"]),
    "mining_free_town": dict(office="urburer", specialisations=["economy", "order"]),
    "military_order_state": dict(office="komtur", specialisations=["military", "order"]),
    "sultanate": dict(office="sancakbeyi", specialisations=["military", "order"]),
}

# Provincial Decrees (design 7 and 7.1; spec 00 Rules 9 and 10). One file per decree: the shared pool (government None)
# and each government's own decrees, game design defined in datapack (spec 10 is exempt from Rule 1, design 0.1). Effect
# sizes and upkeep are game balance (Rule 10). Keys (design
# 7.1): tax, output, growth, build, garrison, food_price, rebellion = factor terms (+0.25 = x 1.25); order = Public
# Order's Dec; allegiance = A*; happiness = H (0..10); devotion = 07's devotion target; culture = culture a day;
# food_days = food days a day (AI towns' stock; a player's colony: the Food term), at most 10; walls_minor = minor
# settlements raise a palisade; legitimacy, legitimacy_unstable (only while Stability < 50) and dismiss_governor act once,
# when the decree is issued. A key may end in _target (the decree's one settlement: "seat" = the province capital,
# "temple" = the highest temple there), _minority (towns where the state religion is a minority) or _village (towns below
# Town size). upkeep: emeralds a day, one emerald a day per perPeople people of the province, influence every
# influenceEvery days. durationDays 0 = until revoked. Part 2 (design 7.2) adds
# the 15 decrees with mechanics of their own: output_wood / output_ore, defence, famine (+ famine_from_capital), price,
# levy, rent, pledge, plunder, migrate; scopes _conquered and _water; targets largest and smallest.
DECREES = {
    # shared pool (design 7)
    "tax_collection": dict(government=None, effects=dict(tax=0.25), drawbacks=dict(order=-10),
                           upkeep=dict(influence=1, influenceEvery=10)),
    "grain_distribution": dict(government=None, effects=dict(food_days=2), drawbacks=dict(food_price=0.10),
                               upkeep=dict(perPeople=20)),
    "keep_the_peace": dict(government=None, effects=dict(order=20), drawbacks=dict(output=-0.05), upkeep=dict(emeralds=2)),
    "muster": dict(government=None, effects=dict(garrison=0.5), drawbacks=dict(growth=-0.10), upkeep=dict(emeralds=2)),
    "encourage_faith": dict(government=None, effects=dict(devotion=5, culture=1), drawbacks=dict(order_minority=-5),
                            upkeep=dict(influence=1, influenceEvery=5)),
    "public_works": dict(government=None, effects=dict(build=0.20, walls_minor=1), drawbacks=dict(tax=-0.10),
                         upkeep=dict(emeralds=3)),
    # government decrees (design 7)
    "inquest_of_sheriffs": dict(government="monarchy", effects=dict(order=15), drawbacks=dict(dismiss_governor=1),
                                upkeep=dict(emeralds=1), durationDays=30),
    "veitsla": dict(government="jarldom", effects=dict(legitimacy=5), drawbacks=dict(food_days=-1), upkeep=dict(emeralds=1),
                    durationDays=10),
    "temple_registers": dict(government="shogunate", effects=dict(devotion=5, order=5), drawbacks=dict(allegiance_minority=-5),
                             upkeep=dict(emeralds=1)),
    "heavier_rice_levy": dict(government="shogunate", effects=dict(tax=0.30), drawbacks=dict(rebellion=1.0),
                              upkeep=dict(influence=1, influenceEvery=10)),
    "seasonal_corvee": dict(government="pharaonic_throne", effects=dict(build=0.30), drawbacks=dict(growth=-0.10),
                            upkeep=dict(emeralds=2)),
    "count_of_the_taxable": dict(government="pharaonic_throne", effects=dict(tax=0.20), drawbacks=dict(happiness=-1),
                                 upkeep=dict(emeralds=1)),
    "temple_immunity": dict(government="pharaonic_throne", effects=dict(devotion=5), drawbacks=dict(tax_target=-1.0),
                            target="temple", upkeep=dict(influence=1, influenceEvery=10)),
    "mita_turn": dict(government="sapa_empire", effects=dict(build=0.30), drawbacks=dict(food_days=-0.5), upkeep=dict(emeralds=1)),
    "overseers_and_garrison": dict(government="polis", effects=dict(order=15), drawbacks=dict(allegiance=-10),
                                   upkeep=dict(emeralds=2)),
    "harbour_works_tax": dict(government="merchant_republic", effects=dict(build=0.25), drawbacks=dict(order=-15),
                              upkeep=dict(influence=1, influenceEvery=10)),
    "military_land_grants": dict(government="merchant_republic", effects=dict(garrison=0.5), drawbacks=dict(rebellion=1.0),
                                 upkeep=dict(emeralds=1)),
    "syndics_tour": dict(government="merchant_republic", effects=dict(order=10), drawbacks=dict(output=-0.05),
                         upkeep=dict(emeralds=3)),
    "coyne_and_livery": dict(government="clan_chiefdom", effects=dict(garrison=0.5), drawbacks=dict(happiness=-1),
                             upkeep=dict(emeralds=1)),
    "sajal_monuments": dict(government="holy_lordship", effects=dict(allegiance_target=13), drawbacks=dict(allegiance=-3),
                            target="seat", upkeep=dict(emeralds=2)),
    "land_tax_with_estates": dict(government="ecclesiastical_principality", effects=dict(tax=0.20),
                                  drawbacks=dict(legitimacy_unstable=-10), upkeep=dict(influence=1, influenceEvery=10)),
    "renew_the_council": dict(government="mining_free_town", effects=dict(order=10), drawbacks=dict(allegiance=-5),
                              upkeep=dict(emeralds=1)),
    "settlers_with_free_years": dict(government="military_order_state", effects=dict(growth=0.30), drawbacks=dict(tax=-0.15),
                                     upkeep=dict(emeralds=1)),
    "derbend_villages": dict(government="sultanate", effects=dict(order=10), drawbacks=dict(tax_village=-1.0),
                             upkeep=dict(emeralds=1)),
    # Phase 4 part 2 (design 7.2)
    "afforestation": dict(government="monarchy", effects=dict(output_wood=0.20), drawbacks=dict(allegiance=-5),
                          upkeep=dict(emeralds=1)),
    "scutage": dict(government="monarchy", effects=dict(levy=0.5), drawbacks=dict(garrison=-0.25, legitimacy_unstable=-5),
                    upkeep=dict(influence=1, influenceEvery=10)),
    "ship_levy": dict(government="jarldom", effects=dict(defence_water=0.25), drawbacks=dict(food_days=-0.15),
                      upkeep=dict(emeralds=1)),
    "reserve_rice": dict(government="shogunate", effects=dict(famine=3), drawbacks=dict(food_price=0.20),
                         upkeep=dict(emeralds=1)),
    "open_the_storehouses": dict(government="sapa_empire", effects=dict(famine=3), drawbacks=dict(famine_from_capital=1),
                                 upkeep=dict(influence=1, influenceEvery=10)),
    "mitma_resettlement": dict(government="sapa_empire", effects=dict(allegiance_conquered=10),
                               drawbacks=dict(happiness_conquered=-1), upkeep=dict(emeralds=2)),
    "cleruchy": dict(government="polis", effects=dict(growth=0.20, garrison=0.5), drawbacks=dict(allegiance=-10),
                     upkeep=dict(emeralds=2)),
    "athenian_standards": dict(government="polis", effects=dict(price=-0.05), drawbacks=dict(allegiance=-5),
                               upkeep=dict(emeralds=1)),
    "hosting": dict(government="clan_chiefdom", effects=dict(garrison=1.0), drawbacks=dict(food_days=-1),
                    upkeep=dict(emeralds=1), durationDays=10),
    "demand_tribute": dict(government="holy_lordship", effects=dict(levy=0.5), drawbacks=dict(allegiance=-5),
                           upkeep=dict(influence=1, influenceEvery=10)),
    "pledge_an_amt": dict(government="ecclesiastical_principality", effects=dict(pledge=10), drawbacks=dict(tax_target=-1.0),
                          target="largest", upkeep=dict(influence=1, influenceEvery=30)),
    "lease_the_urbura": dict(government="mining_free_town", effects=dict(rent=2), drawbacks=dict(output_ore=-0.20),
                             upkeep=dict(influence=1, influenceEvery=10)),
    "war_levy_on_estates": dict(government="military_order_state", effects=dict(levy=1.0),
                                drawbacks=dict(allegiance=-10, rebellion=1.0), upkeep=dict(influence=1, influenceEvery=10)),
    "border_reise": dict(government="military_order_state", effects=dict(legitimacy=3, plunder=2), drawbacks=dict(garrison=-0.5),
                         upkeep=dict(emeralds=1), durationDays=10),
    "surgun_resettlement": dict(government="sultanate", effects=dict(migrate=0.10, tax_target=-1.0), drawbacks=dict(happiness=-1),
                                target="smallest", upkeep=dict(emeralds=1), durationDays=30),
}
DECREE_KEYS = ["tax", "order", "output", "growth", "build", "garrison", "food_days", "food_price", "devotion", "culture",
               "allegiance", "happiness", "rebellion", "walls_minor", "legitimacy", "legitimacy_unstable", "dismiss_governor",
               "output_wood", "output_ore", "defence", "famine", "famine_from_capital", "price", "levy", "rent", "pledge",
               "plunder", "migrate"]
DECREE_SCOPES = ["", "_target", "_minority", "_village", "_conquered", "_water"]


def decree_file(d):
    out = dict(effects=d["effects"], drawbacks=d["drawbacks"],
               upkeep=dict(emeralds=d["upkeep"].get("emeralds", 0), perPeople=d["upkeep"].get("perPeople", 0),
                           influence=d["upkeep"].get("influence", 0), influenceEvery=d["upkeep"].get("influenceEvery", 0)),
               durationDays=d.get("durationDays", 0))
    if d["government"] is not None:
        out["government"] = d["government"]
    if d.get("target"):
        out["target"] = d["target"]
    return out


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
    # culture borders and the move from 03 (design 2 and 15)
    "colonynations.command.overhaul.border_off": "Culture borders are off here (overhaul.borders), or this dimension has not moved to them yet: "
                                                 "see /colonynations overhaul migrate.",
    "colonynations.command.overhaul.border_none": "No settlement holds chunk %1$s, %2$s.",
    "colonynations.command.overhaul.border_chunk": "Chunk %1$s, %2$s is held by %3$s of %4$s%5$s",
    "colonynations.command.overhaul.border_overflow": ", as an overflow chunk outside the region it holds",
    "colonynations.command.overhaul.border_settlement": "  Border: %1$s chunks in its region and %2$s overflow chunks; culture %3$s on the "
                                                        "last day, %4$s points towards the next chunk (costs %5$s); %6$s chunks taken by "
                                                        "culture, %8$s bought, surplus %7$s",
    "colonynations.command.overhaul.border_price": "  %1$s can buy it for %2$s emeralds (/colonynations overhaul buy, or the Realm Ledger's "
                                                   "settlement page).",
    "colonynations.command.overhaul.migrate_none": "%1$s has not started its move to culture borders (overhaul.borders off, or no "
                                                   "settlement there yet).",
    "colonynations.command.overhaul.migrate_status": "%1$s: move to culture borders %2$s (day %3$s); %4$s chunks under Territory 03, "
                                                     "%5$s kept, %6$s of them as overflow chunks, %7$s missing",
    "colonynations.command.overhaul.migrate_faction": "  %1$s: %2$s chunks before, %3$s after (%4$s overflow)",
    "colonynations.command.overhaul.migrate_missing": "  First missing chunks (%1$s listed): %2$s",
    "colonynations.command.overhaul.migrate.waiting": "waiting for the regions of every settlement and owned chunk",
    "colonynations.command.overhaul.migrate.done": "done",
    "colonynations.command.overhaul.migrate.failed": "stopped, chunks would be lost; Territory 03 keeps running and it is tried again tomorrow",
    "colonynations.command.overhaul.perf_border": "  Culture borders in %1$s: %2$s settlement updates, %3$s chunks taken by culture, %4$s "
                                                  "settlements waiting, %5$s chunks bought",
    # the Realm Ledger's settlement page, settlements/settlement (design 16, Phase 2 part 3)
    "colonynations.overhaul.ledger.title": "Settlement land",
    "colonynations.overhaul.ledger.no_faction": "You belong to no faction.",
    "colonynations.overhaul.ledger.not_yours": "This is not a settlement of your faction.",
    "colonynations.overhaul.ledger.yours": "Your settlements",
    "colonynations.overhaul.ledger.row": "%1$s: %2$s chunks",
    "colonynations.overhaul.ledger.none": "Your faction holds no settlement.",
    "colonynations.overhaul.ledger.region": "Region: %1$s",
    "colonynations.overhaul.ledger.region_none": "Region: none generated here yet",
    "colonynations.overhaul.ledger.no_border": "No culture border here yet (culture borders off, or this dimension has not moved to them).",
    "colonynations.overhaul.ledger.border": "Border: %1$s chunks in its region, %2$s outside it",
    "colonynations.overhaul.ledger.culture": "Culture %1$s on the last day; %2$s points towards the next chunk (costs %3$s); %4$s chunks "
                                             "taken by culture, %5$s bought",
    "colonynations.overhaul.ledger.surplus": "Surplus culture (its region is full): %1$s",
    "colonynations.overhaul.ledger.elsewhere": "You are in another dimension than this settlement.",
    "colonynations.overhaul.ledger.here": "Where you stand: chunk %1$s, %2$s",
    "colonynations.overhaul.ledger.held_own": "Held by %1$s.",
    "colonynations.overhaul.ledger.held_other": "Held by another settlement.",
    "colonynations.overhaul.ledger.price": "%1$s can buy it for %2$s emeralds (your inventory first, then your treasury).",
    "colonynations.overhaul.ledger.buy": "Buy",
    # buying chunks (design 2.3)
    "colonynations.overhaul.buy.done": "Bought chunk %1$s, %2$s for %3$s: %4$s emeralds.",
    "colonynations.overhaul.buy.rank": "Only your faction's Sovereign or a Lord can buy land.",
    "colonynations.overhaul.buy.too_poor": "The chunk costs %1$s emeralds and you have %2$s in your inventory and your treasury; nothing "
                                           "was taken.",
    "colonynations.overhaul.buy.no.off": "Land cannot be bought here: buying (overhaul.borders.buying) or culture borders are off.",
    "colonynations.overhaul.buy.no.not_yours": "Your faction has no settlement here to buy chunk %1$s, %2$s for.",
    "colonynations.overhaul.buy.no.not_ready": "This dimension has not moved to culture borders yet, so chunk %1$s, %2$s cannot be bought.",
    "colonynations.overhaul.buy.no.no_border": "Chunk %1$s, %2$s cannot be bought yet: the settlement has not made its first claim.",
    "colonynations.overhaul.buy.no.not_holder": "Chunk %1$s, %2$s cannot be bought: only a settlement that holds its region (not an "
                                                "outpost) buys land.",
    "colonynations.overhaul.buy.no.not_generated": "Chunk %1$s, %2$s cannot be bought yet: its region is not generated.",
    "colonynations.overhaul.buy.no.held": "Chunk %1$s, %2$s is already held.",
    "colonynations.overhaul.buy.no.other_region": "Chunk %1$s, %2$s lies outside the settlement's region.",
    "colonynations.overhaul.buy.no.not_touching": "Chunk %1$s, %2$s is not next to the settlement's border.",
    "colonynations.overhaul.buy.no.too_far": "Chunk %1$s, %2$s is too far from the Town Hall to buy; it can only come by culture.",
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
    # site tiers and their hut caps (design 3.1 and 3.3)
    "colonynations.overhaul.tier.faction_capital": "faction capital",
    "colonynations.overhaul.tier.province_capital": "province capital",
    "colonynations.overhaul.tier.minor": "minor settlement",
    "colonynations.overhaul.tier.outpost": "outpost",
    "colonynations.overhaul.tier.none": "no site tier",
    "colonynations.overhaul.tier.full": "%1$s (%2$s) holds %3$s of %4$s huts: no new hut can be placed there until one is removed.",
    "colonynations.overhaul.tier.open": "%1$s (%2$s) holds %3$s of %4$s huts: new huts can be placed there again.",
    "colonynations.overhaul.tier.lifted": "%1$s no longer has a hut cap from its site tier: placing huts is allowed again.",
    "colonynations.overhaul.tier.undo": "%1$s (%2$s) already holds %3$s of %4$s huts: %5$s was taken down and given back.",
    "colonynations.overhaul.ledger.tier_cap": "Site tier: %1$s; %2$s of %3$s huts",
    "colonynations.overhaul.ledger.tier": "Site tier: %1$s; %2$s huts, no cap",
    "colonynations.overhaul.ledger.tier_outpost": "Site tier: %1$s (the outpost rules cap its huts)",
    "colonynations.command.overhaul.tier_head": "Site tiers in region %1$s:",
    "colonynations.command.overhaul.tier_off": "Site tiers are off (overhaul.tiers.enabled); settlements in region %1$s:",
    "colonynations.command.overhaul.tier_row": "  %1$s (%2$s): %3$s, %4$s of %5$s huts",
    "colonynations.command.overhaul.tier_row_open": "  %1$s (%2$s): %3$s, %4$s huts, no cap from its site tier",
    "colonynations.command.overhaul.tier_empty": "  No settlement stands in this region.",
    # walls of AI capitals (design 3.4)
    "colonynations.overhaul.wall.raising": "Wall: being raised to %1$s, %2$s of %3$s pieces built; defence +%4$s",
    "colonynations.overhaul.wall.standing": "Wall: %1$s; defence +%2$s",
    "colonynations.overhaul.wall.planned": "Wall: planned around the town (%1$s pieces), none built yet",
    "colonynations.command.overhaul.tier_wall": "    %1$s",
    "colonynations.command.overhaul.tier_not_generated": "The region here is not generated yet.",
    # Allegiance and Free Cities (design 4.3, Phase 3 part 2)
    "colonynations.overhaul.allegiance.free_city": "%1$s has risen against %2$s and is now the Free City %3$s.",
    "colonynations.overhaul.allegiance.joined": "The Free City %1$s has joined %2$s.",
    "colonynations.overhaul.allegiance.rebellion": "%1$s rebels for %2$s days and its Allegiance falls by 20; Colony Nations counts no simulated output from it meanwhile. Raise its Allegiance and order (happiness, food, guards, lower taxes) to calm it.",
    "colonynations.faction.history.free_city": "%1$s rose up and became the Free City %2$s",
    "colonynations.overhaul.ledger.allegiance": "Allegiance: %1$s of 100, moving toward %2$s",
    "colonynations.overhaul.ledger.allegiance_new": "Allegiance: %1$s of 100 (counted from the next game day)",
    "colonynations.overhaul.ledger.order": "Public order: %1$s, moving toward %2$s; its province %3$s (output x %4$s)",
    "colonynations.overhaul.order.band": "A rebel band struck %1$s: public order in its province has fallen below -50.",
    "colonynations.overhaul.ledger.free_city": "A Free City (a minor faction) since day %1$s",
    "colonynations.overhaul.ledger.rebel": "Rebelling: no simulated output until day %1$s",
    "colonynations.command.overhaul.allegiance_head": "Allegiance within 64 chunks (overhaul day %1$s):",
    "colonynations.command.overhaul.allegiance_off": "Allegiance is off (overhaul.allegiance.enabled, or regions are off).",
    "colonynations.command.overhaul.allegiance_row": "  %1$s (%2$s): %3$s, moving toward %4$s",
    "colonynations.command.overhaul.allegiance_row_new": "  %1$s (%2$s): %3$s, not counted yet",
    "colonynations.command.overhaul.allegiance_terms": "    same %1$s, capitals %2$s, governor %3$s, happiness %4$s, guards %5$s, religion %6$s, network %7$s, foreign -%8$s, conquest -%9$s",
    "colonynations.command.overhaul.allegiance_free": "    a Free City since day %1$s; %2$s presses hardest (%3$s of %4$s days in a row)",
    "colonynations.command.overhaul.allegiance_free_open": "    a Free City since day %1$s; no faction presses hard enough to take it in",
    "colonynations.command.overhaul.allegiance_rebel": "    rebelling until overhaul day %1$s (no simulated output)",
    "colonynations.command.overhaul.order_row": "    public order %1$s, moving toward %2$s; province %3$s, output x %4$s",
    "colonynations.command.overhaul.order_terms": "    happiness %1$s, food %2$s, tax %3$s, guards %4$s, decrees %5$s, conquest %6$s, captives %7$s, religion %8$s",
    "colonynations.command.overhaul.allegiance_empty": "  No settlement of a faction stands within 64 chunks.",
    # governors (design 6 and 6.1, Phase 3 part 4)
    "colonynations.overhaul.governor.spec.economy": "Economy",
    "colonynations.overhaul.governor.spec.order": "Order",
    "colonynations.overhaul.governor.spec.military": "Military",
    "colonynations.overhaul.governor.spec.faith": "Faith",
    "colonynations.overhaul.governor.spec.growth": "Growth",
    "colonynations.overhaul.governor.spec.culture": "Culture",
    "colonynations.overhaul.governor.office.generic": "Governor",
    "colonynations.overhaul.governor.office.sheriff": "Sheriff",
    "colonynations.overhaul.governor.office.jarl": "Jarl",
    "colonynations.overhaul.governor.office.daikan": "Daikan",
    "colonynations.overhaul.governor.office.nomarch": "Nomarch",
    "colonynations.overhaul.governor.office.toqrikoq": "T'oqrikoq",
    "colonynations.overhaul.governor.office.episkopos": "Episkopos",
    "colonynations.overhaul.governor.office.rettore": "Rettore",
    "colonynations.overhaul.governor.office.uirri": "Uirrí",
    "colonynations.overhaul.governor.office.sajal": "Sajal",
    "colonynations.overhaul.governor.office.amtmann": "Amtmann",
    "colonynations.overhaul.governor.office.urburer": "Urburéř",
    "colonynations.overhaul.governor.office.komtur": "Komtur",
    "colonynations.overhaul.governor.office.sancakbeyi": "Sancakbeyi",
    "colonynations.overhaul.governor.appointed": "%1$s (%2$s seat) now governs %3$s as %4$s, with the %5$s specialisation.",
    "colonynations.overhaul.governor.ended": "%1$s no longer governs %2$s: %3$s.",
    "colonynations.overhaul.governor.reason.dismissed": "dismissed",
    "colonynations.overhaul.governor.reason.lost": "the faction no longer holds it",
    "colonynations.overhaul.governor.reason.vacant": "the seat is empty",
    "colonynations.overhaul.governor.reason.gone": "the faction is gone",
    "colonynations.overhaul.ledger.governor": "Governor: %1$s, %2$s (%3$s) of %4$s",
    "colonynations.overhaul.ledger.governor_none": "Governor: none",
    "colonynations.command.overhaul.governor_off": "Governors are off (overhaul.governors.enabled, or Allegiance or regions are off).",
    "colonynations.command.overhaul.governor_head": "Governors of %1$s (%2$s):",
    "colonynations.command.overhaul.governor_row": "  %1$s: %2$s (%3$s seat), %4$s, since overhaul day %5$s",
    "colonynations.command.overhaul.governor_empty": "  No governor is appointed.",
    "colonynations.command.overhaul.governor_ok": "Appointed: %1$s governs %2$s as %3$s (%4$s). It costs 1 emerald a day and the seat counts as vacant while it governs.",
    "colonynations.command.overhaul.governor_dismissed": "Dismissed the governor of %1$s.",
    "colonynations.command.overhaul.governor_no": "Cannot appoint: %1$s",
    "colonynations.command.overhaul.governor_none_here": "No governor of your faction governs %1$s.",
    "colonynations.command.overhaul.governor_not_yours": "Only your faction's Sovereign or a Lord may appoint or dismiss its governors.",
    "colonynations.command.overhaul.governor_no_town": "No settlement of your faction stands within 64 chunks.",
    "colonynations.overhaul.governor.verdict.off": "governors are off",
    "colonynations.overhaul.governor.verdict.no_government": "the faction has no government yet",
    "colonynations.overhaul.governor.verdict.bad_spec": "unknown specialisation",
    "colonynations.overhaul.governor.verdict.bad_seat": "not a council seat",
    "colonynations.overhaul.governor.verdict.seat_empty": "no councillor holds that seat",
    "colonynations.overhaul.governor.verdict.seat_busy": "that councillor already governs elsewhere",
    "colonynations.overhaul.governor.verdict.taken": "it already has a governor (dismiss that one first)",
    "colonynations.overhaul.governor.verdict.not_held": "your faction holds no settlement there",
    "colonynations.overhaul.governor.verdict.no_seat": "your faction does not hold the province capital",
    "colonynations.overhaul.governor.verdict.no_province": "this settlement is not in a province",
    "colonynations.overhaul.governor.target.province": "the province %1$s",
    # region and province names on the maps' tooltips (design 1.3)
    "colonynations.overhaul.map.tooltip.region": "Region: %1$s",
    "colonynations.overhaul.map.tooltip.island": "Island: %1$s",
    "colonynations.overhaul.map.tooltip.province": "Province: %1$s",
}


DECREE_NAMES = {
    "tax_collection": "Tax Collection", "grain_distribution": "Grain Distribution", "keep_the_peace": "Keep the Peace",
    "muster": "Muster", "encourage_faith": "Encourage Faith", "public_works": "Public Works",
    "inquest_of_sheriffs": "Inquest of Sheriffs", "veitsla": "Veitsla", "temple_registers": "Temple Registers",
    "heavier_rice_levy": "Heavier Rice Levy", "seasonal_corvee": "Seasonal Corvée", "count_of_the_taxable": "Count of the Taxable",
    "temple_immunity": "Temple Immunity", "mita_turn": "Mit'a Turn", "overseers_and_garrison": "Overseers and Garrison",
    "harbour_works_tax": "Harbour-Works Tax", "military_land_grants": "Military Land Grants", "syndics_tour": "Syndics' Tour",
    "coyne_and_livery": "Coyne and Livery", "sajal_monuments": "The Sajal's Own Monuments",
    "land_tax_with_estates": "Land Tax with the Estates", "renew_the_council": "Renew the Council",
    "settlers_with_free_years": "Settlers with Free Years", "derbend_villages": "Derbend Villages",
    "afforestation": "Afforestation", "scutage": "Scutage", "ship_levy": "Ship Levy", "reserve_rice": "Reserve Rice",
    "open_the_storehouses": "Open the Storehouses", "mitma_resettlement": "Mitma Resettlement", "cleruchy": "Cleruchy",
    "athenian_standards": "Athenian Coins, Weights and Measures", "hosting": "Hosting", "demand_tribute": "Demand Tribute",
    "pledge_an_amt": "Pledge an Amt", "lease_the_urbura": "Lease the Urbura", "war_levy_on_estates": "War Levy on the Estates",
    "border_reise": "Border Reise", "surgun_resettlement": "Sürgün",
}
DECREE_LANG = {
    "colonynations.overhaul.decree.key.tax": "Tax %1$s",
    "colonynations.overhaul.decree.key.order": "Public Order %1$s",
    "colonynations.overhaul.decree.key.output": "Output %1$s",
    "colonynations.overhaul.decree.key.growth": "Growth %1$s",
    "colonynations.overhaul.decree.key.build": "Construction %1$s",
    "colonynations.overhaul.decree.key.garrison": "Guards' weight in order %1$s",
    "colonynations.overhaul.decree.key.food_days": "Food days a day %1$s (up to 10)",
    "colonynations.overhaul.decree.key.food_price": "Food price %1$s",
    "colonynations.overhaul.decree.key.devotion": "Devotion %1$s",
    "colonynations.overhaul.decree.key.culture": "Culture a day %1$s",
    "colonynations.overhaul.decree.key.allegiance": "Allegiance %1$s",
    "colonynations.overhaul.decree.key.happiness": "Happiness %1$s",
    "colonynations.overhaul.decree.key.rebellion": "Chance of rebel bands %1$s",
    "colonynations.overhaul.decree.key.walls_minor": "Minor settlements raise a palisade",
    "colonynations.overhaul.decree.key.legitimacy": "Legitimacy %1$s when issued",
    "colonynations.overhaul.decree.key.legitimacy_unstable": "Legitimacy %1$s when issued while Stability is below 50",
    "colonynations.overhaul.decree.key.dismiss_governor": "The province's governor is dismissed",
    "colonynations.overhaul.decree.key.output_wood": "Timber output %1$s",
    "colonynations.overhaul.decree.key.output_ore": "Ore output %1$s",
    "colonynations.overhaul.decree.key.defence": "Defence %1$s",
    "colonynations.overhaul.decree.key.famine": "In a famine, %1$s days of food",
    "colonynations.overhaul.decree.key.famine_from_capital": "Famine food drawn from the faction capital's stores",
    "colonynations.overhaul.decree.key.price": "Prices %1$s",
    "colonynations.overhaul.decree.key.levy": "Levy of %1$s emeralds a day per 10 people from the towns' purses",
    "colonynations.overhaul.decree.key.rent": "Rent of %1$s emeralds a day",
    "colonynations.overhaul.decree.key.pledge": "Pledge: %1$s emeralds per 10 people of the town when issued, paid back when revoked",
    "colonynations.overhaul.decree.key.plunder": "Plunder: %1$s emeralds per 10 people of the province when issued",
    "colonynations.overhaul.decree.key.migrate": "Resettlement: a share of %1$s of each other town's people moves there when issued",
    "colonynations.overhaul.decree.scope.seat": " (province capital only)",
    "colonynations.overhaul.decree.scope.temple": " (the town with the highest temple only)",
    "colonynations.overhaul.decree.scope.minority": " (where the state religion is a minority)",
    "colonynations.overhaul.decree.scope.village": " (villages and hamlets)",
    "colonynations.overhaul.decree.scope.conquered": " (towns once captured)",
    "colonynations.overhaul.decree.scope.water": " (towns by water)",
    "colonynations.overhaul.decree.scope.largest": " (the pledged town: the most people, not the capital)",
    "colonynations.overhaul.decree.scope.smallest": " (the resettled town: the fewest people)",
    "colonynations.overhaul.decree.upkeep.emeralds": "%1$s emeralds a day",
    "colonynations.overhaul.decree.upkeep.per_people": "1 emerald a day per %1$s people",
    "colonynations.overhaul.decree.upkeep.influence": "%1$s Influence every %2$s days",
    "colonynations.overhaul.decree.duration": "for %1$s days",
    "colonynations.overhaul.decree.verdict.ok": "issued",
    "colonynations.overhaul.decree.verdict.off": "decrees are off",
    "colonynations.overhaul.decree.verdict.no_government": "the faction has no government yet",
    "colonynations.overhaul.decree.verdict.unknown": "no such decree",
    "colonynations.overhaul.decree.verdict.wrong_government": "your government has no such institution",
    "colonynations.overhaul.decree.verdict.no_province": "this settlement is not in a province",
    "colonynations.overhaul.decree.verdict.not_whole": "your faction does not own every region of the province",
    "colonynations.overhaul.decree.verdict.no_slot": "every decree slot of the province is taken (1 + Authority / 34)",
    "colonynations.overhaul.decree.verdict.active": "it is already in force there",
    "colonynations.overhaul.decree.verdict.cooldown": "it was revoked there too recently",
    "colonynations.overhaul.decree.verdict.no_influence": "not enough Influence to issue it",
    "colonynations.overhaul.decree.reason.revoked": "revoked",
    "colonynations.overhaul.decree.reason.lost": "the faction no longer owns the whole province",
    "colonynations.overhaul.decree.reason.influence": "no Influence for its upkeep",
    "colonynations.overhaul.decree.reason.expired": "its time ran out",
    "colonynations.overhaul.decree.reason.government": "the government changed",
    "colonynations.overhaul.decree.reason.gone": "the faction is gone",
    "colonynations.overhaul.decree.issued": "%1$s issued %2$s in %3$s.",
    "colonynations.overhaul.decree.ended": "%1$s's decree %2$s in %3$s ended: %4$s.",
    "colonynations.overhaul.ledger.decrees": "Decrees: %1$s of %2$s slots",
    "colonynations.overhaul.ledger.decrees_locked": "Decrees: own every region of this province to issue them",
    "colonynations.overhaul.ledger.decree_row": "  %1$s (since overhaul day %2$s%3$s): %4$s; upkeep %5$s",
    "colonynations.overhaul.ledger.decree_until": ", until day %1$s",
    "colonynations.overhaul.ledger.decree_offer": "%1$s: %2$s; upkeep %3$s",
    "colonynations.overhaul.ledger.decree_issue": "Issue",
    "colonynations.overhaul.ledger.decree_revoke": "Revoke",
    "colonynations.command.overhaul.decree_off": "Provincial Decrees are off (overhaul.decrees.enabled, or Allegiance or regions are off).",
    "colonynations.command.overhaul.decree_head": "Decrees of %1$s in %2$s (%3$s of %4$s slots, Influence %5$s):",
    "colonynations.command.overhaul.decree_row": "  %1$s: %2$s",
    "colonynations.command.overhaul.decree_empty": "  No decree is in force.",
    "colonynations.command.overhaul.decree_can": "  Can issue: %1$s",
    "colonynations.command.overhaul.decree_ok": "Issued %1$s in %2$s. Upkeep: %3$s.",
    "colonynations.command.overhaul.decree_revoked": "Revoked %1$s in %2$s. It cannot be issued there again for a while (10 days by default).",
    "colonynations.command.overhaul.decree_no": "Cannot issue: %1$s",
    "colonynations.command.overhaul.decree_none_here": "No decree %1$s is in force in %2$s.",
    "colonynations.command.overhaul.decree_not_yours": "Only your faction's Sovereign or a Lord may issue or revoke its decrees.",
}
for _did, _name in DECREE_NAMES.items():
    DECREE_LANG["colonynations.overhaul.decree.name." + _did] = _name


# Phase 5 part 1 (design 8.4): the grievance one faction gets against another per transgression (data grievance_rules/).
# value: the grievance added; early: the multiplier for a treaty broken within earlyBreakDays of signing; continues: the
# transgression lasts (an occupied capital, a forced conversion) and slows the victim's decay while it does. Game rules
# with the design's starting values, not a historical claim (spec 10 section 6.3 names the transgressions).
GRIEVANCE_RULES = {
    "denounce": dict(value=20),
    "war": dict(value=30),
    "surprise_war": dict(value=60),
    "broken_promise": dict(value=25),
    "refused_promise": dict(value=10),
    "treaty_break": dict(value=30, early=1.5),
    "claimed_region": dict(value=15),
    "capital_occupied": dict(value=40, continues=True),
    "loot": dict(value=25),
    "raze": dict(value=50),
    # Phase 7 part 2 (design 12.1): sacked a town and left it.
    "sack": dict(value=30),
    "forced_conversion": dict(value=20, continues=True),
    # Phase 6 part 4 (design 10.3): a target that lost a Coalition Crisis, held by each winner.
    "crisis_lost": dict(value=20),
}

GRIEVANCE_NAMES = {
    "denounce": "denounced us", "war": "declared war on us", "surprise_war": "a surprise war on us",
    "broken_promise": "broke a promise to us", "refused_promise": "refused us a promise", "treaty_break": "broke a treaty with us",
    "claimed_region": "settled in a region we claim", "capital_occupied": "occupies our capital", "loot": "looted a settlement of ours",
    "raze": "razed a settlement of ours", "sack": "sacked a settlement of ours", "forced_conversion": "converted a settlement of ours by force",
    "crisis_lost": "lost a crisis to our coalition",
}

_LEADER = "colonynations.overhaul.ledger.leader."
DIPLOMACY_LANG = {
    # Reliability levels (design 8.3): this project's own names
    "colonynations.overhaul.reliability.oath_breaker": "Oath-breaker",
    "colonynations.overhaul.reliability.doubtful": "Doubtful",
    "colonynations.overhaul.reliability.fair": "Fair",
    "colonynations.overhaul.reliability.steadfast": "Steadfast",
    "colonynations.overhaul.reliability.honourable": "Honourable",
    # deal refusals (diplomacy/ProposalEvaluator.Reason) and the declaration rule (war/Wars#check)
    "colonynations.reason.unreliable": "They sign no alliance or defensive pact with an Oath-breaker (Reliability below 20).",
    "colonynations.reason.needs_friendship": "An alliance or defensive pact needs a declared friendship running or held in the last 30 days.",
    "colonynations.reason.denounced": "A denouncement between you is running.",
    "colonynations.war.refused.friends": "A declared friendship between them is running.",
    # opinion modifiers
    "colonynations.overhaul.modifier.denounced": "Denounced us",
    "colonynations.overhaul.modifier.grievances_seen": "Wronged our friends",
    # the world's diplomatic log
    "colonynations.overhaul.log.denounced": "%1$s denounced %2$s.",
    "colonynations.overhaul.log.denounce_ended": "The denouncement of %2$s by %1$s ended.",
    "colonynations.overhaul.log.formal_war": "%1$s now holds a casus belli of formal war against %2$s.",
    # chat news to the members of both factions and to players who know both
    "colonynations.overhaul.denounce.news.made": "%1$s has denounced %2$s.",
    "colonynations.overhaul.denounce.news.formal_war": "%1$s now holds a casus belli of formal war against %2$s.",
    "colonynations.overhaul.denounce.news.ended": "The denouncement of %2$s by %1$s has ended.",
    # Denouncements.Verdict
    "colonynations.overhaul.denounce.ok": "Denounced.",
    "colonynations.overhaul.denounce.off": "Denouncements are off in this world.",
    "colonynations.overhaul.denounce.invalid": "There is no such faction.",
    "colonynations.overhaul.denounce.unmet": "Your faction has not met them.",
    "colonynations.overhaul.denounce.at_war": "You are at war with them already.",
    "colonynations.overhaul.denounce.friends": "A declared friendship between you is running: friends cannot denounce each other.",
    "colonynations.overhaul.denounce.allied": "You are bound to them by an alliance, defensive pact or vassal treaty.",
    "colonynations.overhaul.denounce.already": "You denounce them already.",
    # the Realm Ledger's leader page, diplomacy/leader[/<faction>]
    _LEADER + "title": "Leaders and their word",
    _LEADER + "off": "The overhaul's diplomacy rules are off in this world (overhaul.diplomacy in colonynations-overhaul-server.toml).",
    _LEADER + "no_faction": "You belong to no faction.",
    _LEADER + "unknown": "Your faction has not met this faction.",
    _LEADER + "reliability_them": "%1$s: Reliability %2$s of 100 (%3$s). Every AI faction adds %4$s to the value of a deal with them.",
    _LEADER + "reliability_you": "Your faction, %1$s: Reliability %2$s of 100 (%3$s). Every AI faction adds %4$s to the value of a deal with you.",
    _LEADER + "oath_breaker": "No AI faction signs an alliance or defensive pact with %1$s while its Reliability is below 20. It recovers 0.15 a day up to 60.",
    _LEADER + "grievance_them": "Their grievance against you: %1$s (last: %2$s). It takes %3$s off the value of your deals to them.",
    _LEADER + "grievance_them_none": "They hold no grievance against you.",
    _LEADER + "grievance_them_cb": "At 60 or more they hold the casus belli Grievances against you: a war they declare costs them no Reliability.",
    _LEADER + "grievance_you": "Your grievance against them: %1$s (last: %2$s). An AI faction would take %3$s off the value of their deals.",
    _LEADER + "grievance_you_none": "You hold no grievance against them.",
    _LEADER + "grievance_you_cb": "At 60 or more you hold the casus belli Grievances against them: a war you declare costs you no Reliability.",
    _LEADER + "continuing": "Still going on, so the grievance fades slowly: %1$s",
    _LEADER + "friends": "Declared friendship: %1$s days left. Neither side may denounce or declare war on the other.",
    _LEADER + "friends_held": "Your declared friendship ended recently: an alliance or defensive pact may still be signed for %1$s more days.",
    _LEADER + "friends_none": "No declared friendship. An alliance or defensive pact needs one running or held in the last 30 days.",
    _LEADER + "denouncing": "You denounce them: %1$s days left. Your casus belli of formal war comes in %2$s days.",
    _LEADER + "denouncing_cb": "You denounce them: %1$s days left. You hold a casus belli of formal war against them.",
    _LEADER + "denounced_by": "They denounce you: %1$s days left. Their casus belli of formal war comes in %2$s days.",
    _LEADER + "denounced_by_cb": "They denounce you: %1$s days left. They hold a casus belli of formal war against you.",
    _LEADER + "denounce_offer": "Denounce %1$s before the world.",
    _LEADER + "denounce": "Denounce...",
    _LEADER + "denounce_warn": "Denounce %1$s? For %2$s days open borders between you end and cannot be signed again, they think less of you (-20), "
                               "their grievance against you becomes %3$s, and after %4$s days you hold a casus belli of formal war against them.",
    _LEADER + "denounce_confirm": "Confirm the denouncement.",
    _LEADER + "confirm": "Denounce",
    _LEADER + "denounced": "You denounced %1$s.",
    _LEADER + "back": "Back to your faction",
    _LEADER + "none_met": "Your faction has met no other faction yet.",
    _LEADER + "known": "Factions you have met",
    _LEADER + "row": "%1$s: Reliability %2$s (%3$s); their grievance against you %4$s, yours against them %5$s %6$s",
    _LEADER + "tag_friends": "[friends]",
    _LEADER + "tag_denouncing": "[you denounce them]",
    _LEADER + "tag_denounced": "[they denounce you]",
    # /colonynations overhaul diplomacy ... (op)
    "colonynations.command.overhaul.diplomacy_off": "The overhaul's diplomacy rules are off (overhaul.diplomacy).",
    "colonynations.command.overhaul.diplomacy_no_faction": "No such faction: %1$s",
    "colonynations.command.overhaul.diplomacy_no_own": "You belong to no faction; name one with: diplomacy faction <id>",
    "colonynations.command.overhaul.diplomacy_head": "%1$s (%2$s): Reliability %3$s (%4$s), deal value %5$s; overhaul day %6$s, diplomacy last ran on day %7$s, Colony Nations day %8$s",
    "colonynations.command.overhaul.diplomacy_grievance": "  grievance of %1$s against %2$s: %3$s (last %4$s on day %5$s; continuing: %6$s; casus belli held: %7$s)",
    "colonynations.command.overhaul.diplomacy_friend": "  declared friendship with %1$s: %2$s days left",
    "colonynations.command.overhaul.diplomacy_denounce": "  %1$s denounces %2$s: %3$s days left, formal war in %4$s days",
    "colonynations.command.overhaul.diplomacy_denounce_cb": "  %1$s denounces %2$s: %3$s days left, formal war casus belli held",
    "colonynations.command.overhaul.diplomacy_day": "Diplomacy day %1$s: %2$s step(s); %3$s grievance score(s), %4$s third-party modifier(s), %5$s grievances claim(s), %6$s denouncement(s); AI denounced: %7$s",
    "colonynations.command.overhaul.diplomacy_refused": "Refused: %1$s",
    "colonynations.command.overhaul.diplomacy_denounced": "%1$s denounced %2$s.",
    "colonynations.command.overhaul.diplomacy_grievance_bad": "Unknown rule or faction, or the same faction twice (rules: %1$s).",
    "colonynations.command.overhaul.diplomacy_grievance_added": "Grievance of %1$s against %2$s: +%3$s, now %4$s.",
    "colonynations.command.overhaul.diplomacy_reliability_set": "%1$s: Reliability %2$s (%3$s).",
}
for _gid, _name in GRIEVANCE_NAMES.items():
    DIPLOMACY_LANG["colonynations.overhaul.grievance." + _gid] = _name

# Phase 5 part 2 (design 8.2, 8.9): leader agendas (data agendas/). A public agenda belongs to one of 02's goals (02's goal
# weights per government decide which goals a government's leaders hold), fixed and visible; the likes and dislikes are
# this project's game rules. Hidden agendas: drawn per leader with weight 1 plus the leader traits' weights. Conditions: the vocabulary of
# overhaul/diplomacy/Agendas.java ("treaty:<type>" = that treaty in force with them).
AGENDAS = {
    # public, one per goal
    "civic_prestige": dict(kind="public", goal="civic_prestige", likes=["treaty:research_exchange", "reliable"], dislikes=["unreliable"]),
    "faith_propagation": dict(kind="public", goal="faith_propagation", likes=["same_faith"], dislikes=["other_faith"]),
    "hegemony": dict(kind="public", goal="hegemony", likes=["treaty:tribute_treaty", "treaty:vassal_treaty"], dislikes=["stronger"]),
    "homeland_defense": dict(kind="public", goal="homeland_defense", likes=["treaty:non_aggression", "treaty:defensive_pact"], dislikes=["near"]),
    "maritime_commerce": dict(kind="public", goal="maritime_commerce", likes=["treaty:trade_agreement", "trade_partner"], dislikes=["embargo"]),
    "mineral_wealth": dict(kind="public", goal="mineral_wealth", likes=["trade_partner"], dislikes=["near", "embargo"]),
    "monumental_legacy": dict(kind="public", goal="monumental_legacy", likes=["gift", "treaty:marriage_alliance"], dislikes=["at_war"]),
    "provisioning_and_infrastructure": dict(kind="public", goal="provisioning_and_infrastructure",
                                            likes=["treaty:open_borders", "trade_partner"], dislikes=["embargo"]),
    "raiding_and_tribute": dict(kind="public", goal="raiding_and_tribute", likes=["treaty:tribute_treaty", "shared_enemy"], dislikes=["larger"]),
    "self_sufficient_seclusion": dict(kind="public", goal="self_sufficient_seclusion", likes=[], dislikes=["many_treaties", "missionaries", "near"]),
    "territorial_expansion": dict(kind="public", goal="territorial_expansion", likes=["weaker"], dislikes=["near", "larger"]),
    # hidden, drawn per leader
    "hoarder": dict(kind="hidden", traits={"greedy": 3}, likes=["gift", "trade_partner"], dislikes=["richer"]),
    "fortifier": dict(kind="hidden", traits={"cautious": 3, "paranoid": 1}, likes=["treaty:non_aggression", "treaty:defensive_pact"],
                      dislikes=["at_war"]),
    "expansionist": dict(kind="hidden", traits={"ambitious": 3}, likes=["weaker"], dislikes=["larger"]),
    "zealot": dict(kind="hidden", traits={"pious_leader": 3}, likes=["same_faith"], dislikes=["other_faith"]),
    "honour_bound": dict(kind="hidden", traits={"honorable": 3}, likes=["reliable"], dislikes=["unreliable"]),
    "warmonger": dict(kind="hidden", traits={"brave": 2, "cruel": 2}, likes=["at_war", "shared_enemy"], dislikes=["treaty:non_aggression"]),
    "schemer": dict(kind="hidden", traits={"cunning": 3}, likes=["weaker"], dislikes=["embassy"]),
    "sage": dict(kind="hidden", traits={"wise": 3}, likes=["treaty:research_exchange"], dislikes=["at_war"]),
    "courtier": dict(kind="hidden", traits={"charismatic": 3, "generous": 2}, likes=["many_treaties", "delegation"], dislikes=["embargo"]),
    "recluse": dict(kind="hidden", traits={"paranoid": 3}, likes=[], dislikes=["delegation", "embassy", "near"]),
}

AGENDA_NAMES = {
    "civic_prestige": "Civic prestige", "faith_propagation": "Spreading the faith", "hegemony": "Hegemony",
    "homeland_defense": "Defending the homeland", "maritime_commerce": "Maritime commerce", "mineral_wealth": "Mineral wealth",
    "monumental_legacy": "A monumental legacy", "provisioning_and_infrastructure": "Provisions and roads",
    "raiding_and_tribute": "Raiding and tribute", "self_sufficient_seclusion": "Seclusion", "territorial_expansion": "Expansion",
    "hoarder": "Hoarder", "fortifier": "Fortifier", "expansionist": "Expansionist", "zealot": "Zealot", "honour_bound": "Honour-bound",
    "warmonger": "Warmonger", "schemer": "Schemer", "sage": "Sage", "courtier": "Courtier", "recluse": "Recluse",
}

AGENDA_CONDITIONS = {
    "treaty": "%1$s with them",
    "embargo": "an embargo between you", "trade_partner": "trading with them", "gift": "a recent gift to them",
    "at_war": "being at war with anyone", "shared_enemy": "fighting an enemy of theirs", "stronger": "being stronger than them",
    "weaker": "being weaker than them", "richer": "being much richer than them", "larger": "holding more settlements than them",
    "near": "settlements within 32 chunks of theirs", "same_faith": "sharing their faith", "other_faith": "holding another faith",
    "missionaries": "missionaries in their settlements", "reliable": "a Reliability of 60 or more", "unreliable": "a Reliability below 40",
    "many_treaties": "three or more treaties with anyone", "delegation": "delegations exchanged with them",
    "embassy": "embassies exchanged with them",
}

_VIS_NAMES = ["None", "Contact", "Delegation", "Embassy", "Shared"]
_VIS_SHOWS = [
    "You have not met them.",
    "You see their public agenda. Balance of Power estimates of them are within 40%. Their Reliability and grievances do not show.",
    "You also see their Reliability and grievances. Estimates within 20%.",
    "You also see their leader's hidden agenda. Estimates within 15%.",
    "Allies: you see everything above. Estimates within 5%.",
]
for _i in range(5):
    DIPLOMACY_LANG[f"colonynations.overhaul.visibility.level.{_i}"] = _VIS_NAMES[_i]
    DIPLOMACY_LANG[f"colonynations.overhaul.visibility.shows.{_i}"] = _VIS_SHOWS[_i]
DIPLOMACY_LANG.update({
    # Visibility.Verdict
    "colonynations.overhaul.visibility.ok": "Exchanged.",
    "colonynations.overhaul.visibility.off": "Visibility levels are off in this world.",
    "colonynations.overhaul.visibility.invalid": "There is no such faction.",
    "colonynations.overhaul.visibility.unmet": "Your faction has not met them.",
    "colonynations.overhaul.visibility.at_war": "You are at war with them: no delegation or embassy while it lasts.",
    "colonynations.overhaul.visibility.denounced": "A denouncement between you is running: delegations and embassies were sent home.",
    "colonynations.overhaul.visibility.already": "You have that exchange with them already.",
    "colonynations.overhaul.visibility.no_delegation": "An embassy needs delegations exchanged first.",
    "colonynations.overhaul.visibility.no_hall": "An embassy needs an Envoy Hall in your capital and in theirs.",
    "colonynations.overhaul.visibility.refused": "They do not think well enough of you (a delegation needs their opinion of you at -20 or more, an embassy at 0 or more).",
    "colonynations.overhaul.visibility.poor": "Not enough emeralds in the treasury.",
    "colonynations.overhaul.log.delegation": "%1$s and %2$s exchanged delegations.",
    "colonynations.overhaul.log.embassy": "%1$s and %2$s exchanged embassies.",
    "colonynations.overhaul.agenda.cond.treaty": AGENDA_CONDITIONS["treaty"],
    # leader page
    _LEADER + "visibility": "Visibility: %1$s (%2$s of 4). %3$s",
    _LEADER + "unseen": "Their Reliability and their grievance against you show from a delegation.",
    _LEADER + "row_unseen": "%1$s: visibility %2$s; your grievance against them %3$s %4$s",
    _LEADER + "delegation_offer": "Exchange delegations with %1$s: it costs you %2$s emeralds, and they accept if their opinion of you is -20 or more.",
    _LEADER + "delegation_button": "Exchange delegations",
    _LEADER + "embassy_offer": "Exchange embassies with %1$s: it costs you %2$s emeralds, needs an Envoy Hall in each capital, and they accept at opinion 0 or more.",
    _LEADER + "embassy_button": "Exchange embassies",
    _LEADER + "exchanged_delegation": "You exchanged delegations with %1$s.",
    _LEADER + "exchanged_embassy": "You exchanged embassies with %1$s.",
    _LEADER + "agenda_public": "Public agenda: %1$s. Their opinion of you from it: %2$s (0.5 a day, at most 15).",
    _LEADER + "agenda_hidden": "Hidden agenda: %1$s. Their opinion of you from it: %2$s (0.5 a day, at most 15).",
    _LEADER + "agenda_hidden_unknown": "Hidden agenda: unknown. An embassy reveals it, and an ally that knows it may tell you.",
    _LEADER + "likes": "  Likes %1$s",
    _LEADER + "likes_now": "  Likes %1$s: you do",
    _LEADER + "dislikes": "  Dislikes %1$s",
    _LEADER + "dislikes_now": "  Dislikes %1$s: you do",
    # commands
    "colonynations.command.overhaul.diplomacy_day_visibility": "  visibility: %1$s exchange(s) expelled, %2$s embassy(ies) closed, %3$s agenda(s) passed on by gossip; AI exchanges: %4$s; %5$s agenda modifier(s); Envoy Halls: %6$s",
    "colonynations.command.overhaul.diplomacy_visibility": "%1$s and %2$s: visibility %3$s (%4$s), intelligence %5$s (rule %6$s); Envoy Hall: %7$s / %8$s; %1$s knows the hidden agenda: %9$s",
    "colonynations.command.overhaul.diplomacy_exchange_bad": "Kind is delegation or embassy.",
    "colonynations.command.overhaul.diplomacy_exchanged_delegation": "%1$s and %2$s exchanged delegations.",
    "colonynations.command.overhaul.diplomacy_exchanged_embassy": "%1$s and %2$s exchanged embassies.",
    "colonynations.command.overhaul.diplomacy_agendas_none": "%1$s has no agenda (a player's faction, or no goal).",
    "colonynations.command.overhaul.diplomacy_agenda": "%1$s %2$s agenda %3$s: likes [%4$s], dislikes [%5$s]",
    "colonynations.command.overhaul.diplomacy_agenda_toward": "  toward %1$s: %2$s, holding now: %3$s",
})
for _aid, _name in AGENDA_NAMES.items():
    DIPLOMACY_LANG["colonynations.overhaul.agenda." + _aid] = _name
    DIPLOMACY_LANG["colonynations.overhaul.agenda.modifier." + _aid] = "Agenda: " + _name
for _cid, _text in AGENDA_CONDITIONS.items():
    if _cid != "treaty":
        DIPLOMACY_LANG["colonynations.overhaul.agenda.cond." + _cid] = _text

# Phase 5 part 2b (design 8.6, 8.10): promises. The three requests are spec 10 section 6.4's own words.
PROMISE_KINDS = {
    "border": "Stop settling near our border",
    "missionaries": "Stop sending missionaries to us",
    "outpost": "Move your outpost",
}
PROMISE_STATES = {
    "kept": "kept",
    "broken": "broken",
    "lapsed": "lapsed (a war between you, or one side gone)",
}
DIPLOMACY_LANG.update({
    "colonynations.overhaul.promise.kind_outpost": "Move your outpost %1$s",
    # Promises.Verdict
    "colonynations.overhaul.promise.verdict.ok": "They promised.",
    "colonynations.overhaul.promise.verdict.pending": "Asked. They have 5 days to answer on their leader page; silence is a refusal.",
    "colonynations.overhaul.promise.verdict.refused": "They refused. You hold a grievance against them for it.",
    "colonynations.overhaul.promise.verdict.off": "Promises are off in this world.",
    "colonynations.overhaul.promise.verdict.invalid": "There is no such faction.",
    "colonynations.overhaul.promise.verdict.unmet": "Your faction has not met them.",
    "colonynations.overhaul.promise.verdict.at_war": "You are at war with them.",
    "colonynations.overhaul.promise.verdict.already": "That promise runs already, or a request between you waits for an answer.",
    "colonynations.overhaul.promise.verdict.cooldown": "You asked them for a promise in the last 30 days.",
    "colonynations.overhaul.promise.verdict.no_outpost": "They have no outpost within 32 chunks of your border.",
    "colonynations.overhaul.promise.verdict.no_request": "They have asked you for nothing.",
    # chat news, to the members of both factions (%1$s promiser, %2$s asker, %3$s the request)
    "colonynations.overhaul.promise.news.asked": "%2$s asks %1$s for a promise: \"%3$s\". Answer on the leader page of the Realm Ledger within 5 days; silence is a refusal.",
    "colonynations.overhaul.promise.news.promised": "%1$s promised %2$s: \"%3$s\".",
    "colonynations.overhaul.promise.news.refused": "%1$s refused %2$s a promise: \"%3$s\".",
    "colonynations.overhaul.promise.news.kept": "%1$s kept its promise to %2$s: \"%3$s\".",
    "colonynations.overhaul.promise.news.broken": "%1$s broke its promise to %2$s: \"%3$s\". %2$s now holds a casus belli against %1$s.",
    # the world's diplomatic log
    "colonynations.overhaul.log.promise_asked": "%1$s asked %2$s for a promise: \"%3$s\".",
    "colonynations.overhaul.log.promised": "%1$s promised %2$s: \"%3$s\".",
    "colonynations.overhaul.log.promise_refused": "%1$s refused %2$s a promise: \"%3$s\".",
    "colonynations.overhaul.log.promise_broken": "%1$s broke its promise to %2$s: \"%3$s\".",
    "colonynations.overhaul.log.promise_kept": "%1$s kept its promise to %2$s: \"%3$s\".",
    # leader page
    _LEADER + "promises_none": "No promise runs between you, and no request waits.",
    _LEADER + "promise_asked_you": "%1$s asks you for a promise: \"%2$s\". Answer within %3$s days; silence is a refusal.",
    _LEADER + "promise_yes_offer": "Promise it for %1$s days. Breaking it costs you Reliability %2$s, gives them a grievance of %3$s against you and a casus belli.",
    _LEADER + "promise_yes_offer_outpost": "Promise to give it up within %1$s days (abandon it). Not doing so costs you Reliability %2$s, gives them a grievance of %3$s against you and a casus belli.",
    _LEADER + "promise_yes": "Promise",
    _LEADER + "promise_no_offer": "Refuse: they hold a grievance of %1$s against you for it.",
    _LEADER + "promise_no": "Refuse",
    _LEADER + "promise_waiting": "You asked %1$s for a promise: \"%2$s\". They have %3$s days to answer.",
    _LEADER + "promise_you": "You promised %1$s: \"%2$s\", %3$s days left. Breaking it costs you Reliability %4$s, gives them a grievance of %5$s against you and a casus belli.",
    _LEADER + "promise_them": "%1$s promised you: \"%2$s\", %3$s days left. If they break it you hold a grievance of %4$s against them and a casus belli.",
    _LEADER + "promise_ended_you": "Your promise to %1$s, \"%2$s\": %3$s on day %4$s.",
    _LEADER + "promise_ended_them": "Their promise to you, \"%2$s\": %3$s on day %4$s.",
    _LEADER + "promise_ask_border": "Ask %1$s for a promise: \"%2$s\". For %3$s days they found no settlement or outpost within 32 chunks of your border.",
    _LEADER + "promise_ask_missionaries": "Ask %1$s for a promise: \"%2$s\". Their missions in your towns end at once, and they send none for %3$s days.",
    _LEADER + "promise_ask_outpost": "Ask %1$s for a promise: \"%2$s\". They give it up within %3$s days.",
    _LEADER + "promise_ask": "Ask",
    _LEADER + "promise_rule": "An AI faction promises when it thinks well of you (opinion %1$s or more, for an outpost %2$s) or fears you (your Balance of Power %3$s above its own, for an outpost %4$s), never while it holds a grievance of %5$s or more against you. A refusal gives you a grievance of %6$s against them. You may ask each faction once in %7$s days.",
    _LEADER + "promised_you": "You promised %1$s: \"%2$s\".",
    _LEADER + "refused_you": "You refused %1$s.",
    # commands
    "colonynations.command.overhaul.diplomacy_promise_bad": "Kind is border, missionaries or outpost (an outpost needs the outpost's settlement id).",
    "colonynations.command.overhaul.diplomacy_promise_result": "%1$s asks %2$s \"%3$s\": %4$s",
    "colonynations.command.overhaul.diplomacy_answer_result": "%1$s answers %2$s: %3$s",
    "colonynations.command.overhaul.diplomacy_promises_none": "%1$s: no promise and no request.",
    "colonynations.command.overhaul.diplomacy_promise_line": "  %1$s promised %2$s \"%3$s\" (target %4$s): %5$s, day %6$s to %7$s",
    "colonynations.command.overhaul.diplomacy_request_line": "  request: %1$s asks %2$s \"%3$s\" (target %4$s), answer by day %5$s",
    "colonynations.command.overhaul.diplomacy_day_promises": "  promises: %1$s asked by AI factions (%2$s promised), %3$s refused, %4$s kept, %5$s broken, %6$s lapsed",
})
for _pid, _name in PROMISE_KINDS.items():
    DIPLOMACY_LANG["colonynations.overhaul.promise.kind." + _pid] = _name
for _sid, _name in PROMISE_STATES.items():
    DIPLOMACY_LANG["colonynations.overhaul.promise.state." + _sid] = _name

# Phase 5 part 3a (design 8.7, 8.11): the deal screen. Term names are what each part of U' stands for.
DEAL_TERMS = {
    "terms": "the treaty itself",
    "relation": "what they think of you",
    "agenda": "their public agenda",
    "secret": "their hidden agenda",
    "needs": "their needs",
    "risk": "the risk with you",
    "bar": "their government's bar",
    "reliability": "your Reliability",
    "grievance": "their grievances",
    "payment": "your payment",
    "other": "reasons you cannot see",
}
_DEAL = "colonynations.overhaul.ledger.deal."
DIPLOMACY_LANG.update({
    "colonynations.overhaul.deal.log.paid": "%1$s paid %2$s %3$s emeralds for the %4$s.",
    "colonynations.overhaul.deal.log.counter": "%1$s offered to sign the %2$s for %3$s emeralds.",
    "colonynations.overhaul.deal.counter_answer": "%1$s would sign the %2$s for %3$s emeralds: accept on their deal page in the Realm Ledger within %4$s days.",
    "colonynations.overhaul.deal.lapsed": "That counter-offer no longer holds.",
    _LEADER + "deals": "Make a deal with %1$s",
    _DEAL + "title": "Deals",
    _DEAL + "off": "The deal screen is off in this world.",
    _DEAL + "no_faction": "You belong to no faction.",
    _DEAL + "unknown": "Your faction has not met this faction.",
    _DEAL + "choose": "Open a faction's leader page to make a deal with it.",
    _DEAL + "leader_own": "Your faction's leader page",
    _DEAL + "player": "%1$s is a player's faction: its members answer for themselves.",
    _DEAL + "leader": "Leader page of %1$s",
    _DEAL + "header": "Deals with %1$s",
    _DEAL + "envoy": "Your envoy is on the road to them; they answer in %1$s days.",
    _DEAL + "counter": "Counter-offer: they sign the %1$s for %2$s emeralds (%3$s days left; judged again when you accept).",
    _DEAL + "accept": "Accept",
    _DEAL + "dues": "A payment is owed at signing: it waits on your Treasury page until you pay it in emeralds.",
    _DEAL + "no_economy": "Payments need the Emerald Economy, so your deals carry none.",
    _DEAL + "may_not": "Only your faction's Sovereign or a Lord sends proposals.",
    _DEAL + "blocked": "%1$s: %2$s",
    _DEAL + "cooldown": "%1$s: they refused it lately; ask again in %2$s days.",
    _DEAL + "line_hidden": "%1$s: their answer cannot be read.",
    _DEAL + "line_hint": "%1$s %2$s about %3$s",
    _DEAL + "line_full": "%1$s %2$s %3$s",
    _DEAL + "reasons": "Weighs most: %1$s",
    _DEAL + "reason": "%1$s %2$s",
    _DEAL + "willing": "Willingness",
    _DEAL + "part": "%1$s: %2$s",
    _DEAL + "verdict_accept": "As offered they would sign (willingness 50 or more).",
    _DEAL + "verdict_counter": "As offered they would ask for %1$s emeralds.",
    _DEAL + "verdict_refuse": "As offered they would refuse: %1$s.",
    _DEAL + "offer_none": "Propose with no payment: willingness %1$s",
    _DEAL + "offer": "Offer %1$s emeralds: willingness %2$s",
    _DEAL + "offer_none_hidden": "Propose with no payment",
    _DEAL + "offer_hidden": "Offer %1$s emeralds",
    _DEAL + "send": "Send",
    _DEAL + "back": "Back to all deals with %1$s",
    "colonynations.command.overhaul.diplomacy_deal_bad": "No such treaty, or the deal screen is off.",
    "colonynations.command.overhaul.diplomacy_deal_line": "%1$s judges %2$s's %3$s with %4$s emeralds: %5$s, willingness %6$s (U' %7$s), asks %8$s; %9$s",
    "colonynations.command.overhaul.diplomacy_deal_parts": "  terms: %1$s",
    "colonynations.command.overhaul.diplomacy_counters_none": "%1$s: no counter-offer holds.",
    "colonynations.command.overhaul.diplomacy_alliance_none": "%1$s and %2$s: no Military Alliance with a type (military access: %3$s).",
    "colonynations.command.overhaul.diplomacy_alliance_line": "%1$s and %2$s: %3$s alliance, level %4$s since day %5$s (next level in %6$s days, -1 = top).",
    "colonynations.command.overhaul.diplomacy_counter_line": "  %1$s offers %2$s the %3$s for %4$s emeralds (made day %5$s, %6$s days left)",
    "colonynations.command.overhaul.diplomacy_day_counters": "  counter-offers: %1$s lapsed, %2$s hold",
})
for _tid, _name in DEAL_TERMS.items():
    DIPLOMACY_LANG["colonynations.overhaul.deal.term." + _tid] = _name


# Spec 10 Phase 5 part 3b (design 8.12): Military Access and alliance types. Game rules.
_ALLIANCE = "colonynations.overhaul.alliance."
DIPLOMACY_LANG.update({
    _ALLIANCE + "economic": "economic",
    _ALLIANCE + "research": "research",
    _ALLIANCE + "religious": "religious",
    _ALLIANCE + "military": "military",
    _ALLIANCE + "economic.bonus": "Game effect at level %1$s: trade prices between you are 5%% lower a level.",
    _ALLIANCE + "research.bonus": "Game effect at level %1$s: the knowledge bonus of each side's towns is 10%% higher a level.",
    _ALLIANCE + "religious.bonus": "Game effect at level %1$s: devotion +2 a day a level in each side's towns, and each welcomes the other's missionaries.",
    _ALLIANCE + "military.bonus": "Game effect at level %1$s: in a war on the same side, each ally's share of the strength is 5%% higher a level.",
    _ALLIANCE + "off": "Alliance types are switched off on this server.",
    _ALLIANCE + "none": "There is no Military Alliance between you.",
    _ALLIANCE + "same": "The alliance already has that type.",
    _LEADER + "alliance_level": "Military Alliance, %1$s, level %2$s; the next level in %3$s days.",
    _LEADER + "alliance_top": "Military Alliance, %1$s, level %2$s (the highest).",
    _LEADER + "alliance_change": "Make the alliance %1$s. It starts again at level 1.",
    _LEADER + "alliance_choose": "Choose",
    _LEADER + "alliance_chosen": "Your alliance with %1$s is now %2$s, at level 1.",
})


# Spec 10 Phase 5 part 3b2 (design 8.13): client states, war coordination, recurring payments. Game rules.
_PACT = "colonynations.overhaul.pact."
_CMD = "colonynations.command.overhaul.diplomacy_"
DIPLOMACY_LANG.update({
    "colonynations.overhaul.modifier.master": "Our overlord's friends and foes",
    _PACT + "log.instalment": "%1$s paid %2$s %3$s emeralds for the %4$s (%5$s payments left).",
    _PACT + "log.request": "%1$s asked its allies for help against %3$s of %2$s: %4$s of %5$s agreed.",
    _PACT + "request.off": "War coordination is switched off on this server.",
    _PACT + "request.no_war": "That war is over or you do not fight in it.",
    _PACT + "request.no_allies": "No ally fights on your side in that war.",
    _PACT + "request.target": "That town does not belong to your enemy in this war.",
    _PACT + "request.open": "Your allies are already answering a request in this war.",
    _DEAL + "offer_recurring": "Offer %1$s emeralds %2$s times, every %3$s days: willingness %4$s",
    _DEAL + "offer_recurring_hidden": "Offer %1$s emeralds %2$s times, every %3$s days",
    _LEADER + "plan_you": "You pay %1$s %2$s emeralds for the %5$s: %3$s payments left, the next in %4$s days.",
    _LEADER + "plan_them": "%1$s pays you %2$s emeralds for the %5$s: %3$s payments left, the next in %4$s days.",
    _LEADER + "help_weak": "Ask your allies to join an attack on %2$s, the weakest town of %1$s.",
    _LEADER + "help_capital": "Ask your allies to join an attack on %2$s, the capital of %1$s.",
    _LEADER + "help_ask": "Ask",
    _LEADER + "help_asked": "You asked your allies for help against %1$s.",
    _LEADER + "help_open": "Help asked against %2$s of %1$s: %3$s (%4$s days left).",
    _LEADER + "help_used": "Help against %2$s of %1$s was given in a battle: %3$s. You can ask again in %4$s days.",
    _LEADER + "help_yes": "%1$s agreed",
    _LEADER + "help_no": "%1$s refused",
    _LEADER + "help_player": "%1$s decides in person",
    _CMD + "plan_line": "%1$s pays %2$s %3$s emeralds, %4$s payments left, next on day %5$s (%6$s).",
    _CMD + "request_line": "%1$s asked for help in war %2$s against %3$s: agreed [%4$s], refused [%5$s], day %6$s.",
    _CMD + "plans_none": "%1$s: no recurring payment and no help request.",
})


# Spec 10 Phase 5 part 3c (design 8.14): confederation. Game rules.
_CONF = "colonynations.overhaul.confederation."
DIPLOMACY_LANG.update({
    _CONF + "log.merged": "%1$s joined %2$s in a confederation; %3$s settlements passed to %2$s.",
    _CONF + "refuse.off": "Confederation is switched off on this server.",
    _CONF + "refuse.same": "A faction cannot confederate with itself.",
    _CONF + "refuse.ended": "One of the two factions is gone.",
    _CONF + "refuse.player": "A player's faction is never absorbed; it may only absorb an AI faction.",
    _CONF + "refuse.player_off": "Player factions may not absorb AI factions on this server.",
    _CONF + "refuse.player_standing": "They need to be Friendly or better toward you.",
    _CONF + "refuse.minor": "Minor factions do not confederate.",
    _CONF + "refuse.kin_culture": "Only factions of one culture group confederate.",
    _CONF + "refuse.kin_government": "Only factions of one government type confederate.",
    _CONF + "refuse.bond": "They need a Military Alliance, or the smaller one a vassal treaty with the larger, for 90 days.",
    _CONF + "refuse.standing": "Each needs to be Friendly or better toward the other.",
    _CONF + "refuse.war": "Neither may be at war.",
    _CONF + "refuse.vassal": "One of them serves a third faction.",
    _CONF + "refuse.size": "The smaller faction has more than half the larger one's people.",
    _CMD + "confederate_line": "%1$s (%2$s people) and %3$s (%4$s people): %5$s",
    _CMD + "confederate_may": "they may confederate; the larger rules",
    _CMD + "confederate_done": "%1$s joined %2$s; %3$s settlements moved.",
})


# Spec 10 Phase 5 part 3d (design 8.15): a player's faction absorbs an allied AI faction (Scott's answer to Q-V8).
DIPLOMACY_LANG.update({
    _LEADER + "absorb_offer": "Absorb %1$s: its %2$s towns (%3$s people), treasury and treaties join your faction for good.",
    _LEADER + "absorb_button": "Absorb",
    _LEADER + "absorb_warn": "Absorbing %1$s cannot be undone. Its %2$s towns become your colonies (a town not yet built becomes yours once it is), and %1$s is gone.",
    _LEADER + "absorb_confirm": "Absorb %1$s now",
    _LEADER + "absorb_confirm_button": "Absorb",
    _LEADER + "absorb_no": "%1$s cannot join your faction yet: %2$s",
    _LEADER + "absorb_sovereign": "%1$s would join your faction; only your Sovereign can absorb it.",
    _LEADER + "absorbed": "%1$s joined your faction; %2$s towns are now yours.",
})


# Spec 10 Phase 6 part 1 (design 9.1): minor faction templates (data minor_factions/). Game design (corrected spec: Rule 1
# does not apply to spec 10). The governments are the ones that fit a single independent town (design 9.1); the bonuses
# use the vocabulary of data/MinorFactionDef.BONUSES and are applied by Phase 6 part 2 (envoys, suzerain).
MINOR_FACTIONS = {
    "mining_free_town": dict(government="mining_free_town", weight=1.0,
                             small=dict(kind="emeralds", amount=5), large=dict(kind="strength", amount=0.10), resource="ore"),
    "clan_chiefdom": dict(government="clan_chiefdom", weight=1.0,
                          small=dict(kind="defense", amount=0.05), large=dict(kind="strength", amount=0.10), resource="food"),
    "holy_lordship": dict(government="holy_lordship", weight=1.0,
                          small=dict(kind="stability", amount=2), large=dict(kind="legitimacy", amount=3), resource="luxury"),
    "polis": dict(government="polis", weight=1.0,
                  small=dict(kind="influence", amount=0.25), large=dict(kind="influence", amount=0.75), resource="stone"),
    "merchant_republic": dict(government="merchant_republic", weight=1.0,
                              small=dict(kind="emeralds", amount=8), large=dict(kind="prices", amount=0.10), resource="goods"),
}
MINOR_BONUS_TEXT = {
    "influence": "+%1$s Influence a day",
    "stability": "+%1$s Stability",
    "legitimacy": "+%1$s Legitimacy",
    "emeralds": "%1$s emeralds every 10 days",
    "defense": "+%1$s%% defense of your settlements",
    "strength": "+%1$s%% war strength",
    "prices": "%1$s%% lower prices at its market",
}
DIPLOMACY_LANG.update({"colonynations.overhaul.minor.bonus." + k: v for k, v in MINOR_BONUS_TEXT.items()})
DIPLOMACY_LANG.update({
    "colonynations.overhaul.minor.origin.free_city": "a Free City",
    "colonynations.overhaul.minor.origin.world": "an independent town",
    "colonynations.command.overhaul.minor_line": "%1$s (%2$s, %3$s): town %4$s, %5$s, since day %6$s",
    "colonynations.command.overhaul.minor_none": "No minor faction yet.",
    "colonynations.command.overhaul.minor_envoys": "    envoys: %1$s; suzerain %2$s; levied guards %3$s",
    "colonynations.command.overhaul.minor_envoy_sent": "%1$s placed an envoy with %2$s: %3$s there now; suzerain %4$s; %5$s tokens left",
    "colonynations.command.overhaul.minor_levied": "%1$s levied %3$s guards of %2$s (suzerain %4$s); %5$s tokens unplaced",
    "colonynations.overhaul.envoy.modifier": "Our envoy at their court",
    "colonynations.overhaul.envoy.verdict.ok": "Done.",
    "colonynations.overhaul.envoy.verdict.off": "Envoys are switched off in this world.",
    "colonynations.overhaul.envoy.verdict.not_minor": "Envoys go only to minor factions.",
    "colonynations.overhaul.envoy.verdict.self": "A faction cannot send an envoy to itself.",
    "colonynations.overhaul.envoy.verdict.ended": "That faction no longer exists.",
    "colonynations.overhaul.envoy.verdict.no_token": "No envoy token left: one comes for every 25 Influence every 10 days.",
    "colonynations.overhaul.envoy.verdict.at_war": "No envoy can go while you are at war with them.",
    "colonynations.overhaul.envoy.verdict.denounced": "No envoy can go while a denouncement stands between you.",
    "colonynations.overhaul.envoy.verdict.not_suzerain": "Only the suzerain may levy their guards.",
    "colonynations.overhaul.envoy.verdict.levy_running": "Their guards already serve you.",
    "colonynations.overhaul.envoy.verdict.cooldown": "Their guards were levied less than 30 days ago.",
    "colonynations.overhaul.envoy.verdict.no_guards": "The town has too few people to lend guards.",
    "colonynations.overhaul.ledger.leader.envoys_head": "Envoys",
    "colonynations.overhaul.ledger.leader.envoys_part": "%1$s %2$s",
    "colonynations.overhaul.ledger.leader.envoys_you": "you",
    "colonynations.overhaul.ledger.leader.envoys_none": "No envoys here yet.",
    "colonynations.overhaul.ledger.leader.envoys_here": "Envoys here: %1$s",
    "colonynations.overhaul.ledger.leader.suzerain_none": "No suzerain: it takes the most envoys, and at least %1$s.",
    "colonynations.overhaul.ledger.leader.suzerain": "Suzerain: %1$s (since day %2$s). The suzerain may levy their guards.",
    "colonynations.overhaul.ledger.leader.envoy_opinion": "Your envoy here: +%1$s opinion between you.",
    "colonynations.overhaul.ledger.leader.envoy_tokens": "Your envoy tokens: %1$s to send, %2$s placed. Next %3$s token(s) (one per 25 Influence) in %4$s day(s).",
    "colonynations.overhaul.ledger.leader.envoy_offer": "Send an envoy to %1$s (uses one token; it stays until war or a denouncement).",
    "colonynations.overhaul.ledger.leader.envoy_button": "Send envoy",
    "colonynations.overhaul.ledger.leader.envoy_sent": "Your envoy is now at the court of %1$s.",
    "colonynations.overhaul.ledger.leader.envoy_offers": "Envoys here give: with 1, %1$s%% lower prices at its market; with %2$s, +%3$s culture a day in your nearest town and %4$s; with %5$s or as suzerain, %6$s. The suzerain buys %7$s at the town's own price.",
    "colonynations.overhaul.ledger.leader.envoy_yours": "Your envoys here give you: %1$s",
    "colonynations.overhaul.ledger.leader.envoy_culture": "+%1$s culture a day in %2$s",
    "colonynations.overhaul.ledger.leader.envoy_own": "%1$s at the town's own price",
    "colonynations.overhaul.ledger.leader.envoy_no_bonus": "no bonus",
    "colonynations.overhaul.ledger.leader.levy_offer": "Levy %1$s guards of %2$s for %3$s days, %4$s emeralds; they fight in your next engagement.",
    "colonynations.overhaul.ledger.leader.levy_button": "Levy guards",
    "colonynations.overhaul.ledger.leader.levied": "%1$s guards of %2$s now serve you; you owe them %3$s emeralds.",
    "colonynations.overhaul.ledger.leader.levy_running": "%1$s of their guards serve you until day %2$s or your next engagement.",
    "colonynations.overhaul.ledger.leader.levy_wait": "Their guards can be levied again from day %1$s.",
    "colonynations.command.overhaul.allegiance_world": "    an independent minor faction since day %1$s; it joins no other faction by itself",
    "colonynations.overhaul.ledger.minor_world": "An independent town (a minor faction) since day %1$s",
    "colonynations.command.overhaul.minor_sites": "Minor-faction sites in %1$s: %2$s of %3$s regions chosen (1 in %4$s), %5$s settled.",
})



# Spec 10 Phase 6 part 4 (design 10.1 and 10.3): Coalition Crisis types (data crises/). Game design (corrected spec: Rule 1
# does not apply to spec 10). trigger: what starts it (overhaul/diplomacy/Crises); goal: the coalition's (free the
# settlement, take one of the target's settlements, or that or a peace won against it); days: then the target has held
# out and wins. agendas: holders find the crisis their business (agendaFit 1). Rewards: design 10.1.
CRISES = {
    "capital_taken": dict(trigger="capital", goal="free", days=40, agendas=["honour_bound", "homeland_defense"]),
    "settlement_razed": dict(trigger="raze", goal="take", days=60, agendas=["honour_bound", "homeland_defense", "civic_prestige"]),
    "holy_city_taken": dict(trigger="holy_city", goal="free", days=40, agendas=["zealot", "faith_propagation"]),
    "runaway_power": dict(trigger="runaway", goal="take_or_peace", days=80, agendas=["hegemony", "schemer"]),
}
_CRISIS = "colonynations.overhaul.crisis."
CRISIS_LANG = {
    _CRISIS + "type.capital_taken": "A capital taken",
    _CRISIS + "type.settlement_razed": "A settlement razed",
    _CRISIS + "type.holy_city_taken": "A holy city taken",
    _CRISIS + "type.runaway_power": "A power out of all measure",
    _CRISIS + "goal.free": "free %1$s from %2$s within %3$s days",
    _CRISIS + "goal.take": "take one of %2$s's settlements within %3$s days",
    _CRISIS + "goal.take_or_peace": "take one of %2$s's settlements or win a peace from it within %3$s days",
    _CRISIS + "side.coalition": "the coalition",
    _CRISIS + "side.target": "%1$s's side",
    _CRISIS + "side.none": "neither side",
    _CRISIS + "started": "Coalition Crisis: %1$s. %2$s is the target; the coalition must %3$s.",
    _CRISIS + "won.coalition": "Coalition Crisis over: the coalition against %1$s won (%2$s).",
    _CRISIS + "won.target": "Coalition Crisis over: %1$s held out against the coalition (%2$s).",
    _CRISIS + "modifier.won": "We won a crisis together",
    _CRISIS + "modifier.lost": "Beat us in a crisis",
    _CRISIS + "verdict.ok": "Done.",
    _CRISIS + "verdict.off": "Coalition Crises are switched off in this world.",
    _CRISIS + "verdict.unknown": "There is no such crisis running.",
    _CRISIS + "verdict.involved": "Your faction is the target or the victim of this crisis; its side is fixed.",
    _CRISIS + "verdict.not_bound": "Only an ally or a client of the target can take its side.",
    _CRISIS + "verdict.chosen": "Your faction has already chosen a side in this crisis.",
    "colonynations.overhaul.ledger.crises.title": "Coalition Crises",
    "colonynations.overhaul.ledger.crises.off": "Coalition Crises are switched off in this world.",
    "colonynations.overhaul.ledger.crises.no_faction": "Found or join a faction to take part in crises.",
    "colonynations.overhaul.ledger.crises.none": "No crisis is running. Taking a capital or a holy city, razing a town or a power out of all measure starts one.",
    "colonynations.overhaul.ledger.crises.head": "%1$s (day %2$s)",
    "colonynations.overhaul.ledger.crises.goal": "The coalition must %1$s; at day %2$s %3$s has held out.",
    "colonynations.overhaul.ledger.crises.coalition": "Coalition: %1$s",
    "colonynations.overhaul.ledger.crises.supporters": "With %1$s: %2$s",
    "colonynations.overhaul.ledger.crises.nobody": "nobody yet",
    "colonynations.overhaul.ledger.crises.you": "you",
    "colonynations.overhaul.ledger.crises.yours": "Your faction: %1$s.",
    "colonynations.overhaul.ledger.crises.undecided": "Your faction has not chosen a side.",
    "colonynations.overhaul.ledger.crises.join": "Join the coalition (winners: +%1$s Influence, +%2$s opinion with each other, +%3$s Reliability; losers -%4$s Influence and -%5$s opinion with each winner)",
    "colonynations.overhaul.ledger.crises.join_button": "Join coalition",
    "colonynations.overhaul.ledger.crises.support": "Take %1$s's side (you are its ally or client)",
    "colonynations.overhaul.ledger.crises.support_button": "Take its side",
    "colonynations.overhaul.ledger.crises.out": "Stay out (no reward, no penalty)",
    "colonynations.overhaul.ledger.crises.out_button": "Stay out",
    "colonynations.overhaul.ledger.crises.past": "Last crises",
    "colonynations.overhaul.ledger.crises.past_line": "%1$s against %2$s: %3$s (day %4$s)",
    "colonynations.overhaul.ledger.crises.won_coalition": "the coalition won",
    "colonynations.overhaul.ledger.crises.won_target": "the target held out",
    "colonynations.overhaul.ledger.leader.crises_link": "Coalition Crises",
    "colonynations.command.overhaul.crises_none": "No Coalition Crisis running or remembered.",
    "colonynations.command.overhaul.sieges_none": "No siege camp.",
    "colonynations.command.overhaul.sieges_off": "Sieges are off (overhaul.sieges.enabled); siege engagements assault at once.",
    "colonynations.command.overhaul.siege_line": "%1$s besieged by %2$s: day %3$s of %4$s, works %5$s of %6$s (war %7$s)",
    "colonynations.command.overhaul.crisis_line": "%1$s %2$s: target %3$s, victim %4$s, day %5$s..%6$s, coalition %7$s, with the target %8$s, %9$s",
    "colonynations.command.overhaul.crisis_running": "running",
    "colonynations.command.overhaul.crisis_started": "Started crisis %1$s.",
    "colonynations.command.overhaul.crisis_refused": "No crisis started: switched off, unknown type, a crisis already runs against that faction, or the limit is reached.",
}
DIPLOMACY_LANG.update(CRISIS_LANG)

# Spec 10 Phase 7 part 2 (design 12 and 12.1): what a faction does with a town it took in a siege (data
# capture_options/). Game design (corrected spec: Rule 1 does not apply to spec 10), the corrected spec's table with the
# design's starting values. when: all, sack (02's Raiding and Tribute goal or a government flagged canSack), liberate
# (the town's original owner has ended), subjugate (the town is its owner's last settlement). holds: occupy (01's occupation: the town changes hands at the peace), leave (back to its
# owner), ruin (burned), liberate, client. ai*: the AI's weights (base + its goals + per grievance point against the owner
# + when the town is the owner's capital); the highest wins, ties by order.
CAPTURE_OPTIONS = {
    "occupy": dict(order=1, when="all", holds="occupy", captives="release", aiBase=1.0, aiCapital=0.5),
    "loot": dict(order=2, when="all", holds="occupy", lootShare=0.3, levelLoss=1, orderHarm=-20, orderDays=30, grievance="loot",
                 opinion=-20, captives="take", aiBase=0.6, aiGoals={"raiding_and_tribute": 0.8, "mineral_wealth": 0.3}),
    "sack": dict(order=3, when="sack", holds="leave", lootShare=0.3, levelLoss=1, killShare=0.3, orderHarm=-40,
                 orderDays=30, grievance="sack", opinion=-30, captives="take", sackGoals=["raiding_and_tribute"],
                 sackGovernments=["jarldom"], aiBase=0.3, aiGoals={"raiding_and_tribute": 1.2}),
    "raze": dict(order=4, when="all", holds="ruin", killShare=1.0, grievance="raze", opinion=-50,
                 captives="kill", aiBase=0.05, aiGrievance=0.012),
    # Part 2b (design 12.2): Liberate restores the town's ended original owner;
    # Subjugate makes the owner of its last town a vassal of the captor and ends the war (01's vassal treaty peace term).
    "liberate": dict(order=5, when="liberate", holds="liberate", opinion=40, opinionDays=120, captives="free",
                     aiBase=0.2),
    "subjugate": dict(order=6, when="subjugate", holds="client", opinion=-20, captives="take", aiBase=1.6),
}
_CAPTURE = "colonynations.overhaul.capture."
CAPTURE_LANG = {
    _CAPTURE + "option.occupy": "Occupy",
    _CAPTURE + "option.loot": "Loot and Occupy",
    _CAPTURE + "option.sack": "Sack",
    _CAPTURE + "option.raze": "Raze",
    _CAPTURE + "effect.occupy": "Hold the town intact; it changes hands at the peace. Captives held there go free.",
    _CAPTURE + "effect.loot": "Hold the town and take 30% of its goods and purse; its buildings lose a level, its order falls; grievance and anger.",
    _CAPTURE + "effect.sack": "Take 30% of its goods and purse, kill 3 in 10 of its people and leave it; its buildings lose a level, its order falls hard.",
    _CAPTURE + "effect.raze": "Burn it to ruins: its people die (or flee, by the world setting), captives held there die; a severe grievance and a Coalition Crisis.",
    _CAPTURE + "modifier.loot": "Looted our town",
    _CAPTURE + "modifier.sack": "Sacked our town",
    _CAPTURE + "modifier.raze": "Razed our town",
    _CAPTURE + "option.liberate": "Liberate",
    _CAPTURE + "option.subjugate": "Subjugate",
    _CAPTURE + "effect.liberate": "Give the town back to the fallen faction that founded it, restored with it; its captives go free and it remembers who freed it.",
    _CAPTURE + "effect.subjugate": "Leave the town with its owner, who becomes your vassal; the war ends.",
    _CAPTURE + "modifier.liberate": "Liberated us",
    _CAPTURE + "modifier.subjugate": "Made us a vassal",
    "colonynations.command.overhaul.capture_head": "Capture choices for %1$s taking %2$s from %3$s (AI picks %4$s):",
    "colonynations.command.overhaul.capture_line": "  %1$s: %2$s, AI weight %3$s",
    "colonynations.command.overhaul.capture_refused": "  %1$s: not offered (%2$s)",
    "colonynations.command.overhaul.capture_off": "Capture choices are off (overhaul.capture.enabled); a taken town is occupied.",
    "colonynations.command.overhaul.capture_unknown": "Unknown faction or settlement.",
}
DIPLOMACY_LANG.update(CAPTURE_LANG)

# Spec 10 Phase 7 part 3 (design 11.4, 12.4): the player's capture choice, AI sieges of the player's colonies, the
# Ledger's siege page and tracker.
_LC = "colonynations.overhaul.ledger.captures."
_LS = "colonynations.overhaul.ledger.sieges."
SIEGE_PLAYER_LANG = {
    _LC + "title": "Capture Choices",
    _LC + "off": "Capture choices are off in this world: a town you take stays occupied until the peace.",
    _LC + "no_faction": "You have no faction.",
    _LC + "none": "No town waits for your decision.",
    _LC + "not_yours": "Only your faction's Sovereign or a Lord decides what happens to a taken town.",
    _LC + "head": "%1$s, taken from %2$s",
    _LC + "deadline": "Decide within %1$s day(s); then the town is simply occupied.",
    _LC + "closed": "%1$s: not open (%2$s)",
    _LC + "option": "%1$s: %2$s",
    _LC + "preview": "Here and now: %1$s emeralds and %2$s goods taken, %3$s people killed, their opinion of you %4$s.",
    _LC + "choose": "%1$s",
    _LC + "done": "%1$s: done at %2$s.",
    _LC + "sieges_link": "Siege camps",
    _LC + "cover": "Capture choices waiting: %1$s",
    _CAPTURE + "refusal.invalid": "this choice is not defined",
    _CAPTURE + "refusal.player": "a player's colony is never razed in this world",
    _CAPTURE + "refusal.real": "not for this colony",
    _CAPTURE + "refusal.sack": "only for factions that live by raiding and tribute",
    _CAPTURE + "refusal.liberate": "the town's founders still stand, or never fell",
    _CAPTURE + "refusal.subjugate": "the owner holds other towns",
    _CAPTURE + "refusal.vassal": "the vassal rules do not allow it",
    _CAPTURE + "refusal.later": "not available",
    _CAPTURE + "refusal.gone": "the town is no longer yours to decide on",
    _CAPTURE + "alert.choose": "You took %1$s: decide its fate within %2$s day(s)",
    "colonynations.overhaul.siege.alert.besieged": "%1$s besieges %2$s: it gives in after %3$s more day(s)",
    "colonynations.overhaul.siege.news.surrendered": "%2$s gave in to the siege of %1$s: %3$s emeralds owed, the town counts as held by them until the peace.",
    _LS + "title": "Siege Camps",
    _LS + "off": "Sieges are off in this world: siege battles are fought at once.",
    _LS + "no_faction": "You have no faction.",
    _LS + "none": "No siege camp stands around your towns or before your armies.",
    _LS + "against_us": "%1$s is besieged by %2$s",
    _LS + "ours": "Your camp before %1$s of %2$s",
    _LS + "line": "Day %1$s of %2$s, siege works %3$s of %4$s; %5$s day(s) left",
    _LS + "term": "If the timer runs out, your faction owes %1$s of its last 30 days' income and the town counts as held by the enemy until the peace. Win battles to lift the camp.",
    _LS + "tracker": "Siege of %1$s",
    _LS + "countdown": "%1$s day(s)",
    _LS + "captures_link": "Capture choices",
    _LS + "cover": "Siege camps: %1$s",
}
DIPLOMACY_LANG.update(SIEGE_PLAYER_LANG)

def write(data, lang, write_json):
    write_json(os.path.join(data, "region_gen", "weights.json"), dict(type="weights", **WEIGHTS))
    for bid, b in BIOMES.items():
        write_json(os.path.join(data, "region_gen", "biome_" + bid + ".json"), dict(type="biome", **b))
    write_json(os.path.join(data, "region_gen", "names_region.json"),
               dict(type="names", kind="region", first=REGION_FIRST, second=REGION_SECOND))
    write_json(os.path.join(data, "region_gen", "culture.json"),
               dict(type="culture", ruleResources=rule_resources(), fallbackResource=round(land_value("other"), 3), **CULTURE))
    write_json(os.path.join(data, "region_gen", "names_province.json"),
               dict(type="names", kind="province", first=PROVINCE_FIRST, second=PROVINCE_SECOND))
    for tid, t in SETTLEMENT_TIERS.items():
        write_json(os.path.join(data, "settlement_tiers", tid + ".json"), t)
    for gid, g in GOVERNOR_OFFICES.items():
        write_json(os.path.join(data, "governor_offices", gid + ".json"), g)
    for did, d in DECREES.items():
        write_json(os.path.join(data, "decrees", did + ".json"), decree_file(d))
    assert set(GRIEVANCE_RULES) == set(GRIEVANCE_NAMES)
    for gid, g in GRIEVANCE_RULES.items():
        write_json(os.path.join(data, "grievance_rules", gid + ".json"), g)
    assert set(AGENDAS) == set(AGENDA_NAMES)
    for aid, a in AGENDAS.items():
        write_json(os.path.join(data, "agendas", aid + ".json"), a)
    for mid, m in MINOR_FACTIONS.items():
        write_json(os.path.join(data, "minor_factions", mid + ".json"), m)
    for cid, c in CRISES.items():
        write_json(os.path.join(data, "crises", cid + ".json"), c)
    for oid, o in CAPTURE_OPTIONS.items():
        write_json(os.path.join(data, "capture_options", oid + ".json"), o)
    lang.update(LANG)
    lang.update(DECREE_LANG)
    lang.update(DIPLOMACY_LANG)
