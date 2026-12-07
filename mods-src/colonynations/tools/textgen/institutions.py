"""Government Phase 7 part 3c: the rules of the 33 institutions that had none (spec 01 section 1.5; Historical Basis;
docs/government/design.md section 27).

Only lang keys: the rules live in government/Institutions.java, and which institutions a government has (with their
names, descriptions and sources) in government.py. Spec 00 Rule 1: what each institution did comes from the Historical
Basis; every number below is game balance and must equal the constant in Institutions.java (InstitutionsTest checks
the numbers that appear here).
"""

# What each rule does in play, shown under the institution on the Government tab's Institutions page.
EFFECTS = {
    "royal_progress": "AI factions: every 30 days the ruler visits the simulated town with the lowest morale: its morale +10 "
                      "and Legitimacy +1.",
    "baronial_council": "Heavy Taxes and Conscription always go to the council's vote, whatever the ruler's Authority.",
    "demesne_labour": "The capital's output +5% (simulated towns).",
    "retinue": "War strength x1.1 while the capital is fed, x0.9 while it is in famine.",
    "ship_levy": "War strength +5% for each coastal or island settlement, at most +20%.",
    "skald": "Legitimacy target +2 and Influence +0.1 a day, each times the spiritual seat's effectiveness.",
    "feud_compensation": "AI factions: on review days a border dispute, insult or raid between AI factions at peace is settled: "
                         "the offender pays 10 emeralds, the grievance ends and opinion rises by 5 for 30 days.",
    "rice_assessment": "Each town's share of war strength is scaled by its food output against its need (x0.75 to x1.25).",
    "closed_ports": "An AI Shogunate trades only with factions that hold a trade agreement with it.",
    "status_order": "Stability target +2; war strength x1.05.",
    "nome_governors": "AI factions: a simulated town in famine gets food from the capital: a quarter of its stock, at most "
                      "3 days of the town's need.",
    "flood_measure": "Each year (120 days) the flood sets river towns' output between -15% and +15% (simulated towns).",
    "storehouse_network": "AI factions: a simulated town in famine gets food from the best-stocked town: a quarter of its "
                          "stock, at most 3 days of the town's need.",
    "relay_runners": "Envoys to this faction travel as on a trade road: 1.5 times as fast, with a quarter of the risk.",
    "quipu_keeper": "Food use -5% (simulated towns).",
    "inspectors": "Authority target +2; the corruption scandal event is half as likely.",
    "assembly": "An AI Polis whose Popular Support is below 40 declares no war and signs no treaty.",
    "sortition": "AI councillors' skills range from 5 to 95 instead of 15 to 75.",
    "metics": "Town growth +10% (simulated towns); AI factions collect a residence tax of 0.002 emeralds a person a day.",
    "great_council": "Every policy and reform goes to the council's vote: the leader never decrees.",
    "council_of_ten": "Stability target +2; half of the risings against an AI republic are uncovered before they start.",
    "arsenal": "Towns build 10% faster (simulated towns).",
    "hired_companies": "AI factions at war pay their companies 0.5 emeralds a day; on a day the pay is met, war strength x1.2.",
    "brehon_judges": "AI factions: on review days a border dispute, insult or raid between AI factions at peace is settled: "
                     "the offender pays 10 emeralds, the grievance ends and opinion rises by 5 for 30 days.",
    "poet": "Legitimacy target +2 times the spiritual seat's effectiveness; at war, each enemy's Legitimacy target -2 (satire).",
    "cattle_wealth": "AI factions: on review days, a 1 in 4 chance for each Unfriendly or Hostile AI neighbour at peace of a "
                     "cattle raid: 10% of their capital's food (at most 20) is driven off, opinion -5 for 30 days, and they "
                     "gain a raid grievance.",
    "divine_kingship": "While the king rules (not Council Rule), each battle won raises Legitimacy by 3 and each battle lost "
                       "lowers it by 3.",
    "subordinate_lords": "Authority target -3; morale +5 in every town but the capital (simulated towns).",
    "church_estates": "The capital's output +5% (simulated towns).",
    "almonry": "Morale +5 in a town in famine or below 40 morale (simulated towns).",
    "mining_court": "Stability target +2 while Mining Freedom is adopted.",
    "ore_depletion": "Output -1% for every 30 days since the government began or since the last drainage works, at most -15% "
                     "(simulated towns). Paying for drainage works when the deep mines flood starts the count again.",
    "commanderies": "Each town's own building defence x1.25 (simulated towns).",
    "timar": "Output -5% in every town but the capital (its revenues go to the cavalry), but their war strength x1.1.",
}

# Capitals Phase 2 part 2 (docs/capitals/design.md 15.4, D-C18): the rule lives in capital/Mitma.java.
EFFECTS["mitma"] = ("AI factions: when a peace treaty gives the faction a simulated town, a quarter of its people leave it "
                    "for good for the faction's towns of the same climate, the farthest first, and as many settlers come "
                    "in from its most populous towns (each keeps at least 5). Nobody returns.")

# The faction history (a = institution id or "compensation", b = the other town or faction).
HISTORY = {
    "mitma": "resettlement (mitma) of %1$s",
    "royal_progress": "royal progress to %1$s",
    "council_of_ten": "the Council of Ten uncovered a plot",
    "cattle_wealth": "cattle raid on %1$s",
    "compensation": "a feud with %1$s settled by compensation",
}

LANG = {
    "colonynations.faction.history.institution": "%2$s",
    "colonynations.gov.institution_effect": "  In play: %1$s",
    "colonynations.gov.institution_status.off": "switched off in the config",
    "colonynations.institution.note.great_council": "The Great Council votes on every policy and reform: you cannot decree, "
                                                    "whatever your Authority.",
    "colonynations.institution.note.baronial_council": "The baronial council votes on Heavy Taxes and Conscription, whatever "
                                                       "your Authority.",
    "colonynations.modifier.compensation": "Paid compensation for a wrong",
    "colonynations.modifier.cattle_raid": "Cattle raid",
    "colonynations.reason.assembly": "Their Assembly votes it down: the people have turned against their leaders.",
}


def write(data, lang, write_json):
    """Writes the institution lang keys (called by gen_content)."""
    for iid, text in EFFECTS.items():
        lang[f"colonynations.institution.effect.{iid}"] = text
    for key, text in HISTORY.items():
        lang[f"colonynations.institution.history.{key}"] = text
    lang.update(LANG)
