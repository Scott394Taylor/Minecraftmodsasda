"""Balance of Power (Factions module 04, spec 04): bop_weights, threat_coefficients, trait_modifiers and
strategy_weights data and player-facing text.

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
        # Phase 3c (design section 14.5): spec 04 lists "vassals" in the diplomacy pillar. A vassal treaty includes an
        # alliance and counts like one for both sides; a tribute treaty like a trade agreement. Game balance.
        "vassal_treaty": 1.0, "tribute_treaty": 0.2,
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
    # Phase 3c: a lord and its vassal see each other as allies do; tribute missions as trade partners do (game balance)
    "treatyIntelligence": {"alliance": "alliance", "trade_agreement": "trade", "vassal_treaty": "alliance", "tribute_treaty": "trade"},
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
        "religion": 0.10,  # Religion Phase 5a (docs/religion/design.md 8.2): intent += 0.10 x min(1, friction f)
        # Phase 3b (design 13.7, Rule 9 "Opportunism risks coalitions against you"): game balance.
        "predatory": 0.3, "predatoryOthers": 0.1, "predatoryOthersMax": 0.2,
    },
    "levels": {"significant": 0.45, "severe": 0.65, "hysteresis": 0.03},
    "store": {"min": 0.40, "top": 5},
    # Phase 3 (design section 12): every number is game balance, except that the spec asks for hysteresis (3.1).
    "strategy": {
        "holdDays": 30, "sharpChange": 0.15, "switchMargin": 1.10,
        "weakFrom": 0.75, "weakFull": 0.90, "lowBop": 40,
        "hegemonyFrom": 1.5, "hegemonyFull": 3.0,
        # D-P40 (Scott 2026-12-07: "Add a runaway-leader rule"; spec 04 section 4 table): the 1.5x onset and 2.5x full
        # pull are game balance.
        "runawayFrom": 1.5, "runawayFull": 2.5,
        "neighbour": 0.30, "opportunityMin": 0.25, "partnerShare": 0.4, "falling": 0.5,
        "leaderMin": 0.6, "leaderMax": 1.6,
        # Phase 3b: spec 04 section 3 names the Raiding goal as a driver of Opportunist and the Hegemony goal of
        # Hegemonic; the size is game design (secondary goal: half).
        "goals": {"raiding_and_tribute": {"opportunist": 1.3}, "hegemony": {"hegemonic": 1.3}},
    },
    # Phase 3b (spec 04 section 4 and Rule 9; design section 13): what each strategy does and costs. Game balance, to be
    # tuned in Phase 4.
    "effects": {
        "war": {"opportunist": 10, "hegemonic": 8, "bandwagon": -15, "accommodate": -15, "seclusion": -5, "buck_pass": -5},
        "transition": 5, "transitionLow": 0.8, "transitionHigh": 1.25, "preyStanding": "neutral",
        "treaty": {"shared": 1.0, "aligned": 0.5, "protector": 0.5, "opposed": 1.0},
        "opinion": {"cap": 20, "rate": 0.5},
        "armament": {"balance": 1.0, "protector": 0.5, "seclusion": 0.5, "strength": 0.10, "need": 1.0, "upkeep": 0.2,
                     "unpaidStability": -3},
        "drive": {"offensive": 0.15, "seclusion": -0.15, "aligned": -0.05, "min": 0.8, "max": 1.2},
        "bandwagon": {"legitimacy": -5, "tributeDays": 30, "tributeShare": 0.05, "tributeMax": 20},
        # D-P40: factions balancing against the same target sign these one standing tier sooner (game balance).
        "coalition": {"minMembers": 2, "relief": ["defensive_pact", "alliance"]},
    },
}

# Spec 04 section 2.1: "Paranoid leaders overestimate rivals; Ambitious leaders underestimate them. State each bias
# size." Leader traits are fictional (spec 01 section 1.4): the sizes are game design.
#
# Phase 3 (spec 04 section 3.1, design section 12.3): "strategies" multiplies a strategy's score. The traits and the
# direction of each shift are the spec's "typical drivers" (section 3 table) and its two government-trait rules
# (Militaristic favours Balance by arming and Opportunist); the sizes are game design. Honor-bound is a rule, not a
# multiplier (it never breaks a treaty to change strategy; StrategyDay).
TRAIT_MODIFIERS = {
    "paranoid": {"kind": "leader", "perception": 0.20},
    "ambitious": {"kind": "leader", "perception": -0.15, "strategies": {"opportunist": 1.3, "hegemonic": 1.2}},
    "cautious": {"kind": "leader", "strategies": {"balance": 1.2, "bandwagon": 1.2, "opportunist": 0.8}},
    "wise": {"kind": "leader", "strategies": {"balance": 1.2}},
    "greedy": {"kind": "leader", "strategies": {"bandwagon": 1.2}},
    "cruel": {"kind": "leader", "strategies": {"opportunist": 1.3}},
    "militaristic": {"kind": "government", "strategies": {"balance": 1.3, "opportunist": 1.3}},
    "expansionist": {"kind": "government", "strategies": {"opportunist": 1.3, "hegemonic": 1.2}},
    "isolationist": {"kind": "government", "strategies": {"seclusion": 1.5, "buck_pass": 1.3}},
    "mercantile": {"kind": "government", "strategies": {"accommodate": 1.4}},
}

STRATEGIES = ["balance", "bandwagon", "buck_pass", "opportunist", "hegemonic", "seclusion", "accommodate"]

# Phase 3 (spec 04 section 3.1): strategy weights per government. A weight other than 1 is a historical claim and cites
# the Historical Basis appendix (docs/government/historical-basis.md): section 16 ("basis-strategies B<n>"), the goal
# sources of section 14 ("basis-goals G<n>"), or the government's own section. Scale as in section 14: 2.0 documented
# main behaviour, 1.5 secondary, partial or debated (labelled there), 0.5 documented opposition, 1 not documented.
B = "basis-strategies"
STRATEGY_WEIGHTS = {
    "monarchy": {
        "weights": {"hegemonic": 2.0, "balance": 1.5},
        "basis": {"hegemonic": ["basis-goals G3", B + " B8"], "balance": [B + " B9"]},
    },
    "jarldom": {
        "weights": {"opportunist": 2.0, "bandwagon": 1.5, "accommodate": 1.5},
        "basis": {"opportunist": ["basis-jarldom S7", "basis-goals G2", B + " B15"], "bandwagon": [B + " B7"],
                  "accommodate": ["basis-goals G2", "basis-jarldom S8"]},
    },
    "shogunate": {
        "weights": {"seclusion": 2.0, "bandwagon": 1.5, "accommodate": 1.5},
        "basis": {"seclusion": ["basis-shogunate S5"], "bandwagon": [B + " B4"], "accommodate": ["basis-shogunate S5"]},
    },
    "pharaonic_throne": {
        "weights": {"opportunist": 1.5, "accommodate": 1.5},
        "basis": {"opportunist": ["basis-pharaonic_throne S3", "basis-pharaonic_throne S6", B + " B14"],
                  "accommodate": [B + " B14"]},
    },
    "sapa_empire": {
        "weights": {"hegemonic": 2.0, "opportunist": 1.5},
        "basis": {"hegemonic": [B + " B6", "basis-goals G1"], "opportunist": [B + " B6"]},
    },
    "polis": {
        "weights": {"balance": 2.0, "hegemonic": 2.0, "opportunist": 1.5},
        "basis": {"balance": ["basis-goals G7"], "hegemonic": ["basis-goals G7"], "opportunist": [B + " B12"]},
    },
    "merchant_republic": {
        "weights": {"accommodate": 2.0, "balance": 1.5, "bandwagon": 1.5},
        "basis": {"accommodate": ["basis-merchant_republic S5", B + " B3"], "balance": [B + " B2", B + " B1"],
                  "bandwagon": [B + " B3"]},
    },
    "clan_chiefdom": {
        "weights": {"balance": 1.5, "bandwagon": 1.5, "opportunist": 1.5},
        "basis": {"balance": [B + " B10"], "bandwagon": [B + " B11"], "opportunist": ["basis-clan_chiefdom S4"]},
    },
    "holy_lordship": {
        "weights": {"hegemonic": 1.5, "bandwagon": 1.5, "balance": 1.5, "opportunist": 1.5},
        "basis": {"hegemonic": ["basis-goals G8"], "bandwagon": ["basis-goals G8"], "balance": ["basis-goals G8"],
                  "opportunist": ["basis-holy_lordship S5"]},
    },
    "ecclesiastical_principality": {
        "weights": {"balance": 1.5},
        "basis": {"balance": [B + " B13"]},
    },
    "mining_free_town": {
        "weights": {},
        "basis": {},
        "note": "UNVERIFIED: no foreign policy of the town itself is documented in the sources read (Historical Basis "
                "section 16); every strategy weighs 1 and the traits decide.",
    },
    "military_order_state": {
        "weights": {"opportunist": 2.0, "hegemonic": 1.5},
        "basis": {"opportunist": [B + " B16", "basis-military_order_state S3"],
                  "hegemonic": ["basis-military_order_state S1", "basis-military_order_state S2"]},
    },
    "sultanate": {
        "weights": {"hegemonic": 2.0, "opportunist": 2.0, "balance": 1.5, "accommodate": 1.5},
        "basis": {"hegemonic": ["basis-goals G4"], "opportunist": ["basis-goals G5"], "balance": [B + " B5"],
                  "accommodate": [B + " B5", B + " B3"]},
    },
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
    "colonynations.power.reason.predatory": "has designs on you",
    "colonynations.power.reason.predatory_others": "preys on others",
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
    # Phase 3: strategies
    "colonynations.power.strategy.balance": "Balance",
    "colonynations.power.strategy.bandwagon": "Bandwagon",
    "colonynations.power.strategy.buck_pass": "Buck-pass",
    "colonynations.power.strategy.opportunist": "Opportunist",
    "colonynations.power.strategy.hegemonic": "Hegemonic",
    "colonynations.power.strategy.seclusion": "Seclusion",
    "colonynations.power.strategy.accommodate": "Accommodate",
    "colonynations.power.strategy.protector": "Seek a protector",
    "colonynations.power.strategy.balance.toward": "balancing against you: looking for allies and arming",
    "colonynations.power.strategy.bandwagon.toward": "bandwagoning with you: ready to pay tribute or trade on your terms",
    "colonynations.power.strategy.buck_pass.toward": "leaving others to face you",
    "colonynations.power.strategy.opportunist.toward": "watching for a chance to strike while you are busy or weak",
    "colonynations.power.strategy.hegemonic.toward": "pressing you as the stronger side",
    "colonynations.power.strategy.seclusion.toward": "keeping to itself and fortifying",
    "colonynations.power.strategy.accommodate.toward": "seeking good relations with you",
    "colonynations.power.strategy.protector.toward": "seeking a protector against you",
    "colonynations.panel.stat_stance_header": "How others respond to you",
    "colonynations.panel.stat_stance": "%1$s: %2$s (since day %3$s)",
    "colonynations.panel.stat_stance_hidden": "%1$s has chosen a response to you; a trade agreement or better would tell you which.",
    "colonynations.panel.stat_stance_none": "No faction you know has chosen a response to you yet.",
    # Phase 3b: effects (design section 13)
    "colonynations.panel.stat_coalition": "Coalition against you: %1$s, bound by alliances (since day %2$s)",
    "colonynations.panel.stat_coalition_more": "Coalition against you: %1$s and %2$s more you have not met, bound by alliances (since day %3$s)",
    "colonynations.modifier.common_enemy": "Common enemy",
    "colonynations.ledger.tribute": "%1$s paid %3$s emeralds of tribute to %2$s.",
    "colonynations.ledger.coalition_formed": "A coalition of %2$s factions formed against %1$s.",
    "colonynations.command.power.stance": "  stance: armament %1$s, Legitimacy target %2$s, Stability target %3$s (unpaid upkeep), territory drive x%4$s",
    "colonynations.command.power.coalition_row": "%1$s against %2$s: %3$s (since day %4$s)",
    "colonynations.command.power.coalitions_none": "No balancing coalition at the last dawn.",
    "colonynations.command.power.strategies": "Strategies %1$s follows on day %2$s:",
    "colonynations.command.power.strategy_row": "  toward %1$s: %2$s, score %3$s, since day %4$s (threat %5$s, %6$s)",
    "colonynations.command.power.strategies_none": "%1$s follows no strategy: it feels no significant threat and sees no opportunity (or it is a player's faction).",
    "colonynations.command.power.strategy_explain": "%1$s toward %2$s: threat %3$s (%4$s), power %5$s, proximity %6$s, intent %7$s; chosen %8$s",
    "colonynations.command.power.strategy_score": "  %1$s: weight %2$s x traits %3$s x fit %4$s = %5$s",
    "colonynations.command.power.strategy_blocked": "  not open to it: %1$s",
    "colonynations.command.power.strategy_none": "%1$s chooses no strategy toward %2$s today.",
    # Phase 3c: treaties of submission (design section 14)
    "colonynations.reason.not_offered": "That is not agreed at the table: it comes only from a war or an ultimatum.",
    "colonynations.ledger.submitted": "%1$s became the vassal of %2$s (%3$s).",
    "colonynations.ledger.released": "%1$s was freed from %2$s at the demand of %3$s.",
    "colonynations.ledger.revolt": "%1$s rose against its lord %2$s and broke the %3$s.",
    "colonynations.ledger.tribute_paid": "%1$s paid %3$s emeralds of tribute to %2$s under the %4$s.",
    "colonynations.diplomacy.tribute_sent": "Tribute of %1$s %2$s is on its way to %3$s.",
    "colonynations.diplomacy.tribute_paid": "Your faction paid %1$s %2$s of tribute to %3$s from its treasury (%4$s were due).",
    "colonynations.gui.tribute_receive": "%1$s: they would pay you %2$s%% of their funds, at most %3$s emeralds, every %4$s days.",
    "colonynations.gui.tribute_pay": "%1$s: you would pay them %2$s%% of your faction's treasury, at most %3$s emeralds, every %4$s days.",
    "colonynations.panel.treaty_lord_you": "%1$s (they pay you tribute)",
    "colonynations.panel.treaty_lord_them": "%1$s (you pay them tribute)",
    "colonynations.command.power.submission": "  lord: %1$s; vassals: %2$s; tribute treaties as lord: %3$s, as payer: %4$s",
    "colonynations.command.power.pair_threat": "a threat",
    "colonynations.command.power.pair_opportunity": "an opportunity",
    "colonynations.command.power.pair_runaway": "a runaway leader",
}


def write(data, lang, write_json):
    write_json(os.path.join(data, "bop_weights", "default.json"), BOP_WEIGHTS)
    write_json(os.path.join(data, "threat_coefficients", "default.json"), THREAT)
    for trait, d in TRAIT_MODIFIERS.items():
        write_json(os.path.join(data, "trait_modifiers", trait + ".json"), d)
    for gov, d in STRATEGY_WEIGHTS.items():
        write_json(os.path.join(data, "strategy_weights", gov + ".json"), d)
    lang.update(LANG)
