# Realm Ledger (spec 09): design

Phase 0 version, 2026-12-08. This is the plan the phases build; each phase adds its as-built section here, as the other
Factions modules do. Facts are from [ground-truth.md](ground-truth.md) (GT); decisions D-L and risks R-L are in
[risks-and-questions.md](risks-and-questions.md); the single-player audit is [single-player-audit.md](single-player-audit.md).

## 1. What the module is

- One book, the **Realm Ledger**, holds every faction-wide screen of the project (spec 09 sections 1 to 7). Modules
  register chapters, pages, alerts, decisions, trackers, search entries and Codex articles through one registry.
- Hut windows stay native MineColonies windows and are cross-linked from the book (spec 09, "Relationship to other
  modules").
- It lives inside Colony Nations ("Factions core"), package `com.aexm.colonynations.ledger`, with the sub-packages
  the spec lists (deliverable 4): `api`, `book`, `pages`, `components`, `alerts`, `decisions`, `trackers`,
  `chronicle`, `codex`, `search`, `net`, `data`, `config`.
- Switch (Rule 8): config section `ledger`, `enabled` (default true). With it off the book's key, item and HUD do
  nothing and every earlier screen keeps working as today (D-L14). Earlier screens are only retired in Phase 3c, once
  the book covers them.
- Target: one player, offline, single-player world (spec 09 "Target environment"). The "server" is the integrated
  server; every page is built there and sent to the client in packets. Code stays side-safe (client classes only under
  `ledger/client` and reached through `Dist.CLIENT` subscribers, as `ui/` is today), but nothing is designed or tested
  for multiplayer (D-L11).

## 2. Framework (D-L1)

BlockUI throughout, Codex included: neither Patchouli nor Modonomicon shows live data, and a second engine would split
search, the index, bookmarks and links (GT section 3). The gaps BlockUI leaves are filled by our own panes registered
with `Loader.INSTANCE.register` (GT 1.1), all prefixed `ledger_`:

| Pane (tag) | Fills | GT |
|---|---|---|
| `ledger_linktext` | text whose spans are links (click maps to line and span; fallback: a transparent button per link) | 1.3, R-L1 |
| `ledger_page` | a page with a fold animation timed from the clock in `drawSelf` (render timing only) | 1.6 |
| `ledger_scrollbar` | parchment scrollbar (BlockUI's colours are fixed) | 1.2 |
| `ledger_statbar`, `ledger_sparkline`, `ledger_timeline`, `ledger_chip` | spec 5.1 components | 1.5 |

The book window installs its own `BOScreen` subclass, as BlockUI's `HookWindow` does, to receive mouse back and
forward (GT 1.7, R-L5).

Look (GT section 5): MineColonies' parchment, red titles, black body text, the vanilla font, ribbon bookmarks along the
edge and red wax seal buttons, drawn from MineColonies' own jar by reference. Two layouts: a two-page spread (about
374x243, the size of the town hall book) and a single page (about 190x243) used when the spread would have to shrink
below scale 1 (GT 1.8).

## 3. Registry API (versioned)

The spec's signatures are illustrative (section 6). The real API, `ledger/api/LedgerApi`, version 1:

| Call | Takes | Notes |
|---|---|---|
| `registerChapter(ChapterDef)` | id, title key, ribbon colour, icon, order, owner module, `enabled` supplier | A chapter whose module is off is hidden. |
| `registerPage(PageDef)` | id, chapter, template, `PageProvider`, visibility rule, parent page (for the breadcrumb) | "Visibility rule" replaces the spec's "permissions" (audit fix S09-1): discovery and intelligence of the player's faction only. |
| `registerAlertSource`, `registerDecisionSource`, `registerTrackable`, `registerSearchProvider`, `registerCodexEntry`, `registerDeepLink` | as spec section 6 | Phases 4 and 5 |
| `chronicle(ChronicleEntry)` | day, chapter tag, linked entities, summary key and arguments | Phase 4 |

- **Pages are data, not code on the client.** A `PageProvider` runs on the server thread and returns a `PageSnapshot`:
  a list of typed blocks (heading, text with links, stat bar, table rows, portrait card, chip, map tile, decision card),
  each carrying translation keys and arguments, never resolved strings (server-side `Component.getString()` is
  unreliable for translatable text; Religion thread gotcha). Templates on the client lay the blocks out. So a module
  adds a page without client code, and a new kind of block is added to the shared library, never a new window
  (spec 6, ownership rule).
- **Server filtering.** A provider gets a `LedgerContext` (the player's faction, its insight on each faction, the day)
  and may only read through it; the GameTest of Phase 2 checks that hidden data never reaches the client.
- **Snapshots.** Built only for the page that is open, sent on open, then updates at most every 10 server ticks per
  open page (the spec's 2 a second, counted in ticks so a pause freezes it); at most 32 KB each (spec "Performance").
  Client cache per page with a size budget.
- **Other mods** (Colony Relations, Colony Freight, Colony Minds) are separate jars. They register over NeoForge
  InterModComms with JDK functional types only, the pattern `integration/FaithLink` and `RelationsLink` already use, so
  neither mod needs the other on its classpath (D-L13). Method `ledger_register`, payload a `Map<String, Object>` with
  `api` = 1, the chapter and page definitions, and a `Function<ServerPlayer, List<Map<String, Object>>>` provider
  whose blocks use the same block types. Each needs a release of that mod (R-L9).

## 4. Information architecture (draft; the final tree is a Phase 1 deliverable)

Chapters as spec section 2. Where each one's content comes from today (audit code section 4):

| Chapter | Built from today's screens | Owner module(s) and thread |
|---|---|---|
| Today | new; Colony Nations' chat event cards, Colony Relations' decision windows and login reminder | 09 (this thread) |
| I. Realm | Faction panel Overview and Statistics tabs, Balance of Power rows | 02, 04 |
| II. Settlements | Faction panel Settlements tab, capital page, Outpost bookmark (listed), Core Buildings tab (linked) | 02, 05, 08 (10 later) |
| III. Government | Town Hall Government bookmark (overview, council, policies, reforms, institutions, captives) | 01 |
| IV. Diplomacy | Town Hall Nations bookmark (nations, treaties, proposals), Faction panel Relations and Diplomacy tabs, AI-town talk (linked) | Factions core, 01, 04 |
| V. War | War Room, war rows, captives and ransom | 01 |
| VI. Territory | the F6 schematic map, adjacency; "Open on Xaero's World Map" | 03 |
| VII. Economy | Government bookmark Treasury and Markets pages, Faction panel Economy tab, trade and projects boards | 06 |
| VIII. Faith | Town Hall Religion bookmark | 07 |
| IX. Logistics | Colony Freight's Dispatch tab summary and KPIs (the tab stays in the Warehouse window) | Colony Freight, by IMC |
| X. People | Colony Relations' Journal, Social page, family tree; Colony Minds' decision explanations and hazard reports | Colony Relations, Colony Minds, by IMC |
| XI. Chronicle | the Nations Ledger page, faction history, news lines in chat | 09; every module writes |
| XII. Codex | historical basis pages of Government, Religion, Outposts forms, Capitals | 09; every module writes |
| Index and Settings | new: A-Z index, keys, display options, World Settings, pause toggle | 09 |

Three-click rule: Today, then the table of contents (one click), a chapter cover (two), a page (three). Deeper
entities (a faction's leader page, a settlement) are reached from a chapter's list page in the third click or by a
link, search or bookmark. Each Phase writes the click path of the pages it adds, and the Phase 6 UX test checks them.

Differences between spec section 7 and the code (R-L15): the Dispatch Board is a tab of the Warehouse window, not a
"Dispatch Office"; the Outpost "hub window" is a Town Hall bookmark on the outpost's own Town Hall; Colony Relations'
Dialogue window (Talk key) is not in section 7 and stays native, linked from People.

## 5. Navigation

- Link ids are strings, `<chapter>/<page>[/<entity>]`, for example `diplomacy/faction/12`. A `DeepLinkHandler`
  resolves a link to a page or to an in-world action. The client keeps a back and forward history (buttons, keys and
  mouse side buttons) and the last page and scroll position of each chapter.
- In-world actions: "Show on map" (a Xaero waypoint when Xaero is loaded, else the schematic map), "Locate building"
  (a particle trail or waypoint), "Open hut window" only within 15 blocks of the hut with `ACCESS_HUTS`, opened as a
  layer over the book (D-L2, GT section 2).
- Keys (D-L3): the book takes the Faction panel's key, comma (`key.colonynations.panel` today, conflict-checked in
  `faction/KeybindRegistry`); the Faction panel becomes reachable from the book until Phase 3 moves its tabs into
  chapters. Chapter hotkeys exist, unbound. F6 (schematic map) and semicolon (Xaero layer) stay with the Territory
  module. Colony Relations' Journal key (Shift + Left Alt) is retired when the People chapter lands, in a Colony
  Relations release. The shared list stays `faction/KeybindRegistry` and `docs/factions/keybinds.md`, kept by this module
  from now on.
- Physical book item (D-L7): given when the player's faction is founded (first colony), craftable again; the key is
  the main way in.

## 6. Time, pause and save

- **Timers.** Every Ledger timer that changes state (alert expiry, decision time left, tracker countdowns, Chronicle
  retention) counts server game ticks, so a pause freezes it and save and reload resumes it exactly. Render timing
  (page-turn animation, toast display, client-side refresh) may use real time because it changes no game state (audit
  fix S09-2).
- **Dates.** The Chronicle and every "day N" the player sees use one realm day number: Colony Nations' `WorldState.day`,
  so the book agrees with the faction modules. How that day is counted (slept nights or elapsed ticks) is question
  Q-L1 for Scott; the Ledger follows his answer.
- **Pause (D-L4).** The book's window returns the world setting `ledger.pauseWhileOpen` (default true) from
  `doesWindowPauseGame()` (GT section 6). Because it is not yet known whether a paused integrated server answers packets
  (R-L3), the book asks for its first page before the pause takes effect, keeps the last snapshot of each visited page
  and shows cached pages while paused with a "paused" mark; Phase 1 tests the real behaviour in the MineColonies Addons
  Test instance and simplifies this if the server does answer.
- **Where data lives (audit fix S09-5, D-L12).** In the world save, as `SavedData` `colonynations_ledger` (versioned,
  namespaced, migratable): pins, personal bookmarks, last page per chapter, "since you last looked" markers, the
  Chronicle, alerts, the decision queue and pinned trackers. In the client config: display options (scale, colourblind
  palette, text size, HUD position, scale and opacity, animation on or off).
- **World Settings (D-L6).** The Settings chapter edits every module's SERVER options in game. The client sends the
  change; the integrated server validates it against the `ModConfigSpec` and saves. The first edit in a world copies
  the shared `config/<mod>-server.toml` into `<world>/serverconfig/`, so that world keeps its own settings; FML picks
  the per-world file at the next world load (GT section 8), which the page tells the player.

## 7. Tracking (spec section 4; built in Phase 4)

### 7.1 Order of the decision queue (Rule 10)

The spec says "by urgency (time left x priority)". Read literally, more time left would rank higher; we read it as
urgency rising with priority and falling with time left (D-L8, flagged):

`U = P / max(t, 0.05)`, where `P` is the priority weight (Critical 3, Decision 2, Info 1) and `t` the in-game days
left. A decision with no deadline has `U = 0` and sorts after the rest, oldest first. Ties: older first.

Worked example: a Decision with 2 days left has U = 2 / 2 = 1.0; a Critical one with 5 days left U = 3 / 5 = 0.6; a
Decision with 0.5 days left U = 2 / 0.5 = 4.0; one with 0.01 days left U = 2 / 0.05 = 40 (the floor keeps it finite).
Order: 40, 4.0, 1.0, 0.6.

### 7.2 Alerts, trackers, Chronicle

- Alerts: priority Critical (red), Decision (gold), Info (grey), always with an icon and text as well as the colour;
  a one-line message, a deep link, an expiry in game ticks and the module that raised it. Critical alerts show a toast.
  Related alerts collapse ("3 caravans delayed"). Mutable per chapter in Settings.
- Trackers (D-L5): up to 5 pinned, a HUD layer `colonynations:ledger_trackers` registered above `minecraft:boss_overlay`,
  right edge below the status-effect icons by default, hidden under F1 and F3 (GT section 4), clickable over the chat
  and inventory screens.
- Chronicle retention (D-L9): 120 realm days in full, then one summary per 30-day month per chapter.
- "Where you left off": on world load Today lists the open decisions, pinned trackers and the last Chronicle entries of
  the previous session. "Since you last looked": each chapter compares its entries with the player's marker.

## 8. Performance (spec "Performance", restated for one PC; audit fix S09-3)

| Budget | Value | Measured how |
|---|---|---|
| Book open | under 100 ms from the key press to a drawn first page, snapshots asynchronous | client timer in a debug build, Phase 6 |
| Ledger work per frame | under 5 ms on the render thread | same |
| Snapshot | under 32 KB per page | encoded size, asserted in GameTests |
| Snapshot building | on the server thread, only for open pages; heavy jobs (search index) off the main thread | NeoForge profiler or spark on Scott's PC, Phase 6 |

## 9. Rule notes

- Rule 1: the Ledger adds no historical claim of its own. Codex articles show the module's own Historical Basis text and
  sources; a Codex entry with a historical claim must carry its source ids (validator, Phase 5).
- Rule 7: every string is a translation key, generated by `tools/textgen/ledger.py` into `en_us.json` like the other
  modules' text; a pseudo-locale for overflow tests in Phase 6.
- Rule 9: the Ledger is an interface and adds no player or AI choice; it shows each module's choices with their costs.
- Rule 11: "Realm Ledger", "Chronicle", "Codex" and "ribbon bookmarks" are generic words; no layout, icon or text is
  taken from another game.
