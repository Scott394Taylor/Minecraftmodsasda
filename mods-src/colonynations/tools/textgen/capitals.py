"""Capitals module (spec 08; docs/capitals/design.md): capital-loss bands per government and the module's lang text.

Every band cites Historical Basis section 21.14 (docs/capitals/historical-basis.md, anchor basis-capitals-shock) as
"basis-capitals-shock C<n>", or for the Sultanate the government's own section ("basis-sultanate S9", reused, not
reopened). tools/validate_data.py (capital_checks) fails on an anchor or source id that does not exist there. The bands
are a game reading of the sources (no source quantifies a shock); the multipliers behind them are game balance in the
config section "capitals".
"""

# Historical Basis 21.14: government -> (band, basis, fit). "fit" says how well the sources carry the band:
# supported, partial, game_reading (a labeled reading with no in-period case) or game_rule (no case at all).
CAPITAL_LOSS = {
    "monarchy": ("high", "basis-capitals-shock C5", "supported"),
    "jarldom": ("low", "basis-capitals-shock C62", "game_reading"),
    "shogunate": ("normal", "basis-capitals-shock C164 C165", "game_rule"),
    "pharaonic_throne": ("normal", "basis-capitals-shock C138 C139", "game_rule"),
    "sapa_empire": ("severe", "basis-capitals-shock C213 C214 C215", "partial"),
    "polis": ("normal", "basis-capitals-shock C135 C136", "partial"),
    "merchant_republic": ("severe", "basis-capitals-shock C108", "game_reading"),
    "clan_chiefdom": ("low", "basis-capitals-shock C74", "game_reading"),
    "holy_lordship": ("high", "basis-capitals-shock C246 C247", "partial"),
    "ecclesiastical_principality": ("normal", "basis-capitals-shock C29 C30 C31", "partial"),
    "mining_free_town": ("severe", "basis-capitals-shock C34 C35 C36", "supported"),
    "military_order_state": ("high", "basis-capitals-shock C40", "supported"),
    "sultanate": ("high", "basis-sultanate S9", "partial"),
}


def capital_loss(gid):
    """The government's capitalLoss body for its data file, or None for a government without a band."""
    if gid not in CAPITAL_LOSS:
        return None
    band, basis, fit = CAPITAL_LOSS[gid]
    return {"band": band, "basis": basis, "fit": fit}


CAUSES = {
    "founded": "founded",
    "selected": "chosen by the Sovereign",
    "captured": "captured",
    "destroyed": "destroyed",
    "abandoned": "abandoned",
    "left": "its owner left the faction",
    "transferred": "capital status moved here",
    "admin": "set by an admin",
}

BANDS = {"low": "low", "normal": "normal", "high": "high", "severe": "severe"}

