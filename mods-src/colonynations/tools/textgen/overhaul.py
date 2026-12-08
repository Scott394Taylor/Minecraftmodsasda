"""Settlement and Diplomacy Overhaul (spec 10), Phase 1: region generation data and the overhaul commands' lang keys.

Writes data/colonynations/colonynations/region_gen/*.json (docs/overhaul/design.md sections 1.1 and 14.3) and, since Phase 3
part 1, settlement_tiers/*.json (design 3.1 and 3.3), and since Phase 3 part 4, governor_offices/*.json (design 6 and
6.1; Historical Basis 22.1). Called by gen_content.py; never hand-edit the generated files.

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

# Governors (design 6 and 6.1; Historical Basis 22.1, spec 00 Rule 1): each government's documented office, the two
# specialisations its documented powers support (the other four stay available as a labeled game choice), whether a
# governor is a labeled departure for it (the model had no appointed governor), and the Historical Basis sources (V ids,
# listed in docs/overhaul/historical-basis.md 22.8). The office names and notes are the historical claim; the effects are
# game balance (design 6).
GOVERNOR_SPECS = ["economy", "order", "military", "faith", "growth", "culture"]
GOVERNOR_OFFICES = {
    "monarchy": dict(office="sheriff", specialisations=["economy", "order"], departure=False, sources=["V1", "V2", "V3", "V4"]),
    "jarldom": dict(office="jarl", specialisations=["military", "order"], departure=False, sources=["V12", "V13"]),
    "shogunate": dict(office="daikan", specialisations=["economy", "order"], departure=False, sources=["V16", "V17"]),
    "pharaonic_throne": dict(office="nomarch", specialisations=["economy", "order"], departure=False, sources=["V21", "V22", "V23", "V24"]),
    "sapa_empire": dict(office="toqrikoq", specialisations=["economy", "order"], departure=False, sources=["V29", "V30"]),
    "polis": dict(office="episkopos", specialisations=["order", "military"], departure=True, sources=["V35", "V36", "V37"]),
    "merchant_republic": dict(office="rettore", specialisations=["order", "military"], departure=False, sources=["V42", "V43", "V44"]),
    "clan_chiefdom": dict(office="uirri", specialisations=["military", "economy"], departure=True, sources=["V47", "V48", "V49"]),
    "holy_lordship": dict(office="sajal", specialisations=["military", "economy"], departure=False, sources=["V53", "V54", "V55"]),
    "ecclesiastical_principality": dict(office="amtmann", specialisations=["order", "economy"], departure=False, sources=["V61", "V62"]),
    "mining_free_town": dict(office="urburer", specialisations=["economy", "order"], departure=True, sources=["V68", "V69"]),
    "military_order_state": dict(office="komtur", specialisations=["military", "order"], departure=False, sources=["V71", "V72", "V73"]),
    "sultanate": dict(office="sancakbeyi", specialisations=["military", "order"], departure=False, sources=["V79", "V81"]),
}

# Provincial Decrees (design 7 and 7.1; Historical Basis 22.2; spec 00 Rules 1, 9 and 10). One file per decree. The shared
# pool (government None) makes no historical claim; a government decree is only the institution its model documents,
# with the documented cost as its drawback (Rule 1). Effect sizes and upkeep are game balance (Rule 10). Keys (design
# 7.1): tax, output, growth, build, garrison, food_price, rebellion = factor terms (+0.25 = x 1.25); order = Public
# Order's Dec; allegiance = A*; happiness = H (0..10); devotion = 07's devotion target; culture = culture a day;
# food_days = food days a day (AI towns' stock; a player's colony: the Food term), at most 10; walls_minor = minor
# settlements raise a palisade; legitimacy, legitimacy_unstable (only while Stability < 50) and dismiss_governor act once,
# when the decree is issued. A key may end in _target (the decree's one settlement: "seat" = the province capital,
# "temple" = the highest temple there), _minority (towns where the state religion is a minority) or _village (towns below
# Town size). upkeep: emeralds a day, one emerald a day per perPeople people of the province, influence every
# influenceEvery days. durationDays 0 = until revoked. gameCost: the documented cost is UNVERIFIED, so the drawback is a
# labeled game cost. Sources are Historical Basis ids (V ids in 22.8; others as cited in 22.2). Part 2 (design 7.2) adds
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
    # government decrees (design 7; Historical Basis 22.2)
    "inquest_of_sheriffs": dict(government="monarchy", effects=dict(order=15), drawbacks=dict(dismiss_governor=1),
                                upkeep=dict(emeralds=1), durationDays=30, sources=["V1", "V2"]),
    "veitsla": dict(government="jarldom", effects=dict(legitimacy=5), drawbacks=dict(food_days=-1), upkeep=dict(emeralds=1),
                    durationDays=10, sources=["X54"]),
    "temple_registers": dict(government="shogunate", effects=dict(devotion=5, order=5), drawbacks=dict(allegiance_minority=-5),
                             upkeep=dict(emeralds=1), sources=["V19"]),
    "heavier_rice_levy": dict(government="shogunate", effects=dict(tax=0.30), drawbacks=dict(rebellion=1.0),
                              upkeep=dict(influence=1, influenceEvery=10), sources=["V20", "Shogunate S2"]),
    "seasonal_corvee": dict(government="pharaonic_throne", effects=dict(build=0.30), drawbacks=dict(growth=-0.10),
                            upkeep=dict(emeralds=2), status="corrected", sources=["Pharaonic S3", "Pharaonic S4", "V25", "V26"]),
    "count_of_the_taxable": dict(government="pharaonic_throne", effects=dict(tax=0.20), drawbacks=dict(happiness=-1),
                                 upkeep=dict(emeralds=1), sources=["V23"]),
    "temple_immunity": dict(government="pharaonic_throne", effects=dict(devotion=5), drawbacks=dict(tax_target=-1.0),
                            target="temple", upkeep=dict(influence=1, influenceEvery=10), sources=["V27", "V28", "Pharaonic S5"]),
    "mita_turn": dict(government="sapa_empire", effects=dict(build=0.30), drawbacks=dict(food_days=-0.5), upkeep=dict(emeralds=1),
                      sources=["Sapa S1", "X5"]),
    "overseers_and_garrison": dict(government="polis", effects=dict(order=15), drawbacks=dict(allegiance=-10),
                                   upkeep=dict(emeralds=2), sources=["V35", "V37"]),
    "harbour_works_tax": dict(government="merchant_republic", effects=dict(build=0.25), drawbacks=dict(order=-15),
                              upkeep=dict(influence=1, influenceEvery=10), sources=["V42"]),
    "military_land_grants": dict(government="merchant_republic", effects=dict(garrison=0.5), drawbacks=dict(rebellion=1.0),
                                 upkeep=dict(emeralds=1), sources=["V42"]),
    "syndics_tour": dict(government="merchant_republic", effects=dict(order=10), drawbacks=dict(output=-0.05),
                         upkeep=dict(emeralds=3), gameCost=True, sources=["V44"]),
    "coyne_and_livery": dict(government="clan_chiefdom", effects=dict(garrison=0.5), drawbacks=dict(happiness=-1),
                             upkeep=dict(emeralds=1), sources=["V50", "C81", "C83"]),
    "sajal_monuments": dict(government="holy_lordship", effects=dict(allegiance_target=13), drawbacks=dict(allegiance=-3),
                            target="seat", upkeep=dict(emeralds=2), sources=["V53"]),
    "land_tax_with_estates": dict(government="ecclesiastical_principality", effects=dict(tax=0.20),
                                  drawbacks=dict(legitimacy_unstable=-10), upkeep=dict(influence=1, influenceEvery=10),
                                  sources=["V64"]),
    "renew_the_council": dict(government="mining_free_town", effects=dict(order=10), drawbacks=dict(allegiance=-5),
                              upkeep=dict(emeralds=1), sources=["V69"]),
    "settlers_with_free_years": dict(government="military_order_state", effects=dict(growth=0.30), drawbacks=dict(tax=-0.15),
                                     upkeep=dict(emeralds=1), sources=["V71"]),
    "derbend_villages": dict(government="sultanate", effects=dict(order=10), drawbacks=dict(tax_village=-1.0),
                             upkeep=dict(emeralds=1), sources=["O27"]),
    # Phase 4 part 2 (design 7.2)
    "afforestation": dict(government="monarchy", effects=dict(output_wood=0.20), drawbacks=dict(allegiance=-5),
                          upkeep=dict(emeralds=1), sources=["V5", "V6"]),
    "scutage": dict(government="monarchy", effects=dict(levy=0.5), drawbacks=dict(garrison=-0.25, legitimacy_unstable=-5),
                    upkeep=dict(influence=1, influenceEvery=10), sources=["Monarchy S4", "Monarchy S6"]),
    "ship_levy": dict(government="jarldom", effects=dict(defence_water=0.25), drawbacks=dict(food_days=-0.15),
                      upkeep=dict(emeralds=1), status="corrected", sources=["V11", "Jarldom S2"]),
    "reserve_rice": dict(government="shogunate", effects=dict(famine=3), drawbacks=dict(food_price=0.20),
                         upkeep=dict(emeralds=1), sources=["X33"]),
    "open_the_storehouses": dict(government="sapa_empire", effects=dict(famine=3), drawbacks=dict(famine_from_capital=1),
                                 upkeep=dict(influence=1, influenceEvery=10), status="corrected", sources=["V31", "Sapa S1"]),
    "mitma_resettlement": dict(government="sapa_empire", effects=dict(allegiance_conquered=10),
                               drawbacks=dict(happiness_conquered=-1), upkeep=dict(emeralds=2), sources=["Sapa S4", "V32"]),
    "cleruchy": dict(government="polis", effects=dict(growth=0.20, garrison=0.5), drawbacks=dict(allegiance=-10),
                     upkeep=dict(emeralds=2), sources=["E3", "V37"]),
    "athenian_standards": dict(government="polis", effects=dict(price=-0.05), drawbacks=dict(allegiance=-5),
                               upkeep=dict(emeralds=1), gameCost=True, sources=["V36"]),
    "hosting": dict(government="clan_chiefdom", effects=dict(garrison=1.0), drawbacks=dict(food_days=-1),
                    upkeep=dict(emeralds=1), durationDays=10, sources=["V47", "V46"]),
    "demand_tribute": dict(government="holy_lordship", effects=dict(levy=0.5), drawbacks=dict(allegiance=-5),
                           upkeep=dict(influence=1, influenceEvery=10), gameCost=True, sources=["V56", "V59", "V60"]),
    "pledge_an_amt": dict(government="ecclesiastical_principality", effects=dict(pledge=10), drawbacks=dict(tax_target=-1.0),
                          target="largest", upkeep=dict(influence=1, influenceEvery=30), sources=["V61", "V65"]),
    "lease_the_urbura": dict(government="mining_free_town", effects=dict(rent=2), drawbacks=dict(output_ore=-0.20),
                             upkeep=dict(influence=1, influenceEvery=10), status="thesis", sources=["V70", "Mining S3"]),
    "war_levy_on_estates": dict(government="military_order_state", effects=dict(levy=1.0),
                                drawbacks=dict(allegiance=-10, rebellion=1.0), upkeep=dict(influence=1, influenceEvery=10),
                                sources=["V77", "V78"]),
    "border_reise": dict(government="military_order_state", effects=dict(legitimacy=3, plunder=2), drawbacks=dict(garrison=-0.5),
                         upkeep=dict(emeralds=1), durationDays=10, gameCost=True, sources=["V74"]),
    "surgun_resettlement": dict(government="sultanate", effects=dict(migrate=0.10, tax_target=-1.0), drawbacks=dict(happiness=-1),
                                target="smallest", upkeep=dict(emeralds=1), durationDays=30, sources=["V82", "V83", "V84"]),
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
               durationDays=d.get("durationDays", 0), gameCost=d.get("gameCost", False))
    if d["government"] is not None:
        out["government"] = d["government"]
        out["status"] = d.get("status", "confirmed")
        out["sources"] = d["sources"]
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
    # governors (design 6 and 6.1, Phase 3 part 4; offices from Historical Basis 22.1)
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
    "colonynations.overhaul.governor.note.monarchy": "The sheriff (shire-reeve) kept the king's justice and revenue in a shire and could summon the posse comitatus (V1). Appointed by the king and removable: in 1170 the Inquest of Sheriffs dismissed most of them (V2); held at the king's pleasure (V3, antiquarian). Magna Carta clause 24 took crown pleas from sheriffs (V4).",
    "colonynations.overhaul.governor.note.jarldom": "A jarl ruled under a king; the Lade earls held Norway as fief-holders of the Danish crown, the title nearly hereditary (V12). The later lendmann held a royal land grant, formally not hereditary; its dating is uncertain, late Viking Age (V13).",
    "colonynations.overhaul.governor.note.shogunate": "The daikan was the intendant of the shogunal lands under the kanjō bugyō (V16, V17), a hatamoto appointed by the shogunate (V16). Daimyo were hereditary vassal rulers, not governors.",
    "colonynations.overhaul.governor.note.pharaonic_throne": "The nomarch governed a nome: taxes, justice and an army (V21); nomarchs lived in their nomes from the mid-5th Dynasty (V22); the title Governor of Upper Egypt is also documented (V23). Installed by the central government in one of two models (V24).",
    "colonynations.overhaul.governor.note.sapa_empire": "The t'oqrikoq was the Inca provincial governor, an ethnic Inca, with an apu over each quarter, usually a close relative of the Sapa Inca; local kurakas kept their offices (V29). Also spelled tukriquq (V30).",
    "colonynations.overhaul.governor.note.polis": "A departure: Athens had no governor of a province. It sent overseers (episkopoi) and garrison commanders to allied cities (V35) and had officials in the cities (V36); the charter of 378/7 promised members no garrison and no governor (V37).",
    "colonynations.overhaul.governor.note.merchant_republic": "Venice sent a rettore to each subject territory; in Crete the Duke of Candia served two-year terms with councillors (V42); other titles were podestà, capitano, provveditore and bailo, elected from the patriciate (V43); syndics heard subjects' appeals (V44).",
    "colonynations.overhaul.governor.note.clan_chiefdom": "A departure: Gaelic overlords appointed no governors. Subject lordships kept their own lords, the uirríthe (V49), who owed muster, cattle tribute and billeting (V47); the overlord's stewards and marshals were hereditary service families (V48).",
    "colonynations.overhaul.governor.note.holy_lordship": "The sajal was a subordinate lord governing a secondary site, acceding to sajal-ship with the ruler's recognition (V53, V55). Documented only in the western Maya Lowlands (V53, V54).",
    "colonynations.overhaul.governor.note.ecclesiastical_principality": "The Amtmann (sometimes Vogt) ran an Amt for the prince-bishop: finance, justice and military (V61); in Bamberg also tax, levy, court and escort (V62). From 1316 almost every Würzburg Amt was pledged and its creditor sat as Amtmann (V61).",
    "colonynations.overhaul.governor.note.mining_free_town": "A departure: Kutná Hora had no provinces. The king's urburéř oversaw the mines and the town's administration (V68); the mint master renewed the town council in place of the ruler (V69).",
    "colonynations.overhaul.governor.note.military_order_state": "The Komtur ruled a commandery: district rule, land courts, taxes, settlement, security and troops (V71); a Vogt where no convent stood (V71, V72). Mostly appointed by the Grand Master (V73) and rotated by the Order's rule (V72).",
    "colonynations.overhaul.governor.note.sultanate": "The sancakbeyi governed a sancak under a beylerbeyi, appointed by the sultan's berat (V81) and moved after two or three years (V79). Justice was not his: he could punish only on the kadı's judgment (V81, V79).",
    "colonynations.overhaul.governor.departure": "%1$s: a governor is a labeled departure for this government (the model had no appointed governor).",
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
# What the sources document (Historical Basis 22.2); every source id a decree cites is named in its note.
DECREE_NOTES = {
    "inquest_of_sheriffs": "In 1170 the Inquest of Sheriffs investigated the sheriffs' abuses and replaced them: 21 of 26 were dismissed (V1, V2). In game: Dec +15 for 30 days, and the province's governor is dismissed.",
    "veitsla": "Veitsla: the Norwegian king and his following were kept free by the districts on his visits (X54). In game: Legitimacy +5 for the visit; the hosts' food stores are drawn for its 10 days.",
    "temple_registers": "Terauke, from 1613-14 against Christianity: households registered at a temple, which helped the authorities monitor the people; households had to support the temple and refusers were branded heretics (V19). The codex records this; the game shows no persecution.",
    "heavier_rice_levy": "The Shimabara rising of 1637-38 began in heavy taxation and the abuses of local officials (V20; Shogunate S2).",
    "seasonal_corvee": "Corrected from the spec's 'inundation corvée': labour was drafted probably after the harvest (Pharaonic S3, workers fed from stores); estate workers were not free to move (Pharaonic S4). No source read times it to the inundation; corvée for field work is poorly attested (V25) and a rotating pyramid workforce is a hypothesis (V26).",
    "count_of_the_taxable": "'Countable' means 'taxable': the count assessed dues and labour (V23). Gardiner read Weni's double count more harshly than Lichtheim; both readings are labeled.",
    "temple_immunity": "Dynasty 6 decrees protected a temple and its priests (V27, V28; Pharaonic S5): its staff and dues were lost to corvée and tax. In game: the province's town with the highest temple pays no tax.",
    "mita_turn": "Mit'a turns built roads, waystations and storehouses, and the workers were fed from state stores (Sapa S1; X5).",
    "overseers_and_garrison": "Athens sent overseers (episkopoi) and garrisons to allied cities (V35); the charter of 378/7 renounced them among the unpopular features of the 5th-century empire (V37).",
    "harbour_works_tax": "In 1363 new taxes for the harbour of Candia set off the revolt of St Titus in Venetian Crete (V42).",
    "military_land_grants": "Venetian colonists in Crete held land for military service; the same feudatories rose in 1363 and their charter was revoked after 1364 (V42).",
    "syndics_tour": "Venetian syndics heard subjects' appeals and investigated officials (V44). Its documented cost is UNVERIFIED, so the drawback is a labeled game cost.",
    "coyne_and_livery": "Coinmheadh, coyne and livery: troops quartered on the population, the central pillar of military power (V50), at considerable stress to local populations, as a 15th-century bardic complaint records (C81, C83).",
    "sajal_monuments": "A sajal granted his own monuments had his local standing reaffirmed; monuments with differing narratives contributed to regional instability (V53). In game: the province capital is the sajal's seat.",
    "land_tax_with_estates": "Würzburg's land tax needed the estates: in 1397 the towns refused, in 1398 a council imposed it, and from 1400 tax consent was reserved to the chapter (V64). In game: Legitimacy -10 when issued while Stability is below 50.",
    "renew_the_council": "At Kutná Hora the mint master renewed the town council for the ruler; councillors refused his intervention, and a compromise of 1444 brought in commune electors (V69).",
    "settlers_with_free_years": "The Teutonic Order settled colonists under German law with some free years (wolnizna) before money, goods or labour were owed (V71).",
    "derbend_villages": "Ottoman derbend villages kept roads and passes secure and were exempt from taxes in return (O27, c. 1560-1595). In game: the province's villages and hamlets pay no tax.",
    "afforestation": "Afforestation reserved wood and game to the king, with assarts and grazing only by licence; the Charter of the Forest (1217, 1225) answered the grievance by disafforesting the land added since Henry II (V5, V6). What it brought in is UNVERIFIED: in game it gives timber (output +20%), and the grievance costs Allegiance -5.",
    "scutage": "Scutage took money instead of military service; above custom it needed the barons' consent (Magna Carta clause 12) (Monarchy S4, Monarchy S6). In game: a levy of 0.5 emeralds a day per 10 people from the towns' purses, guards' weight x 0.75 (money instead of service), and Legitimacy -5 when issued while Stability is below 50 (no consent).",
    "ship_levy": "Corrected: the leiðangr asked one crewed and provisioned ship of each district, for defence, from the farmers' ships, crews and provisions, and not for war abroad 'in principle'; it is probable 'in some form' from about 950, its origin is uncertain and its details come from later laws (V11; Jarldom S2). In game it is defence only: towns by water get defence +0.25, and every town gives food (0.15 days a day, about one day a week). The fleet in sieges and blockades waits for sieges (Phase 7).",
    "reserve_rice": "Kakoimai, from 1683: rice kept back as a famine reserve and withheld from sale (X33). In game: a town whose food falls below one day gets 3 days of food; food prices x 1.2.",
    "open_the_storehouses": "Corrected: the qollqa storehouses gave food in crop failures or shortages, but existed mainly for officials and armies and were filled by mit'a labour; famine relief was their secondary use, not routine redistribution (V31; Sapa S1). In game: a town whose food falls below one day gets 3 days of food, drawn from the faction capital's stores.",
    "mitma_resettlement": "Mitma resettlement broke up rebellious groups and put settlers in productive or military places; people were uprooted, and 'given the chance, people rejected Inca rule' (Sapa S4; V32). In game: Allegiance +10 in the province's towns once captured, happiness -1 there.",
    "cleruchy": "A cleruchy gave land to Athenian citizens and served as a garrison and fleet base; the charter of 378/7 renounced it: no Athenian was to acquire land in allied territory (E3; V37). In game: growth +20%, guards' weight x 1.5, Allegiance -10; the fleet base waits for sieges (Phase 7).",
    "athenian_standards": "The decree enforcing Athenian coins, weights and measures imposed one coinage and standard, with penalties (lost civic rights, confiscation); its date (c. 414?) is labeled (V36). The allies' resentment is UNVERIFIED, so the Allegiance cost is a labeled game cost. In game: prices x 0.95, Allegiance -5.",
    "hosting": "The hosting (rising-out) called out the subject lordships' full muster; subjects expected pay beyond their own borders, and 360 men for ten days ate about 166 cows (V47, V46). In game, for 10 days: guards' weight x 2, and each town gives a day of food a day.",
    "demand_tribute": "Maya tribute scenes and texts record tribute brought to a lord (V56, V59); one classic tribute reading is now read otherwise (V60). Its cost is UNVERIFIED, so the Allegiance drawback is a labeled game cost. In game: a levy of 0.5 emeralds a day per 10 people from the towns' purses, Allegiance -5.",
    "pledge_an_amt": "Würzburg pledged its districts (Ämter) for a lump sum, a rent purchase with a right of repurchase; the creditor held the Amt and its income, irremovable, until it was redeemed, and some stayed pledged until 1466-95 (V61, V65). In game: 10 emeralds per 10 people of the province's largest town (not the capital) when issued; that town pays no tax while pledged; revoking redeems it by paying the sum back.",
    "lease_the_urbura": "Leasing the urbura, the ruler's share of the ore, for a fixed payment; from a thesis (secondary, labeled): the creditors' claims often exceeded what it paid (V70; Mining S3). In game: 2 emeralds a day; ore output x 0.8.",
    "war_levy_on_estates": "The Teutonic Order's war taxation of the estates led to the Prussian Union and the rebellion of 1454 (V77, V78). In game: a levy of 1 emerald a day per 10 people from the towns' purses, Allegiance -10, rebel bands twice as likely.",
    "border_reise": "A border reise brought plunder and prestige, the chief goal of a border commander (V74). Its cost is UNVERIFIED, so the drawback is a labeled game cost. In game, for 10 days: Legitimacy +3 and plunder of 2 emeralds per 10 people of the province when issued, guards' weight x 0.5 while the men are away.",
    "surgun_resettlement": "Sürgün moved people into a conquered or empty place and exempted the settlers; one or two households in ten were taken from the source places, some fled, and families were sent back to Istanbul in 1455 (V82, V83, V84). A population transfer with its costs, never people as goods (Rule 1). In game: a tenth of the people of the province's other simulated towns move to its smallest town, which pays no tax for 30 days; happiness -1 in the province while it lasts.",
}
DECREE_LANG = {
    "colonynations.overhaul.decree.shared": "Shared decree (a game mechanic, no historical claim).",
    "colonynations.overhaul.decree.corrected": "Corrected from the spec (Historical Basis 22.2).",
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
for _did, _note in DECREE_NOTES.items():
    DECREE_LANG["colonynations.overhaul.decree.note." + _did] = _note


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
    "forced_conversion": dict(value=20, continues=True),
}

GRIEVANCE_NAMES = {
    "denounce": "denounced us", "war": "declared war on us", "surprise_war": "a surprise war on us",
    "broken_promise": "broke a promise to us", "refused_promise": "refused us a promise", "treaty_break": "broke a treaty with us",
    "claimed_region": "settled in a region we claim", "capital_occupied": "occupies our capital", "loot": "looted a settlement of ours",
    "raze": "razed a settlement of ours", "forced_conversion": "converted a settlement of ours by force",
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

# Phase 5 part 2 (design 8.2, 8.9): leader agendas (data agendas/). A public agenda belongs to one of 02's goals: goals
# data weighs each goal by the governments' documented aims (Historical Basis section 14), and the agenda follows the
# goal; the likes and dislikes are this project's game rules. Hidden agendas: drawn per leader with weight 1 plus the
# leader traits' weights; game mechanics with no historical claim. Conditions: the vocabulary of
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
    "colonynations.command.overhaul.diplomacy_counter_line": "  %1$s offers %2$s the %3$s for %4$s emeralds (made day %5$s, %6$s days left)",
    "colonynations.command.overhaul.diplomacy_day_counters": "  counter-offers: %1$s lapsed, %2$s hold",
})
for _tid, _name in DEAL_TERMS.items():
    DIPLOMACY_LANG["colonynations.overhaul.deal.term." + _tid] = _name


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
    lang.update(LANG)
    lang.update(DECREE_LANG)
    lang.update(DIPLOMACY_LANG)
