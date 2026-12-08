"""Capitals module (spec 08; docs/capitals/design.md): capital-loss bands per government and the module's lang text.

Every band cites Historical Basis section 21.14 (docs/capitals/historical-basis.md, anchor basis-capitals-shock) as
"basis-capitals-shock C<n>", or for the Sultanate the government's own section ("basis-sultanate S9", reused, not
reopened). tools/validate_data.py (capital_checks) fails on an anchor or source id that does not exist there. The bands
are a game reading of the sources (no source quantifies a shock); the multipliers behind them are game balance in the
config section "capitals".
"""

import os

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
    "liberated": "freed in the same war, the capital again",
    "merged": "its faction merged into another",
    "restored": "restored by a liberator",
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
    "colonynations.news.capital.returned": "%1$s freed %2$s in the war, and it is the capital again (instead of %3$s).",
    "colonynations.news.capital.restored": "%1$s is restored, with %2$s as its capital.",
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
    "colonynations.capital.huts.effect.treasury": "holds your faction's emeralds in its racks and raises tax collection",
    "colonynations.capital.huts.effect.exchange": "raises trade income and steadies prices",
    "colonynations.capital.huts.effect.exchange_storehouse": "raises the adequacy of the storehouses",
    "colonynations.capital.huts.effect.luxury_workshop": "makes the capital's citizens happier and makes luxury goods",
    "colonynations.capital.huts.effect.feast_hall": "holds festivals",
    "colonynations.capital.huts.total": "Capital huts give: Authority +%1$s and Legitimacy +%2$s (targets), Influence +%3$s a day, envoys %4$s%% faster, %5$s extra policy slot.",
    "colonynations.capital.huts.happiness": "Luxury Workshop: the capital's citizens carry a happiness factor of %1$s.",
    "colonynations.capital.huts.upkeep": "Upkeep: %1$s emeralds a day, owed on the Treasury page.",
    "colonynations.capital.huts.upkeep_off": "Upkeep: %1$s emeralds a day, not charged while the Emerald Economy is off.",
    "colonynations.capital.huts.unpaid": "Upkeep has been owed since day %1$s, more than %2$s days: the capital huts give nothing until it is paid on the Treasury page.",
    "colonynations.capital.huts.tax": "Treasury: tax collection +%1$s%% on your colonies' taxes (Emerald Economy).",
    "colonynations.capital.huts.trade": "Exchange: your sales to other factions' markets pay +%1$s%%, and your towns' prices drift %2$s%% less from their value (Emerald Economy).",
    "colonynations.capital.huts.storehouse": "Storehouse administration: storehouse adequacy +%1$s, used once the Emerald Economy runs storehouses.",
    "colonynations.capital.huts.treasury_racks": "Your faction's emeralds are the ones in the Treasury's %1$s racks.",
    "colonynations.capital.huts.treasury_empty": "The Treasury has no rack registered, so your faction's treasury counts no emeralds. Its builder registers the racks as it builds.",
    "colonynations.capital.huts.luxury": "Luxury Workshop: %1$s units of luxury goods a day go into its racks while they are loaded; %2$s units waiting.",
    "colonynations.capital.festival.line": "%4$s: hold a festival (takes %1$s food from the warehouses; Legitimacy +%2$s, Stability +1, Influence +%3$s).",
    "colonynations.capital.festival.button": "Hold festival",
    "colonynations.capital.festival.next": "%2$s: the next festival can be held in %1$s days.",
    "colonynations.capital.festival.held": "%1$s held a festival: Legitimacy +%2$s, Stability +%3$s, Influence +%4$s; %5$s food came from the warehouses.",
    "colonynations.capital.festival.off": "Capital huts are turned off.",
    "colonynations.capital.festival.rank": "Only the Sovereign or a Lord can hold a festival.",
    "colonynations.capital.festival.no_hall": "Your capital has no Feast Hall.",
    "colonynations.capital.festival.wait": "The next festival can be held in %1$s days.",
    "colonynations.capital.festival.no_host": "The Feast Hall has no host yet; hire one first.",
    "colonynations.capital.festival.unpaid": "The capital huts' upkeep is unpaid, so the Feast Hall holds no festival. Pay it on the Treasury page.",
    "colonynations.capital.festival.no_food": "A festival needs %1$s food in the capital's warehouses; they hold %2$s.",
    "colonynations.command.capital.preview_unknown": "No capital blueprint for building %1$s, form %2$s, theme %3$s. Buildings: %4$s. Themes: %5$s.",
    "colonynations.command.capital.preview_busy": "Another preview is still loading; try again in a moment.",
    "colonynations.command.capital.preview_loading": "Loading %1$s from %2$s...",
    "colonynations.command.capital.preview_missing": "The blueprint %2$s could not be read from %1$s.",
    "colonynations.command.capital.preview_pasted": "Pasting %1$s from %2$s at %3$s (%4$s blocks).",
    # Phase 7 part 2 (design 15.22): capital packs generated at runtime
    "colonynations.command.capital.gen_queued": "Generating the capital pack \"%1$s\" from style pack %2$s on a background thread; the log says when it is done (/colonynations capital gen shows it).",
    "colonynations.command.capital.gen_refused.empty": "Name a style pack, in quotes if it has spaces.",
    "colonynations.command.capital.gen_refused.shipped": "%1$s has a shipped capital theme, so nothing is generated for it.",
    "colonynations.command.capital.gen_refused.ours": "%1$s is a Colony Nations pack, not a style pack.",
    "colonynations.command.capital.gen_refused.off": "Runtime capital packs are turned off (capitals.gen.runtime in the server config).",
    "colonynations.command.capital.gen_unknown": "No structure pack named %1$s is installed.",
    "colonynations.command.capital.gen_head": "Capital packs: %1$s generated this session; background thread %2$s s in all; longest server tick %3$s ms. Capitals' style packs that get one: %4$s.",
    "colonynations.command.capital.gen_none": "No capital pack was asked for in this session.",
    "colonynations.command.capital.gen_row": "%1$s: %2$s, %3$s blueprints, %4$s fallbacks, %5$s s %6$s",
    "colonynations.command.capital.gen_state.queued": "waiting",
    "colonynations.command.capital.gen_state.running": "being generated",
    "colonynations.command.capital.gen_state.generated": "generated",
    "colonynations.command.capital.gen_state.reused": "up to date",
    "colonynations.command.capital.gen_state.skipped": "not generated",
    "colonynations.command.capital.gen_state.failed": "failed",
}

