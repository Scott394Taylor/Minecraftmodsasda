# Realm Ledger, the unified book UI (spec 09): as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

- Realm Ledger (spec 09, `docs/specs/factions/09_Unified_Book_UI_Prompt.md`, received 2026-12-08; thread "Build Realm
  Ledger book UI", branch `claude/project-thread-5dwee4`). Spec 09 also owns the project-wide Single-Player
  Verification Audit rule (one player, offline world; timers in game ticks; settings per world; no online calls).
  Phase 0 (docs only, no version change): `mods-src/colonynations/docs/ledger/` ground-truth (BlockUI tag
  v1.21.1-1.0.212-snapshot, MineColonies 1.1.1420, NeoForge 371c514c8 = 21.1.238), design, single-player-audit
  (SP-1..SP-12, fixes S09-1..S09-9, change requests CR-* by owner), evidence appendices, risks-and-questions
  (D-L1..D-L14, R-L1..R-L17, Q-L1), roadmap (0, 1, 2, 3a, 3b, 3c, 4, 5, 6). Key facts: BlockUI throughout, Codex
  included (D-L1; neither Patchouli nor Modonomicon shows live data); MineColonies drops building actions beyond 15
  blocks (`IRangeRestrictedPacket.DEFAULT_RANGE`), so "Open hut window" only in range (D-L2); NeoForge SERVER configs
  are shared by all worlds unless `<world>/serverconfig/<file>` exists (D-L6 copies it on first in-game edit);
  modded HUD layers must hide themselves under F1/F3; sleep and `/time` change only the time of day, not game time;
  whether a paused integrated server answers packets is `UNVERIFIED` (R-L3). Module package
  `com.aexm.colonynations.ledger`, config section `ledger`, save `colonynations_ledger`. Q-L1 (slept night = a day?)
  is open for Scott; default no (elapsed game time).
- Realm Ledger Phase 1, the book shell (0.105.0-ledger1, provisional): as-built notes in ledger design section 10.
  `ledger/book` pure (`Chapter` 15 chapters with ribbon colour and phase label, `LinkId` `<chapter>/<page>[/<entity>]`,
  `History` 64 back/forward, `BookLayout` spread 392 x 243 while BlockUI's fit >= 1, else single 208 x 243),
  `ledger/data` (`LedgerMemory`, SavedData `colonynations_ledger` per player UUID, entry version 1), configs in their own
  files (D-L15: `colonynations-ledger-server.toml` `ledger.enabled/pauseWhileOpen/giveBook`,
  `colonynations-ledger-client.toml` `layout/animations`), packets `ledger_request`, `ledger_open` (sent before the
  window opens, R-L3), `ledger_save` (on close). The comma key (`key.colonynations.panel`, now "Realm Ledger") opens the
  book; with `ledger.enabled` false it opens the Faction panel as before (`WindowFactions.openFromLedger`, D-L14).
  Window `ledger/client/WindowLedger` (layouts `gui/ledger/book.xml`, `book_single.xml`; MineColonies textures by
  reference), `RibbonPane`, `PageTurnPane` (render time only), `LedgerScreen` (mouse 4/5). Item
  `colonynations:realm_ledger` given once at first faction membership (D-L16), recipe book + emerald, texture
  `tools/art/realm_ledger.py` (CI `--check`). Covers point at today's screens (D-L17). Lang from
  `tools/textgen/ledger.py`. Tests `BookTest` (7), `LedgerLayoutTest`, GameTest `LedgerGameTests` (batch
  `colonynations_ledger`). Owners' answers to the audit are in single-player-audit section 6; spec 10's screens are
  reserved in design section 4. In game: R-L3, GUI scales 1 to 4, R-L17.
- Realm Ledger Phase 2 (0.108.0-ledger2, provisional): as-built notes in ledger design section 11. API version 1 is
  pages only (D-L18): `LedgerApi.registerPage(PageDef(chapter, page, parent, module, provider))`, duplicate refused;
  `PageProvider.build(LedgerContext)` -> `PageSnapshot(title, blocks, status)` of `LedgerBlock` (Component, style
  plain/header/good/warn/muted, link or action + label); max 256 blocks, 32 KB (`LedgerPages.fit` trims). Packets
  `ledger_page_request(link, action)`, `ledger_page(link, found, page)`; `LedgerPages` rebuilds the one open page per
  player every 10 server ticks, sends on hash change, keeps an action's status 100 ticks (D-L20); stops on empty link,
  close, logout, server stop. Client `LedgerClient` caches 64 pages, remembers unknown links; paused = no updates, the
  page says so (D-L21). `ledger/pages/FactionPages` (module "factions"): today/cover, realm/cover + 5 tabs,
  diplomacy/cover + 6 per-faction pages (entity = faction id) from `FactionPanelService.detail/list` (discovery rule
  kept; tab buttons -> links, other buttons -> server actions) (D-L19). GameTest `LedgerPagesGameTests` (batch
  `colonynations_ledger`): server filtering after the codec, deep links, pin, trim, watch. R-L18 (rebuild cost).
  Spec 10's audit answers folded into single-player-audit section 6.
- Realm Ledger Phase 3a part 1 (0.109.0-ledger3a, provisional): ledger design section 12. `ledger/pages/TownHallPages`
  (module "townhall"): Government pages = the Town Hall Government bookmark through `DiplomacyService.view(player,
  colonyId, dim, "gov:<page>[:<entity>]")` on the faction's capital colony if the player manages it, else the first managed
  colony (D-L22); bookmark page buttons -> links (`linkFor`), other "gov:" buttons -> actions, non-"gov:" actions ignored.
  Also war/captives, settlements/outposts, economy/treasury, economy/markets. War cover = `Wars.wars` with enemy named only
  via `FactionDirectory.mayView`; Settlements cover = panel Settlements tab. GameTest `LedgerTownHallGameTests` (X 720000).
  PR #137 merged (0.109.0). Part 2 (0.110.0-ledger3a2, provisional): `settlements/capital` = panel tab `CoreViews.TAB`
  (panel "capital" buttons -> that link); SP-12 review: no op-only player control in these chapters (D-L24); hut window and
  Locate building moved to Phase 3c. PR #138 merged (0.110.0).
- Ledger Phase 3b (0.112.0-ledger3b, provisional; design 13): `ledger/pages/BookmarkPages` (module "bookmarks", route
  table `Route(chapter, page, request, entity)`): Faith = Religion bookmark ("rel:<page>", actions only
  `rel:setpolicy:`/`rel:convert:`), Economy cover (links) + Nations bookmark trade/projects pages (board, market,
  contracts, confirmcancel, pboard, pview, projects, pconfirmleave; "nation:<id>" -> diplomacy/talks; actions
  `TradeService.isAction || ProjectService.isAction`); buttons for pages the book lacks become plain text (D-L28).
  `ledger/pages/TerritoryPages`: map button = client action `LedgerBlock.TERRITORY_MAP` ("client:" prefix, D-L25,
  handled in `BookPages.fromSnapshot`), land per dimension, neighbours named only at insight MET (D-L27). IMC receiver
  `ledger/imc/LedgerImc` + pure `ImcContract` (method `ledger_register`, chapters logistics/people only, BiFunction
  provider with entity/action/day/faction, D-L26); Logistics/People local covers say installed-but-not-connected or not
  installed. `LedgerApi.removeForTest`. GameTest `LedgerChaptersGameTests` (X 728000), pure `ImcContractTest`.
- Ledger Phase 3b merged as PR #139 (0.112.0). Phase 3c part 1 (0.114.0-ledger3c, provisional; design 14, checklist
  `docs/ledger/migration.md`): `ledger/pages/TownHallLinks` maps a Town Hall request to its book page (gov ->
  TownHallPages, rel -> Faith, out -> settlements/outposts, trade/project actions -> economy, else Nations routes or
  diplomacy/cover) and `DiplomacyService.handle` (window path only, never the book's own `view()` calls) prepends a row
  "Open this page in the Realm Ledger" with action `book:<link>` while `ledger.enabled`; `WindowNations` closes and calls
  `LedgerClient.openAt(link)` (D-L29). Chapter hotkeys `key.colonynations.ledger.<chapter>` (15, unbound by default,
  `KeybindRegistry.UNBOUND` skipped by `internalConflicts`, D-L30). `ClientPayloads.onOpenFactionPanel` (Capitals "Show")
  opens diplomacy/faction or settlements in the book, falls back to the panel when off (D-L31). Realm/faction settlement
  rows link to `settlements/settlement/<id>` only when spec 10 registered that page (D-L32).
- Ledger Phase 3c part 1 merged as PR #142 (0.114.0). Part 2 (0.116.0-ledger3c2, provisional; design 15):
  `ledger/pages/HutPages` (module "huts", page `settlements/buildings[/<colony id>:<dimension>]`): own player colonies
  with `ACCESS_HUTS`, then each colony's buildings with a client action `client:hut:<colony>,<x>,<y>,<z>,<dim>` (pure
  `ledger/book/HutAction`, RANGE 15); no access and no colony give the same line. Client `ledger/client/HutClient`:
  "Open" within 15 blocks (closes the book, `IBuildingView#openGui(false)`), else "Locate" (MineColonies'
  `HighlightManager` + `TimedBoxRenderData` 60 s, a core-package class: R-L20; chat line with distance and direction).
  Links at the end of the Settlements cover and the capital page (`HutPages.withLink`). D-L33 (no layer over the book).
- Ledger Phase 3c part 2 merged as PR #143 (0.116.0). Phase 4 part 1 (0.119.0-ledger4a, provisional; design 16):
  Ledger clock `LedgerSavedData.ticks` (server ticks, saved `#ticks`; world keys start with `#`). Pure `ledger/track/`
  `Alert` (Critical/Decision/Info, lifetimes 1/2/3 days of 24,000 ticks, D-L34; args starting `#` are lang keys, D-L35),
  `Alerts` (per player, 64 max, refresh same message, group lines, dismissLine, mute per chapter), `Chronicle`
  (world-wide, `chronicleDays` default 120 then 30-day month counts, 4,000 max). `ledger/LedgerTracking` listens to
  Colony Nations' `api/event/*` (war, peace, treaties, met, government, leader, capital lost, founded, outpost
  captured, bankruptcy, state religion, incident); alerts only for player factions (owner + members). Pages
  `ledger/pages/TrackPages`: Today alert lines and latest entries, `chronicle/cover[/<chapter>]`, `settings/alerts`
  (server page, D-L36). Chronicle entries show only when the reader knows every faction named (D-L37). GameTest
  `LedgerTrackingGameTests`. R-L21: pause = no ticks is `UNVERIFIED`.
