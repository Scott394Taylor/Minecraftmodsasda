# Realm Ledger (spec 09): Roadmap

Phase 0, 2026-12-08. One pull request per phase (a phase may split into parts when it grows). Each code phase takes the
next free minor version on `main` when it merges (the rule agreed between the Factions threads: no reservations,
whoever merges second takes the next minor; message the other threads before merging). Phase 0 is docs only, with no
version change. Scott chose on 2026-12-08 that his permission for specs 00-08 covers spec 09 too: phases run without a
stop between them and green PRs are merged by this thread. Builds are installed only in the MineColonies Addons Test
instance, with a backup, never while Minecraft runs.

The phases are spec 09's deliverable 12. Phase 3 is split in three because it touches every other module's screens
(R-L14). Exit criteria use the tests of deliverable 8 and the UX tasks of deliverable 7, spread over the phases.

| Phase | Scope | Exit |
|---|---|---|
| 0 | Ground truth, framework decision (D-L1), design, Single-Player Audit Report, risks, this roadmap (docs only) | Every Phase 0 question answered with a path or `UNVERIFIED` plus a fallback; the audit's change requests sent to their owners |
| 1 | Book shell | See below |
| 2 | Registry API; Today, Realm, Diplomacy chapters | See below |
| 3a | Government, War, Settlements chapters | See below |
| 3b | Territory, Economy, Faith, Logistics, People chapters | See below |
| 3c | Migration: earlier screens retired or linked (spec section 7) | See below |
| 4 | Alerts, decision queue, HUD trackers, Chronicle, "Where you left off", "Since you last looked" | See below |
| 5 | Codex, search, index | See below |
| 6 | Accessibility, localization, performance, UX testing | See below |

## Phase 1: book shell

Status: built in 0.105.0-ledger1 (provisional version), as-built notes in design section 10. Still to do in game:
R-L3 (pause), GUI scales 1 to 4, textures (R-L17). `ledger_linktext` and `ledger_scrollbar` move to Phase 2 with the
first pages that need inline links; BlockUI's own list scrollbar is used meanwhile.

- Package `com.aexm.colonynations.ledger` with `book`, `components`, `net`, `data`, `config`; config section `ledger`
  (`enabled`, `pauseWhileOpen`), client display options.
- Book window (BlockUI): spread and single-page layouts (GT 1.8, R-L4), table of contents, ribbon bookmarks per chapter,
  page turning (`ledger_page`), breadcrumb, back and forward history (buttons, keys, mouse buttons 4 and 5 through the
  own `BOScreen` subclass, R-L5), last page and scroll per chapter. Pane `ledger_linktext` (R-L1), `ledger_scrollbar`.
- Key: comma moves from the Faction panel to the book (D-L3); the panel opens from the book until Phase 3 moves its tabs.
  Book item (D-L7). `SavedData` `colonynations_ledger` version 1 (D-L12).
- Pages in this phase are placeholders built from the registry's first, internal form.
- Tests: unit tests for history and link ids, and that every layout file parses with every pane the window uses; a
  GameTest of the server side (book given, place saved and loaded, packets). The CI server has no client, so the book
  window itself is opened in the MineColonies Addons Test instance (changed in Phase 1: the earlier line asked for a
  GameTest that opens the book).
- In the MineColonies Addons Test instance: pause behaviour of a paused integrated server (R-L3) checked, design 6
  updated with the result; textures drawn from MineColonies' jar (R-L17).
- Exit: the shell opens, turns pages and keeps history at GUI scales 1 to 4; switch off leaves every earlier screen as
  it is (D-L14).

## Phase 2: registry API and the first chapters

Status: built in 0.108.0-ledger2 (provisional version), as-built notes in design section 11. Version 1 has pages only
(D-L18); `ledger_statbar`, `ledger_chip`, the portrait card and `ledger_linktext` move to Phase 3a (D-L19), the IMC
route to Phase 3b (D-L26). Still to do in game: open Today, Realm and Diplomacy; a page updates while
open; pause behaviour (R-L3).

