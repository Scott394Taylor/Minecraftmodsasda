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
    # No source yet: Outposts Phase 5a raises it from settlement_lost (a settlement ceded in a peace, war/Cession).
    # Capitals Phase 2: capture_capital is justified by this claim, and (D-C28, Scott 2026-12-07) also without any
    # casus belli as a war of conquest (war/Wars.NO_CB_GOALS).
    "claim": ("Claim", "They hold a settlement that was ours.", 365, 0.8, ["border_settlement", "capture_capital"], ["settlement_lost"]),
    # Religion Phase 5a part 2 (docs/religion/design.md 8.3 and 21): no source; granted by religion/HolyWars only, renewed
    # each day while it holds, for the governments whose model documents religiously sanctioned war (tradition data holyWar).
    "holy_war": ("Holy war", "Their faith differs from ours, and a religious incident or our co-religionists under their "
                 "rule give religious sanction for war.", 30, 0.8, ["humiliation", "tribute", "border_settlement"], []),
    # Spec 10 Phase 5 part 1 (docs/overhaul/design.md 8.4 and 8.5): no source; granted by overhaul/diplomacy only, and only
    # while overhaul.diplomacy is on. formal_war: a denouncement that has run 10 days (it lasts while the denouncement
    # does); grievances: a grievance score of 60 or more, renewed each day while it holds (a war declared with it costs the
    # victim no Reliability). Game rules, not a historical claim.
    "formal_war": ("Formal war", "We denounced them before the world, and the time to make amends has passed.", 20, 0.6,
                   ["tribute", "resource_concession", "humiliation", "border_settlement"], []),
    "grievances": ("Grievances", "They have wronged us too often to be forgiven.", 10, 0.9,
                   ["tribute", "resource_concession", "humiliation", "border_settlement"], []),
    # Spec 10 Phase 5 part 2b (docs/overhaul/design.md 8.6 and 8.10): no source; granted by overhaul/diplomacy/Promises
    # only, when a promise is broken. Game rule, not a historical claim.
    "broken_promise": ("Broken promise", "They broke a promise they made to us.", 120, 0.8,
                       ["tribute", "resource_concession", "humiliation", "border_settlement"], []),
}

# id: (name, description, value V, war score needed in peace, peace term, available, module that brings it)
WAR_GOALS = {
    "tribute": ("Tribute", "They pay a share of their treasury.", 40, 25, "tribute", True, None),
    "resource_concession": ("Resource concession", "They hand over goods from their stores.", 35, 20, "reparations", True, None),
    "humiliation": ("Humiliation", "They lose Legitimacy and Influence before the world.", 30, 15, "humiliation", True, None),
    # Outposts Phase 5a (docs/outposts/design.md 10.4): the loser's outpost nearest the winner changes faction
    # (war/Cession); between AI factions only, outposts without a real colony only until 5a part 2.
    "border_settlement": ("Border settlement", "A disputed border or outpost changes hands.", 50, 40, "cede_settlement", True, None),
    # Capitals Phase 2 (docs/capitals/design.md 15.3): the loser's capital, or the capital the winner captured in the
    # war, changes faction (war/Cession); between AI factions only, never the loser's last settlement.
    "capture_capital": ("Capture of the capital", "Their capital falls to us.", 80, 60, "cede_settlement", True, None),
    # Balance of Power Phase 3c (docs/power/design.md section 14.4): allowed with any casus belli the attacker holds or
    # none (war/Wars.SUBMISSION_GOALS), within the rules of war/Wars#submissionRefused.
    "vassalization": ("Vassalization", "They become our vassal.", 90, 75, "vassal_treaty", True, None),
    "release_vassal": ("Release of a vassal", "They free a vassal of theirs.", 40, 30, "release_vassal", True, None),
}

# id: (name, description, acceptance cost, effects, available, module that brings it)
PEACE_TERMS = {
    "white_peace": ("White peace", "Both sides go home; nothing changes hands.", 0, {}, True, None),
    "tribute": ("Tribute", "The loser pays a fifth of its treasury.", 20, {"treasuryShare": 0.2}, True, None),
    "reparations": ("Reparations", "The loser hands over a fifth of its capital's stores.", 25, {"stockShare": 0.2}, True, None),
    "humiliation": ("Humiliation", "The loser loses Legitimacy and Influence; the winner gains Legitimacy.", 15,
                    {"loserLegitimacy": -10, "loserInfluence": -20, "winnerLegitimacy": 5}, True, None),
    # Capitals Phase 2 built the shared part (war/Cession); outposts are ceded once Outposts Phase 5a allows it.
    "cede_settlement": ("Cede a settlement", "A settlement changes hands.", 40, {}, True, None),
    "vassal_treaty": ("Vassal treaty", "The loser swears fealty: a vassal treaty with the winner as lord.", 60, {}, True, None),
    "release_vassal": ("Release a vassal", "The loser frees the vassal of theirs nearest the winner.", 30, {}, True, None),
    "prisoner_exchange": ("Prisoner exchange", "Captives are exchanged one for one; the rest go home after a white peace.", 0, {}, True, None),
    "ransom": ("Ransom", "The loser ransoms its people the winner holds, as far as its emeralds go.", 0, {}, True, None),
}

