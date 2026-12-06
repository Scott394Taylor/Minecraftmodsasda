# 11 Phase 2: hybrid hand-off, removal, relocation

Roadmap row 2 ([08-roadmap.md](08-roadmap.md)). Exit criteria: *a settlement grows while unvisited and the colony shows
it on the next visit; removal leaves no broken colony.* Researched against MineColonies 1.1.1420 and Structurize 1.0.840
(the same versions as [00-ground-truth.md](00-ground-truth.md)).

## 1. What a player sees

| Situation | Before (0.1.0-phase1) | Now (0.2.0-phase2) |
|---|---|---|
| A real AI town grew while nobody was near (new building, higher level in its record) | Only the record changed; the colony stayed as founded | When a player comes near, the town builds it: upgrades are pasted over the old level, new buildings go on free flat ground inside the town's claim |
| A town's record had buildings that did not fit at founding | Never placed | Placed on a later visit, once the claim has room |
| A town shrank while nobody was near (famine, emigration) | Real colony kept every citizen | Jobless adult citizens move out, at most `newCitizensPerRun` per update, down to max(abstract population, MineColonies' `initialCitizenAmount`) |
| A real town grew in real form (births) and the player leaves | Record took the real population, even if smaller | Record keeps the larger of the two |
| The simulation abandons a town that has a colony | Record became a ruin; colony kept ticking with its citizens | `removal.onRemoval` is applied (section 4) |
| A planned site is blocked (terrain, water, structure, nearby colony) | Retried every day on the same 144-block search | After 2 failed days the search continues 144 to 288 blocks out (section 5) |
| Residences, warehouses, workplaces of an AI town | Beds, racks and workstations were not registered with their buildings (section 6) | Registered at founding and for every new building; towns founded by 0.1.0-phase1 are repaired once on their next visit |

## 2. Building what the town grew (Construction)

`settlement/Construction.java`, run from the service tick for awake towns (a real AI town whose colony MineColonies
ticks, i.e. a player is near).

1. **Steps.** `HandOff.plan(record, real colony)` lists a PLACE for every record without a matching real building
   (same type and offset from the Town Hall) and an UPGRADE where the record's level is higher.
   `HandOff.ordered` sorts them: Town Hall upgrade, other upgrades, Town Hall placement, other placements, then by
   record index. A higher Town Hall and every upgrade claim more chunks (`onUpgradeComplete` ->
   `ChunkDataHelper.claimBuildingChunks`), so new buildings that did not fit before may fit after the upgrades.
2. **Batches.** At most `buildStepsPerBatch` (default 4) steps per batch, one batch at a time on the whole server,
   checked every 100 ticks. A town where nothing could be done is skipped for 6000 ticks (5 minutes); a town waking
   with pending steps clears that wait.
3. **Upgrade.** The next blueprint is the building's own path with the level number replaced
   (`fundamentals/townhall1.blueprint` -> `townhall2.blueprint`, `HandOff.upgradedPath`) in the building's own pack;
   if that pack or file is missing, the town's packs are searched by name (`townhall2`). It is pasted at the hut's
   position with the hut's rotation.
4. **New building.** `Layout.place` tries points on an 8-block grid around the Town Hall, nearest first, up to 160
   blocks. A point is taken when the footprint plus a 3-block margin overlaps no existing building
   (`IBuilding#getCorners`) and the world agrees: chunks loaded, the centre and four corners inside this colony's
   claim (`IColony#isCoordInColony`), ground water and roughness within `maxWater` / `maxRoughness`. If no point
   fits, the record stays unplaced and is tried on a later visit.
   *Worked example* (unit test `LayoutTest#workedExampleNextToTheTownHall`): Town Hall 21x21 centred on (0, 0) covers
   -10..10. A 9x9 house needs its centre at least 10 + 3 (margin) + 4 (half of 9) + 1 = 18 blocks out on one axis;
   the nearest grid point that far is 24 blocks out, so the house goes to (24, 0) or an equivalent point.
5. **Paste and settle.** Same calls as founding: `CreativeBuildingStructureHandler` (fancy placement) +
   `PlaceStructureOperation` queued in Structurize, then `setStructurePack`, `setBlueprintPath`, `setBuildingLevel`,
   `setRotationMirror` (new buildings), `onUpgradeComplete`, and block registration (section 6). The record gets the
   new level, `placed = true` and the real offset.

Stockpiles stay abstract (nothing is written into warehouses), as in Phase 1.

## 3. Population hand-off

- **Wake** (`AwakeTracker` -> `TownKeeper`): citizens move in toward min(abstract population, the colony's room for citizens), at most
  `newCitizensPerRun` per update (Phase 1+). New in Phase 2: if the colony has more citizens than
  max(abstract population, `initialCitizenAmount`), jobless adult citizens leave (entity discarded, data removed;
  never workers or children, never killed).
- **Sleep**: buildings are copied from the colony (real wins, unplaced records kept); population becomes
  max(abstract, real), so a colony that is still filling up does not shrink the town.

## 4. Removal

`settlement/Removal.java`, config `removal.onRemoval`, also `/colonynations dissolve <settlement> [ruins|remove]`
(op level 2).

| Mode | Colony | Record |
|---|---|---|
| `RUINS` (default) | Kept with its buildings and claim. Every citizen is removed (no deaths, no graves) and the Town Hall setting "move in" (`BuildingTownHall.MOVE_IN`) is switched off, so MineColonies does not refill its first `initialCitizenAmount` citizens (`CitizenManager`, line 589) | `RUIN`, never simulated or awake again |
| `REMOVE` | Deleted through `IColonyManager#deleteColonyByDimension(id, false, dim)`: blocks stay as plain blocks | `RUIN`, `colonyId = -1` |

Applied when the simulation abandons a town that has a colony (population below 2) and by the command.

## 5. Relocation of blocked sites

A planned site is checked on loaded chunks only (Phase 1). Each failed attempt (`terrain`, `water`, `structure`,
`colony`) counts in `Settlement.blockedCount`. From `Materializer.FAR_AFTER` = 2 failures on, the candidate list adds
a 32-block grid from 144 to 288 blocks out, nearest first; the count resets when founding starts. Because only
loaded chunks are checked, a far candidate is found where the player actually is.

## 6. Block registration (bug found while testing Phase 2)

`CreativeBuildingStructureHandler` registers each pasted block with its building (`triggerSuccess` ->
`IBuilding#registerBlockPosition`), but it looks the building up only once, when the handler is created
(`setupBuilding`). For a new building the hut block does not exist yet at that moment, so nothing was registered:
residents had no registered beds (`BedHandlingModule`) and racks were not the building's storage. Colony Freight's
test harness hit the same thing. `BlockRegistration` now makes the same `registerBlockPosition` call for every bed and
block entity in the pasted volume after settling. Upgrades are not affected (the building exists when the handler is
made). Towns founded by 0.1.0-phase1 are repaired once on their next visit (`Settlement.blocksRegistered`, scanned
over each building's corners). MineColonies keeps these as sets, so a second registration changes nothing.

## 7. In-game test (GameTest)

`src/gametest/java/.../NationsGameTests#handOffLifecycle`, run by the CI job "In-game tests" on a NeoForge GameTest
server with MineColonies 1.1.1420, Structurize, BlockUI and Domum Ornamentum (the gametest source set never ships).

| Step | What happens | Pass when |
|---|---|---|
| Found | Hamlet planned at (3000, 3000), founded with `Materializer#forceStart` | REAL, colony with a Town Hall, every record placed, every residence has a registered bed |
| Grow while away | Colony INACTIVE (nobody near); the record gains Town Hall level 2 and a residence | `HandOff.plan` lists the steps |
| Visit | A packet-dropping test player becomes the colony's important player, so MineColonies makes it ACTIVE | Within 30000 ticks: real Town Hall level 2, one more residence, nothing left to plan, citizens > 0, beds registered |
| Ruins | `Removal.dissolve(RUINS)` | 0 citizens for 2400 ticks while ACTIVE, "move in" off, colony kept, record RUIN |
| Relocation | Hamlet planned 300 blocks east, so every centre of its near search (up to 144 blocks) is closer than `minColonyDistance` 500 to the first colony; its centre and land about 256 blocks further east are loaded | First attempt does not found; with `blockedCount = FAR_AFTER` it founds at least 144 blocks east |
| Remove | `Removal.dissolve(REMOVE)` on the second town | Colony gone from MineColonies, record RUIN with `colonyId = -1` |

Log lines starting with `[colonynations-test]` give each step's numbers; the CI job prints them.

Not covered by the GameTest (unit tests or a manual check instead): the abstract simulation actually producing growth
(BuildPlanner and WorldSim unit tests), citizens moving out (TownKeeper logic, needs a shrunken town), and the
blocked-count increments from real terrain (needs a large loaded area).

## 8. Config and commands added

| Key | Default | Meaning |
|---|---|---|
| `town_life.applyGrowth` | true | Build what a town grew while nobody was near |
| `town_life.buildStepsPerBatch` | 4 (1-16) | Buildings placed or upgraded per batch |
| `removal.onRemoval` | RUINS | (existed) What happens to the colony of an abandoned town |

`/colonynations dissolve <settlement> [ruins|remove]` and a `construction:` line in `/colonynations status`.

## 9. Known limits

- New buildings are placed only inside the colony's current claim; a crowded town waits for an upgrade that claims
  more land.
- Upgrades keep the building's footprint from its pack; a pack whose higher level is larger may overlap a neighbour
  by a few blocks (MineColonies' own builder has the same behaviour).
- Pastes are instant (creative paste over ticks), not built by the town's builder.
