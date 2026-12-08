"""Emerald Economy (Factions module 06, spec 06): player-facing text.

Phase 1a has only the admin command `/colonynations economy ...` (docs/economy/design.md sections 2 and 16). Phase 1b
adds the Treasury page; Phase 2a the exchange modes (design 7.1), the shared valuation table (8.1) and the price and
barter rules (8.2, 9.1).
"""
import os

import content as C

LANG = {
    "colonynations.command.economy.off": "Colony Nations is switched off.",
    "colonynations.command.economy.treasury": "%1$s on day %2$s: funds %3$s (treasury %4$s, capital purse %5$s), arrears %6$s, bankrupt: %7$s, income %8$s a day",
    "colonynations.command.economy.in": "In over the last %1$s days: %2$s",
    "colonynations.command.economy.out": "Out over the last %1$s days: %2$s",
    "colonynations.command.economy.none": "nothing",
    "colonynations.command.economy.yes": "yes",
    "colonynations.command.economy.no": "no",
    "colonynations.command.economy.citizens": "Citizen trade: %1$s citizens with a purse; %2$s batches since start; last %3$s us, worst batch %4$s us, worst tick %5$s us (budget 2000 us)",
    "colonynations.command.economy.supply": "Money supply on day %1$s: %2$s emeralds = baseline %3$s + created %4$s - destroyed %5$s + not yet booked %6$s (unexplained: %7$s)",
    "colonynations.command.economy.by": "Created: %1$s. Destroyed: %2$s",
    "colonynations.command.economy.log": "Last %1$s of %2$s transfers:",
    "colonynations.command.economy.row": "day %1$s: %2$s from %3$s to %4$s (%5$s) %6$s",
    "colonynations.command.economy.given": "%1$s emeralds to %2$s (admin): %3$s",
    "colonynations.command.economy.taken": "%1$s emeralds from %2$s (admin): %3$s",
    # Phase 4b part 4 (design 20.14): under each neighbour of /colonynations territory adjacency
    "colonynations.command.economy.emerald_border": "  emerald country: %1$s of the %2$s chunk sides on this border (share %3$s); border pressure %4$s",
    # Phase 1b: the Treasury page of the Government bookmark (design 2.5 and 14)
    "colonynations.economy.title": "Treasury",
    "colonynations.economy.menu": "Treasury: %1$s emeralds, owes %2$s",
    "colonynations.economy.note": "Your faction's emeralds are real items, kept in %1$s. They are counted only while that place is loaded. Nothing is taken from them unless you press Pay.",
    "colonynations.economy.storage.warehouse": "the capital colony's Warehouse",
    "colonynations.economy.storage.treasury_hut": "the capital's Treasury hut (its Warehouse until one is built)",
    "colonynations.economy.count": "%1$s emeralds in %2$s (counted on day %3$s)",
    "colonynations.economy.count.never": "Not counted yet: %1$s has not been loaded since the count began",
    "colonynations.economy.ai_funds": "Funds %1$s, arrears %2$s",
    "colonynations.economy.due.nothing": "Your faction owes nothing.",
    "colonynations.economy.due.line": "Owes %1$s for %2$s to %3$s (since day %4$s)",
    "colonynations.economy.due.pay": "Pay %1$s",
    "colonynations.economy.due.gone": "That payment is no longer owed.",
    "colonynations.economy.due.none": "You need %1$s emeralds in your inventory or the Treasury to pay this.",
    "colonynations.economy.due.paid": "Paid %1$s of %2$s emeralds for %3$s.",
    "colonynations.economy.coming": "%1$s emeralds are owed to your faction and travel to the capital by caravan.",
    "colonynations.economy.in": "In over %1$s days: %2$s",
    "colonynations.economy.out": "Out over %1$s days: %2$s",
    "colonynations.economy.income": "Income: %1$s emeralds a day",
    "colonynations.economy.payout_sent": "%1$s emeralds owed to your faction are on their way to %2$s.",
    "colonynations.economy.creditor.world": "upkeep",
    "colonynations.economy.mode_line": "Exchange: %1$s (%2$s%% of the capital's trade in emeralds)",
    # Phase 4a part 2 (design 6, 11.1, 20.9): taxes on player colonies and the Coin Mint
    "colonynations.economy.tax_line": "Taxes: %1$s%% of your citizens' wages each dawn (tax policy x%2$s, Treasury +%3$s%%), paid into your treasury",
    "colonynations.economy.tax_war_n_taxes": "Taxes on your colonies are collected by War 'N Taxes, not by Colony Nations.",
    "colonynations.economy.mint_line": "Coin Mint: %1$s of %2$s emeralds struck today. One raw iron gives %3$s, one raw copper %4$s.",
    "colonynations.economy.mint_button": "Mint",
    "colonynations.economy.mint.no_mint": "Your government strikes no coin.",
    "colonynations.economy.mint.off": "The Emerald Economy or its taxes are switched off.",
    "colonynations.economy.mint.full": "The Coin Mint has struck all it can today (%1$s emeralds). It strikes again tomorrow.",
    "colonynations.economy.mint.no_ore": "Carry raw ore (raw iron or raw copper) to mint it.",
    # Phase 4a part 3 (design 7.3, 20.10; D-E3): in-person trade at an AI town's market
    "colonynations.trade.refusal.state_only": "Their people may not trade with foreigners. Trade with their state from your Town Hall's Nations page instead.",
    "colonynations.trade.refusal.sell_friendly": "They buy from you in person only when they are Friendly or better. You can still buy here.",
    "colonynations.economy.mint.done": "Minted %1$s emeralds from %2$s raw ore. They reach your treasury with the next delivery at dawn.",
    "colonynations.panel.tab.economy": "Economy",
    "colonynations.trade.barter_refused": "Your faction and theirs do not barter goods for goods.",
    "colonynations.trade.barter_gone": "That swap is no longer on offer.",
    "colonynations.trade.bartered": "Gave %1$s %2$s for %3$s %4$s from %5$s. Your goods are on their way; theirs arrive in %6$s days.",
    "colonynations.ledger.trade_bartered": "Bartered %1$s %2$s for %3$s %4$s with %5$s.",
    "colonynations.gui.market_barter_header": "Barter: goods for goods, valued alike in every market",
    "colonynations.gui.market_barter_nothing": "Your warehouse holds nothing they would take for their goods, in this lot size.",
    "colonynations.gui.market_barter_line": "Get %1$s %2$s for %3$s %4$s",
    "colonynations.gui.barter": "Swap",
    "colonynations.trade.plunder_sent": "The cargo your forces took (%1$s) is on its way to %2$s.",
    # Phase 2b part 2 (design 13): the Market hut and the Merchant. Keys as for the temple: BuildingEntry
    # "com.<ns>.building.<path>" (+ ".desc"), JobEntry "com.<ns>.job.<path>" (MineColonies tag v1.21.1-1.1.1420).
    "block.colonynations.blockhutmarket": "Market",
    "com.colonynations.building.cn_market": "Market",
    "com.colonynations.building.cn_market.desc": "The town's market: stalls where citizens will buy and swap goods, run by a Merchant (Colony Nations Markets packs).",
    "com.colonynations.job.merchant": "Merchant",
    # The Markets page of the Government bookmark (design 9, 13; D-E21).
    "colonynations.market.title": "Markets",
    "colonynations.market.menu": "Markets and prices (%1$s towns)",
    "colonynations.market.open": "Your Markets trade.",
    "colonynations.market.closed.off": "Markets are closed: the Emerald Economy is switched off.",
    "colonynations.market.closed.institution": "Markets are closed: your government runs no internal market.",
    "colonynations.market.closed.mode": "Markets are closed: your exchange mode has no internal market.",
    "colonynations.market.town": "%1$s: Market level %2$s, %3$s stalls",
    "colonynations.market.town_none": "%1$s: no Market",
    "colonynations.market.unpriced": "  Not priced yet (prices are set at dawn).",
    "colonynations.market.price": "  %1$s: %2$s emeralds a unit (week %3$s)",
    "colonynations.market.price_spike": "  %1$s: %2$s emeralds a unit, up from %3$s this week",
    "colonynations.market.price_new": "  %1$s: %2$s emeralds a unit (value %3$s)",
    "colonynations.market.citizens": "  Citizens can afford %1$s of their needs on average; %2$s of %3$s are priced out.",
    "colonynations.market.citizens_none": "  No citizen has traded a full day yet.",
    "colonynations.market.payroll": "  Wages fund: %1$s emeralds",
    "colonynations.market.payroll.button": "Pay %1$s",
    "colonynations.market.payroll.paid": "Paid %1$s emeralds into %2$s's wages fund.",
    "colonynations.market.payroll.none": "You carry no emeralds to pay wages with.",
    "colonynations.market.payroll.refused": "You can only pay wages in your own faction's towns.",
    "colonynations.economy.fact.unverified": "%1$s (not confirmed in the sources)",
    "colonynations.economy.fact.mint_yes": "Strikes its own coin (a Mint is allowed)",
    "colonynations.economy.fact.mint_no": "Strikes no coin of its own",
    "colonynations.economy.fact.wages": "Workers are paid: %1$s",
    "colonynations.economy.fact.tax": "Taxes are taken in: %1$s",
    "colonynations.economy.fact.storehouse_yes": "Keeps state storehouses",
    "colonynations.economy.fact.storehouse_no": "Keeps no state storehouses",
    "colonynations.economy.fact.prices_yes": "Sets prices for some goods",
    "colonynations.economy.fact.prices_no": "Does not set prices",
    "colonynations.economy.fact.abroad_yes": "Its people may trade with foreigners",
    "colonynations.economy.fact.abroad_no": "Only the state trades with foreigners",
    "colonynations.economy.wages.none": "not in wages",
    "colonynations.economy.wages.coin": "in emeralds",
    "colonynations.economy.wages.kind": "in kind",
    "colonynations.economy.wages.rations": "in rations",
    "colonynations.economy.wages.coin_kind": "in emeralds and in kind",
    "colonynations.economy.tax.coin": "emeralds",
    "colonynations.economy.tax.kind": "goods",
    "colonynations.economy.tax.labour": "labour",
    "colonynations.economy.panel.in_out": "Last %1$s days: %2$s in, %3$s out",
    "colonynations.economy.panel.owed": "Your faction owes %1$s emeralds (Government > Treasury)",
    "colonynations.economy.panel.not_counted": "not counted yet",
    "colonynations.economy.panel.counted": "%1$s emeralds (counted on day %2$s)",
    "colonynations.economy.panel.barter_yes": "You can barter goods for goods with them at their markets.",
    "colonynations.economy.panel.barter_no": "Trade with them is paid in emeralds.",
    "colonynations.economy.mode_changing": "Since the reform the way people trade is changing: %1$s days to go (order suffers meanwhile).",
}