LANG = {
    # Selection window (design 3.2)
    "colonynations.capital.select.ok": "%1$s is now the capital of %2$s. It stays the capital until it is lost.",
    "colonynations.capital.select.confirmed": "%1$s is confirmed as the capital of %2$s. It stays the capital until it is lost.",
    "colonynations.capital.select.disabled": "Capitals are turned off in this server's settings.",
    "colonynations.capital.select.no_faction": "You are not in a faction.",
    "colonynations.capital.select.ai_faction": "That faction is not led by a player.",
    "colonynations.capital.select.not_sovereign": "Only your faction's Sovereign can choose the capital.",
    "colonynations.capital.select.closed": "The capital is already confirmed. It changes only when the capital is lost.",
    "colonynations.capital.select.unknown_settlement": "Your faction has no settlement with that id.",
    "colonynations.capital.select.not_own": "Choose one of your own settlements in your faction.",
    "colonynations.capital.select.outpost": "An outpost cannot be chosen as the capital.",
    "colonynations.capital.select.ruin": "That settlement is in ruins.",
    "colonynations.capital.select.already_capital": "That settlement is already your capital.",
    "colonynations.capital.window": "%1$s is your faction's capital. As Sovereign you may make another of your own settlements the capital once in the next %2$s days, or confirm it now: Faction panel, Settlements (or /colonynations capital select <id> and /colonynations capital confirm). Your government's Town Hall level and council seats come from the capital's colony.",
    "colonynations.capital.show": "[Show]",
    "colonynations.capital.show.hover": "Open the Faction panel on this faction's settlements",
    "colonynations.capital.show.none": "You do not know that faction.",
    "colonynations.capital.panel.line": "%1$s Capital: %2$s, since day %3$s. Faction founded on day %4$s.",
    "colonynations.capital.panel.mark": "%1$s Capital",
    "colonynations.capital.panel.mark_since": "%1$s Capital since day %2$s",
    "colonynations.capital.panel.window_header": "Choose your capital",
    "colonynations.capital.panel.window": "You may change the capital %1$s more time(s) in the next %2$s day(s). Using the change, or Confirm, fixes it until it is lost.",
    "colonynations.capital.panel.footing": "Your government's Town Hall level and council seats come from the capital's colony.",
    "colonynations.capital.panel.candidate": "%1$s (%2$s, %3$s people)",
    "colonynations.capital.panel.select": "Make capital",
    "colonynations.capital.panel.keep": "Keep %1$s as the capital",
    "colonynations.capital.panel.confirm": "Confirm",
    "colonynations.capital.townhall": "%1$s Capital of %2$s",
    "colonynations.capital.selection.open": "open, %1$s change(s) left, %2$s day(s) left",
    "colonynations.capital.selection.confirmed": "confirmed",
    # News (design 4.4, 9.4): a political event, no depiction of violence (Rule 1)
    "colonynations.news.capital.lost": "%1$s lost its capital %2$s (%3$s). Its capital is now %4$s.",
    "colonynations.news.capital.lost_last": "%1$s lost its capital %2$s (%3$s) and holds no settlement any more.",
    "colonynations.news.capital.selected": "%1$s made %2$s its capital.",
    "colonynations.news.capital.set": "%1$s's capital is now %2$s.",
    "colonynations.news.capital.shock": "Legitimacy %1$s, Stability %2$s (capital loss: %3$s).",
    "colonynations.news.capital.succession": "Its ruler was taken with the capital; a successor now leads %1$s.",
    "colonynations.news.capital.footing": "Your government's Town Hall level and council seats now come from %1$s.",
    # Admin command /colonynations capital ... (design 10.4)
    "colonynations.command.capital.off": "Capitals are turned off in the server config.",
    "colonynations.command.capital.info": "%1$s: capital %2$s (%3$s) since day %4$s; selection %5$s; capital-loss band %6$s.",
    "colonynations.command.capital.next": "  Next in line if it is lost: %1$s",
    "colonynations.command.capital.none": "%1$s has no capital.",
    "colonynations.command.capital.history": "  Day %1$s: %2$s, %3$s%4$s",
    "colonynations.command.capital.by": " (by %1$s)",
    "colonynations.command.capital.set": "%1$s is now the capital of %2$s.",
    "colonynations.command.capital.set_failed": "%1$s cannot become the capital of %2$s: it must be one of its standing settlements and not already its capital.",
    "colonynations.command.capital.nobody": "-",
    # Phase 4 (design 6.3, 9.3, 10.4): the six capital-only huts. Placement refusals, the take-down net, upgrades.
    "colonynations.capital.place.ok": "This hut may be placed here.",
    "colonynations.capital.place.disabled": "Capital huts are turned off in this server's settings.",
    "colonynations.capital.place.not_settlement": "Capital huts can only be placed in a colony of a player faction.",
    "colonynations.capital.place.not_member": "Capital huts can only be placed in your own faction's capital.",
    "colonynations.capital.place.not_capital": "Capital huts can only be placed in your faction's capital, not in its other settlements.",
    "colonynations.capital.place.outpost": "Your capital is an outpost; capital huts need a full settlement as capital.",
    "colonynations.capital.place.duplicate": "Your capital already has this hut; it can have one of each.",
    "colonynations.capital.place.only_capital": "Only in your capital",
    "colonynations.capital.place.taken_down": "%1$s was taken down: %2$s The hut item was given back.",
    "colonynations.capital.upgrade_refused": "This hut cannot be upgraded here: %1$s",
    # Phase 4 part 2 (design 6.1, 15.9): what the huts give, on the capital's Government page, and the festival.
    "colonynations.capital.huts.none": "No capital hut stands in this capital yet.",
    "colonynations.capital.huts.off": "Capital huts are turned off in this server's settings, so they give nothing.",
    "colonynations.capital.huts.hut": "%1$s, level %2$s: %3$s of %4$s workers (%5$s%%); %6$s",
    "colonynations.capital.huts.effect.palace": "raises Authority and Legitimacy",
    "colonynations.capital.huts.effect.envoy_hall": "raises Influence and speeds envoys sent from here",
    "colonynations.capital.huts.effect.treasury": "no effect yet (comes with the player treasury)",
    "colonynations.capital.huts.effect.exchange": "no effect yet (comes with the player treasury)",
    "colonynations.capital.huts.effect.luxury_workshop": "makes the capital's citizens happier",
    "colonynations.capital.huts.effect.feast_hall": "holds festivals",
    "colonynations.capital.huts.total": "Capital huts give: Authority +%1$s and Legitimacy +%2$s (targets), Influence +%3$s a day, envoys %4$s%% faster, %5$s extra policy slot.",
    "colonynations.capital.huts.happiness": "Luxury Workshop: the capital's citizens carry a happiness factor of %1$s.",
    "colonynations.capital.huts.upkeep": "Upkeep: %1$s emeralds a day, not charged until the player treasury exists.",
    "colonynations.capital.festival.line": "Feast Hall: hold a festival (takes %1$s food from the warehouses; Legitimacy +%2$s, Stability +1, Influence +%3$s).",
    "colonynations.capital.festival.button": "Hold festival",
    "colonynations.capital.festival.next": "Feast Hall: the next festival can be held in %1$s days.",
    "colonynations.capital.festival.held": "%1$s held a festival: Legitimacy +%2$s, Stability +%3$s, Influence +%4$s; %5$s food came from the warehouses.",
    "colonynations.capital.festival.off": "Capital huts are turned off.",
    "colonynations.capital.festival.rank": "Only the Sovereign or a Lord can hold a festival.",
    "colonynations.capital.festival.no_hall": "Your capital has no Feast Hall.",
    "colonynations.capital.festival.wait": "The next festival can be held in %1$s days.",
    "colonynations.capital.festival.no_host": "The Feast Hall has no host yet; hire one first.",
    "colonynations.capital.festival.no_food": "A festival needs %1$s food in the capital's warehouses; they hold %2$s.",
    "colonynations.command.capital.preview_unknown": "No capital blueprint for hut %1$s, form %2$s, theme %3$s. Huts: %4$s. Themes: %5$s.",
    "colonynations.command.capital.preview_busy": "Another preview is still loading; try again in a moment.",
    "colonynations.command.capital.preview_loading": "Loading %1$s from %2$s...",
    "colonynations.command.capital.preview_missing": "The blueprint %2$s could not be read from %1$s.",
    "colonynations.command.capital.preview_pasted": "Pasting %1$s from %2$s at %3$s (%4$s blocks).",
}

