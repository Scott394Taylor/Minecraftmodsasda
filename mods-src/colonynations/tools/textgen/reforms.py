"""Government Phase 6: reforms and revolutions (spec 01 section 2.2; docs/government/design.md section 21).

Lang keys only. These are game mechanics, not claims about any historical government, so nothing here cites the
Historical Basis. Numbers in the texts must match government/Reforms.java (ReformsTest checks the keys exist).
"""

# Reforms.Kind ids (history: "<kind>: <government>").
KINDS = {
    "unrest": "Unrest (Stability below 35 for 20 days)",
    "proposed": "Reform proposed",
    "rejected": "Reform rejected by the council",
    "transition": "Reform approved, transition begun",
    "reformed": "Government reformed",
    "abandoned": "Reform abandoned",
    "rising": "A rising broke out",
    "faded": "The rising faded",
    "revolution": "Revolution, new government",
    "coup": "Coup, new ruler",
}

# News to players who know the faction: %1$s faction, %2$s government before, %3$s government the change brings.
NEWS = {
    "unrest": "Unrest grows in %1$s: its Stability has been below 35 for 20 days.",
    "proposed": "%1$s debates a reform of its government from %2$s to %3$s.",
    "rejected": "The council of %1$s rejected the reform to %3$s.",
    "transition": "%1$s has begun to change its government from %2$s to %3$s.",
    "reformed": "%1$s has reformed its government: %2$s gave way to %3$s.",
    "abandoned": "%1$s abandoned its reform to %3$s.",
    "rising": "A rising has broken out in %1$s against its %2$s.",
    "faded": "The rising in %1$s has faded.",
    "revolution": "Revolution in %1$s: the %2$s has fallen and %3$s takes its place.",
    "coup": "A coup in %1$s: a new ruler has seized power; the %2$s remains.",
}

LANG = {
    "colonynations.faction.history.government": "%2$s: %1$s",
    "colonynations.succession_outcome.revolution": "brought to power by a revolution",
    "colonynations.succession_outcome.coup": "seized power in a coup",
    "colonynations.news.reform.decreed": "The ruler of %1$s decreed the reform to %3$s; the change has begun.",
    # Government tab: Reform page (design section 21.5)
    "colonynations.gov.menu.reform": "Reform",
    "colonynations.gov.menu.reform_running": "Reform: %1$s until day %2$s",
    "colonynations.gov.title.reform": "Reform the government",
    "colonynations.gov.reform.note": "A reform changes your government to another type that suits your colony. It costs %1$s Influence. The council debates it for 10 days and then votes (with Authority 60 or more you decree it); if it is rejected, half the Influence comes back and you can try again after 30 days. Then the transition takes 20 days: Stability falls by 10 at once. When it ends you have the new government: new institutional traits, Legitimacy falls by 10, and policies unique to the old government end.",
    "colonynations.gov.reform.vote": "If you started one now: %1$s",
    "colonynations.gov.reform.line": "%1$s: modelled on %2$s.",
    "colonynations.gov.reform.start": "Start",
    "colonynations.gov.reform.none": "No other government suits your colony's style and climate.",
    "colonynations.gov.reform.stage.debate": "the council debates it",
    "colonynations.gov.reform.stage.transition": "transition",
    "colonynations.gov.reform.running": "Reform to %1$s: %2$s until day %3$s.",
    "colonynations.gov.reform.abandon": "Abandon the reform (during the debate half the Influence comes back; during the transition Legitimacy falls by 5)",
    "colonynations.gov.reform.abandon_btn": "Abandon",
    "colonynations.gov.reform.cooldown": "The next reform can start on day %1$s.",
    "colonynations.gov.reform.off": "Reforms are switched off in the server config (government.reforms).",
    "colonynations.gov.reform.result.started": "The council will debate the reform to %1$s for 10 days.",
    "colonynations.gov.reform.result.no_government": "Choose a government first.",
    "colonynations.gov.reform.result.same": "That is already your government.",
    "colonynations.gov.reform.result.not_eligible": "%1$s does not suit this colony.",
    "colonynations.gov.reform.result.running": "A reform is already under way.",
    "colonynations.gov.reform.result.cooldown": "Too soon after the last reform; wait until the day shown.",
    "colonynations.gov.reform.result.no_influence": "Not enough Influence for a reform.",
    "colonynations.gov.reform.result.abandoned": "The reform is abandoned.",
    "colonynations.gov.reform.result.nothing": "No reform of yours is under way.",
    # Overview rows
    "colonynations.gov.unrest": "Unrest: Stability has been below 35 for %1$s day(s). Your faction will not be overthrown (you are the sovereign), but low Stability hurts.",
    "colonynations.gov.unrest_ai": "Unrest: Stability below 35 for %1$s day(s).",
    "colonynations.gov.reform_ai": "Under way: %1$s (%2$s) until day %3$s.",
    "colonynations.gov.rising_ai": "A rising (until day %1$s)",
    "colonynations.gov.disorder": "Disorder after a revolution: its towns produce 25%% less until day %1$s.",
    # Admin command
    "colonynations.command.government.reform": "  Reform: %1$s to %2$s until day %3$s. Unrest days %4$s. Cooldown until day %5$s. Disorder until day %6$s",
    "colonynations.command.government.revolution": "%1$s: %2$s",
    "colonynations.command.government.no_revolution": "%1$s cannot rise: only AI factions with a government can.",
}


def write(data, lang, write_json):
    """Adds the Phase 6 lang keys (called by gen_content)."""
    for kid, text in KINDS.items():
        lang[f"colonynations.reform_kind.{kid}"] = text
    for kid, text in NEWS.items():
        lang[f"colonynations.news.reform.{kid}"] = text
    lang.update(LANG)
