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

# Phase 2 (docs/power/design.md sections 10 and 11). The four intelligence bands are spec 04 section 2.1's; every
# other number is game balance.
THREAT = {
    "coefficients": {"power": 0.30, "proximity": 0.25, "offense": 0.20, "intent": 0.25},
    "intelligence": {"none": 0.40, "envoys": 0.20, "trade": 0.15, "alliance": 0.05},
    "treatyIntelligence": {"alliance": "alliance", "trade_agreement": "trade"},
    "revisionDays": 10,
    "offense": {"mobilized": 0.9, "outposts": 0.1, "outpostsFull": 4},
    "proximityFallback": {"capitalWeight": 0.30, "capitalScale": 40},
    "intent": {
        "atWar": 1.0,
        "goals": {"territorial_expansion": 0.5, "raiding_and_tribute": 0.2, "hegemony": 0.2},
        "goalsAgainstWeaker": {"raiding_and_tribute": 0.6, "hegemony": 0.5},
        "warsOnYou": 0.3, "warsOnYouMax": 0.6,
        "warsOnOthers": 0.1, "warsOnOthersMax": 0.2,
        "aggressionDays": 100,
        "grievance": 0.1, "grievanceMax": 0.3,
        "distrust": 0.3,
        "hostileOpinion": 0.3,
        "ultimatum": 0.4,
        "religion": 0.0,
    },
    "levels": {"significant": 0.45, "severe": 0.65, "hysteresis": 0.03},
    "store": {"min": 0.40, "top": 5},
}

# Spec 04 section 2.1: "Paranoid leaders overestimate rivals; Ambitious leaders underestimate them. State each bias
# size." Leader traits are fictional (spec 01 section 1.4): the sizes are game design.
TRAIT_MODIFIERS = {
    "paranoid": {"kind": "leader", "perception": 0.20},
    "ambitious": {"kind": "leader", "perception": -0.15},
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
    # Phase 2: perception and threat
    "colonynations.power.intel.none": "guesswork (no contact)",
    "colonynations.power.intel.envoys": "envoys' reports",
    "colonynations.power.intel.trade": "traders' reports",
    "colonynations.power.intel.alliance": "allies' or spies' reports",
    "colonynations.power.threat.0": "low",
    "colonynations.power.threat.1": "significant",
    "colonynations.power.threat.2": "severe",
    "colonynations.power.reason.at_war": "at war with you",
    "colonynations.power.reason.goal": "aims at %1$s",
    "colonynations.power.reason.wars_on_you": "attacked you lately",
    "colonynations.power.reason.wars_on_others": "attacked others lately",
    "colonynations.power.reason.grievance": "you hold a grievance against it",
    "colonynations.power.reason.distrust": "broken trust",
    "colonynations.power.reason.hostile_opinion": "bad blood",
    "colonynations.power.reason.ultimatum": "an ultimatum to you",
    "colonynations.power.reason.religion": "religious friction",
    "colonynations.power.reason.none": "nothing hostile known",
    "colonynations.panel.stat_power_estimate": "Balance of Power about %1$s (%2$s to %3$s), from %4$s, error up to %5$s",
    "colonynations.panel.stat_power_estimate_pillar": "%1$s %2$s about %3$s (%4$s to %5$s)",
    "colonynations.panel.stat_power_estimate_trend": "Trend: %1$s",
    "colonynations.panel.stat_power_estimate_note": "Estimates only. Meeting a faction narrows the error to 20%, a trade agreement to 15%, an alliance to 5%.",
    "colonynations.panel.stat_threat_header": "Threats you perceive",
    "colonynations.panel.stat_threat": "%1$s: threat %2$s of 100, %3$s",
    "colonynations.panel.stat_threat_parts": "  power %1$s, proximity %2$s, offense %3$s, intent %4$s (each of 100)",
    "colonynations.panel.stat_threat_why": "  why: %1$s",
    "colonynations.panel.stat_threat_none": "No faction you know threatens you yet (worked out each dawn).",
    "colonynations.panel.stat_ranking_header": "World ranking by your estimates",
    "colonynations.panel.stat_ranking_exact": "%1$s. %2$s %3$s",
    "colonynations.panel.stat_ranking_row": "%1$s. %2$s about %3$s (%4$s to %5$s)",
    "colonynations.panel.stat_ranking_note": "Only factions you have met. Places follow the middle of each estimate.",
    "colonynations.command.power.threats": "Threats %1$s perceives on day %2$s:",
    "colonynations.command.power.threat_row": "  %1$s: %2$s (%3$s): power %4$s, proximity %5$s, offense %6$s, intent %7$s; %8$s, BoP seen as %9$s",
    "colonynations.command.power.threats_none": "%1$s perceives no saved threat.",
    "colonynations.command.power.perceive": "%1$s sees %2$s at about %3$s (%4$s to %5$s): %6$s, error up to %7$s, bias %8$s; true value %9$s.",
    "colonynations.command.power.perceive_none": "No estimate: %1$s has no Balance of Power yet.",
}


def write(data, lang, write_json):
    write_json(os.path.join(data, "bop_weights", "default.json"), BOP_WEIGHTS)
    write_json(os.path.join(data, "threat_coefficients", "default.json"), THREAT)
    for trait, d in TRAIT_MODIFIERS.items():
        write_json(os.path.join(data, "trait_modifiers", trait + ".json"), d)
    lang.update(LANG)