# Phase 4 (design 6.1): the huts' generic names and jobs. MineColonies builds these keys from the registry names:
# BuildingEntry#getTranslationKey "com.<ns>.building.<path>" (+ ".desc" for the hut tooltip, AbstractBlockHut:180),
# JobEntry "com.<ns>.job.<path>" (JobEntry.java:128), block "block.<ns>.<path>"; the build tool's cost line asks for
# "block.minecolonies.<hut name>" (AbstractBlockHut.java:145), so that key is written too. Per-government names
# (HB 21) come with Phase 4 part 2.
HUTS = {
    "palace": ("Palace", "steward", "Steward",
               "The seat of your faction's government. Only in your capital, one per capital."),
    "envoy_hall": ("Envoy Hall", "herald", "Herald",
                   "Where your capital receives envoys and seals treaties. Only in your capital, one per capital."),
    "treasury": ("Treasury", "treasurer", "Treasurer",
                 "Keeps your faction's emeralds. Only in your capital, one per capital."),
    "exchange": ("Exchange", "factor", "Factor",
                 "Runs your capital's trade (a storehouse administration where there is no market). Only in your capital, one per capital."),
    "luxury_workshop": ("Luxury Workshop", "artisan", "Artisan",
                        "Makes the luxury goods of your court. Only in your capital, one per capital."),
    "feast_hall": ("Feast Hall", "host", "Host",
                   "Holds your capital's feasts and festivals. Only in your capital, one per capital."),
}
for _hut, (_name, _job, _job_name, _desc) in HUTS.items():
    _block = "blockhut" + _hut.replace("_", "")
    LANG[f"block.colonynations.{_block}"] = _name
    LANG[f"block.minecolonies.{_block}"] = _name
    LANG[f"com.colonynations.building.cn_{_hut}"] = _name
    LANG[f"com.colonynations.building.cn_{_hut}.desc"] = _desc
    LANG[f"com.colonynations.job.{_job}"] = _job_name


def write(data, lang, write_json):
    """Writes the module's lang keys (called by gen_content). The bands go into the government files (government.py)."""
    for cid, text in CAUSES.items():
        lang[f"colonynations.capital.cause.{cid}"] = text
    for bid, text in BANDS.items():
        lang[f"colonynations.capital.band.{bid}"] = text
    lang.update(LANG)
