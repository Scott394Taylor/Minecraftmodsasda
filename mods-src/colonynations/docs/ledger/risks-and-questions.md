# Realm Ledger (spec 09): Risks, decisions and open questions

Phase 0, 2026-12-08. Spec 00 Rule 12 and spec 09 deliverable 11: every `UNVERIFIED` item and open design question is
listed here; open decisions use the spec's stated default and are flagged. Scott chose on 2026-12-08 that his full
permission for specs 00-08 also covers spec 09, so the defaults below are built; each question for Scott says what
changes if he answers otherwise.

Related: [design.md](design.md), [ground-truth.md](ground-truth.md) (GT), [single-player-audit.md](single-player-audit.md)
(SP), [roadmap.md](roadmap.md).

---

## Decisions (D-L)

"Default" = the spec's stated default, kept and flagged. "Reading" = how this design reads an unclear spec line.
"Ours" = a choice the spec leaves open, made here and flagged so Scott can reverse it.

| Id | Decision | Kind | Where |
|---|---|---|---|
| D-L1 | BlockUI throughout, Codex included. Neither Patchouli nor Modonomicon shows live server data, and a second engine would split search, the index, bookmarks and links. No new mod is added (no charter approval needed) | Default | GT 3, design 2 |
| D-L2 | "Open hut window" is offered only when the player is within 15 blocks of the hut and has `ACCESS_HUTS`, opened as a layer over the book. Farther away: "Locate building" plus the building's read-only Ledger page. Reason: away from the hut MineColonies' window shows a stale view and its building actions are dropped silently beyond 15 blocks | Ours (from GT) | GT 2, design 5 |
| D-L3 | The book takes the Faction panel's key (comma); chapter hotkeys exist, unbound; F6 and semicolon stay with Territory; Colony Relations' Journal key (Shift + Left Alt, not J as spec section 7 says) is retired with the People chapter, in a Colony Relations release | Default + reading | design 5 |
| D-L4 | The book pauses the single-player game while open, setting `ledger.pauseWhileOpen` (default true). The spec asks for a setting and gives no default; true matches vanilla's own menus | Ours | GT 6, design 6 |
| D-L5 | Up to 5 pinned trackers (spec default); HUD layer `colonynations:ledger_trackers` above `minecraft:boss_overlay`, right edge below the status-effect icons, hidden under F1 and F3; position, scale and opacity are display options | Default + ours (placement) | GT 4, design 7.2 |
| D-L6 | World Settings: the first in-game edit in a world copies the shared `config/<mod>-server.toml` into `<world>/serverconfig/`, so that world keeps its own settings from the next load on (the spec says settings are per world; NeoForge shares them unless the copy exists) | Ours (from GT) | GT 8, design 6 |
| D-L7 | Physical book item and key, the key as the main way in (spec default). The item is given when the player's faction is founded (first colony) and can be crafted again | Default + ours (when given) | design 5 |
| D-L8 | Decision queue order: `U = P / max(t, 0.05)` (P: Critical 3, Decision 2, Info 1; t: in-game days left); no deadline sorts last, oldest first. The spec's "time left x priority" read literally would rank later deadlines first | Reading | design 7.1 |
| D-L9 | Chronicle retention: 120 realm days in full, then one summary per 30-day month per chapter (config). The spec says "configurable" and gives no number | Ours | design 7.2 |
| D-L10 | The earlier standalone event windows (Colony Relations' event windows, Colony Nations' chat event cards) open as the decision card; no separate window (spec open-decision default). Built in Phase 4 | Default | design 4, 7 |
| D-L11 | One player, offline, single-player world. Code stays side-safe (client classes only under `ledger/client`, reached through `Dist.CLIENT` subscribers) but nothing is designed or tested for multiplayer | Default (spec target) | design 1 |
| D-L12 | Ledger state (pins, bookmarks, last pages, "since you last looked" markers, Chronicle, alerts, decision queue) lives in the world save as `SavedData` `colonynations_ledger` (versioned, namespaced); display options live in the client config | Reading (audit fix S09-5) | design 6 |
| D-L13 | Colony Relations, Colony Freight and Colony Minds register their chapters over NeoForge InterModComms with JDK functional types only (method `ledger_register`, `api` = 1), the pattern of `integration/FaithLink`; neither mod needs the other on its classpath | Ours | design 3 |
| D-L14 | Switch `ledger.enabled` (default true). Off: the book's key, item and HUD do nothing and every earlier screen keeps working. Earlier screens are retired only in Phase 3c, once the book covers them | Default (Rule 8) + ours (timing) | design 1 |
| D-L15 | The Ledger's settings live in their own config files (`colonynations-ledger-server.toml`, `colonynations-ledger-client.toml`), so the module never edits the shared `colonynations-server.toml` that every faction thread adds to | Ours (Phase 1) | design 10 |
| D-L16 | The book is given once, the first time the player belongs to a faction (member or owner of a player faction), which covers founding the first colony; the mark is kept per player in `colonynations_ledger`, so losing the book means crafting another (book and emerald) | Reading of D-L7 (Phase 1) | design 10 |
| D-L17 | Until a chapter's pages exist, its cover names the screen that shows that information today and, where it is a window of ours, opens it (Faction panel for Realm, Settlements, Diplomacy and War; the territory map for Territory) | Ours (Phase 1) | design 10 |
| D-L18 | API version 1 has pages only. The chapters are the book's fixed list; `registerChapter` and the other registrations (alerts, decisions, trackers, search, codex, Chronicle) and the IMC route arrive with the phase or mod that first needs them, as later versions | Ours (Phase 2) | design 11 |
| D-L19 | Realm and Diplomacy pages are built from the Faction panel's server code, so they show its facts and its discovery rule unchanged; their blocks are styled text, links and action buttons. Stat bars, chips, portrait cards and inline links come in Phase 3a; the Town Hall Nations bookmark's treaty and proposal lists stay there until Phase 3c | Ours (Phase 2) | design 11 |
| D-L20 | The answer to a button pressed on a page stays in its status line for 100 server ticks (5 seconds) of updates, then the page's own status returns | Ours (Phase 2) | design 11 |
| D-L21 | A paused game sends no updates (they count server ticks); the book shows the page as built and says so, and a page asked for while paused shows a "opening" line with a hint to reopen the book | Reading of design 6 (Phase 2) | design 11 |
| D-L22 | Government, Captives, Outposts, Treasury and Markets pages are the Town Hall's Government bookmark, asked through the window's own server entry and checks (a colony of the faction the player manages; the capital first). Only "gov:" actions run through them | Ours (Phase 3a) | design 12 |
| D-L23 | Phase 3a in two parts: part 1 the pages; part 2 the capital and Core Buildings page and the op-only command review (SP-12) | Ours (Phase 3a) | design 12 |
| D-L24 | SP-12 for Government, War and Settlements: no Ledger control is added, because the player's controls are already on pages and the player-facing commands are permission level 0; the level-2 commands are admin and test tooling. "Open hut window" and "Locate building" (D-L2) move to Phase 3c, which moves the Town Hall screens | Ours (Phase 3a part 2) | design 12 |
| D-L25 | The book has its own client actions: a block whose action starts with "client:" runs on the client and is never sent to the server; Phase 3b has one, "client:territory_map" (opens the schematic map). Another mod cannot send one (IMC drops it) | Ours (Phase 3b) | design 13 |
| D-L26 | IMC contract as built: chapters Logistics and People only; provider `BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>>` (design 3 said `Function<ServerPlayer, ...>`; the second argument carries the link's entity, the pressed action, the day and the faction, which a page needs to answer a button) | Ours (Phase 3b) | design 13 |
| D-L27 | Territory names, counts and links a neighbour only when the player or their faction has met it (the map layer's own rule, D-T8); borders with factions not met are counted together; capital distance is not shown | Ours (Phase 3b) | design 13 |
| D-L28 | A bookmark button that opens a page the book does not have yet is shown as plain text, not as a button that does nothing; such pages arrive with their chapters (events and the Nations ledger: Chronicle, Phase 4) | Ours (Phase 3b) | design 13 |
| D-L29 | The Town Hall bookmark windows link to the book by a first row added on the server, only on the window's request path and only while the book is on; the window opens the book on the client (`book:` prefix). Reason: the server knows the page and whether the book is on; the windows need no client-side knowledge of the book | Ours (Phase 3c) | design 14 |
| D-L30 | Chapter keys exist for all 15 chapters, unbound by default (spec 7), each opening its chapter's cover | Spec 09 section 7 | design 14 |
| D-L31 | The Capitals news "Show" link opens the book at the faction's Diplomacy Settlements page (the panel only with the book off), so the panel is not a second way in while the book is on | Ours (Phase 3c) | design 14 |
| D-L32 | Phase 3c in two parts: part 1 links and keys; part 2 the hut window in range and "Locate building" (D-L2) | Ours (Phase 3c) | roadmap |
| D-L33 | The hut button closes the book and opens MineColonies' own window instead of a layer over the book (D-L2 said "as a layer"): BlockUI windows replace the screen, and a layer needs MineColonies' window code to cooperate, which its API does not offer. "Locate" uses MineColonies' own outline (`HighlightManager`, a client class outside its `api` package, called directly: no Mixin, no reflection) for 60 s plus a chat line with distance and direction; no particle trail | Ours (Phase 3c part 2) | design 15 |
| D-L34 | Alert lifetimes in Ledger ticks: Info 1 realm day, Decision 2, Critical 3; a repeated message refreshes the old alert; 64 per player at most | Ours (Phase 4) | design 16 |
| D-L35 | An alert or Chronicle argument that starts with `#` is a translation key, the rest is literal text, so saved messages stay translatable | Ours (Phase 4) | design 16 |
| D-L36 | The Settings alerts page (mute per chapter) is served by the server, because the mute list is saved with the player's Ledger memory | Ours (Phase 4) | design 16 |
| D-L37 | A Chronicle entry shows only to a reader whose faction knows every faction it names (heard of or better); month summaries are counts and show to all | Ours (Phase 4), from the discovery rule | design 16 |
| D-L38 | A diplomatic event's decision card is the Nations bookmark's event page shown in the book, so Choose runs the same action and checks as the Town Hall; the government event's card is the Government chapter's events page; the chat card stays | Ours (Phase 4), from D-L10 | design 17 |
| D-L39 | "Since you last looked" for the Chronicle counts entries added after the player's marker; opening the Chronicle moves the marker | Ours (Phase 4) | design 17 |
| D-L40 | HUD trackers: boxes on the right edge 52 GUI pixels from the top, hidden under F1 and F3, drawn on top of the chat and container screens where a click opens the page; scale, opacity, side and top offset are client options | Ours (Phase 4), from D-L5 | design 18 |
| D-L41 | Per-chapter "since you last looked" marks, unread dots and cover status lines move to Phase 5 with the index (each needs a per-chapter change feed that the index builds anyway) | Ours (Phase 4) | design 18, roadmap |
| D-L42 | Codex articles are assembled from the modules' own data and lang keys (governments, traditions), each ending with its Historical Basis anchor and institution source labels; an entry without an anchor is not shown, and `validate_data.py` checks the texts and anchors | Ours (Phase 5), Rule 1 | design 19 |
| D-L43 | Search matches names as the world stores them and translated titles (chapters, Codex articles) by their id's words, because the server cannot translate; a reader in another language finds names but not those titles | Ours (Phase 5) | design 20 |
| D-L44 | The index is built per request on the server from what the Faction panel shows the reader (a faction heard of by name only; its leader and settlements once met), not sent to the client and kept by difference off the main thread as the roadmap first said: nothing about an unknown faction can reach the client, and a small save needs no cache | Ours (Phase 5), from the discovery rule | design 20, roadmap |
| D-L45 | "Since you last looked" per chapter counts the chapter's alerts raised after the player last left the chapter (moving to another chapter, the book's own pages, closing, logging out); staying in a chapter changes nothing, so its cover keeps saying what was new on arrival | Ours (Phase 5), from D-L41 | design 21 |
| D-L46 | Good and bad lines carry a text mark ("+ " and "! ") in every palette, not only in the colourblind one: the spec's "never color alone" (5.2) is a rule, not an option | Ours (Phase 6), spec 5.2 | design 23 |
| D-L47 | Keyboard reach: Up and Down walk only the open page's rows with a button and Enter presses the chosen one; Tab enters and leaves the search box; the spread's contents list is reached through Left and Right, not walked | Ours (Phase 6), spec 5.3 | design 23 |
| D-L48 | A button label too wide for its button (a longer translation) is drawn smaller, down to scale 0.45, instead of growing the button: the book's layout stays the same in every language | Ours (Phase 6) | design 23 |
| D-L49 | The pseudo-locale is a resource pack that overrides en_us.json rather than a new language entry: it needs no language registration in the mod (whether a mod's pack.mcmeta can add a language is not checked) and leaves the shipped jar unchanged | Ours (Phase 6), Rule 7 | design 23 |

## Risks (R-L)

| Id | Risk | Likelihood / impact | Mitigation | Phase |
|---|---|---|---|---|
| R-L1 | Clicking a link inside a line of text needs the style at a pixel position; whether `StringSplitter#componentStyleAtWidth` gives it in BlockUI's text element is `UNVERIFIED` | Medium / low | Fallback: each link laid out as its own transparent button over the text | 1 |
| R-L2 | BlockUI is read at tag `v1.21.1-1.0.212-snapshot`; whether that is byte-identical to the pack's CurseForge file 7541336 is `UNVERIFIED` | Low / medium | Compile against the pack's exact CurseForge file (already done for every addon); a GameTest opens the book window on the CI server | 1 |
| R-L3 | Whether a paused integrated server still answers client packets is `UNVERIFIED` | Medium / medium | Phase 1 (built): the server sends the pause setting and the saved place before the window opens, and the place is saved when the book closes, so the shell needs no answer while paused. Phase 2 (built): pages cached on the client and marked while paused; a page asked for while paused says to reopen the book if it does not come (D-L21). Still to check in the MineColonies Addons Test instance: whether a page asked for while paused is answered | 1, 2 |
| R-L4 | At GUI scale 1 on small screens, or below 320x240, a 374-wide spread runs off the edge or its text goes soft | Medium / low | Single-page layout when the spread's scale would fall below 1 (GT 1.8); tested at GUI scales 1 to 4 on three screen sizes | 1, 6 |
| R-L5 | BlockUI's `BOScreen` drops mouse buttons 4 and 5 (back and forward); the GLFW constant names are `UNVERIFIED` (values 3 and 4, zero-based) | Low / low | Own `BOScreen` subclass, as BlockUI's `HookWindow` does; keys and on-page buttons do the same thing | 1 |
| R-L6 | The tracker HUD may overlap Xaero's Minimap (top left by default, movable; where Scott keeps it is `UNVERIFIED`), the raid boss bar or the effect icons | Medium / low | Right-edge default below the effect icons; position, scale and opacity options; hidden under F1 and F3 | 4 |
| R-L7 | A player may expect any hut window to work from the book; MineColonies drops building actions beyond 15 blocks without a message | High / medium | D-L2: the button appears only in range; otherwise "Locate building" and a read-only page that says why | 3 |
| R-L8 | Whether Patchouli is in the MineColonies Addons Test instance is `UNVERIFIED` (it is in Arcanus Ex Machina) | Low / none | D-L1 needs no guidebook mod | 0 |
| R-L9 | Chapters for Colony Relations, Colony Freight and Colony Minds need a release of each of those mods, and none has an active thread | High / medium | IMC contract (D-L13) so they can come later; their chapters show "not installed" until then; ask the coordinator who builds them | 3 |
| R-L10 | Many controls exist only as op-level (level 2) commands, which in single player need cheats on (`UNVERIFIED`, general knowledge) | Medium / medium | Every control the player needs gets a Ledger control (audit SP-12); checked page by page | 2, 3 |
| R-L11 | Things that may go online: spark uploads profiler reports and vanilla fetches skins from Mojang's servers (both `UNVERIFIED`, general knowledge) | Low / low | Portraits fall back to the default skin offline; the Ledger itself makes no network call | 2 |
| R-L12 | Large pages (all factions, a long Chronicle, the A-Z index) may exceed the 32 KB snapshot budget | Medium / medium | Paged lists, snapshot size asserted in GameTests, the index sent compressed and updated by difference | 2, 4, 5 |
| R-L13 | The answer to Q-L1 changes how several modules count days; four definitions exist today (SP-3) | High / medium | The Ledger shows one realm day number (`WorldState.day`) whatever the answer; the modules' change requests follow Q-L1 | 0, 4 |
| R-L14 | Phase 3 moves screens other threads own (Government, Outposts, Economy, Religion, Capitals) and touches shared files (`en_us.json`, keybind registry, Town Hall tabs) | High / medium | Pages are data from each module's provider; only additive changes to shared files; message the owner thread before changing a signature; take theirs for `en_us.json` and regenerate on merge | 2, 3 |
| R-L15 | Spec section 7 names screens that differ from the code (the Dispatch Board is a Warehouse tab, not a "Dispatch Office"; the Outpost "hub window" is a Town Hall bookmark; Colony Relations' Dialogue window is not listed) | Certain / low | Follow the code; listed in design 4 | 3 |
| R-L16 | A per-world `serverconfig` copy (D-L6) is read only at the next world load, and stops picking up new defaults from later mod updates | Medium / low | The page says "applies on next load"; options marked as live are applied at once through the `ModConfigSpec`; Settings shows which values differ from the defaults | 6 |
| R-L17 | The book draws MineColonies' own textures (parchment, ribbons, seals) by reference; a MineColonies update could rename or move them | Low / medium | Pinned to MineColonies 1.1.1420; a GameTest or startup check logs one line per missing texture and the book falls back to plain panels | 1 |
| R-L18 | The open page is rebuilt every 10 server ticks through the Faction panel's code; on a large world the Statistics page (Balance of Power estimates) may cost more than the spec's budget | Medium / low | Only the open page of the one player is rebuilt, only sent on change; measured in Phase 6 (spec "Performance"); `UPDATE_TICKS` can rise | 2, 6 |
| R-L19 | Territory: the neighbours list is not GameTested with real adjacency (only the cover, the map button and the filter rule by reading); "Open on Xaero's World Map" is not built, because opening Xaero's map from code needs a Xaero class not verified here (`UNVERIFIED`; Xaero is closed source and its jar was not readable from the sandbox) | Low / low | In-game check (open Territory next to a met neighbour); the map button opens the schematic map; Xaero's own key opens its map | 3b |
| R-L20 | `HighlightManager` and `TimedBoxRenderData` are in MineColonies' `core` package, not its API, so a MineColonies update may move them; the hut button and the whole Buildings page are unseen in game | Low / medium | Compile against the pinned MineColonies in CI; on an update, check `core/client/render/worldevent`; in-game check: Open next to a hut, Locate from afar | 3c |
| R-L21 | That the single-player server stops ticking while the game is paused is general knowledge, not read in Minecraft's code (`UNVERIFIED`); if it ticked, alert timers would run on during a pause | Low / low | The GameTest proves timers follow server ticks only; in-game check: pause for a minute and see the days left unchanged | 4 |
| R-L22 | The toast is drawn with vanilla's `Toast` interface and the `toast/advancement` sprite as Patchouli 1.21.1 does; not seen in game. A long message shows only its first line | Low / low | In-game check: a war declared on you shows the toast; Settings turns it off; Today has the whole message | 4 |
| R-L23 | The tracker layer and its clicks over the chat and inventory screens are unseen in game; the default spot may overlap another mod's HUD (Xaero's minimap can be moved there) | Medium / low | Client options move, shrink or fade it; in-game check: pin a decision, see it under the effect icons, F1 and F3 hide it, click it in the inventory | 4 |
| R-L24 | The index is built on the server thread for each Index page and each search; on a world with many known factions and settlements it may cost more than the spec's budget | Low / low | Built only for an open Index page (rebuilt with it every 10 ticks, like any open page, R-L18); measured in Phase 6; a per-day cache can be added if it shows | 5 |
| R-L25 | The ribbon dots, the contents' "new" counts and the cover status lines are unseen in game; a chapter's count only covers alerts (other news of a chapter shows in the Chronicle) | Low / low | In-game check: get an alert in War, see the dot and "1 new", open War, leave it, see them go | 5 |
| R-L26 | The client budgets (book open under 100 ms, under 5 ms of Ledger work per frame) are not measured: the CI server draws no window | Medium / low | In-game check on Scott's PC (F3 frame time while turning pages; open time by eye against the key press); the server side is measured (design 22) | 6 |
| R-L27 | The Diplomacy cover lists every known faction on one page: 40 factions took 21,723 bytes, so about 60 (a straight-line estimate) would reach the 32 KB limit and be trimmed (the last ones cut, with a line saying so) | Low / low | The Index and search reach every faction; if a world gets there, split the cover by letter or by standing | 6 |
| R-L28 | The overflow check uses glyph widths estimated from memory of Minecraft's default font (UNVERIFIED): a label it passes may still overflow in game, or one it flags may fit | Low / low | Labels shrink to fit by the font's real width in game (D-L48), so the estimate only orders the risk; in-game check with the pseudo pack (ux-test-plan.md) | 6 |
| R-L29 | Text size, the palette, the keyboard row marker, the tooltips and shrunk labels are unseen in game | Medium / low | In-game checks in ux-test-plan.md; all are client display only and switch back from Settings | 6 |

## Open questions for Scott (Q-L)

| Id | Question | Default being built | What changes if he answers otherwise |
|---|---|---|---|
| Q-L1 | Should a slept night count as a day for the faction systems? (SP-3) | Spec 09 default: no; daily systems count elapsed game time, so sleeping does not advance them | If yes, day counts follow the sun, as Colony Nations does now (`dayTime / 24000`); the Ledger's dates follow either way, and the change requests to the other modules (single-player-audit section 4) change |

Not questions (no decision needed unless Scott wants otherwise): the CR-00 wording for spec 00 (SP-11) waits for his
next edit of the prompts; removing the multi-human features (SP-1) follows spec 09's own rule.

## `UNVERIFIED` items

| Item | Where | Risk |
|---|---|---|
| BlockUI tag vs the pack's CurseForge file 7541336 | GT sources | R-L2 |
| `StringSplitter#componentStyleAtWidth` for clickable spans | GT 1.3 | R-L1 |
| GLFW constant names for mouse buttons 4 and 5 | GT 1.7 | R-L5 |
| Patchouli in the MineColonies Addons Test instance | GT 3 | R-L8 |
| Where Scott keeps Xaero's Minimap | GT 4 | R-L6 |
| A paused integrated server answering packets | GT 6 | R-L3 |
| Op-level commands need cheats in single player | SP-12 | R-L10 |
| A Xaero class to open its World Map from code | design 13 | R-L19 |
| spark uploads by default; skins fetched online | SP-10 | R-L11 |
