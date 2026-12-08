# Spec 09 Realm Ledger: completion report

As of Phase 6 part 3 (version 0.133.0-ledger6c, provisional). Spec: `docs/specs/factions/09_Unified_Book_UI_Prompt.md`.
Design: [design.md](design.md) (sections 1 to 9 the plan, 10 to 24 as built per phase). Risks, decisions and questions:
[risks-and-questions.md](risks-and-questions.md). Roadmap: [roadmap.md](roadmap.md). Ground truth:
[ground-truth.md](ground-truth.md). Also [single-player-audit.md](single-player-audit.md),
[ux-test-plan.md](ux-test-plan.md) and [migration.md](migration.md).

Every row gives the requirement, its status (done, done with a departure, partly, not done) and evidence read in the
repository. Paths starting with `CN:` are relative to `mods-src/colonynations/src/main/java/com/aexm/colonynations/`;
tests are under `mods-src/colonynations/src/test/java/com/aexm/colonynations/` (pure) and
`mods-src/colonynations/src/gametest/java/com/aexm/colonynations/gametest/` (GameTests); tools under
`mods-src/colonynations/tools/`. "Not confirmed" means the repository does not show it either way.

Nothing of the Realm Ledger has been played or seen in game by Scott yet. Every "done" below is code, docs and CI;
the window itself is drawn only on a client, which CI does not have.

## Author's brief and note

| Requirement | Status | Evidence |
|---|---|---|
| "Integrates each feature": every module's screens as chapters and pages of one book | partly | 15 chapters in `CN: ledger/book/Chapter`; pages from Factions, Government, War, Settlements, Economy, Faith, Territory, Codex and Index (`CN: ledger/pages/*`, design 11 to 20). Logistics and People wait for releases of Colony Freight, Colony Relations and Colony Minds over IMC (`CN: ledger/imc/LedgerImc`, D-L13, D-L26, R-L9) |
| "Easy to navigate... like a book": contents, ribbons, page turning, history, links, search, index | done | Design 10 (shell), 20 (search and index); see "Navigation" below |
| "Tracked cleanly": alerts, decision queue, HUD trackers, unread marks, "where you left off", Chronicle | done with a departure | Design 16 to 18, 21. Alerts, decisions and the Chronicle are fed by Colony Nations' own events in `CN: ledger/LedgerTracking`, not by a registry other modules call (D-L18) |
| Author's note: 09 designed for a single-player offline world, with a rule to verify the whole project | done | Single-Player Audit (deliverable 10 below); D-L11 |

## Deliverables

