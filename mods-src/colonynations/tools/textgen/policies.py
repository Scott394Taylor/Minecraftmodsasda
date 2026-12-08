"""Government module 01, Phase 2: policies, succession outcomes and the Government tab's policy texts.

Writes policies/*.json and their lang keys (called by gen_content.py). Design: docs/government/design.md sections 11
to 13. A unique policy is a historical claim and cites its government's Historical Basis section; shared policies are
game mechanics and make no historical claim (spec 00 Rule 1).

Effects: stability, legitimacy, authority, warSupport shift the stat's target (points); influence is points per day;
morale shifts a simulated town's morale target; production, build and consumption are fractions added to 1 for a
simulated town's output, construction speed and food use. Goals: how much an AI faction with that goal wants it.
"""

# Which council ministry handles a shared policy when the player delegates (docs/government/design.md section 14).
# A game-design assignment by subject (taxes and trade to the treasury, borders to diplomacy, ...), not a historical
# claim. A government's unique policy belongs to the sovereign ("leader") and is never delegated.
MINISTRY = {
    "light_taxes": "steward", "heavy_taxes": "steward", "rationing": "steward", "open_markets": "steward",
    "protectionism": "steward", "conscription": "marshal", "public_works": "works", "festival_calendar": "spiritual",
    "open_borders": "envoy", "closed_borders": "envoy",
}