# Government Phase 7 (design section 23.5): clauses every peace carries with it. They are never a war goal's term and
# never proposed on their own; Wars.makePeace applies them through war/Captives#atPeace.
CLAUSES = ("prisoner_exchange", "ransom")

LANG = {
    "colonynations.war.at_war": "At war with %1$s since day %2$s: war score %3$s, goal %4$s, casus belli %5$s",
    "colonynations.war.truce": "Truce with %1$s until day %2$s",
    "colonynations.war.none": "None",
    "colonynations.war.no_cb": "none (an unjustified war)",
    "colonynations.war.score_ours": "%1$s in our favour",
    # Why a declaration was not allowed (Wars.check)
    "colonynations.war.refused.disabled": "War is turned off in the server config.",
    "colonynations.war.refused.players_off": "Wars that involve a player's faction are switched off in the server config.",
    "colonynations.war.refused.pvp_off": "Wars between two players' factions are switched off in the server config.",
    "colonynations.war.refused.pvp_addon": "A war addon is loaded, so wars between players' factions are left to it.",
    "colonynations.war.refused.sovereign": "Only the faction's Sovereign can declare war or answer for it.",
    "colonynations.war.refused.no_offer": "There is no peace offer to answer.",
    "colonynations.war.refused.no_demand": "That ultimatum is no longer waiting.",
    "colonynations.war.refused.invalid": "That faction cannot go to war with that one.",
    "colonynations.war.refused.at_war": "They are already at war.",
    "colonynations.war.refused.truce": "A truce between them is still running.",
    "colonynations.war.refused.honour_treaty": "Their ruler keeps their word: a treaty binds them.",
    "colonynations.war.refused.honour_no_cb": "An honor-bound government does not go to war without a casus belli.",
    "colonynations.war.refused.busy": "They already fight a war they started.",
    "colonynations.war.refused.limit": "Too many wars are already being fought.",
    "colonynations.war.refused.cancelled": "Another mod stopped this war.",
    "colonynations.war.refused.goal": "That war goal is not available.",
    # Balance of Power Phase 3c (docs/power/design.md section 14.4)
    "colonynations.war.refused.vassal": "A vassal treaty binds you to them: a lord does not attack its vassal, and a vassal must break the treaty first.",
    "colonynations.war.refused.vassal_goal": "That goal does not fit: a vassal takes no vassals, a lord holds at most so many, the target must not already serve you, an AI faction demands vassalage only from a faction it follows Hegemonic toward, and release needs a vassal to free.",
    "colonynations.war.refused.vassal_player": "An AI faction never makes a player's faction its vassal by force (spec 02: only by a treaty the player accepts).",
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
    "colonynations.ledger.news.demand": "%1$s sent %2$s an ultimatum: %3$s, or war.",
    # Phase 5 (design 19): wars that involve a player's faction
    "colonynations.news.demand": "%1$s sends %2$s an ultimatum: %3$s, or war (casus belli: %4$s). Answer in the faction panel's Diplomacy tab within %5$s day(s).",
    "colonynations.news.demand_met": "%2$s met the ultimatum of %1$s (%3$s).",
    "colonynations.news.demand_refused": "%2$s refused the ultimatum of %1$s.",
    "colonynations.news.raid_won": "Raiders from %1$s struck %2$s and came off best.",
    "colonynations.news.raid_lost": "%2$s drove off raiders from %1$s.",
    "colonynations.news.raid_started": "Raiders from %1$s are attacking %2$s!",
    "colonynations.news.raid_ended": "The raid of %1$s on %2$s is over: %3$s citizen(s) lost, %4$s raider(s) killed.",
    "colonynations.news.intercepted": "%1$s intercepted a caravan of %2$s bound for %3$s.",
    "colonynations.news.offered": "%1$s offers %2$s peace: %3$s. Answer in the faction panel's Diplomacy tab.",
    "colonynations.news.offer_refused": "%1$s turned down the peace offer of %2$s (%3$s).",
    "colonynations.news.proposal_refused": "%1$s refused your peace proposal (%2$s).",
    "colonynations.news.proposal_sent": "Your peace proposal (%2$s) waits for %1$s's answer.",
    "colonynations.trade.caravan_intercepted": "%1$s seized it on the road: your faction is at war with them.",
    "colonynations.news.raid_abstract": "MineColonies raiders may break blocks or doors here (its raidersbreakblocks or raidersbreakdoors setting), so the raid on %1$s was settled without raiders.",
    # Sieges of objectives and captures (Phase 5 part 2, design 20)
    "colonynations.news.objective_taken": "%1$s took the %3$s at %4$s from %2$s after a siege.",
    "colonynations.news.objective_held": "%2$s held the %3$s at %4$s against a siege by %1$s.",
    "colonynations.news.captured": "%1$s took %3$s from %2$s by holding its Town Hall.",
    "colonynations.war.capture.started": "You are taking %1$s: hold the area %3$s blocks around its Town Hall for %2$s while none of its guards is in it.",
    "colonynations.war.capture.progress": "Taking %1$s: %2$s of %3$s held.",
    "colonynations.war.capture.contested": "%2$s guard(s) of %1$s in the Town Hall area: the clock stands at %3$s of %4$s.",
    "colonynations.war.capture.failed": "Nobody of your faction held the Town Hall area of %1$s, so taking it failed.",
    "colonynations.war.hostile_town": "The guards of %1$s will attack you on sight: your factions are at war.",
    # War Room (Phase 5, design 19.6), on a foreign faction's Diplomacy tab
    "colonynations.war_room.header": "War Room",
    "colonynations.war_room.off": "Wars between your faction and others are switched off in the server config (government.war.againstPlayers).",
    "colonynations.war_room.demand": "%1$s demands %2$s, or war (casus belli: %3$s). Answer by day %4$s.",
    "colonynations.war_room.meet": "Meet the ultimatum: %1$s",
    "colonynations.war_room.meet_button": "Meet",
    "colonynations.war_room.refuse": "Refuse the ultimatum (they declare war)",
    "colonynations.war_room.refuse_button": "Refuse",
    "colonynations.war_room.war": "At war with %1$s: goal %2$s (casus belli: %3$s), since day %4$s; war score %5$s from your side (%6$s).",
    "colonynations.war_room.side_attacker": "you attacked",
    "colonynations.war_room.side_defender": "you defend",
    "colonynations.war_room.engagements": "%1$s battle(s), %2$s siege(s), %3$s raid(s); losses: yours %4$s, theirs %5$s.",
    "colonynations.war_room.strength": "Strength: your side %1$s; their side %2$s (an estimate).",
    "colonynations.war_room.band.weaker": "weaker than yours",
    "colonynations.war_room.band.even": "about as strong as yours",
    "colonynations.war_room.band.stronger": "stronger than yours",
    "colonynations.war_room.band.much_stronger": "much stronger than yours",
    "colonynations.war_room.allies": "Allies: yours %1$s; theirs %2$s.",
    "colonynations.war_room.raid": "Raid on %1$s since day %2$s: %3$s citizen(s) lost, %4$s raider(s) killed so far.",
    "colonynations.war_room.occupied": "Towns held: %1$s of theirs by your side, %2$s of yours by theirs.",
    "colonynations.war_room.objective": "Contested: the %1$s at %2$s, %3$s.",
    "colonynations.war_room.held_by_you": "held by your side",
    "colonynations.war_room.held_by_them": "held by them",
    "colonynations.war_room.held_by_nobody": "held by nobody (its benefits are paused for both sides)",
    "colonynations.war_room.capture": "Taking %1$s: %2$s of %3$s held.",
    "colonynations.war_room.capture_help": "To take one of their towns, hold the area %1$s blocks around its Town Hall for %2$s while none of its guards is in it. Their guards attack your faction's members while you are at war.",
    "colonynations.war_room.in_your_favour": " (in your favour)",
    "colonynations.war_room.in_their_favour": " (in their favour)",
    "colonynations.war_room.offer": "%1$s offers peace: %2$s%3$s. Answer by day %4$s.",
    "colonynations.war_room.own_offer": "Your peace proposal (%1$s%2$s) waits for an answer until day %3$s.",
    "colonynations.war_room.accept": "Accept the peace offer",
    "colonynations.war_room.accept_button": "Accept",
    "colonynations.war_room.decline": "Decline the peace offer (the war goes on)",
    "colonynations.war_room.decline_button": "Decline",
    "colonynations.war_room.compose": "Propose peace (an AI ruler answers at once):",
    "colonynations.war_room.propose_white": "%1$s: nobody gains",
    "colonynations.war_room.propose_us": "%1$s: %2$s gives it to us",
    "colonynations.war_room.propose_them": "%1$s: we give it to %2$s",
    "colonynations.war_room.propose_button": "Propose",
    "colonynations.war_room.sovereign_only": "Only your faction's Sovereign declares war, answers ultimatums and makes peace.",
    "colonynations.war_room.no_declaration": "You cannot declare war on them now: %1$s",
    "colonynations.war_room.declare_help": "Declaring war breaks your treaties with them (which gives them a casus belli); without a casus belli of your own it costs Legitimacy and other factions' good opinion.",
    "colonynations.war_room.declare": "Declare war: goal %1$s (casus belli: %2$s)",
    "colonynations.war_room.declare_button": "Declare",
    "colonynations.war_room.done": "Done.",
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
        if tid in CLAUSES:
            assert not any(g[4] == tid for g in WAR_GOALS.values()), f"peace term {tid}: a clause is never a war goal's term"
            body["clause"] = True
        if needs:
            body["needs"] = needs
        write_json(os.path.join(data, "peace_terms", tid + ".json"), body)
        lang[f"colonynations.peace_term.{tid}"] = name
        lang[f"colonynations.peace_term.{tid}.desc"] = desc
    lang.update(LANG)