- Ledger Phase 4 part 1 merged as PR #145 (0.119.0). Part 2 (0.122.0-ledger4b, provisional; design 17):
  `ledger/pages/DecisionPages` (module "decisions"): queue of open diplomatic events (`WorldState.events`) and the
  pending government event, ordered by pure `ledger/track/Urgency` (D-L8); Today lists 5, page `today/decisions`;
  card `today/decision/<event id>` = Nations bookmark `event:<id>` through `BookmarkPages` (Choose = `evchoose:`,
  D-L38); government card = `government/events`. Critical alert -> `LedgerToastPayload` -> client `LedgerToast`
  (client option `toasts`; muted chapter: none; `LedgerTracking.toastsWanted` for tests). Chronicle `added` (saved
  `#added`) + `LedgerMemory.chronicleSeen` (saved `seen`): "since you last looked" (D-L39). GameTest
  `LedgerDecisionsGameTests`.
- Ledger Phase 4 part 2 merged as PR #149 (0.122.0). Part 3 (0.124.0-ledger4c, provisional; design 18): trackers.
  `LedgerApi.registerTracker(TrackerDef(kind, module, provider))` -> `TrackerSnapshot(label, progress, countdown,
  link)`, null = over (unpins). Kinds `event`, `govevent` (`DecisionPages`). Pins: pure `ledger/track/Trackers`
  (5 max, saved `pins`); actions `track:pin:<kind>:<entity>` / `track:unpin:` handled in `LedgerPages.build` for any
  page; Settings page `settings/trackers`. `LedgerTracking.sendTrackers` every 20 ticks -> `LedgerTrackersPayload`.
  Client `ledger/client/TrackerHud`: layer `colonynations:ledger_trackers` above boss_overlay, hidden F1/F3, drawn on
  top of chat/container screens with click-to-open; client options hudScale/hudOpacity/hudLeft/hudTop (D-L40).
  Per-chapter unread marks and cover status lines moved to Phase 5 (D-L41). Spec 10 may register siege trackers.
