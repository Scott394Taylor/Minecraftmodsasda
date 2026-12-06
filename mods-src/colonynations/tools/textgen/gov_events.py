"""Government Phase 6 part 2: government events (spec 01 deliverable 5; docs/government/design.md section 22).

Writes government_events/<id>.json and the lang keys. Spec 00 Rule 1:
- An event for named governments is a historical claim. It cites sources of those governments' Historical Basis
  sections ("basis-<government> S<n>"), and its note says what the source documents and what is a game situation.
  tools/validate_data.py checks every cited source exists in that section.
- An event for any government (holy_day, corruption_scandal, ...) makes no historical claim and cites nothing.
- An event that needs a later phase is written with "available": false and "needs" and never fires until that phase
  exists. Captives flee and the ransom offer came with Phase 7 part 1 (design section 23); the jizya exemption
  dispute and resistance to the levy with Phase 7 part 2 (design section 24).
Every number (chances, effects, days) is game balance, not a historical claim. The effect text shown to players
is generated from the effects below, so it always matches the data.
"""
import os

STAT_NAMES = {"stability": "Stability", "legitimacy": "Legitimacy", "authority": "Authority", "warSupport": "War Support"}


def stat(name, amount, days=0):
    e = {"type": "stat", "stat": name, "amount": amount}
    if days:
        e["days"] = days
    return e


def influence(amount):
    return {"type": "influence", "amount": amount}


def production(amount, days):
    return {"type": "production", "amount": amount, "days": days}


def morale(amount, days):
    return {"type": "morale", "amount": amount, "days": days}


def repeal(policy):
    return {"type": "repeal", "policy": policy}


def council_rule():
    return {"type": "council_rule"}


def ruler(outcome):
    return {"type": "ruler", "outcome": outcome}


def new_heir():
    return {"type": "new_heir"}


def flee(share):
    """Government Phase 7: this share of the faction's captives flee home (event-level only)."""
    return {"type": "captives_flee", "amount": share}


def free_captives():
    """Government Phase 7: the faction frees all its captives (manumission where documented, else release)."""
    return {"type": "free_captives"}


def ransom():
    """Government Phase 7: the faction's largest group of captives is ransomed, as far as their faction can pay."""
    return {"type": "ransom"}


def jizya(amount, days):
    """Government Phase 7 part 2: the Sultanate's jizya rate changes by this share for some days."""
    return {"type": "jizya", "amount": amount, "days": days}


def skip_levy():
    """Government Phase 7 part 2: the coming devshirme levy is not made (a choice only)."""
    return {"type": "skip_levy"}


def drain():
    """Government Phase 7 part 3c: drainage works; ore depletion counts again from today (a choice only)."""
    return {"type": "drain"}


# Emeralds per captive (game balance). Must equal war/Captives.RANSOM_PRICE; CaptivesTest checks the lang text.
RANSOM_PRICE = 12


def choice(cid, name, effects, ai_only=False):
    return {"id": cid, "name": name, "effects": effects, "aiOnly": ai_only}


# Events for any government weigh half, so a government's own events come up more often than the generic ones.
GENERIC_WEIGHT = 0.5

# Succession outcome ids used by "ruler" effects (colonynations.succession_outcome.<id>).
OUTCOMES = {
    "claimant": "a rival claimant who took the throne",
    "challenger": "the challenger chosen by the assembly",
    "ostracism": "chosen after the last leader was ostracized",
}