| # | Requirement | Status | Evidence |
|---|---|---|---|
| 1 | Phase 0 Ground Truth report and the framework decision, with reasons | done | [ground-truth.md](ground-truth.md) answers the spec's eight Phase 0 questions (table "Answers in one screen"); D-L1: BlockUI throughout, Codex included, because neither Patchouli nor Modonomicon shows live server data. PR 129 (docs only) |
| 2 | Information architecture: chapter and page tree, page templates, the three-click path for every page | partly | Chapter tree design 4; click paths written per phase (design 11 to 15, 19, 20). The spec's eight page templates (Cover, List, Detail, Dashboard, Timeline, Map, Codex article, Decision card) are not separate templates: every page is a list of `LedgerBlock`s (`CN: ledger/api/LedgerBlock`, styles plain, header, good, warn, muted; design 11). No sortable or filterable table, no dashboard with sparklines |
| 3 | Design system: component specs, colour tokens, icon list, mockups for every template at GUI scales 1 to 4 | partly | Layouts `mods-src/colonynations/src/main/resources/assets/colonynations/gui/ledger/book.xml` and `book_single.xml`, checked by `ledger/LedgerLayoutTest`; ribbon colours in `CN: ledger/book/Chapter`; palettes in `CN: ledger/book/BookAccess`. Not built: the panes `ledger_statbar`, `ledger_sparkline`, `ledger_timeline`, `ledger_chip`, `ledger_linktext`, `ledger_scrollbar` and the portrait card (design 2; D-L19 moved them to Phase 3a, and no later section builds them; none is found under `CN: ledger/`). No icon set. GUI scales 1 to 4 not seen in game (roadmap Phase 1, R-L4) |
| 4 | Module with packages `api`, `book`, `pages`, `components`, `alerts`, `decisions`, `trackers`, `chronicle`, `codex`, `search`, `net`, `data`, `config` | done with a departure | Inside Colony Nations (Factions decision: modules are packages of `colonynations`). Built: `CN: ledger/api`, `book`, `pages`, `net`, `data`, `config`, plus `client`, `imc`, `item`, `track`. Map: alerts, decisions, trackers and Chronicle = `CN: ledger/track` (`Alert`, `Alerts`, `Urgency`, `Trackers`, `Chronicle`, `Unread`) and `CN: ledger/LedgerTracking`; codex = `CN: ledger/pages/CodexPages`; search = `CN: ledger/book/SearchIndex` and `CN: ledger/pages/IndexPages`; no `components` package (design 10: "not needed yet"). No D-L id records this package mapping |
| 5 | Integration adapters for every existing module, their screens registered as pages (section 7) | partly | Faction panel (`CN: ledger/pages/FactionPages`, D-L19), Government bookmark (`TownHallPages`, D-L22), Religion and Nations bookmarks (`BookmarkPages`), Territory (`TerritoryPages`), huts (`HutPages`), decisions (`DecisionPages`), Town Hall links (`TownHallLinks`, D-L29). Colony Freight, Colony Relations, Colony Minds: the IMC receiving side only (`CN: ledger/imc/ImcContract`, `ledger/imc/ImcContractTest`); those mods send no pages yet (R-L9). Checklist: [migration.md](migration.md) |
| 6 | `en_us.json` for all UI text; a pseudo-locale for overflow testing | done with a departure | UI text from `tools/textgen/ledger.py` (design 9). Pseudo-locale: `tools/l10n/ledger_text.py pseudo` writes a resource pack that overrides `en_us.json` instead of a new language (D-L49); built by CI on every run (`.github/workflows/colonynations.yml`). Design 23 |
| 7 | UX test plan with scripted tasks and pass criteria, each within three clicks of the contents | done with a departure | [ux-test-plan.md](ux-test-plan.md): tasks U1 to U7, each with a GameTest that passed in CI. Departures: "Find Frostholm's leader's hidden agenda" becomes "find a faction's leader" (U2), because leader agendas belong to spec 10 and are not built (design 20; no D-L id); "Pin the siege timer" pins a decision's tracker (U4), because siege trackers wait for spec 10 to register their kind (design 18; no D-L id). The tasks by mouse and keyboard in the drawn window are not done (in-game check 1) |
| 8 | Tests (six bullets) | partly | See the next table |
| 9 | Accessibility and localization check results | partly | [ux-test-plan.md](ux-test-plan.md) "Accessibility and localization checks": pure `ledger/book/BookAccessTest` (5) passes; CI overflow check: English 0 of 49 one-line texts overflow, pseudo text 3 labels at the 0.45 floor. Every in-game check (5 to 9) is open. The glyph widths are estimates (R-L28) |
| 10 | Single-Player Audit Report | done | [single-player-audit.md](single-player-audit.md): checklist answers for every spec and mod (section 1), findings SP-1 to SP-12, fixes this module applies (section 3), change requests to other modules (section 4), owners' answers (section 6). Evidence appendices [audit-specs-evidence.md](audit-specs-evidence.md) and [audit-code-evidence.md](audit-code-evidence.md). Spec 10 is not audited by this report; its thread answered the checklist (section 6) |
| 11 | Risk register and open questions | done | [risks-and-questions.md](risks-and-questions.md): D-L1 to D-L51, R-L1 to R-L30, Q-L1 (answered), the `UNVERIFIED` table |
| 12 | Phased roadmap with exit criteria (Phases 0 to 6) | done with a departure | [roadmap.md](roadmap.md). Phases split into parts: 3a in two (D-L23), 3b, 3c in two (D-L32), 4 in three, 5 in three, 6 in three. Only 3a and 3c have a D-L id for the split; the others are recorded in the roadmap's status lines |

The spec's Tests (deliverable 8):