# id: (name, description, government or None, group or None, effects, goals, basis or None)
POLICIES = {
    # ---------------------------------------------------------------- shared pool (game mechanics)
    "light_taxes": ("Light Taxes", "Taxes are kept low: people are content, the treasury fills slowly.", None, "tax",
                    {"stability": 4, "morale": 5, "influence": -0.3}, {"civic_prestige": 0.5, "homeland_defense": 0.3}, None),
    "heavy_taxes": ("Heavy Taxes", "Taxes are raised: more for the state, less goodwill.", None, "tax",
                    {"stability": -6, "legitimacy": -2, "morale": -6, "influence": 0.6},
                    {"hegemony": 1.0, "territorial_expansion": 0.5, "monumental_legacy": 0.5}, None),
    "rationing": ("Rationing", "Food is handed out in fixed shares, so stores last longer.", None, None,
                  {"consumption": -0.2, "morale": -6}, {"provisioning_and_infrastructure": 0.5, "self_sufficient_seclusion": 0.5}, None),
    "conscription": ("Conscription", "Able-bodied people are called up for service.", None, None,
                     {"warSupport": 10, "production": -0.05, "morale": -3},
                     {"raiding_and_tribute": 1.0, "homeland_defense": 1.0, "territorial_expansion": 0.5, "hegemony": 0.5}, None),
    "open_markets": ("Open Markets", "Foreign merchants trade freely.", None, "trade",
                     {"production": 0.05, "influence": 0.3, "stability": -2},
                     {"maritime_commerce": 1.5, "civic_prestige": 0.5, "mineral_wealth": 0.5}, None),
    "protectionism": ("Protectionism", "Home crafts are shielded from foreign goods.", None, "trade",
                      {"stability": 3, "production": -0.03}, {"self_sufficient_seclusion": 1.5, "homeland_defense": 0.5}, None),
    "public_works": ("Public Works", "Builders come first in every plan.", None, None,
                     {"build": 0.25, "production": -0.05},
                     {"monumental_legacy": 1.5, "provisioning_and_infrastructure": 1.0, "civic_prestige": 0.5}, None),
    "festival_calendar": ("Festival Calendar", "Regular feasts and festivals lift spirits.", None, None,
                          {"morale": 6, "stability": 3, "influence": -0.2}, {"civic_prestige": 1.0, "faith_propagation": 0.5}, None),
    "open_borders": ("Open Borders", "Travellers and settlers come and go freely.", None, "borders",
                     {"influence": 0.4, "stability": -2},
                     {"maritime_commerce": 0.5, "territorial_expansion": 0.5, "faith_propagation": 1.0}, None),
    "closed_borders": ("Closed Borders", "Strangers are turned back at the border.", None, "borders",
                       {"stability": 3, "influence": -0.3, "warSupport": 3},
                       {"self_sufficient_seclusion": 1.5, "homeland_defense": 1.0}, None),
    # ---------------------------------------------------------------- unique (historical, cited)
    "royal_decrees": ("Royal Decrees", "The ruler governs by decree, issued under the Chancellor's seal.", "monarchy", None,
                      {"authority": 8, "legitimacy": 2}, {"hegemony": 0.5}, "basis-monarchy S2"),
    "raiding_trading_season": ("Raiding and Trading Season", "Between sowing and harvest, crews sail out to raid and trade.",
                               "jarldom", None, {"warSupport": 8, "influence": 0.3, "production": -0.03},
                               {"raiding_and_tribute": 1.0, "maritime_commerce": 0.5}, "basis-jarldom S8; basis-jarldom S7"),
    "alternate_attendance": ("Alternate Attendance", "Lords of the other settlements spend part of each year at the capital.",
                             "shogunate", None, {"stability": 8, "influence": -0.3}, {"self_sufficient_seclusion": 0.5}, "basis-shogunate S1"),
    "inundation_corvee": ("Inundation Corvée", "In the flood season, crews paid in rations work on the great works.",
                          "pharaonic_throne", None, {"build": 0.5, "consumption": 0.15}, {"monumental_legacy": 1.0},
                          "basis-pharaonic_throne S3; basis-pharaonic_throne S4"),
    "labour_tribute": ("Labour Tribute", "Households owe turns of work on state projects.", "sapa_empire", None,
                       {"build": 0.3, "production": 0.05, "morale": -3}, {"provisioning_and_infrastructure": 1.0}, "basis-sapa_empire S1"),
    "liturgies": ("Liturgies", "Wealthy citizens pay for public works and festivals.", "polis", None,
                  {"build": 0.2, "legitimacy": 3, "influence": 0.2}, {"civic_prestige": 1.0}, "basis-polis S4"),
    "state_convoys": ("State Convoys", "Merchant galleys sail in state-run convoys on set routes.", "merchant_republic", None,
                      {"production": 0.08, "influence": 0.4}, {"maritime_commerce": 1.0}, "basis-merchant_republic S5"),
    "fosterage": ("Fosterage", "Children are raised in allied households, binding the kin groups together.", "clan_chiefdom", None,
                  {"stability": 4, "influence": 0.3}, {"homeland_defense": 0.5}, "basis-clan_chiefdom S4"),
    "monument_records": ("Monument Records", "Reigns and victories are carved on monuments for all to see.", "holy_lordship", None,
                         {"legitimacy": 6, "build": 0.1}, {"monumental_legacy": 1.0}, "basis-holy_lordship S5"),
    "tithes": ("Tithes", "A tenth of the yield goes to the church and its lord.", "ecclesiastical_principality", None,
               {"influence": 0.4, "legitimacy": 2, "morale": -2}, {"faith_propagation": 1.0}, "basis-ecclesiastical_principality S3"),
    "mining_freedom": ("Mining Freedom", "Anyone may stake a claim, owing the town a share of the ore.", "mining_free_town", None,
                       {"production": 0.1, "stability": -2}, {"mineral_wealth": 1.0}, "basis-mining_free_town S5"),
    "recruitment": ("Recruitment", "New members are recruited from abroad.", "military_order_state", None,
                    {"warSupport": 8, "stability": 2}, {"territorial_expansion": 0.5}, "basis-military_order_state S1"),
    "janissary_corps": ("Janissary Corps", "Salaried elite infantry, loyal while they are paid.", "sultanate", None,
                        {"warSupport": 8, "authority": 5, "influence": -0.4}, {"hegemony": 0.5}, "basis-sultanate S4"),
}

EFFECT_TEXT = {
    "stability": "Stability", "legitimacy": "Legitimacy", "authority": "Authority", "warSupport": "War Support",
}

SUCCESSION_OUTCOMES = {
    "heir": "the heir took the throne",
    "heir_confirmed": "the heir succeeded, confirmed by the throne",
    "contested": "the succession was contested",
    "no_heir": "no heir had been named: a succession crisis",
    "thing_confirmed": "the Thing confirmed the successor",
    "elected": "elected",
    "reelected": "elected again",
    "council_choice": "chosen by the council",
    "princes": "the princes contested the throne",
}

