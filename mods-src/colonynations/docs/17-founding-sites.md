# 17. Founding sites: no borders without a town (0.100.0-sites)

Scott, 2026-12-08: "I would go to the location of a settlement that has its borders but there are no buildings
there." He asked whether generating factions like world structures would work better, and chose (decision card,
2026-12-08 04:04 UTC) "Fix it plus a ground-levelling structure": this part fixes founding; a later part adds a
world-gen piece that only flattens future town sites in chunks not yet generated.

## 17.1 What happened

Evidence: Scott's Arcanus Ex Machina logs of 2026-12-05 to 2026-12-07 (`logs/*.log.gz` of the instance, read
2026-12-08). Every line Colony Nations logs when founding refuses a site:

| Settlement | Refusals | Founded? |
|---|---|---|
| Wickstead (-1114, 4109) | water, 3 times over two days | no |
| Marlmere (-2344, 3907) | terrain | no |
| Hollowdale (206, -1300) | water | no |
| Yunhe (1721, -2037) | terrain once, then founded 93 s later | yes, 9 of 12 buildings |

Six towns were founded in the same logs (Iskholm and Ulfholm 11 of 11 buildings; Glenton 1 of 18 at first, the rest
built later as its claim grew, which is the designed hand-off, docs/11).

Why a refused town still has borders: settlements are planned abstractly (`worldgen/SiteWatcher`), and the
territory counts abstract settlements on purpose ("they exist politically before their blocks do",
`territory/TerritoryInputs`). The real colony only appears when a player is within `foundRadius` (176) blocks and
`Materializer.chooseCentre` accepts the ground (water at most 15%, height spread at most 3.5 blocks, no surface
structure). Before this part a refused town was tried again only a day later, and its planned spot never moved, so a
town planned on a lake or a hillside could keep its borders and never get a building.

## 17.2 Why not world-gen structures alone