# Display names of the ledger's categories (economy/treasury/Category.java ids).
CATEGORIES = {
    "mined": "mining", "minted": "the mint", "town_income": "town income", "trade": "trade", "quest": "quests",
    "event": "events", "tax": "taxes", "wages": "wages", "tribute": "tribute", "reparations": "reparations",
    "ransom": "ransom", "gift": "gifts", "project": "joint projects", "charter": "charters", "mercenaries": "mercenaries",
    "bribe": "bribes", "compensation": "compensation", "outpost": "outposts", "upkeep": "upkeep",
    "construction": "construction", "companies": "hired companies", "janissaries": "Janissaries", "arrears": "arrears",
    "attrition": "attrition", "written_off": "written off", "plunder": "plunder", "admin": "admin", "other": "other",
    "religion": "religion", "land": "land bought",
}


# Exchange modes (design 7.1; Historical Basis section 19, anchor basis-economy). Each cited field names section 19's
# sources for that government's row (X<n>) or the government's own section sources (S<n>), or says UNVERIFIED where
# section 19 found none. coinShare (hamlet, village, town, city) is game balance and is not cited.
# Validated by tools/validate_data.py economy_checks.
U = "UNVERIFIED"


def _b(*ids):
    return "basis-economy " + " ".join(ids)


