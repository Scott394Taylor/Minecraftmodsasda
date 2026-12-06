"""Government Phase 7 part 1: war captives (spec 01 section 1.5; docs/government/design.md section 23).

Only lang keys: the rules live in war/Captives.java and the governments' data (captiveLabor, captiveExits, written by
government.py). Spec 00 Rule 1: captives are counted, never shown, traded or given as items, and the text says so.
"""

KINDS = {
    # kind: (news line, history line)
    "taken": ("%1$s took %3$s captives from %2$s.", "took %1$s captives"),
    "fled": ("%3$s captives held by %1$s fled home to %2$s.", "%1$s captives fled"),
    "revolt": ("Captives held by %1$s revolted; %3$s of them escaped.", "captives revolted, %1$s escaped"),
    "ransomed": ("%2$s ransomed %3$s of its people from %1$s for %4$s emeralds.", "%1$s captives ransomed"),
    "exchanged": ("%1$s and %2$s exchanged %3$s captives at the peace.", "%1$s captives exchanged at the peace"),
    "released": ("%1$s released %3$s captives of %2$s.", "%1$s captives released"),
    "freed": ("%1$s freed %3$s captives of %2$s; the freed stay among their former holders.", "%1$s captives freed"),
}

WORK = {
    "farm": "farm work",
    "mine": "work in the state mines",
    "build": "building work",
}

EXITS = {
    "ransom": "ransom (emeralds, through diplomacy)",
    "exchange": "exchange at the peace",
    "manumission": "manumission (they stay among you, freed)",
    "release": "release",
}

LANG = {
    "colonynations.modifier.captives": "Holds our people captive",
    "colonynations.modifier.captives_ally": "Holds an ally's people captive",
    "colonynations.faction.history.captives": "%1$s: %2$s",
    "colonynations.war_room.captives": "Captives: we hold %1$s of theirs; they hold %2$s of ours.",
    # Government tab: Captives page (design section 23.7)
    "colonynations.gov.menu.captives": "Captives: %1$s",
    "colonynations.gov.title.captives": "War captives",
    "colonynations.gov.captives.off": "War captives are switched off in the server config (government.captives.enabled).",
    "colonynations.gov.captives.note": "Captives are taken in battles, sieges and raids your side wins, from the towns Colony Nations "
                                       "simulates. They are counted, never shown, traded or handed over as items. Holding them lowers "
                                       "Stability and their own faction's opinion of you; they may flee, and revolt when there are many.",
    "colonynations.gov.captives.labour": "Your government's historical model puts captives to %1$s. They work only in towns Colony Nations "
                                         "simulates; your own colonies get no workers from them.",
    "colonynations.gov.captives.labour_off": "Your government's model puts captives to %1$s, but captive labour is switched off in the "
                                             "server config (government.captives.enableCaptiveLabor).",
    "colonynations.gov.captives.no_labour": "Your government's historical model does not put captives to work.",
    "colonynations.gov.captives.exits": "They can leave by: %1$s",
    "colonynations.gov.captives.held": "Captives held: %1$s (%2$s per free citizen; Stability target %3$s)",
    "colonynations.gov.captives.none": "You hold no captives.",
    # Phase 7 part 3 (design section 25): captives as real citizens of the capital while it is loaded.
    "colonynations.gov.captives.living": "%1$s of them live in %2$s as citizens with captive status: adults only, never guards, no courtship or marriage, only the work your government's model documents.",
    "colonynations.gov.captives.living_none": "They are held as a count: your capital is not a colony that can house them, or captives as citizens are switched off.",
    "colonynations.gov.captives.group": "%1$s from %2$s %3$s",
    "colonynations.gov.captives.at_war": "(still at war: they can be exchanged at the peace)",
    "colonynations.gov.captives.ask_ransom": "Ask their faction for a ransom: up to %1$s %2$s",
    "colonynations.gov.captives.ask": "Ask",
    "colonynations.gov.captives.free_line": "Free them; they stay among you",
    "colonynations.gov.captives.free": "Free",
    "colonynations.gov.captives.release_line": "Let them go home",
    "colonynations.gov.captives.release": "Release",
    "colonynations.gov.captives.ours": "%1$s of your people are held by other factions.",
    "colonynations.gov.captives.due": "Ransom on its way: %1$s %2$s",
    "colonynations.gov.captives.ransom_sent": "A ransom of %1$s %2$s is on its way to %3$s.",
    "colonynations.gov.captives.result.none": "You hold no captives of that faction.",
    "colonynations.gov.captives.result.cannot_pay": "%1$s cannot pay a ransom now.",
    "colonynations.gov.captives.result.ransomed": "%2$s paid %3$s emeralds for %1$s of its people.",
    "colonynations.gov.captives.result.released": "%1$s captives of %2$s went home.",
    "colonynations.gov.captives.result.freed": "%1$s captives of %2$s were freed and stay among you.",
    "colonynations.gov.captives_ai": "Captives: holds %1$s; %2$s of its people are held by others",
    # Admin command
    "colonynations.command.government.captives": "%1$s now holds %2$s captives (given from %3$s).",
    "colonynations.command.government.captives_off": "War captives are switched off (government.enabled or government.captives.enabled).",
    "colonynations.command.government.captives_bad": "Name two different factions that still exist.",
    "colonynations.command.government.captives_status": "  Captives: holds %1$s (ratio %2$s); %3$s of its people held elsewhere; ransom owed %4$s",
}


def write(data, lang, write_json):
    """Writes the captive lang keys (called by gen_content)."""
    for kind, (news, history) in KINDS.items():
        lang[f"colonynations.news.captives.{kind}"] = news
        lang[f"colonynations.captives.history.{kind}"] = history
    for work, text in WORK.items():
        lang[f"colonynations.gov.captives.work.{work}"] = text
    for exit_id, text in EXITS.items():
        lang[f"colonynations.gov.captives.exit.{exit_id}"] = text
    lang.update(LANG)
