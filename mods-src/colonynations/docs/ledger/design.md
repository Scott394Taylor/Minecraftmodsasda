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

The spec's signatures are illustrative (section 6). The plan for `ledger/api/LedgerApi` is below; what version 1
actually has (Phase 2) is in section 11: pages only, with the chapters fixed by the book (D-L18).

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

## 4. Information architecture (chapter tree fixed in Phase 1)

Chapters as spec section 2. Where each one's content comes from today (audit code section 4):

| Chapter | Built from today's screens | Owner module(s) and thread |
|---|---|---|
| Today | new; Colony Nations' chat event cards, Colony Relations' decision windows and login reminder | 09 (this thread) |
| I. Realm | Faction panel Overview and Statistics tabs, Balance of Power rows | 02, 04 |
| II. Settlements | Faction panel Settlements tab, capital page, Outpost bookmark (listed), Core Buildings tab (linked); reserved for spec 10: province page (regions, owner, Public Order, decrees, governor, decree action) and settlement page (tier, Allegiance with its pressure breakdown, culture progress, buy-chunk action, building-cap use) | 02, 05, 08, 10 |
| III. Government | Town Hall Government bookmark (overview, council, policies, reforms, institutions, captives) | 01 |
| IV. Diplomacy | Town Hall Nations bookmark (nations, treaties, proposals), Faction panel Relations and Diplomacy tabs, AI-town talk (linked); reserved for spec 10: leader pages (agendas, attitude, reliability, grievances, promises), the deal screen with its willingness bar and counter-offers, minor factions, Coalition Crises, the optional Grand Council | Factions core, 01, 04, 10 |
| V. War | War Room, war rows, captives and ransom; reserved for spec 10: siege timers (a HUD tracker, Phase 4) and the after-capture choice (a decision card, Phase 4) | 01, 10 |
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

## 10. As built: Phase 1, the book shell (0.105.0-ledger1, provisional)

- **Package** `com.aexm.colonynations.ledger`: `book/` (pure: `Chapter`, `LinkId`, `History`, `BookLayout`), `data/`
  (`LedgerMemory` pure, `LedgerSavedData`), `config/`, `net/`, `item/`, `LedgerService`, `LedgerModule` (one call from
  the mod constructor), and `client/` (only reached on the client). The roadmap's `components` package is not needed
  yet: Phase 1's pages are rows of text and buttons in BlockUI lists.
- **Chapters** (`Chapter`): Today, I Realm to XII Codex, Index, Settings, each with a ribbon colour and the Ledger
  phase that fills it (2, 3a, 3b, 4, 5). Link ids `<chapter>/<page>[/<entity>]` (`LinkId`: ids `[a-z0-9_]{1,32}`,
  entity at most 64 characters without `/` or `|`; anything else parses to null and is never kept). The contents is
  `today/contents`; a chapter's cover is `<chapter>/cover`.
- **Configs in their own files (D-L15)**: server `colonynations-ledger-server.toml`, section `ledger`: `enabled`,
  `pauseWhileOpen`, `giveBook` (all true); client `colonynations-ledger-client.toml`: `layout` (AUTO, SPREAD, SINGLE)
  and `animations` (true). The shared `colonynations-server.toml` is not touched. A world's own copy goes in
  `<world>/serverconfig/` as usual (ground truth section 8).