def _mode(mode, share, mint, wages, tax, storehouse, prices, abroad, basis, local=False, weighed=False):
    d = {"mode": mode, "coinShare": dict(zip(("hamlet", "village", "town", "city"), share)), "mint": mint,
         "wages": wages, "tax": tax, "storehouse": storehouse, "priceRules": prices, "foreignCitizenTrade": abroad}
    if local:
        d["localBarter"] = True
    if weighed:
        d["weighed"] = True
    d["basis"] = basis
    return d


EXCHANGE_MODES = {
    "sapa_empire": _mode("redistribution", (0, 0, 0, 0), False, "none", ["labour"], True, False, False, {
        "mode": _b("S1", "X1", "X3", "X5"), "mint": _b("S1"), "wages": _b("X5"), "tax": _b("X5"),
        "storehouse": _b("S1", "X5"), "priceRules": _b("S1"), "foreignCitizenTrade": _b("X3")}),
    "pharaonic_throne": _mode("rations", (0, 0, 0, 0), False, "rations", ["kind", "labour"], True, False, False, {
        "mode": _b("X7", "X8"), "mint": _b("X6"), "wages": _b("X8"), "tax": _b("S4"), "storehouse": _b("X9"),
        "priceRules": U, "foreignCitizenTrade": _b("S3")}, local=True),
    "polis": _mode("coin", (1, 1, 1, 1), True, "coin", ["coin"], False, True, True, {
        "mode": _b("X13", "X15"), "mint": _b("X16", "S7"), "wages": _b("X13"), "tax": _b("X15"), "storehouse": U,
        "priceRules": _b("X13"), "foreignCitizenTrade": _b("X15")}),
    "mining_free_town": _mode("coin", (1, 1, 1, 1), True, "coin", ["kind"], False, False, True, {
        "mode": _b("X17", "X19", "S5"), "mint": _b("X17", "X19"), "wages": _b("S5"), "tax": _b("S5"), "storehouse": U,
        "priceRules": U, "foreignCitizenTrade": U}),
    "merchant_republic": _mode("coin", (1, 1, 1, 1), True, "coin", ["coin"], True, True, True, {
        "mode": _b("X34", "X36", "X38"), "mint": _b("X34"), "wages": _b("S4", "X39"), "tax": _b("X38"),
        "storehouse": _b("X36"), "priceRules": _b("X36"), "foreignCitizenTrade": _b("S5")}),
    "monarchy": _mode("mixed", (0.5, 0.6, 0.85, 0.9), True, "coin_kind", ["coin", "kind"], False, True, True, {
        "mode": _b("X40", "X44", "X45"), "mint": _b("X41", "X42"), "wages": _b("X44"), "tax": _b("S4", "X46"),
        "storehouse": U, "priceRules": _b("X40"), "foreignCitizenTrade": _b("X46")}),
    "jarldom": _mode("barter", (0, 0, 0, 0), False, "none", ["kind"], False, False, True, {
        "mode": _b("X47", "X52", "X53"), "mint": _b("X48", "X49"), "wages": U, "tax": _b("X54"), "storehouse": _b("X55"),
        "priceRules": _b("X53"), "foreignCitizenTrade": _b("X50")}, weighed=True),
    "clan_chiefdom": _mode("barter", (0, 0, 0, 0), False, "none", ["kind"], False, False, True, {
        "mode": _b("X56", "X57", "X60"), "mint": _b("X56", "X57"), "wages": _b("X58"), "tax": _b("X59"), "storehouse": U,
        "priceRules": U, "foreignCitizenTrade": _b("X58")}),
    "holy_lordship": _mode("barter", (0, 0, 0, 0), False, "none", ["kind", "labour"], False, False, True, {
        "mode": _b("X63", "X65"), "mint": _b("X66"), "wages": U, "tax": _b("X67"), "storehouse": U, "priceRules": U,
        "foreignCitizenTrade": U}),
    "shogunate": _mode("mixed", (0.2, 0.3, 0.7, 0.8), True, "kind", ["kind"], True, True, False, {
        "mode": _b("X29"), "mint": _b("X28"), "wages": _b("X30"), "tax": _b("S2", "X29"), "storehouse": _b("X33"),
        "priceRules": _b("X30", "X32"), "foreignCitizenTrade": _b("X32")}),
    "ecclesiastical_principality": _mode("mixed", (0.3, 0.4, 0.7, 0.8), True, "coin_kind", ["kind", "coin"], True, True, True, {
        "mode": _b("X69", "X71"), "mint": _b("X69", "S1"), "wages": _b("X71"), "tax": _b("S3", "X72"),
        "storehouse": _b("X70", "X71"), "priceRules": _b("X70", "X73"), "foreignCitizenTrade": _b("X69", "X72")}),
    "military_order_state": _mode("mixed", (0.4, 0.5, 0.7, 0.8), True, "coin", ["coin", "kind"], True, True, True, {
        "mode": _b("X74", "X77"), "mint": _b("X74", "X69"), "wages": _b("X77", "X78"), "tax": _b("X74"),
        "storehouse": _b("X79"), "priceRules": _b("X77"), "foreignCitizenTrade": _b("X76")}),
    "sultanate": _mode("mixed", (0.3, 0.4, 0.75, 0.85), True, "coin", ["kind", "coin"], False, True, True, {
        "mode": _b("X25"), "mint": _b("X23"), "wages": _b("S4", "S6"), "tax": _b("X25", "S2", "S5"), "storehouse": U,
        "priceRules": _b("X26"), "foreignCitizenTrade": _b("X25")}),
}

