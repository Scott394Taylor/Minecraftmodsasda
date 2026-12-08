# Realm Ledger (spec 09) Phase 0: Single-Player Audit, code half, and screen inventory

Evidence appendix of [single-player-audit.md](single-player-audit.md). Facts it marked `UNVERIFIED` about vanilla time,
pause and NeoForge config were checked afterwards in [ground-truth.md](ground-truth.md) sections 6 to 8; see the notes
at the end.

Read-only audit of the code on `main`. Nothing in the repository was changed.

## 0. Scope and baseline

- Repository: this repo. HEAD = `origin/main` = `8f66bd6` (merge of PR #128, 2026-12-07 23:47 -0700).
- Mods audited (main source plus notes from `src/gametest`):

  | Mod | Version (`gradle.properties`) | Java files in `src/main` |
  |---|---|---|
  | colonynations | 0.104.0-border | 506 |
  | colonyrelations | 0.6.0-faith | 94 |
  | colonyfreight | 0.6.0-phase6 | 106 |
  | colonyminds | 0.0.1-design | 73 |

  `colonytrade` is not on `main` (PR #8), so it is not audited.
- Path prefixes used below:
  - `N/` = `mods-src/colonynations/src/main/java/com/aexm/colonynations/`
  - `R/` = `mods-src/colonyrelations/src/main/java/com/aexm/colonyrelations/`
  - `F/` = `mods-src/colonyfreight/src/main/java/com/aexm/colonyfreight/`
  - `M/` = `mods-src/colonyminds/src/main/java/com/aexm/colonyminds/`
  - `NGT/` = `mods-src/colonynations/src/gametest/java/com/aexm/colonynations/gametest/`
- Reference sources (local checkouts):
  - `MC/` = MineColonies `src/main/java/com/minecolonies/`, at git tag `v1.21.1-1.1.1420`, which is the pinned tag.
  - `BUI/` = BlockUI `src/main/java/com/ldtteam/blockui/`, at tag `v1.21.1-1.0.212-snapshot`. The pack uses CurseForge file 7541336. Whether that file matches this tag is UNVERIFIED.
  - `NF/` = NeoForge `src/main/java/net/neoforged/neoforge/`, at commit `371c514c8` (= 21.1.238). The instance runs 21.1.268, so re-verify any NeoForge fact there.
  - `FML/` = FML `loader/src/main/java/net/neoforged/fml/`, at 4.0.43 (`15c77cf`).
- Vanilla behaviour that I could not check in source here (no decompiled Minecraft available) is marked UNVERIFIED. It covers how sleeping and `/time` change `dayTime` versus `gameTime`, and how the integrated server pauses.

---

## 1. Headline findings (code half)

| # | Finding | Checklist Q | Severity for SP | Where |
|---|---|---|---|---|
| F1 | Colony Nations has a full multi-human faction model: invites, accept, leave and stay commands; Sovereign, Lord and Member ranks; MineColonies colony ranks written for other players; a Members tab; a player-vs-player war switch; capital loss when an owner leaves. | 1 | High (scope) | N/core/FactionService.java:352-579, N/command/NationsCommands.java:93-103, N/config/NationsConfig.java:584-588, 633-645 |
| F2 | "Owner online" gating: Nations diplomatic events roll only while the nation's owner is online. Government delegation acts only "while the player is online or a Regent holds the leader's seat", and the UI says so. Relations event deadlines are extended while no decider is online (`ignoreWhenOffline`). In SP these are always true or dead branches, but the wording and the options assume multiplayer. | 2 | Medium (wording, dead config) | N/core/EventService.java:151, N/government/Delegation.java:23-25,213, N/core/GovernmentService.java:804, lang `colonynations.gov.delegation.no_regent`, R/config/RelationsConfig.java:79, R/events/EventService.java:322-338,457-462 |
| F3 | Day counting differs between the mods. Nations' day = overworld `dayTime / 24000`, forward only, so sleeping counts as a new day. Relations runs a colony clock in in-game hours from `dayTime`. Freight and Minds count `gameTime` (elapsed ticks), but Freight's cycle count uses MineColonies' colony day. The spec default ("daily systems count elapsed total ticks, so a skipped night does not count") is met only by Freight's KPIs and by Minds. | 8 | High (needs a decision) | N/core/NationsService.java:329,369-388, R/core/life/LifePaths.java:112-152, F/dispatch/KpiDays.java:11,43-46, F/core/StockService.java:103-105 |
| F4 | Because Nations and Relations read `dayTime`, `/gamerule doDaylightCycle false` would stop Nations days and Relations' hourly life entirely. A multi-day `/time add` advances Nations by N days in one `onNewDay()` call: daily drift and similar steps run once, while settlement catch-up is capped at `maxCatchUpDays`. | 8 | Medium | N/core/NationsService.java:383-388, N/config/NationsConfig.java:434 |
| F5 | No screen of the four mods pauses the world in SP. BlockUI windows default to `pause=false`, and the schematic map returns `isPauseScreen() == false`. | 8 | Medium (Ledger needs its pause toggle) | BUI/views/BOWindow.java:42,107,134-136; BUI/BOScreen.java:340-343; N/ui/ScreenTerritoryMap.java:77; `factions.xml` line 6 |
| F6 | Some timers live only in memory and are lost on save and reload: war town captures, player dates, AI-town talk sessions and the raid-seen flags. | 8 | Low to medium | N/core/WarService.java:84-86, R/core/romance/Dates.java:116, N/core/TalkService.java:71-73 |
| F7 | All gameplay settings are SERVER configs (Nations 291 options, Freight 59, Relations 32, Minds 22), plus one CLIENT config (Nations territory display, 12 options). None can be edited in game. In NeoForge 21.1 a SERVER config is read from `<instance>/config/<modid>-server.toml` unless `<world>/serverconfig/<file>` exists, so today these "world settings" apply to the whole instance, not to one world. | 6, 7 | High (spec asks for per-world, in-game settings) | N/ColonyNations.java:46,83; R/ColonyRelations.java:51; F/ColonyFreight.java:64; M/ColonyMinds.java:54; NF/server/ServerLifecycleHooks.java:62-96; FML/config/ConfigTracker.java:122-158 |
| F8 | Data outside the world save: Capitals' runtime blueprint packs are written to `<game folder>/blueprints/` and shared by every world in the instance. | 7 | Medium | N/core/CapitalGenService.java:326-336, N/capital/gen/GenPack.java:254-344, N/config/NationsConfig.java:1096-1101 |
| F9 | Per-tick budgets were stated and measured for a server. Freight has a "hard" 1 ms budget, but one colony's scan is never split, and docs measured single passes of 13.1 and 19.3 ms. Nations runs a whole new day in one tick (worst about 28 to 34 ms in the CI soak, measured on a CI server, not Scott's PC). | 5 | Medium (frame hitch risk) | F/config/FreightConfig.java:94-96, F/core/FreightScheduler.java:93; `colonyfreight/docs/06-performance.md:26-33`; N/core/NationsService.java:410-456; `colonynations/docs/15-phase-6.md:160-161` |
| F10 | Real-world clocks: one UI use (the territory toast cooldown, `System.currentTimeMillis`). Every other use is profiling or a tick-budget deadline. Four Nations RNGs are seeded from `nanoTime`, which is not a timer. | 3 | Low | N/ui/TerritoryClient.java:144 |
| F11 | No online or network calls anywhere. There is no `updateJSONURL`; `issueTrackerURL` is metadata only. | 4 | None | (grep: zero hits) |
| F12 | Client-only code is side-safe in all four mods. Access goes through `Dist.CLIENT` subscribers, `FMLEnvironment.dist.isClient()` guards, `playToClient` handler lambdas, MineColonies-style module-view suppliers, `@OnlyIn(Dist.CLIENT)` overrides that mirror MineColonies, and Xaero Mixins declared under `"client"`. | 9 | None | see per-mod Q9 |
| F13 | Per-viewer UI exists: MineColonies rank and permission checks, Sovereign or Lord only buttons, and Faction panel content cut to what "this player" has met. It is harmless in SP but must be simplified to a single-owner model. | 10 | Low | see per-mod Q10 |

---

## 2. Cross-cutting facts (apply to every mod)

1. **Logical server in SP.** Every server-side tick handler is a `ServerTickEvent.Post` listener:
   - Nations: N/ColonyNations.java:61.
   - Relations: R/ColonyRelations.java:61.
   - Freight: F/ColonyFreight.java:75.
   - Minds: M/ColonyMinds.java:60.

   These run on the integrated server in SP. Whether the integrated server stops ticking while the vanilla pause menu is open is vanilla behaviour, UNVERIFIED in source here.
2. **Screens do not pause.** BlockUI's `BOWindow.windowPausesGame` defaults to `false` and is read from the layout attribute `pause` (BUI/views/BOWindow.java:42,107). `BOScreen.isPauseScreen()` returns it (BUI/BOScreen.java:340-343).
   - No layout of the four mods sets `pause="true"`. Only `colonynations/gui/factions.xml:6` sets the attribute at all, to `pause="false"`.
   - `ScreenTerritoryMap.isPauseScreen()` returns `false` (N/ui/ScreenTerritoryMap.java:77).
   - So the world keeps ticking under every one of these screens. Window refresh timers count client ticks in `onUpdate()`, which `BOScreen.tick()` calls (BUI/BOScreen.java:284-297). Examples: WindowFactions every 100, N/ui/WindowFactions.java:50,512-517; WindowDispatch every 40, F/ui/WindowDispatch.java:32,254-263.
3. **Where SERVER configs live (NeoForge 21.1, local checkout).** `ServerLifecycleHooks.handleServerAboutToStart` calls `ConfigTracker.loadConfigs(SERVER, FMLPaths.CONFIGDIR, <world>/serverconfig)` (NF/server/ServerLifecycleHooks.java:62,68-89,91-96). `ConfigTracker.resolveBasePath` uses the world folder only if the override file exists there (FML/config/ConfigTracker.java:149-158). So by default each mod's `-server.toml` is per instance, shared by all worlds. A per-world copy is used only when someone puts it in `<world>/serverconfig/`. Re-verify on 21.1.268.
4. **In-game config editing.** NeoForge's mod list enables "Config" only for mods that register `IConfigScreenFactory` (NF/client/gui/ModListScreen.java:373). None of the four mods registers one (grep for `IConfigScreenFactory|ConfigurationScreen`: zero hits). No code calls `.set(` on a config value (grep: zero hits). So no setting can be changed in game today.
5. **`@OnlyIn` stripping.** FML's `RuntimeDistCleaner.handlesClass` handles every non-empty class (FML/common/asm/RuntimeDistCleaner.java:161-162). `@OnlyIn(Dist.CLIENT)` members of mod classes are therefore stripped on a dedicated server at this FML version. This answers the open item in `mods-src/colonynations/docs/capitals/ground-truth.md:319`; re-verify on the installed FML.
6. **MineColonies colony activity**, which Relations and Freight depend on, at the pinned tag:
   - `Colony.updateState()` returns ACTIVE when close subscribers exist (or more than 40 loaded chunks plus an important player online), UNLOADED when an important colony player is online or a force-load timer runs, else INACTIVE (MC/core/colony/Colony.java:425-446).
   - `isActive()` is `state != INACTIVE` (MC/core/colony/Colony.java:1925-1928).
   - In SP the owner is online whenever the world runs, so the player's own colonies count as active.
7. **MineColonies' colony day** (`colony.getDay()`, used by Freight): `checkDayTime()` increments `day` on a night-to-day transition (MC/core/colony/Colony.java:637-657). It runs only in ACTIVE state (MC/core/colony/Colony.java:414). A slept night counts; a multi-day `/time add` counts once.
8. **Keybind registry already exists** in code: `N/faction/KeybindRegistry.java:26-31` (in-house keys) and `:38-42` (keys taken in Scott's pack), unit-tested. The Ledger's registry can absorb it.

---

## 3. Per-mod checklist

### 3.1 colonynations

**Q1. More than one human?** Yes, several features:
- Faction membership:
  - Commands `/colonynations faction invite <player> | accept <faction> | leave | stay` (N/command/NationsCommands.java:93-103, handler 241-257).
  - Service methods `invite`, `accept`, `leave`, `stay` (N/core/FactionService.java:509-576). Pure rules are in N/faction/Factions.java:310-411, and the daily leaving with settlements in `dailyLeaves`, :413.
  - Config `factions.enabled`, `syncColonyRanks`, `leaveCooldownDays`, `leaveStabilityPenalty`, `inviteDays` (N/config/NationsConfig.java:633-645).
- Ranks for other players:
  - `FactionRank` SOVEREIGN, LORD and MEMBER map to MineColonies OFFICER or FRIEND (N/faction/FactionRank.java:13-28).
  - `syncRanks()` adds other players to faction colonies' permissions (`perms.addPlayer`, `setPlayerRank`) and removes them again (N/core/FactionService.java:352-446).
  - The Faction panel's own-faction "Members" tab lists members and invites (N/core/FactionPanelService.java:60,897-910).
- Player-vs-player war:
  - `war.playerVsPlayer` (off by default) and `war.againstPlayers` (off by default) (N/config/NationsConfig.java:584-588).
  - Rules: `pvp_off`/`pvp_addon` (N/war/Wars.java:560-568), `switchedOff` (N/war/Wars.java:1363-1375), "two players negotiate themselves" (N/war/Wars.java:1687), "another player's faction gets an offer" (N/war/Wars.java:1785).
- Who may act for a faction:
  - The Sovereign only for war (`maySpeakForWar`, N/core/WarService.java:773-778).
  - Sovereign or Lords for diplomacy (`mayConductDiplomacy`, N/core/FactionPanelService.java:963-968).
  - Sovereign or Lord for outpost and capital actions (N/core/GovernmentService.java:1514; N/core/OutpostWindow.java:141; N/core/CapitalHutDay.java:359).
- Diplomacy standing mapped onto colony ranks of other players:
  - Open borders add every member of the player faction as Friend in AI colonies (N/core/DiplomacyService.java:715-760, comment at 732).
  - War adds players as Hostile in enemy towns (N/core/WarService.java:672-700). For the single player this part is a real mechanic; only "every member" is multi-human.
- Capital lost because "its owner leaves": cause `LEFT` when the old owner is a member of another player faction (N/capital/Capitals.java:47,420-426; N/core/CapitalService.java:299).
- Outposts: on a fate change "every other player's rank in the colony is taken away (D-O98)" (N/core/OutpostFates.java:27,90).
- Per-player bookkeeping: territory sync budget per player (N/config/NationsConfig.java:763-767), explored chunks per player UUID (N/persist/ExploredSavedData.java:55), town standing per player (`player_relations`, N/config/NationsConfig.java:485-488), Faction panel pins and insight per UUID (N/core/FactionPanelService.java:242-247,278).
- GameTest covering two humans: `factionMembershipAndCapital` with a "Sovereign" and a "Lord" QuietPlayer (NGT/FactionGameTests.java:43-60,327; also NGT/CapitalGameTests.java:443).

**Q2. Online/offline logic.**
- Diplomatic events roll only while the owner is online: `if (n.isAi() || n.ended() || n.ownerUuid == null || online(n.ownerUuid) == null) continue;` (N/core/EventService.java:151). The config comment says "Events only come while the nation's owner is online." (N/config/NationsConfig.java:475-476).
- Event cards are delivered only to an online player (N/core/EventService.java:398-402).
- `treatAsOnline` is a GameTest hook in main code (N/core/EventService.java:484-488). A similar hook is in N/core/PowerService.java:408.
- Government delegation:
  - "Delegated: it puts the policy to the council ... while the player is online or a Regent holds the leader's seat" (N/government/Delegation.java:23-25).
  - `acts = AUTONOMOUS || (DELEGATED && (ctx.ownerOnline() || ctx.regent()))` (N/government/Delegation.java:213).
  - `ownerOnline` = the capital owner is in the player list (N/core/GovernmentService.java:795-806, line 804).
  - The UI row reads "No Regent: Delegated ministries wait while you are offline" (N/core/GovernmentService.java:2149; `colonynations/lang/en_us.json:1966`).
- Chat news, quest expiry and capital-hut news are sent only to online players: `tell` (N/core/DiplomacyService.java:863-871); `onNewDay` quest expiry (N/core/TalkService.java:792-810); N/core/CoreHutKeeper.java:350-368. In SP, anything produced before the player is in the player list (for example on world load) is silently dropped.
- "As soon as a player is online in the overworld" for the near-spawn AI town (N/config/NationsConfig.java:415-418).
- Proximity loops over online players are distance-based and fine for SP: discovery (N/core/DiplomacyService.java:146-160), site watching (N/worldgen/SiteWatcher.java:140,265), war captures (N/core/WarService.java:482), territory sync (N/core/TerritorySync.java:121).
- The catch-up comment says "(after downtime)" (N/config/NationsConfig.java:434) and "server was off" (N/sim/WorldSim.java:20). In SP nothing advances while the game is closed, because the day comes from `dayTime`. Catch-up only happens after clock jumps or for settlements that were skipped.

**Q3. Real-world clocks.**
- Gameplay/UI timer (finding, client-only UI): `final long now = System.currentTimeMillis() / 50L;` is the "You are entering [Faction]" toast cooldown (N/ui/TerritoryClient.java:144; cooldown from the client config, N/config/TerritoryClientConfig.java:53-54). `TerritoryToast.SHOW_MS = 4000` is the toast display time (N/ui/TerritoryToast.java:17), the vanilla toast convention.
- RNG seeds, not timers: N/core/ProjectService.java:61, N/core/TalkService.java:70, N/core/DiplomacyService.java:86, N/core/TradeService.java:60 (`new SplittableRandom(System.nanoTime())`).
- Profiling or tick-budget deadlines (fine):
  - Tick and new-day stats: N/core/NationsService.java:141,154,412-419.
  - Deadline checks: N/core/TerritoryService.java:299,337,555-581; N/territory/TerritoryEngine.java:160-247; N/territory/OwnershipJob.java:134,363; N/territory/FieldJob.java:197; N/territory/CapitalPath.java:98; N/core/TerritoryAdjacency.java:258-314; N/core/OutpostWalls.java:126,388; N/outpost/wall/WallPlanner.java:200; N/core/OutpostSites.java:91,167-212,301-308; N/outpost/AiSites.java:320; N/outpost/SiteSearch.java:311.
  - Timing measurements: N/core/CitizenTradeService.java:144-159,203-301; N/core/PowerService.java:170-235,312-332; N/core/CapitalGenService.java:147-164,342-399; N/capital/gen/GenPack.java:240-346; N/core/TerrainWorker.java:91-123; N/core/SiteScreenWorker.java:96-113; and command timing at N/command/NationsCommands.java:1111-1114.

**Q4. Network calls.** None. Grep for `java.net`, `HttpClient`, `URLConnection`, `Socket`, `URI.create` and `http` in Java found no hits. `META-INF/neoforge.mods.toml:4` has `issueTrackerURL` only, which is metadata.

**Q5. Per-tick budgets and stated basis.**

| Setting or constant | Default | Where |
|---|---|---|
| `simulation.settlementsPerTick` | 2 | N/config/NationsConfig.java:433 |
| `maxCatchUpDays` | 30 | :434 |
| `territory.budgetMicros` | 500 µs (one slice uses half of it, `* 500L`) | :721-722; N/core/TerritoryService.java:299 |
| `territory.estimateThread` | on | :746-751. The comment's basis: "about 6 ms on the test server". |
| `sync.bytesPerSecond` (per player) | 8192 | :763-764 |
| `sync.burstBytes` | 65536 | :765-766 |
| `sync.checksPerTick` (per player) | 8 | :767 |
| `adjacency.pathMicrosPerTick` | 100 | :802-803 |
| `outposts.wallPlannerMicros` | 300 | :881-882 |
| `outposts.siteSearchMicros` | 200 | :891-892 |
| `CUT_PER_TICK` | 2048 | N/settlement/Materializer.java:104 |
| `COLUMNS_PER_TICK` | 256 | N/settlement/Materializer.java:106 |
| `EVENTS_PER_TICK` | 8 | N/core/CapitalGenService.java:133 |
| `CHUNKS_PER_TICK` | 9 | N/core/EmeraldCountryService.java:73 |
| Slow-tick threshold | 5 ms, "one tenth of a 50 ms tick" | N/core/TickStats.java:16-19 |

- The new day (`onNewDay`, `newDay`) runs all daily services in one server tick (N/core/NationsService.java:410-456). Only the Balance of Power run is staged over later ticks (N/core/PowerService.java:149-170).
- Off-thread work: capital packs on a daemon `MIN_PRIORITY` thread (N/core/CapitalGenService.java:102-107); site screening (N/core/SiteScreenWorker.java:43-44); terrain estimates (N/core/TerrainWorker.java:50-51); blueprint loads as `CompletableFuture` (N/settlement/Materializer.java:452-465).
- Stated basis in docs:
  - "spec: ≥30 AI settlements with no TPS loss", with a 50 ms budget for a whole world day (`colonynations/docs/01-architecture.md:34-41`).
  - Soak: new days "worst 27.94 / 33.91 ms". "The CI machine is not Scott's PC and the test server runs nothing else" (`colonynations/docs/15-phase-6.md:160-164`).
  - So the basis is a dedicated or CI server, not an integrated server sharing a PC with the renderer.

**Q6. Config.**
- SERVER `NationsConfig.SPEC` (N/ColonyNations.java:46): 291 options in 29 sections (`spawning` at N/config/NationsConfig.java:369 through `capitals.gen` at :1096), covering every Factions module (enable switches, rates, war, captives, factions, network, territory and sync, power, outposts, economy, religion, capitals).
- CLIENT `TerritoryClientConfig.SPEC`, registered only on the client (N/ColonyNations.java:78-84): 12 display options (layer, contested stripes, markers, tooltips, opacities, outline, zoom, colour overrides, minimap, entering toast and its cooldown) (N/config/TerritoryClientConfig.java:33-54).
- In-game editing: none (section 2, item 4). The client reads synced SERVER values to decide which Town Hall bookmarks to show (N/ui/TownHallTabs.java:72-81).
- Admin tooling is op level 2 (`admin()` at N/command/NationsCommands.java:795-798). In SP it needs cheats on.

**Q7. Data outside the world save.**
- Capitals' runtime packs are written to `FMLPaths.GAMEDIR/blueprints/colonynations_capitals_<pack>/` (N/core/CapitalGenService.java:326-336; writes in N/capital/gen/GenPack.java:254-344; index file `colonynations_index.json`, N/capital/gen/GenPack.java:38). The config comment says they are "written to <game folder>/blueprints/; it is reused until the style pack or the generator changes" (N/config/NationsConfig.java:1097-1101). They are shared by all worlds and survive world deletion.
- Config files are per instance (section 2, item 3).
- All game state is in world SavedData:
  - `NationsSavedData` (overworld, N/persist/NationsSavedData.java:38-39);
  - `TerritorySavedData` and `ExploredSavedData` (per level, N/persist/TerritorySavedData.java:35; N/persist/ExploredSavedData.java:32);
  - MineColonies colony permissions written via its API.

**Q8. Day counting and time jumps.**
- Clock: `advanceClock(overworld.getDayTime() / 24000L);` (N/core/NationsService.java:329).
- Rule (N/core/NationsService.java:369-388):
  > "Days follow the overworld clock (sleeping skips a night = a new day, like MineColonies), but only forward: `/time set` backwards never rewinds the simulation. Jumps are applied at once; catch-up per settlement is capped by `maxCatchUpDays`."
  ```java
  if (state.clockDay < 0 || clockDay < state.clockDay) { state.clockDay = clockDay; markDirty(); return; }
  if (clockDay > state.clockDay) { state.day += clockDay - state.clockDay; state.clockDay = clockDay; onNewDay(); }
  ```
  `WorldState.day` and `clockDay` are documented at N/persist/WorldState.java:28-31.
- Sleep: `dayTime` crosses a multiple of 24000, so +1 day. The skipped night counts. This differs from the spec default.
- `/time add 72000`: `state.day += 3`, but `onNewDay()` runs once, so `Relations.dailyDrift` (N/core/NationsService.java:430-439) and every service's `onNewDay(day)` step once. AI settlements catch up per day up to 30 (N/sim/WorldSim.java:37-55).
- `/time set` backwards (for example `/time set day` in the evening): `clockDay` is reset with no new day. The next day starts when `dayTime` next crosses a 24000 boundary. No day is lost or gained, but the current day is stretched.
- `/gamerule doDaylightCycle false`: `dayTime` stops, so no Nations day ever passes (inference from line 329). Vanilla gamerule behaviour is UNVERIFIED in source here.
- `/colonynations advance <days>`: `state.day += days; onNewDay();` (N/core/NationsService.java:391-396).
- Other timers in Nations:
  - Session tick counter `ticks` (not saved; N/core/NationsService.java:67,264-267,281), used for `ticks % MINUTE` jobs and town life.
  - War capture `CAPTURE_TICKS = 20`, progress in memory only (N/core/WarService.java:77,86,305,470-483).
  - Raid grace on `gameTime` (N/core/WarService.java:73,238,342).
  - Talk sessions and hurt cooldown on `gameTime` (N/core/TalkService.java:184-187,228,379), in memory (:71-73).
  - Materializer retry (N/settlement/Materializer.java:345,1132).
  - Outpost pending actions (N/core/GovernmentService.java:1544,1621).
  - Religion service windows on time of day (`Window.open(level.getDayTime())`, N/core/ServiceKeeper.java:186; N/religion/Services.java:53-61). Skipping the night skips no service, because services start at hour 1000.
  - Watchtower raid warning keyed by `dayTime / 24000` in memory (N/core/ProjectService.java:801-815).
- Pause: all timers above are server ticks, `gameTime` or `dayTime`, so a paused integrated server freezes them. The screens do not pause (section 2, item 2).

**Q9. Client-only code.** Files importing `net.minecraft.client`, BlockUI, `blaze3d`, NeoForge client classes, MineColonies client classes or Xaero:
- Everything in `N/ui/` that imports those packages: ClientEvents, ClientPayloads, CoreInfoModuleView, FactionKeys, LeaderModelTypes, ScreenTerritoryMap, TempleInfoModuleView, TerritoryClient, TerritoryToast, TownHallTabs, WindowCoreInfo, WindowFactions, WindowNations, WindowTemple. The thin subclasses WindowGovernment, WindowReligion and WindowOutpost import none, but extend WindowNations.
- `N/integration/xaero/*`, `N/mixin/minimap/*` and `N/mixin/worldmap/*`.
- N/capitalhut/BlockHutCapital.java and BlockHutCore.java, which import ClientLevel and LocalPlayer.
- N/clergy/JobClergy.java, N/council/JobCouncillor.java and N/markethut/JobMerchant.java, which import `com.minecolonies.api.client.render.modeltype.ModModelTypes`.

How they are reached:
- `@EventBusSubscriber(value = Dist.CLIENT)` on N/ui/ClientEvents.java:26 and N/ui/LeaderModelTypes.java:30.
- `FactionKeys.init` and the CLIENT config only inside `if (FMLEnvironment.dist.isClient())` (N/ColonyNations.java:78-84).
- Packet handlers are `playToClient` lambdas, so client classes load only when a packet arrives (N/network/NationsNetwork.java:35-78).
- Module views come through `() -> TempleInfoModuleView::new` and `() -> CoreInfoModuleView::new` suppliers (N/clergy/ClergyModules.java:25-26; N/capitalhut/CapitalHutModules.java:33-34).
- `BlockHutCapital/Core.getRequirements` is `@OnlyIn(Dist.CLIENT)` (N/capitalhut/BlockHutCapital.java:109-123; BlockHutCore.java:107-121), the same as MineColonies' own override (MC/api/blocks/AbstractBlockHut.java:131-133). `CapitalHutClient` imports no client package.
- `ModModelTypes` is a constants-only class (MC/api/client/render/modeltype/ModModelTypes.java:3-11) that MineColonies' own jobs use on both sides (for example MC/core/colony/jobs/JobLumberjack.java).
- The Xaero Mixins are in the `"client"` arrays (`colonynations.minimap.mixins.json`, `colonynations.worldmap.mixins.json`). The citizen Mixin (`colonynations.citizen.mixins.json`) is common and server logic.

Verdict: no finding.

**Q10. UI for several viewers or per-player permissions.**
- Nations, Government, Religion and Outpost pages require `colony.getPermissions().getRank(player).isColonyManager()` (N/core/DiplomacyService.java:1077-1081).
- Events can be answered by the event's player or any colony manager (N/core/EventService.java:311-321).
- Faction panel:
  - The tab set depends on own versus foreign faction; Members is own only (N/core/FactionPanelService.java:57-60,239).
  - Content is cut to what this viewer has met (`insight`, :279-283).
  - Pins are per UUID (:242-247).
  - War Room buttons are for "the viewer's Sovereign" (N/core/WarRoom.java:22-28).
  - Capital "Demolish" is for the Sovereign (N/core/CoreViews.java:20).
- Outpost page actions: "only the Sovereign or a Lord sees them" (N/core/GovernmentService.java:1514).
- The panel asks the server again every 100 client ticks (N/ui/WindowFactions.java:50,512-517), a refresh, not multi-viewer sync.

### 3.2 colonyrelations

**Q1. More than one human?** No PvP. The rules are written for several players:
- "One partner at a time" across players: a citizen can be "taken by another player" (R/core/romance/PlayerBonds.java:13-15,63-75).
- Per-player daily social actions: "Social actions each player may spend on each citizen per in-game day" (R/config/RelationsConfig.java:88-89; stored per player, R/core/ColonyBook.java:20).
- `officersCanLead`: officers may resolve colony events (R/config/RelationsConfig.java:78; R/events/EventService.java:43-51).
- The "use authority" choice of Rival Suitors needs "only the colony's owner, not any player" (R/events/Effects.java:429-436).
- Rival Suitors themselves are citizen rivals, not human ones (R/core/life/LifeEngine.java:750-755).

**Q2. Online/offline logic.**
- `ignoreWhenOffline` (default false): "Off: event windows pause while no permitted player is online." (R/config/RelationsConfig.java:79).
- Applied hourly: `if (!RelationsConfig.IGNORE_WHEN_OFFLINE.get()) { extendWhileAway(svc, 1); }` (R/events/EventService.java:457-462).
- `extendWhileAway` extends each pending deadline while `!deciderOnline(...)` (R/events/EventService.java:322-338).
- `deciderOnline` checks the player list or `colony.getMessagePlayerEntities()` (R/events/EventService.java:53-63,96-104).
- On login, waiting decisions are re-announced (R/ColonyRelations.java:65,80-93; R/events/EventService.java:301-319). This is useful for "Where you left off".
- Dates end when "the player goes far away or offline" (R/core/romance/Dates.java:405-430). Sessions are in memory (:116).
- Away penalty (spec "away/offline 7 days") is already distance-based in code:
  - "Every second: a player standing inside the colony has been seen there today" (R/core/romance/PlayerMarriage.java:276-286; caller R/core/SocialScheduler.java:99-109, `colony.isCoordInColony`).
  - The penalty applies from `day - seen >= awayDays` (R/core/romance/PlayerMarriage.java:238-247; config `awayDays` 7, R/config/RelationsConfig.java:130-131).
  - Days are colony-clock days, which stop while the colony is inactive (below).
- The colony clock stands still while the colony is inactive: "An inactive colony's clock stands still (MineColonies does not simulate it either)" (R/core/life/LifePaths.java:138-152). MineColonies marks a colony INACTIVE when no important player is online (MC/core/colony/Colony.java:425-446). In SP the player's own colonies stay active.

**Q3. Real-world clocks.** Only profiling: `SocialScheduler` cost (R/core/SocialScheduler.java:60,74), reported by `/colonyrelations debug perf`. No gameplay timer. `LifeClock.CLOCK` is a save key, not a clock API.

**Q4. Network calls.** None.

**Q5. Budgets.**
- Count-based, no time budget:
  - Once a second (`PERIOD_TICKS = 20`) each colony evaluates 1/60 of its citizens (`SLICES = 60`) (R/core/SocialScheduler.java:28-40).
  - The life paths advance at most `HOURS_PER_PASS = 6` in-game hours per pass per colony (R/core/life/LifePaths.java:62,88).
- Stated target: "target < 0.5 ms for 150 citizens" (`colonyrelations/docs/01-architecture.md:128`).

**Q6. Config.** SERVER `RelationsConfig.SPEC` (R/ColonyRelations.java:51): 32 options in the sections romance, leadership, social, life, faith, player_romance and debug (R/config/RelationsConfig.java:65-135). No in-game editing.

**Q7. Data outside the world save.** None. `ColonyRelationsSavedData` lives in the level's data storage (R/data/ColonyRelationsSavedData.java:34-35).

**Q8. Day counting and time jumps.**
- Day: `clock == Long.MIN_VALUE ? Math.floorDiv(colony.getWorld().getDayTime(), 24000L) : LifeClock.dayOf(clock)` (R/core/RelationsService.java:100-108).
- Colony clock in in-game hours (R/core/life/LifeClock.java:3-12):
  > "the world's clock can jump: `/time set day` puts it back to day 0 ... The clock starts equal to the world's hour count ..., follows it while the colony is active, and ignores backward or very large jumps."
  ```java
  public static final long MAX_JUMP_HOURS = 24L * 60L;                       // LifeClock.java:23
  return delta < 0 || delta > MAX_JUMP_HOURS ? 0 : delta;                   // LifeClock.java:29-34
  final long world = Math.floorDiv(colony.getWorld().getDayTime(), 1000L);  // LifePaths.java:112
  final long step = active ? LifeClock.step(seen, world) : 0;               // LifePaths.java:142
  ```
- Sleep: the jump of about 11 hours is "lived through" hour by hour, 6 hours per pass (R/core/life/LifePaths.java:180-209), so night hours count, including daily steps at hour 0.
- `/time add` up to 60 days: lived through, catching up over many passes. More than 60 days: ignored, and the colony keeps its own count (logged at R/core/life/LifePaths.java:143-147).
- `/time set` backwards: step 0, the clock stands.
- `doDaylightCycle false`: no hours pass (inference).
- Debug skip: `/colonyrelations debug hours` (R/core/life/LifePaths.java:156-174).
- Time of day for dialogue and romance comes from `dayTime % 24000` (R/content/Dialogue.java:56-58; R/core/SocialService.java:360; R/core/romance/PlayerRomance.java:128).
- Date length is measured in colony hours (R/core/romance/Dates.java:423).

**Q9. Client-only code.** All under `R/client/`:
- `ClientKeys.init` is called only when `FMLEnvironment.dist.isClient()` (R/ColonyRelations.java:66-70).
- `ClientEvents` has `@EventBusSubscriber(value = Dist.CLIENT)` (R/client/ClientEvents.java:35).
- Packet handlers are `playToClient` lambdas (R/network/RelationsNetwork.java:80-99).

Verdict: no finding.

**Q10. Per-viewer UI.**
- Event choices are checked for "the decider" (`canLead`/`canDecide`; R/events/EventService.java:43-51,86-93).
- The Relationships tab, Journal and Social page show "your" tier, actions left and Reputation per viewing player (headers at R/client/WindowCitizenRelations.java:33-37 and R/client/WindowSocial.java:9-12).
- Harmless in SP.

### 3.3 colonyfreight

**Q1. More than one human?** None found. The only per-player logic is MineColonies permission checks (Q10).

**Q2. Online/offline logic.**
- The scheduler skips colonies that are not `isActive()` (F/core/FreightScheduler.java:93-100), which is MineColonies' online-based state (section 2, item 6). In SP the player's colonies stay active.
- There is no owner-online rule of its own.

**Q3. Real-world clocks.** Profiling and budget only:
- Per-tick cost stats (F/core/FreightScheduler.java:60-73).
- Budget deadline (F/core/FreightScheduler.java:86-93).
- Scan cost (F/core/FreightScheduler.java:135-153; F/core/StockService.java:80,108).

**Q4. Network calls.** None.

**Q5. Budgets.**
- `general.tickBudgetMicros` = 1000: "Hard budget for Colony Freight per server tick ... Work that does not fit waits for the next tick." (F/config/FreightConfig.java:94-96).
- The budget is checked only between colonies: `while (!QUEUE.isEmpty() && visited < total && System.nanoTime() - start < budgetNanos)` (F/core/FreightScheduler.java:93). One colony's scan always runs whole.
- Other cadences:
  - `scanIntervalTicks` 100 (:97-98)
  - `stockScanTicks` 1200
  - `districtRecomputeTicks` 6000
  - `depotTicks` 200
  - `dockTicks` 100 (:153-211)
- Stated basis and measurement:
  - "Budget (spec): < 1 ms per tick for a 150-citizen colony with 15 couriers" (`colonyfreight/docs/06-performance.md:3`).
  - "single passes reached 13.1 ms and 19.3 ms ... R4 is real: a Dispatcher pass needs to be split across ticks" (`colonyfreight/docs/06-performance.md:26-33`).

**Q6. Config.**
- SERVER `FreightConfig.SPEC` (F/ColonyFreight.java:64): 59 options in the sections general, priority, assignment, storage, network, dock, companions and kpi (F/config/FreightConfig.java:91-231).
- No in-game config editing.
- Per-colony choices are in the world save and are changed in game through commands (`/colonyfreight mode`, `dispatcher`, `rule`, `zone`, ...; F/command/FreightCommands.java:66-110) and Dispatch tab buttons (`DispatchActionPayload`, F/net/DispatchViewService.java:72).

**Q7. Data outside the world save.** None.
- `FreightSavedData` is overworld data storage (F/data/FreightSavedData.java:31-36).
- Priority rules and zone categories are datapack resources (F/ColonyFreight.java:76-77).

**Q8. Day counting and time jumps.**
- KPI day: "A 'day' is `gameTime / 24000`" (F/dispatch/KpiDays.java:11); `Math.floorDiv(tick, TICKS_PER_DAY)` (:43-46).
- The scheduler clock is `event.getServer().overworld().getGameTime()` (F/core/FreightScheduler.java:84).
- Ledger, ABC and dead-stock windows count `gameTime` ticks (F/core/StockService.java:86-91).
- Daily cycle count uses MineColonies' colony day: `final int day = colony.getDay(); if (FreightConfig.DAILY_COUNT.get() && day != data.lastCountDay && ...)` (F/core/StockService.java:103-105).
- Effects:
  - Sleep and `/time` change only `dayTime` (vanilla, UNVERIFIED in source). The KPI days, ledger windows and aging do not count a skipped night, which matches the spec default.
  - The cycle count follows MineColonies' night-to-day transitions (section 2, item 7), so a slept night does count there.
  - That is two day definitions in one mod.

**Q9. Client-only code.** Client classes are only in `F/ui/`: ClientPayloads, the four module views, NetworkMapPane and the four windows.
- Packet handlers are `playToClient` lambdas (F/net/FreightNetwork.java:36-51).
- Module views go through suppliers: `new BuildingEntry.ModuleProducer<>(KEY, null, () -> DispatchModuleView::new)` (F/ui/DispatchModules.java:32); also F/building/DepotModules.java:10-11, F/building/DockModules.java:10-11 and F/ui/HutDeliveriesModules.java:28.
- `DispatchModules` and `HutDeliveriesModules` sit in `ui/` but import no client package. They run in common setup on both sides (F/ColonyFreight.java:89-91).
- The views' `getWindow` is `@OnlyIn(Dist.CLIENT)` (F/ui/DepotModuleView.java:111, DockModuleView.java:90, HutDeliveriesModuleView.java:22, DispatchModuleView.java:26).

Verdict: no finding.

**Q10. Per-viewer UI.**
- Views require ACCESS_HUTS (F/net/HutViewService.java:40; F/net/DispatchViewService.java:60,117).
- Actions require MANAGE_HUTS, and buttons appear only if the viewer `canManage` (F/net/DispatchViewService.java:72,132).
- Harmless in SP.

### 3.4 colonyminds

**Q1. More than one human?** None found.

**Q2. Online/offline logic.**
- AUTONOMOUS upgrades need "an online manager as the requester"; otherwise the request falls back to the approval list (M/autonomy/ApprovalService.java:74-91; `onlineManager` :118-131 loops online players with MANAGE_HUTS).
- Text events go to online players nearby with RECEIVE_MESSAGES (M/textevent/TextDisplay.java:50-57).
- In SP these are always satisfied while the player is in the world.

**Q3. Real-world clocks.** None (grep: zero hits in `M/`).

**Q4. Network calls.** None.

**Q5. Budgets.**
- `scheduler.citizenBudgetPerTick` 4 and `minTurnIntervalTicks` 200 (M/config/ColonyMindsConfig.java:59-63); loop at M/core/ColonyScheduler.java:48-74.
- Path costs run on MineColonies' pathfinding thread.
- Stated target: "under 0.5 ms per tick on average with 100 citizens, and never add a single spike over 5 ms". The numbers "are estimates from operation counts, not measurements" (`colonyminds/docs/06-performance.md:3-5`).

**Q6. Config.**
- SERVER `ColonyMindsConfig.SPEC` (M/ColonyMinds.java:54): 22 options in the sections scheduler, pathing, autonomy, relationships and text (M/config/ColonyMindsConfig.java:59-108).
- Per-colony `ColonySettings` (autonomy level, auto-upgrade types and caps, text display) are in the world save. They are edited "by players with MineColonies' Action.MANAGE_HUTS permission" (M/data/ColonySettings.java:9-19) through `/colonyminds autonomy|requests|approve|deny` (M/command/ColonyMindsCommands.java:41-51).

**Q7. Data outside the world save.** None. `ColonyMindsSavedData` is overworld data storage (M/data/ColonyMindsSavedData.java:34-39).

**Q8. Day counting and time jumps.**
- Everything uses `gameTime`:
  - scheduler (M/core/ColonyScheduler.java:48, 91);
  - `SEVEN_DAYS = 7 * 24000L` for the auto-upgrade budget (M/autonomy/ApprovalService.java:25,80-81);
  - advisor `DAY = 24000` (M/autonomy/CareerAndUpgradeAdvisor.java:23,37);
  - hazard half-life in ticks (M/config/ColonyMindsConfig.java:78-79);
  - activity dwell (M/autonomy/CitizenActivityHook.java:105-131);
  - decision log timestamps (M/core/MindService.java:108-114).
- Time of day comes from `dayTime % 24000` (M/autonomy/DecisionService.java:68; M/textevent/TextConditions.java:129).
- A slept night does not count as elapsed time (vanilla, UNVERIFIED), which matches the spec default.

**Q9. Client-only code.** `M/client/*`:
- `@EventBusSubscriber(value = Dist.CLIENT)` (M/client/ClientEvents.java:18).
- Packet handlers are `playToClient` lambdas (M/network/ColonyMindsNetwork.java:44,47).

Verdict: no finding.

**Q10. Per-viewer UI.**
- Approve and Deny need MANAGE_HUTS (M/autonomy/ApprovalService.java:46-50).
- The Mind snapshot carries whether this viewer may manage (M/core/MindService.java:48,60).
- Harmless in SP.

---

## 4. Screen inventory (for the spec 09 section 7 migration table)

Chapter labels: Today, I Realm, II Settlements and Provinces, III Government, IV Diplomacy, V War, VI Territory, VII Economy, VIII Faith, IX Logistics, X People, XI Chronicle, XII Codex, Index and Settings; "4.1" means alerts and "4.2" means decision cards.

### 4.1 Key mappings

| Key (default) | Mod, class | Action | Spec 09 |
|---|---|---|---|
| Comma | colonynations `key.colonynations.panel`, N/ui/FactionKeys.java:28-29, 74-78 | Opens the Faction panel | Replaced by the Ledger's primary key (spec 7) |
| Semicolon | `key.colonynations.territory_layer`, N/ui/FactionKeys.java:32-33, 79-83 | Toggles the territory layer on Xaero's maps (action-bar message) | Stays with the map module |
| F6 | `key.colonynations.territory_map`, N/ui/FactionKeys.java:36-37, 84-87 | Opens the schematic territory map | Chapter hotkey for VI Territory (unbound by default per spec) or keep |
| Mouse 4 | colonyrelations `key.colonyrelations.talk`, R/client/ClientKeys.java:35-36, 64-73 | Talk to the citizen under the crosshair (dialogue window) | Not listed in spec 7. In-world action, so keep. |
| Shift + Left Alt | `key.colonyrelations.journal`, R/client/ClientKeys.java:37-38, 75-78 | Relationship Journal | Retire (spec 7 says "J retired"; J was already replaced in 0.4.1, R/client/ClientKeys.java:23-26). The header of R/client/WindowJournal.java:22 still says "key J". |

Freight and Minds register no keys. A conflict logger runs on first world tick (N/ui/FactionKeys.java:90-110). The registry data is in N/faction/KeybindRegistry.java:26-42.

### 4.2 colonynations screens

| Screen | Class | How it opens | Shows | Spec 09 target |
|---|---|---|---|---|
| Faction panel (top-level BOWindow, `gui/factions.xml`) | N/ui/WindowFactions.java:47 | Comma key. Also a clicked capital news line (`OpenFactionPanelPayload`, N/network/NationsNetwork.java:59-61; N/ui/ClientPayloads.java:38) and "Open in the Faction panel" in a core hut tab (N/ui/WindowCoreInfo.java:70) | Cards of met factions with search, sort and pin. Tabs: Overview, Settlements, Statistics, Economy, Relations, then Diplomacy (foreign: audience proposals, War Room) or Members (own). Own capital page `capital` (N/core/FactionPanelService.java:57-60, 286-296). "Show on map" (:251, 995) | Merged into the book (spec 7): Overview and Statistics go to I Realm; Settlements and the capital page to II; Economy to VII; Relations and Diplomacy to IV; War Room to V; Members is removed (multi-human) |
| Town Hall "Nations" bookmark (page of the Town Hall window) | N/ui/WindowNations.java:28; bookmark N/ui/TownHallTabs.java:66-114; installed on `ScreenEvent.Init.Post`, N/ui/ClientEvents.java:58-80 | Town Hall window, bookmark | Left: known nations, Events (`events`), Ledger (`ledger`), Trade board (`board`), Projects board (`pboard`) (N/core/NationsViews.java:106-124). Right: nation detail (standing and reasons, treaties, proposals, gifts), market and contracts, confirmations | Nations detail goes to IV Diplomacy; trade board and contracts to VII Economy; projects board to IV/VII; Ledger to XI Chronicle; Events to Today and 4.2 decision cards (spec 7: "Town Hall Diplomacy module, Projects board, Trade board, Ledger") |
| Town Hall "Government" bookmark | N/ui/WindowGovernment.java:11; action prefix `gov` (N/core/GovernmentService.java:92-95) | Town Hall bookmark, shown while `government` is on (N/ui/TownHallTabs.java:72-75) | Overview, choose and confirm government, council, appoint, traits, institutions, historical basis, policies, delegation, reform, events, captives, outposts, Treasury (N/core/EconomyPages.java:30), Markets (N/core/MarketPages.java:32) (switch at N/core/GovernmentService.java:1167-1243) | III Government (spec 7: "Government tab"); captives to III/V; outposts to II; Treasury and Markets to VII Economy; basis to XII Codex; events to 4.2 |
| Town Hall "Religion" bookmark | N/ui/WindowReligion.java:12; N/core/ReligionViews.java:50-75 | Town Hall bookmark while `religion` is on (N/ui/TownHallTabs.java:77-80) | State religion, composition per holding, customs, temples and clergy, policy, conversion, codex | VIII Faith; codex to XII (spec 7: "Religion tab, codex") |
| Town Hall "Outpost" bookmark | N/ui/WindowOutpost.java:11; N/core/OutpostWindow.java:36-60; visibility from N/ui/OutpostClient.java | Only on Town Halls of the player's own outposts (N/ui/TownHallTabs.java:82-87) | Buildings against the cap, wall and its actions, garrison, supply, connectivity, influence | Stays native (spec 7: "Outpost hub window stays as a hut window; listed in Settlements"). In code it is a Town Hall bookmark, not a separate hut. |
| Schematic territory map (vanilla `Screen`) | N/ui/ScreenTerritoryMap.java:24 | F6 key | Chunks in faction colours, borders, contested stripes, settlement markers; drag, zoom, R to centre (N/ui/ScreenTerritoryMap.java:404) | VI Territory schematic map (spec 7: "Map layers (03) stay on Xaero's maps; schematic map in Territory") |
| Xaero World Map and Minimap territory layer | N/integration/xaero/WorldMapTerritoryHighlighter.java, MinimapTerritoryHighlighter.java; Mixins under `"client"` | Semicolon toggle; client config `showLayer`/`showOnMinimap` | Faction fill, outline and tooltips on Xaero's maps | Stays on Xaero (spec 7) |
| "You are entering [Faction]" toast | N/ui/TerritoryToast.java:15 (vanilla `Toast`), shown from N/ui/TerritoryClient.java:135-164 | `TerritoryCrossingPayload` (N/network/NationsNetwork.java:76-78) | Faction name and government, in faction colour | Alert (4.1). Could stay a toast; its cooldown should move to game ticks (F10). |
| Temple tab (hut module window) | N/ui/WindowTemple.java:25 with N/ui/TempleInfoModuleView.java:17; producer N/clergy/ClergyModules.java:25-26 | Temple hut window | Workers, congregation, missions, congregations abroad, upgrade path | Hut window stays; summary in VIII Faith |
| Core Buildings tab (hut module window) | N/ui/WindowCoreInfo.java:26 with N/ui/CoreInfoModuleView.java:16; producer N/capitalhut/CapitalHutModules.java:33-34 | Palace and every core hut window | Slots, buildings elsewhere, government unlocks; link to the Faction panel's capital page | Spec 7: "Core Buildings window (08) to the Capital page in Settlements". The hut tab itself stays native. |
| Other hut windows | MineColonies' standard `WorkerBuildingModuleView`/`LivingBuildingModuleView` (N/capitalhut/CapitalHutModules.java:20-28; N/markethut/MarketModules.java:16-20; N/clergy/ClergyModules.java:19-22; N/council/CouncilJobs.java:143-146) | Hut windows | MineColonies' worker and housing pages | Stay native ("Treasury, Market, Storehouse windows stay as hut windows") |
| Diplomatic event chat card | N/core/EventService.java:398-430; choices run `/colonynations event <id> <choice>` (N/command/NationsCommands.java:89-92) | Rolled daily (owner online) or by command | Title, text, days left, a clickable choice line with preview | 4.2 decision cards on Today |
| AI-town conversation (chat menu) | N/core/TalkService.java:1-14 header; clicks run `/colonynations talk <token> <action>` (N/command/NationsCommands.java:85-88) | Right-click an AI townsperson | Who they are, strength, standing, a culture line, Talk, Ask for work, Tribute, Hand over | Closest to "Diplomatic conversation window (01): stays; opened from Diplomacy". In code it is a chat menu, not a window. |
| News and status lines in chat | `DiplomacyService.tell` (N/core/DiplomacyService.java:863-871), `CoreHutKeeper.tell` (N/core/CoreHutKeeper.java:350-368) and others | Server events | Treaty, war, capital and hut news | 4.1 alerts and XI Chronicle |
| Build-tool hint "Only in your capital" | N/capitalhut/BlockHutCapital.java:104-123 | Structurize build tool | Requirement line | Not a screen; unchanged |

### 4.3 colonyrelations screens

| Screen | Class | How it opens | Shows | Spec 09 target |
|---|---|---|---|---|
| Relationships tab of the citizen window | R/client/WindowCitizenRelations.java:38; bookmark R/client/RelationsTab.java:28; installed at R/client/ClientEvents.java:49 | Citizen window bookmark | Your tier and state, stat bars, social actions, the citizen's circle, shared memories; buttons for dialogue (:73) and family tree (:81) | Stays in the citizen window, mirrored in X People (spec 7) |
| Town Hall "Social" bookmark | R/client/WindowSocial.java:14; R/client/SocialTab.java:59; installed at R/client/ClientEvents.java:99 | Town Hall bookmark | Couples, decisions waiting, coming up, your Reputation, relationship happiness, household | Stays as a local view, links to X People (spec 7) |
| Social book (standalone) | R/client/WindowSocialBook.java:11 | `/colonyrelations social` (R/command/RelationsCommands.java:115) when no Town Hall page is open (R/client/ClientPayloads.java:47-73) | Same as the Social page | X People |
| Relationship Journal | R/client/WindowJournal.java:25 | Shift + Left Alt | Every relation of the player sorted by tier, Romance, Loyalty or last visit; "Needs attention" | X People; key retired (spec 7) |
| Dialogue window | R/client/WindowDialogue.java:29 | Talk key (Mouse 4) on a citizen, or "open_dialogue" in the Relationships tab | Portrait, line, up to six answers, romance step, actions left | Not in spec 7. In-world interaction; keep native, link from X People. |
| Family tree | R/client/WindowFamilyTree.java:28 | "family_tree" button (R/client/WindowCitizenRelations.java:81), `/colonyrelations family <citizen>` (R/command/RelationsCommands.java:116), Social page | Parents, spouse, siblings and children; navigation history | X People (family trees) |
| Relationship event decision window | R/client/WindowRelationEvent.java:29 | Chat alert link `/colonyrelations event <uid> <colony> <dim>` (R/events/EventService.java:240-246), `/colonyrelations event <id>` (R/command/RelationsCommands.java:87-92); server sends `EventOpenPayload` (R/events/EventService.java:400-401) | Title, people, situation, time left and default, 2 to 5 choices with hints | 4.2 decision cards (spec 7) |
| Chat alerts and reminders | R/events/EventService.java:255-270 (alert), 457-493 (defaulted), login reminder R/ColonyRelations.java:80-93; life announcements (`announceLifeEvents`, R/config/RelationsConfig.java:112-113); Steward morning reports (`stewardReports`, :132) | Server | Decisions, outcomes, courtships, weddings | 4.1 alerts, XI Chronicle, Today "Where you left off" |
| Action-bar messages | R/core/romance/Dates.java:401; R/client/ClientKeys.java:72 | Server and client | Date ended, no target | Unchanged |

### 4.4 colonyfreight screens (all hut-window tabs, no keys, HUD or toasts)

| Screen | Class | How it opens | Shows | Spec 09 target |
|---|---|---|---|---|
| Dispatch tab of the Warehouse window | F/ui/WindowDispatch.java:29; module F/ui/DispatchModules.java:26-46 (added to `ModBuildings.wareHouse`) | Warehouse hut window | Status, Dispatcher, backlog, lead time, then eight pages: board, couriers, dispatcher, stock, KPIs, rules, zones, map (F/ui/WindowDispatch.java:70-77) | Stays a hut window; summary and KPIs go to IX Logistics. Spec 7 says "Dispatch Office hut window", but in code the tab lives in the Warehouse window. |
| KPI page | Page `page_kpis` in WindowDispatch | Dispatch tab | Lead time, on-time rate, utilization, stockouts, 7-day trends | IX Logistics (spec 7: "KPI panel to Logistics chapter") |
| Network Map pane | F/ui/NetworkMapPane.java:14, page `page_map` | Dispatch tab | Districts, huts, Warehouse, Depots, Docks, busiest routes over 7 days | IX Logistics (spec 7: "Network map to Logistics chapter") |
| Depot tab | F/ui/WindowDepot.java:21 with F/ui/DepotModuleView.java:18; producer F/building/DepotModules.java:10-11 | Depot hut window | District, active Depot, lead time, rack use, forward-stock rows | Hut window stays; depot and stock alerts go to IX / 4.1 |
| Freight Dock tab | F/ui/WindowDock.java:20 with F/ui/DockModuleView.java:17; producer F/building/DockModules.java:10-11 | Freight Dock hut window | Rack use, put-away pickup, staged items, last arrivals | Hut window stays; summary in IX |
| Deliveries tab on every hut except the Warehouse | F/ui/WindowHutDeliveries.java:18 with F/ui/HutDeliveriesModuleView.java:13; F/ui/HutDeliveriesModules.java:28 | Any hut window | That hut's delivery lines | Hut window stays; cross-link from IX |
| Command reports | `/colonyfreight status`, `board`, `kpi`, `stock`, `ledger`, `count` (F/command/FreightCommands.java:66-110) | Chat | Text reports | IX Logistics |

### 4.5 colonyminds screens

| Screen | Class | How it opens | Shows | Spec 09 target |
|---|---|---|---|---|
| Mind tab of the citizen window | M/client/WindowCitizenMind.java:26; bookmark M/client/MindTab.java:31; installed at M/client/ClientEvents.java:32 | Citizen window bookmark | Traits, needs, recent decisions with reasons and scores, who it knows, recent lines, pending requests with Approve and Deny (M/client/WindowCitizenMind.java:47-50) | Stays in the citizen window; decision explanations mirrored in X People (spec 7: "Decision explanations, hazard reports to the People chapter") |
| Speech bubbles (world-space render) | M/client/SpeechBubbles.java; `RenderLivingEvent.Post` at M/client/ClientEvents.java:62 | `SpeechBubblePayload` | Short lines above citizens | In-world; unchanged |
| Hazard reports and advice (MineColonies interactions or chat) | M/pathing/HazardReporter.java:50,58; M/autonomy/ApprovalService.java:40-42; text events in chat at M/textevent/TextDisplay.java:50-57 | Server | Hazard warnings, upgrade advice, citizen lines | Hazard alerts (4.1) and X People |
| Commands | `/colonyminds autonomy`, `requests`, `approve`, `deny` (M/command/ColonyMindsCommands.java:41-51) | Chat | Autonomy level, request list | X People; per-colony settings in Index and Settings |

---

## 5. Suggested conversions (code side; the decisions remain Scott's)

| Finding | Suggested fix per the spec's "How to convert" table |
|---|---|
| F1 multi-human factions | Single-owner model: hide or remove the invite, accept, leave and stay commands, the Members tab and `syncColonyRanks` for other players. Put `playerVsPlayer` (already off) behind a disabled `multiplayer` flag. Simplify Sovereign/Lord checks to "the owner". Keep `LEFT` only behind the flag. |
| F2 owner-online gating | Nations events: drop the `online(...)` condition (always true in SP) and reword the config comment. Delegation: drop `ownerOnline`, keep or redefine Regent in in-game terms (for example "away from the capital"), and reword `colonynations.gov.delegation.no_regent`. Relations: remove `ignoreWhenOffline` or re-express it as "away from the colony". Keep the login reminder as "Where you left off". |
| F3/F4 day counting | One decision for all mods. The spec default is to count elapsed total ticks, so a skipped night does not count. If adopted, Nations moves from `dayTime / 24000` to `gameTime / 24000` (forward-only logic stays), and Relations' colony clock reads `gameTime / 1000` for elapsed hours but `dayTime` for time of day. Freight's cycle count moves off `colony.getDay()`. Handle multi-day jumps explicitly (run `onNewDay` per day or document a single step). Test pause, sleep, `/time add`, `/time set` and `doDaylightCycle false`. |
| F5 screens do not pause | The Ledger's "pause-while-open" toggle needs `pause="true"` (or an `isPauseScreen` override) on its window. Decide whether hut tabs and Town Hall pages should follow. |
| F6 in-memory timers | Save war capture progress, date sessions and talk sessions, or document that they reset on reload. |
| F7 config | Expose the SERVER options in the Ledger's World Settings. Decide whether to keep them in `-server.toml` (instance-wide unless the world has a `serverconfig` override) or move them into world SavedData. The CLIENT territory options belong in the Ledger's display options. |
| F8 capital packs in `<game>/blueprints/` | Keep (they are a Structurize cache, and Structurize reads from there), but record it as an exception. Or regenerate per world. Needs a decision. |
| F9 budgets | Restate budgets for a mid-range PC running client and server together. Split Freight's per-colony scan across ticks (its own risk R4). Spread Nations' new day over several ticks, as Balance of Power already does. Re-measure on Scott's PC with spark. |
| F10 toast cooldown | Count client ticks or game ticks instead of `currentTimeMillis`. |
| F13 per-viewer UI | Single-owner checks; per-UUID data can stay keyed to the one player. |

## 6. UNVERIFIED and open items

- Vanilla, not checked in source:
  - Sleeping and `/time add` or `/time set` change `dayTime` but not `gameTime`.
  - `doDaylightCycle false` freezes `dayTime`.
  - The integrated server pauses when a pause screen is open in SP without LAN.
- BlockUI: the local checkout is tag `v1.21.1-1.0.212-snapshot`; whether it matches the pack's CurseForge file 7541336 is unknown.
- NeoForge and FML facts in section 2 (items 3 and 5) come from local commit `371c514c8` (21.1.238) and FML 4.0.43. The instance runs NeoForge 21.1.268.
- Not audited: `colonytrade` (not on `main`), and resource JSON or datapack content beyond the layout files listed.

## 7. Checked after this audit (Phase 0 ground truth)

- Sleep and `/time` change only the day time; game time is untouched (ground-truth section 7, from NeoForge's
  `ServerLevel.java.patch` and the Minecraft Wiki). So F3's readings above hold: Nations counts a slept night as a
  day, Freight's KPIs and Minds do not.
- A screen pauses single player only when its `isPauseScreen()` is true and the world is not open to LAN
  (ground-truth section 6, `Minecraft.java.patch`). Whether the paused integrated server still answers packets is
  still `UNVERIFIED` (risk R-L3).
- SERVER configs are shared by every world unless a world has its own `serverconfig` copy (ground-truth section 8);
  F7 stands.
