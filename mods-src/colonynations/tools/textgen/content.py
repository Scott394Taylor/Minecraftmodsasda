"""Datapack content for Colony Nations. Edit here, then run gen_content.py (writes JSON + en_us.json).

All numbers are first-pass balance values (see docs/02-03 for the formulas they feed). Phase 6 is the
balance pass.
"""

# ---------------------------------------------------------------------------------------------------------------
# Cultures. stylePacks are Structurize pack *names* (pack.json "name"), tried in order per building.
# The first group are packs shipped inside MineColonies 1.1.1420; any Stylecolonies pack can be added by name.
# raidType (Government Phase 5, design 19.3): which MineColonies raider theme a war raid by this culture uses (a ground
# raid type id at MineColonies 1.1.1420: barbarian_raid, egyptian_raid, amazon_raid, norsemen_raid, pirate_raid). It is a
# look and feel choice for these invented cultures, not a historical claim.
# ---------------------------------------------------------------------------------------------------------------
CULTURES = {
    "valeborn": dict(
        name="Valeborn", desc="Lowland folk of fields and timber halls.",
        stylePacks=["Medieval Oak", "Medieval Birch", "Medieval Dark Oak", "Colonial", "Minecolonies Original"],
        biomeTags={"c:is_plains": 1.0, "c:is_forest": 0.8, "c:is_temperate/overworld": 0.5, "c:is_birch_forest": 0.6},
        avoidBiomeTags=["c:is_ocean", "c:is_river", "c:is_desert", "c:is_icy"],
        resourceBonus={"food": 1.15, "wood": 1.1},
        personalities={"peaceful": 1.5, "mercantile": 1.2, "pious": 1.0, "proud": 0.8},
        virtues={"generosity": 1.0, "humility": 0.8, "tradition": 0.6, "piety": 0.4, "honesty": 0.3, "thrift": -0.4, "haste": -0.6, "boasting": -0.8, "mockery": -1.0},
        raidType="barbarian_raid",
        weight=1.2),
    "northfolk": dict(
        name="Northfolk", desc="Hardy clans of the pine and snow country.",
        stylePacks=["Nordic Spruce", "Medieval Spruce", "Caledonia", "Minecolonies Original"],
        biomeTags={"c:is_taiga": 1.0, "c:is_snowy": 0.8, "c:is_cold/overworld": 0.6, "c:is_tree/coniferous": 0.5},
        avoidBiomeTags=["c:is_ocean", "c:is_river", "c:is_hot/overworld", "c:is_desert"],
        resourceBonus={"wood": 1.2, "ore": 1.1, "food": 0.9},
        personalities={"proud": 1.4, "expansionist": 1.2, "isolationist": 1.1, "pious": 0.8},
        virtues={"courage": 1.0, "honesty": 1.0, "boasting": 0.4, "thrift": 0.2, "humility": -0.3, "mockery": -0.4, "flattery": -1.0},
        raidType="norsemen_raid",
        weight=1.0),
    "sunreach": dict(
        name="Sunreach", desc="Caravan cities of the hot, dry lands.",
        stylePacks=["Desert Oasis", "Ancient Athens", "Urban Savanna", "Minecolonies Original"],
        biomeTags={"c:is_desert": 1.0, "c:is_savanna": 0.8, "c:is_badlands": 0.5, "c:is_hot/overworld": 0.5, "c:is_dry/overworld": 0.4},
        avoidBiomeTags=["c:is_ocean", "c:is_river", "c:is_snowy", "c:is_icy"],
        resourceBonus={"goods": 1.2, "luxury": 1.2, "food": 0.85},
        personalities={"mercantile": 1.8, "opportunistic": 1.2, "scholarly": 1.0, "pious": 0.8},
        virtues={"thrift": 1.0, "curiosity": 0.6, "flattery": 0.4, "generosity": 0.3, "honesty": 0.2, "tradition": -0.2, "haste": -0.4, "mockery": -1.0},
        raidType="egyptian_raid",
        weight=1.0),
    "jadecourt": dict(
        name="Jadecourt", desc="Terraced towns of the wet, green south.",
        stylePacks=["Pagoda", "Jungle Treehouse", "Incan", "Minecolonies Original"],
        biomeTags={"c:is_jungle": 1.0, "c:is_lush": 0.7, "c:is_wet/overworld": 0.5, "c:is_swamp": 0.4, "c:is_floral": 0.4},
        avoidBiomeTags=["c:is_ocean", "c:is_river", "c:is_snowy", "c:is_desert"],
        resourceBonus={"food": 1.1, "luxury": 1.15},
        personalities={"scholarly": 1.6, "pious": 1.3, "peaceful": 1.1, "isolationist": 0.9},
        virtues={"tradition": 1.0, "humility": 1.0, "piety": 0.6, "flattery": 0.2, "haste": -1.0, "boasting": -1.0, "mockery": -1.0},
        raidType="amazon_raid",
        weight=0.9),
    "stonehold": dict(
        name="Stonehold", desc="Fortress towns built into hills and mountains.",
        stylePacks=["Fortress", "Caledonia", "Stalactite Caves", "Medieval Spruce", "Minecolonies Original"],
        biomeTags={"c:is_mountain": 1.0, "c:is_hill": 0.8, "c:is_windswept": 0.7, "c:is_plateau": 0.5, "c:is_stony_shores": 0.3},
        avoidBiomeTags=["c:is_ocean", "c:is_river", "c:is_mountain/peak"],
        resourceBonus={"stone": 1.3, "ore": 1.25, "food": 0.85},
        personalities={"proud": 1.5, "isolationist": 1.3, "scholarly": 1.0, "expansionist": 0.8},
        virtues={"tradition": 0.8, "honesty": 0.8, "thrift": 0.6, "courage": 0.4, "curiosity": -0.4, "haste": -0.5, "flattery": -0.8},
        raidType="barbarian_raid",
        weight=0.9),
}

