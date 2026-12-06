"""Government Phase 4 (spec 01 section 3.4): casus belli, war goals and peace terms.

These are game rules, not historical claims: the spec names the casus belli sources (border disputes, broken treaties,
insults, raids, claims), the war goals and the peace terms. Numbers are game balance (design section 18). Entries whose
mechanics belong to a later module are written with "available": false and the module that brings them, so the data
is complete and nothing pretends to work before it does.
"""

import os

# id: (name, description, days it lasts, justification 0..1, war goals it justifies, where it comes from)
CASUS_BELLI = {
    "border_dispute": ("Border dispute", "Their people clashed with ours on the border.", 120, 0.6,
                       ["tribute", "humiliation", "border_settlement"], ["incident:border_skirmish"]),
    "broken_treaty": ("Broken treaty", "They broke a treaty they signed with us.", 180, 1.0,
                      ["tribute", "resource_concession", "humiliation"], ["treaty_broken"]),
    "insult": ("Insult", "Their court insulted ours.", 60, 0.3, ["humiliation"], ["incident:insult"]),
    "raid": ("Raid", "Raiders from their lands struck ours.", 90, 0.7,
             ["tribute", "resource_concession", "humiliation"], ["incident:raid_blamed"]),
    # No source yet: settlements change hands only with Territory (03), Outposts (05) and Capitals (08).
    "claim": ("Claim", "They hold a settlement that was ours.", 365, 0.8, ["border_settlement", "capture_capital"], ["settlement_lost"]),
}

# id: (name, description, value V, war score needed in peace, peace term, available, module that brings it)
WAR_GOALS = {
    "tribute": ("Tribute", "They pay a share of their treasury.", 40, 25, "tribute", True, None),
    "resource_concession": ("Resource concession", "They hand over goods from their stores.", 35, 20, "reparations", True, None),
    "humiliation": ("Humiliation", "They lose Legitimacy and Influence before the world.", 30, 15, "humiliation", True, None),
    "border_settlement": ("Border settlement", "A disputed border or outpost changes hands.", 50, 40, "cede_settlement", False,
                          "Territory borders (03) and Outposts (05)"),
    "capture_capital": ("Capture of the capital", "Their capital falls to us.", 80, 60, "cede_settlement", False,
                        "Capital Settlements (08)"),
    "vassalization": ("Vassalization", "They become our vassal.", 90, 75, "vassal_treaty", False, "vassal treaties (Balance of Power, 04)"),
    "release_vassal": ("Release of a vassal", "They free a vassal of theirs.", 40, 30, "release_vassal", False,
                       "vassal treaties (Balance of Power, 04)"),
}

# id: (name, description, acceptance cost, effects, available, module that brings it)
PEACE_TERMS = {
    "white_peace": ("White peace", "Both sides go home; nothing changes hands.", 0, {}, True, None),
    "tribute": ("Tribute", "The loser pays a fifth of its treasury.", 20, {"treasuryShare": 0.2}, True, None),
    "reparations": ("Reparations", "The loser hands over a fifth of its capital's stores.", 25, {"stockShare": 0.2}, True, None),
    "humiliation": ("Humiliation", "The loser loses Legitimacy and Influence; the winner gains Legitimacy.", 15,
                    {"loserLegitimacy": -10, "loserInfluence": -20, "winnerLegitimacy": 5}, True, None),
    "cede_settlement": ("Cede a settlement", "A settlement changes hands.", 40, {}, False, "Outposts (05) and Capital Settlements (08)"),
    "vassal_treaty": ("Vassal treaty", "The loser swears fealty.", 60, {}, False, "vassal treaties (Balance of Power, 04)"),
    "release_vassal": ("Release a vassal", "The loser frees a vassal.", 30, {}, False, "vassal treaties (Balance of Power, 04)"),
    "prisoner_exchange": ("Prisoner exchange", "Captives go home on both sides.", 0, {}, False, "captives (Government Phase 7)"),
    "ransom": ("Ransom", "Captives are ransomed for emeralds.", 10, {}, False, "captives (Government Phase 7)"),
}