# Phase 4 (design 6.1): the huts' generic names and jobs. MineColonies builds these keys from the registry names:
# BuildingEntry#getTranslationKey "com.<ns>.building.<path>" (+ ".desc" for the hut tooltip, AbstractBlockHut:180),
# JobEntry "com.<ns>.job.<path>" (JobEntry.java:128), block "block.<ns>.<path>"; the build tool's cost line asks for
# "block.minecolonies.<hut name>" (AbstractBlockHut.java:145), so that key is written too. Per-government names
# (HB 21) follow below (Phase 4 part 5).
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


# Phase 4 part 5 (capitals design 6.1, 15.11): the huts' names per government, from Historical Basis section 21
# (docs/capitals/historical-basis.md). A culture name only where the government's capital-hut row (verdict supported,
# partial or corrected) names the institution, building type or office in a quote or bold term tied to a source;
# type terms before place names; nothing translated here (a gloss only where the row prints one); first letter
# capitalised. Every other pair keeps the generic name. Each entry: (name, HB section and source, text that must
# appear verbatim in historical-basis.md, or in design.md for the two corrections; checked below so that a name never
# outlives its source).
GOVERNMENTS = ["monarchy", "jarldom", "shogunate", "pharaonic_throne", "sapa_empire", "polis", "merchant_republic",
               "clan_chiefdom", "holy_lordship", "ecclesiastical_principality", "mining_free_town",
               "military_order_state", "sultanate"]
