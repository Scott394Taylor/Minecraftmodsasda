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
}


def write(data, lang, write_json):
    lang.update(LANG)