LANG = {
    "colonynations.war.at_war": "At war with %1$s since day %2$s: war score %3$s, goal %4$s, casus belli %5$s",
    "colonynations.war.truce": "Truce with %1$s until day %2$s",
    "colonynations.war.none": "None",
    "colonynations.war.no_cb": "none (an unjustified war)",
    "colonynations.war.score_ours": "%1$s in our favour",
    # Why a declaration was not allowed (Wars.check)
    "colonynations.war.refused.disabled": "War is turned off in the server config.",
    "colonynations.war.refused.player": "Wars that involve a player's faction come in a later phase.",
    "colonynations.war.refused.invalid": "That faction cannot go to war with that one.",
    "colonynations.war.refused.at_war": "They are already at war.",
    "colonynations.war.refused.truce": "A truce between them is still running.",
    "colonynations.war.refused.honour_treaty": "Their ruler keeps their word: a treaty binds them.",
    "colonynations.war.refused.honour_no_cb": "An honor-bound government does not go to war without a casus belli.",
    "colonynations.war.refused.busy": "They already fight a war they started.",
    "colonynations.war.refused.limit": "Too many wars are already being fought.",
    "colonynations.war.refused.cancelled": "Another mod stopped this war.",
    "colonynations.war.refused.goal": "That war goal is not available.",
    # News for players who know both sides
    "colonynations.news.war_declared": "%1$s has declared war on %2$s (casus belli: %3$s; goal: %4$s).",
    "colonynations.news.ultimatum_accepted": "%2$s gave in to an ultimatum from %1$s (%3$s).",
    "colonynations.news.siege_won": "%1$s took %3$s from %2$s after a siege.",
    "colonynations.news.siege_lost": "%2$s held %3$s against a siege by %1$s.",
    "colonynations.news.battle": "%1$s fought %2$s in the field; %3$s won.",
    "colonynations.news.liberated": "%2$s won back %3$s from %1$s.",
    "colonynations.news.peace": "%1$s and %2$s made peace: %3$s.",
    "colonynations.ledger.news.war_declared": "%1$s declared war on %2$s.",
    "colonynations.ledger.news.peace": "%1$s and %2$s made peace: %3$s.",
    "colonynations.ledger.news.ultimatum_accepted": "%2$s gave in to an ultimatum from %1$s.",
    # Opinion modifiers
    "colonynations.modifier.at_war": "At war",
    "colonynations.modifier.war": "A recent war",
    "colonynations.modifier.aggression": "Started a war without a casus belli",
    "colonynations.modifier.war_on_ally": "Fought our ally",
    # Faction history
    "colonynations.faction.history.war": "War with %1$s (casus belli: %2$s)",
    "colonynations.faction.history.peace": "Peace with %1$s: %2$s",
    "colonynations.faction.history.ultimatum": "An ultimatum between us and %1$s was met: %2$s",
    # Council reason (Ministries: the Marshal's need when at war)
    "colonynations.council_reason.war": "we are at war",
    # Command
    "colonynations.command.war.header": "%1$s war(s) running, %2$s grievance(s), %3$s truce(s)",
    "colonynations.command.war.line": "%1$s vs %2$s since day %3$s: war score %4$s, goal %5$s, %6$s battle(s), %7$s settlement(s) occupied",
    "colonynations.command.war.addons": "War addons found: %1$s",
}


def write(data, lang, write_json):
    """Writes casus_belli/, war_goals/ and peace_terms/ and their lang keys (called by gen_content)."""
    for gid, (name, desc, value, score, term, available, needs) in WAR_GOALS.items():
        assert term in PEACE_TERMS, f"war goal {gid}: unknown term {term}"
        body = {"value": value, "minScore": score, "term": term, "available": available}
        if needs:
            body["needs"] = needs
        write_json(os.path.join(data, "war_goals", gid + ".json"), body)
        lang[f"colonynations.war_goal.{gid}"] = name
        lang[f"colonynations.war_goal.{gid}.desc"] = desc
    for cid, (name, desc, days, justification, goals, sources) in CASUS_BELLI.items():
        for g in goals:
            assert g in WAR_GOALS, f"casus belli {cid}: unknown goal {g}"
        write_json(os.path.join(data, "casus_belli", cid + ".json"),
                   {"days": days, "justification": justification, "goals": goals, "sources": sources})
        lang[f"colonynations.casus_belli.{cid}"] = name
        lang[f"colonynations.casus_belli.{cid}.desc"] = desc
    for tid, (name, desc, cost, effects, available, needs) in PEACE_TERMS.items():
        body = {"cost": cost, "effects": effects, "available": available}
        if needs:
            body["needs"] = needs
        write_json(os.path.join(data, "peace_terms", tid + ".json"), body)
        lang[f"colonynations.peace_term.{tid}"] = name
        lang[f"colonynations.peace_term.{tid}.desc"] = desc
    lang.update(LANG)