| Spec test | Status | Evidence |
|---|---|---|
| Server filtering (no hidden data reaches the client) | done | `LedgerPagesGameTests#ledgerPagesShowOnlyMetFactions`: no page or action carries an unmet faction's name, leader, settlement or id, raw bytes and decoded text searched (design 11). Same check per chapter in `LedgerTownHallGameTests#ledgerGovernmentWarAndSettlementPages`, `LedgerChaptersGameTests#ledgerTerritoryEconomyFaithAndImcPages` and `LedgerIndexGameTests#ledgerIndexFindsALeaderInThreeClicksAndNothingUnknown` |
| Deep links resolve | done with a departure | Every link on every page resolves in the GameTests above (design 11, 12, 13). There is no `registerDeepLink` handler: a link id `<chapter>/<page>[/<entity>]` resolves through `LedgerApi.page` (`CN: ledger/api/LedgerApi`, `CN: ledger/book/LinkId`; D-L18) |
| Alerts expire | done | `LedgerTrackingGameTests#ledgerAlertsExpireSurviveReloadAndFreeze` (expires at its tick, not one before); pure `ledger/track/TrackTest` |
| Trackers, alerts and pending decisions survive save and reload, mid-timer | partly | Alerts: the same GameTest saves and loads at 400 of 1,000 ticks and the alert expires at 1,000. Trackers: `LedgerDecisionsGameTests#ledgerTrackersPinSurviveReloadAndEnd`. Pending decisions are the faction modules' own saved events (`WorldState.events`, `GovState.event`; design 17); no Ledger GameTest reloads them: not confirmed by a test here |
| Timers freeze while the game is paused | partly | The Ledger clock counts server ticks (`CN: ledger/data/LedgerSavedData`, design 16); the GameTest shows a 250 ms stall inside one tick moves it by 0. That a paused single-player server stops ticking is `UNVERIFIED` (R-L21); in-game check open |
| Book works without Xaero's maps | done | The CI server has no Xaero, so every Ledger GameTest runs without it (design 11); the Territory cover's map button opens the schematic map (design 13). In-game check 4 open |

## Spec sections