# id -> event. "governments": [] = any government. "trigger": see GovEventDef.TRIGGERS.
EVENTS = {
    # ------------------------------------------------------------------ succession crises (spec list: Monarchy,
    # Pharaonic Throne, Sapa Empire). Successions happen to AI factions only (a player is the sovereign).
    "succession_crisis_monarchy": {
        "governments": ["monarchy"], "trigger": "succession_contested",
        "basis": ["basis-monarchy S10", "basis-monarchy S11"],
        "title": "A disputed succession",
        "text": "Some lords hold that another member of the royal family, not the new ruler, is the rightful heir.",
        "note": "History: in 1199 Richard I was succeeded by his brother John, while many in Anjou and elsewhere held "
                "Arthur of Brittany, son of John's elder brother, to be the rightful heir (Britannica). Primogeniture "
                "was not yet established (Wikipedia; that sentence has no inline citation).",
        "effects": [stat("stability", -5), stat("stability", -10, 60)],
        "default": "hold_council",
        "choices": [
            choice("hold_council", "Call the great council to recognise the new ruler", [stat("legitimacy", 4), stat("authority", -5)]),
            choice("grant_lands", "Win the doubters over with grants of land", [influence(-20), stat("legitimacy", 8), stat("stability", 5, 30)]),
            choice("claimant_prevails", "The rival claimant takes the throne", [ruler("claimant"), stat("legitimacy", -5)], True),
        ],
    },
    "succession_crisis_pharaonic": {
        "governments": ["pharaonic_throne"], "trigger": "heir",
        "basis": ["basis-pharaonic_throne S7", "basis-pharaonic_throne S9"],
        "title": "A plot in the royal household",
        "text": "Officials uncover a plot in the royal household against the king's chosen heir.",
        "note": "History: the official Weni recorded that Pepi I (6th Dynasty) had him judge, alone and without any "
                "vizier or other magistrate, a secret case in the royal harem against a royal wife; the charges are "
                "not specified (Wikipedia, citing Kanawati). Callender suggested she might have tried to secure the "
                "throne for her son, a scholar's suggestion, not a finding. Kingship usually passed from father to "
                "son (The Met).",
        "effects": [stat("legitimacy", -4), stat("stability", -6, 40)],
        "default": "secret_trial",
        "choices": [
            choice("secret_trial", "Have one trusted official hear the case in secret", [stat("authority", 5), stat("stability", -3, 20)]),
            choice("proclaim_heir", "Proclaim the heir before the court and the temples", [influence(-15), stat("legitimacy", 6)]),
            choice("name_new_heir", "Name a different heir", [new_heir(), stat("stability", 3)], True),
        ],
    },
    "succession_crisis_sapa": {
        "governments": ["sapa_empire"], "trigger": "succession",
        "basis": ["basis-sapa_empire S2", "basis-sapa_empire S5"],
        "title": "A rival court",
        "text": "A half-brother of the new ruler holds a rival court in a distant quarter and claims the throne.",
        "note": "History: after Huayna Capac's death his sons Huáscar and Atahualpa, half-brothers, fought a civil war "
                "(1529-1532, dates without an inline citation); the Inca had no clear rules of succession (Wikipedia, "
                "citing Davies 1995). Nobles and the queen influenced the choice of heir (World History Encyclopedia).",
        "effects": [stat("stability", -8), stat("stability", -10, 60)],
        "default": "win_nobles",
        "choices": [
            choice("win_nobles", "Win over the nobles and the queen's kin", [stat("legitimacy", 3), stat("authority", -5)]),
            choice("rally_governors", "Rally the governors of the four quarters", [influence(-20), stat("stability", 8), stat("authority", 5)]),
            choice("rival_prevails", "The half-brother's court prevails", [ruler("claimant"), stat("stability", -5)], True),
        ],
    },
    # ------------------------------------------------------------------ one per government (spec list)
    "barons_concessions": {
        "governments": ["monarchy"], "trigger": "review", "requires": ["heavy_taxes", "conscription"],
        "basis": ["basis-monarchy S6"],
        "title": "The barons demand concessions",
        "text": "The great lords refuse further taxes and levies unless the realm's council consents to them.",
        "note": "History: Magna Carta (1215), clause 12: no scutage or aid without the common counsel of the kingdom; by "
                "the 12th century general taxation already required baronial counsel (The National Archives).",
        "default": "concede",
        "choices": [
            choice("concede", "Concede: end the heavy taxes and the conscription",
                   [repeal("heavy_taxes"), repeal("conscription"), stat("legitimacy", 5), stat("authority", -5)]),
            choice("summon_council", "Summon the council and win its consent", [influence(-15), stat("legitimacy", 3)]),
            choice("refuse", "Refuse and collect regardless", [stat("authority", 6), stat("stability", -8, 40)]),
        ],
    },
    "thing_challenge": {
        "governments": ["jarldom"], "trigger": "review",
        "basis": ["basis-jarldom S1", "basis-jarldom S5"],
        "title": "A challenge at the Thing",
        "text": "A rival chieftain brings a case against the jarl before the assembly.",
        "note": "History: Iceland's Althing (founded 930) judged disputes, and its legislative section held the "
                "chieftains and the lawspeaker (Wikipedia); under the Gulating law insults and violence could be "
                "settled with compensation (ScienceNorway). The challenge is a game situation built on these.",
        "effects": [stat("stability", -6, 30)],
        "default": "answer_at_thing",
        "choices": [
            choice("answer_at_thing", "Answer the case before the assembly", [stat("legitimacy", 4), stat("stability", -3, 20)]),
            choice("pay_compensation", "Settle with the rival by paying compensation", [influence(-15), stat("stability", 5)]),
            choice("challenger_wins", "The assembly backs the challenger", [ruler("challenger"), stat("legitimacy", -3)], True),
        ],
    },
    "attendance_defied": {
        "governments": ["shogunate"], "trigger": "review", "requires": ["alternate_attendance"],
        "basis": ["basis-shogunate S1"],
        "title": "A vassal lord fails to attend",
        "text": "A vassal lord, pleading debts, does not come to the capital for his term of attendance.",
        "note": "History: under alternate attendance (from 1635) daimyo lived in Edo for part of each year and left their "
                "families there, and their debts piled up (Britannica). A lord openly failing to attend is a game "
                "situation.",
        "effects": [stat("stability", -4, 30)],
        "default": "grant_delay",
        "choices": [
            choice("grant_delay", "Grant him a delay", [stat("authority", -5), stat("legitimacy", -2)]),
            choice("lend_funds", "Lend him the funds for the journey", [influence(-15), stat("stability", 4)]),
            choice("order_attendance", "Order him to attend at once", [stat("authority", 6), stat("stability", -6, 30)]),
        ],
    },
    "poor_flood": {
        "governments": ["pharaonic_throne"], "trigger": "review", "policies": ["inundation_corvee"],
        "basis": ["basis-pharaonic_throne S4", "basis-pharaonic_throne S3"],
        "title": "A poor flood year",
        "text": "The river's yearly flood is low; the fields it waters will yield less this year.",
        "note": "History: the Palermo Stone records the height of the yearly Nile flood (Royal Ontario Museum); the "
                "provincial governors (nomarchs) provided food in famines (Britannica).",
        "effects": [production(-0.15, 30), stat("stability", -8, 40)],
        "default": "open_granaries",
        "choices": [
            choice("open_granaries", "Have the governors open the granaries", [morale(5, 30), stat("stability", 3)]),
            choice("keep_works", "Keep the work crews on the great works", [production(0.1, 30), stat("stability", -8, 30)]),
        ],
    },
    "storehouse_shortfall": {
        "governments": ["sapa_empire"], "trigger": "review", "policies": ["labour_tribute"],
        "basis": ["basis-sapa_empire S1", "basis-sapa_empire S3"],
        "title": "A storehouse shortfall",
        "text": "The accounts of the state storehouses show less than they should hold.",
        "note": "History: labour tax (mit'a) built and kept the state storehouses (qullqa) (Michigan Journal of "
                "Economics), and khipu-keepers kept check accounts at state storage sites such as Inkawasi (Urton and "
                "Chu 2015). The shortfall is a game situation.",
        "effects": [stat("stability", -8, 40)],
        "default": "call_labour",
        "choices": [
            choice("call_labour", "Call extra work turns to refill them", [production(0.1, 20), stat("stability", -3, 20)]),
            choice("audit_accounts", "Send the khipu-keepers to check every account", [influence(-10), stat("authority", 5), stat("stability", 4, 20)]),
        ],
    },
    "ostracism_vote": {
        "governments": ["polis"], "trigger": "review",
        "basis": ["basis-polis S3"],
        "title": "An ostracism vote",
        "text": "The assembly will vote on an ostracism; the leading general's rivals canvass against him.",
        "note": "History: an ostracized Athenian had to leave Attica within 10 days for 10 years but kept his property; "
                "first used in 488/487 BCE, last probably in 417 (Britannica).",
        "effects": [stat("stability", -4, 30)],
        "default": "let_vote",
        "choices": [
            choice("let_vote", "Let the vote take its course", [stat("stability", 5), stat("authority", -5)]),
            choice("canvass", "Canvass the citizens in return", [influence(-15), stat("legitimacy", 5)]),
            choice("leader_ostracized", "The leader is ostracized", [ruler("ostracism"), stat("stability", 3)], True),
        ],
    },
    "doge_deadlock": {
        "governments": ["merchant_republic"], "trigger": "succession",
        "basis": ["basis-merchant_republic S1", "basis-merchant_republic S2"],
        "title": "A deadlocked election",
        "text": "The electors cannot agree on the new head of state; round follows round.",
        "note": "History: from 1268 the doge was chosen through alternating rounds of lot and vote ending with 41 "
                "electors, of whom 25 had to agree (Fordham Medieval Sourcebook; Wikipedia). A deadlock is a game "
                "situation.",
        "effects": [stat("stability", -4), stat("stability", -6, 30)],
        "default": "more_rounds",
        "choices": [
            choice("more_rounds", "Hold more rounds until 25 agree", [stat("legitimacy", 5), production(-0.05, 20)]),
            choice("compromise", "Agree on a compromise candidate", [influence(-15), stat("stability", 5)]),
        ],
    },
    "tanistry_contest": {
        "governments": ["clan_chiefdom"], "trigger": "heir",
        "basis": ["basis-clan_chiefdom S1", "basis-clan_chiefdom S2", "basis-clan_chiefdom S4"],
        "title": "A contested tanist",
        "text": "A kinsman of the chief disputes the choice of heir and claims to be the more worthy.",
        "note": "History: under tanistry the heir was chosen with the king, 'the eldest and most worthy of the same "
                "blood' (Britannica); brehons arbitrated disputes (Britannica); fosterage bound families and allies "
                "(Wikipedia).",
        "effects": [stat("stability", -8, 40)],
        "default": "brehon_judgement",
        "choices": [
            choice("brehon_judgement", "Put the dispute to a brehon", [stat("legitimacy", 4), stat("stability", -3, 20)]),
            choice("fosterage_bond", "Bind the kinsman's family by fosterage", [influence(-15), stat("stability", 5)]),
            choice("kin_choose_again", "The kin group chooses again", [new_heir(), stat("authority", -3)], True),
        ],
    },
    "divine_king_fails": {
        "governments": ["holy_lordship"], "trigger": "divine_low",
        "basis": ["basis-holy_lordship S1", "basis-holy_lordship S2", "basis-holy_lordship S3"],
        "title": "The divine king's standing fails",
        "text": "Hard times shake faith in the divine king; the lineage heads gather in the council house.",
        "note": "History: council houses (popol nah) where rulers and lineage heads met, and a Terminal Classic shift "
                "toward shared council rule, are documented at Ucanal and Copán (Antiquity; Ancient Mesoamerica; "
                "sources checked by the spec's author).",
        "effects": [stat("legitimacy", -5), stat("stability", -8, 40)],
        "default": "dedicate_monument",
        "choices": [
            choice("dedicate_monument", "Dedicate a monument to the king's reign", [stat("legitimacy", 3), production(-0.1, 20)]),
            choice("share_power", "Share power with the council", [council_rule(), stat("stability", 8), stat("authority", -10)]),
        ],
    },
    "chapter_dispute": {
        "governments": ["ecclesiastical_principality", "military_order_state"], "trigger": "succession",
        "basis": ["basis-ecclesiastical_principality S1", "basis-military_order_state S1"],
        "title": "A disputed chapter election",
        "text": "The chapter is divided over the election; the losing party disputes the result.",
        "note": "History: prince-bishops were elected by their cathedral chapters, and the Teutonic Order's chapter "
                "elected its grand masters (New Catholic Encyclopedia). A disputed election is a game situation.",
        "effects": [stat("legitimacy", -6), stat("stability", -6, 30)],
        "default": "second_ballot",
        "choices": [
            choice("second_ballot", "Hold a second ballot", [stat("legitimacy", 4), stat("stability", -2, 20)]),
            choice("confirm_by_seniority", "Confirm the result by the seniors' authority", [stat("authority", 5), stat("stability", -4, 20)]),
        ],
    },
    "mines_flood": {
        "governments": ["mining_free_town"], "trigger": "review", "policies": ["mining_freedom"],
        "basis": ["basis-mining_free_town S1"],
        "title": "The deep mines flood",
        "text": "Water rises in the deepest shafts and the richest workings must stop.",
        "note": "History: flooding in the deepest mines and thinning ore cut Kutná Hora's silver output in the 1530s; the "
                "main mining zone closed in 1543 (Wikipedia).",
        "effects": [production(-0.15, 40), stat("stability", -8, 40)],
        "default": "shallow_workings",
        "choices": [
            choice("shallow_workings", "Move the crews to shallower workings", [production(0.05, 40), stat("stability", -2)]),
            choice("drainage_works", "Pay for drainage works", [influence(-20), production(0.15, 40), drain()]),
        ],
    },
    # ------------------------------------------------------------------ any government: no historical claim
    "holy_day": {
        "governments": [], "weight": GENERIC_WEIGHT, "trigger": "review",
        "title": "A holy day",
        "text": "A great holy day comes round; the people expect a feast.",
        "default": "feast",
        "choices": [
            choice("feast", "Hold the feast", [morale(5, 10), production(-0.05, 5)]),
            choice("keep_working", "Keep the people at work", [production(0.05, 10), stat("legitimacy", -3)]),
        ],
    },
    "corruption_scandal": {
        "governments": [], "weight": GENERIC_WEIGHT, "trigger": "review",
        "title": "A corruption scandal",
        "text": "An official is found to have taken bribes; the whole council is blamed.",
        "effects": [stat("legitimacy", -5), stat("legitimacy", -4, 40)],
        "default": "dismiss_official",
        "choices": [
            choice("dismiss_official", "Dismiss the official", [stat("legitimacy", 4), stat("authority", -3)]),
            choice("open_inquiry", "Open an inquiry into the whole council", [influence(-15), stat("legitimacy", 8), stat("authority", 3)]),
            choice("cover_up", "Cover it up", [stat("authority", 3), stat("legitimacy", -6, 40)]),
        ],
    },
    "bumper_harvest": {
        "governments": [], "weight": GENERIC_WEIGHT, "trigger": "review",
        "title": "A bumper harvest",
        "text": "The harvest is the best in years.",
        "effects": [production(0.1, 20)],
        "default": "store_surplus",
        "choices": [
            choice("store_surplus", "Store the surplus", [stat("stability", 3, 30)]),
            choice("harvest_feast", "Hold a harvest feast", [morale(5, 20), stat("legitimacy", 3)]),
        ],
    },
    "council_feud": {
        "governments": [], "weight": GENERIC_WEIGHT, "trigger": "review",
        "title": "A feud in the council",
        "text": "Two councillors quarrel openly and their followers take sides.",
        "effects": [stat("authority", -4), stat("stability", -4, 30)],
        "default": "side_with_elder",
        "choices": [
            choice("side_with_elder", "Side with the elder councillor", [stat("authority", 4), stat("stability", -3, 20)]),
            choice("reconcile", "Reconcile them at the ruler's table", [influence(-10), stat("stability", 4)]),
        ],
    },
    "war_burden": {
        "governments": [], "weight": GENERIC_WEIGHT, "trigger": "war",
        "title": "The burden of war",
        "text": "Families tire of the levies and the losses of the war.",
        "effects": [stat("warSupport", -5), stat("stability", -6, 30)],
        "default": "press_on",
        "choices": [
            choice("press_on", "Press on with the war", [stat("authority", 3), stat("stability", -5, 30)]),
            choice("ease_levies", "Ease the levies", [production(-0.1, 20), stat("warSupport", 5)]),
        ],
    },
    "hunger_unrest": {
        "governments": [], "weight": GENERIC_WEIGHT, "trigger": "famine",
        "title": "Hunger in the towns",
        "text": "Food runs short and crowds gather at the town halls.",
        "effects": [stat("stability", -10, 30)],
        "default": "ration",
        "choices": [
            choice("ration", "Ration what is left", [morale(-3, 20), stat("authority", 3)]),
            choice("buy_grain", "Buy grain from abroad", [influence(-15), stat("stability", 5)]),
        ],
    },
    # ------------------------------------------------------------------ need Government Phase 7 (section 1.5)
    "jizya_dispute": {
        "governments": ["sultanate"], "trigger": "jizya",
        "basis": ["basis-sultanate S1", "basis-sultanate S2"],
        "title": "A jizya exemption dispute",
        "text": "Villagers dispute an increase of the jizya and who among them is exempt.",
        "note": "History: the poor, the elderly, women, serfs and religious functionaries generally did not pay the jizya "
                "(Britannica); in 1585 about 2,000 villagers near Debar revolted over an increase (Wikipedia, "
                "'Taxation in the Ottoman Empire').",
        "default": "confirm_exemptions",
        "choices": [
            choice("confirm_exemptions", "Confirm the exemptions and the old rate", [stat("stability", 4), stat("authority", -2)]),
            choice("enforce_increase", "Enforce the increase", [stat("authority", 4), stat("stability", -6, 30), jizya(0.25, 60)]),
        ],
    },
    "devshirme_resistance": {
        "governments": ["sultanate"], "trigger": "levy_due",
        "basis": ["basis-sultanate S3", "basis-sultanate S2"],
        "title": "Resistance to the levy",
        "text": "Families resist the levy and some leave their villages before the officials arrive.",
        "note": "History: the devshirme exempted orphans, only sons, married men and the major cities (Wikipedia, "
                "'Devshirme'); a 1686 register lists a third of the previous year's tax payers as fugitives "
                "(Wikipedia, 'Taxation in the Ottoman Empire').",
        "default": "respect_exemptions",
        "choices": [
            choice("respect_exemptions", "Respect every exemption", [stat("stability", 4), stat("authority", -3)]),
            choice("skip_levy", "Skip this levy", [stat("legitimacy", -3), stat("stability", 6), skip_levy()]),
        ],
    },
    "captives_flee": {
        "governments": ["jarldom", "polis", "pharaonic_throne"], "trigger": "captives",
        "basis": ["basis-jarldom S7", "basis-polis S7", "basis-pharaonic_throne S5"],
        "title": "Captives flee",
        "text": "A group of captive labourers has fled toward home, and their keepers ask what to do with the rest.",
        "note": "History: thralls in Viking-Age Scandinavia (Smithsonian), slaves in the Laurion mines (Livius) and "
                "prisoners of war in Old Kingdom Egypt (UCLA Encyclopedia of Egyptology) were put to labour. This "
                "flight and the answers are game situations.",
        "effects": [flee(0.25)],
        "default": "let_them_go",
        "choices": [
            choice("let_them_go", "Let them go", [stat("authority", -3)]),
            choice("free_the_rest", "Free the rest as well", [free_captives(), stat("legitimacy", 3)]),
        ],
    },
    "ransom_offer": {
        "governments": ["monarchy"], "trigger": "ransom",
        "basis": ["basis-monarchy S7", "basis-monarchy S8"],
        "title": "A ransom offer",
        "text": "The kin of captives your faction holds offer a ransom for their release.",
        "note": "History: Richard I was released in 1194 for 150,000 marks (Britannica); in the later Hundred Years' War "
                "prisoners of all ranks were ransomed (Ambühl 2013, a later period than the model). The offer and its "
                "price are game rules.",
        "default": "accept",
        "choices": [
            choice("accept", "Accept the ransom", [ransom(), stat("legitimacy", 2)]),
            choice("hold_out", "Hold out for more", [stat("authority", 3), stat("stability", -2, 20)]),
        ],
    },
}