# Name lists: proper nouns (not translated); nationForms are translation keys. leaderFemale: the leaderFirst names
# that are women's names (a game choice for these invented names), so the leader citizen's sex matches its name
# (capitals design 15.27); every other leaderFirst name is a man's.
NAMES = {
    "valeborn": dict(
        settlementPrefixes=["Ash", "Bram", "Wil", "Elder", "Thorn", "Hollow", "Mead", "Oak", "Briar", "Fen", "Glen", "Ald", "Hart", "Lark", "Wick", "Marl"],
        settlementSuffixes=["ford", "ton", "bury", "field", "wick", "dale", "stead", "worth", "ley", "mere"],
        nationForms=["colonynations.nationform.kingdom", "colonynations.nationform.duchy", "colonynations.nationform.realm"],
        leaderFirst=["Aldric", "Bertram", "Cecily", "Edwyn", "Rowena", "Godric", "Maud", "Osric", "Wynne", "Tobias", "Elinor", "Hugh"],
        leaderLast=["Ashford", "Bramley", "Thornwick", "Halloway", "Meadows", "Oakridge", "Fenwick", "Larkin"],
        leaderFemale=["Cecily", "Rowena", "Maud", "Wynne", "Elinor"]),
    "northfolk": dict(
        settlementPrefixes=["Frost", "Kald", "Ulf", "Rav", "Skar", "Hrim", "Bjorn", "Vind", "Isk", "Graf", "Thal", "Sval"],
        settlementSuffixes=["heim", "vik", "gard", "holm", "fjell", "by", "stad", "nes"],
        nationForms=["colonynations.nationform.jarldom", "colonynations.nationform.clanhold", "colonynations.nationform.kingdom"],
        leaderFirst=["Sigrun", "Halvard", "Ragna", "Eirik", "Ingrid", "Torvald", "Astrid", "Ulfar", "Brynja", "Ketil"],
        leaderLast=["Frostborn", "Ironhand", "Ravensdottir", "Skarsson", "Wolfsbane", "Stormvald"],
        leaderFemale=["Sigrun", "Ragna", "Ingrid", "Astrid", "Brynja"]),
    "sunreach": dict(
        settlementPrefixes=["Qas", "Zah", "Mir", "Sal", "Kar", "Ash", "Tam", "Nur", "Dar", "Sef", "Ba", "Il"],
        settlementSuffixes=["ara", "im", "abad", "esh", "oun", "ir", "ah", "et"],
        nationForms=["colonynations.nationform.league", "colonynations.nationform.emirate", "colonynations.nationform.republic"],
        leaderFirst=["Samira", "Idris", "Layla", "Karim", "Nadia", "Tariq", "Zaina", "Rami", "Yasmin", "Omar"],
        leaderLast=["al-Qasar", "ibn Salim", "Mirabi", "Darwen", "of the Seven Wells", "Kharif"],
        leaderFemale=["Samira", "Layla", "Nadia", "Zaina", "Yasmin"]),
    "jadecourt": dict(
        settlementPrefixes=["Jin", "Lan", "Mei", "Shu", "Tao", "Yun", "Hua", "Lin", "Qing", "Ren", "Bai", "Xiu"],
        settlementSuffixes=["zhou", "an", "ling", "he", "shan", "tai", "men", "ping"],
        nationForms=["colonynations.nationform.court", "colonynations.nationform.dominion", "colonynations.nationform.realm"],
        leaderFirst=["Lian", "Wei", "Mei", "Jun", "Xiulan", "Hao", "Yue", "Shen", "Ying", "Bo"],
        leaderLast=["of the Jade Gate", "Lantai", "Qingshan", "of the Nine Terraces", "Yunhe", "Baili"],
        leaderFemale=["Lian", "Mei", "Xiulan", "Yue", "Ying"]),
    "stonehold": dict(
        settlementPrefixes=["Karak", "Dun", "Grim", "Iron", "Khaz", "Brun", "Durn", "Thror", "Bar", "Gor", "Hald", "Rok"],
        settlementSuffixes=["hold", "delve", "mount", "gate", "deep", "crag", "forge", "barrow"],
        nationForms=["colonynations.nationform.hold", "colonynations.nationform.thanedom", "colonynations.nationform.league"],
        leaderFirst=["Brunhild", "Durgan", "Hilda", "Torin", "Gerda", "Balin", "Runa", "Thrain", "Ketra", "Morgrim"],
        leaderLast=["Ironfoot", "Stonebrow", "Deepdelver", "Hammerfall", "Granitehand", "Coalbeard"],
        leaderFemale=["Brunhild", "Hilda", "Gerda", "Runa", "Ketra"]),
}