- Ledger Phase 4 part 3 merged as PR #151 (0.124.0, Phase 4 complete). Phase 5 part 1 (0.126.0-ledger5a, provisional;
  design 19): `ledger/pages/CodexPages` (module "codex"): `codex/cover`, `codex/governments`, `codex/government/<id>`,
  `codex/faiths`, `codex/faith/<id>`, built only from existing lang keys and data; sources = `basis` anchor (+ `<anchor>
  S<n>` per institution); no anchor = not shown (D-L42). `validate_data.py` `codex_checks`. GameTest
  `LedgerCodexGameTests` (Jarldom in three clicks). Merged as PR #153.
- Ledger Phase 5 part 2 (0.127.0-ledger5b, provisional; design 20): `ledger/book/SearchIndex` (pure: normalize,
  `toEntity`/`fromEntity`/`link`, prefix match per word, order by chapter, max 100, `byLetter`) and
  `ledger/pages/IndexPages` (module "index": `index/cover`, `index/letter/<a..z|0>`, `index/search/<words>`). Entries
  built per request for the reader: chapters, own faction and settlements, `FactionDirectory.visible` names, leader and
  settlements only at `Diplomacy.MET` (D-L44), Codex articles by id words (D-L43). Search box `find`/`findgo` in
  `book.xml` and `book_single.xml`; `WindowLedger` swallows keys while the box has focus (Enter searches). R-L24
  (cost, Phase 6). GameTest `LedgerIndexGameTests`. Merged as PR #154.