- `ledger/api/LedgerApi` version 1 (design 3): chapters, pages, `PageProvider` -> `PageSnapshot` typed blocks with
  translation keys, `LedgerContext` filtering, updates at most every 10 server ticks, client cache with a size budget.
  IMC method `ledger_register` for other mods (D-L13).
- Chapters Today (first version), I. Realm (Faction panel Overview and Statistics, Balance of Power rows), IV. Diplomacy
  (nations, treaties, proposals, relations). Components `ledger_statbar`, `ledger_chip`, portrait card with an offline
  skin fallback (R-L11).
- Tests (deliverable 8): **server filtering** (a GameTest with a met and an unmet faction: nothing of the unmet one
  reaches the client); **deep links resolve** (every registered link id opens its page); **book works without Xaero's
  maps** (the CI server has no Xaero); snapshot under 32 KB asserted (R-L12).
- Exit: the three chapters show the same facts as today's screens; their click paths written down.

## Phase 3a: Government, War, Settlements

Status: part 1 built in 0.109.0-ledger3a (provisional), design section 12: Government through the Town Hall's
Government bookmark, War's wars list, Settlements from the Faction panel, Outposts, Captives, Treasury and Markets pages
(D-L22). Part 2 built in 0.110.0-ledger3a2 (provisional): the capital and Core Buildings page; no op-only control is
needed in these chapters (D-L24). The hut window in range or "Locate building" (D-L2) moves to Phase 3c (D-L24).

- III. Government (overview, council, policies, reforms, institutions, captives), V. War (War Room, wars, captives and
  ransom), II. Settlements (settlement list, capital page, Core Buildings summary linked to the hut, outposts listed).
- Every op-only control the player needs gets a Ledger control (R-L10, audit SP-12). "Open hut window" in range only,
  else "Locate building" (D-L2, R-L7).
- Pages come from each module's provider; changes to their code are additive and agreed with the owning thread first
  (R-L14).
- Exit: GameTest per chapter that its pages build and filter; click paths written down.

## Phase 3b: Territory, Economy, Faith, Logistics, People

Status: built in 0.112.0-ledger3b (provisional), design section 13: Faith through the Religion bookmark, Economy's
cover with the Nations bookmark's trade and projects pages, Territory's cover (land, met neighbours, the map button),
and the receiving side of the IMC route for Logistics and People (D-L26); their covers say whether each mod is
installed until it sends pages (R-L9). Still to do in game: open each chapter; the map button; a market and a project
page; a Faith policy change from the book.