LANG = {
    "colonynations.policy_change.adopted": "adopted",
    "colonynations.policy_change.repealed": "repealed",
    "colonynations.policy_change.rejected": "rejected by the council",
    "colonynations.faction.history.policy": "Policy %1$s %2$s",
    "colonynations.faction.history.succession": "New ruler %1$s: %2$s",
    "colonynations.faction.history.heir": "%1$s was named heir",
    # Government tab (rows built on the server)
    "colonynations.gov.menu.policies": "Policies (%1$s of %2$s)",
    "colonynations.gov.title.policies": "Policies",
    "colonynations.gov.policies.slots": "Slots: %1$s at Town Hall level %2$s. Influence: %3$s (+%4$s a day).",
    "colonynations.gov.policies.approval": "With Authority %1$s, %2$s",
    "colonynations.gov.policies.decree": "you decree policies at once (Authority 60 or more).",
    "colonynations.gov.policies.vote": "the council votes on each policy: %1$s%% approval (0.5 + (Legitimacy - 50) / 100 + (Stability - 50) / 200).",
    "colonynations.gov.policies.adopted": "In force",
    "colonynations.gov.policies.available": "Can be adopted",
    "colonynations.gov.policies.none": "No policy in force.",
    "colonynations.gov.policies.row": "%1$s: %2$s",
    "colonynations.gov.policies.cost": "Cost %1$s Influence",
    "colonynations.gov.policies.unique": "%1$s (unique to your government)",
    "colonynations.gov.policies.group": "replaces %1$s",
    "colonynations.gov.policies.adopt": "Adopt",
    "colonynations.gov.policies.repeal": "Repeal",
    "colonynations.gov.policies.basis": "Source: %1$s",
    "colonynations.gov.policy.result.adopted": "The council approved %1$s.",
    "colonynations.gov.policy.result.decreed": "%1$s is decreed.",
    "colonynations.gov.policy.result.rejected": "The council rejected %1$s; half the Influence is returned. It can be put again in 10 days.",
    "colonynations.gov.policy.result.unknown": "No such policy.",
    "colonynations.gov.policy.result.not_allowed": "Your government cannot adopt %1$s.",
    "colonynations.gov.policy.result.already": "%1$s is already in force.",
    "colonynations.gov.policy.result.no_slot": "No free policy slot: repeal one first or raise the Town Hall.",
    "colonynations.gov.policy.result.no_influence": "Not enough Influence for %1$s.",
    "colonynations.gov.policy.result.cooldown": "The council rejected %1$s recently; try again later.",
    "colonynations.gov.policy.result.no_government": "Choose a government first.",
    "colonynations.gov.policy.result.repealed": "%1$s is repealed.",
    "colonynations.gov.policy.off": "Policies are switched off in the server config.",
    "colonynations.gov.support": "Popular Support %1$s (from colony happiness); Stability target %2$s",
    "colonynations.gov.heir": "Heir: %1$s",
    "colonynations.gov.heir_none": "No heir named yet",
    "colonynations.gov.last_succession": "Last succession: %1$s",
    "colonynations.gov.mode": "Mode: %1$s",
    "colonynations.gov.mode.divine_kingship": "Divine Kingship",
    "colonynations.gov.mode.council_rule": "Council Rule",
    # Admin command
    "colonynations.command.government.header": "%1$s (%2$s): Stability %3$s, Legitimacy %4$s, Authority %5$s, War Support %6$s, Influence %7$s",
    "colonynations.command.government.targets": "  Targets: Stability %1$s, Legitimacy %2$s, Authority %3$s, War Support %4$s; Popular Support %5$s",
    "colonynations.command.government.policies": "  Policies (%1$s of %2$s slots): %3$s",
    "colonynations.command.government.succession": "  Succession: %1$s. Heir: %2$s. Last: %3$s",
    "colonynations.command.government.off": "Government is switched off in the server config.",
    "colonynations.command.government.delegation": "  Delegation: %1$s. Influence reserve %2$s. Advice: %3$s",
    "colonynations.gov.policies.towns_note": "Morale, output, building speed and food use apply in simulated towns only; in your colonies a policy changes the government's stats and Influence.",
    # Player delegation (spec 01 section 4; design section 14)
    "colonynations.gov.menu.delegation": "Delegation",
    "colonynations.gov.title.delegation": "Delegation",
    "colonynations.gov.delegation.note": "Each ministry handles its own policies. Advisory: it proposes and you decide. Delegated: it acts while you are online, or while a Regent holds the leader's seat, and keeps the Influence reserve. Autonomous: it acts on its own. Your government's unique policy is always yours to decide.",
    "colonynations.gov.delegation.row": "%1$s (%2$s): %3$s",
    "colonynations.gov.delegation.closed": "%1$s: opens at Town Hall level %2$s",
    "colonynations.gov.delegation.vacant": "%1$s: seat vacant, the ministry does nothing",
    "colonynations.gov.delegation.change": "Change",
    "colonynations.gov.delegation.note_single": "Each ministry handles its own policies. Advisory: it proposes and you decide. Delegated: it acts for you and keeps the Influence reserve. Autonomous: it acts on its own. Your government's unique policy is always yours to decide.",
    "colonynations.gov.delegation.reserve": "Influence reserve for Delegated ministries: %1$s",
    "colonynations.gov.delegation.regent": "Regent: %1$s",
    "colonynations.gov.delegation.no_regent": "No Regent: Delegated ministries wait while you are offline",
    "colonynations.gov.delegation.set": "%1$s is now %2$s.",
    "colonynations.gov.delegation.reserve_set": "Influence reserve set to %1$s.",
    "colonynations.delegation.advisory": "Advisory",
    "colonynations.delegation.delegated": "Delegated",
    "colonynations.delegation.autonomous": "Autonomous",
    # Advisor feed
    "colonynations.gov.advice.title": "Advisor feed",
    "colonynations.gov.advice.none": "No advice yet. Ministries review their policies every 10 days.",
    "colonynations.gov.advice.propose": "Day %1$s, %2$s proposes %3$s: %4$s",
    "colonynations.gov.advice.adopt": "Day %1$s, %2$s adopted %3$s: %4$s",
    "colonynations.gov.advice.rejected": "Day %1$s, %2$s put %3$s to the council, which rejected it: %4$s",
    "colonynations.gov.advice.reason.stability": "Stability is %1$s (below 40)",
    "colonynations.gov.advice.reason.legitimacy": "Legitimacy is %1$s (below 40)",
    "colonynations.gov.advice.reason.authority": "Authority is %1$s (below 40)",
    "colonynations.gov.advice.reason.warSupport": "War Support is %1$s (below 40)",
}