NATION_FORMS = {
    "kingdom": "Kingdom of %s", "duchy": "Duchy of %s", "realm": "Realm of %s", "jarldom": "Jarldom of %s",
    "clanhold": "Clanhold of %s", "league": "%s League", "emirate": "Emirate of %s", "republic": "Republic of %s",
    "court": "Court of %s", "dominion": "Dominion of %s", "hold": "Hold of %s", "thanedom": "Thanedom of %s",
}

# Governments: see government.py (Government v2, spec 01). Cultures get their government weights there too.

PERSONALITIES = {
    "mercantile": dict(name="Mercantile", values={"trade": 1.6, "peace": 1.1, "independence": 0.9}, needs={"production": 1.3},
                       likes=["mercantile", "peaceful", "scholarly"], dislikes=["isolationist"]),
    "peaceful": dict(name="Peaceful", values={"peace": 1.6, "security": 1.2, "expansion": 0.5}, needs={"food": 1.2, "defense": 0.8},
                     likes=["peaceful", "pious", "scholarly"], dislikes=["expansionist"]),
    "expansionist": dict(name="Expansionist", values={"expansion": 1.6, "prestige": 1.2, "peace": 0.7}, needs={"housing": 1.3, "production": 1.1},
                         likes=["opportunistic"], dislikes=["peaceful", "isolationist"]),
    "isolationist": dict(name="Isolationist", values={"independence": 1.6, "trade": 0.6, "security": 1.2}, needs={"defense": 1.3},
                         likes=["isolationist"], dislikes=["mercantile", "expansionist"]),
    "proud": dict(name="Proud", values={"prestige": 1.6, "independence": 1.2, "peace": 0.8}, needs={"prestige": 1.5},
                  likes=["scholarly", "pious"], dislikes=["proud", "opportunistic"]),
    "pious": dict(name="Pious", values={"faith": 1.6, "peace": 1.2, "knowledge": 0.9}, needs={"prestige": 1.2},
                  likes=["pious", "peaceful"], dislikes=["opportunistic"]),
    "scholarly": dict(name="Scholarly", values={"knowledge": 1.6, "trade": 1.1}, needs={"production": 1.1, "prestige": 1.1},
                      likes=["scholarly", "mercantile", "peaceful"], dislikes=["isolationist"]),
    "opportunistic": dict(name="Opportunistic", values={"trade": 1.2, "expansion": 1.2, "peace": 0.8, "security": 0.9}, needs={"production": 1.2},
                          likes=["mercantile", "opportunistic"], dislikes=["pious"]),
}