- **Opening (R-L3)**: the key (comma, `key.colonynations.panel`, now named "Realm Ledger") sends `ledger_request`; the
  server answers `ledger_open` (enabled, pause, last page, the chapters' places) before any window opens, so nothing
  waits on a paused server. With the Ledger off the answer opens the Faction panel exactly as before (D-L14). The book
  item asks the same way; with the Ledger off it only says so.
- **Window** (`client/WindowLedger`, layouts `gui/ledger/book.xml` 392 x 243 and `book_single.xml` 208 x 243):
  spread = contents on the left page, the open page on the right (MineColonies' town hall book texture); single page
  = builder paper, the contents as a page of its own. AUTO uses the spread while BlockUI would draw it at scale 1 or
  more (`BookLayout.spread`). Breadcrumb, title, rows (long rows split into three-line pieces as the Faction panel
  does), back, Contents and forward buttons. Ribbons (`RibbonPane`, drawn in our colours on the right edge; the open
  chapter's sticks out, hover shows the title, the wheel over them steps chapters). Page turn (`PageTurnPane`, 180 ms
  leaf, render time only, never takes input; off in Settings). Keys: Left and Right step chapters, Backspace or
  Alt+Left back, Alt+Right forward, Home the contents, the book's key or Escape closes; mouse buttons 4 and 5 back and
  forward (`LedgerScreen`). Pause: `doesWindowPauseGame()` returns the world's `pauseWhileOpen`.
- **Memory (D-L12)**: back and forward history lives for the session (64 each way); the last page and each chapter's
  page and scroll are sent with `ledger_save` when the book closes and kept in `colonynations_ledger` (per player
  UUID, entry version 1; a newer or unreadable entry is dropped and logged). Clicking a chapter's ribbon opens it where
  it was left; clicking the open chapter's ribbon goes back to its cover.
- **Pages in Phase 1**: the contents, every chapter's cover (its description, the phase that fills it and where its
  information is today, with an Open button to the Faction panel for Realm, Settlements, Diplomacy and War, and to the
  territory map for Territory) and the Settings chapter (layout, animation, pause shown, keys). Any other link shows
  "This page does not exist yet".
- **Book item (D-L7, D-L16)**: `colonynations:realm_ledger`, one stack, Tools and Utilities tab. Given once, the first
  time a player belongs to a faction (checked every 100 ticks; the mark is kept in `colonynations_ledger`), dropped at
  the player's feet when the inventory is full; crafted from a book and an emerald (shapeless). Texture: original pixel
  art from `tools/art/realm_ledger.py` (CI `--check`).
- **Tests**: pure `ledger/book/BookTest` (7) and `ledger/LedgerLayoutTest` (both layouts parse, have the sizes the
  layout choice assumes and every pane id the window uses); GameTest `LedgerGameTests` (batch `colonynations_ledger`:
  book given once, place kept and bad links refused, save round trip, both packets through their codecs). The CI
  server has no client, so the window itself is checked in the MineColonies Addons Test instance (roadmap Phase 1).

## 11. As built: Phase 2, registry API and the first chapters (0.108.0-ledger2, provisional)

- **API version 1** (`ledger/api`, D-L18): `LedgerApi.registerPage(PageDef(chapter, page, parent, module, provider))`,
  once per page at mod construction; a second page with the same chapter and page id is refused (throws, naming the
  owner). `page(LinkId)` finds the page for a link by its first two parts; the third part (entity) is the provider's to
  read. `pages()`, `pages(Chapter)`. Chapters are the book's fixed `Chapter` list (section 4); `registerChapter`, the
  alert, decision, tracker, search, codex and Chronicle calls and the IMC route `ledger_register` (D-L13) come with the
  phases and mods that first need them.
- **Pages are data**: a `PageProvider` gets a `LedgerContext` (player, UUID, `NationsService`, `WorldState`, the
  player's faction or null, realm day, the link, the action or "") and returns a `PageSnapshot(title, blocks, status)`.
  A `LedgerBlock` is a `Component` (translation keys and arguments, never resolved text), a style (plain, header, good,
  warn, muted) and either a link (another page) or an action (run on the server) with its button label. At most 256
  blocks and 32 KB encoded (`PageSnapshot.MAX_BYTES`); `LedgerPages.fit` trims a larger page from the end and adds
  "Lines left out because the page is full: N". Stat bars, chips, portrait cards and inline link text are not block
  types yet (D-L19).
- **Packets**: `ledger_page_request(link, action)` client to server, `ledger_page(link, found, page)` server to client.
  The server (`LedgerPages`) builds the page for that player on the server thread, sends it and keeps it as the
  player's open page; every 10 server ticks (`UPDATE_TICKS`) it builds it again and sends it only when its hash
  changed. An empty link (the book shows a page of its own: contents, Settings, a missing page), closing the book
  (`ledger_save`), logging out or stopping the server ends the updates. An unknown link is answered `found` false and
  the book shows its own "does not exist yet" page. A provider that throws is logged and shows one warning line. The
  answer to an action stays in the status line for 100 server ticks of updates (D-L20).
- **Client** (`LedgerClient`): pages cached by link (64, least recently used, cleared at logout) so back and forward
  show a page at once and the update follows; links no module serves remembered as local pages. While the game is
  paused nothing updates (updates count server ticks), so a page shows the moment it was built and says so; a page
  asked for while paused shows "Opening the page..." with a hint to reopen the book if it does not come (R-L3, D-L21).
- **First pages** (`ledger/pages/FactionPages`, module "factions"): `today/cover` (realm day, the player's faction with
  settlements and members, at peace or the number of wars, factions known, links to Realm, Diplomacy and the
  contents); `realm/cover` (the Faction panel's Overview of the own faction plus links to its tabs) and
  `realm/settlements|statistics|economy|relations|members`; `diplomacy/cover` (every faction the player knows, from the
  panel's list, each a link) and per faction (entity = faction id) `diplomacy/faction|relations|talks|settlements|
  statistics|economy` (the panel's Overview, Relations, Diplomacy, Settlements, Statistics and Economy tabs). They are
  built by the panel's own server code (`FactionPanelService.detail` and `list`), so they show the same facts and keep
  the discovery rule: an unmet faction gets the panel's refusal, which names nothing. A panel button that changes tab
  becomes a link to the matching page; any other button (pin, show on map, audience, capital actions, War Room) is an
  action the panel's code runs and re-checks on the server. Today's cover replaces Phase 1's welcome text; the
  contents is a page of its own (`today/contents`).
- **Click paths** (roadmap exit): Today (book opens there) -> Realm (1) -> a Realm tab (2). Today -> Diplomacy (1) ->
  a faction (2) -> one of its tabs (3). The contents or a ribbon reaches any chapter cover in one click.
- **Spec 10's pages** (overhaul design 16, its audit answers in overhaul ground truth 11, folded into the audit
  section 6): II. Settlements province and settlement pages, IV. Diplomacy leader, deal, minor factions, Coalition
  Crises and Grand Council pages, V. War siege trackers and the after-capture decision card, VI. Territory region and
  province legend and the migration report. They register through this API in spec 10's own phases.
- **Tests**: GameTest `LedgerPagesGameTests` (batch `colonynations_ledger`): a player faction, a met, a heard-of and an
  unmet AI faction; every registered page is built for every faction (no error line, at most 32 KB), passed through the
  page packet's codec, and no page or panel action carries the unmet faction's name, leader or settlement, nor its id
  unless the link the client sent holds it (raw bytes and
  decoded text searched; the met faction's name must arrive); every link on every page resolves; pin and unpin through
  a Diplomacy page; a 256-line page trimmed under 32 KB; requests start and stop updates. The CI server has no Xaero
  maps, so the book's pages are tested without them. Pure tests unchanged (`BookTest`, `LedgerLayoutTest`).

## 12. As built: Phase 3a part 1, Government, War and Settlements (0.109.0-ledger3a, provisional)

- **Through the Town Hall** (`ledger/pages/TownHallPages`, module "townhall", D-L22): III. Government is the Town Hall's
  Government bookmark, asked through the same server entry as that window (`DiplomacyService.view`, with its checks: a
  player colony of the faction where the player is a colony manager, the Government switch). The book speaks through
  the faction's capital when the player manages it, else the first colony of the faction they manage; without one the
  page says so. Pages: `government/cover` (the bookmark's overview, with its menu as links), `government/council`,
  `traits`, `institutions`, `basis`, `policies`, `delegation`, `reform`, `events`, `choose`, `appoint/<seat>`,
  `confirm/<government>`; also `war/captives`, `settlements/outposts`, `economy/treasury` and `economy/markets` (the
  bookmark's Captives, Outposts, Treasury and Markets pages, so its links land in the right chapter). A bookmark button
  that opens one of these pages is a Ledger link; every other button is a "gov:" action that the Government code runs
  and re-checks. A request that is not a "gov:" action sent through these pages is ignored (the page is shown).
- **V. War** cover: the faction's running wars (`Wars.wars`), each with the enemy (named only when the player may see
  it, `FactionDirectory.mayView`), the war goal, the days since it started and the score; a named enemy links to its
  Diplomacy Talks page, where the War Room is. Links to `war/captives`.
- **II. Settlements** cover: the Faction panel's Settlements tab of the own faction; `settlements/outposts` is the
  Government bookmark's Outposts page (charter, walls, abandon).
- **Part 2 (0.110.0-ledger3a2, provisional)**: `settlements/capital`, the Faction panel's capital page (Capitals: the
  capital, its Core Buildings slots and the Sovereign's Demolish with its confirmation), reached from the capital's row
  on the Settlements pages ("capital" buttons become this link). Op-only controls (SP-12, R-L10) for these chapters:
  none needed. The player's own controls here are already on pages (Government bookmark, Faction panel); the commands a
  player uses without cheats (`/colonynations faction`, `capital select|confirm|show`, `talk`, `event`) are permission
  level 0, and every level-2 command of Government, War and Settlements (`government`, `war`, `power`, `outpost`,
  `capital info|set|core|preview|gen`) is admin or test tooling (D-L24). "Open hut window" and "Locate building" (D-L2,
  R-L7) move to Phase 3c with the other Town Hall screens (D-L24).
- **Click paths**: Today -> Government (ribbon or contents, 1) -> a Government page (2) -> an appointment or a
  government to confirm (3). Today -> War (1) -> an enemy's Talks page (2). Today -> Settlements (1) -> Outposts or the
  capital (2).
- **Tests**: GameTest `LedgerTownHallGameTests` (batch `colonynations_ledger`, X 720000): a real colony for a
  QuietPlayer, wars with a met and an unmet AI faction; every page of Government, War, Settlements and Economy builds
  under 32 KB with its links resolving and never names the unmet faction; the Government cover carries its menu as
  links; War names and links the met enemy and not the unmet one; a non-"gov:" action through a Government page is
  ignored; a player without a faction gets the "no faction" line; the capital page shows the core buildings view.

## 13. As built: Phase 3b, Territory, Economy, Faith, Logistics and People (0.112.0-ledger3b, provisional)

- **VIII. Faith** (`ledger/pages/BookmarkPages`, module "bookmarks"): the Town Hall's Religion bookmark, asked through
  the same server entry and checks as the Government pages (`DiplomacyService.view` on the colony `TownHallPages.colony`
  picks, D-L22). Pages `faith/cover` (overview, with the bookmark's menu as links), `faith/composition`, `customs`,
  `clergy`, `policy`, `reform`, `codex`. Only the bookmark's own actions run through them (`rel:setpolicy:<policy>`,
  `rel:convert:<tradition>`); any other request is ignored and the page shown.
- **VII. Economy**: `economy/cover` (new) links the Treasury and Markets pages (Government bookmark, Phase 3a), the
  faction's Economy tab (`realm/economy`), the trade board and joint projects (each only while its module runs).
  The Nations bookmark's trade and projects pages through the same entry: `economy/trade` (trade board, "board"),
  `economy/market/<town>[:<lots>]`, `economy/contracts/<town>[:<lots>]`, `economy/cancel/<contract>`,
  `economy/projects` ("pboard"), `economy/project/<project>`, `economy/plan/<faction>[:<share>]` (the proposal
  composer), `economy/leave/<project>`. The bookmark's "back to the nation" button opens that faction's Talks page in
  IV. Diplomacy. Actions run there: trade (buy, sell, barter, contract, cancel) and projects (propose, fund, accept,
  decline, leave, draw), re-checked by the trade and project code.
- **Buttons** (D-L28): a bookmark button that opens a page the book has becomes a link; a button that is the
  bookmark's own action stays an action; any other button (a page the book does not have yet, such as the Nations
  bookmark's events or its ledger) is shown as plain text, so no button in the book does nothing.
- **VI. Territory** (`ledger/pages/TerritoryPages`, module "territory"): `territory/cover` has the button that opens
  the schematic territory map (F6 by default), a client action of the book (D-L25); a note that Xaero's maps draw the
  borders too when Xaero's World Map is installed; the faction's land per dimension in chunks; and its neighbours from
  Territory's adjacency (design of spec 03, section 10): a faction the player or their faction has met (insight MET or
  more, the map's own rule D-T8) is named with the shared border (chunk edges), contested chunks both ways, crossings a
  day and proximity, and links to its Diplomacy page; borders with factions not met are only counted together (D-L27).
  The map tile is the existing schematic map screen opened from the page, not a tile drawn inside the book; "Open on
  Xaero's World Map" is not a button, because opening Xaero's map from code needs a Xaero class this repo has not
  verified (`UNVERIFIED`, R-L19).
- **IX. Logistics and X. People** (D-L26): the IMC route of D-L13 is built on Colony Nations' side
  (`ledger/imc/LedgerImc`, contract in `ledger/imc/ImcContract`). Method `ledger_register`, payload a `Map` with `api`
  1, `chapter` ("logistics" or "people" only; the other chapters belong to Colony Nations' modules), `page`, optional
  `parent` and `title`, and `provider`, a `BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>>`
  called with the context keys `entity`, `action`, `day`, `faction`; its blocks are maps with `text`, `style`, `link`,
  `action`, `label` (Components or translation keys). A link that is not a Ledger link is dropped, a client action is
  never accepted from another mod, a second page with the same id is refused, each page is registered under the module
  "imc:<sender>". Until Colony Freight, Colony Relations or Colony Minds send pages (each needs its own release, R-L9),
  the two covers are drawn by the book: per mod "installed, but this version does not send pages yet" or "not
  installed", and where the information is meanwhile (the Warehouse's Dispatch tab; Colony Relations' Journal).
- **Op-only controls (SP-12, R-L10)** for these chapters: none needed. Faith and Economy controls are the bookmarks'
  own buttons, now on the pages; the Territory, Religion and Economy commands are admin and test tooling
  (`territory`, `religion`, `economy` are permission level 2).
- **Click paths**: Today -> Faith (ribbon or contents, 1) -> a Faith page (2). Today -> Economy (1) -> trade board or
  projects (2) -> a market, contracts or a project (3). Today -> Territory (1) -> a neighbour's Diplomacy page (2).
- **Tests**: GameTest `LedgerChaptersGameTests` (batch `colonynations_ledger`, X 728000): a real colony for a
  QuietPlayer, a met and an unmet AI faction; every page of Territory, Economy and Faith builds under 32 KB, its links
  resolve, it never names the unmet faction or carries its id, and every button is a link, the map button or an action
  of its bookmark; the Faith cover has the menu as links and ignores a forged action; the Economy cover links Treasury,
  Markets and the faction's economy; the Territory cover has the map button; an IMC page builds with the player's
  context and the contract's rules, a duplicate and a Colony Nations chapter are refused. Pure test `ImcContractTest`
  (3). The neighbours list is not GameTested with real adjacency (R-L19).

## 14. As built: Phase 3c part 1, links from the earlier screens and the chapter keys (0.114.0-ledger3c, provisional)

Phase 3c is split in two (D-L32): part 1 links the earlier screens to the book and adds the chapter keys; part 2 adds
"Open hut window" within range and "Locate building" (D-L2). The checklist per earlier screen is
`docs/ledger/migration.md`.

- **Town Hall bookmarks** (`ledger/pages/TownHallLinks`, D-L29): while the book is on, every page the Nations,
  Government, Religion or Outpost bookmark window gets from the server starts with the row "Open this page in the Realm
  Ledger" and a "Book" button. Its action is `book:<link>`: the same page in the book where there is one
  (`TownHallPages.linkFor`, `BookmarkPages.linkFor`), else the chapter's cover; a trade action leads to
  `economy/trade`, a project action to `economy/projects`, an Outpost page to `settlements/outposts`. The row is added
  only in `DiplomacyService.handle` (the window's request path), never in `view`, so the book's own pages never carry
  it; `WindowNations.click` closes the window and opens the book at the link on the client (`LedgerClient.openAt`).
  With the book off the server adds nothing, so the windows are as before.
- **Chapter keys** (D-L30): `key.colonynations.ledger.<chapter>` for all 15 chapters, unbound by default (spec 7);
  a bound key opens the book at the chapter's cover. Listed in `faction/KeybindRegistry` (`UNBOUND`; unbound keys do
  not count as a conflict) and `docs/factions/keybinds.md`.
- **Capitals "Show"** (D-L31): the capital news line's link (`CapitalService.show`, `OpenFactionPanelPayload`) opens
  the book at that faction's Diplomacy Settlements page (`diplomacy/settlements/<faction>`), over the chat screen it was
  clicked from; with the book off, the Faction panel on that faction as before. `LedgerClient.openAt(link, whenOff)`
  carries the fallback.
- **Settlement pages** (spec 10): after each settlement row of a Settlements tab (Realm, a faction's Diplomacy
  Settlements page, the Settlements cover) a link "This settlement's page" to `settlements/settlement/<settlement id>`
  appears while a module serves that page (spec 10's Overhaul, module "overhaul"); its provider applies the discovery
  rule to the id. Without such a module nothing changes.
- **Faction panel**: the book's key replaced it in Phase 1; it now opens only while the book is off, from a chapter
  cover the server does not serve, or as the "Show" fallback. It is kept, not deleted, because switching the book off
  must restore it (D-L14).
- **Tests**: `LedgerChaptersGameTests` step 6: ten bookmark requests map to the expected book pages, each served; the
  book's own path carries no book row; the Government window's first row opens `government/council`.
  `KeybindRegistryTest#everyLedgerChapterHasAKeyThatIsUnboundByDefault`.

## 15. As built: Phase 3c part 2, hut windows from the book (0.116.0-ledger3c2, provisional)

- **Buildings page** `settlements/buildings` (module "huts", `ledger/pages/HutPages`). Without an entity it lists the
  faction's own player colonies where the player has MineColonies' `ACCESS_HUTS` (MineColonies gives it to Owner,
  Officer and Friend by default, `Permissions.java:191-192` at tag v1.21.1-1.1.1420), each a link with its number of
  buildings. With the entity `<colony id>:<dimension>` it lists that colony's buildings (name, level, position), sorted
  by type then position, at most 200 rows. A colony that does not exist and one the player may not enter give the same
  line ("You cannot use this colony's huts."), so nothing about a foreign colony leaks.
- **Links**: the Settlements cover ends with "Buildings of your colonies"; the capital page ends with "Buildings of
  <colony>" for the colony the book speaks through (D-L22).
- **Hut button** (D-L2, D-L33): a client action `client:hut:<colony>,<x>,<y>,<z>,<dimension>` (pure
  `ledger/book/HutAction`, `HutActionTest`). The client labels it when it draws the page: "Open" when the player is
  within 15 blocks of the hut block in the same dimension and the colony's view on this client has the building, else
  "Locate" (`ledger/client/HutClient`). "Open" closes the book and calls `IBuildingView#openGui(false)`
  (`IBuildingView.java:143`), MineColonies' own window. "Locate" closes the book, outlines the hut for 60 s with
  MineColonies' highlight (`HighlightManager.addHighlight` with a `TimedBoxRenderData`, as MineColonies' own "locate
  items" button, `WindowHutAllInventory.java:123-144`) and writes in chat how many blocks and which way (eight compass
  points, north = -Z), or the position and dimension when the hut is in another dimension.
- **Not built**: opening the hut window as a layer over the book (D-L2's wording); the book closes and the window
  opens alone, and the book reopens at the same page next time (history, D-L33). A particle trail.
- **Tests**: `HutActionTest` (4); `LedgerChaptersGameTests` step 7: a temple hut placed in the test colony shows on
  its colony's Buildings page with the hut button, the list and the Settlements cover link to it, a stranger gets
  only the no-access line.


## 16. As built: Phase 4 part 1, alerts and the Chronicle (0.119.0-ledger4a, provisional)

- **Ledger clock**: `LedgerSavedData` counts server ticks (`ServerTickEvent.Post`, saved as `#ticks`). Every alert timer
  is counted on this clock, so a timer stops whenever the server does not tick and a save and reload keeps the time left
  exactly (S09-2). That the single-player server does not tick while the game is paused is vanilla behaviour as we
  understand it (`UNVERIFIED`, general knowledge, R-L21); the GameTest checks the half we control: the clock moves only
  with server ticks, not with wall time.
- **Alerts** (pure `ledger/track/Alert`, `Alerts`; saved per player as `alerts` and `muted`): priority Critical,
  Decision or Info, chapter, module, group, message key with up to 6 arguments, deep link, raised and expiry tick,
  realm day. Lifetimes (D-L34): Info 1 realm day (24,000 ticks), Decision 2, Critical 3. The same message again
  refreshes the old alert instead of adding a second. At most 64 per player; over the cap the oldest of the lowest
  priority goes. Expired alerts are dropped every 20 ticks. An argument starting with `#` is a translation key (D-L35),
  so names stay literal and treaty types, governments and traditions are translated on the client.
- **Grouping and mute**: Today shows one line per chapter and group (for example all "treaty signed" alerts), with the
  newest message, "(n alike)", the days left, an Open link and Dismiss (which dismisses the whole line). Up to 8 lines,
  highest priority first. Settings has a server page `settings/alerts` (D-L36) with mute and unmute per chapter;
  a muted chapter's alerts are still kept, only hidden from Today.
- **What raises alerts** (`ledger/LedgerTracking`, only for player factions; AI factions keep no alerts): war declared
  on you (Critical) or by you (Info); peace (Info); treaty signed (Info); a treaty broken against you (Critical); a
  faction met (Info); capital lost (Critical); outpost lost (Critical) or won (Info); bankruptcy (Critical); a
  religious incident in your settlement (Info). All Colony Nations' own events (`api/event/*`).
- **Chronicle** (pure `ledger/track/Chronicle`, world-wide, saved as `#chronicle` and `#months`): one entry per war,
  peace, treaty signed or broken, first contact with a player faction, government change, new leader, capital lost,
  settlement founded, outpost captured, bankruptcy, state religion change and religious incident; each entry keeps the
  realm day, chapter, message, the factions it names and a link. Retention D-L9: entries newer than
  `chronicleDays` (config, default 120, 10 to 3,650) stay in full; older ones fold into one count per chapter and
  30-day month, once per realm day. At most 4,000 full entries.
- **Who sees what** (D-L37): an entry shows only when the reader's faction knows every faction it names
  (`FactionDirectory.insight` at least `Diplomacy.HEARD`, the discovery rule of design 11), so the Chronicle does not
  reveal unmet factions. Month summaries are counts only and show to everyone.
- **Pages**: Chronicle cover `chronicle/cover` (entity = a chapter filter): filter links, entries newest first with
  day headers (150 at most), then month summaries. Today gains the alert lines and the 5 latest visible entries.
- **Not built yet** (Phase 4 later parts): toasts for Critical alerts, the decision queue (D-L8, D-L10), HUD trackers
  (D-L5), "Where you left off", "Since you last looked", unread dots, chapter cover status lines.
- **Tests**: `TrackTest` (4: expiry, refresh and cap, grouping and dismiss, Chronicle compression and order);
  GameTest `LedgerTrackingGameTests.ledgerAlertsExpireSurviveReloadAndFreeze`: an alert expires at its tick and not one
  before; a save and load at 400 of 1,000 ticks leaves 600 and it expires at 1,000; a 250 ms stall inside one tick
  moves the clock by 0; a war declared on a player faction writes the Chronicle entry and a Critical alert linking to
  the War chapter, shows on Today and the Chronicle, is hidden from a stranger, and Dismiss clears it.

## 17. As built: Phase 4 part 2, decisions, toasts and "since you last looked" (0.122.0-ledger4b, provisional)

- **Decision queue** (`ledger/pages/DecisionPages`, module "decisions"; order in pure `ledger/track/Urgency`, D-L8):
  the faction's open diplomatic events (`WorldState.events`, open, addressed to the player's faction) and the
  government's pending event (`GovState.event`, due `GovState.eventUntil`), each Decision priority with the realm days
  left. Today lists up to 5 after the alerts, most urgent first, each "title: n days left" linking to its card; the
  page `today/decisions` lists them all. Both kinds take their default choice when time runs out (`Events` and
  `GovEvents.day`), which the page says.
- **Decision cards** (D-L10, D-L38): a diplomatic event's card `today/decision/<event id>` is the Nations bookmark's
  event page shown through `BookmarkPages` (the text, what each choice would do, Choose), so choosing runs the
  bookmark's own `evchoose:` action with the Town Hall's checks (`EventService.answer`: rank, stale, shortfall). The
  government event's card is the Government chapter's existing events page. The chat card with clickable choices
  stays; no separate window.
- **Toasts** (spec section 4.1): a Critical alert for an online player sends `LedgerToastPayload` (the message and its
  link); the client shows `ledger/client/LedgerToast` (vanilla toast interface, the shape Patchouli 1.21.1 uses) for
  6 s with the first line of the message, when the client option `toasts` is on (Settings, default on). A muted
  chapter's Critical alert sends no toast. Real time only for the display (design section 6).
- **Since you last looked** (D-L39): the Chronicle counts every entry ever added (`Chronicle.added`, saved as
  `#added`), and each player keeps the count they had read (`LedgerMemory.chronicleSeen`, saved as `seen`). Today's
  "Latest in the Chronicle" says how many visible entries are new; the Chronicle marks them with `*` and moves the
  marker when it is opened.
- **Where you left off**: Today already lists the open decisions, the alerts and the latest Chronicle entries every time
  it opens, which covers spec section 4.1's list except pinned trackers (part 3).
- **Not built yet** (Phase 4 part 3): HUD trackers (D-L5), per-chapter "since you last looked" and unread dots on
  the other chapters, chapter cover status lines.
- **Tests**: `UrgencyTest` (3: the design 7.1 worked example, no deadline last, Chronicle sequence across folding and
  reload); GameTest `LedgerDecisionsGameTests.ledgerDecisionQueueToastsAndSince`: two open events on Today with the
  sooner first, the decisions page and the card; a Critical alert asks for a toast, an Info alert and a muted
  chapter's do not; a new Chronicle entry is counted on Today, marked in the Chronicle, then read.

## 18. As built: Phase 4 part 3, HUD trackers (0.124.0-ledger4c, provisional)

- **Registry**: `LedgerApi.registerTracker(TrackerDef(kind, module, provider))`; a provider builds a `TrackerSnapshot`
  (label, progress 0 to 1 or none, countdown text, link) for the entity of a tracker id `<kind>:<entity>`, or null
  when the thing is over, which unpins it. Kinds now: `event` (a diplomatic event's deadline, progress from its start
  to its due day, link to its decision card) and `govevent` (the government's pending event, link to the Government
  events page). Spec 10 and other modules can register their own (sieges, ransoms, festivals).
- **Pins** (pure `ledger/track/Trackers`, D-L5): at most 5 per player, in pin order, saved with the player's Ledger
  memory (`pins`). Every decision on Today and on the decisions page has Pin or Unpin; any page may carry the actions
  `track:pin:<id>` and `track:unpin:<id>`, which `LedgerPages.build` handles before the page provider (status line:
  pinned, unpinned, full, cannot). Settings has a "Pinned trackers" page with Unpin; Today lists the pinned trackers
  with their countdowns ("where you left off").
- **Sync**: once a second (every 20 Ledger ticks) each online player with pins gets `LedgerTrackersPayload` (up to 5
  snapshots), and one empty list after the last pin goes. Pausing stops it with the server (design 16).
- **HUD** (`ledger/client/TrackerHud`, D-L40): layer `colonynations:ledger_trackers` registered above
  `minecraft:boss_overlay` (`RegisterGuiLayersEvent#registerAbove`, NeoForge 1.21.1
  `client/event/RegisterGuiLayersEvent.java:71`). One box per tracker, 124 x 24 GUI pixels: label, countdown in gold,
  progress bar. Right edge, 52 pixels from the top (below two rows of effect icons) by default. The layer returns early
  when the GUI is hidden (F1) or the F3 screen shows (ground truth section 4). Over the chat and any container screen
  (the inventory included) the boxes are drawn on top instead (`ScreenEvent.Render.Post`) and a left click opens the
  tracker's page in the book (`ScreenEvent.MouseButtonPressed.Pre`, cancelled only on a hit). Client options:
  `hudScale` (0.5 to 2), `hudOpacity` (0.1 to 1), `hudLeft`, `hudTop`.
- **Not built**: per-chapter "since you last looked" marks and unread dots on chapters other than the Chronicle, and
  chapter cover status lines (moved to Phase 5 with the index, D-L41); trackers for war and siege timers wait for
  spec 10 to register them.
- **Tests**: `TrackersTest` (2); GameTest `LedgerDecisionsGameTests.ledgerTrackersPinSurviveReloadAndEnd`: Pin from
  Today, the tracker's countdown and link, Today lists it, the pin survives a save and reload, a sixth pin is
  refused, and the tracker ends and unpins itself when the event is answered.

## 19. As built: Phase 5 part 1, XII. Codex (0.126.0-ledger5a, provisional)

- **Pages** (`ledger/pages/CodexPages`, module "codex"): the Codex cover, "Forms of government" (`codex/governments`,
  one row per government with its model and period), a government's article (`codex/government/<id>`), "Religious
  traditions" (`codex/faiths`) and a tradition's article (`codex/faith/<id>`).
- **Built from the modules' own data and texts** (Rule 1, D-L42): a government article shows its model and period,
  ruler title, strengths, weaknesses and institutions with each institution's source label (`GovernmentDef.Institution
  .source`), all existing lang keys of Government v2; a tradition article shows its generic name, its Codex note (the
  Religion module's `codex` key) and its type. The Ledger writes no historical text of its own.
- **Sources**: every article ends with its source ids: the module's Historical Basis anchor (`GovernmentDef.basis`,
  `TraditionDef.basis`) and, for governments, `<anchor> S<n>` per institution, with the appendix file
  (`docs/government/historical-basis.md`, `docs/religion/historical-basis.md`). An entry without an anchor is not listed
  and its article says "No such article". `tools/validate_data.py` (`codex_checks`) fails the build when a
  government or tradition misses one of the texts the article uses, or a tradition's anchor is missing from its
  appendix (governments' anchors and institution sources were already checked by `government_checks`).
- **Links**: the player's own government's article links to the Government chapter's basis page; the traditions list
  links to the Faith chapter's codex page.
- **UX task** (roadmap Phase 5 exit) "Open the Historical Basis for the Jarldom": contents, Codex, Forms of government,
  Jarldom = three clicks from the table of contents.
- **Not built yet** (Phase 5 later parts): search and the A-Z index; Codex entries registered by other modules
  (spec 10's regions, outpost forms and core buildings have their notes in their own pages); per-chapter unread marks
  and cover status lines (D-L41).
- **Tests**: GameTest `LedgerCodexGameTests.ledgerCodexJarldomInThreeClicks`: the three clicks, the Jarldom article's
  model, the Thing and `basis-jarldom`; at least 22 articles, every one with a source; the Norse faith's article and
  its source.

## 20. As built: Phase 5 part 2, search and the A-Z index (0.127.0-ledger5b, provisional)

- **Pages** (`ledger/pages/IndexPages`, module "index"): the Index cover (`index/cover`: one row per letter that has
  entries, with the count), a letter (`index/letter/<a..z>`, `0` for names that do not start with A to Z) and a search
  (`index/search/<words>`: results under their chapter's heading, at most 100, then "type more of the name").
- **Search box**: under the contents on the spread (`book.xml`, the contents list 14 pixels shorter) and under the page
  on the single page (`book_single.xml`, the rows list 14 pixels shorter); BlockUI's `input` (`TextFieldVanilla`) and a
  "Find" button. Enter or Find opens `index/search/<words>`; while the box has the focus no other key turns pages or
  closes the book (Escape leaves the box). The query travels in the link (`SearchIndex.toEntity`: lower case, accents
  dropped, anything but letters and digits a space, at most 32 characters, spaces as `_`), so Back and Forward work
  on searches as on any page.
- **What is indexed** (per request, for the reader only; `IndexPages.entries`): the chapters; the own faction (to the
  Realm) and its settlements (to Realm, Settlements); every faction the Faction panel lists for the reader
  (`FactionDirectory.visible`, heard of or better) by name, and only once met (`Diplomacy.MET`) its AI leader's name and
  its settlements (to the faction's page and its Settlements page), as the panel shows no more (D-L44); the Codex
  articles (governments and traditions with sources).
- **Matching** (`ledger/book/SearchIndex`, pure): every word typed must begin a word of the entry, so "sig ulf" finds
  "Sigrid Ulfsdottir"; results ordered by chapter in book order, then by words; repeated links dropped. Names are
  matched as the world stores them; translated titles (chapters, Codex articles) by their id's words with "government"
  or "faith" added (D-L43: the server cannot translate, so a search in another language finds names but not those
  titles).
- **Not built as the roadmap first said**: no index is sent to the client or kept up to date by difference, and nothing
  runs off the main thread (D-L44). The index is built on the server thread when the reader opens an Index page, from
  the save; its cost grows with the number of known factions and settlements (R-L24, measured in Phase 6).
- **UX task** (roadmap Phase 5 exit, with the real data): "Find a faction's leader" = Index ribbon (1), the letter
  (2), the leader's row (3), which opens the faction's page; or one search. The spec's "hidden agenda" is not in the
  game yet (spec 10 lists agendas for its later phases, `api/OverhaulApi` class comment); the task stops at the
  leader's faction page.
- **Tests**: `SearchIndexTest` (pure, 3: normalizing, the entity and link, prefix matching, order without repeats,
  letters); `LedgerLayoutTest` checks both layouts have `find` and `findgo`; GameTest
  `LedgerIndexGameTests.ledgerIndexFindsALeaderInThreeClicksAndNothingUnknown`: an unknown faction is not found by its
  name or leader; a faction only heard of is found by name but not by its settlement or leader; once met, the leader in
  three clicks and in one search, its settlement and a Codex article found, and an empty search says so.
- **Not built yet** (Phase 5 part 3): per-chapter "since you last looked" marks, unread dots and cover status lines
  (D-L41).

## 21. As built: Phase 5 part 3, "since you last looked" per chapter (0.128.0-ledger5c, provisional)

- **Markers** (D-L45): each player's Ledger memory keeps, per chapter, the Ledger clock's tick when they last left it
  (`LedgerMemory.looked`, saved as `looked` = "chapter|tick" strings, an extra key that older builds ignore, so the
  format stays 1). The book leaves a chapter when it asks for a page of another chapter, shows a page of its own (the
  contents, the Settings cover) or closes, and when the player logs out (`LedgerPages.left`). Everything raised in the
  chapter up to that tick counts as seen; while the book stays in a chapter nothing changes, so the cover keeps saying
  what was new when the player arrived.
- **Counts** (`ledger/track/Unread`, pure): a chapter's count is its alerts raised after its marker, 0 for a muted
  chapter, at most 99. The Chronicle's count is its own "since you last looked" (entries since `chronicleSeen` that the
  reader may see, D-L37, D-L39). `LedgerTracking.unread(player)` builds them; `LedgerTracking.sendUnread` sends
  `LedgerUnreadPayload` (one count per chapter) once a second when they changed, and again after a log-in.
- **Shown** as text as well as a mark (spec 5.3: never colour alone): the contents row of a chapter with something new
  ends with "3 new"; its ribbon has a white dot at its end (not on the open chapter) and its hover label adds "(3 new)";
  a chapter cover served by the server shows "3 new alerts in this chapter since you last looked (Today lists them)" in
  its status line (not on Today, where every alert is, or the Chronicle, whose page says what is new itself).
- **Tests**: `UnreadTest` (pure, 3: counting after the marker and muting, markers round trip, the cap); GameTest
  `LedgerUnreadGameTests.ledgerChaptersCountWhatIsNewSinceYouLastLooked`: a War alert counts in War only and the War
  cover says so; opening War keeps the count, moving to Diplomacy clears it and the cover's line; a later alert counts
  again, muting War hides it; closing the book marks Diplomacy; the markers survive a save and reload.
- With it Phase 5 is complete.

## 22. As built: Phase 6 part 1, server budgets, the UX test plan and the leader page link (0.130.0-ledger6a)

- **Server budgets measured** (design 8): GameTest `LedgerPerfGameTests.ledgerPagesMeetTheServerBudgets` puts a player
  faction that has met 40 AI factions of 3 settlements each into the save, then builds every registered page without an
  entity, 5 factions' overview and settlements pages, all 26 index letters and two broad searches, once to warm up and
  then measured as the best of three builds (since 2026-12-09: one runner pause once made index/letter/j take
  58.9 ms, run 48199029363). Each page must arrive under 32 KB (`PageSnapshot.MAX_BYTES`; a larger one is trimmed and the test
  reports which) and build in under 50 ms times the runner's speed factor (half the spec's 100 ms for opening the
  book). Measured on CI (PR 157, run 48112598877, runner
  calibration 2,099 us against the 2,900 us reference, limits x 1.00): 104 pages built in 40.34 ms in all; the slowest
  was the Diplomacy cover (all 40 factions listed) at 3.015 ms, also the largest at 21,723 bytes (66% of the 32 KB
  limit); no page was trimmed. Both budgets hold with room at this size; a world where the player knows about 60
  factions (a straight-line estimate from 40: about 540 bytes each) would bring the Diplomacy cover near 32 KB, where the server trims it and says so (R-L27).
- **Client budgets** (open under 100 ms, under 5 ms of Ledger work per frame) cannot be measured on the CI server, which
  draws nothing: they are in-game checks on Scott's PC (R-L26).
- **UX test plan** (spec deliverable 7): `docs/ledger/ux-test-plan.md`, seven scripted tasks with paths, pass criteria,
  the GameTest that walks each and its result, and the in-game checks.
- **Leader page link**: a met faction's page in Diplomacy links the Settlement and Diplomacy Overhaul's leader page
  (`diplomacy/leader/<faction id>`, spec 10, module overhaul) when that page is registered (`LedgerApi.page`), as
  "Leader, reliability and grievances".

## 23. As built: Phase 6 part 2, accessibility and the pseudo-locale (0.132.0-ledger6b, provisional)

Spec 09 section 5.3 asks for a colourblind-safe palette, a text size option, every interactive element reachable by
keyboard and tooltips on every icon; section 5.2 for colour never alone; Rule 7 and deliverable 6 for a pseudo-locale
for overflow tests. The pure rules are in `ledger/book/BookAccess` (`BookAccessTest`, 5 tests); the rest is the client.

- **Text size** (client option `ledger.textSize`, Settings row "Text size"): SMALL 0.6, NORMAL 0.7 (the size of every
  earlier version), LARGE 0.85, LARGEST 1.0. A row's text pane is 20 pixels high and a line is 9 pixels times the scale,
  so 3 lines fit a row at the two smaller sizes and 2 at the larger ones (`TextSize.linesPerRow`); `WindowLedger.fit`
  splits a longer text into more rows at that size, as it did at 0.7. The page title and breadcrumb keep their sizes.
- **Colours with marks** (client option `ledger.palette`, Settings row "Colours"): every good line starts with "+ " and
  every warning with "! " whatever the palette (D-L46), then takes the palette's colour: STANDARD Minecraft's dark green
  and dark red, as before; COLORBLIND blue #0072B2 and vermillion #D55E00 from Okabe and Ito's Color Universal Design
  palette (the values as published in the colorblindr R package's `palette_OkabeIto`, which cites Okabe and Ito,
  "Color Universal Design"). The Settings page shows a sample line of each. Other states already carry words (the
  contents' "N new", the status lines, alert priorities on Today), and the ribbon dot has its "(N new)" hover.
- **Keyboard** (D-L47): every action of the book can be reached without the mouse. Up and Down choose the next row
  with a button on the open page (rows without one are skipped, `BookAccess.step`); the chosen row starts with "> "
  and is scrolled into view (`BookAccess.scrollTo`); Enter presses its button. Page Up and Page Down scroll the page.
  Tab moves to the search box and Tab again back to the page; in the box, Enter searches and Escape leaves it (BlockUI's
  own Escape rule clears the focus first, then a second Escape closes the book). Left and Right step chapters, Home
  opens the contents, Backspace or Alt+Left goes back, Alt+Right forward, as before. The Settings page lists the keys.
  The contents list of the two-page spread is not walked by Up and Down: the same chapters are one Left or Right away.
- **Tooltips**: the back, forward, contents and search controls in both layouts carry `tooltip="$(key)"` (BlockUI
  `Pane` parses `tooltip` as multiline translated text, `Pane.java` at tag v1.21.1-1.0.212; the pack's BlockUI file is
  CurseForge 7541336, whose exact tag is not recorded: UNVERIFIED that it matches), naming the action and its key. The
  ribbons already show their chapter's title on hover (Phase 1); row buttons are words, not icons.
- **Labels that do not fit shrink** (D-L48): a row button's label (36 pixels at scale 0.7) and the Contents and Find
  buttons' labels are drawn smaller when the font says they are wider than the button less 2 pixels each side, down to
  scale 0.45 (`BookAccess.labelScale`, `MIN_LABEL_SCALE`), so a longer translation stays inside its button.
- **Pseudo-locale** (deliverable 6, D-L49): `tools/l10n/ledger_text.py pseudo <dir>` writes a resource pack (pack format
  34, Java Edition 1.21 to 1.21.1) whose `assets/colonynations/lang/en_us.json` holds every Colony Nations string
  pseudo-localized: letters swapped for accented look-alikes, placeholders and colour codes kept, the text in brackets
  and padded to 200% of its length up to 10 characters and 140% above. Minecraft reads lang files from every pack in
  order and a later key replaces an earlier one (`ClientLanguage.loadFrom`, NeoForge 1.21.1 patch), so with the pack
  enabled above the mods the game stays in English and shows the pseudo text. CI builds the pack on every run.
- **Overflow check** (deliverable 9): `tools/l10n/ledger_text.py check`, a CI step, estimates the width of the book's
  one-line texts (the XML button labels, the Ledger's own row-button labels, chapter titles with their numerals, the
  breadcrumb) in English and pseudo text against their room and the label shrinking above. It fails when an English
  text of the Ledger's own does not fit; pseudo overflows and other modules' labels are reported. The glyph widths are
  estimates written from memory of Minecraft's default font, not read from it (UNVERIFIED, R-L28); the in-game check
  with the pseudo pack is what counts. Results at this version are in `ux-test-plan.md` ("Accessibility and
  localization checks").

## 24. As built: Phase 6 part 3, World Settings (0.134.0-ledger6c, provisional)

Spec 09's Settings chapter holds "World Settings (every module's world options, editable in game)"; D-L6 and ground
truth section 8 planned how. Built in `ledger/pages/WorldSettingsPages` (server pages, module `world_settings`) and the
pure `ledger/book/SettingSteps` (`SettingStepsTest`, 3 tests); GameTest `LedgerWorldSettingsGameTests`.

- **Pages.** The Settings cover links "World settings" (`settings/world`): one row per SERVER config file of Colony
  Nations that FML has loaded (`colonynations-server.toml` with every faction module, `colonynations-ledger-server.toml`,
  `colonynations-overhaul-server.toml`; collected from `ModConfigEvent` Loading, Reloading and Unloading on the mod bus),
  each saying whether this world uses its own copy, has one waiting for the next load, or shares the instance's file.
  A file's page (`settings/world/<file>`) lists its sections with their number of options; a section's page
  (`settings/world/<file>.<section>`) lists each option as "name: value (default d, from a to b)", marked "changed" when
  it differs from the default and "after reload" when its spec says a restart is needed, then the first 220 characters
  of its config comment (English: the comments are the config file's own, not lang keys).
- **Buttons.** A true/false option has "Switch"; a choice "Next" (the next value the spec allows, wrapping round); a
  number "+s" and, on the next row, "-s", where s is 1, 2 or 5 times a power of ten close to a fiftieth of the range (a
  whole number at least 1; an open range steps by about a tenth of the value), kept inside the range
  (`SettingSteps.step`, `move`); a changed option also has "Default". Lists and text are shown, with "edit it in the
  file". The server re-checks every change with the spec's own validator (`ValueSpec.test`).
- **Who.** Only the owner of a single-player world or an operator (permission level 2) gets buttons; anyone else sees
  the values and a line saying so, and a forged action changes nothing (D-L50).
- **Saving for this world only (D-L6).** The value is set in memory at once (`ConfigValue.set`, which writes no file
  and, for an option without a restart flag, is what `get()` returns from then on). Then: if the file in use is already
  this world's copy (`<world>/serverconfig/<file>`), `ModConfigSpec.save()` writes it as NeoForge does; otherwise the
  whole config as it now stands is written to this world's copy with the TOML writer FML itself uses
  (`new TomlWriter().write(config, path, WritingMode.REPLACE_ATOMIC)`, `ConfigTracker.writeConfig`, FML 4.0 source),
  and the shared file in the game's `config/` folder is left alone, so other worlds keep their settings. FML loads the
  copy from the next world load on (`ConfigTracker.resolveBasePath`, ground truth 8); until then the change already
  works in memory. The page's status line says which happened; the server log names the file, option, old and new
  value and who changed it. A file that cannot be written leaves the change in memory until the world closes and says
  so.
- **Test.** `LedgerWorldSettingsGameTests.ledgerWorldSettingsSaveForThisWorldOnly` walks World settings, the Realm
  Ledger file and its section, presses "+50" on `chronicleDays` (120 -> 170, in memory at once), finds this world's copy
  written with the new value and the shared file unchanged, presses "-50", then checks that a reader who may not edit
  sees no buttons and that a forged action changes nothing; it deletes the copy afterwards.
- **Q-L1 answered: the Ledger clock counts a slept night (D-L51).** Scott answered Q-L1 on 2026-12-08 at 17:35 UTC:
  "Yes, a slept night is a day". Colony Nations' realm day already follows the sun (`dayTime / 24000`,
  `core/NationsService.advanceClock`), so the Ledger's dates needed no change. Its own clock, which times alerts and
  "unread since", counted server ticks only, so an alert meant to last one realm day outlived a slept night. Now each
  server tick moves it by `LedgerClock.step(last, now)` of the overworld's time of day: 1 for a normal tick, the whole
  forward jump when the time of day jumps (sleeping sets it to the next multiple of 24,000,
  `ServerLevel.java.patch` lines 36-37 in NeoForge 21.1, through `EventHooks.onSleepFinished`; or `/time add`), and
  still 1 when it stands still (daylight cycle off) or goes back (`/time set` earlier), so the clock never runs
  backwards and a paused game still freezes it (S09-2). The time of day last seen is not saved: the first tick after a
  start moves the clock by 1. Alerts expire and trackers are sent every 20 server ticks (`MinecraftServer.getTickCount`),
  no longer every 20 Ledger ticks, because the clock can now jump past a multiple of 20. Tests: `LedgerClockTest` (3)
  and step 3b of `LedgerTrackingGameTests.ledgerAlertsExpireSurviveReloadAndFreeze` (a jump of 11,458 moves the clock by
  11,458, a step back by 1; driven through `LedgerSavedData.tick` so the world's time is not changed for other tests).