- A MineColonies hut joins a colony only when it is placed as a block (`AbstractColonyBlock#setPlacedBy` registers the
  building, seen in Scott's log at `AbstractColonyBlock.java:274`); world generation writes blocks without that call,
  on worker threads, and `IColonyManager#createColony` needs the server level and a player. Founding would still be
  needed to turn generated buildings into a colony.
- Structures only appear in chunks generated after the mod is installed.
- The pack multithreads world generation (C2ME), so new world-gen code carries more risk there.
- What structures do well is shape the ground (`terrain_adaptation`: beard_thin, beard_box, bury, encapsulate;
  `StructureTerrainAdaptation` in 1.21.1). Part 2 uses only that.

## 17.3 What changed

1. **Screen at planning** (`worldgen/SiteScreen`, pure; `core/SiteScreenWorker`, one background daemon thread
   "Colony Nations sites"). Before the explored check, the land around a site is judged from the generator's planned
   heights (`ChunkGenerator#getBaseHeight` with `WORLD_SURFACE_WG` and `OCEAN_FLOOR_WG`; no chunk is loaded or
   generated): samples on a 24-block grid over a 96-block square, wet where the surface is above the ocean floor,
   roughness = standard deviation of the surface. The planned spot is tried first, then candidates on a 48-block grid
   out to `screenShift` (240) blocks, nearest first, sharing samples, at most 400 samples per search (about 6 ms each
   on the vanilla generator, territory design 11.4). A candidate must keep `minSettlementDistance` from other
   settlements, `minColonyDistance` from colonies and `minSpawnDistance` from spawn. With a passing spot the site moves
   there; with none the region is left empty ("water" or "terrain" in `rejectedRegions`). At most 8 regions wait for the
   thread at once; a search not answered within 6,000 ticks is dropped and the region is tried on a later scan. If the
   thread fails 4 times it turns itself off and planning goes on without a screen, as before.
2. **Move a refused town** (`SiteWatcher#rescreen`). When founding refuses a planned AI settlement for water or
   terrain, the generator is asked for the nearest land that fits within `relocateShift` (320) blocks; the settlement
   moves there (`x`, `z`, `y`) unless the spot lies in a region that already has its settlement (spec 10, `SiteWatcher#regionSettled`, while `overhaul.regions` is on) or is outside its faction's expansion border
   (`territory/ExpansionBorder.allows(..., Kind.SETTLEMENT, s.id)`, measured from its other holdings; checked on the
   server thread when the answer arrives, so a refused move leaves the town where it is), its refusal is cleared, and its borders follow at the next territory evaluation (the
   territory's input signature includes each source's chunk). At most twice per settlement
   (`Settlement.rescreens`); not for outposts (they keep their own site rules, outposts design 3.1) or player
   settlements.
3. **Level and blend the ground** (`Materializer`, pure `settlement/GroundBlend`, config `levelGround`, default on,
   and `blendApron`, default 8). Founding now accepts ground up to `levelledRoughness` (7.0) instead of `maxRoughness`
   (3.5). Scott, 2026-12-08: "I want the terrain surrounding the settlements hut buildings to blend smoothly with the hut
   and ensure that things like liquid are properly contained outside of the structure." After the anchors are chosen
   (the existing dirt fill under each footprint, up to 8, is unchanged), each building gets a pad: its footprint plus
   a one-block walkway at the height of its ground layer. Around the walkway, out to `blendApron` blocks, every column's
   ground is cut or filled to a slope of at most one block up or down per block (`GroundBlend.target`: the natural top
   clamped to `pad +- distance`; where two buildings' aprons meet, a height that fits both slopes, else the nearer
   building's), so the land meets the building without a cliff or a pit. Cuts take natural blocks only (dirt, stone,
   sand, gravel, clay, terracotta, snow, plants, logs, leaves, three surface ores; never a block entity), at most 10
   deep, and trees and plants above the new ground within 10 blocks; a cut dirt face gets the column's grass (or podzol,
   mycelium, moss) back. Fills use the column's own stone or sand, else dirt, at most 8 high, topped with the column's
   own surface block. Liquids: water or lava standing above the new ground inside the worked area is drained (water
   plants too); where water or lava outside the worked area touches the space above the new ground, a bank block of the
   column's ground (stone for lava, dirt for sand) is placed instead, and a solid natural block there is left standing.
   A column whose top is not natural ground (paths, planks, any block entity) is left alone. The work runs in a new phase
   `LEVELLING`: 256 columns planned a tick, then 2,048 blocks changed a tick, solid blocks first and air after them, so
   water finds no opening while it runs. If founding then fails before the colony exists, every changed block still as
   levelling left it is put back. Later buildings (`Construction`) and farm fields are not levelled.
4. **Retry in a minute.** A site refused for terrain, water or a structure is tried again after 1,200 ticks
   (`Materializer.RETRY_TICKS`, `Settlement.blockedTick`) instead of after a day; other refusals (a colony nearby, no
   style pack, blueprints) still wait a day. After two refusals the far ring (144 to 288 blocks) is searched, as
   before (`FAR_AFTER`).

## 17.4 Config (section `spawning`)

| Key | Default | Meaning |
|---|---|---|
| `screenSites` | true | Judge planned sites from the generator; off = planning as before |
| `screenShift` | 240 | Farthest a planned site moves (blocks; 0 = only the planned spot) |
| `relocateShift` | 320 | Farthest a refused town moves (blocks; 0 = never) |
| `levelGround` | true | Cut and fill under buildings at founding |
| `levelledRoughness` | 7.0 | Ground spread accepted while `levelGround` is on |
| `blendApron` | 8 | Width of the sloped ground around each building's walkway (0 = walkway only) |
| `nearSpawnTown` | true | Plan one AI settlement due N/E/S/W of world spawn (17.6) |
| `nearSpawnMin` | 300 | Nearest that settlement may be to spawn (blocks) |
| `nearSpawnMax` | 1200 | Farthest that settlement may be from spawn (blocks) |
| `minSpawnDistance` | 300 (was 1000) | Nearest any planned settlement may be to spawn |

## 17.5 Readings and risks