- Ledger Phase 5 part 3 (0.128.0-ledger5c, provisional; design 21, D-L45, R-L25): `ledger/track/Unread` (pure counts
  per chapter: alerts after `LedgerMemory.looked[chapter]`, muted 0, cap 99), markers saved as `looked`; set by
  `LedgerPages.left` when the book changes chapter, shows its own page, closes (`closed(ServerPlayer)`) or the player
  logs out. `LedgerTracking.unread`/`sendUnread` (`LedgerUnreadPayload`, on change, once a second); client contents
  "N new", ribbon dot + hover "(N new)", server cover status line `unread_since`. GameTest `LedgerUnreadGameTests`.
  Phase 5 complete. Merged as PR #156 (0.128.0).
- Ledger Phase 6 part 1 (0.130.0-ledger6a, provisional; design 22, R-L26): GameTest `LedgerPerfGameTests` (40 met
  factions; every page < 32 KB and < 50 ms x runner factor), `docs/ledger/ux-test-plan.md` (U1-U7 with GameTests and
  results), Diplomacy faction page links spec 10's `diplomacy/leader/<id>` when registered. Merged as PR #157 (8461ea8).
- Ledger Phase 6 part 2 (0.132.0-ledger6b, provisional; design 23, D-L46..D-L49, R-L28, R-L29): pure
  `ledger/book/BookAccess` (`TextSize` 0.6/0.7/0.85/1.0 with `linesPerRow`, `Palette` STANDARD or Okabe-Ito
  #0072B2/#D55E00, `mark` "+ "/"! ", `step`, `scrollTo`, `labelScale` floor 0.45; `BookAccessTest` 5); client options
  `ledger.textSize`, `ledger.palette` (Settings rows); `WindowLedger` Up/Down/Enter rows ("> " marker), Page Up/Down,
  Tab to the search box; XML `tooltip` on back/fwd/contents/find; `tools/l10n/ledger_text.py` (`pseudo <dir>` resource
  pack over en_us.json, `check` overflow estimate, a CI step; UNVERIFIED glyph widths). Results in `ux-test-plan.md`.
- Ledger Phase 6 part 3 (0.134.0-ledger6c, provisional; design 24, D-L50, D-L51, R-L30): `ledger/pages/WorldSettingsPages`
  (`settings/world`; every SERVER config of colonynations captured from ModConfigEvent; owner or op only; `ConfigValue.set`
  in memory, then `ModConfigSpec.save()` if `<world>/serverconfig/<file>` is in use, else TomlWriter REPLACE_ATOMIC to that
  copy; the shared `config/` file is never written), pure `ledger/book/SettingSteps` (`SettingStepsTest` 3), GameTest
  `LedgerWorldSettingsGameTests`. Scott's Q-L1 answer (2026-12-08, slept night = a day): pure `ledger/track/LedgerClock.step`
  moves the Ledger clock by the time of day's forward jump (`LedgerClockTest` 3); alerts expire every 20 server ticks.
  `docs/ledger/completion-report.md` maps spec 09's acceptance criteria. Next: Scott's in-game checks.