TREATIES = {
    "open_borders": dict(name="Open Borders", requiresStanding="neutral", durationDays=60, risk=3,
                         factors={"trade": 3, "peace": 2, "independence": -3}, signOpinion=8, breakOpinion=-20, breakTrust=-15),
    # Spec 10 Phase 5 part 3b (docs/overhaul/design.md 8.12): separate from Open Borders; guards and armies may cross and
    # resupply (05's outposts on the other's land, an AI's war reach from the other's towns). Offered only while
    # overhaul.diplomacy.militaryAccess is on (system "military_access", diplomacy/Treaties#offered). Game rules.
    "military_access": dict(name="Military Access", system="military_access", requiresStanding="neutral", durationDays=60, risk=5,
                            factors={"security": 4, "expansion": 2, "independence": -4}, signOpinion=6, breakOpinion=-20, breakTrust=-15),
    "trade_agreement": dict(name="Trade Agreement", requiresStanding="cordial", durationDays=60, risk=4,
                            factors={"trade": 8, "peace": 1}, signOpinion=12, breakOpinion=-25, breakTrust=-20),
    "non_aggression": dict(name="Non-Aggression Pact", requiresStanding="neutral", durationDays=90, risk=2,
                           factors={"peace": 6, "security": 3, "expansion": -2}, signOpinion=10, breakOpinion=-40, breakTrust=-35),
    "research_exchange": dict(name="Research Exchange", requiresStanding="friendly", durationDays=60, risk=3,
                              factors={"knowledge": 8, "independence": -1}, signOpinion=10, breakOpinion=-20, breakTrust=-15),
    "defensive_pact": dict(name="Defensive Alliance", requiresStanding="friendly", requiresTreaties=["non_aggression"], durationDays=90, risk=10,
                           factors={"security": 8, "peace": 2, "independence": -2}, signOpinion=15, breakOpinion=-40, breakTrust=-35),
    "alliance": dict(name="Military Alliance", requiresStanding="allied", requiresTreaties=["non_aggression"], durationDays=120, risk=15,
                     factors={"security": 8, "trade": 4, "prestige": 3, "peace": 3, "independence": -4}, signOpinion=20, breakOpinion=-60, breakTrust=-50,
                     includes=["open_borders", "trade_agreement", "non_aggression", "defensive_pact"]),
    "marriage_alliance": dict(name="Marriage Alliance", requiresStanding="friendly", requiresMod="colonyrelations", durationDays=0, risk=2,
                              permanent=True, renewable=False, factors={"prestige": 6, "peace": 4, "faith": 2}, signOpinion=20, breakOpinion=-50, breakTrust=-40),
    # Balance of Power Phase 3c (docs/power/design.md section 14): treaties of submission. subordinate: the side with
    # the lower Balance of Power at signing pays its lord tributeShare of its funds (at most tributeMax emeralds) every
    # tributeDays. lordValue / payerValue / bandwagonValue are what the treaty is worth to the lord, to the payer, and
    # in addition to a payer that bandwagons with the lord (V_goals). Every number is game balance (D-P33), to tune in
    # Phase 4. The tribute treaty is signed like any treaty (Bandwagon's "tribute"); the vassal treaty only comes from
    # a war or an ultimatum (proposable False; peace term and war goal "vassalization"), never ends by itself, binds
    # both sides like an alliance, and an AI vassal breaks it once its Balance of Power reaches revoltRatio of its
    # lord's, unless it keeps its word (spec 01: vassals "can rebel"). Historical Basis section 17.
    "tribute_treaty": dict(name="Tribute Treaty", requiresStanding="hostile", durationDays=120, risk=2,
                           factors={"peace": 2}, signOpinion=5, breakOpinion=-30, breakTrust=-25,
                           subordinate=True, tributeShare=0.05, tributeMax=20, tributeDays=30,
                           lordValue=10, payerValue=-8, bandwagonValue=24),
    "vassal_treaty": dict(name="Vassal Treaty", requiresStanding="hostile", durationDays=0, risk=0,
                          permanent=True, renewable=False, factors={"security": 4, "independence": -6},
                          signOpinion=0, breakOpinion=-60, breakTrust=-50,
                          includes=["alliance", "open_borders", "trade_agreement", "non_aggression", "defensive_pact", "tribute_treaty"],
                          subordinate=True, proposable=False, tributeShare=0.10, tributeMax=40, tributeDays=30,
                          revoltRatio=0.9, maxPerLord=4),
    # Spec 10 Phase 5 part 1 (docs/overhaul/design.md 8.5): a timed pact, offered only while overhaul.diplomacy.friendship
    # is on (system "friendship", diplomacy/Treaties#offered); every government may sign it. Friends cannot denounce or
    # declare war on each other; an alliance or defensive pact needs one running or held in the last 30 days. Game rules.
    "declared_friendship": dict(name="Declared Friendship", system="friendship", requiresStanding="friendly", durationDays=30, risk=1,
                                factors={"peace": 4, "prestige": 2, "security": 1}, signOpinion=10, breakOpinion=-40, breakTrust=-35),
}