TRIGGER_TEXT = {
    "review": "on a council review day",
    "famine": "during a famine",
    "war": "during a war",
    "heir": "while an heir is named",
    "divine_low": "under Divine Kingship with Stability below 45",
    "succession": "when a new ruler takes power",
    "succession_contested": "after a contested succession",
    "captives": "while captives work for the faction",
    "ransom": "while the faction holds captives whose own faction can pay a ransom",
    "jizya": "while the jizya is collected",
    "levy_due": "when a devshirme levy is due within 10 days",
}


def effects_text(effects):
    """Plain text of a list of effects, from the data itself."""
    parts = []
    for e in effects:
        t = e["type"]
        if t == "stat":
            name = STAT_NAMES[e["stat"]]
            amt = e["amount"]
            if e.get("days"):
                parts.append(f"{name} target {amt:+g} for {e['days']} days")
            else:
                parts.append(f"{name} {amt:+g}")
        elif t == "influence":
            parts.append(f"Influence {e['amount']:+g}")
        elif t == "production":
            parts.append(f"town output {round(e['amount'] * 100):+d}% for {e['days']} days")
        elif t == "morale":
            parts.append(f"town morale {e['amount']:+g} for {e['days']} days")
        elif t == "repeal":
            parts.append(f"ends the policy {e['policy'].replace('_', ' ')} if held")
        elif t == "council_rule":
            parts.append("Council Rule replaces Divine Kingship")
        elif t == "ruler":
            parts.append("a new ruler")
        elif t == "new_heir":
            parts.append("a new heir is chosen")
        elif t == "captives_flee":
            parts.append(f"{round(e['amount'] * 100)}% of the faction's captives flee home")
        elif t == "free_captives":
            parts.append("the remaining captives are freed")
        elif t == "ransom":
            parts.append(f"the largest group of captives goes home for {RANSOM_PRICE} emeralds each, as far as their faction can pay")
        elif t == "jizya":
            parts.append(f"jizya {round(e['amount'] * 100):+d}% for {e['days']} days")
        elif t == "skip_levy":
            parts.append("the coming levy is not made")
        elif t == "drain":
            parts.append("ore depletion starts over")
    return "; ".join(parts) if parts else "no further effect"