MODE_NAMES = {
    "coin": "Coin market", "barter": "Barter", "mixed": "Coin and kind", "rations": "Rations",
    "redistribution": "State redistribution",
}

# The reference item of each resource (design 8.1, D-E15): one resource unit is 16 of it. These are the goods joint
# projects have always valued units by, so project costs do not change.
REFERENCE_ITEMS = {
    "food": "minecraft:wheat", "wood": "minecraft:oak_log", "stone": "minecraft:cobblestone", "ore": "minecraft:coal",
    "goods": "minecraft:white_wool", "luxury": "minecraft:pumpkin_pie",
}

# Price and barter rules (design 8.2, 9.1, 9.2): game balance.
PRICE_RULES = {
    "default": {"barterFriction": 0.10, "weighedFriction": 0.02, "epsilon": 0.6, "floor": 0.5, "ceiling": 2.0,
                "coverDays": 7, "historyDays": 30, "spikeRatio": 1.5,
                "purchasingBeta": 1.5, "moraleWeight": 10, "shareRate": 0.5, "shareAbove": 1.2,
                "taxCoin": 0.10, "wagePerWorker": 0.05, "unpaidWagesStability": 2,
                "mintPerOreUnit": 0.25, "mintCap": 2, "mintBufferDays": 7, "emeraldsPerMineLevel": 0.10,
                "taxKind": 0.10, "labourShare": 0.20, "issueDays": 1, "adequacyFloor": 0.8,
                "adequacyFood": 3, "adequacyGoods": 1, "adequacyLuxury": 0.5},
    "controlled": {"barterFriction": 0.10, "weighedFriction": 0.02, "epsilon": 0.6, "floor": 0.5, "ceiling": 2.0,
                   "foodCeiling": 1.25, "coverDays": 7, "historyDays": 30, "spikeRatio": 1.5,
                   "purchasingBeta": 1.5, "moraleWeight": 10, "shareRate": 0.5, "shareAbove": 1.2,
                "taxCoin": 0.10, "wagePerWorker": 0.05, "unpaidWagesStability": 2,
                "mintPerOreUnit": 0.25, "mintCap": 2, "mintBufferDays": 7, "emeraldsPerMineLevel": 0.10,
                "taxKind": 0.10, "labourShare": 0.20, "issueDays": 1, "adequacyFloor": 0.8,
                "adequacyFood": 3, "adequacyGoods": 1, "adequacyLuxury": 0.5},
}


