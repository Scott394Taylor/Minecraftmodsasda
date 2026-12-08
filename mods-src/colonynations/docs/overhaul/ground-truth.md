# Settlement and Diplomacy Overhaul (spec 10): Phase 0 ground truth

2026-12-08. Spec 10's "PHASE 0 - GROUND TRUTH" asks nine questions (items 1 to 9 below, in the spec's order). Each
answer was read in source; anything not read is marked `UNVERIFIED`. Section 10 lists words the code already uses,
section 11 is spec 10's answer to the Single-Player Audit (spec 09), section 12 the unknowns that need an in-game test.

Citation prefixes:
- `MC:` MineColonies 1.1.1420, tag `v1.21.1-1.1.1420` (commit `eb1f788e`), `src/main/java/com/minecolonies/` + `api/`,
  `core/` or `apiimp/`.
- `CN:` Colony Nations `mods-src/colonynations/src/main/java/com/aexm/colonynations/`, read on `main` at `8f66bd6`
  (0.104.0-border).
- `D:` `mods-src/colonynations/docs/`.
- `LGT` the Realm Ledger's ground truth (`D:ledger/ground-truth.md`, merged in PR #129), whose sections 6 to 8 answer
  pause, sleep, `/time` and config storage for the whole project; this report reuses them instead of repeating the
  reading.

The full working notes (every line read) are in the project files under `notes/overhaul/` (`mc-ground-truth.md`,
`cn-code-survey.md`).

---

## 1. Region generation without loading chunks

- Colony Nations already estimates terrain without loading chunks: `core/TerrainWorker` (Territory 5.1) calls only
  `ChunkGenerator#getBaseHeight(x, z, WORLD_SURFACE_WG | OCEAN_FLOOR_WG, ...)` and `TerrainProbe.biomeTags`
  (`BiomeSource#getNoiseBiome(..., randomState.sampler())`) (`CN:core/TerrainWorker.java:88-126`,
  `CN:worldgen/TerrainProbe.java:42-44`). The server-thread fallback `TerritoryService.estimate` does the same
  (`CN:core/TerritoryService.java:480-494`) and never loads a chunk (`:457-494`).
- 03's terrain rules classify a chunk by biome tag or water depth (`CN:territory/TerrainRules.java:125`) and give its
  cost (`:174`): ridges, rivers and coasts already cost more (barrier test 3.0, `CN:territory/Influence.java:29-32`).
  Region boundaries can follow them.
- Cost: about 5.9 ms per estimate on the vanilla noise generator (`D:territory/design.md` 11.4 and 11.7). A 48 x 48-chunk
  site cell estimated per 2 x 2-chunk parcel is 576 estimates, about 3.4 s of worker time (design 1.1).
- **Answer:** yes, with the existing pattern. Region generation estimates per parcel on a worker thread.

## 2. Persistent region and province data, lazy and stable

- 03's `TerrainCache.put` lets "a real sample always replace an estimate" (`CN:territory/TerrainCache.java:42-46`), and
  `TerritoryService` refines estimates as chunks load (`CN:core/TerritoryService.java:107, 290-330`). Boundaries built
  from that cache would depend on what the player happened to load: not stable across sessions.
- 03's saved data is gzip binary per dimension with a version (`CN:territory/TerritoryCodec.java:17-19`), and a version
  or terrain-signature mismatch recomputes from scratch (`:76`). Regions must never be recomputed that way, since a
  settlement's region would change under it.
- **Answer:** yes, if (a) generation reads its own estimate-only parcel cache, never 03's mixed cache; (b) each parcel's
  answer depends only on estimates in fixed windows (the 5 x 5 site cells around it), so exploration order does not
  matter; (c) generated regions are saved and never regenerated, even when data or config changes (design 1.1, 14.1;
  D-V2). A pack update that changes world generation then changes only regions generated after it.

## 3. A building cap per settlement tier, reusing 05's approach

- MineColonies has no per-colony hut limit and its own event bus cannot cancel (`MC:api/eventbus/EventBus.java:15,21`).
  `AbstractBlockHut#canPlaceAt` can only be overridden on an addon's own hut blocks (`MC:api/blocks/AbstractBlockHut.java:382`).
- Every player placement path checks `Action.PLACE_HUTS` before a block changes: build tool
  (`MC:core/placementhandlers/main/SurvivalHandler.java:145`, block set at `:164-165`), hand placement
  (`MC:core/event/EventHandler.java:534-545, 582, 630`), creative paste unless `blueprintbuildmode`
  (`MC:api/blocks/AbstractBlockHut.java:232, 306-339`). Huts inside a pasted or builder-placed blueprint register
  through `setPlacedBy` without a check (`MC:core/placementhandlers/HutPlacementHandler.java:103`).
