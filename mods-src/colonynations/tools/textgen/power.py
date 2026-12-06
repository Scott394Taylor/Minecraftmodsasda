"""Balance of Power (Factions module 04, spec 04): bop_weights data and player-facing text.

Every number here is game balance (docs/power/design.md), except the treaty order, which follows spec 04 section 1.1
("Alliance > Defensive Pact > Non-Aggression > Trade").
"""
import os

BOP_WEIGHTS = {
    "weights": {"military": 0.40, "diplomacy": 0.25, "economics": 0.35},
    "latentShare": 0.5,
    "treatyWeights": {
        "alliance": 1.0, "defensive_pact": 0.7, "marriage_alliance": 0.5, "non_aggression": 0.3,
        "trade_agreement": 0.2, "research_exchange": 0.15, "open_borders": 0.1,
    },
    "guard": {
        "armorStep": 0.1, "weaponStep": 0.1, "referenceArmor": 3, "referenceWeapon": 2, "referenceLevel": 20,
        "researchStep": 0.02, "qualityMin": 0.5, "qualityMax": 2.0,
    },
    "warRecord": {"days": 100, "perWin": 0.1, "perLoss": 0.1, "perOccupied": 0.05, "min": 0.7, "max": 1.3},
    "naval": 1.1,
    "trend": {"days": 30, "threshold": 5.0},
}

LANG = {
    "colonynations.power.military": "Military",
    "colonynations.power.diplomacy": "Diplomacy",
    "colonynations.power.economics": "Economics",
    "colonynations.power.trend.rising": "rising",
    "colonynations.power.trend.falling": "falling",
    "colonynations.power.trend.stable": "steady",
    "colonynations.panel.stat_power_header": "Balance of Power",
    "colonynations.panel.stat_power": "Balance of Power %1$s of 100, rank %2$s of %3$s, %4$s (%5$s over %6$s days)",
    "colonynations.panel.stat_power_pillar": "%1$s %2$s %3$s (could field %4$s, fields now %5$s)",
    "colonynations.panel.stat_power_none": "Balance of Power: not measured yet (it is worked out each dawn)",
    "colonynations.panel.stat_power_hidden": "Balance of Power: only known for your own faction and your allies",
    "colonynations.panel.stat_power_note": "Each pillar compares this faction with every other faction: 100 is the strongest in the world.",
    "colonynations.command.power.header": "Balance of Power on day %1$s (%2$s factions; weights military %3$s, diplomacy %4$s, economics %5$s):",
    "colonynations.command.power.row": "%1$s. %2$s: %3$s (military %4$s, diplomacy %5$s, economics %6$s), %7$s %8$s",
    "colonynations.command.power.none": "No Balance of Power yet: it is worked out each dawn, or now with /colonynations power now.",
    "colonynations.command.power.unknown": "No Balance of Power for %1$s.",
    "colonynations.command.power.faction": "%1$s: %2$s of 100, rank %3$s of %4$s on day %5$s; trend %6$s over %7$s days (%8$s).",
    "colonynations.command.power.pillar": "  %1$s %2$s: latent %3$s, mobilized %4$s",
    "colonynations.command.power.input": "    %1$s: %2$s raw, %3$s of 100",
    "colonynations.command.power.now": "Balance of Power worked out for %1$s factions in %2$s ms.",
    "colonynations.command.power.off": "Balance of Power is switched off (config power.enabled).",
}


def write(data, lang, write_json):
    write_json(os.path.join(data, "bop_weights", "default.json"), BOP_WEIGHTS)
    lang.update(LANG)