LANG = {
    "colonynations.faction.history.gov_event": "%1$s: %2$s",
    "colonynations.news.gov_event": "%1$s: %2$s. The ruler's answer: %3$s.",
    "colonynations.news.gov_event.own": "Government event in %1$s: %2$s. Open the Government tab, Events, to answer by day %3$s.",
    "colonynations.news.gov_event.default": "%1$s: no answer was given to \"%2$s\", so the council chose: %3$s.",
    "colonynations.news.gov_event.answered": "%1$s answered \"%2$s\": %3$s.",
    # Government tab: Events page (design section 22.5)
    "colonynations.gov.menu.events": "Events",
    "colonynations.gov.menu.events_pending": "Events: answer by day %1$s",
    "colonynations.gov.title.events": "Government events",
    "colonynations.gov.events.note": "Events happen inside your faction. Choose an answer before the day shown; if you do not, the council chooses the first answer. Effects marked \"target\" pull the stat for the days shown and then fade. Town output and morale effects apply to the towns Colony Nations simulates; your own colonies change only through the stats and Influence.",
    "colonynations.gov.events.none": "Nothing needs an answer.",
    "colonynations.gov.events.pending": "%1$s (answer by day %2$s)",
    "colonynations.gov.events.happened": "Happened: %1$s",
    "colonynations.gov.events.choice": "%1$s: %2$s",
    "colonynations.gov.events.choose": "Choose",
    "colonynations.gov.events.cost": "%1$s (needs %2$s Influence)",
    "colonynations.gov.events.last": "Last event: %1$s, day %2$s",
    "colonynations.gov.events.mods": "Lasting effects: %1$s",
    "colonynations.gov.events.mod": "%1$s %2$s until day %3$s",
    "colonynations.gov.events.off": "Government events are switched off in the server config (government.events).",
    "colonynations.gov.events.result.chosen": "Your answer is given: %1$s.",
    "colonynations.gov.events.result.none": "Nothing needs an answer.",
    "colonynations.gov.events.result.unknown": "That is not one of the answers.",
    "colonynations.gov.events.result.no_influence": "Not enough Influence for that answer.",
    "colonynations.gov.mod.stability": "Stability target",
    "colonynations.gov.mod.legitimacy": "Legitimacy target",
    "colonynations.gov.mod.authority": "Authority target",
    "colonynations.gov.mod.warSupport": "War Support target",
    "colonynations.gov.mod.production": "town output",
    "colonynations.gov.mod.morale": "town morale",
    "colonynations.gov.event_ai": "Recent event: %1$s (day %2$s)",
    # Admin command
    "colonynations.command.government.event": "%1$s: %2$s",
    "colonynations.command.government.event_unknown": "Unknown or unavailable government event %1$s.",
    "colonynations.command.government.event_none": "%1$s: the event does not apply to this government or an answer is still pending.",
    "colonynations.command.government.events": "  Events: pending %1$s until day %2$s; last on day %3$s; lasting effects %4$s",
}