- VI. Territory (schematic map tile, adjacency, "Open on Xaero's World Map" when present), VII. Economy (Treasury,
  Markets, trade and projects), VIII. Faith (the Religion bookmark's pages).
- IX. Logistics and X. People through IMC from Colony Freight, Colony Relations and Colony Minds; each needs a release
  of that mod (R-L9); until then their chapters say the mod is not installed or not yet connected.
- Exit: as 3a.

## Phase 3c: migration of earlier screens

Status: part 1 built in 0.114.0-ledger3c (provisional), design section 14, checklist `docs/ledger/migration.md`: the
Town Hall bookmark windows open their page in the book, chapter keys (unbound), the Capitals "Show" link opens the
book, settlement rows link to spec 10's settlement page when it exists; merged as PR #142. Part 2 built in
0.116.0-ledger3c2 (provisional), design section 15: the Buildings page, "Open" within 15 blocks, else "Locate" (D-L2, D-L33).

- Spec section 7 table, as the code really is (R-L15): Faction panel merged into the book and retired; Town Hall
  Nations and Government bookmarks link to their chapters; the Nations Ledger page becomes the Chronicle (Phase 4) and
  links there meanwhile; hut windows (Market, Treasury, Outpost, temple, Core Buildings, Warehouse Dispatch tab) stay and
  are linked; Colony Relations' Journal key retired in a Colony Relations release.
- Keybind registry: the book's key only; chapter hotkeys unbound; `docs/factions/keybinds.md` updated.
- Exit: no feature reachable before is lost (a checklist per earlier screen); switch off still restores the old screens.

## Phase 4: tracking

Status: part 1 built in 0.119.0-ledger4a (provisional), design section 16: alerts (priority, grouping, expiry
in Ledger ticks, mute per chapter on a Settings page, Dismiss), the Chronicle (D-L9 retention, chapter filters,
discovery rule) and the GameTests for expiry, reload mid-timer and the tick-only clock. Part 2 in 0.122.0-ledger4b
(provisional), design section 17: the decision queue and cards, Critical toasts, "since you last looked" for the
Chronicle. Part 3 in 0.124.0-ledger4c
(provisional), design section 18: HUD trackers (pins, sync, layer, clicks over chat and inventory). Phase 4 is complete
except per-chapter unread marks and cover status lines, moved to Phase 5 (D-L41).

- Alerts (priority, message, deep link, expiry in ticks, module; toasts for Critical; grouping; mute per chapter).
- Decision queue ordered by D-L8; the earlier event windows open as the decision card (D-L10).
- HUD trackers (D-L5): layer `colonynations:ledger_trackers`, up to 5 pins, clickable over chat and inventory.
- Chronicle (D-L9 retention, filters), "Where you left off", "Since you last looked", chapter cover status lines.
- Every date shown is the realm day `WorldState.day` (Q-L1).
- Tests (deliverable 8): **alerts expire**; **trackers, alerts and pending decisions survive save and reload
  mid-timer**; **timers freeze while the game is paused** (tick-counted timers do not advance while the server does not
  tick).
- Exit: those GameTests green; the HUD hides under F1 and F3.

## Phase 5: Codex, search, index

Status: part 1 built in 0.126.0-ledger5a, design section 19: XII. Codex with an article per government form and per
religious tradition, each with its sources; the Jarldom UX task in three clicks. Part 2 built in 0.127.0-ledger5b, design section 20: the Index chapter (A-Z and search, a search box in the book), built per request on
the server from what the reader knows (D-L43, D-L44); the leader UX task in three clicks. Part 3 built in
0.128.0-ledger5c (provisional), design section 21: per-chapter "since you last looked" counts on the contents, the
ribbons and the chapter covers (D-L41, D-L45). Phase 5 is complete.

- XII. Codex: each module's Historical Basis text and sources as articles; a Codex entry with a historical claim must
  carry its source ids (validator, Rule 1).
- Search over pages, entities and Codex articles, results by chapter; a compact index sent by the server and updated by
  difference, built off the main thread; A-Z index.
- From Phase 4 (D-L41): per-chapter "since you last looked" marks, unread dots, chapter cover status lines.
- Exit: UX tasks "Open the Historical Basis for the Jarldom" and "Find Frostholm's leader's hidden agenda" (or its
  equivalent with the real data) within three clicks of the table of contents.

## Phase 6: accessibility, localization, performance, UX testing

Status: part 1 built in 0.130.0-ledger6a, design section 22: the server budgets measured by a GameTest, the UX test
plan (`ux-test-plan.md`) and the link to spec 10's leader page. Part 2 built in 0.132.0-ledger6b (provisional), design
section 23: text size, the colourblind-safe palette with text marks, keyboard rows, tooltips, labels that shrink to fit,
the pseudo-locale pack and the overflow check (results in `ux-test-plan.md`). Part 3 built in 0.133.0-ledger6c
(provisional), design section 24: World Settings, saved per world (D-L6, D-L50), the Ledger clock counting a slept night (Q-L1 answered yes, D-L51), and the spec 09 completion report
(`completion-report.md`).

- Keyboard reach for every action, colour plus icon plus text for every state, colourblind palette, text size, tooltips
  on every icon (spec 5.3). Pseudo-locale for overflow tests (Rule 7).
- Performance budgets measured (design 8): open under 100 ms, under 5 ms per frame, snapshot under 32 KB.
- UX test plan (deliverable 7) with scripted tasks and pass criteria, including "Resolve the oldest pending decision"
  and "Pin the siege timer"; results written down. World Settings (D-L6, R-L16) and display options in Settings.
- Spec 09 completion report; in-game check list for Scott in the MineColonies Addons Test instance.
- Exit: every budget met or the miss recorded with its cause; every UX task passes.