- D-S1 (a reading): a town moved after a refusal does not repeat the explored check. It already exists politically
  (its borders are drawn), and the player standing near it is what triggers founding, so the check would refuse
  most moves. New sites at planning still get the explored check (Scott's 2026-12-05 decision).
- D-S2 (a game choice): levelling cuts only natural blocks, so modded stone or player blocks are left standing;
  ores other than coal, iron and copper are left too.
- R-S1: the generator's planned heights leave out everything placed after the noise stage (features, structures,
  other mods' blocks), so a screened site can still be refused on the real ground; founding checks the real ground as
  before, and the refusal then triggers a move (item 2).
- R-S2: generator calls off the server thread are `UNVERIFIED` from source, the same risk as the territory's
  terrain thread (R-T25; its GameTest compares thread answers with server-thread ones). Fallback: the thread turns itself off.
- R-S3: levelling changes the land around a new town (up to 10 blocks cut, 8 filled, out to 9 blocks past each
  footprint). Not seen in game yet. Where the ground differs by more than the slope allows at the apron's edge, a step
  remains there. A building next to a deep lake gets a drained, banked hollow on the lake side (site screening keeps
  such sites rare). Trees taller than 10 blocks above the new ground may keep floating logs.
- D-S5 (a reading): "blend smoothly" read as a one-in-one slope (one block per block, walkable without jumping more
  than one block) out to 8 blocks, and "liquid properly contained" as drain inside, bank at the edge. Both are game
  choices; `blendApron` changes the width.
- D-S3 (a reading): the near-spawn settlement's explored check reads only chunks that are loaded at that moment
  (`getChunkNow`), because loading chunks near spawn to read them would cost a tick spike. Unloaded chunks count as
  unexplored, so on an old world a town can be planned on land the player has visited but left.
- D-S4 (a reading): Scott asked "Have the factions to spawn between 300 - 1200 blocks of at least 1 cardinal
  direction". Read as: one AI settlement per world, due north, east, south or west of world spawn, 300 to 1,200
  blocks away. He did not pick from the three readings offered (one town near spawn, one near each player colony,
  all towns closer); this is the default, and the keys in 17.4 change it.

## 17.6 The near-spawn settlement

`SiteWatcher#nearSpawn` runs before regional planning, once per world, while a player is in the overworld. The four
directions are tried in an order taken from the world seed (`NearSpawn.order`, a rotation of N, E, S, W). In each,
the site screen starts half-way along the band (750 blocks with the defaults) and may move the spot anywhere in the
direction's cone: 300 to 1,200 blocks along it and at most half that sideways, so the town is clearly north of spawn
and not north-east (`NearSpawn.inCone`). Spacing from other settlements and colonies applies as for any site. The
first direction with land that fits gets the town; `WorldState.nearSpawnTown` keeps its id, or `none:<reason>` when no
direction had land that fits, so it is tried once per world. The log line "[colonynations] near spawn: planned ..."
names the town, its direction and its distance.

`minSpawnDistance` (the nearest any planned settlement may be to spawn) drops from 1,000 to 300 in the config, since
1,000 would forbid the band. Worlds that already have a config file keep their own value.

## 17.7 Tests

- `worldgen/SiteScreenTest` (8, pure): flat land passes in place; a lake moves the site to the nearest dry land;
  ocean gives "water"; mountains give "terrain"; each column asked once and the budget holds; refused spots skipped;
  candidate order; a failing sampler throws to the caller.
- `worldgen/NearSpawnTest` (6, pure): direction order is a seed-stable rotation and varies across seeds; the planned
  spot is half-way along the band in each direction; the shift reaches both ends; the cone keeps the band and
  rejects diagonal or opposite spots; rolls differ by direction.
- `settlement/GroundBlendTest` (8, pure): flat ground untouched; a hill cut to a one-in-one slope that meets it; a drop
  filled to a slope; nothing past the apron; two pads share a height that fits both; pads too far apart in height
  follow the nearer; column keys; outside neighbours.
- GameTest `FoundingSiteGameTests#aStoneBankIsLevelledWhereItTouchesTheTownHall` (batch
  `colonynations_foundingsite`, X 520000): the site thread answers a search over the real generator; a hamlet founded
  next to a 6-block stone bank is founded, cuts blocks, and leaves no stone in the column east of its Town Hall; one
  column further east the bank is at most one block above the pad; a pond sunk into the bank's top leaves no liquid on
  the Town Hall's footprint or walkway 100 ticks later.
- In game for Scott (the MineColonies Addons Test pack, a new world): fly to a few AI settlements on the F6 map; each
  one with borders should have a town; on hills the ground under buildings should be flat.

## 17.8 The ground-levelling world-gen piece (0.112.0-flatten)

The second half of Scott's choice "Fix it plus a ground-levelling structure" (2026-12-08). A world-gen feature,
`colonynations:site_flatten` (`worldgen/SiteFlattenFeature`, registered by `worldgen/SiteFlattenWorldgen`; data
`worldgen/configured_feature/site_flatten.json`, `worldgen/placed_feature/site_flatten.json` with no placement
modifiers, and the NeoForge biome modifier `neoforge/biome_modifier/site_flatten.json`: `neoforge:add_features`,
biomes `#minecraft:is_overworld`, step `raw_generation`, the folder and fields as in the NeoForge 1.21.1 docs, "Biome
Modifiers", https://docs.neoforged.net/docs/1.21.1/worldgen/biomemodifier) runs once in every newly generated
overworld chunk, before lakes, ores, trees and structure pieces. It places no building: a town is still founded by
the Materializer when a player comes near, and section 17.3 item 3 still levels and blends around each hut then.

- Sites: every ABSTRACT settlement that is not a player's and not an outpost, at its planned centre and height
  (`Settlement.y`, the screened mean surface). The server thread publishes them every 100 ticks as an immutable
  snapshot (`SiteFlatten.publish`), rebuilt only when a site or a setting changes; world-gen threads only read it (no
  shared mutable state, so parallel chunk generation is safe). Cleared when the server stops.
- Shape (pure `worldgen/SiteFlatten`, `SiteFlattenTest` 7): within `flattenRadius` (40) of the centre the ground is
  kept within 1 block of the planned height; beyond it the allowed difference grows one block per block out to
  `flattenApron` (16) more; a column moves at most 12 blocks; with two sites the nearer counts.
- Per column (`SiteFlattenFeature.column`): the solid top from `OCEAN_FLOOR_WG`; a column with liquid on top (from
  `WORLD_SURFACE_WG`) is left alone; a cut never goes below the water surface of a neighbouring column; a cut that
  would open water, lava or a block entity is skipped; a fill uses the block under the surface (else dirt); the
  column's own surface block (grass, sand, snow...) goes back on top; natural surface blocks only
  (`Materializer.natural`); only the chunk's own columns are written.
- Config (section `spawning`): `flattenSites` (true), `flattenRadius` (40, 8..96), `flattenApron` (16, 0..48). Only
  chunks generated after a site is planned change; existing chunks never do.
- D-S6 (a reading): "a world-gen piece that only flattens future town sites in new chunks" read as smoothing, not a
  flat plate: 1 block of tolerance in the core keeps small undulations, and the slope meets the land around.
- R-S4: that the feature's origin lies in the chunk being decorated, and that the proto-chunk's `_WG` heightmaps follow
  the feature's changes so trees and structure pieces placed later stand on the new ground, are `UNVERIFIED` from
  source; the GameTest runs the column code on a loaded chunk, not inside chunk generation. In-game check for Scott:
  a new world, fly toward an AI settlement's borders on the map before visiting, and look for smooth ground with
  trees standing on it (not floating, not buried).
- R-S5: a site moved after its chunks were generated (17.3 item 2) keeps the smoothing at its old spot.
- Tests: `SiteFlattenTest` (7, pure); GameTest `SiteFlattenGameTests#aPlannedSiteIsSmoothedInANewChunk` (batch
  `colonynations_siteflatten`, X 530000): the placed feature is registered and the biome modifier put it into the
  plains biome at `raw_generation`; on a chunk with a 0-to-7-block hill beside a planned site the core comes within 1
  block of the site's height with grass on top, and the column beside a water block is not cut below that water.