# Phase 4a part 2 (design 6, 20.9): raw ores the player's Coin Mint takes, each valued as the ingot it smelts into
# one to one (vanilla 1.21.1 recipes iron_ingot_from_smelting_raw_iron and copper_ingot_from_smelting_raw_copper,
# misode/mcmeta 1.21.1-data). Raw gold is left out: the table has no gold value to give it.
MINT_ORES = {"minecraft:raw_iron": "minecraft:iron_ingot", "minecraft:raw_copper": "minecraft:copper_ingot"}


# Phase 4b part 1 (design 5.1, 20.11): emerald country. The ten vanilla 1.21.1 biomes whose features list
# minecraft:ore_emerald (ground truth 4: worldgen/biome/<id>.json, misode/mcmeta 1.21.1-data). The server also marks any
# biome whose generation settings place an ore of #c:ores/emerald, so a pack's own emerald biomes need no entry here.
EMERALD_BIOMES = ["minecraft:cherry_grove", "minecraft:frozen_peaks", "minecraft:grove", "minecraft:jagged_peaks",
                  "minecraft:meadow", "minecraft:snowy_slopes", "minecraft:stony_peaks", "minecraft:windswept_forest",
                  "minecraft:windswept_gravelly_hills", "minecraft:windswept_hills"]