# Building profiles: type = MineColonies building registry path (api/colony/buildings/ModBuildings.java).
BUILDINGS = {
    "townhall":      dict(produces={"food": 0.5, "goods": 0.2}, housingPerLevel=1, defensePerLevel=1, prestigePerLevel=1, buildPoints=8),
    "residence":     dict(housingPerLevel=1, buildPoints=4, repeatable=True),
    "builder":       dict(produces={"goods": 0.2}, buildPoints=4),
    "farmer":        dict(produces={"food": 3}, buildPoints=4, repeatable=True),
    "fisherman":     dict(produces={"food": 2.5}, buildPoints=4),
    "swineherder":   dict(produces={"food": 2}, buildPoints=5, minTier="village"),
    "cowboy":        dict(produces={"food": 2, "goods": 0.3}, buildPoints=5, minTier="village"),
    "chickenherder": dict(produces={"food": 1.5}, buildPoints=4, minTier="village"),
    "shepherd":      dict(produces={"goods": 0.8, "food": 0.5}, buildPoints=5, minTier="village"),
    "cook":          dict(produces={"food": 1, "luxury": 0.2}, buildPoints=5),
    "baker":         dict(produces={"food": 1.5, "luxury": 0.2}, buildPoints=5, minTier="village"),
    "lumberjack":    dict(produces={"wood": 3}, buildPoints=4),
    "miner":         dict(produces={"stone": 2, "ore": 1}, buildPoints=5),
    "sawmill":       dict(produces={"goods": 1}, buildPoints=5, minTier="village"),
    "stonemason":    dict(produces={"goods": 0.6, "stone": 0.5}, buildPoints=5, minTier="village"),
    "blacksmith":    dict(produces={"goods": 1, "ore": 0.2}, buildPoints=6, minTier="village"),
    "warehouse":     dict(produces={"goods": 0.1}, buildPoints=6),
    "deliveryman":   dict(produces={"goods": 0.2}, buildPoints=4, minTier="village"),
    "guardtower":    dict(defensePerLevel=3, buildPoints=5, repeatable=True),
    "barracks":      dict(defensePerLevel=6, prestigePerLevel=0.5, buildPoints=10, minTier="town"),
    "tavern":        dict(housingPerLevel=1, produces={"luxury": 0.5}, prestigePerLevel=1, buildPoints=6, minTier="village"),
    "library":       dict(prestigePerLevel=1, produces={"luxury": 0.1}, buildPoints=6, minTier="village"),
    "school":        dict(prestigePerLevel=0.5, buildPoints=5, minTier="village"),
    "university":    dict(prestigePerLevel=2, buildPoints=10, minTier="town"),
    "hospital":      dict(prestigePerLevel=0.5, defensePerLevel=0.5, buildPoints=6, minTier="village"),
}