| Requirement | Status | Evidence |
|---|---|---|
| 1. Opening: a primary key plus a book item, given at founding, craftable | done | Key comma, `key.colonynations.panel` (D-L3); item `CN: ledger/item/RealmLedgerItem`, given once when the player first belongs to a faction (D-L16), recipe `data/colonynations/recipe/realm_ledger.json` (book and emerald); config `giveBook`. `LedgerGameTests#theLedgerIsGivenOnceAndKeepsItsPlace` |
| 1. Opens to Today the first time each session, then the last page | partly | The book reopens at the last page (`CN: ledger/data/LedgerMemory.last`, default `today/contents`; design 10). Opening at Today first in each session is not found in the code: not confirmed |
| 1. Visual style: MineColonies textures, faction banner and colour on the cover, title shows the faction's name | partly | MineColonies' town hall book texture (design 10). Banner, faction colour and faction name in the title: not found (the title key `colonynations.ledger.title` is "Realm Ledger"); not confirmed |
| 1. Scaling: GUI scales 1 to 4, single page on narrow screens | done with a departure | `CN: ledger/book/BookLayout` picks the spread only while it draws at scale 1 or more, else `book_single.xml` (design 10). Unseen in game (R-L4) |
| 2. Chapters Today, I to XII, Index and Settings | done | `CN: ledger/book/Chapter`. Logistics and People covers say whether each mod is installed (design 13) |
| 3. Contents, ribbons, page turning, breadcrumb, back and forward, memory, keyboard | done | Design 10 (`CN: ledger/client/WindowLedger`, `RibbonPane`, `PageTurnPane`, `LedgerScreen`, `CN: ledger/book/History`); keyboard design 23 (D-L47); `ledger/book/BookTest` (7) |
| 3. Hyperlinks: every name is a link | partly | Rows link to pages; no links inside running text (`ledger_linktext` not built, D-L19, R-L1) |
| 3. Search and A-Z index | done with a departure | Built per request on the server from what the reader knows, not a compact index sent to the client (D-L43, D-L44). `ledger/book/SearchIndexTest` (3), `LedgerIndexGameTests` |
| 3. Personal bookmarks: pin any page, pinned pages on Today | not done | Pins are HUD trackers of tracked kinds only (`CN: ledger/track/Trackers`); no pin for an arbitrary page found |
| 3. In-world actions: Show on map, Locate building, Open hut window | done with a departure | "Open" within 15 blocks, else "Locate" with MineColonies' outline and a chat line (D-L2, D-L33; `CN: ledger/client/HutClient`, `ledger/book/HutActionTest`). The book closes instead of a layer; no particle trail; no Xaero "Show on map" or "Open on Xaero's World Map" (R-L19) |
| 4.1 Alerts: priority, message, link, expiry, module; toasts; grouping; mute per chapter | done with a departure | Design 16, 17; lifetimes D-L34; mute page D-L36; toast `CN: ledger/client/LedgerToast`. Raised only from Colony Nations' events; no alert-source API (D-L18) |
| 4.2 Decisions awaiting you: one queue for every module, cards, urgency order | partly | Diplomatic events and the government event (`CN: ledger/pages/DecisionPages`), order D-L8 (`CN: ledger/track/Urgency`, `UrgencyTest`). Relationship events, religion incidents and logistics escalations are not in the queue; no participant portraits |
| 4.3 Trackers: up to 5, icon, label, bar or countdown, click opens the page, placement options | done with a departure | `CN: ledger/client/TrackerHud`, D-L5, D-L40; client options `hudScale`, `hudOpacity`, `hudLeft`, `hudTop`. No icon in the box (label, countdown, bar). Kinds `event` and `govevent` only (design 18) |
| 4.4 Chronicle: date, chapter, linked entities, summary; filters; retention | partly | Design 16; retention D-L9 (`chronicleDays` 120); discovery rule D-L37. Filters by chapter only; no faction, settlement, entity or date-range filter |
| 4.5 Status at a glance: cover status lines, "Where you left off", "Since you last looked" | partly | "Since you last looked" per chapter (D-L41, D-L45, `ledger/track/UnreadTest`, `LedgerUnreadGameTests`); "where you left off" is Today's lists (design 17, 18). Cover lines count new alerts; summaries such as "+142 emeralds per day" are not built |
| 5.1 Components; 5.2 one colour and icon set, never colour alone; 5.3 accessibility | partly | 5.3 built (design 23: text size, Okabe and Ito palette, keyboard, tooltips, labels that shrink; D-L46 to D-L48). 5.2 "+ " and "! " marks (D-L46). 5.1 components and an icon set not built (deliverable 3 above) |
| 6. Registry API, versioned; providers filter and send updates; client cache | done with a departure | `LedgerApi.VERSION` 1 has `registerPage` and `registerTracker`; no `registerChapter`, alert, decision, search, Codex or deep-link registration (D-L18). Updates every 10 ticks, the whole page re-sent when its hash changes, not incremental (design 11; no D-L id). Client cache 64 pages (`CN: ledger/client/LedgerClient`) |
| 7. Migration of earlier screens; one key; chapter keys unbound | partly | [migration.md](migration.md); differences from the spec's names R-L15; chapter keys D-L30, `faction/KeybindRegistryTest#everyLedgerChapterHasAKeyThatIsUnboundByDefault`. Colony Relations' Journal key and event windows wait for a Colony Relations release (D-L3, R-L9) |
| Settings: World Settings for every module, editable in game; pause toggle | done | Design 24, D-L6, D-L50; `CN: ledger/pages/WorldSettingsPages`, `ledger/book/SettingStepsTest` (3), `LedgerWorldSettingsGameTests#ledgerWorldSettingsSaveForThisWorldOnly`. Pause D-L4. The audit planned World Settings for Phase 3c; it is built in 6c |

## Open decisions

The spec's OPEN DECISIONS list has seven bullets, not four; all seven are here.