def _sign(v):
    return ("+" if v > 0 else "") + (str(int(v)) if float(v).is_integer() else str(v))


def effects_text(effects):
    """Plain-English summary of a policy's effects, built from the numbers so it always matches the data."""
    parts = []
    for k in ("stability", "legitimacy", "authority", "warSupport"):
        if k in effects:
            parts.append(f"{EFFECT_TEXT[k]} {_sign(effects[k])}")
    if "influence" in effects:
        parts.append(f"Influence {_sign(effects['influence'])} a day")
    if "morale" in effects:
        parts.append(f"morale {_sign(effects['morale'])} in its towns")
    for k, word in (("production", "output"), ("build", "building speed"), ("consumption", "food use")):
        if k in effects:
            parts.append(f"{word} {_sign(round(effects[k] * 100))}% in its towns")
    return ", ".join(parts)


def write(data, lang, write_json):
    """Writes policies/ and the Phase 2 lang keys (called by gen_content)."""
    import os
    for pid, (name, desc, gov, group, effects, goals, basis) in POLICIES.items():
        body = {"effects": effects, "cost": 20, "goals": goals, "ministry": MINISTRY.get(pid, "leader") if not gov else "leader"}
        if gov:
            body["government"] = gov
            body["basis"] = basis
        if group:
            body["group"] = group
        write_json(os.path.join(data, "policies", pid + ".json"), body)
        lang[f"colonynations.policy.{pid}"] = name
        lang[f"colonynations.policy.{pid}.desc"] = desc
        lang[f"colonynations.policy.{pid}.effects"] = effects_text(effects)
    for oid, text in SUCCESSION_OUTCOMES.items():
        lang[f"colonynations.succession_outcome.{oid}"] = text
    lang.update(LANG)
