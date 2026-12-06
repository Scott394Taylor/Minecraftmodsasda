"""Government Phase 7 part 2: the Sultanate's institutions (spec 01 sections 1.2 and 1.5; Historical Basis section 13;
docs/government/design.md section 24).

Only lang keys: the rules live in government/Sultanate.java and the Sultanate's institutions (written by
government.py). Spec 00 Rule 1: the levy never names or shows a child, the jizya is a tax on a protected religion's
people, and the protected share is labeled a stand-in until the Religion module (07).
"""

NEWS = {
    "levy": "%1$s made the devshirme levy: %2$s of its subject people taken for Janissary and palace training.",
    "donative": "%1$s's new ruler paid the Janissaries an accession donative of %3$s emeralds.",
    "donative_short": "%1$s's new ruler could pay the Janissaries only %3$s emeralds of their accession donative; they grumble.",
    "revolt": "The Janissaries of %1$s revolted for their pay; %3$s emeralds of arrears were paid out.",
}

HISTORY = {
    "levy.levied": "devshirme levy: %1$s taken",
    "levy.skipped": "devshirme levy skipped",
    "donative.paid": "accession donative paid: %1$s emeralds",
    "donative.short": "accession donative short: %1$s emeralds paid",
    "revolt.paid": "Janissary revolt for pay: %1$s emeralds of arrears paid",
}

LANG = {
    "colonynations.faction.history.sultanate": "%2$s",
    "colonynations.gov.sultanate_ai": "Janissaries: %1$s (Loyalty %2$s); jizya %3$s emeralds a day",
    "colonynations.gov.sultanate.player": "The jizya, the devshirme levy and the Janissary corps act in towns Colony Nations simulates. "
                                          "Your colonies' citizens have no faith yet (the Religion module comes later), so they pay no "
                                          "jizya and are never levied.",
    "colonynations.war_room.janissaries": "Their Janissary corps: %1$s (Loyalty %2$s)",
    "colonynations.command.government.sultanate_status": "  Sultanate: Janissaries %1$s, Loyalty %2$s, arrears %3$s; jizya today %4$s; "
                                                         "last levy %5$s on day %6$s; revolts %7$s",
}


def write(data, lang, write_json):
    """Writes the Sultanate lang keys (called by gen_content)."""
    for kind, text in NEWS.items():
        lang[f"colonynations.news.sultanate.{kind}"] = text
    for key, text in HISTORY.items():
        lang[f"colonynations.sultanate.history.{key}"] = text
    lang.update(LANG)