| Spec open decision (default) | Status | Evidence of the shipped default and where it is flagged |
|---|---|---|
| Book item and key, key the main way in (both) | done (default kept) | D-L7, D-L16; key comma (D-L3) |
| HUD tracker limit (5) | done (default kept) | `Trackers.MAX` 5; D-L5 |
| Codex framework (BlockUI unless a guidebook mod adds value) | done (default kept) | D-L1; ground truth section 3; `CN: ledger/pages/CodexPages` |
| Earlier event windows (open as decision cards, no separate window) | partly (default kept for Colony Nations) | D-L10, D-L38: diplomatic and government events open as cards; the chat card stays. Colony Relations' event windows wait for its release (R-L9) |
| Chronicle retention (120 days, then monthly) | done (default kept) | D-L9; `LedgerConfig` `chronicleDays` 120 (10 to 3,650) |
| Pause while open (yes, as a setting) | done (default kept) | D-L4; `LedgerConfig` `pauseWhileOpen` true |
| Multiplayer (out of scope, code side-safe) | done (default kept) | D-L11; client classes only under `CN: ledger/client` |

## Performance

| Spec budget or rule | Status | Evidence |
|---|---|---|
| Pages load lazily; snapshots only for open pages | done | Design 11 (`CN: ledger/LedgerPages`) |
| Updates at most 2 a second per open page | done | `LedgerPages.UPDATE_TICKS` 10 server ticks (design 11) |
| Search on the client over a compact index | done with a departure | D-L44: built on the server per request; cost R-L24 |
| Snapshot building and indexing never on the render thread | done | Built on the integrated server's thread (design 11, 20) |
| Snapshot under 32 KB per page | done | `PageSnapshot.MAX_BYTES`; `LedgerPerfGameTests#ledgerPagesMeetTheServerBudgets` (design 22): 104 pages in 40.34 ms in all; slowest and largest the Diplomacy cover, 3.015 ms and 21,723 bytes (PR 157). About 60 known factions would reach the limit (R-L27) |
| Book open under 100 ms; no frame hitch over 5 ms | not done (not measured) | The CI server draws no window (design 22, R-L26); in-game check on Scott's PC |

## What is left

Questions for Scott: none open. On 2026-12-08 at 17:35 UTC he answered both:
1. Q-L1, does a slept night count as a day for the faction systems: yes. The Ledger clock follows the sun (D-L51,
   design 24); the other modules' SP-3 items follow.
2. May other threads apply the Single-Player Audit fixes (single-player-audit.md sections 4 and 6): yes. Each owning
   thread was sent its items the same hour.

Also his (no decision needed now): the CR-00 wording for spec 00 (SP-11).

In-game checks, all open (install in the MineColonies Addons Test instance on hold until Scott closes Minecraft and
says go): ux-test-plan.md checks 1 to 10 (tasks by mouse and keyboard, search box, ribbon dots at GUI scales 1 to 4,
without Xaero, text size, palette, keyboard marker, tooltips, pseudo-locale, World Settings); pause and paused packets
(R-L3, R-L21); textures (R-L17); hut "Open" and "Locate" (R-L20); toast (R-L22); trackers on the HUD and over the
inventory (R-L23); client budgets (R-L26).

Not built (needs another thread or release): Logistics and People pages (R-L9); spec 10's leader agendas and siege
trackers; components, icon set and inline links (D-L19); personal page bookmarks; Chronicle filters beyond chapter.

Open risks: R-L1 to R-L30; the register marks none resolved.

## Versions and PRs

| Phase | PR | Version |
|---|---|---|
| 0 (docs) | 129 | none |
| 1 | 131 | 0.105.0-ledger1 |
| 2 | 135 | 0.108.0-ledger2 |
| 3a part 1 | 137 | 0.109.0-ledger3a |
| 3a part 2 | 138 | 0.110.0-ledger3a2 |
| 3b | 139 | 0.112.0-ledger3b |
| 3c part 1 | 142 | 0.114.0-ledger3c |
| 3c part 2 | 143 | 0.116.0-ledger3c2 |
| 4 part 1 | 145 | 0.119.0-ledger4a |
| 4 part 2 | 149 | 0.122.0-ledger4b |
| 4 part 3 | 151 | 0.124.0-ledger4c |
| 5 part 1 | 153 | 0.126.0-ledger5a |
| 5 part 2 | 154 | 0.127.0-ledger5b |
| 5 part 3 | 156 | 0.128.0-ledger5c |
| 6 part 1 | 157 | 0.130.0-ledger6a |
| 6 part 2 | 159 (open) | 0.132.0-ledger6b (provisional) |
| 6 part 3 | not opened | 0.133.0-ledger6c (provisional) |

All merged except 159 and part 3.