# Terralith biomes (ground truth 4: Terralith's GitHub branch 1.20 lists ore_emerald in the first ten; emerald_peaks has
# an emerald geode, not an ore feature, so the runtime scan would miss it). Terralith 2.6.2's own data is UNVERIFIED,
# so each is an optional tag entry ("required": false, minecraft-tag schema, schemastore.org): a missing biome is skipped.
EMERALD_BIOMES_OPTIONAL = ["terralith:alpine_grove", "terralith:blooming_plateau", "terralith:haze_mountain",
                           "terralith:painted_mountains", "terralith:rocky_mountains", "terralith:snowy_cherry_grove",
                           "terralith:stony_spires", "terralith:volcanic_crater", "terralith:volcanic_peaks",
                           "terralith:windswept_spires", "terralith:emerald_peaks"]


def valuation():
    """The shared valuation table: the emerald and every trade good at its base price (design 8.1)."""
    items = {"minecraft:emerald": 1.0}
    for _gid, (item, _resource, price) in sorted(C.TRADE_GOODS.items()):
        items[item] = price
    for raw, ingot in MINT_ORES.items():
        items[raw] = items[ingot]
    return {"items": items, "resources": REFERENCE_ITEMS}


# Phase 3b (design 10.2, D-E24): what a citizen buys at a Market stall as clothing and as luxury. Game choices: the
# spec names "leather and wool items" for clothing and "luxury goods"; MineColonies has no such tags.
CLOTHING_TAG = ["#minecraft:wool", "minecraft:leather_helmet", "minecraft:leather_chestplate", "minecraft:leather_leggings",
                "minecraft:leather_boots", "minecraft:leather"]
LUXURY_TAG = ["minecraft:cake", "minecraft:cookie", "minecraft:pumpkin_pie", "minecraft:honey_bottle", "#minecraft:candles",
              "minecraft:painting", "minecraft:flower_pot", "minecraft:book"]


def write(data, lang, write_json):
    tags = os.path.join(os.path.dirname(data), "tags", "item")
    write_json(os.path.join(tags, "clothing.json"), {"replace": False, "values": CLOTHING_TAG})
    write_json(os.path.join(tags, "luxury.json"), {"replace": False, "values": LUXURY_TAG})
    write_json(os.path.join(tags, "mint_ore.json"), {"replace": False, "values": list(MINT_ORES)})
    biome_tags = os.path.join(os.path.dirname(data), "tags", "worldgen", "biome")
    write_json(os.path.join(biome_tags, "emerald_biomes.json"), {"replace": False, "values": EMERALD_BIOMES
                                                                 + [{"id": b, "required": False} for b in EMERALD_BIOMES_OPTIONAL]})
    for gov, d in EXCHANGE_MODES.items():
        write_json(os.path.join(data, "exchange_modes", gov + ".json"), d)
    write_json(os.path.join(data, "valuations", "default.json"), valuation())
    for rid, d in PRICE_RULES.items():
        write_json(os.path.join(data, "price_rules", rid + ".json"), d)
    for mid, text in MODE_NAMES.items():
        lang[f"colonynations.economy.mode.{mid}"] = text
    lang.update(LANG)
    for cid, text in CATEGORIES.items():
        lang[f"colonynations.economy.category.{cid}"] = text