TEMPLATES = {
    "hamlet": dict(population=3, buildings=[("townhall", 1, 1), ("residence", 1, 2), ("farmer", 1, 1), ("builder", 1, 1), ("lumberjack", 1, 1)]),
    "village": dict(population=8, buildings=[("townhall", 2, 1), ("residence", 2, 3), ("farmer", 2, 1), ("fisherman", 1, 1), ("builder", 2, 1),
                                             ("lumberjack", 1, 1), ("miner", 1, 1), ("warehouse", 1, 1), ("guardtower", 1, 1)]),
    "town": dict(population=18, buildings=[("townhall", 3, 1), ("residence", 3, 5), ("farmer", 3, 2), ("fisherman", 2, 1), ("cook", 2, 1),
                                           ("builder", 3, 1), ("lumberjack", 2, 1), ("miner", 2, 1), ("sawmill", 2, 1), ("stonemason", 2, 1),
                                           ("blacksmith", 2, 1), ("warehouse", 3, 1), ("guardtower", 2, 2), ("tavern", 2, 1), ("library", 2, 1)]),
}

# Trade goods. basePrice is in emeralds per item (the default currency), set near vanilla villager trade values.
TRADE_GOODS = {
    "wheat": ("minecraft:wheat", "food", 0.05), "bread": ("minecraft:bread", "food", 0.25),
    "potato": ("minecraft:potato", "food", 0.04), "carrot": ("minecraft:carrot", "food", 0.04),
    "cooked_beef": ("minecraft:cooked_beef", "food", 0.3), "cod": ("minecraft:cod", "food", 0.1),
    "oak_log": ("minecraft:oak_log", "wood", 0.1), "spruce_log": ("minecraft:spruce_log", "wood", 0.1),
    "cobblestone": ("minecraft:cobblestone", "stone", 0.02), "stone_bricks": ("minecraft:stone_bricks", "stone", 0.06),
    "coal": ("minecraft:coal", "ore", 0.07), "iron_ingot": ("minecraft:iron_ingot", "ore", 1.0),
    "copper_ingot": ("minecraft:copper_ingot", "ore", 0.25), "white_wool": ("minecraft:white_wool", "goods", 0.1),
    "leather": ("minecraft:leather", "goods", 0.15), "glass": ("minecraft:glass", "goods", 0.1),
    "paper": ("minecraft:paper", "goods", 0.05), "book": ("minecraft:book", "luxury", 0.5),
    "honey_bottle": ("minecraft:honey_bottle", "luxury", 0.4), "cake": ("minecraft:cake", "luxury", 0.6),
    # Phase 4 additions (design values, my estimates; tune here).
    "apple": ("minecraft:apple", "food", 0.25), "beetroot": ("minecraft:beetroot", "food", 0.07),
    "cooked_chicken": ("minecraft:cooked_chicken", "food", 0.13), "birch_log": ("minecraft:birch_log", "wood", 0.1),
    "oak_planks": ("minecraft:oak_planks", "wood", 0.03), "stone": ("minecraft:stone", "stone", 0.05),
    "bricks": ("minecraft:bricks", "stone", 0.1), "redstone": ("minecraft:redstone", "ore", 0.5),
    "string": ("minecraft:string", "goods", 0.07), "pumpkin_pie": ("minecraft:pumpkin_pie", "luxury", 0.25),
}