- `IPermissions#setPermission(Rank, Action, boolean)` (`MC:api/colony/permissions/IPermissions.java:173`) saves the change
  (`MC:core/colony/permissions/Permissions.java:271-288`). The Owner keeps `EDIT_PERMISSIONS` and may switch
  `PLACE_HUTS` back on for his own rank (`:256-260, 314-321`); an op in creative mode bypasses every check (`:699-702`).
- 05 enforces 3 huts this way today: `PLACE_HUTS` off for every rank at the cap (`CN:outpost/HutCap.java:96-122`,
  `CN:core/OutpostColonies.java:627-682`), re-applied on every building change and each minute (`:219-226`), and a hut
  that still gets in is taken down one tick after `BuildingAddedModEvent` with a fresh hut item returned (`:159-170,
  755-831`). Counting skips child buildings, the Town Hall and the post box or stash
  (`CN:core/OutpostColonies.java:611-619`, `CN:outpost/Outposts.java:53-55, 171`).
- A hut picked up and placed again arrives at its old level without a work order
  (`MC:core/placementhandlers/main/SurvivalHandler.java:195-211`), so level caps need a check after
  `BuildingAddedModEvent` as well as 05's work-order sweep (`CN:core/OutpostColonies.java:464-494`).
- Simulated AI towns are capped by Colony Nations' own `BuildPlanner.buildingCap` (`CN:sim/BuildPlanner.java:110-113`).
- **Answer:** 05's method covers a 15-hut cap for any real colony. For Scott's own colonies the one-tick undo is the real
  guard, since he can switch the permission back. Design 3.1.

## 4. MineColonies food, happiness and guard data for Public Order

- Happiness: `IColony#getOverallHappiness()` (`MC:api/colony/IColony.java:205`) = mean of the citizens' happiness, 5.5
  with no citizens (`MC:core/colony/Colony.java:1460-1473`). Per citizen it is a weighted mean of the factors that are
  not exactly 1.0, times 10, capped at 10 (`MC:core/entity/citizen/citizenhandlers/CitizenHappinessHandler.java:139-158`).
  Source reading: when every factor is exactly 1.0 that is 0/0 = NaN, so every read is guarded (`UNVERIFIED` in game).
- Food: no colony-level food store exists. Per citizen `ICitizen#getSaturation()` (`MC:api/colony/ICitizen.java:36`), scale
  0 to 60 (`MC:api/colony/ICitizenData.java:30`), average 10 and low 6 (`MC:api/util/constant/CitizenConstants.java:46,
  51`). Saturation drops only while the colony is active (`MC:core/colony/CitizenData.java:1177-1184`).
- Colony state: ACTIVE only with a player in its claim, else UNLOADED or INACTIVE (`MC:core/colony/Colony.java:425-447`);
  a FakePlayer owner never counts (`MC:core/colony/managers/ColonyPackageManager.java:264-270, 291-302`). So an AI
  faction's colony with nobody near is INACTIVE and its saturation frozen. For AI towns, food comes from Colony Nations'
  own stock (`Settlement.stock(Resource.FOOD)`, as `CN:core/TownKeeper.java:52-53, 156-185` already uses).
- Guards: `ICitizenData#getJob()` and `IJob#isGuard()` (`MC:api/colony/jobs/IJob.java:290`, true in
  `MC:core/colony/jobs/AbstractJobGuard.java:53-56`); guard buildings implement `IGuardBuilding`
  (`MC:api/colony/buildings/IGuardBuilding.java:10`). Colony Nations already counts guards
  (`CN:core/PowerService.java:548-553`, `CN:core/WarService.java:462-468`).
- **Answer:** readable through the public API; design 5.1 uses them with the NaN guard and Colony Nations' own stock for
  inactive AI colonies.

## 5. Changing a settlement's owner (capture)

- `IPermissions#setOwner(Player)` (`MC:api/colony/permissions/IPermissions.java:115`) removes the old owner from the
  player list, sets the new one as Owner and marks the colony dirty (`MC:core/colony/permissions/Permissions.java:498-511`);
  it reads only name and UUID, so a FakePlayer works. Claims are stored by colony id
  (`MC:api/colony/claim/IChunkClaimData.java:51`); buildings, citizens, research and work orders stay with the colony.
- Colony Nations does this today only for outposts: `OutpostFates.handOver` (`CN:core/OutpostFates.java:74-106`), with a
  GameTest that passed in CI. `cede_settlement` refuses real non-outpost colonies (`CN:war/Cession.java:194-200`, R-C42).
- Capturing Scott's own colony would leave him with no rank in it, and hut items carrying that colony id would be refused
  elsewhere (`MC:core/placementhandlers/main/SurvivalHandler.java:155-160`).