def write(data, lang, write_json):
    """Writes government_events/ and the lang keys (called by gen_content)."""
    for oid, text in OUTCOMES.items():
        lang[f"colonynations.succession_outcome.{oid}"] = text
    for eid, ev in EVENTS.items():
        ids = [c["id"] for c in ev["choices"]]
        assert ev["default"] in ids, f"{eid}: default {ev['default']} not a choice"
        default = next(c for c in ev["choices"] if c["id"] == ev["default"])
        assert not default["aiOnly"], f"{eid}: the default choice must be open to players"
        assert not any(e["type"] == "influence" and e["amount"] < 0 for e in default["effects"]), f"{eid}: the default costs Influence"
        assert bool(ev["governments"]) == bool(ev.get("basis")), f"{eid}: named governments need basis; any-government events cite none"
        body = {
            "governments": ev["governments"],
            "trigger": ev["trigger"],
            "defaultChoice": ev["default"],
            "effects": ev.get("effects", []),
            "choices": [{"id": c["id"], "aiOnly": c["aiOnly"], "effects": c["effects"]} if c["aiOnly"]
                        else {"id": c["id"], "effects": c["effects"]} for c in ev["choices"]],
        }
        if ev.get("weight", 1) != 1:
            body["weight"] = ev["weight"]
        for key in ("policies", "requires", "basis"):
            if ev.get(key):
                body[key] = ev[key]
        if "available" in ev:
            body["available"] = ev["available"]
            body["needs"] = ev["needs"]
        write_json(os.path.join(data, "government_events", eid + ".json"), body)
        base = f"colonynations.gov_event.{eid}"
        lang[base + ".title"] = ev["title"]
        lang[base + ".text"] = ev["text"]
        if ev.get("note"):
            lang[base + ".note"] = ev["note"]
        lang[base + ".effects"] = effects_text(ev.get("effects", []))
        lang[base + ".when"] = TRIGGER_TEXT[ev["trigger"]]
        for c in ev["choices"]:
            lang[f"{base}.choice.{c['id']}"] = c["name"]
            lang[f"{base}.choice.{c['id']}.effects"] = effects_text(c["effects"])
    lang.update(LANG)