# Joint projects (Phase 5, docs/14). cost and upkeep are resource units; factors and risk feed the B3 answer
# (my estimates, tune here); fundingDays defaults to 28. border=True: a border project (spec 03 section 4.1 "roads,
# bridges, border markets"), worth more to an AI faction that shares a long border with the partner (territory Phase 4).
PROJECTS = {
    "trade_road": dict(border=True, name="Trade Road", desc="A paved road between the two settlements: faster, safer caravans.",
                       factors={"trade": 6, "peace": 1}, risk=3, requiresStanding="cordial",
                       cost={"stone": 120, "wood": 40}, buildDays=12, upkeepPerWeek={"stone": 4}, sites=["midpoint"],
                       benefits=[{"type": "caravan_speed", "multiplier": 1.5}, {"type": "caravan_risk", "multiplier": 0.25},
                                 {"type": "opinion", "amount": 10, "reason": "colonynations.modifier.shared_road"}]),
    "bridge_harbor": dict(border=True, name="Bridge or Harbor", desc="Opens a route across water between the partners.",
                          factors={"trade": 5, "expansion": 2}, risk=3, requiresStanding="cordial",
                          cost={"wood": 100, "stone": 80, "ore": 10}, buildDays=15, upkeepPerWeek={"wood": 3}, sites=["border", "either"],
                          benefits=[{"type": "route_water", "multiplier": 0.75}, {"type": "opinion", "amount": 8, "reason": "colonynations.modifier.shared_crossing"}]),
    "market_fair": dict(border=True, name="Market Fair", desc="A seasonal fair: better prices and visiting traders.",
                        factors={"trade": 5, "prestige": 1}, risk=2, requiresStanding="neutral",
                        cost={"goods": 60, "food": 60, "luxury": 10}, buildDays=6, upkeepPerWeek={"food": 5}, sites=["either", "midpoint"],
                        benefits=[{"type": "price_multiplier", "multiplier": 0.9, "periodDays": 14, "durationDays": 3},
                                  {"type": "morale", "amount": 5}]),
    "watchtower_line": dict(name="Watchtower Line", desc="Towers along the border that warn both sides of raids.",
                            factors={"security": 6, "peace": 1}, risk=4, requiresStanding="friendly",
                            cost={"stone": 90, "wood": 30, "ore": 10}, buildDays=10, upkeepPerWeek={"stone": 2}, sites=["border"],
                            benefits=[{"type": "raid_warning", "value": True}, {"type": "defense", "amount": 4}]),
    "shared_granary": dict(name="Shared Granary", desc="A food store both sides fill and draw from in famine.",
                           factors={"aid": 6, "peace": 1}, risk=3, requiresStanding="cordial",
                           cost={"food": 150, "wood": 40, "stone": 30}, buildDays=8, upkeepPerWeek={"wood": 1}, sites=["either", "midpoint"],
                           benefits=[{"type": "famine_reserve", "amount": 200}, {"type": "opinion", "amount": 6, "reason": "colonynations.modifier.shared_granary"}]),
    "academy": dict(name="Academy", desc="Scholars of both nations study together.",
                    factors={"knowledge": 8}, risk=3, requiresStanding="friendly",
                    cost={"goods": 80, "luxury": 30, "stone": 60}, buildDays=14, upkeepPerWeek={"luxury": 2}, requiresTreaty="research_exchange",
                    sites=["either"], benefits=[{"type": "research_speed", "multiplier": 1.15}]),
    "monument": dict(name="Temple or Monument", desc="A shared landmark: morale and prestige for both.",
                     factors={"prestige": 5, "faith": 3}, risk=2, requiresStanding="cordial",
                     cost={"stone": 140, "luxury": 25, "goods": 20}, buildDays=14, upkeepPerWeek={"stone": 2}, sites=["either", "border", "midpoint"],
                     benefits=[{"type": "morale", "amount": 8}, {"type": "prestige", "amount": 5}]),
    "joint_fortress": dict(name="Joint Fortress", desc="A garrisoned fort that guards both allies.",
                           factors={"security": 10, "prestige": 2, "independence": -2}, risk=8, requiresStanding="allied",
                           cost={"stone": 250, "ore": 40, "wood": 60, "goods": 40}, buildDays=20, upkeepPerWeek={"food": 8, "ore": 2},
                           requiresTreaty="alliance", sites=["border", "midpoint"],
                           benefits=[{"type": "defense", "amount": 15}, {"type": "opinion", "amount": 10, "reason": "colonynations.modifier.shared_fortress"}]),
}

# Seven standings, worst to best (Scott, 2026-12-05: three negative, neutral, three positive).
STANDINGS = ["hostile", "unfriendly", "cold", "neutral", "cordial", "friendly", "allied"]

# Virtues a conversation answer can show; each culture weighs them -1..1 (CultureDef.virtues, event/Encounters).
VIRTUES = ["generosity", "thrift", "honesty", "flattery", "courage", "humility", "boasting", "tradition", "curiosity",
           "piety", "haste", "mockery"]