- **Answer:** AI colonies can change owner with `handOver`'s pattern. Scott's colonies are not captured by default
  (design 11.1, `playerColoniesCanBeCaptured` false, Q-V4).

## 6. Removing a colony or leaving ruins (raze) with every item and citizen accounted for

- `IColonyManager#deleteColonyByDimension(id, canDestroy, dimension)` (`MC:api/colony/IColonyManager.java:68`) loads or
  generates 17 x 17 chunks on the server thread to release its claim (`MC:core/colony/ColonyManager.java:179`,
  `MC:core/util/ChunkDataHelper.java:82-86, 281-283`), kills loaded citizens (`ColonyManager.java:181-185`), deletes
  unloaded citizens with their inventories (`:230`), and removing hut blocks drops hut inventories
  (`MC:api/blocks/AbstractColonyBlock.java:148-155`). `canDestroy = true` also spills racks.
- Colony Nations' Removal has a RUINS mode that keeps the colony, buildings, containers and claims and removes the
  citizens (`CN:settlement/Removal.java:36-84`), but carried items are lost. Outposts' `OutpostFates.leave` first moves
  every citizen, inventory included, to another colony (`CN:core/OutpostFates.java:132-169`,
  `CN:core/OutpostColonies.java:537-597`), then RUINS, with a GameTest that loses no item.
- **Answer:** raze = move the people out (refugees) with `leave`'s method, then RUINS. Never `deleteColony`, never
  REMOVE. The ruin keeps its MineColonies claims, so spec 10 stops counting it as the region's settlement (design 12,
  D-V14).

## 7. MineColonies raid hooks for siege pressure

- `IColony#getRaiderManager()` (`MC:api/colony/IColony.java:235`): `raiderEvent(RaidSettings)` (`:74` of
  `IRaiderManager`), `setRaidNextNight`, `isRaided`, `canRaid`, `setCanHaveRaiderEvents` (`:39-136`). There is no raid
  event on MineColonies' bus; Colony Nations polls `isRaided()` (`CN:core/WarService.java:325-350`).
- Without `forcedSpawn`, `canRaid()` needs an important colony player online (`MC:core/colony/events/raid/RaidManager.java:257-266,
  798-804`); a FakePlayer never is one. Raids tick only while the colony is ACTIVE (`MC:core/colony/Colony.java:414-416,
  490-497, 637-643`).
- Defaults let raiders break blocks and doors (`MC:api/configuration/ServerConfiguration.java:180, 184`); Colony Nations
  refuses its own raids in that case unless `raidsMayBreakBlocks` (`CN:core/WarService.java:199-250`).
- **Answer:** sieges of AI settlements stay abstract (a timer in Colony Nations' rules). A forced MineColonies raid is only
  a visible assault while the player is there. Against Scott's colonies, Colony Nations' existing `launchRaid` with block
  damage off (design 11.1).

## 8. Time counters: sleep and `/time`

From LGT sections 6 and 7 (read in NeoForge's patches for 1.21.1):
- Sleeping sets only the day time, to the next multiple of 24,000; game time (total ticks) advances only in the server's
  own tick. `/time set` and `/time add` change the day time only; `/time set day` can move the day number backwards.
- A paused single-player game stops ticking (a pausing screen in a world not opened to LAN), so both counters stop.
- Colony Nations counts days from day time: `state.day = getDayTime() / 24000`, forward only, and a jump of k days runs
  the new-day work once (`CN:persist/WorldState.java:29-31`, `CN:core/NationsService.java:369-389`). MineColonies'
  `IColony#getDay()` advances only while the colony is ACTIVE (`MC:core/colony/Colony.java:414, 637-654`), so it is not
  usable for daily systems.
- **Answer:** spec 10's timers count game time, which pausing freezes and sleeping and `/time` do not move (design 13.1,
  D-V15). Whether a slept night counts project-wide is the Ledger's question Q-L1 to Scott (Q-V5 here).

Where world settings live (LGT section 8): NeoForge 21.1 reads SERVER configs from the instance's `config/` folder for
every world, unless the world has its own `serverconfig/` copy. So today every world shares one
`colonynations-server.toml`. The Ledger plans per-world copies when a setting is edited in game (D-L6).

## 9. Worker-thread safety

- Colony Nations calls no MineColonies API off the server thread. Its two worker threads (`core/TerrainWorker`,
  `core/SiteScreenWorker`) call only the generator's `getBaseHeight` and the biome source's `getNoiseBiome`, with the
  level's own `RandomState`, for unloaded chunks only (a loaded chunk is read on the server thread,
  `CN:core/TerritoryService.java:365-370`). Results return through a `ConcurrentLinkedQueue` drained on the server
  thread; the worker writes nothing shared; after 8 (terrain) or 4 (sites) errors it turns itself off for the session.