HUT_NAMES = {
    ("monarchy", "treasury"): ("Exchequer", "21.1 C1", "By 1244, the Exchequer was housed in a building adjoining the Hall"),
    ("jarldom", "palace"): ("Royal Manor", "21.2 C55", "Written sources tell us that Avaldsnes was a royal manor in the 11th century AD"),
    ("jarldom", "feast_hall"): ("Gildehall (feast hall)", "21.2 C69",
                                '"Huset har tjent både som bolig, fjøs og gildehall." (tr.: "The house served as dwelling, byre and feast hall.")'),
    ("shogunate", "palace"): ("Honmaru Goten", "21.3 C166",
                              "Honmaru Goten was a main building of Edo Castle, where the political affairs for the TOKUGAWA administration took place"),
    ("shogunate", "treasury"): ("Okanegura", "21.3 C175", "**Gokinzō / okanegura**"),
    ("shogunate", "luxury_workshop"): ("Maki-e Workshop", "21.3 C192",
                                       "produced for the Tokugawa family in one of their official maki-e workshops"),
    ("pharaonic_throne", "palace"): ("Xnw (royal residence)", "21.4 basis-pharaonic_throne S1",
                                     "The royal residence (**Xnw**), centre of the administration (S1)"),
    ("pharaonic_throne", "treasury"): ("pr-HD (White House)", "21.4 C141",
                                       "Egyptian term equivalent to 'treasury' is pr-HD, literally 'White House'"),
    ("pharaonic_throne", "exchange"): ("Storehouse Administration", "design 6.1 correction (HB 21.4)", "get storehouse administration"),
    ("sapa_empire", "exchange"): ("Storehouse Administration", "design 6.1 correction (HB 21.5)", "get storehouse administration"),
    ("sapa_empire", "luxury_workshop"): ("Aqllawasi", "21.5 C199, C219", "**Aqllawasi** weaving houses"),
    ("polis", "palace"): ("Tholos", "21.6 C115 (corrected: no palace)",
                          "in residence in the Tholos, the round building next to the Council House (Bouleuterion)"),
    ("polis", "envoy_hall"): ("Prutaneion (city hall)", "21.6 C116",
                              "the embassy (presbeian) of the Chians to hospitality (xenian) in the city hall (prutaneion) tomorrow."),
    ("polis", "treasury"): ("Apodectae", "21.6 C127", "There are ten Receivers-General (Apodectae), elected by lot, one from each tribe."),
    ("polis", "exchange"): ("Metronomoi", "21.6 C115", "The Controllers of Measures (Metronomoi) have also left us many samples of their work."),
    ("merchant_republic", "palace"): ("Palazzo Ducale", "21.7 C94", '**Palazzo Ducale**: "the former residence of the Doge'),
    ("merchant_republic", "luxury_workshop"): ("Glassworks", "21.7 C106",
                                               "By the fourteenth century Venetian glass production was already well underway, with at least twelve glassworks"),
    ("clan_chiefdom", "palace"): ("Tower House", "21.8 C86", "The lord's castle seat (**tower house** with bawn)"),
    ("ecclesiastical_principality", "treasury"): ("Hofkammer", "21.10 C23",
                                                  "Dieser trat im weiteren Verlauf an die Spitze der Hofkammer als zentraler hochstift. Finanzbehörde."),
    ("military_order_state", "palace"): ("Grand Master's Palace", "21.12 C40", "the Grand Master's Palace"),
    ("military_order_state", "treasury"): ("Tressler", "21.12 C42, C52", "vom Tressler seinen Jahresetat"),
    ("military_order_state", "exchange"): ("Großschäffer", "21.12 C43", "Der Großschäffer von Marienburg exportierte das Getreide des Ordens."),
    ("military_order_state", "feast_hall"): ("Remter", "21.12 C40", "the 'Großer Remter' was built"),
    ("sultanate", "palace"): ("Topkapı", "21.13 C149", "**Topkapı** (1459-1473) after the Old Palace (Eski Saray)"),
    ("sultanate", "envoy_hall"): ("Divan", "21.13 basis-sultanate S7", '"as well as for the formal reception of foreign ambassadors." (S7'),
    ("sultanate", "exchange"): ("Bedesten", "21.13 C154", "**Bedesten** (secure hall for valuables and trade)"),
    ("sultanate", "luxury_workshop"): ("Nakkaşhane", "21.13 C159", "the painters' workshop (**nakkaşhane**)"),
}
# Left generic on purpose: mining_free_town palace ("town hall", C34, would read as MineColonies' own Town Hall hut);
# shogunate feast hall (Hama Goten, C195, not shown as a feasting place); merchant_republic treasury (offices undated,
# C100); holy_lordship palace (popol nah contested); the other rows name no institution or are UNVERIFIED.
_DOCS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "docs", "capitals")


def check_hut_names():
    """Every culture name's text is in the historical basis (design 6.1 for the two corrections); names are short."""
    with open(os.path.join(_DOCS, "historical-basis.md"), encoding="utf-8") as f:
        hb = f.read()
    with open(os.path.join(_DOCS, "design.md"), encoding="utf-8") as f:
        design = f.read()
    for (gov, hut), (name, where, text) in HUT_NAMES.items():
        assert gov in GOVERNMENTS and hut in HUTS, (gov, hut)
        assert len(name) <= 28, name
        assert text in (design if where.startswith("design") else hb), f"{gov}/{hut}: '{text}' not in {where}"


check_hut_names()
for _gov in GOVERNMENTS:
    for _hut, (_name, _job, _job_name, _desc) in HUTS.items():
        LANG[f"colonynations.capital_hut.{_hut}.{_gov}"] = HUT_NAMES.get((_gov, _hut), (_name,))[0]

def write(data, lang, write_json):
    """Writes the module's lang keys (called by gen_content). The bands go into the government files (government.py)."""
    for cid, text in CAUSES.items():
        lang[f"colonynations.capital.cause.{cid}"] = text
    for bid, text in BANDS.items():
        lang[f"colonynations.capital.band.{bid}"] = text
    lang.update(LANG)
    # Phase 5 part 1 (design 7, 10.1): the core buildings and the unlocks per government
    import capitals_core
    capitals_core.write(data, lang, write_json)
