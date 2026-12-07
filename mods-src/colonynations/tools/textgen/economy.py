"""Emerald Economy (Factions module 06, spec 06): player-facing text.

Phase 1a has only the admin command `/colonynations economy ...` (docs/economy/design.md sections 2 and 16). Later phases
add the Treasury window, exchange modes and valuations here.
"""

LANG = {
    "colonynations.command.economy.off": "Colony Nations is switched off.",
    "colonynations.command.economy.treasury": "%1$s on day %2$s: funds %3$s (treasury %4$s, capital purse %5$s), arrears %6$s, bankrupt: %7$s, income %8$s a day",
    "colonynations.command.economy.in": "In over the last %1$s days: %2$s",
    "colonynations.command.economy.out": "Out over the last %1$s days: %2$s",
    "colonynations.command.economy.none": "nothing",
    "colonynations.command.economy.yes": "yes",
    "colonynations.command.economy.no": "no",
    "colonynations.command.economy.supply": "Money supply on day %1$s: %2$s emeralds = baseline %3$s + created %4$s - destroyed %5$s + not yet booked %6$s (unexplained: %7$s)",
    "colonynations.command.economy.by": "Created: %1$s. Destroyed: %2$s",
    "colonynations.command.economy.log": "Last %1$s of %2$s transfers:",
    "colonynations.command.economy.row": "day %1$s: %2$s from %3$s to %4$s (%5$s) %6$s",
    "colonynations.command.economy.given": "%1$s emeralds to %2$s (admin): %3$s",
    "colonynations.command.economy.taken": "%1$s emeralds from %2$s (admin): %3$s",
    # Phase 1b: the Treasury page of the Government bookmark (design 2.5 and 14)
    "colonynations.economy.title": "Treasury",
    "colonynations.economy.menu": "Treasury: %1$s emeralds, owes %2$s",
    "colonynations.economy.note": "Your faction's emeralds are real items, kept in %1$s. They are counted only while that place is loaded. Nothing is taken from them unless you press Pay.",
    "colonynations.economy.storage.warehouse": "the capital colony's Warehouse",
    "colonynations.economy.storage.treasury_hut": "the capital's Treasury",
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
}

# Display names of the ledger's categories (economy/treasury/Category.java ids).
CATEGORIES = {
    "mined": "mining", "minted": "the mint", "town_income": "town income", "trade": "trade", "quest": "quests",
    "event": "events", "tax": "taxes", "wages": "wages", "tribute": "tribute", "reparations": "reparations",
    "ransom": "ransom", "gift": "gifts", "project": "joint projects", "charter": "charters", "mercenaries": "mercenaries",
    "bribe": "bribes", "compensation": "compensation", "outpost": "outposts", "upkeep": "upkeep",
    "construction": "construction", "companies": "hired companies", "janissaries": "Janissaries", "arrears": "arrears",
    "attrition": "attrition", "written_off": "written off", "plunder": "plunder", "admin": "admin", "other": "other",
    "religion": "religion",
}


def write(data, lang, write_json):
    lang.update(LANG)
    for cid, text in CATEGORIES.items():
        lang[f"colonynations.economy.category.{cid}"] = text