- Vanilla calls these from its own world-generation threads; that they are thread-safe in every pack's generator is
  `UNVERIFIED` from source (R-T25). Territory's GameTest found 400 of 400 worker estimates equal to the server thread's
  (`D:territory/roadmap.md:14`).
- Not safe off-thread: `IColonyManager#getClaimData` (a plain `HashMap` with `computeIfAbsent`,
  `MC:core/colony/ColonyManager.java:99, 926-929`) and anything that reads chunks, colonies or citizens.
- **Answer:** region generation copies what it needs on the server thread, hands only generator calls to its worker, and
  falls back to the server thread at a slower budget if the worker fails (design 13.3; R-V6).

---

## 10. Words the code already uses

| Word | Today in Colony Nations | In spec 10's docs and code |
|---|---|---|
| region | `territory/Grid`'s 32 x 32-chunk storage blocks (`REGION`, `regionKey`, `CN:territory/Grid.java:13-17`); SitePlanner's 1,500-block planning squares (saved key `plannedRegions`) | spec 10's region. Docs call the others *storage blocks* and *planning squares*; saved keys keep their names (Rule 6). |
| grievance | `war/Grievance`, a held casus belli | spec 10's decaying grievance score (design 8.4); the old record is a *casus belli claim*. |
| envoy | `diplomacy/Envoy`, a courier that carries proposals | `overhaul.diplomacy.EnvoyToken`, influence placed with a minor faction. |
| Ledger | `diplomacy/Ledger`, the Diplomatic Ledger event log | the Realm Ledger (spec 09) is the book UI. Unrelated. |
| tier | `settlement/SettlementTier` (Hamlet, Village, Town, City), by size | `siteTier` (faction capital, province capital, minor, outpost), by site (design 3.1, D-V6). Both stay. |
| decree | 01's policy "decreed" by a leader with Authority 60 or more (`CN:government/Policies.java:18`) | always "Provincial Decree" in full. |
| governor | 01's Pharaonic institution `nome_governors` (`CN:government/Institutions.java:50, 78`) | spec 10's province governor (design 6). The institution stays a 01 effect. |
| crisis | 01's succession crisis (Stability below 25, `CN:government/Successions.java:38-44`) | always "Coalition Crisis". |

No code uses province, Allegiance, Public Order, Reliability, agenda or suzerain yet.

## 11. Single-Player Audit answers for spec 10 (spec 09's checklist)

The Realm Ledger's audit (`D:ledger/single-player-audit.md`) left spec 10 for this thread. Same questions and letters
(Y the problem is there, P partly, N no):

| # | Question | Spec 10 | Where it is handled |
|---|---|---|---|
| 1 | Needs more than one human | N | Spec "Target environment"; design 0: one human faction. |
| 2 | Assumes the world runs while the player is away or offline | N | Spec: no offline catch-up; design 13.1. |
| 3 | Real-world timer | N | Every timer in game time (design 13.1, 13.2). |
| 4 | Online service | N | None. |
| 5 | Budget for a dedicated server | N | Spec gives integrated-server budgets: 1.5 ms average, 5 ms worst (design 13.3). |
| 6 | Setting for a server administrator | P | "Server config" means world settings (Rule 8); the file is shared by every world until the Ledger's per-world copy (LGT 8, D-L6). |
| 7 | Data outside the world save | P | All state saves with the world (design 14.1); only the settings file sits in the instance's `config/` (as 6). |
| 8 | Breaks on pause, sleep or `/time` | P | Spec 10's own timers count game time (D-V15); Colony Nations' existing daily systems count day time until Q-L1 is settled, so the two clocks differ after a slept night (R-V14). |
| 9 | Client code in common code | N | Client classes only under `client/` through the client entry point (design 0). |
| 10 | UI for several viewers or per-player permissions | N | Pages filter by the player's own faction's visibility only (design 14.2, 16). |

Change requests to other modules from spec 10: none beyond those already raised (SP-3 day counting waits for Q-L1).

## 12. Unknowns that need an in-game test

1. Region generation off-thread on the real pack's generator (Terralith and others): speed, and whether results match the
   server thread (R-T23, R-T25, R-V3, R-V6).
2. Scott switching `PLACE_HUTS` back on in a capped colony: the one-tick undo removes the extra hut and returns it.
3. A picked-up hut re-placed at its old level in a capped tier.
4. `getHappiness` NaN when every factor is exactly 1.0.
5. `setOwner` on a loaded AI colony: whether client windows, map borders and the colony list refresh at once.
6. `ISchematicProvider#setBuildingLevel` lowering a level (Loot): claims, worker slots, the blueprint shown.
7. A forced raid on an AI colony with the player inside: spawn, progress, and what happens when he leaves.
8. The pause: that spec 10's timers stop while the Ledger or the pause menu is open (R-V12).
