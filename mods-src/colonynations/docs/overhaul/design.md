# Settlement and Diplomacy Overhaul (spec 10): design

Spec: `docs/specs/factions/10_Faction_Settlement_Overhaul_Prompt.md` (the corrected version Scott sent on 2026-12-08
at 17:36Z; see 0.1), under `00_Shared_Project_Rules.md`, except Rule 1, from which this module is exempt. Phase 0, 2026-12-08: this is the plan, not yet code. Numbers marked "starting value" are this
project's own tuning (Rule 11: nothing here copies a number from either series the spec names) and every one is a
config key. Decisions are numbered D-V, risks R-V, questions for Scott Q-V ([risks-and-questions.md](risks-and-questions.md)).
Facts with `MC:`, `CN:` and `NF` citations are in [ground-truth.md](ground-truth.md). Since the corrected spec (0.1)
this module makes no historical claims; the Historical Basis section 22 it had is withdrawn.

Contents: 0 scope and names; 1 regions and provinces; 2 culture borders and buying chunks; 3 settlement tiers and caps;
4 Allegiance; 5 Public Order; 6 governors; 7 Provincial Decrees; 8 diplomacy; 9 minor factions and envoys; 10 Coalition
Crises and the Grand Council; 11 sieges; 12 capture choices; 13 time, pacing and performance; 14 data, saves, network,
API; 15 migration from the territory model; 16 pages in the Realm Ledger; 17 how Scott's 2026-12-08 chat rules fit.

---

## 0. Scope, precedence and names

- **What it is.** A toggleable module inside Colony Nations, Java package `com.aexm.colonynations.overhaul` with the
  subpackages the spec lists (`api`, `region`, `border`, `tier`, `allegiance`, `order`, `decree`, `diplomacy`, `siege`,
  `capture`, `ui`, `net`, `data`, `config`, `command`). Pure rules (no Minecraft types) sit in those packages and are
  unit tested; the server glue sits in `core/` next to the other modules' services (`core/OverhaulService` and friends),
  as every faction module does.
- **Precedence (spec "Precedence between prompts").** Spec 10 replaces 03's continuous influence ownership with regions
  and culture borders, keeps 03's terrain costs, Xaero rendering and adjacency, adds site tiers to 02 and 05, and widens
  the Factions core and 01 diplomacy and war. 08 keeps every capital rule; 09 owns every faction-wide screen.
- **Scott's chat rules of 2026-12-08** (expansion border, founding sites, near-spawn town, AI capital setup) stay in
  force. Where spec 10 disagreed, Scott chose on 2026-12-08 at 08:40Z (section 17): regions replace the expansion
  border while `regions` is on (D-V17), and a faction's first settlement stays its capital (D-V18).
- **Words that already mean something in the code** (ground truth section 10):
  - "region" = spec 10's region (a slice of the world with one settlement site). The code's 32 x 32-chunk storage
    blocks (`territory/Grid`) are called *storage blocks* in docs, and SitePlanner's 1,500-block squares *planning
    squares*. Saved keys (`plannedRegions`) keep their names; no rename (Rule 6).
  - "grievance" = spec 10's decaying score (section 8.4). Today's `war/Grievance` record is a held casus belli and keeps
    its class name; docs call it a *casus belli claim*.
  - "envoy" (spec 10) = an influence token placed with a minor faction, class `overhaul.diplomacy.EnvoyToken`. The
    existing `diplomacy/Envoy` courier is unchanged.
  - The Diplomatic Ledger (`diplomacy/Ledger`, an event log) is unrelated to the Realm Ledger (spec 09).
- **Single player** (spec "Target environment"): one human faction, Scott's; every other faction is AI. No
  player-versus-player rule, no multi-owner faction, no per-player permission logic is designed or tested. Code stays
  side-safe (client classes only under `client/` and loaded through the client entry point, as today).
- **Toggles (Rule 8).** Config section `overhaul` in its own file `colonynations-overhaul-server.toml` (D-V20): `enabled` (master) and one switch per
  system (`regions`, `cultureBorders`, `chunkPurchase`, `tiers`, `tierCaps`, `playerSettlementCaps`, `allegiance`,
  `publicOrder`, `governors`, `decrees`, `visibility`, `agendas`, `grievances`, `promises`, `reliability`,
  `newTreaties`, `minorFactions`, `crises`, `grandCouncil` (default false), `sieges`, `captureChoices`,
  `razePlayerColonies` (default false), `aiPace` (`slow|normal|fast`, default `normal`)). A system that is off leaves
  today's behaviour in place: with `regions` off, 03's influence model keeps running (D-V1: 03's code is kept as the
  off path, not deleted).

### 0.1 The corrected spec (2026-12-08, D-V112; built in 0.137.0-overhaul16)

Scott's first upload of spec 10 (07:50Z) was an outdated version; at 17:36Z he sent the correct one. Phases 0 to 5 part
2a were built from the first. The differences, and what they changed:
- **Rule 1 does not apply to this module** (the author's note in the spec): no historical-accuracy requirement, no
  Historical Basis citations, no `UNVERIFIED` history labels, no presentation limits. Governors, decrees, casus belli,
  capture choices and minor factions are plain game design in datapack. The adults-only romance rule stays, and when
  this module hands results to another module (captives to 01), that module applies its own rules to its own mechanics.
- **What changed in the built parts:** the governor offices and decrees keep their names, effects, drawbacks and
  upkeep; their `sources`, `status`, `gameCost` and `departure` fields, their codex notes and the validator checks
  that required them are removed, and `docs/overhaul/historical-basis.md` is deleted. Where sections 6 and 7 below
  still speak of documented offices, sources or labels, they describe how the content was first chosen, not a rule.
- **Capture choices (section 12, Phase 7, not built yet):** razing kills the population by default (world setting
  `razeOutcome`: `casualties` or `refugees`); sacking kills part of it; Loot, Sack and Subjugate take captives,
  Liberate frees them, Raze kills them; Sack is for factions with the Raiding and Tribute goal or governments flagged
  `canSack` in datapack.
- **Agendas** (8.2): the public agenda is fixed and visible and comes from the government type and the faction's goal
  (part 2a already draws it from 02's goals, whose weights differ by government). Casus belli of a government and minor
  factions' institutions are datapack game design (8.4, 9).

---

## 1. Regions and provinces

### 1.1 Generation: what is computed, and from what

Generation reads only the chunk generator's planned terrain (`ChunkGenerator#getBaseHeight` with `WORLD_SURFACE_WG`
and `OCEAN_FLOOR_WG`, and the noise biome through `TerrainProbe`), on the existing worker-thread pattern
(`core/TerrainWorker`, `core/SiteScreenWorker`): no chunk is loaded or generated, results go to the server thread
through a queue (ground truth items 1 and 9). Region generation has **its own estimate-only parcel cache**: the
territory `TerrainCache` lets real chunk samples overwrite estimates (`TerrainCache.put`), so boundaries built from it
would change between sessions (ground truth item 2). Generated regions are saved and never recomputed (item 2), so a
pack update that changes world generation changes only regions generated after it.

**Units.**
- A *parcel* is `parcelChunks` x `parcelChunks` chunks (starting value 2, so 32 x 32 blocks). Terrain is estimated
  once per parcel at its centre: surface height, ocean-floor height, biome, and the terrain rule of 03 (`TerrainRules`).
- A *site cell* is `cellChunks` x `cellChunks` chunks (starting value 48, 768 blocks). Each cell holds at most one
  region site. The spec's target region size, 32 to 64 chunks across, follows: one site per 48-chunk cell gives regions
  about 48 chunks across, and the jitter below keeps neighbouring sites 16 to 80 chunks apart.
- A *province cell* is 2 x 2 site cells (96 x 96 chunks).

**Step 1: one site per cell, chosen by suitability.** For cell (i, j) the generator draws `siteCandidates` (6) points
from `hash(seed, i, j, k)`, each at least `cellMargin` (8 chunks) inside the cell, and scores each candidate p from the
parcels within 2 parcels of it (a 5 x 5 parcel window, 25 estimates, shared between candidates):

    suit(p) = 0.35 x flat + 0.25 x water + 0.20 x biome + 0.20 x resources        (0..1; weights are data, region_gen/)
    flat      = 1 - min(1, roughness / 8)          roughness = standard deviation of the 25 surface heights (blocks)
    water     = 1.0 if a fresh-water parcel (river or lake rule, or surface above ocean floor in a non-ocean biome)
                lies within 2 parcels; 0.5 if only sea coast; else 0
    biome     = the habitability weight of p's biome tag (region_gen/biome_weights: plains 1.0, forest 0.8, ... )
    resources = min(1, (farmland + timber + stone + ore + fish + emerald) / 3)   (each 0..1, from the parcel rules)

A candidate standing on water, or with roughness above `levelledRoughness` (7.0, the founding limit of 0.100.0-sites,
docs/17), scores 0. The best candidate becomes the cell's site; ties go to the lower hash. A cell whose candidates all
score 0 (open sea, high mountains) has no site. Emerald ore reads the Economy module's existing richness rule for the
biome (`Settlement.emeraldRichness`), so the two modules agree on where emeralds are.

*Worked example.* Candidate A: roughness 2.4 blocks, a river 1 parcel away, plains, farmland 0.9 + timber 0.3 + stone
0.2 = 1.4. flat = 1 - 2.4/8 = 0.70; water = 1.0; biome = 1.0; resources = min(1, 1.4/3) = 0.467.
suit(A) = 0.35 x 0.70 + 0.25 x 1.0 + 0.20 x 1.0 + 0.20 x 0.467 = 0.245 + 0.250 + 0.200 + 0.093 = **0.788**.
Candidate B: roughness 5.6, sea coast only, forest, timber 1.0 + stone 0.6 + ore 0.4 = 2.0: flat 0.30, water 0.5,
biome 0.8, resources 0.667; suit(B) = 0.105 + 0.125 + 0.160 + 0.133 = **0.523**. A is the site.

**Step 2: grow regions over the cost surface.** Each site runs a Dijkstra over parcels within `maxRegionChunks` (40
chunks, Chebyshev) of itself, with step cost = 03's chunk cost for the parcel's rule and slope (`TerrainRules.cost`)
x `parcelChunks` (x 1.414 on diagonals). A parcel belongs to the site with the lowest cost distance among the sites
of the 5 x 5 cells around it; ties go to the lower site hash. Because a parcel's answer depends only on the estimates
within those fixed windows, the result is the same whatever order the player explores in (spec: "deterministic from
the world seed"). Boundaries fall where the cost fronts meet, which is on ridges, rivers and coasts, since crossing
them costs more (03: river crossing and slope bands; ocean is the naval cost).

*Worked example.* Parcel X lies 20 chunks east of site A over plain land (cost 1.0 a chunk: distance 20.0) and 14 chunks
west of site B, but between X and B is a 3-chunk ridge (slope band cost 4.0): 11 x 1.0 + 3 x 4.0 = 23.0. X joins A
although B is nearer: the boundary sits on the ridge.

**Open ocean and islands.**
- A parcel whose rule is ocean and that lies more than `coastReach` (3 chunks) from any land parcel belongs to no
  region (spec 1.1). Rivers and lakes always belong to a region.
- After step 2, each connected group of land parcels that reached its region only across water is checked: with at
  least `islandMinParcels` (16 parcels = 64 chunks) it becomes its own region with a site at its best candidate; smaller
  islets stay with the region that reached them. (Islands larger than one site cell keep the normal sites.)

**Step 3: provinces.** The regions whose sites lie in the same province cell form one province: 1 to 4 regions. A
province of 1 region merges into the land-adjacent province (sharing a region boundary) with the fewest regions, lowest
cell index first, unless that would make 5; an island region with no land neighbour stays a province of 1 (spec 1.1:
"an island becomes its own region or province"). The province capital site is its most suitable site (tie: lower
hash); the others are minor settlement sites. A faction capital makes its own region its province's capital site wherever it stands (D-V18, section 17).

*Worked example.* Province cell (1, 0) covers site cells (2, 0), (3, 0), (2, 1), (3, 1). Cell (3, 1) is open sea and has
no site. The province has 3 regions with suitability 0.788, 0.612 and 0.540; the 0.788 site is the province capital
site.

**Names.** Each region and province takes a name from the neutral lists in `region_gen/names` by hash; when a faction
founds the region's settlement, the region takes the settlement's name, which is already drawn from the owning
culture's name list (`name_lists/`), and the province keeps its neutral name until its capital site is settled.

**Region record.** Saved per dimension: id, site (x, z), name, resource profile (farmland, timber, stone, ore, fish,
emerald: 0..1 each, the means over its parcels), climate (01's climate of the site's biome), province id, parcel set
(as a run-length bitmap per storage block), whether it is an island, and its settlement id once settled.

**Cost.** One parcel estimate is about one chunk estimate, measured at about 5.9 ms on the vanilla generator (territory
design 11.4). A site cell is 24 x 24 = 576 parcels: about 3.4 s of worker time, once per cell per world, plus the
25-estimate candidate windows of neighbouring cells. Generation runs ahead of the player in a ring of `planRadiusCells`
(2) cells; regions not generated yet simply have no owner until they are (nothing waits on them). `parcelChunks` 4
quarters the cost at coarser boundaries. The real pack's generator (Terralith and others) may be slower: R-V3.

### 1.2 Ownership

- A region is owned by the faction that owns its settlement (spec 1.2). A region with no settlement is neutral.
- Founding anywhere in a neutral region makes that settlement the region's settlement and moves the region's site to
  it (spec 1.2). The site move does not change the region's parcels.
- **Where a faction may found (D-V17, Scott 2026-12-08).** A new settlement may stand in any neutral region that
  shares a boundary with a region the faction holds, or that holds the faction's outpost; a faction's first
  settlement may stand anywhere. This replaces the expansion border's 15-chunk settlement limit while `regions` is on.
- One settlement per region: a second town in an owned region is refused for AI planning and for a player's new Town
  Hall (the same guard as `core/ExpansionBorderGuard`, a new reason "region already settled"). Outposts do not count as
  the region's settlement (section 3.2). Worlds that already have two settlements in one region keep both (section 15).
- A province is owned by a faction only when it owns every region in it.

### 1.3 Map display (extends 03)

On Xaero's World Map and Minimap through the two existing highlighters (D-T1), drawn per chunk:
- region boundaries: a thin edge in a neutral grey on chunks whose neighbour is another region;
- province boundaries: the same edge in a stronger colour and alpha, on both sides of the line, so it reads thicker.
  Xaero sets the line width itself (R-T12), so "thicker" is done with colour, alpha and doubling (R-V5);
- ownership: 03's faction fill and outline, now from culture borders (section 2), plus a light 10% tint over the rest
  of an owned region;
- names and resource icons of explored, unclaimed regions: on the schematic territory map (F6) and in the Ledger.
  Putting text or icons on Xaero's map needs a fourth Mixin (code survey 1.5), which Scott has not allowed (Q-V6;
  default: no new Mixin).

### 1.4 As built (Phase 1 part 1, 0.106.0-overhaul1, PR #133)

Code: pure `overhaul/region/` (`RegionParams`, `ParcelSample`, `ParcelCache`, `BiomeProfiles`, `RegionNames`,
`RegionGenerator`, `CellResult`, `RegionRecord`, `ProvinceRecord`, `RegionStore`, `RegionStoreCodec`); server
`overhaul/server/` (`RegionWorker`, `RegionService`, `RegionSampling`, `RegionSavedData`); `overhaul/config/OverhaulConfig`;
`overhaul/OverhaulModule` (one line in the mod constructor); `overhaul/command/OverhaulCommands`; `overhaul/OverhaulPerf`;
`api/OverhaulApi`; `api/event/RegionClaimedEvent`, `ProvinceCompletedEvent`. Tests `RegionGeneratorTest` (9) and
GameTests `RegionGameTests` (2).

- **Config** lives in its own file `colonynations-overhaul-server.toml` (D-V20), section `overhaul`: `enabled`, `regions`,
  `budgetMicros` (1,000), and `overhaul.regionGen`: `planRadiusCells` 2, `parcelChunks` 2, `cellChunks` 48, `cellMargin`
  8, `siteCandidates` 6, `maxRegionChunks` 40, `coastReach` 3, `islandMinParcels` 16, `levelledRoughness` 7.0. The other
  switches of section 0 are added by the phases that build their systems.
- **Data** `region_gen/` from `tools/textgen/overhaul.py`: `weights.json` (0.35 / 0.25 / 0.20 / 0.20, `roughnessFull`
  8), 15 biome profiles (priority, biome tags, habitability and the six resource values; `other` is the tagless
  fallback) and the neutral name lists `names_region.json`, `names_province.json` (a name is first part + second part
  by hash). Validator `overhaul_checks`: one weights file summing to 1, exactly one tagless profile, at most 255
  profiles, every tag known to `terrain_costs/`, `climates/` or `cultures/`, both name lists present. The profile
  values are game choices (Rule 9), not historical claims.
- **Windows** (what makes the order free). A candidate's score reads the 5 x 5 parcels around it. A site's cost field
  reads the parcels within `windowParcels` = ceil(`maxRegionChunks` / `parcelChunks`) of its parcel (plus one for
  slopes). A parcel's region is chosen among the sites of the cells within `cellReach` = 1 + floor((`maxRegionChunks` -
  `cellMargin` - 1 + `parcelChunks`) / `cellChunks`) of its cell; with the defaults that is the 3 x 3 cells around it
  (the 5 x 5 of 1.1 includes cells whose sites can never reach it). Slope of a parcel = the largest height step to its
  four neighbours over (`parcelChunks` x 16); step cost = `TerrainRules.cost(rule, slope, false, false)` x
  `parcelChunks`, x 1.414 diagonally. A parcel no site reaches within its window has no region.
- **Water score** as built: 1.0 when a parcel of the 5 x 5 window has 03's river rule, or water above the ground (depth >
  0) under a rule that is not ocean; 0.5 when only ocean rule parcels are there; else 0. **Resources** of a parcel:
  dry land adds its profile's farmland, timber, stone and ore; a wet parcel adds fish; emerald country adds emerald 1
  (the Economy module's emerald biome set, `core/EmeraldCountryService.scan`); the candidate's resources = min(1, mean
  over the 25 parcels of the sum / 3).
- **Islands and provinces at the edges (D-V19).** An island is a 4-connected group of land parcels that the site's
  Dijkstra reached only across water, found inside that site's window; with at least `islandMinParcels` parcels it is
  region `r<cx>.<cz>.i<k>` (k in order of the group's lowest parcel index, at most 120 per site) with its site at its
  most suitable parcel (ties by hash) and its own province `p<cx>.<cz>.i<k>`. A province cell (2 x 2 site cells) with
  one site picks the edge-neighbouring province cell (east, south, west, north) with 2 or 3 sites and the fewest,
  ties by lower x then z; the target accepts lone sites (sorted by x then z) until it would pass 4; a refused one stays
  a province of 1. Province ids are `p<x>.<z>` of the province cell, region ids `r<x>.<z>` of the site cell.
- **Server.** `RegionService` (static, its own `ServerTickEvent.Post` listener; nothing in `NationsService` changed)
  makes a dimension's store the first time the dimension has a player, a settlement or a request. Every 100 ticks it
  queues at most 4 cells a dimension: cells asked for by a command or test, then the player's own cell and the ring
  around it, then the cells holding settlements, then the rest of the `planRadiusCells` rings (D-V21). Each tick it
  puts finished cells into the store until `budgetMicros` is spent (at least one) and, after new cells or every 200
  ticks, refreshes ownership (1.2). The whole cell (estimates, sites, fields, islands, provinces) is generated on the
  thread "Colony Nations regions"; a cell takes seconds of that thread's time, so there is no server-thread fallback:
  after 8 failures generation stops for the session (R-V6). The world seed is used as is in the overworld and mixed
  with the dimension's id elsewhere.
- **Saved.** `colonynations_overhaul_regions.dat` per dimension (gzip, magic "CNRG", store version 1, region record
  version 1, cell maps run-length coded). The geometry (`parcelChunks`, `cellChunks`) is fixed when the dimension's
  first cell is stored. When the data or the config later changes the generator's signature (parameters, terrain
  rules, profiles, names, emerald set), stored cells keep their regions and their saved sites are pinned, so new cells
  meet the old ones (D-V2); the log says so once.
- **Ownership** as built: settlements in the dimension that are not ruins; the earliest founded (then lower id) of
  those standing in a neutral region becomes its settlement, the region takes its name and its site moves to the
  settlement's chunk; an outpost never holds a region (3.2); a settlement gone, ruined or turned into an outpost frees
  its region (name and site back to the generated ones). Each change posts `RegionClaimedEvent` (dimension, region,
  name, province, settlement, faction, previous settlement) and logs a line. A province's owner is recomputed at each
  refresh; a change after the first refresh of a session posts `ProvinceCompletedEvent` (new owner or null, previous
  owner). Province capital: the region of a faction capital in the province, else the generated one (D-V18).
- **API** `api/OverhaulApi` version 1: `generated`, `regionAt`, `region`, `province` with `RegionInfo` (site now,
  climate, settlement, owner, resource means) and `ProvinceInfo` (regions, capital region, owner).
- **Commands** (op 2): `/colonynations overhaul region [x z]` (the region and province at the position: name, id,
  site, suitability, climate, owner or neutral, resource means, province size, capital site and owner; queues the cell
  when it is not generated yet) and `/colonynations overhaul perf` (cells, regions, provinces and waiting cells per
  dimension; the region thread's cells, time, estimates and errors; the module's ticks with work and its worst tick;
  units `region.plan`, `region.apply`, `region.ownership`).
- **GameTests.** The GameTest world is superflat, so both tests estimate from the vanilla overworld noise generator
  built from the server's registries and seed, at parcels of 2 chunks and cells of 16, near a dry spot found by
  probing (X 700,000). GameTest servers run with `-Dcolonynations.overhaul.autoPlan=false`, so other tests' settlements
  cause no generation; `RegionService.testSource` points the service at the test's sampler (R-V16).

### 1.5 As built (Phase 1 part 2, 0.107.0-overhaul2 provisional)

The map lines of 1.3. Code: pure `overhaul/map/` (`RegionLayer`: build, encode and decode of one block of 32 x 32
chunks, the same blocks as Xaero's map regions and 03's `Grid`; `ClientRegionStore`, lock-free; `RegionLines`, the
colour rules); server `overhaul/server/RegionSync`; network `overhaul/net/RegionLayerPayload` and `OverhaulNetwork`
(the module's own optional registrar); client `overhaul/client/RegionMapClient` (store, hooks) and `RegionMapScreen`
(F6); client config `overhaul/config/OverhaulClientConfig`. 03's files gain additive calls only: the two Xaero
highlighters (`integration/xaero/WorldMapTerritoryHighlighter`, `MinimapTerritoryHighlighter`; no Mixin changed) and
the schematic map `ui/ScreenTerritoryMap`. Tests `RegionLayerTest` (7) and a map-layer step in the GameTest "runs off the
main thread".

- **What a block carries** (format version 1, at most 16,384 bytes, at most 255 entries): per region with a chunk in
  the block, its key (its index in the dimension's store), its province key, owner, name, province name, site, flags
  (island, settled) and its two largest resource means of 0.3 or more; then a run-length list of the entry of each of
  the 1,024 chunks (0 = no region). Names are cut at 48 characters. The largest block the unit test generates (cells of
  16 chunks) is 554 bytes.
- **What a viewer may see** (D-V23, 03's rules): an owner only when the faction is on the player's territory palette
  (`TerritorySync.paletteOf`: their own faction and factions they met); a region's and its province's name only where
  the player explored a chunk of that region in that block (03's `ExploredSavedData`), or every name in visibility
  `everything`; a settled region's name (its town's) never, because 03's markers already show met towns. Lines are sent
  wherever regions are generated within the radius, explored or not, as 03 sends its borders in `known` mode.
- **Budget (D-V22).** `RegionSync` runs inside `RegionService`'s tick and budget. Per online player with the channel:
  blocks within `overhaul.mapSync.radiusBlocks` 6 (a 13 x 13 square, 416 chunks each way) are checked nearest first,
  `checksPerTick` 4 a tick; a block is sent when its coded form changed since it was last sent to that player (new
  cells, ownership, a faction met, a chunk explored), within the player's own token bucket of `bytesPerSecond` 2,048
  and `burstBytes` 32,768 (24 bytes counted per message besides its data); a full sweep rests 100 ticks, cut short when
  the player enters another block. A block stays on the client until it changes, becomes empty (an empty message
  forgets it) or the player logs out; it is not dropped when the player walks away (R-V18). Province keys are numbered
  per dimension on the server and kept for the session.
- **Colours** (`RegionLines`, client config `colonynations-overhaul-client.toml`, section `overhaul.map`: `showLines`
  true, `regionLineOpacity` 45, `provinceLineOpacity` 85, `ownedRegionTint` 10, `showNames` true; colours grey B4B4B4
  and sand E8D28C): a region line on one side (the chunk whose region has the lower key draws it); a province line on
  both sides; no line toward a chunk with no region; an edge where 03 draws a faction outline keeps 03's outline; the
  owner's tint only on chunks of an owned region that have no 03 fill. On Xaero the layer joins 03's highlight colours
  per chunk (`TerritoryColors.xaero` packing) and the region hash, so Xaero redraws a map region when its lines change;
  the Minimap is asked to refresh the block and its four neighbours when a block arrives.
- **Schematic map (F6).** At 2 or more pixels per chunk: tint, then one-pixel lines (region one side, province both),
  skipped where 03's owner changes across the edge. At 3 or more: names of explored, unclaimed regions at their sites,
  with up to two resource icons at half scale (wheat, oak log, stone, iron ore, cod, emerald), at most 256 names. The
  tooltip adds "Region:" (or "Island:") and "Province:" lines where the names are known; Xaero's chunk tooltip adds the
  same.
- **Not in part 2:** the founding guard "region already settled" moved to Phase 2, where D-V17 changes the same call
  sites (roadmap row 2). Names on Xaero's map need a fourth Mixin (Q-V6, not asked).

### 1.6 As built (Phase 2 part 1, 0.111.0-overhaul3): where a new settlement may stand

The founding rules of 1.2 (D-V17, one settlement per region). Code: pure `overhaul/region/RegionRules` (the verdict for
one spot) and `RegionStore.neighbours` (regions that share a parcel edge in the cells generated so far, cached until
the next cell is stored); `RegionService` hands its stores to `RegionRules` while `overhaul.regions` is on. Callers in
other modules gain one branch each, told to their threads first: `nation/Founding.joinable` (which AI faction a new
AI town joins), `core/ExpansionBorderGuard` (a player's Town Hall), `outpost/Outposts.check` (rule 2 and the border
check), `worldgen/SiteWatcher` (AI town planning). `/colonynations overhaul region` adds a line saying whether the
asking player (or their faction) may found there, and why. Tests `RegionRulesTest` (7) and a founding step in the
GameTest "runs off the main thread".

- **The verdict** for a spot, a faction (or none) and a settlement left out (the one being placed):
  - UNKNOWN: the spot's cell is not generated yet, or regions are off. NO_REGION: generated, but no region covers it
    (open sea, land no site reaches). In both the caller keeps its old rule, Scott's expansion border (D-V24).
  - SETTLED: a standing settlement (not a ruin, not an outpost) of the dimension stands in the spot's region; the
    holder is the store's recorded settlement while it still stands there, else the earliest founded (then lowest id),
    as the ownership refresh picks it. Refused for everyone.
  - FIRST: no faction (a player's first colony), or a faction with no standing holding in the dimension. Allowed.
  - OUTPOST: the faction has an outpost in the spot's region. ADJACENT: the region shares an edge with a region in
    which the faction has a standing non-outpost settlement. Both allowed. Otherwise NOT_ADJACENT, refused.
  - The region's settlement is read from the save at the moment of asking, not from the last ownership refresh, so
    two towns planned within one refresh cannot both take a region.
- **AI towns joining a faction** (`Founding.joinable`): where the verdict decides, a faction is a candidate only if the
  verdict allows it, and among candidates the one whose capital is nearest (distance / reach, as with `joinDistance`)
  takes the town; `maxSettlements` and the culture rule are unchanged. Elsewhere the expansion border or
  `joinDistance` decide as before.
- **A player's Town Hall** (`ExpansionBorderGuard`): where the verdict decides, SETTLED is refused for any real
  player ("<region> is already settled: <town> stands in this region, and a region holds one settlement.") and
  NOT_ADJACENT for a faction's player ("<faction> may only found a new settlement in a neutral region next to one it
  holds or one holding its outpost, and <region> is not."); the expansion border is not asked. Elsewhere the old
  guard runs unchanged. Inside an existing colony MineColonies decides; FakePlayers and the mod's own foundings are
  never refused (unchanged).
- **Outposts** (`Outposts.check`): where the site lies in a region, the border's doubled outpost check and its
  `outpostBorderReplacesMaxDistance` cap are skipped, and 05's `maxDistanceChunks` (30) limits the parent search
  again (D-V17). One settlement per region does not apply to outposts (1.2: outposts do not count).
- **AI town planning** (`SiteWatcher`, agreed with the founding-sites thread): a planning square whose site lies in a
  settled region is set aside for good with reason `region`, when it is first considered and again just before the
  town is planned (the region may have been settled while the site was screened). The near-spawn town skips a
  direction whose spot lies in a settled region (reason `<direction> region`; only possible in a world that had towns
  before regions) and tries the next. When founding refuses an abstract town's ground, its move to better land
  (`settlementScreened`, PR #120) is not made if that land lies in another settlement's region; the check runs on the
  server thread, not in the site thread's `allowed` predicate. The planner keeps its own squares (`regionSize`); planned
  sites are not moved to region sites in this part.
- **Not in part 1:** outposts' provisional claim on a neutral region (3.2) comes with site tiers (Phase 3).

---

### 1.7 As built (Phase 8 part 4): AI factions settle neighbouring regions (D-V164)

Scott's choice after the in-game soak (decision card 2026-12-09, "Settle neighbouring regions"): under D-V17 a planned
town joins a faction only in a neutral region bordering one it holds, and the site planner's towns stand about 1,500
blocks apart, so in the soak 51 factions each kept their one town for 205 days (18.3). Now each AI faction expands
region by region on its own.

- **Who and when** (pure `overhaul/region/Expansion`): every AI faction that is not a minor faction, has not ended and
  is under Founding's settlement cap (maxSettlements x its founding reach, the same cap `Founding.joinable` uses), once
  every `intervalDays` (10) days, staggered by faction id (`Expansion.due`). Each due faction proposes one region a day.
- **Which region**: of the regions bordering one where the faction has a standing non-outpost settlement (in its
  capital's dimension), the neutral ones (no holder), not kept for a minor faction (`MinorFactions.candidate`), not
  planned or rejected for it before, not forbidden by a border promise (`Promises.forbids`): the highest suitability,
  then the site nearest its capital, then the lower id. One region goes to one faction a day.
- **Where**: at the region's site (`RegionRecord.siteX/siteZ`, the chunk centre). If the site's own region cell is not
  generated yet, the site watcher asks for it (`RegionService.request`) and waits up to 48,000 ticks (two days at normal
  speed); then the proposal is dropped and the faction tries again on its next due day.
- **Checks** (`worldgen/SiteWatcher.planExpansion`, then `consider`, as for any regional site, keys `x:<dim>|<region>|
  <faction>`): no other settlement within `minDistance` (200 blocks; regions already keep one settlement each, and
  neighbouring sites can be 256 blocks apart, so the planner's 600 would refuse many), no colony within
  `minColonyDistance`, the generator screen (the site may move to better land nearby) and unexplored land
  (`existingWorldMode`). Before founding, `Expansion.mayStill` checks again that the faction still expands and the final
  spot is ADJACENT (or its outpost's region); otherwise the key is rejected with "faction".
- **Founding** (`Founding.foundFor`): the town takes the faction's culture (no biome draw) and joins it without the join
  roll; tier and template as any town, Capitals' joiner clamp and the government's planned style as in the joining
  branch, history EXPANDED with the faction's found_settlement goal.
- Like all site planning it runs only while a player is online (the planner's existing rule). Config section
  `overhaul.expansion`: `enabled` (true), `intervalDays` (10, 1..200), `minDistance` (200, 64..10,000); off with regions
  off and on GameTest servers (`autoPlan` false). Tests `ExpansionTest` (8, with the border wait of 18.3).

## 2. Borders inside regions (culture)

The region is political ownership; the culture border is the land the settlement actually holds: where trespass, entry
toasts, adjacency, outposts' border checks and the economy's territory rules apply (today's `TerritoryMap`). The new
border writer fills the same `TerritoryMap`, so every reader of `ownerAt` keeps working (code survey 1.2).

### 2.1 Initial claim

A new settlement claims the square ring of `initialRing` chunks around its Town Hall chunk (Chebyshev radius 4, 9 x 9
chunks). MineColonies' own first claim is `initialColonySize`, default 4 (`MC:api/configuration/ServerConfiguration.java:171`),
so the ring is never smaller: the code takes max(`initialRing`, the server's `initialColonySize`). Chunks of the ring
owned by another faction, or outside the region, are replaced by the nearest neutral chunks inside the region (by
distance to the Town Hall, then lower chunk key), so the count stays 81.

Colony claims always sit inside borders: every chunk a colony claims (MineColonies grows claims as huts level) is forced
into its settlement's border at each evaluation, as `OwnershipJob` forces claims today. A forced chunk outside the
settlement's region is recorded as an *overflow chunk*; it is the only way a border leaves its region (D-V4). The
founding guard keeps it rare: AI sites and a player's new Town Hall are refused when the 9 x 9 claim would overlap a
foreign border, and AI sites are kept 5 chunks inside their region where the site allows it.

### 2.2 Growth by culture

**Culture per day** of settlement s (sources are data, `culture_sources/`; starting values):

    C(s) = 1 (Town Hall)
         + 1 x (sum of the levels of its religious buildings, 07)      + 3 on a festival day (07)
         + 2 x (core buildings, 08)    + 2 more for a Monument (08 core building "monument")
         + 1 x (luxury workshops, 08)                                  (which huts count: Phase 2, R-V8)
         + 2 x max(0, (H - 5) / 5)      H = MineColonies happiness 0..10 (simulated towns: morale / 10)
         + 3 if s is the faction capital (Palace or Court, 08)
    then x 1.25 with a Culture governor (section 6)

**Thresholds.** The settlement keeps culture points P. When P reaches the next threshold it acquires one chunk, P drops
by the threshold, and the next threshold rises:

    T(n) = base x (1 + n / scale)          n = chunks acquired by culture so far; base 2.0, scale 200
    culture needed for n chunks = 2n + n(n - 1) / 200

At most `maxChunksPerDay` (24) are acquired a day; extra points carry over.

*Worked example.* A capital with a level-2 temple, a Monument and happiness 7.4: C = 1 + 2 + (2 + 2) + 0 + 2 x 0.48 + 3 =
**10.96** a day. Over 30 days it earns 328.8: n chunks need 2n + n(n - 1)/200 <= 328.8. n = 129: 258 + 82.56 = 340.56,
too much; n = 125: 250 + 77.5 = 327.5 <= 328.8. So **125 chunks** beyond the first 81 (an area about 14 chunks across).
The 126th needs T(125) = 2 x (1 + 125/200) = 3.25 more points; 1.3 are carried.

**Which chunk is next.** Among neutral chunks in the settlement's region that touch its border (4-neighbours), the
highest score:

    score(c) = 1.0 x R(c) - 0.6 x K(c) - 1.0 x d(c) / 16 + 0.8 x G(c)
    R = resource value of c's terrain rule (0..1, region_gen/resources)
    K = c's terrain cost / the highest land cost in terrain_costs (0..1)
    d = straight distance from the Town Hall chunk, in chunks
    G = concave fill = clamp((owned 8-neighbours - 3) / 5, 0, 1)
    ties: lower chunk key

*Worked example.* Chunk X: timber 0.6, cost 1.5 of 10 (K 0.15), 9 chunks out, 5 owned neighbours (G 0.4):
0.6 - 0.09 - 0.5625 + 0.32 = **0.2675**. Chunk Y: farmland 0.2, cost 1.0 (K 0.10), 7 chunks out, 3 owned neighbours
(G 0): 0.2 - 0.06 - 0.4375 + 0 = **-0.2975**. X is taken first although it is farther: it fills a gap and has timber.

**Region limit.** Culture never acquires a chunk outside the settlement's region. Once no neutral chunk of the region
touches the border (the region is full, or the rest is held by others), the day's culture becomes *surplus*: it adds to
the settlement's cultural pressure (section 4.1) instead.

### 2.3 Buying chunks

The player and AI factions can buy a neutral chunk of their own region that touches the border, within `buyRadius` (6
chunks, Chebyshev) of the Town Hall chunk; farther chunks come only from culture (spec 2.3):

    price(c) = ceil(p0 x (1 + d / 4)^2 x (1 + N / 400))     p0 = 2 emeralds; d = Chebyshev distance (chunks); N = chunks owned

*Worked example.* d = 5, N = 200: 2 x 2.25^2 x 1.5 = 15.19, so **16 emeralds**. d = 6, N = 500: 2 x 2.5^2 x 2.25 = 28.13,
so **29**.

Payment comes from the faction treasury of 06 (the player's Treasury for Scott; the AI treasury for AI factions) through
the same debit the Economy module uses for other faction costs; which call, Phase 2 checks (R-V8). AI factions buy when
a chunk's score is above 0.5 and the price is under 10% of their treasury. A bought chunk counts in N but not in n.

### 2.4 As built (Phase 2 part 2, 0.113.0-overhaul4, PR #140): culture borders and the move from 03

**Switch.** Borders run in a dimension while `overhaul.regions` and the new `overhaul.borders.enabled` (default true) are
on and Territory 03 (`territory.enabled`) is on. The system property `colonynations.overhaul.cultureBorders=false` turns them
off (the GameTest server sets it, D-V28). Config section `borders` in `colonynations-overhaul-server.toml`:
`initialRing` 4 (1 to 12), `outpostRing` 2 (0 to 8), `maxChunksPerDay` 24 (1 to 256).

**03 keeps running underneath (code survey 1.2).** `territory/TerritoryEngine` gains an owner source
(`TerritoryEngine.OwnerSource`, `setOwnerSource`): while one is set, each evaluation is a time-sliced
`territory/OwnerWriteJob` (same slice size as `OwnershipJob`) that copies the source's owner of every chunk into
`TerritoryMap`, clears contested flags, runners-up and pending changes, and reports changed regions to 03's adjacency
counts. Every reader of `ownerAt` (trespass, entry toasts, adjacency, outposts' border checks, the map layer, the economy)
reads borders unchanged. 03's influence fields keep running, because its terrain cache, `CapitalPath` and the outposts'
site search read them. With the source removed, 03's influence model decides again at the next evaluation.

**The borders (pure package `overhaul/border`).** `BorderMap` is the owner source of one dimension: one `BorderRecord` per
standing settlement (saved in `WorldState.overhaul.borders`, record version 1, save schema unchanged): its chunks in its
region (`chunks`) and its overflow chunks (`overflow`), each a sorted, delta-coded set (`ChunkSetCodec`, Base64), culture
points carried, chunks acquired by culture (`acquired`, the n of 2.2), surplus, last culture and day, and whether the
first claim was made. A chunk belongs to one border at a time; a chunk forced into a border (a settlement's own chunk, a
colony claim) is taken from any other border that held it.

- *First claim (2.1).* A settlement holding its region (`RegionRules.holder`) waits until every chunk within ring + 12
  chunks has its region generated (it asks the region thread for those cells), then takes the ring's neutral chunks of
  its region and replaces every other ring chunk by the nearest neutral chunk of its region (squared distance, then
  lower chunk key), so the count stays 81 where the region has room. Ring = max(`initialRing`, MineColonies'
  `initialColonySize`). A settlement that does not hold its region (a second town in a region from before regions, see
  15 below) and an outpost (ring `outpostRing`, 5 x 5 chunks) take the ring's neutral chunks as overflow chunks and
  never grow (D-V26). A cell whose generation failed counts as generated with no region, so nothing waits forever.
- *Growth (2.2).* Once a day per region holder, with C(s) from what other modules know: temple levels (07's real
  temples, else the simulated town's `cn_temple` building records), a festival custom kept today (07), core buildings
  above level 0 standing in the settlement in any faction's capital record (a lost capital's and a captured one's
  included, as the Capitals thread advised; `CoreBuildings.inCapital`) and the Monument (core type `monument`), luxury
  workshops (08's capital hut `luxury_workshop` at level 1 or more in a real colony; a simulated town has none),
  happiness H (a loaded real colony's mean citizen happiness, else morale / 10), faction capital (+3). The Culture and Faith
  governors' factors came with Phase 3 part 4 (6.3; R-V24). R and K of the score read 03's terrain cache (D-V25). Every number of 2.2 is data in `region_gen/culture.json` (generated by
  `tools/textgen/overhaul.py`, checked by `tools/validate_data.py`): weights, thresholds, score weights and
  `ruleResources`, one R per terrain rule. Unit tests reproduce both worked examples of 2.2 exactly (10.96 a day; 125
  chunks in 30 days with 1.3 carried; scores 0.2675 and -0.2975).
- *Region limit.* Growth looks only at neutral chunks of the holder's own region that touch its border; with none left,
  the day's culture is surplus. Overflow chunks are never grown from.
- *Changes of hands.* A settlement's border follows its faction (capture, cession); a settlement that is gone or a ruin
  releases its chunks.

**Server (`overhaul/server/BorderService`, run inside the overhaul's tick and budget).** Per dimension: first the move
from 03 (below); then at each new day every standing settlement is queued, and every 200 ticks new settlements, ones
whose first claim waits, faction changes and colony claims are queued; the queue is worked within the module's tick
budget, and when it empties with changes, 03's engine is asked to evaluate (write) again. Colony claims come from 03's
own claim grid (what MineColonies claimed, read as chunks load and at dawn).

**The move from 03 (section 15, steps 1, 3 and 6 built).** Once per dimension, the first time borders run there:
1. Wait until the region cells of every settlement and of every chunk 03 gives a faction are generated (asked for; tried
   again every 100 ticks).
2. Copy 03's territory once to its own saved file `colonynations_territory_v1_bak.dat` in the dimension's data folder
   (`TerritoryBackupSavedData`; 15 named `colonynations_territory.v1.bak`, the save system needs a `.dat` name).
3. Every chunk 03 gives faction F goes to F's settlement holding the region it lies in, else to F's nearest settlement
   as an overflow chunk; then each settlement's own chunk is forced in. Contested chunks go to 03's owner.
4. The migration record (`WorldState.overhaul.migrations`) keeps chunks per faction before and after, overflow per
   faction and any chunk that would be lost (a faction with no settlement in the dimension). Any loss: status `failed`,
   03 keeps running there, the log names the chunks (first 64 kept), and the move is tried again the next day or at once
   with `/colonynations overhaul migrate retry`. Otherwise status `done`, the borders replace 03's model and the log says
   how many chunks were kept and how many became overflow.
Step 2 of 15 (existing settlements as fixed region sites, D-V16) is not built (R-V22); steps 4 and 5 belong to Phases 3
and 5. Switching borders off and on again reuses the saved borders without a second move (D-V29, R-V25).

**Commands (14.5).** `/colonynations overhaul border` names the settlement whose border holds the caller's chunk, whether
the chunk is inside its region or overflow, and the border's chunks in and outside its region, last culture, points
carried, next threshold, chunks acquired by culture and surplus;
`overhaul migrate` shows the dimension's move (status, before and after per faction, overflow, missing chunks);
`overhaul migrate retry` tries a failed move at once; `overhaul perf` adds a line per dimension (settlements updated,
chunks taken by culture, queue).

**Tests.** Pure `BorderTest` (15: both worked examples, 30 days of growth inside one region, the first claim across a
region edge made up inside, colony claims inside and outside the region, a claim taken from a neighbour, an outpost's
ring, a full region turning culture into surplus, waiting for cells, release and reload from the saved strings, a
capture, the 412 = 412 migration of 15 with 17 overflow chunks, a faction with no settlement failing the move, the
chunk set codec) and `OwnerWriteJobTest` (2). GameTest `BorderGameTests` (batch `colonynations_borders`, the nether,
D-V28): two towns get land from 03, borders are switched on, every chunk 03 gave is kept and 03's owner map then equals
the borders; a third town's first claim with two colony claims (one beyond the ring in its region, one next door as
overflow); three days of culture 100 keep every border inside its region; no border update tick over 5 ms (times the
runner factor).


### 2.5 As built (Phase 2 part 3, 0.115.0-overhaul5): buying chunks

**Which chunks (pure `overhaul/border/Purchase`, `BorderMap.canBuy`).** A settlement may buy a chunk when, in this order:
it has made its first claim (else `no_border`); it holds its region and is not an outpost (`not_holder`, D-V26); the
chunk is neutral (`held`); its region cell is generated (`not_generated`, and the cell is asked for); it lies in the
settlement's region (`other_region`); it is at most `buyRadius` chunks (Chebyshev) from the Town Hall chunk
(`too_far`); and one of its four sides touches a chunk of the border inside the region (`not_touching`).

**Price.** `price = ceil(buyBase x (1 + d / buyDistanceScale)^2 x (1 + N / buyOwnedScale))` with N = every chunk the
settlement holds, overflow included (D-V31). The numbers are data in `region_gen/culture.json` (`buyBase` 2,
`buyDistanceScale` 4, `buyOwnedScale` 400, `buyRadius` 6, `aiBuyScore` 0.5, `aiBuyFundsShare` 0.1, `aiBuysPerDay` 1;
generated by `tools/textgen/overhaul.py`). `PurchaseTest` reproduces both worked examples of 2.3 (16 and 29); just
outside a 9 x 9 first claim a chunk costs 13. A bought chunk joins the border inside its region, counts in N (the next
price) and is counted in `BorderRecord.bought`, never in `acquired` (n, the culture thresholds).

**AI factions.** When a settlement's culture day has run (`BorderService` daily update), an AI faction that is not
ended buys up to `aiBuysPerDay` chunks for it (D-V32): the chunk the settlement may buy whose growth score (2.2) is
above `aiBuyScore` and whose price is under `aiBuyFundsShare` of `Treasury.funds`, the highest score first, then the
lower chunk key (`BorderMap.offer`). It pays through `Treasury.spend(..., Category.LAND)` (the Emerald Economy
thread's recipe: funds checked first, the full amount asserted). On flat land of average resources (score about 0.13 at
5 chunks) nothing is bought; a chunk scores above 0.5 only on rich land near the hall (R-V26).

**Players.** The faction's Sovereign or a Lord (`Outposts.mayCharter`, D-V33) buys with
`/colonynations overhaul buy` (the chunk they stand in) or the Realm Ledger page `settlements/settlement` (below). The
settlement bought for is the faction's settlement whose border inside its region touches the chunk (lowest id), else
its nearest standing settlement (`BorderService.buyerFor`). Payment is whole emeralds from the inventory first, then
the faction's treasury storage at its capital (`EconomyService.treasuryStorage()`, the Treasury hut when spec 08 set
it); all or nothing: a purchase that cannot be paid in full puts back what it took in the player's inventory and
changes nothing (D-V34). The money is booked with `MoneyLedger.playerSpent(state, faction, price, LAND, day, note)`
(new, in the Economy package with that thread's agreement): created and destroyed at once so the money supply's
drift stays 0, and shown as money out under "land" in the faction's books; then `EconomyService.countNow`.
`Category.LAND` ("land bought") is new, saved by id after RELIGION. Config `overhaul.borders.buying` (true) switches
buying off for both.

**Where players see it.** `/colonynations overhaul border` on a neutral chunk names the settlement that would buy it
and the price, or why not; `overhaul perf` counts chunks bought. Realm Ledger page `settlements/settlement` (chapter
Settlements, parent its cover, module `overhaul`, `overhaul/ledger/SettlementPage`): without a settlement, a link per
own settlement with its chunk count; with one, its region, border (chunks in and outside the region), culture (last
day, points towards the next chunk and its cost, chunks by culture and bought), surplus, and the chunk the reader
stands in: who holds it, else its price with a "Buy" action (Sovereign or Lord) or the reason it cannot be bought.
The action is `buy:<x>:<z>` and is checked again on the server.

**Tests.** Pure `PurchaseTest` (9): the price's worked examples; the shipped culture file holds the defaults; every
verdict; a cell not generated is asked for; a bought chunk counts in N, not n (the same culture takes the same number
of chunks with or without it) and survives a reload; the AI rule and its pick on rich and poor land; a player purchase
keeps the drift 0 and shows in the books; an AI purchase is a treasury spend. GameTest `BorderGameTests` stage BUY
(after town C's first claim): a stranger is refused for rank, a town's own chunk as held, a Sovereign buys the first
chunk for sale with emeralds from the inventory (inside the border, 1 bought, "land" in the books), and a purchase one
emerald short takes nothing; when every test town's region is already full the purchase is left to the unit tests and
the log says so.

---

## 3. Settlement hierarchy

### 3.1 Site tiers

Today's tiers (Hamlet, Village, Town, City: `settlement/SettlementTier`) measure size and stay. Spec 10's tiers are a
second field, `siteTier`, set from where the settlement stands (D-V6):

| siteTier | When | Walls | Hut cap (starting) | Special |
|---|---|---|---|---|
| FACTION_CAPITAL | the faction's capital (08) | yes | none, plus 08's core buildings | leader, Palace, Envoy Hall (08's "Embassy"), Treasury |
| PROVINCE_CAPITAL | stands in its province's capital region | yes | none | issues Provincial Decrees (section 7); seat of the province governor |
| MINOR | stands in any other region | no (unlocked by the Public Works decree) | 15 huts | lower defence (guard huts count against the cap) |
| OUTPOST | 05's outposts | yes (05's auto wall) | 3 huts (05) | provisional claim (3.2) |

- Huts are counted as Outposts count them (`outpost/Outposts.counts`: not the Town Hall, a child building, a postbox or
  a stash). Caps are data (`settlement_tiers/`).
- **Enforcement** reuses Outposts' method (ground truth item 3): `PLACE_HUTS` switched off for every rank at the cap,
  checked by MineColonies before any block changes by hand or build tool; a hut that still gets in is taken down one
  tick after `BuildingAddedModEvent` and the item returned; simulated towns are capped in `BuildPlanner`. A colony owned
  by Scott himself is only stopped by the one-tick undo (the Owner rank can switch `PLACE_HUTS` back on). A hut picked
  up and placed again arrives at its old level without a work order (`MC:core/placementhandlers/main/SurvivalHandler.java:195-211`),
  so the cap counts huts at `BuildingAddedModEvent`, not work orders.
- **Fairness and the player** (spec open decision): caps apply to the player's settlements too, with world setting
  `playerSettlementCaps` (default true) to lift them for the player. Scott's own colony is his faction's capital (his
  first settlement) and has no cap; the cap reaches his later settlements (outposts, chartered or captured towns).
- **Existing towns over the cap** are kept as they are (Rule 6): no hut is removed; new huts wait until the count is
  under the cap.
- **Walls.** AI province capitals get a wall from Outposts' wall code (05 wall styles per government) when they reach
  Town size; the player's are optional, as all of Scott's building is.
- **No upgrade between site tiers** (spec 3.1): the site decides. If the faction capital is lost, 08's transfer order
  applies, preferring a held province capital (08 `Factions.nextCapital` gets that preference; Capitals thread asked
  first, as agreed).

### 3.2 Outposts

- An outpost in a neutral region places a **provisional claim** on it (saved on the region: faction, outpost id, day).
  Other factions see the region as claimed; an AI faction does not plan a town there, and a faction (Scott's included)
  that founds a settlement there gives the claimant a grievance (section 8.4, "settled a claimed region"). The claim
  becomes ownership when the claimant founds the region's settlement, and ends when the outpost is lost or abandoned.
- An outpost in a foreign region projects cultural pressure (section 4.1, as a settlement of 10 people) and is a staging
  point, as in 05.
- Outposts keep every rule of 05, including its 30-chunk `outposts.maxDistanceChunks`. Scott's expansion border
  applies only while `regions` is off (D-V17, section 17).

### 3.3 As built (Phase 3 part 1, 0.117.0-overhaul6): site tiers and hut caps

- **Tier** (pure `overhaul/tier/SiteTiers.of`): null without a faction, for a ruin, or where no region stands (regions
  off, a cell not generated, open sea); else OUTPOST for 05's outposts, FACTION_CAPITAL for the faction's capital
  (`Nation.capital`, wherever it stands), PROVINCE_CAPITAL for the holder (`RegionRules.holder`, design 1.2) of its
  province's capital region, MINOR for any other. Read live, never saved: a captured town, a moved capital or a new
  holder changes the tier on the next count.
- **Data** `settlement_tiers/<tier>.json` (from `tools/textgen/overhaul.py`, schema `settlement_tier.schema.json`,
  `data/SettlementTierDef`): faction_capital and province_capital no cap (-1), minor 15, outpost -1 (05's own cap, 3, stays
  in force); `walls` true for the capitals and outposts (used by part 2). Validator `tier_checks`: exactly the four tiers,
  a lang name each, a cap of -1 or at least 1, outposts -1. A missing minor file falls back to 15 (`SiteTiers.MINOR_CAP`).
- **Cap** (`SiteTiers.cap`): -1 with tiers off, no tier, an outpost, a capital of either kind, or a player's faction while
  `playerSettlementCaps` is off. Huts are counted as outposts count them (`Outposts.counts`).
- **AI towns** (D-V35): `BuildPlanner.siteCap(cap)`, set by `WorldSim.catchUp` from `SiteTiers.capNow`, stops a new
  counted hut at the cap; upgrades go on. A town already over the cap keeps every hut. AI colonies are never undone
  on the server, so a town pasted at materialization with more huts than the cap (saved before this part) stays whole.
- **Players' settlements** (server `overhaul/server/TierCapService`, ticked by `RegionService.tick` after the borders):
  REAL settlements of a player's faction with a cap. At the cap every rank holding `PLACE_HUTS` has it switched off and
  remembered in `OverhaulRecord.placeHutsOff` (by settlement id; additive, record version 1, schema 2); below it, or when
  the cap goes (tier change, tiers or regions off), exactly those ranks get it back. Unlike outposts, Officer is not
  switched on (D-V36). Counted after each `BuildingAddedModEvent` / `BuildingRemovedModEvent` (subscribed from the
  module's common setup, `TierCapService.registerHooks`, so `MineColoniesHooks` is unedited), at start and once a minute.
  One tick after a counted hut entered with the count above the cap it is taken down and its item given back to the
  nearest member within 64 blocks or dropped (config `undoExtraHuts`; Outposts' undo, D-V37). Members are told when the
  settlement reaches its cap, falls below it or loses it (`colonynations.overhaul.tier.full|open|lifted`), and why a hut
  was taken down (`.undo`).
- **Config** `overhaul.tiers`: `enabled` (true), `playerSettlementCaps` (true), `undoExtraHuts` (true). Off (or regions
  off): `TierCapService.off` gives every remembered permission back once; the uninstall path is to switch it off and load
  the world once.
- **Shown**: `/colonynations overhaul tier` (each standing settlement of the caller's region: tier, counted huts, cap) and
  a line on the Realm Ledger's `settlements/settlement` page ("Site tier: minor settlement; 12 of 15 huts").
- **Not in this part**: walls of AI province capitals at Town size (part 2, `walls` in the data); the capital transfer
  preferring a held province capital (08 `Factions.nextCapital`, asked of the Capitals thread first); Public Works decree
  (Phase 4).
- **Tests**: `SiteTiersTest` (5: tiers from the strip of RegionRulesTest with two provinces, caps from the shipped data and
  `playerSettlementCaps`, the full and over-cap rule with HutCap's permission plan, the AI planner stops at 15 while the
  same town grows past it uncapped, remembered ranks after a save); GameTest `TierGameTests#theBuildingCapIsEnforcedPerTier`
  (batch `colonynations_tier`, X 830000, Z -60000; tiers from the hook `SiteTiers.testTiers`, D-V38).

### 3.4 As built (Phase 3 part 5a, 0.121.0-overhaul9): walls of AI capitals

3.1 gives walls to both capital tiers and says AI province capitals get one "from Outposts' wall code (05 wall styles
per government) when they reach Town size". Part 5a does this for towns Colony Nations simulates; part 5b pastes the
blocks into AI capitals that are real colonies (D-V54, R-V42).

- **Who** (`overhaul/tier/CapitalWalls.maxLevel`): a standing settlement of an AI faction, Free Cities included, that
  is not an outpost (05 keeps its own walls) and not player-owned, of size Town or City, whose site tier's
  `settlement_tiers/` file has `walls` and `wallMaxLevel` above 0. Shipped data (`tools/textgen/overhaul.py`, game
  balance, D-V55): `faction_capital` level 3 (05's towers), `province_capital` level 2 (05's stone wall), both
  `wallPiecesPerDay` 4; `minor` and `outpost` 0. Schema and validator: a level above 0 needs `walls` and at least one
  piece a day; the outpost tier's level is 0. Off with config `overhaul.tiers.capitalWalls` (default true), with the
  tiers (`overhaul.tiers.enabled`) or with regions.
- **Plan** (`CapitalWalls.plan`): 05's `WallPlanner` on flat ground at the town's height. A simulated town's buildings
  have no positions, so the planner gets a nominal square of side 2 x radius in 5-block cells (at least 4, at most 36
  cells), one cell of margin and the loop outside it: a grid of 8 to 40 cells (D-V54). The gate faces the faction
  capital when that stands in the same dimension, else south (05's default); `gateTarget` "capital" or "none". The plan
  is made once, the first day walls apply, at most one new plan a server tick (`planBudget`, R-V44).
- **Raising** (`CapitalWalls.decide`): 05's AI rule (D-O54) up to the tier's level: one level at a time, when nothing
  is being raised and the funds cover 05's reserve (1, 2, 2) x the fee. The fee is 05's (10, 25, 40) x the loop's
  length over 36 cells (05's worked-example outpost, outposts design 7.5), at least x 1, paid from the treasury through
  `Treasury.spend` with `Category.CONSTRUCTION`.
- **Building** (`CapitalWalls.build`): `wallPiecesPerDay` pieces a simulated day in 05's build order, each paid from
  the town's stock with the pinned style level's materials (05's `WallBuild.simulateDay`, called until the tier's number
  of pieces or the stock runs out). The style is pinned as 05's D-O105 pins it, so a reform or a capture does not change
  a standing wall's look.
- **Rating** (`CapitalWalls.rate`): 05's rating (outposts design 7.8) with the town's guards (`WallDay.guards`), its
  morale and readiness 1, added to `Settlement.defense` each simulated day by `WorldSim.catchUp` (the tier is read once a
  catch-up; outposts keep `WallDay.day`). `Wars.power` reads that defence. A town that is no longer a walled capital (a
  lost site tier, a capture, a fall below Town size) keeps its wall and rating; nothing more is raised (D-V56).
- **Record**: `overhaul/tier/CapitalWallRecord` in `OverhaulRecord.walls` by settlement id (additive, record version 1,
  schema 2): the plan with each piece's built level, the level being raised, the level, the pinned style, the rating,
  the radius it was planned for and the overhaul day.
- **Shown**: a line on the Realm Ledger's `settlements/settlement` page and under the settlement's row of
  `/colonynations overhaul tier` ("Wall: being raised to stone wall, 40 of 92 pieces built; defence +3.20", "Wall: stone
  wall; defence +6.40", "Wall: planned around the town (92 pieces), none built yet").
- **Capital transfer** (3.1, D-V57): while site tiers are on, `Factions.nextCapital` (02/08) first tries the faction's
  free full settlements that hold their province capital (`SiteTiers.provinceCapital` through the hook
  `Factions.preferredCapital`, set each tick by `TierCapService`, cleared at stop and with tiers off), in 08's order
  (`Capitals.best` with the same old capital); then 08's four groups unchanged. An occupied province capital waits
  behind every free town; outposts still come last (05's D-O19). Agreed with the Capitals and Outposts threads.
- **Worked example** (a Town of radius 48 at the faction capital, morale 60, no guards, valeborn style): grid 24 x 24
  cells, 92 loop pieces, 12 tower slots, one gate. Fees 25.56, 63.89 and 102.22 emeralds (x 92 / 36). The palisade takes
  23 days (4 pieces a day) and 552 wood, the stone wall 23 days and 1,104 stone, the towers 3 days and 360 stone with 72
  wood. Rating 4 x 0.8 = 3.20 with the palisade, 8 x 0.8 = 6.40 with the stone wall, (8 + 1.5 x 12) x 0.8 = 20.80 with
  the towers. Radius 32, 64 and 96 give 68, 116 and 156 pieces. The planner took 2.5 to 15 ms a plan in the sandbox
  (the first, cold, the slowest).
- **Tests**: `CapitalWallsTest` (8: who raises walls; the plan's size, gate and fee; an AI capital pays, builds and is
  rated day by day up to towers; a province capital stops at the stone wall and keeps 05's reserve; a town that stops
  being a capital keeps its wall, one plan per tick; `WorldSim` adds the rating; a lost capital passes to a held province
  capital first, not to an occupied one; the record after a save). `CapitalsTest` unchanged and green. No GameTest:
  nothing in this part reaches the world.

### 3.5 As built (Phase 3 part 5b, 0.121.0-overhaul9): walls of AI capitals on real ground

Part 5b places the wall of an AI capital that is a real colony (materialized, a player nearby) in the world, the way 05
places a simulated AI outpost's wall (outposts design 7.6, 7.9; D-O60). The code is `overhaul/server/CapitalWallWorks`,
ticked by `RegionService` while the site tiers run, after `TierCapService`; it copies 05's server steps
(`OutpostWalls.Job.read`, `OutpostWallWorks` paste and `Tracked`) into this module at the Outposts thread's wish, so
05's files are unchanged (D-V58).

- **Which**: every 100 ticks each `OverhaulRecord.walls` entry whose settlement is REAL, not player-owned, of a living
  AI faction, with its colony and level loaded. A player's capital is never touched.
- **Plan on real ground**: a plan made in simulation (`real` false) is planned again around the colony: the footprint is
  the box of every building's corners (`IBuilding#getCorners`; a building without corners 7 blocks each way, 05's D-O42)
  and the colony centre 7 blocks each way, 3 cells of margin on each side (the planner's margin, the loop and one spare),
  square, in 5-block cells. Wider than 40 cells (200 blocks) it is too large for the planner's grid: the simulated plan
  is kept and never pasted (05's `KEPT`, D-V59). Only when every chunk of the footprint is loaded (`getChunkNow`, never
  loads one) a job reads one chunk a tick as 05 does (ground through trees, fluid depth, outside the colony's claim or a
  block entity that is not a hut blocked), then runs 05's planner in 300 microsecond slices; one job at a time. The gate
  faces the faction capital (a faction capital: its nearest other settlement in the dimension).
- **Keeping the level** (05's `WallPlace.carry`): the new plan keeps every level the simulation finished. If the real
  ground gives no plan that holds it, the simulated plan is kept and never pasted (D-O60's rule). A real plan with
  nothing built is planned again when the colony's buildings change (`buildingsHash`); a level being raised goes on on
  the new plan (its fee was paid; pieces built towards it on the old plan are not carried).
- **Paste**: pieces the simulation built that do not stand yet (`WallPlace.toPlace`) are pasted one at a time with
  Structurize's `CreativeStructureHandler` and `PlaceStructureOperation` on `Manager.addToQueue`, in the pinned style,
  on cells whose chunks are loaded; a paste not done in 2,400 ticks is tried again later. The simulation keeps building
  (`CapitalWalls.build` from `WorldSim` while no player is near), and each new piece is pasted the next time the town is
  loaded. Nothing is charged twice: the simulation paid the materials.
- **Log**: "[colonynations] capital <name>: wall planned on real terrain, ..." and "... wall piece N pasted at level L
  (K still to paste)"; "no wall plan on real terrain (<reason>); the simulated plan is kept and not pasted".
- **Not built**: no wall check or self-repair for capitals (05's D-O62 dawn check); a broken piece stays broken and
  still counts in the rating (R-V46). AI towns' own construction knows nothing of the wall (R-V45).
- **Tests**: GameTest `CapitalWallGameTests#anAiCapitalsWallIsPlannedOnRealGroundAndPasted` (batch
  `colonynations_capitalwall`, X 890000, Z -60000): an AI faction ("cnw_ai", its faction capital an abstract town 800
  blocks east) holds a real colony with four huts 12 blocks from its centre and a palisade built in simulation; the
  wall is planned again on real ground (closed, every hut inside, palisade carried, gate facing east towards the
  capital), four pieces are pasted and stand, and it stops between pastes. The test checks only this town every tick
  (`CapitalWallWorks.testOnly`) and sleeps 25 ms a tick while it waits.

---

## 4. Allegiance (per settlement)

### 4.1 The formula

Range 0..100, starting at 70 for a new settlement (40 after a capture). Each day:

    A* = clamp(50 + F_same + F_cap + F_gov + F_hap + F_gar + F_rel + F_conn - P_foreign - F_conq, 0, 100)
    A  <- A + clamp(0.15 x (A* - A), -4, +4)

| Term | Formula (starting values) | Range |
|---|---|---|
| F_same | 0.15 x sum over own settlements j within 64 chunks of pop_j / (1 + d_j / 16) | 0..20 |
| F_cap | 15 x max(0, 1 - d_cap / 96) for the faction capital; 8 x max(0, 1 - d_pc / 64) for the province capital, if different | 0..23 |
| F_gov | +10 with a governor over this settlement or its province | 0..10 |
| F_hap | 2 x (H - 5), H = happiness 0..10 (MineColonies `IColony#getOverallHappiness()`, checked for NaN; simulated: morale / 10) | -10..+10 |
| F_gar | min(10, 2 x guards) | 0..10 |
| F_rel | 10 x (2 x share - 1), share = population share of the faction's state religion (07) | -10..+10 |
| F_conn | 5 x C, C = network connectivity (02); -15 instead when cut off | -15..+5 |
| P_foreign | 0.15 x sum over foreign settlements and outposts k within 64 chunks of pressure_k / (1 + d_k / 16) | 0..30 |
| F_conq | 25 x (1 - days since capture / 30), 0 after 30 days | 0..25 |

pressure_k = pop_k + 5 x surplus culture a day of k (section 2.2); an outpost counts as 10 people. Distances are straight
lines in chunks between Town Halls. The faction capital itself skips F_same and F_cap and is floored at 30 (D-V8: a
faction does not lose its seat to Allegiance; war takes capitals).

*Worked example.* A minor settlement of 30 people. Own capital (80 people) 40 chunks away: 80 / 3.5 = 22.86; own village
(20 people) 24 chunks away: 20 / 2.5 = 8.0; F_same = 0.15 x 30.86 = **4.63**. F_cap = 15 x (1 - 40/96) = **8.75** (the
capital is also the province capital). No governor: **0**. Happiness 6.2: F_hap = **2.4**. 2 guards: **4**. 80% state
religion: F_rel = 10 x 0.6 = **6**. Connectivity 0.7: **3.5**. A foreign city of 120 people 20 chunks away, no surplus:
P_foreign = 0.15 x 120 / 2.25 = **8.0**. Not conquered: **0**.
A* = 50 + 4.63 + 8.75 + 0 + 2.4 + 4 + 6 + 3.5 - 8.0 - 0 = **71.28**. From A = 55: A moves by min(4, 0.15 x 16.28 = 2.44) to **57.44**.

### 4.2 Collapse: a Free City

When A reaches 0 at the daily update, the settlement rebels and becomes a **Free City**, a minor faction (section 9):
it leaves its faction with its region and borders, keeps its people, buildings and stock, takes a government drawn as
for new minor factions (section 9.1) and starts at A = 60 toward itself. Its old faction gets a "lost to rebellion"
casus belli (reconquest, section 8.4).

- A Free City later joins the faction whose pressure on it is highest if that pressure is at least 1.5 x the next
  faction's and above 10 for `freeCityJoinDays` (20) days in a row; or it can be taken by war.
- **Scott's own colonies** (owned by Scott's player account) never become Free Cities by default, because the change
  of owner would remove him from his colony entirely (ground truth item 5). At 0 they suffer the rebellion event of
  section 5.2 instead. World setting `playerFreeCities` (default false) turns the real thing on for his other
  settlements (those owned by his faction's FakePlayer). Q-V4.
- A REAL AI colony that becomes a Free City changes owner with `IPermissions#setOwner` to the new minor faction's
  FakePlayer, as `core/OutpostFates.handOver` does for outposts (ground truth item 5, GameTested for outposts).

### 4.3 As built (Phase 3 part 2, 0.118.0-overhaul7): Allegiance and Free Cities

- **Clock** (`overhaul/OverhaulClock`, D-V15, D-V113): the overworld's day time / 24000 (game time until D-V113), set by
  `RegionService.tick` each tick;
  -1 before the first tick. The day's update runs once when the clock passes `OverhaulRecord.orderDay`.
- **Who has an Allegiance** (`OrderDay.counts`): a standing settlement of a living faction that is not an outpost (05
  keeps its own supply, morale and surrender rules, D-V40). Saved per settlement in `OverhaulRecord.orders`
  (`overhaul/order/OrderRecord`: allegiance, target, day, captured, rebelUntil, rebelled; additive, record version 1,
  schema 2). A settlement without a record starts at 70; a record whose settlement no longer counts is dropped.
- **Terms** (pure `overhaul/order/Allegiance.terms`) exactly as 4.1, with these sources: F_same and P_foreign over the
  save's settlements in the same dimension (ruins left out; an outpost presses as 10 people; surplus culture is
  `BorderRecord.lastSurplus`, the culture a full region could not spend that day, set by `BorderMap.grow`); F_cap from
  `Nation.capital` and the province capital's holder (`RegionRules.holder`, through the dimension's region store; no
  store, no province term); F_gov from governors (built in part 4, 6.3); F_hap from MineColonies' `IColony#getOverallHappiness`
  for a REAL colony (NaN read as the simulated value), else `Settlement.morale / 10`; F_gar from the colony's guards
  (`IJob#isGuard`, `OutpostWallWorks.guards`) or `WallDay.guards` for a simulated town; F_rel from 07's composition
  (unknown: 0); F_conn from `Settlement.cutOff` and `Settlement.connectivity` (unknown: 0); F_conq from
  `OrderRecord.captured`. A cession (`Cession.LISTENERS`) sets Allegiance 40 and the capture day. Values are rounded to
  2 places; the worked example of 4.1 gives 71.28 and 57.44 in `AllegianceTest`.
- **At 0** (`OrderDay.run`, settlements in id order, then the Free Cities): an AI faction's settlement (not its capital,
  ABSTRACT or REAL) becomes a Free City (`FreeCities.form`): a new `Nation` of kind AI with `minor` set (D-V39), the old
  faction's culture, the town's name and leader (else a culture name), two personalities as `Founding` gives, a
  government drawn from `FreeCities.GOVERNMENTS` (Mining Free Town, Clan Chiefdom, Holy Lordship; 9.1) set up by
  `Governments.setUp`, a colour away from its neighbours; the town moves with its people, buildings, stock, culture
  border and region (`Factions.moveSettlement`; the region follows its holder); FOUNDED and the old faction's history
  line `free_city`; whoever knew the old faction knows the Free City, and the two have met. Allegiance 60. A player's
  faction's settlement does this only with `playerFreeCities` on and when the faction's FakePlayer owns its colony, never
  one the player's own account owns (`FreeCities.factionHeld`, read by `OrderService`; a simulated town has no owner and
  may); otherwise it rebels
  (D-V40): no output for `rebellionDays` (3) and Allegiance -20, at most once in `rebellionCooldown` (20) days. The
  output stop itself is Public Order's (section 5.2): built in part 3 (5.3, `PublicOrder.outputFactor`).
- **The join rule** (`FreeCities.joinDay`, `MinorRecord` in `OverhaulRecord.minors`): each day once
  (`MinorRecord.countedDay`), the faction pressing hardest (`Allegiance.pressureByFaction`: 0.15 x pressure / (1 + d /
  16) over its standing settlements and outposts within 64 chunks) is the candidate when above 10 and at least 1.5 x
  the next; after `freeCityJoinDays` (20) days in a row the town joins it, if it is an AI faction (D-V41), and the minor
  faction ends (`Factions.checkCapitals`); Allegiance 70.
- **Server** (`overhaul/server/OrderService`, ticked by `RegionService.tick` after the tier caps): measures REAL
  colonies, runs the pure day, posts the faction changes, hands a REAL colony that became a Free City or joined a
  faction to the new faction's FakePlayer (owner set, every other player taken off, granted and Hostile ranks cleared,
  ranks written again; as `OutpostFates.handOver`), logs `[colonynations] allegiance: ...` and tells online players
  who know the faction (`colonynations.overhaul.allegiance.free_city|joined|rebellion`).
- **Minor factions found nothing**: `Founding.joinable`, `AiSites` (`skip_minor`), `CapitalKit.applies` and
  `SiteTiers` (never FACTION_CAPITAL) leave them out.
- **Config** `overhaul.allegiance`: `enabled` (true), `playerFreeCities` (false), `freeCityJoinDays` (20),
  `rebellionDays` (3), `rebellionCooldown` (20). Off (or regions off): nothing moves, saved values stay.
- **Shown**: `/colonynations overhaul allegiance` (standing settlements within 64 chunks of the caller, nearest first:
  Allegiance, target and the terms; a Free City's join candidate and days; a rebellion) and a line on the Realm
  Ledger's `settlements/settlement` page.
- **Not in this part**: the old faction's "lost to rebellion" casus belli (section 8.4, Phase 5); a war taking a Free
  City back (Phase 5, as any settlement); minor factions placed at world generation and their envoys (Phase 6);
  governors (section 6; built in part 4, 6.3).
- **Tests**: `AllegianceTest` (8: the worked example of 4.1; the capital's floor; capture weight over 30 days; an AI
  town at 0 becomes a Free City; a player's colony rebels once in 20 days; the join rule after 20 days, never to a
  player's faction, a day run twice counted once; minor factions found nothing; a save round trip); GameTest
  `AllegianceGameTests#allegianceCollapseCreatesAFreeCity` (batch `colonynations_allegiance`, X 850000, Z -60000: a
  REAL AI colony at 0 becomes a Free City, its colony goes to the Free City's FakePlayer, then joins the neighbour
  pressing hardest and goes to that faction's FakePlayer; inputs pinned through `OrderService.testInputs`).

---

## 5. Public Order (per province)

### 5.1 The formula

Each settlement s has an order value O(s), -100..+100; a province's Public Order is the population-weighted mean of its
settlements' O (spec 4.2). A faction's settlements in a province it does not fully own still have O; the province page
shows the owner's share. Each day:

    O*(s) = clamp(Hap + Food + Tax + Gar + Dec + Conq + Capt + Rel, -100, 100)
    O(s)  <- O(s) + clamp(0.2 x (O* - O), -10, +10)
    PO(province) = sum(pop_s x O(s)) / sum(pop_s)

| Term | Formula (starting values) | Range |
|---|---|---|
| Hap | 8 x (H - 5), H as in 4.1 | -40..+40 |
| Food | -30 + 40 x f, f = min(1, food days / 10) for simulated towns (CN food stock / daily need); for a REAL colony f = min(1, mean citizen saturation / 10), 10 = MineColonies' `AVERAGE_SATURATION` (`MC:api/util/constant/CitizenConstants.java:46`) | -30..+10 |
| Tax | -100 x tau_eff, 06's effective tax share of the day's output (economy design 11.1) | -50..0 |
| Gar | min(20, 40 x guards / population) | 0..20 |
| Dec | sum of active decrees' order effects (section 7) | -20..+30 |
| Conq | -30 x (1 - days since capture / 30); loot -20 over 20 days; a raze within 64 chunks -10 over 20 days | -60..0 |
| Capt | -80 x min(captive ratio, 0.375), 01's ratio (`GovState.captiveRatio`) | -30..0 |
| Rel | -20 x minority share while 07 reports unrest in the town (`religion/Conquests` risings) | -20..0 |

An AI faction's REAL colony is INACTIVE while no player is near, and its citizens' saturation then does not move
(ground truth item 4); for those, Food reads the CN stock the town keeper feeds from (`core/TownKeeper`), as simulated
towns do.

*Worked example.* Province of two settlements. s1, 30 people: H 6.2 -> Hap 9.6; 12 days of food -> Food +10; tau_eff 0.12
-> Tax -12; 2 guards -> Gar 40 x 2/30 = 2.67; Keep the Peace active -> Dec +20; Capt: ratio 0.1 -> -8; O*(s1) = 9.6 + 10
- 12 + 2.67 + 20 - 8 = **22.27**. s2, 90 people, taken 10 days ago: H 4.0 -> -8; 3 days of food -> -30 + 12 = -18; tau_eff
0.15 -> -15; 6 guards -> 2.67; decree +20; Conq -30 x (1 - 10/30) = -20; O*(s2) = -8 - 18 - 15 + 2.67 + 20 - 20 =
**-38.33**. With each O at its target, PO = (30 x 22.27 + 90 x (-38.33)) / 120 = (668.1 - 3449.7) / 120 = **-23.18**.

### 5.2 Effects

- **Output** (simulated production, the economy's output and tax base) x m, m = 1 + min(0, PO) / 200: PO -23.18 gives
  0.884; PO -100 gives 0.5. Positive PO gives nothing extra (it is the absence of trouble), except through decrees.
- **Rebel bands** below -50: chance a day per province p = 0.5 x (-50 - PO) / 50, so 0.2 at -70 and 0.5 at -100. A band
  is a MineColonies raid (`IRaiderManager#raiderEvent` with `forcedSpawn`) on a REAL colony of the province while a player
  is in its claim and only while raiders cannot break blocks (MineColonies `raidersbreakblocks`/`raidersbreakdoors`
  false, or `government.war.raidsMayBreakBlocks` on: the existing rule of `core/WarService.launchRaid`); otherwise it is
  abstract: the town loses `Settlement.defense` 10% and 2% of its stock (ground truth item 7: AI colonies get no natural
  raids, and an addon raid needs the player there).
- **Rebellion** when PO reaches -100 (at most once per province per `rebellionCooldown` 20 days): the settlement with the
  lowest Allegiance becomes a Free City (4.2); for Scott's own colony it is instead 3 days with no output and Allegiance
  -20 (Q-V4).

### 5.3 As built (Phase 3 part 3, 0.118.0-overhaul7): Public Order

- **Who has an order value**: every settlement with an Allegiance (`OrderDay.counts`, 4.3). Saved in the same
  `OrderRecord` (`order` O, `orderTarget` O*, `po` its province's Public Order; additive, a save from before reads 0).
  A new record and a new Free City start at 0 (D-V44).
- **Terms** (pure `overhaul/order/PublicOrder.terms`), exactly as 5.1, with these sources: Hap from the same H as
  Allegiance (MineColonies' `IColony#getOverallHappiness` for a REAL colony, else `Settlement.morale / 10`); Food from
  the CN food stock over the town's daily need (`Economy.consumption`) for simulated towns and AI colonies, from the
  citizens' mean saturation (`ICitizen#getSaturation`, `MC:api/colony/ICitizen.java:36`; 10 =
  `AVERAGE_SATURATION`, `MC:api/util/constant/CitizenConstants.java:46`) for a player's REAL colony (D-V48); Tax from
  06 (`PublicOrder.taxShare`: an AI town's coin tax taxCoin x pi x c plus the storehouse's kind and labour shares, the
  capital and player-owned towns 0; a player's colony the wage tax rate `Taxes.playerRate` while `Taxes.playerTaxes`;
  0 with the economy off); Gar from the same guard count as Allegiance; Dec 0 until decrees (section 7, Phase 4); Conq
  from `OrderRecord.captured` (loot and raze terms wait for Phase 7); Capt from 01's `GovState.captiveRatio`; Rel from
  07's conquest risings (`PublicOrder.unrest`: a town its faction took under `conquest_conversion` within the rising
  window while the minority is at least `Conquests.RISING_STOP`); a governor's Order specialisation (built in part 4, 6.3).
  The worked example of 5.1 gives 22.27, -38.33, PO -23.18 and m 0.8841 in `PublicOrderTest`.
- **The day** (`OrderDay.run`, after Allegiance, its Free Cities and the joins): O moves toward O* with the day's
  inputs; then `OrderDay.province` groups the settlements updated today by province **and faction** (key
  `dimension|province|faction` from the dimension's region store; a settlement with no known province is a province of
  its own, `s|id`; D-V43), writes PO = sum(max(1, pop) x O) / sum(max(1, pop)) into each one's `po`, then per province:
  - a **rebel band** when the day's draw (`PublicOrder.roll`, stable per key and day) is below 0.5 x (-50 - PO) / 50
    (at most 0.5); it strikes the settlement with the lowest O (ties by id). A simulated town loses 10% of its defence
    and 2% of every stock at once; a REAL colony gets a MineColonies raid (`IRaiderManager#raiderEvent`, raider type
    from the faction's culture) under `core/WarService.launchRaid`'s rules (raiders may not break blocks or doors
    unless `government.war.raidsMayBreakBlocks`; the colony active, so a player is near; not already raided;
    MineColonies accepts), else the same abstract loss (D-V46);
  - a **rebellion** at PO -100, at most once per province key in `allegiance.rebellionCooldown` (20) days
    (`OverhaulRecord.orderRebellions`): the least loyal settlement that may break away (4.3's rule) becomes a Free
    City; if none may and the faction is a player's, the least loyal one rebels as at Allegiance 0 (its own cooldown
    too); an AI faction holding only its capital there has none (D-V47).
  A day run twice runs this pass once (`OverhaulRecord.orderDay`).
- **Output** (D-V45): `PublicOrder.outputFactor` = m = 1 + min(0, PO) / 200 of the town's province, 0 while a
  rebellion runs (`OrderRecord.rebelUntil`), 1 with the module off or no record. `WorldSim` multiplies the simulated
  town's production factor with it ((1 + p) x m - 1, as the capital's growth) and the captives' labour; the capitals'
  core buildings' fixed outputs are not scaled. A REAL colony's MineColonies workers are not slowed (R-V36).
- **Server** (`OrderService`): sets `PublicOrder.settings` each tick; measures food for player colonies; applies a band
  (raid or abstract loss, log `[colonynations] public order: a rebel band struck ...`, news
  `colonynations.overhaul.order.band` to players who know the faction); rebellions and Free Cities as in 4.3 (log
  prefix `public order` when order caused them). Regions or Allegiance off: `PublicOrder.settings` off, no output change.
- **Config** `overhaul.order`: `enabled` (true; needs regions and Allegiance), `rebelBands` (true), `rebellions` (true).
- **Shown**: `/colonynations overhaul allegiance` adds per settlement "public order O, moving toward O*; province PO,
  output x m" and the terms; the Realm Ledger's `settlements/settlement` page a "Public order" line.
- **Not in this part**: decrees (Dec), governors, loot and raze terms, the province page's owner share (section 16).
- **Tests**: `PublicOrderTest` (11: the worked example of 5.1; term ranges; food days; the step; the output factor and a
  rebellion's stop; provinces per faction and lone settlements; bands below -50 and the abstract loss; a rebellion at
  -100 once per cooldown; a player's colony rebels instead, an AI capital alone does nothing; the daily run and off;
  the save); GameTest `PublicOrderGameTests#publicOrderAtMinusHundredSendsABandAndFreesTheTown` (batch
  `colonynations_order`, X 870000, Z -60000: a REAL AI colony pinned at O -100 gets a band, settled abstractly with raids
  off through `OrderService.testNoRaid`, then rises as a Free City whose FakePlayer gets the colony; the same day again
  does nothing).

---

## 6. Governors

### 6.1 Who governs, and the office

- **Who.** A council member (01's council seats) or a named citizen of the faction's towns is appointed to a province
  (works in its province capital) or to one settlement. AI factions appoint the best-skilled free councillor on their
  council day (`Ministries.councilDay`). One governor per province and one per settlement at most.
- **Office name and the specialisations it may take come from the government** (chosen under Rule 1 before the corrected spec, 0.1). The
  table there gives each government's documented office (for example the Ottoman sancakbeyi, the Teutonic Komtur, the
  Egyptian nomarch, the English sheriff) and the two specialisations its documented powers support. Where the model had
  no appointed governor (Clan Chiefdom's hereditary sub-kings, Athens' overseers in allied cities, Kutna Hora's royal
  officials), the game still offers a governor under the documented nearest office and the codex labels it a departure.
### 6.2 Specialisations, effects and cost

- **Specialisations** (game mechanics; starting values):

| Specialisation | Effect in the governed province (half in a single governed settlement's province) |
|---|---|
| Economy | output x 1.10 |
| Order | O* +15 |
| Military | guard defence (`Settlement.defense`) x 1.20; siege surrender timer x 1.20 |
| Faith | 07 devotion +5; culture from religious buildings x 1.5 |
| Growth | simulated growth x 1.15 |
| Culture | culture x 1.25 (2.2) |

- **Every governor** also gives Allegiance +10 (4.1).
- **Cost (Rule 9):** 1 emerald a day each (AI treasury, or the player's dues through 06), and the councillor's seat counts
  as absent from its ministry (01's seat effectiveness drops to the vacant 0.5) while the councillor governs.

### 6.3 As built (Phase 3 part 4, 0.120.0-overhaul8): governors

- **Offices** (chosen under Rule 1 before the corrected spec, 0.1; sources and departures removed): data `governor_offices/<government>.json` (13, from
  `tools/textgen/overhaul.py` `GOVERNOR_OFFICES`; schema `governor_office.schema.json`; `data/GovernorOfficeDef` in
  `Content.governorOffices`): the office (lang `colonynations.overhaul.governor.office.<office>`), the two
  specialisations its documented powers support, `departure` (Polis, Clan Chiefdom, Mining Free Town: no appointed
  governor in the model, the nearest documented office stands in) and its sources (V ids of 22.8). A note per
  government (`colonynations.overhaul.governor.note.<gov>`) says what the sources document; a departure's note starts
  "A departure". Validator `governor_checks`: every government has an office, every office and specialisation a lang
  name, every source listed in 22.8 and named in the note. The two documented specialisations are a label only: any of
  the six may be chosen (D-V49); the AI chooses among the two.
- **Record** (`overhaul/order/GovernorRecord` in `OverhaulRecord.governors`, keyed by its target; additive, record
  version 1, schema 2): faction, target (`province:<dimension|province|faction>`, the Public Order key of 5.3, or
  `settlement:<id>`), seat (one of 01's five ministries), holder's name, specialisation, since, last day paid. One
  governor per target and one target per seat.
- **Where** (`Governors.check`, D-V50): a settlement governor needs a standing settlement of the faction with an
  Allegiance (4.3). A province governor needs the faction to hold, in that province, its faction capital or the
  province capital (site tier of 3.3, written each day into `OrderRecord.province` and `provinceSeat` by
  `Governors.keys`), as 6.1 says the governor works from the province capital. A settlement with no known province has
  no province governor (`NO_PROVINCE`).
- **Who** (D-V51): a councillor only. For an AI faction the holder is its council member on that seat
  (`GovState.council`); for a player's faction the citizen on that council seat in its capital colony (01's council
  seat module, `GovernmentService.seatModule`), read each day; an empty or closed seat cannot be appointed and ends the
  governorship (`VACANT`). A named citizen of the faction's towns who is not a councillor is not built.
- **The day** (`Governors.day`, run first in `OrderDay.run` once per overhaul day, so the day's Allegiance and order
  see the governors): each governor ends when its faction is gone (`GONE`), its target is no longer held (`LOST`) or
  its seat is empty (`VACANT`); otherwise it takes the holder's current name and is paid `dailyCost` (1) emerald
  through `Treasury.upkeep` with `Category.UPKEEP` while the economy is on (an AI treasury pays at once, a player's
  faction books a due). Then each AI faction (not minor, with a government) on its council day
  (`Ministries.councilDay`) below `aiMax` (2) governors appoints one: the seat its most skilled free councillor holds
  (01's `Ministries.aiSkills` and `Council.effectiveness`, sortition bounds where that institution applies), never the
  council's current focus; the province with a seat and no governor with the lowest Public Order, then the most people,
  then key order; Order when its PO is below 0 and the office documents Order, else the office's first specialisation
  (D-V52).
- **Effects** (`Governors.share`, D-V53): a province governor reaches every settlement of its faction in the province
  (share 1); a settlement governor its own settlement (share 0.5, "half" of 6.2); where both reach a town the larger
  applies. Allegiance +10 where any governor of its faction reaches it (`Allegiance.GOVERNOR_TERM`). Order: O* + 15 x
  share (`PublicOrder.GOVERNOR_ORDER`). Economy: simulated output x (1 + 0.10 x share), applied with Public Order's
  output factor in `WorldSim` (captives' labour too). Growth: simulated growth x (1 + 0.15 x share). Military: the
  town's own building defence + 0.20 x share on top (`WorldSim`); the siege timer x 1.20 waits for sieges (Phase 7).
  Faith: 07's devotion + 5 x share (`ReligionDay` customs line) and the temple part of culture x (1 + 0.5 x share).
  Culture: culture x (1 + (governor - 1) x share), `governor` 1.25 from 2.2's parameters (`Culture`, `BorderService`).
  Economy, Growth and Military change what Colony Nations simulates only (R-V39).
- **The seat away** (6.2 cost): `GovernmentDay` calls `Governors.seatsAway` after 01's daily seat update (AI and
  player): an open seat whose holder governs counts as vacant (`Council.VACANT`, 0.5) in `GovState.effectiveness`.
- **Server, command, Ledger**: `overhaul/server/OrderService` passes the seat holders and logs and announces each
  appointment and end to the players who know the faction (`colonynations.overhaul.governor.appointed` / `.ended`).
  Command (op 2, like the other overhaul commands) `/colonynations overhaul governor` (the caller's faction's
  governors, with the office and the departure line), `governor appoint <seat> <province|settlement> <specialisation>`
  and `governor dismiss <province|settlement>` (target: the faction's settlement nearest the caller within 64 chunks,
  or its province; Sovereign or a Lord, `Governors.mayAppoint`). The Ledger's settlement page shows the governor whose
  rule reaches the settlement. Config `overhaul.governors` (`enabled`, `aiAppoints`, `aiMax` 2 (0 to 5), `dailyCost`
  1.0); on only while Allegiance is.
- **Tests**: `GovernorsTest` (9: the offices data, keys and seats, verdicts, share and reach with the Allegiance and
  order terms, culture and faith factors, seats away, the day (pay, AI appointment on the council day, the `aiMax`
  cap, LOST then VACANT), governors before Allegiance in `OrderDay`, save round trip). GameTest `GovernorGameTests`
  (X 880000; a region store made for the test through `OrderService.testStores`): an AI monarchy's council appoints a
  province governor on its council day, both towns get +10, the seat counts vacant, the same day again appoints
  nobody, the next day it is paid 1 emerald, and when the councillor leaves the council it ends as vacant.

---

## 7. Provincial Decrees

- **Unlock:** only while the faction owns every region of the province; issued from the province capital (D-V9: from the
  Ledger's province page, which needs no visit, as the decrees are acts of government).
- **Slots per province:** 1 + floor(Authority / 34): Authority 0-33 one slot, 34-67 two, 68-100 three (01's Authority).
- **Issuing** costs `issueInfluence` (10) Influence; a decree runs until revoked; revoking is free but the same decree
  cannot be issued again in that province for 10 days.
- **Upkeep and drawback (Rule 9)** on every decree; the validator refuses a decree without both (Rule 9, `decree_checks`).

**Shared pool** (game mechanics, no historical claim; data `decrees/`):

| Decree | Benefit | Upkeep | Drawback |
|---|---|---|---|
| Tax Collection | coin tax of the province x 1.25 (06's tau_c) | 1 Influence every 10 days (D-V60; was none) | Dec -10 |
| Grain Distribution | +2 food days a day in each settlement, up to 10 | 1 emerald a day per 20 people | the province's food price x 1.1 (06) |
| Keep the Peace | Dec +20 | 2 emeralds a day | output x 0.95 |
| Muster | guard huts staff first; Gar counts guards x 1.5 | 2 emeralds a day | growth x 0.9 |
| Encourage Faith | 07 devotion +5; culture +1 a day per settlement | 1 Influence every 5 days | Dec -5 in settlements where the state religion is a minority |
| Public Works | construction speed x 1.2; unlocks walls for minor settlements | 3 emeralds a day | Tax income x 0.9 |

**Government-specific decrees** (chosen under Rule 1 before the corrected spec, 0.1: only the institution its model documents, with the documented cost; text in
Historical Basis 22.2; a decree whose cost is `UNVERIFIED` gets a labeled game cost or is left out until sourced):

| Government | Decrees (id: game effect; documented drawback) |
|---|---|
| Monarchy | `inquest_of_sheriffs`: Dec +15 for 30 days; the province's governor is dismissed. `afforestation`: timber output +20%; Allegiance -5 (forest grievances, Charter of the Forest). `scutage`: emeralds instead of a levy; Legitimacy -5 above a threshold without baronial consent |
| Jarldom | `ship_levy`: coastal settlements give the province's defence a fleet (naval capacity, blockades, section 11) only in defence; food -1 day a week (ships, crews, provisions). `veitsla`: Legitimacy +; food stores drawn for the ruler's visit |
| Shogunate | `temple_registers`: 07 devotion and order +; Allegiance -5 among minorities. `reserve_rice`: food floor; food sold -20%. `heavier_rice_levy`: tax x 1.3; rebellion chance x 2 (Shimabara) |
| Pharaonic Throne | `seasonal_corvee` (the spec's "inundation corvée", corrected: probably after the harvest): construction x 1.3; growth x 0.9. `count_of_the_taxable`: tax x 1.2; Hap -1. `temple_immunity`: faith +; that temple's town pays no tax or corvée |
| Sapa Empire | `open_the_storehouses` (corrected: crop-failure relief, not routine redistribution): food floor in a famine; storehouse stock drawn. `mita_turn`: construction x 1.3; workers fed from state stores. `mitma_resettlement`: Allegiance of a conquered town +10 over time; Hap -1 (already a 08 mechanic; the decree applies it to a province) |
| Polis | `overseers_and_garrison`: Dec +15 in allied or subject towns; Allegiance -10 (renounced in 378/7 as unpopular). `cleruchy`: a settler group and naval base; Allegiance of locals -10. `athenian_standards`: trade +; penalties (codex) |
| Merchant Republic | `harbour_works_tax`: port works; Dec -15 (the 1363 Candia revolt). `military_land_grants`: guards +; feudatories' revolt chance (1363). `syndics_tour`: Dec +10; cost labeled game cost (`UNVERIFIED`) |
| Clan Chiefdom | `coyne_and_livery` (billeting): Gar x 1.5; Hap -1. `hosting`: a muster from subject towns; paid beyond the border (the hosting's cost in cattle, as emeralds) |
| Holy Lordship | `sajal_monuments`: Allegiance +10 in the sajal's settlement; province Allegiance -3 elsewhere (rivalry with the ruler's narrative). `demand_tribute`: tribute in; cost labeled game cost (`UNVERIFIED`) |
| Ecclesiastical Principality | `pledge_an_amt`: emeralds now; the settlement's income lost until redeemed. `land_tax_with_estates`: tax x 1.2; needs estates' consent: Legitimacy -10 if Stability < 50 |
| Mining Free Town | `renew_the_council`: Dec +10; Allegiance -5 (council resisted). `lease_the_urbura` (thesis source, labeled): fixed income; ore income x 0.8 |
| Military Order State | `settlers_with_free_years`: growth x 1.3; no tax from new people for 30 days. `war_levy_on_estates`: war funds; Allegiance -10 and rebellion chance x 2 (Prussian Union 1454). `border_reise`: plunder and prestige; labeled game cost (`UNVERIFIED`) |
| Sultanate | `surgun_resettlement`: population moved into a conquered or empty settlement; source settlements lose 10-20% of households, Hap -1 there. `derbend_villages`: road security; those settlements pay no tax |

Each row's exact benefit size is game balance (starting values in `decrees/`, Rule 10 worked examples in the codex lines);
the institution and its drawback are the historical part. Spec 10's own examples are kept in corrected form (D-V10).

*Worked example (slots).* A Sultanate with Authority 52 owns a whole province: 1 + floor(52/34) = 2 slots. It issues Keep
the Peace (10 Influence; 2 emeralds a day; output x 0.95) and `derbend_villages` (10 Influence; road security; those
towns' tax 0). With Authority 70 a third slot opens.

### 7.1 As built (Phase 4 part 1, 0.123.0-overhaul10 provisional): Provincial Decrees

- **Data** (Rule 9; Rule 1 until the corrected spec, 0.1): `decrees/<id>.json` (24 in part 1, from `tools/textgen/overhaul.py` `DECREES`; schema
  `decree.schema.json`; `data/DecreeDef` in `Content.decrees`): `government` (none = the shared pool), `effects` and
  `drawbacks` (key to amount; a key may carry a scope: `_target`, `_minority`, `_village`), `upkeep` (`emeralds` a day,
  one more emerald a day per `perPeople` people of the faction's towns in the province, `influence` every
  `influenceEvery` days), `durationDays` (0 = until revoked), `target` (`seat` or `temple`), and for a government's
  decree `status` (confirmed or corrected), `sources` (Historical Basis 22.2 and 22.8 ids) and a codex note
  (`colonynations.overhaul.decree.note.<id>`) that names each source (all three removed with the corrected spec, 0.1). Validator `decree_checks`: the six shared decrees
  exist and carry no government, sources or status; every decree has an upkeep and a drawback (Rule 9); every decree a
  lang name; a `_target` term needs a target; no key is both effect and drawback; a government's decree has a known
  government, a status, sources listed in 22.8 or named in 22.2, a note naming each source, and `UNVERIFIED` in the
  note when its cost is a labeled game cost (`gameCost`).
- **Part 1 decrees**: the shared six as in the table above, with one change: Tax Collection's upkeep is 1 Influence
  every 10 days, as Rule 9 needs an upkeep on every decree (D-V60). Eighteen government decrees, at least one for each of
  the 13 governments: `inquest_of_sheriffs` (Monarchy: Dec +15 for 30 days, the province governor dismissed, 1 emerald a
  day), `veitsla` (Jarldom: Legitimacy +5 once, food -1 day a day for 10 days, 1 emerald), `temple_registers`
  (Shogunate: devotion +5, Dec +5, Allegiance -5 where the state religion is a minority, 1 emerald),
  `heavier_rice_levy` (Shogunate: tax x 1.3, rebel band chance x 2, 1 Influence every 10 days), `seasonal_corvee`
  (Pharaonic Throne, corrected: construction x 1.3, growth x 0.9, 2 emeralds), `count_of_the_taxable` (Pharaonic: tax
  x 1.2, Hap -1, 1 emerald), `temple_immunity` (Pharaonic: devotion +5, the town with the highest temple pays no tax, 1
  Influence every 10 days), `mita_turn` (Sapa Empire: construction x 1.3, food -0.5 day a day, 1 emerald),
  `overseers_and_garrison` (Polis: Dec +15, Allegiance -10, 2 emeralds), `harbour_works_tax` (Merchant Republic:
  construction x 1.25, Dec -15, 1 Influence every 10 days), `military_land_grants` (Merchant Republic: Gar x 1.5, rebel
  band chance x 2, 1 emerald), `syndics_tour` (Merchant Republic: Dec +10, output x 0.95, 3 emeralds, a labeled game
  cost), `coyne_and_livery` (Clan Chiefdom: Gar x 1.5, Hap -1, 1 emerald), `sajal_monuments` (Holy Lordship: Allegiance
  +13 in the province capital and -3 in every town of the province, so +10 net there, 2 emeralds),
  `land_tax_with_estates` (Ecclesiastical Principality: tax x 1.2; Legitimacy -10 once when issued below Stability 50;
  1 Influence every 10 days), `renew_the_council` (Mining Free Town: Dec +10, Allegiance -5, 1 emerald),
  `settlers_with_free_years` (Military Order State: growth x 1.3, tax x 0.85, 1 emerald), `derbend_villages` (Sultanate:
  Dec +10, villages pay no tax, 1 emerald). The other 15 (`afforestation`, `scutage`, `ship_levy`, `reserve_rice`,
  `open_the_storehouses`, `mitma_resettlement`, `cleruchy`, `athenian_standards`, `hosting`, `demand_tribute`,
  `pledge_an_amt`, `lease_the_urbura`, `war_levy_on_estates`, `border_reise`, `surgun_resettlement`) need mechanics that
  do not exist yet (fleets in sieges, a food floor, settler groups, plunder, pledged income) and come in part 2 (D-V68;
  built in 7.2).
  All sizes are game balance; the institution, its drawback and the correction are the historical part.
- **Record** (`overhaul/decree/DecreeRecord` in `OverhaulRecord.decrees`, keyed `<dimension|province|faction>#<decree>`;
  revokes in `OverhaulRecord.decreeCooldowns` with the day they end; additive, record version 1, schema 2): faction,
  province key (the Public Order key of 5.3), decree, issued, until (-1 = until revoked), last day paid, next Influence
  due, target settlement and a copy of the decree's terms, refreshed each day, so readers need no `Content` (D-V61).
- **Rules** (pure `overhaul/decree/Decrees`): `check` gives OK or the first of OFF, NO_GOVERNMENT, UNKNOWN,
  WRONG_GOVERNMENT, NO_PROVINCE, NOT_WHOLE (the faction does not own every region of the province:
  `RegionStore.provinceOwner` through `Decrees.owners`), ACTIVE, COOLDOWN, NO_SLOT (1 + floor(Authority / 34) decrees
  in the province), NO_INFLUENCE (`issueInfluence`, 10). `issue` pays the Influence, records the decree with its target
  (`seat`: the faction's province capital there; `temple`: its town there with the highest temple, then the seat, then
  the id), applies the one-time terms (Legitimacy; `legitimacy_unstable` only below Stability 50; a dismissed province
  governor through `Governors.dismiss`). `revoke` is free and starts the cooldown (10 days). Who: the faction's
  Sovereign or a Lord (`Governors.mayAppoint`), from anywhere (D-V9, D-V62).
- **The day** (`Decrees.day`, in `OrderDay.run` after the governors and before the day's Allegiance and order read the
  terms, once per overhaul day): a decree ends GONE (faction gone or no government), GOVERNMENT (the faction reformed to
  a government without it), LOST (its province no longer whole), EXPIRED (its days ran out) or INFLUENCE (its Influence
  fell due and the faction lacks it); the others refresh their terms and target and pay the emerald upkeep through
  `Treasury.upkeep` with `Category.UPKEEP` while the economy is on (arrears and bankruptcy as for governors, no lapse)
  (D-V66). Then each AI faction (not minor, with a government) on its council day issues at most one decree: below
  `aiMax` (2) in force, Influence for two issues, a treasury for 20 days of the upkeep, the best `score` above 3 among
  its government's decrees and the shared pool in a province it owns whole with a free slot (D-V65; the score weighs
  each term by what the province needs, order four times while its Public Order is below 0, less 2 per emerald a day and
  5 per Influence a day: game balance).
- **Effects** (`Decrees.effect`: the sum of a key's terms over the decrees in force in the settlement's province for
  its faction, with the scoped terms that reach it; a multiplying key uses max(0, 1 + sum)): `tax` multiplies 06's coin
  tax of AI towns and of the player's colonies (`OverhaulHooks.taxFactor` in `Taxes`; not the storehouse's kind and
  labour taxes, D-V63), and Public Order's Tax term reads the rate before the decree (D-V63); `order` is Public Order's
  Dec term; `allegiance` adds to the Allegiance target; `happiness` adds to the Hap term of both; `garrison`
  multiplies the guards in the Gar term; `rebellion` multiplies the rebel band chance of the province; `output` and
  `growth` multiply simulated output and growth, `build` adds to simulated building speed (`WorldSim`, simulated towns
  only, R-V51); `food_days` adds that many days of the town's food need to a simulated town's stock each simulated day,
  up to 10 days, or draws it down, and for a real colony moves Public Order's Food term by food_days / 10 (D-V64);
  `food_price` multiplies the town's food price in 06's `MarketDay`, inside the floor and ceiling
  (`OverhaulHooks.priceFactor`); `devotion` adds to 07's `B_customs` (`OverhaulHooks.devotion`, with the governors'
  term); `culture` adds to the culture a day (`BorderService`); `walls_minor` lets a minor settlement of an AI faction
  raise a wall to level 1 (`CapitalWalls.maxLevel`). Every hook is exactly neutral with no decree in force or decrees
  off.
- **Server, command, Ledger**: `OrderService` logs and announces each issue and end to the players who know the faction
  (`colonynations.overhaul.decree.issued` / `.ended`) and a dismissed governor's end. Command (op 2)
  `/colonynations overhaul decree` (the province of the caller's faction's settlement nearest the caller: slots, decrees
  in force with their terms and days left, what may be issued), `decree issue <decree>` and `decree revoke <decree>`.
  The Ledger's settlement page lists the province's decrees with "Revoke" and offers "Issue" for each decree whose
  check passes, for the Sovereign and Lords (the province page comes later; R-V50). Config `overhaul.decrees`
  (`enabled`, `aiIssues`, `aiMax` 2 (0 to 20), `issueInfluence` 10, `cooldownDays` 10); on only while Allegiance is.
- **Tests**: `DecreesTest` (13: the data, slots, every verdict, revoke and cooldown, neutral hooks and terms reaching
  the province, grain and muster, scoped terms (sajal and derbend), the inquest's dismissal and expiry, Legitimacy once,
  the day's upkeep, lapse, loss and government change, an AI issue on its council day, owners from the region stores
  through `OrderDay.run`, save round trip). GameTest `DecreeGameTests` (X 900000, a region store made for the test):
  with half the province held Tax Collection is refused; with the whole province it is issued, Influence 50 -> 40, tax
  x 1.25 in both towns; the next day Public Order carries its -10; when region B falls neutral the decree ends as lost
  and issuing is refused again.

### 7.2 As built (Phase 4 part 2, 0.125.0-overhaul11 provisional): the 15 later decrees

- **Data**: 15 more `decrees/<id>.json` (39 in all; every one of the 13 governments now has two or three), same schema
  and validator, with the new keys and scopes below; the schema's `target` gains `largest` and `smallest`, and a
  decree's `status` may be `thesis` (a source that is a thesis, labeled in the note: Lease the Urbura). Each note names
  its sources and says what the game does; a `gameCost` note carries `UNVERIFIED`.

  | Decree | Government | Effect | Drawback | Upkeep | Sources |
  |---|---|---|---|---|---|
  | `afforestation` | Monarchy | timber output +20% | Allegiance -5 | 1 emerald a day | V5, V6 |
  | `scutage` | Monarchy | levy 0.5 | guards' weight x 0.75; Legitimacy -5 when issued below Stability 50 | 1 Influence / 10 days | Monarchy S4, S6 |
  | `ship_levy` (corrected) | Jarldom | defence +0.25 in towns by water | food -0.15 day a day | 1 emerald | V11, Jarldom S2 |
  | `reserve_rice` | Shogunate | famine relief 3 days | food price x 1.2 | 1 emerald | X33 |
  | `open_the_storehouses` (corrected) | Sapa Empire | famine relief 3 days | drawn from the faction capital's food | 1 Influence / 10 days | V31, Sapa S1 |
  | `mitma_resettlement` | Sapa Empire | Allegiance +10 in towns once captured | happiness -1 there | 2 emeralds | Sapa S4, V32 |
  | `cleruchy` | Polis | growth +20%, guards' weight x 1.5 | Allegiance -10 | 2 emeralds | E3, V37 |
  | `athenian_standards` | Polis | every price x 0.95 | Allegiance -5 (game cost) | 1 emerald | V36 |
  | `hosting` | Clan Chiefdom | guards' weight x 2 for 10 days | food -1 day a day | 1 emerald | V47, V46 |
  | `demand_tribute` | Holy Lordship | levy 0.5 | Allegiance -5 (game cost) | 1 Influence / 10 days | V56, V59, V60 |
  | `pledge_an_amt` | Ecclesiastical Principality | pledge 10 (target: largest town) | the pledged town pays no tax | 1 Influence / 30 days | V61, V65 |
  | `lease_the_urbura` (thesis) | Mining Free Town | rent 2 emeralds a day | ore output -20% | 1 Influence / 10 days | V70, Mining S3 |
  | `war_levy_on_estates` | Military Order State | levy 1.0 | Allegiance -10, rebel band chance x 2 | 1 Influence / 10 days | V77, V78 |
  | `border_reise` | Military Order State | Legitimacy +3, plunder 2, for 10 days | guards' weight x 0.5 (game cost) | 1 emerald | V74 |
  | `surgun_resettlement` | Sultanate | migrate 0.1 to the smallest town for 30 days; it pays no tax | happiness -1 | 1 emerald | V82, V83, V84 |

  The fleet parts (the leiðangr's ships at war, the cleruchy's fleet base) wait for sieges (Phase 7): until then the
  Ship Levy is a defence term by water (D-V69). All sizes are game balance.
- **New keys** (`Decrees`; read where the part 1 keys are): `output_wood`, `output_ore` (`WorldSim`, after the day's
  economy and food: the day's timber or ore output x morale factor x Public Order's output factor x the term is added
  to or taken from the stock, between 0 and the storage cap; D-V75); `defence` (added to the town's own building
  defence in `WorldSim`, beside the governors' Military term); `famine` and `famine_from_capital` (`Decrees.feed`: a
  simulated town whose food stock is below one day's need gets famine x need, from a reserve, or, while a
  `famine_from_capital` term is in force, drawn from the faction capital's stock up to what it holds; the capital gets
  nothing from itself; D-V73); `price` (`OverhaulHooks.priceFactor`: every resource x (1 + price), food also x (1 +
  food_price), still inside 06's floor and ceiling in `MarketDay`; D-V74); `levy` and `rent` (each day with the upkeep:
  a levy is 06's `Taxes.townLine`, levy emeralds per 10 people from each of the faction's towns in the province, from
  the town's purse, up to what it holds, player settlements skipped, with the economy off the treasury gains it as
  before 06; a rent comes from outside, `Category.TAX`; D-V70); `pledge`, `plunder` and `migrate` (once, when issued):
  a pledge pays pledge x the target's people / 10 from outside (`Category.OTHER`), kept in `DecreeRecord.lump` and paid
  back through `Treasury.upkeep` when the decree is revoked, lapses, expires or its government changes, but not when
  the province is lost or the faction is gone (D-V71); plunder pays plunder x the people of the faction's towns in the
  province / 10 (`Category.PLUNDER`); a resettlement moves floor(migrate x people) of each of the faction's other
  simulated (abstract, not a player's) towns in the province to the target, at least one person staying, and only when
  the target is simulated too (D-V72).
- **New scopes and targets**: `_conquered` reaches a town once captured (`OrderRecord.captured` >= 0), `_water` a town
  whose region is an island or has a wet parcel (its fish sum above 0; `Governors.water`, written to the new
  `OrderRecord.water` by `Governors.keys`); target `largest` is the faction's town in the province with the most people
  that is not its faction capital, `smallest` its simulated town there with the fewest (ties: the first id).
- **AI**: `score` weighs the new keys (timber, ore and prices 30, defence 20 while Public Order is below 0 else 10, a
  levy 2 per 10 people of the province, rent 2, famine 1, pledge and plunder 0.5, migrate 20; a famine drawn from the
  capital and any price rise count as costs): game numbers (R-V53). `OrderService` shows the conquered and water scopes
  and the target's kind in the decree lines.
- **Record**: `DecreeRecord.lump` and `OrderRecord.water` are additive (record version 1, schema 2; a damaged lump
  repairs to 0).
- **Tests**: `DecreesPart2Test` (11: the 15 decrees and their governments, levy and rent, a pledge paid back on revoke
  and lapse but kept when the province is lost, plunder once, resettlement and its limits, famine relief from a reserve
  and from the capital, prices on every resource, conquered and water scopes, timber and ore through `WorldSim.catchUp`,
  every government's AI on its council day, the lump through a save round trip); `DecreesTest` now counts 39 decrees.
  No new GameTest: every part 2 term acts in pure code that `DecreeGameTests`' server path already runs.

---

## 8. Diplomacy

### 8.1 Visibility

Per faction pair (each direction), a level 0..4:

| Level | Name | How | Shows |
|---|---|---|---|
| 0 | None | never met | nothing (02's discovery filter) |
| 1 | Contact | met (02's insight HEARD/MET) | public agenda, standing; BoP error band 0.40 |
| 2 | Delegation | a delegation exchanged (cost 5 emeralds; AI accepts at opinion >= -20) | grievances, Reliability, promises; band 0.20 |
| 3 | Embassy | an embassy exchanged; each side needs an Envoy Hall (08's "Embassy", capital hut `envoy_hall`) | hidden agenda revealed; settlements' Allegiance; band 0.15 |
| 4 | Shared | an alliance (any military alliance, or the vassal and client treaties) | territory and settlements shared; band 0.05 |

The bands are 04's existing ones (`power/perception/Intel`: NONE/ENVOYS/TRADE/ALLIANCE = 0.40/0.20/0.15/0.05), so a
level maps to an `Intel` value (D-V11). Gossip: each day a faction with level 3+ toward T tells its allies T's hidden
agenda with chance 0.05. Denouncement removes delegations and embassies both ways (8.5).

### 8.2 Leader agendas

- **Public agenda** (`agendas/public/<government>.json`): drawn from the government's documented aims, the same data
  02's goals cite (Historical Basis section 14) plus the faction's primary goal. Example: a Merchant Republic doge
  likes factions with a trade agreement and dislikes embargoes (goals G-sources on Venice's trade aims).
- **Hidden agenda** (`agendas/hidden/`): rolled from a pool at a leader's accession, weighted by the leader's traits
  (01: Greedy -> "hoarder", Cautious -> "fortifier", Ambitious -> "expansionist", Pious -> "zealot", ...). Hidden agendas
  are game mechanics with no historical claim.
- **Effect:** each agenda has conditions (data) that read facts the game already has (treaties, embargoes, wars, BoP,
  religion, border length). A condition met adds an opinion modifier with its reason key ("Likes your trade
  agreements"), 0.5 a day up to +-15 per agenda, like 02's goal interactions (`goal_interactions`, `opinionPerDay`).

### 8.3 Reliability (global, per faction)

R in 0..100, start 60 (migration: 60 + 2 x treaties kept - 15 x treaties broken, from today's unused counters
`Nation.treatiesKept/treatiesBroken`, clamped). Five levels with this project's own names: 0-19 Oath-breaker, 20-39
Doubtful, 40-59 Fair, 60-79 Steadfast, 80-100 Honourable.

| Event | Change |
|---|---|
| Breaks a treaty | -15; -25 within `earlyBreakDays` (20) of signing |
| Declares war within 30 days after a peace with that faction (or during the truce) | -20 |
| Surprise war (no casus belli and no denouncement 8.5 at least 10 days before) | -25 |
| Breaks a promise (8.6) | -10 |
| Threat (an ultimatum or demand, 01) | -5 |
| A treaty runs to its end, kept | +2 |
| Each day while R < 60 | +0.15 (recovers to 60 at most by time) |

Effects: every AI faction's deal utility gets V_rel = 0.3 x (R - 50) (8.7); at Oath-breaker no AI faction signs an
alliance, military access or confederation with it. Per-pair trust (`Relation.trust`) stays as it is (spec 6.5: "in
addition to per-pair Trust").

*Worked example.* Faction B at 60 breaks a non-aggression pact on day 12 of it: 60 - 25 = 35 (Doubtful). 10 days after the
next peace it declares war again: 35 - 20 = **15** (Oath-breaker). Back to 20 takes (20 - 15) / 0.15 = 34 days; its V_rel
is 0.3 x (15 - 50) = **-10.5** in every AI's deal sums.

### 8.4 Grievances and casus belli

G(A <- B) is the grievance A holds against B (score >= 0, its own store; today's `war/Grievance` records stay as casus
belli claims, section 0). Starting values (data `grievance_rules/`):

| Transgression by B against A | Grievance | While it continues |
|---|---|---|
| Denounces A | 20 | |
| Declares war on A | 30; surprise war 60 | |
| Breaks a promise to A | 25 | |
| Breaks a treaty with A | 30 (x 1.5 within `earlyBreakDays`) | |
| Founds a settlement in a region A claims provisionally (3.2) | 15 | |
| Occupies A's capital | 40 | decay slowed |
| Loots an A settlement | 25 | |
| Razes an A settlement | 50 | |
| Converts an A settlement by force (07's conquest conversion) | 20 | decay slowed |

Decay each day: G <- G x (1 - 0.02), half-life 34 days; x (1 - 0.005) while a "continues" transgression lasts.
Third parties: C's opinion of B gets a modifier -0.2 x G(A <- B) x w, w = 1 if C is Friendly or allied with A, 0.5 if
neutral, 0 if C is hostile to A; at most -30 in all. A victim with G >= 60 holds casus belli `grievances` (justification
J 0.9 in 01's declaration formula) and its declaration costs it no Reliability (spec: "reduced penalty for the victim").

*Worked example.* B denounces A (20) and 5 days later breaks their 8-day-old non-aggression pact (30 x 1.5 = 45): G = 20 x
0.98^5 + 45 = 18.08 + 45 = **63.08**, above 60: A may declare with casus belli `grievances` at no Reliability cost. C,
Friendly with A, holds -0.2 x 63.08 = **-12.6** toward B. After 20 quiet days G = 63.08 x 0.98^20 = **42.11** (the first
text said 42.15, an arithmetic slip found by the Phase 5 unit test).

**Casus belli** (01's `casus_belli/`, extended; plain game design since 0.1): formal war (after a denouncement has
run 10 days), joint war (an ally's casus belli), broken promise, reconquest (a settlement lost within 365 days, or
lost to rebellion 4.2), liberation (8.9 / 12), protect an ally or vassal, `grievances` (above), and government- or goal-specific casus
belli defined in datapack (for example holy war for factions with 02's Faith Propagation goal). A surprise war (none of these) is allowed at G 60 and Reliability -25 (spec 6.3).

### 8.5 Declared friendship and denouncement

- **Declared friendship:** a timed pact, `friendshipDays` 30 (in-game days), proposable from Friendly standing. Friends
  cannot denounce or declare war on each other; an alliance (any kind) requires a friendship running or held in the last
  30 days. Breaking one early is breaking a treaty (8.3, 8.4).
- **Denouncement:** a timed public condemnation, `denounceDays` 30. Removes delegations and embassies both ways, ends
  open borders and military access between them, gives G 20, and starts the formal-war clock: after 10 days the
  denouncer holds casus belli "formal war" against the denounced. Friends cannot be denounced.

### 8.6 Promises

A faction can ask another for a promise (an action on the leader page): "stop settling near our border" (no new
settlement or outpost within 32 chunks of the asker's border), "stop sending missionaries" (07's missions), "move your
outpost" (a named outpost to be abandoned or moved within 20 days). The answer is given at once:
- **Refuse:** the asker gets G 10 (spec: "refusing creates a grievance").
- **Promise:** kept for `promiseDays` (60); breaking it gives the asker G 25, casus belli "broken promise", and the
  promiser Reliability -10.
AI factions ask when their agenda or goal is hurt (for example an expansionist neighbour settling within 32 chunks),
at most one promise request per pair per 30 days.

### 8.7 Treaties and the deal screen

New treaty types (data `treaties/`, extending the 9 existing ones; Rule 9 costs on each):

| Treaty | Built as |
|---|---|
| Military Access | new, separate from Open Borders (guards and armies may cross and resupply) |
| Defensive Alliance | the existing `defensive_pact` (support only after a declaration on the ally), renamed in text only |
| Military Alliance | the existing `alliance`, plus "joins wars on request" (War Coordination) |
| Alliance types: economic, research, religious, military | an alliance carries one type; level 1 -> 2 after 30 days, 2 -> 3 after 60 more; per level a shared bonus: economic trade prices -5%; research 02's knowledge sharing +10%; religious 07 devotion +2 and missionaries welcome; military guard defence +5% while at war on the same side (this project's own design, spec: `UNVERIFIED` against the series) |
| Client State / Vassal | the existing `vassal_treaty` (04 Phase 3c), plus: the client shares its master's wars and relations (the master's opinion modifiers copied at 0.5) |
| Confederation | new: permanent merger; default only within one culture group (Q-V7 alternative: same government); the larger leader rules; the smaller faction's settlements, treasury and treaties join; one-way, refused while either is at war |
| War Coordination | new: allies and clients receive a target request; accepting moves their next engagement there |
| Research Exchange, Marriage Alliance | kept as they are |
| Payments | one-time or recurring emeralds (every 10 days for N payments) as an item in any deal (06's treasury) |

**Willingness** (spec 6.5 "deal screen"): the existing evaluator (`diplomacy/ProposalEvaluator`: U = V_terms + V_relation +
V_needs - V_risk - threshold) gains three terms:

    U' = U + V_rel + V_agenda - V_griev + V_pay
    V_rel   = 0.3 x (R_proposer - 50)                 (8.3)
    V_agenda = sum of the AI leader's agenda opinions toward the proposer (8.2) x 0.25
    V_griev = 0.3 x G(AI <- proposer)                 (8.4)
    V_pay   = emeralds offered x v, v = utility per emerald from 06's valuation table (read in Phase 5, R-V9)
    willingness W = clamp(50 + 2.5 x U', 0, 100); the AI accepts when U' >= 0 (W >= 50)

The bar shows W and the three largest contributions with their reasons (the evaluator's `Reason` keys plus the new ones).
**Counter-offer** instead of a flat no: if U' < 0 and adding a payment X = ceil(-U' / v) emeralds is within the
proposer's means, the AI asks for X; else it drops the term with the most negative value and asks again; else it
refuses with the largest reason.

*Worked example.* Scott offers a trade agreement to a Merchant Republic. The existing evaluator gives U = +3.0. Scott's
Reliability 15: V_rel = -10.5. The doge's public agenda likes trade agreements: V_agenda = +4.0. The doge holds G 20
against Scott: V_griev = 6.0. U' = 3.0 - 10.5 + 4.0 - 6.0 = **-9.5**, W = 50 + 2.5 x (-9.5) = **26.25**: refused as is.
With v = 0.5 (illustrative until Phase 5 reads 06's table) the counter-offer asks ceil(9.5 / 0.5) = **19 emeralds**.


### 8.8 As built (Phase 5 part 1, 0.129.0-overhaul12): Reliability, grievances, friendship, denouncement

Phase 5 is three parts (D-V88): part 1 is 8.3, 8.4 and 8.5; part 2 visibility (8.1), agendas (8.2) and promises (8.6);
part 3 the new treaties, alliance types, willingness and counter-offers (8.7).

- **Switches**: config section `[overhaul.diplomacy]` in `colonynations-overhaul-server.toml`: `reliability`,
  `grievances`, `friendship` (all true), `earlyBreakDays` (20, 0..365), `denounceDays` (30, 11..365), `aiDenounces`
  (true). They run with the master switch `overhaul.enabled`, with or without regions. Off, 01 behaves exactly as before
  (each hook returns at once); saved ratings and scores stay; the third-party modifiers and the `grievances` claims are
  taken away once. The GameTest server runs with them off (`-Dcolonynations.overhaul.diplomacyRules=false`).
- **Saved** in `WorldState.overhaul.diplomacy` (`overhaul/diplomacy/DiplomacyRecord`, additive, schema unchanged):
  Reliability per faction, grievance scores per pair (`holder<target`: value, last rule, its day, continuing
  transgressions), running denouncements, the last denouncement per pair (AI cooldown), friendships of the last 30
  days, and the last overhaul day run.
- **Clocks** (D-V76): decay, recovery and the AI's review run once per overhaul day (game time, so a paused game freezes
  them); treaties, denouncements, casus belli claims and the grievance's day count Colony Nations' days, as the 01
  records beside them do. After a gap at most 30 days are caught up (D-V77).
- **Reliability** (`Reliability`, 8.3): a faction is rated from its first day under the rule (60 + 2 x kept - 15 x
  broken, once, D-V78). 01's `Treaties.breakTreaty` calls `DiplomacyRules.treatyBroken` before its counter moves: -15,
  or -25 when the treaty was younger than `earlyBreakDays`, at most once per pair per day (D-V85), nothing for a victim
  holding G >= 60. `Treaties.kept` gives both sides +2. `Wars.declare` calls `warDeclared`: -20 within 30 days after the
  last peace between them (R-V60), -25 for a surprise war (no casus belli and no denouncement 10 days old). An
  ultimatum (`Wars.ultimatum`) or a demand (`Wars.demandOf`) costs the threatening faction -5. Each overhaul day +0.15
  while below 60.
- **Grievances** (`Grievances`, `GrievanceScore`, data `grievance_rules/` from `tools/textgen/overhaul.py`, 11 rules, 8.4):
  added by the hooks (denounce 20, war 30, surprise war 60, treaty break 30 x 1.5 early); capital occupied (40) and
  forced conversion (20) are read each day from 08's and 07's records (`DiplomacyDay.continuing`: an occupied capital,
  `Conquests.occupier` or a capital taken in a war still running; a settlement 07 converted by conquest) and slow their
  pair's decay to x 0.995 while they last. Promises, provisional claims, loot and raze have rules but no trigger yet
  (D-V86). Decay x 0.98 a day; a score below 0.5 with nothing continuing is forgotten. Third parties (D-V83): a FIXED
  opinion modifier `colonynations.overhaul.modifier.grievances_seen` on C's relation with B, -0.2 x G(A <- B) x w summed
  over every A, at least -30, replaced each day and lasting 5 days; w = 1 when C is Friendly or better with A or bound
  to it by an alliance, defensive pact or vassal treaty, 0 when Hostile, at war or never met, else 0.5. At G >= 60 the
  victim holds 01's casus belli `grievances` (J 0.9, renewed each day, 10 days; D-V84). An API event
  `GrievanceAddedEvent(holder, target, rule, amount, value)` is posted for each grievance added.
- **Declared friendship** (8.5): treaty `declared_friendship` (data `treaties/`, `system: friendship`, Friendly standing,
  30 days, factors peace 4, prestige 2, security 1; D-V79), offered only while `friendship` is on
  (`Treaties.offered`; 01's lists, the AI's proposals and `ProposalEvaluator` skip it otherwise; no government's
  `allowedTreaties` limits a system treaty). Friends may not denounce each other, and `Wars.check` refuses a
  declaration between them (`colonynations.war.refused.friends`). Breaking it is breaking a treaty.
- **Refusals** (`DiplomacyRules.refusal`, added to `Diplomacy.evaluate` and `AiDiplomacy.value` as hard reasons; D-V80):
  `UNRELIABLE` (an alliance or defensive pact with an Oath-breaker), `NEEDS_FRIENDSHIP` (an alliance or defensive pact
  without a friendship running or held in the last 30 days), `DENOUNCED` (open borders or friendship while either
  denounces the other). Never for a renewal, so no AI breaks a running treaty because of them. Deal value: every
  proposal also gets V_rel(R of the other) - V_griev(G the evaluator holds), 8.7's first two terms (V_agenda and V_pay
  come in parts 2 and 3).
- **Denouncement** (`Denouncements`, `Denouncement`, 8.5): `check` (off, invalid, unmet, at war, friends, allied, already)
  then `denounce`: runs `denounceDays` (at least 11), withdraws open borders between them (01's withdraw, not a break;
  D-V82), opinion -20 FIXED while it runs, G 20 for the denounced, a log line `colonynations.overhaul.log.denounced`
  and chat news to both factions' members and to players who know both. After 10 days the denouncer holds 01's casus
  belli `formal_war` (J 0.6, lasting no longer than the denouncement); at the end it is gone (news "ended").
- **AI** (D-V81): an AI that would declare a war without a casus belli denounces first when it may and waits 10 days
  (`Wars.review` asks `aiHoldsBack`); once every 10 overhaul days (spread by faction) an AI with no denouncement running
  denounces the faction it holds its highest grievance >= 40 against, at most once per pair in 60 days. A player may
  still declare a surprise war and pays for it (spec 6.3).
- **Where to read it**: the Realm Ledger's leader page `diplomacy/leader[/<faction>]` (`overhaul/ledger/LeaderPage`):
  own Reliability and the factions met with their Reliability and grievances both ways; per faction: Reliability with
  what it does, grievances both ways with the last transgression and the casus belli line, friendship and
  denouncements with their days, and "Denounce" (asked twice; Sovereign or Lord). Visibility is not built yet, so a
  faction met shows its numbers (D-V87). Commands (op): `/colonynations overhaul diplomacy [faction <id>]`, `diplomacy
  day`, `diplomacy denounce <from> <to>`, `diplomacy grievance <holder> <target> <rule>`, `diplomacy reliability
  <faction> <value>`. API: `OverhaulApi.reliability`, `reliabilityLevel`, `grievance`, `denounces`, `friends`.
- **Tests**: `OverhaulDiplomacyTest` (8: both worked examples, surprise war and threat, the victim's free war, the
  formal-war clock, friendship and refusals, AI hold-back, save round trip, off changes nothing); GameTest
  `OverhaulDiplomacyGameTests` (batch `colonynations_odiplomacy`, X 910000): "Reliability falls after breaking a pact"
  and the grievance timer across one game day, the same day twice and a save and reload (R-V12, game-time part).

### 8.9 As built (Phase 5 part 2a, 0.131.0-overhaul13): visibility levels and leader agendas

Part 2 is two parts (D-V89): 2a is visibility (8.1) and agendas (8.2); 2b is promises (8.6).

- **Switches**: `[overhaul.diplomacy]` gains `visibility` and `agendas` (both true), `delegationCost` (5.0, 0..1000),
  `embassyCost` (15.0, 0..1000), `gossipChance` (0.05, 0..1) and `aiExchanges` (true). They run with the master switch,
  with or without regions, and with or without part 1's rules. Off, 04's "met = envoys" intelligence and part 1's leader
  page come back unchanged; the saved exchanges stay; every agenda opinion modifier is taken away once. The GameTest
  server has them off with part 1's rules (`-Dcolonynations.overhaul.diplomacyRules=false`; hook
  `DiplomacyService.testVisibility`).
- **Levels** (`overhaul/diplomacy/Visibility`, pure; 8.1): one level per pair, the same both ways (D-V90): 4 Shared while
  04's `Perception.allied` holds (alliance, defensive pact, vassal treaty), 3 Embassy, 2 Delegation, 1 Contact (the
  factions have a relation, 01's "met"), 0 None. Each level stands for 04's band (`Visibility.intel`: 0/1 NONE 0.40,
  2 ENVOYS 0.20, 3 TRADE 0.15, 4 ALLIANCE 0.05); `ThreatDay` perceives through `Visibility.intelFor`, so with visibility
  on a faction only met is estimated at 0.40 instead of 04's 0.20, and 04's treaty intelligence and spies still raise it
  (`Perception.level(def, Intel base, treaties, spy)`).
- **Exchanges** (`Visibility.exchange`; D-V91, D-V92): a delegation (`delegationCost` 5) needs a relation, no war and no
  denouncement either way; an embassy (`embassyCost` 15) needs a delegation and an Envoy Hall of level 1 or more in each
  side's capital (08's capital hut `envoy_hall`, counted by the server each overhaul day into
  `DiplomacyRecord.envoyHalls`; a simulated capital has none). An AI side answers by opinion (delegation at -20 or
  more, embassy at 0 or more); a player's faction asked by another player's is taken as willing (single player). The
  asker pays: an AI from its treasury (`Category.GIFT`; refused POOR when it cannot), a player's faction as a due on the
  Treasury page while the Emerald Economy runs, else nothing. Logged `colonynations.overhaul.log.delegation|embassy`.
  Verdicts OK, OFF, INVALID, UNMET, AT_WAR, DENOUNCED, ALREADY, NO_DELEGATION, NO_HALL, REFUSED, POOR
  (`colonynations.overhaul.visibility.<verdict>`).
- **Losing them**: a denouncement sends both home at once (`Visibility.expel`, from `Denouncements.denounce`); each
  overhaul day exchanges with a faction gone or at war are expelled (D-V93) and an embassy whose side lost its Envoy Hall
  falls back to a delegation.
- **AI** (D-V94): on its review day (every 10 overhaul days, spread by faction) an AI faction makes one exchange with
  another AI faction: an embassy with the one it thinks best of (opinion 10 or more) among those it holds a delegation
  with, else a delegation with the one it thinks best of (opinion 0 or more) among those met; ties by id. It never asks a
  player's faction (the player asks on the leader page). `aiExchanges` false stops it.
- **Agendas** (`overhaul/diplomacy/Agendas`, data `agendas/<id>.json` from `tools/textgen/overhaul.py`, schema
  `agenda.schema.json`, `data/AgendaDef`; 8.2; D-V95): AI leaders only. Public: one per 02 goal (11), the faction's
  primary goal picks it, so its aims are the goal's (Historical Basis section 14). Hidden: 10 (hoarder, fortifier,
  expansionist, zealot, honour_bound, warmonger, schemer, sage, courtier, recluse), drawn from the leader's seed
  (`Nation.leaderSeed`), so a new leader draws again; weight 1 + the sum of the agenda's trait weights over the leader's
  traits (Greedy 3 makes a hoarder 4 / 13 likely among ten). Hidden agendas are game mechanics with no historical claim.
  Conditions (18 facts plus `treaty:<id>`): embargo, trade_partner (01 trade volume 1+), gift (01's gift modifier
  running), at_war (the other at war with anyone), shared_enemy, stronger / weaker (04 BoP 10 apart, both known), richer
  (1.5 x and 50+ emeralds), larger (more standing settlements), near (settlements within 512 blocks), same_faith /
  other_faith (07's state religion), missionaries (07's missionaries of the other in the holder's towns), reliable (60+)
  / unreliable (below 40) (part 1's Reliability, only while it runs), many_treaties (3+), delegation, embassy (levels).
  Each overhaul day each AI leader's agenda moves one FIXED opinion modifier
  `colonynations.overhaul.agenda.modifier.<agenda>|<leader>` on its relation with each faction it knows: +0.5 a day
  while more likes than dislikes hold, -0.5 while more dislikes, clamped to +-15, fading 0.5 a day toward 0 when
  neither; a modifier of an agenda the leader no longer has is taken away (D-V96). 01's relation opinion is one number
  per pair, so the modifier moves both sides' opinion (as 01's other modifiers do).
- **Knowing a hidden agenda** (D-V97): own; at an embassy or Shared; or remembered: an embassy tells both sides at once,
  and the memory (`DiplomacyRecord.revealed`, "observer>target" = that leader's seed) lasts while the same leader rules.
  Gossip: each overhaul day every faction that knows one tells each ally (04's `Perception.allied`) that does not, with
  `gossipChance` (a fixed draw per day, ally and target).
- **Saved** in `DiplomacyRecord` (additive): `delegations`, `embassies` (pair key -> Colony Nations day), `envoyHalls`,
  `revealed`.
- **Where to read it**: the leader page shows the level, what it shows and the next exchange with its cost ("Send a
  delegation", "Open an embassy"; Sovereign or Lord; answers as the verdicts); below Delegation the other faction's
  Reliability and grievances read "not seen" (D-V87 ends) and the overview lists such a faction by level; the other
  leader's public agenda with each condition and whether it holds toward the reader, the hidden one once known, else
  "unknown". Commands (op): `diplomacy visibility <a> <b>`, `diplomacy exchange <from> <to> <delegation|embassy>`,
  `diplomacy agendas <faction>`; `diplomacy day` prints the visibility line. API: `OverhaulApi.visibility(a, b)` (0..4,
  -1 off) and `agendas(faction, observer)`. Level 4's shared territory and settlements are not built (D-V98).
- **Tests**: `OverhaulVisibilityTest` (10: levels and bands, answers and dues, expulsions, agenda draws, drift and cap,
  a new leader, gossip, AI review day, save round trip, off); GameTest `OverhaulVisibilityGameTests` (batch
  `colonynations_ovisibility`, X 920000): the player's delegation through the leader page, an AI's paid delegation, an
  embassy with stand-in halls that the server's own count then closes (secret kept), the agenda's half point and a save
  and reload.

### 8.10 As built (Phase 5 part 2b, 0.133.0-overhaul14): promises

- **Switches**: `[overhaul.diplomacy]` gains `promises` (true), `promiseDays` (60, 10..365) and `aiPromises` (true). They
  run with the master switch, with or without part 1's rules and part 2a's. Off, nothing is asked, checked or kept, and
  the saved promises stay. The GameTest server has them off with the other diplomacy rules (hook
  `DiplomacyService.testPromises`).
- **The three requests** (`overhaul/diplomacy/Promises`, pure; saved `Promise`; spec 10 section 6.4's own words; D-V99):
  "Stop settling near our border" (no new settlement or outpost of the promiser within 32 chunks of the asker's border
  for `promiseDays`), "Stop sending missionaries to us" (07's missions of the promiser in the asker's towns end that
  day, and none is sent for `promiseDays`), "Move your outpost" (a named outpost of the promiser near the asker's border
  is given up, abandoned or lost, within 20 days). Near the border = a chunk the asker owns within 32 chunks (03's map,
  through 05's `Pressure.owners`), or without the territory module one of its standing settlements within 32 x 16
  blocks plus its radius. A captured settlement keeps its founding day, so taking one is no breach.
- **Asking** (D-V100, D-V103): verdicts OK, PENDING, REFUSED, OFF, INVALID, UNMET, AT_WAR, ALREADY, COOLDOWN,
  NO_OUTPOST, NO_REQUEST (`colonynations.overhaul.promise.verdict.<verdict>`). One request per asker and promiser in 30
  days whatever the answer, and one open request per pair. An AI asked answers at once: never while it holds a
  grievance of 40 or more against the asker; yes at opinion 25 or more (an outpost 40), or when the asker's Balance of
  Power is 10 (an outpost 20) above its own (04, both rated); else no. A player's faction answers on the leader page
  (Promise, Refuse) within 5 days; no answer is a refusal. A refusal gives the asker part 1's grievance
  `refused_promise` (10).
- **Keeping and breaking** (D-V101, D-V102): an AI keeps its promises by construction: 01's `Founding.joinable` and 05's
  `Outposts.check` (AI path, new failure `promise`) skip land near a promised border (`Promises.forbids`), 07's
  `Missions.targets` skips a promised host (`Promises.withholds`), and an AI promising an outpost abandons it at once
  (05's `Fates.abandon`, reason `promise`, tried again daily). A player's faction may break a promise; each overhaul day
  checks it: a settlement or outpost of the promiser founded near the asker's border since the promise (not one it held
  then), a mission started since the promise, an outpost still its own on its day. Broken: grievance `broken_promise`
  (25), Reliability -10 (8.3), 01's new casus belli `broken_promise` for the asker (data `casus_belli/`, 120 days,
  justification 0.8, goals tribute, resource concession, humiliation, border settlement; game numbers), API event
  `PromiseBrokenEvent`. Kept to its end (an outpost: once it is gone): Reliability +2, as a treaty kept.
- **Lapsing** (D-V103): a war between the two, or a side gone, ends running promises (lapsed: no grievance, no
  Reliability) and drops open requests. Ended promises stay on the record 30 days (D-V105).
- **AI requests** (D-V104): on its review day (every 10 overhaul days, offset from the other reviews) an AI faction asks
  the first faction by id it has met and is not at war, friends or allied with, the first that fits of: give up its
  outpost nearest the AI's settlements near the AI's border, stop settling near its border (one founded there in the last
  30 days), stop sending missionaries (one in the AI's towns now). It may ask a player's faction; the request waits on
  the player's leader page. `aiPromises` false stops it.
- **Where to read it**: chat news to the members of both factions (asked, promised, refused, kept, broken); the world's
  log; the leader page's promise rows (running both ways with days left and what breaking costs, ended ones with how they
  ended, a request to answer with Promise and Refuse, then "Ask" for each request the reader may make and the AI's
  answer rule; Sovereign or Lord); commands (op) `diplomacy promise <asker> <promiser> <border|missionaries|outpost>
  [outpost id]`, `diplomacy answer <promiser> <asker> <true|false>`, `diplomacy promises <faction>`, and a promises line
  in `diplomacy day`; API `OverhaulApi.promises(faction)` (running `PromiseInfo`).
- **Saved** in `DiplomacyRecord` (additive): `promises`, `requests`, `asked` (pair -> day).
- **Tests**: `OverhaulPromisesTest` (9: the AI's answer by opinion, fear and grudge, cooldown; a player's answer and
  silence; border breach and keeping; missions recalled, withheld and a breach; outposts given up or due; war lapses;
  AI requests on the review day; save round trip; off); GameTest `OverhaulPromiseGameTests` (batch
  `colonynations_opromise`, X 930000): the player asks an AI on the leader page and it promises, the AI asks the player
  who promises on the page, a mission sent anyway breaks it on the next overhaul day (Reliability -10, grievance, casus
  belli, the event), the AI's promise still runs, save and reload.

### 8.11 As built (Phase 5 part 3a, 0.135.0-overhaul15): the deal screen

- **Switches**: `[overhaul.diplomacy]` gains `deals` (true), `emeraldUtility` (v, 0.25, 0..10), `maxPayment` (100,
  0..100000), `aiPayments` (true) and `counterDays` (10, 1..60). They run with the master switch, with or without part
  1's, 2a's and 2b's rules. Off, 01's evaluator answers alone, as before; saved counter-offers stay. The GameTest server
  has them off with the other diplomacy rules (hook `DiplomacyService.testDeals`).
- **Willingness** (`overhaul/diplomacy/Deals`, pure; D-V108): U' = U + V_pay, where U is 01's `Diplomacy.evaluate`
  result. U already holds part 1's V_rel and V_griev (8.8's hooks in the evaluator's terms) and the leader's agenda
  opinions (part 2a's opinion modifiers, through V_relation), so 8.7's sum is not added twice. V_pay = emeralds x v.
  W = clamp(50 + 2.5 x U', 0, 100), rounded to whole points; the AI accepts at U' >= 0. The bar's reasons are U split
  into its terms: TERMS (the treaty's own value for this leader, with 02's goals, 04's strategies and 07's faith),
  RELATION (opinion and trust without the agenda share), AGENDA and SECRET (0.25 x the public and hidden agenda
  opinions, 01's V_relation weight per opinion point, taken out of RELATION), NEEDS, RISK, BAR (the government's
  threshold), RELIABILITY, GRIEVANCE, PAYMENT; they add up to U' to rounding.
- **v** (D-V106, R-V9 resolved): 06's valuation table prices goods in emeralds (`minecraft:emerald` 1.0) and has no
  utility scale, so v comes from 01's own gift rule instead: a gift's opinion is 5 ln(1 + a / 4) (`Diplomacy.giftOpinion`),
  1.25 opinion for the first emerald, which V_relation's 0.25 per point makes 0.31 utility; v = 0.25 is a round number
  just below it. A game number, in config. 8.7's worked example with v = 0.25: U' = -9.5, W = 26, the counter-offer
  asks ceil(9.5 / 0.25) = **38 emeralds** (unit test `OverhaulDealsTest`).
- **Counter-offer** (D-V107, D-V109): a soft refusal (01's reasons that are not hard rules) becomes a counter-offer when
  the proposer can pay X = payment + ceil(-U' / v) emeralds: X at most `maxPayment` and within its means (an AI's funds;
  a player's faction has no abstract emeralds and owes the payment as a due, Emerald Economy design 2.5, so it can pay
  only while the Emerald Economy is on). Otherwise the AI refuses with 01's reason and the cooldown, as before. 01's
  deals carry one treaty, so 8.7's "drop the term with the most negative value" has nothing to drop (D-V107). A
  counter-offer is no refusal: no cooldown, saved (`DiplomacyRecord.counters`), it holds `counterDays` days, and the
  deal is judged again with the asked payment when the player accepts (signed, countered again, or refused).
- **Payment at signing** (D-V109): `Treasury.pay` from the proposer to the AI's treasury account, category GIFT: an AI
  pays from its funds now; a player's faction owes a due (paid on the Government bookmark's Treasury page, as any due).
  World log lines `colonynations.overhaul.deal.log.paid` and `.log.counter`.
- **AI to AI** (D-V110): a refused AI proposer pays the counter-offer itself when it is at most `maxPayment`, costs at
  most half its own gain from the treaty (its utility, valued at v) and at most a quarter of its funds; then the treaty is
  signed with the payment. `aiPayments` false stops it.
- **The deal page** (Realm Ledger `diplomacy/deal/<faction>`, linked from the leader page; D-V111): for each treaty 01's
  composer offers, the AI's willingness as a ten-cell bar with the three terms that weigh most, a link to the treaty's
  own page (`diplomacy/deal/<faction>.<treaty>`) with every term, the verdict and one row per payment (none, 5, 10, 25,
  50, 100 up to `maxPayment`, while the reader's faction can pay) with "Send": a proposal by envoy from the capital with
  the payment (01's envoy, `Envoy.amount`), answered on arrival. A counter-offer that still holds is a row with "Accept",
  answered at once. Sovereign or Lord only (`Outposts.mayCharter`). How much shows follows 01's `proposalPreview` and the
  reader's insight: nothing below Met; HINTS a bar rounded to 10 and the reasons' signs; FULL with Dealt insight the
  numbers and the verdict. With part 2a's visibility rules on, grievances show only from a delegation and the hidden
  agenda only once known; what is not shown is summed as "reasons you cannot see". The envoy's answer in chat adds the
  counter-offer line.
- **Commands** (op): `diplomacy deal <proposer> <ai> <treaty> [payment]` (the judgement and its terms), `diplomacy
  counters <faction>`, and a counter-offers line in `diplomacy day` (lapsed ones dropped daily).
- **Saved** in `DiplomacyRecord` (additive): `counters` (proposer, AI, treaty, ask, day).
- **Tests**: `OverhaulDealsTest` (7: the formula and 8.7's worked example, Reliability and grievance terms, a counter
  saved without cooldown and accepted with the due, the cap, the means and the economy switch, AI-to-AI payments,
  lapse and save, off); GameTest `OverhaulDealGameTests` (batch `colonynations_odeal`, X 940000): the leader page links
  the deal page, "Send" with 10 and with nothing puts envoys on the road carrying them, the envoy's arrival brings a
  counter-offer without cooldown that survives a save, "Accept" on the page signs the treaty and the player's faction
  owes the asked emeralds to the AI.

---

### 8.12 As built (Phase 5 part 3b1, 0.139.0-overhaul17): Military Access and alliance types

- **Switches**: `[overhaul.diplomacy]` gains `militaryAccess` (true) and `allianceTypes` (true). They run with the
  master switch, with or without the other diplomacy rules. Off, the treaty is not offered, every factor is 1, every
  bonus 0 and nobody grants access; saved bonds stay. The GameTest server has them off with the other diplomacy rules.
- **Military Access** (D-V114): a new treaty `military_access` (system `military_access`, needs Neutral standing or better, 60
  days; signing +6 opinion, breaking -20 opinion and -15 trust; game numbers) from `tools/textgen/content.py`.
  It is the second of spec 10's "two separate treaties" (01's `open_borders` stays the caravans-and-citizens one). The
  two sides' guards and armies may cross and resupply: 05's outposts may be founded on the other's land (`treatiesAllow`
  in `outpost_rules`, agreed with the Outposts thread) and an AI's war reach (05's `Staging.reach`) also measures from
  the towns of a faction that grants it access. A Military Alliance grants access too, and a vassal treaty grants it to
  the lord (`Alliances.grantsAccess`). The target's own towns never count, nor ruins or other dimensions.
- **Names** (D-V115): 01's `defensive_pact` is shown as "Defensive Alliance" and `alliance` as "Military Alliance", as
  in spec 10's table. Ids, saves and 04's treaty order are unchanged.
- **Alliance types and levels** (D-V116, `overhaul/diplomacy/Alliances`, pure): a Military Alliance carries one type,
  economic, research, religious or military, saved per pair in `DiplomacyRecord.bonds` (key `Relation.key`, so a
  renewal keeps its level). Level 1 at signing, 2 after 30 days, 3 after 90. Effects per level (game balance):
  economic: trade prices between the two -5 % (`TradeService` terms and in-person terms); research: 02's knowledge bonus
  in the faction's towns +10 % (`Network.day`, best level with anyone); religious: 07 devotion +2 a day in the faction's
  towns (`OverhaulHooks.devotion`, best level) and the ally's missionaries are welcome (no MISSIONARIES agenda opinion,
  no AI promise asking them to stop); military: the ally's share of a war's strength +5 % (`Wars.side`).
- **Who picks the type** (D-V117): an AI faction's alliances take the type of its primary goal (maritime commerce,
  mineral wealth, provisioning: economic; civic prestige, monumental legacy, seclusion: research; faith propagation:
  religious; any other: military). Between two AI factions the first side's goal decides; a new alliance with a player's
  faction takes the AI's. The player's Sovereign or a Lord changes the type on the leader page ("Make it ..."); a change
  starts again at level 1. Bonds are made and dropped once a day (`Alliances.day` in `DiplomacyDay`).
- **Leader page**: under the friendship rows, "Military Alliance, <type>, level n; the next level in d days" (or "top
  level"), the type's bonus line, and change buttons for the Sovereign or a Lord.
- **Commands** (op): `diplomacy alliance <a> <b> [type]` (show, or set the type as either side would).
- **Saved** in `DiplomacyRecord` (additive): `bonds` (a, b, type, since); invalid entries dropped on load.
- **Tests**: `OverhaulAlliancesTest` (9: levels by days, the AI type by goal, bonds made and dropped with the treaty,
  trade prices, a chosen type restarting the level, research, religious and military effects, access from the three
  treaties, reach from a partner's town but never the target's, a save round trip, off is neutral). No GameTest: the
  hooks are one line each in 01, 02, 05 and 07 code that their own GameTests run with the rules off (R-V75).
- **Not in this part**: war coordination, client states sharing wars and relations, and recurring payments (part
  3b2, section 8.13); confederation (part 3c).

### 8.13 As built (Phase 5 part 3b2, 0.140.0-overhaul18 provisional): client states, war coordination, recurring payments

- **Switches**: `[overhaul.diplomacy]` gains `clientRelations`, `warCoordination` and `recurringPayments` (all true),
  with the master switch (`OverhaulConfig.pactSettings`, `Pacts.Settings`). Off: no modifier (existing ones removed the
  next day), no request, no plan paid; saved plans and requests stay until their day passes. The GameTest server has
  them off with the other diplomacy rules.
- **Client states share relations** (D-V118, `Pacts.clients`, once a day in `DiplomacyDay`): a vassal treaty's client
  takes half its lord's opinion of every faction both have met, as one fixed modifier "Our overlord's friends and
  foes" (clamped -50..50, the lord's own share of its own lord left out, so chains do not echo). Sharing wars needs no
  new code: 04's vassal treaty includes the alliance, so an AI client already joins its lord's wars (`Wars.allies`).
- **War coordination** (D-V119, `Pacts.ask`, `engagement`, `target`, `day`): the attacker or defender of a running war
  asks its allies on that side for help against one enemy town (the weakest standing free town, or the capital). AI
  allies answer at once: yes with opinion of the asker 0 or more and the asker's Reliability Fair or better; a player's
  ally is not automated (shown as "decides in person"). At the next engagement of that war (`Wars.engage`) each yes adds
  the other half of that ally's strength (the half 01 does not count, times the military alliance factor) to the
  asker's side, and the attacker's siege goes to the named town while it stands. A request is spent by one engagement
  and kept 10 days, so a side asks at most once in 10 days. An AI side with allies and a chance below 0.5 asks by itself
  on the day. The leader page of an ally shows the open request or the two buttons (Sovereign or a Lord).
- **Recurring payments** (D-V120, `Pacts.start`, `payDue`; deal page and `Deals.installments`): a deal's payment may be
  offered 5 times, one every 10 days, from the signing day. The AI values it at 0.8 x the sum (`Pacts.worth`), so 10
  emeralds 5 times counts as 40 now; the sum stays within `maxPayment` (100). Each payment goes through `Treasury.pay`
  (category GIFT): an AI pays from its treasury, a player's faction owes a due paid by action. A plan ends when paid
  out, when the treaty no longer runs between the two, or when a side has ended. A counter-offer is asked as one
  payment. AI-to-AI deals still pay once.
- **Ledger**: deal page rows "Offer n emeralds 5 times, every 10 days: willingness w"; leader page rows for plans
  ("You pay ... payments left") and help requests.
- **Commands** (op): `diplomacy deal <proposer> <ai> <treaty> <payment> recurring`, `diplomacy plans <faction>`,
  `diplomacy request <from> <war> [target]`.
- **Saved** in `DiplomacyRecord` (additive): `plans` (payer, payee, treaty, amount, left, next) and `help` (war, from,
  target, day, accepted, refused, used); invalid entries dropped on load. `Envoy.installments` (0 or 1 = once).
- **Tests**: `OverhaulPactsTest` (12: half the lord's opinion and its removal, met factions only, worth and
  installments, a plan paid every 10 days, a plan ended with its treaty, a player's plan as dues, a request boosting one
  engagement and naming the target, refusal below opinion 0, request checks, a losing AI asking, a save round trip,
  off is neutral). No GameTest (R-V77).
- **Not in this part**: confederation (part 3c, section 8.14).

### 8.14 As built (Phase 5 part 3c, 0.141.0-overhaul19 provisional): confederation

- **Switches**: `[overhaul.diplomacy]` gains `confederation` (true), `confederationRule` ("culture", spec 10's default;
  "government" is its alternative, Q-V7) and `confederationChance` (0.25). Off: no check passes and nothing merges. The
  GameTest server has it off with the other diplomacy rules.
- **Who** (D-V121, `Confederation.check`, pure): two AI factions, neither a minor faction; one culture group (a culture's
  new optional `group` field, empty for the shipped five, so each culture is its own group) or, by the alternative
  rule, one government type; a Military Alliance, or a vassal treaty with the larger as lord, signed 90 days ago or
  more; each Friendly or better toward the other; neither at war; neither the vassal of a third faction; the smaller has
  at most half the larger's people. The larger is the one with more people, then more settlements, then the lower id:
  it rules. A player's faction never merged in this part (D-V122); since part 3d it may absorb an AI faction (8.15).
- **The merger** (D-V123, `Confederation.merge`): treaties between the two end; the smaller one's running treaties
  with third factions pass to the larger (a vassal treaty's lord too) unless the larger already has that type with
  them, then they end; every settlement moves (`Factions.moveSettlement`, as a cession), with its town purse; the
  faction treasury and held captives move; the smaller faction ends through `Factions.checkCapitals` (08's capital
  record and spec 10's borders, decrees and governors follow as for a cession). On the server each moved REAL colony
  goes to the larger faction's FakePlayer (`OrderService.handOver`, as a Free City's), and 05's outpost pressure table is
  rebuilt (`Pressure.invalidate`, agreed with the Outposts thread; no capture casus belli). One-way: nothing splits a
  confederation again.
- **AI** (D-V124, `Confederation.day` in `DiplomacyDay`): every 30 days each pair that may confederate merges with
  chance `confederationChance`, rolled from the pair and the day (a save reloaded on that day rolls the same).
- **Command** (op): `diplomacy confederate <a> <b> [now]` (shows both sides' people and the answer; `now` merges).
- **Ledger**: the log line "<smaller> joined <larger> in a confederation; n settlements passed".
- **Tests**: `OverhaulConfederationTest` (8: larger by people, 90 days of alliance, every refusal and the government
  rule, a lord absorbing its vassal, the merger moving settlements, treasury, captives and treaties and ending the
  smaller, the 30-day AI check, the fixed roll, off is neutral). No GameTest (R-V79).

### 8.15 As built (Phase 5 part 3d, 0.143.0-overhaul20 provisional): a player's faction absorbs an AI faction

Scott answered Q-V8 on 2026-12-08 (decision card, 20:44Z): "Yes, let my faction absorb them". D-V122 is replaced.

- **Switch**: `[overhaul.diplomacy] confederationPlayer` (true). It needs `confederation` on too. Off: the leader page
  shows no button and `check` refuses with `player_off`.
- **Who** (D-V125, `Confederation.check` with the player's faction as the larger side, `checkPlayer`, pure): the
  player's faction absorbs one AI faction that is not a minor faction; a Military Alliance, or a vassal treaty with the
  player's faction as lord, signed 90 days ago or more; the AI faction Friendly or better toward the player's faction;
  neither at war; the AI faction not the vassal of a third faction (nor the player's faction anyone's vassal); the AI
  faction has at most half the player's faction's people. No kin rule: a player's faction has no culture of its own.
  The AI agrees whenever these hold (no roll). The AI never absorbs a player's faction (`refuse.player`), and the
  30-day AI check never involves one. People of a player's real colonies are counted live from the colony (free
  citizens, captives left out, hook `Confederation.livePeople` set by the server), since a player's settlement record
  does not keep its population; AI towns keep their record's number.
- **The merger** (D-V126): as 8.14 (treaties, settlements, captives, the smaller faction ends). The treasury moves
  through `MoneyLedger.transferUpTo` into the player's faction, which is a payout delivered as emerald items to the
  capital (06's rule for a player's treasury). Each moved settlement becomes the player's (`Confederation.own`): a real
  colony, and any outpost (as 05's `Fates.transfer`), at once: `playerOwned` true and `ownerUuid` the faction's
  Sovereign; the server then hands the colony to the player's faction's FakePlayer (`OutpostFates.handOver` for an
  outpost, which also applies the hut cap; `OrderService.handOver` for any other town), and `syncRanks` gives the
  Sovereign (and, with `factions.multiplayer`, the members) their ranks, as for a captured outpost (D-O101). A town
  without a colony yet stays run by the AI town rules (only an AI-run town materializes, `Materializer`); it waits in
  `DiplomacyRecord.absorbed` and becomes the player's on the first server tick after its colony stands
  (`Confederation.settle`, `DiplomacyService.settleAbsorbed`, which runs whatever the switches say). A town that is
  razed or leaves the player's faction first leaves the list. The AI-to-AI merger now also uses `OutpostFates.handOver`
  for a real outpost (agreed with the Outposts thread).
- **Capital record**: both mergers first call 08's `Capitals.merged(state, smaller, larger, day)` (Capitals PR 172), so
  the smaller faction's capital record notes a merger, not a captured capital: no loss, no `CapitalLostEvent`, no
  capture news; 08's leader keeper releases the old leader citizen.
- **Leader page** (D-V127): toward an AI faction the reader's faction is allied with, or lord of: "Absorb <name>" with
  its towns and people, "Absorb" asks, then a warning that it cannot be undone and "Absorb <name> now". Only the
  Sovereign may press it (members see a line saying so); a refusal shows its reason. The page then shows the result
  and a link back.
- **Command**: `diplomacy confederate <a> <b> [now]` puts a player's faction on the absorbing side.
- **Tests**: `OverhaulAbsorbTest` (6: no kin rule and the AI never absorbs a player; every refusal; live people of a
  player's colonies; the merger making real towns the player's at once and a planned town once its colony stands, the
  treasury paid out; stale entries dropped; the 30-day AI check leaves the player alone). No GameTest (R-V81).

## 9. Minor factions, envoys and suzerains

### 9.1 Minor factions

- A minor faction is a `Nation` with kind MINOR (as built: kind AI with `Nation.minor`, D-V39) and one settlement; it never founds a settlement or outpost and never
  joins a faction by planning. Its settlement's siteTier is whatever its site is.
- **At world generation:** about `minorPerRegions` (1 per 6) regions, chosen by `hash(seed, region) mod 6 == 0` among
  regions whose site is a minor settlement site (never a province capital site), get a minor-faction town, planned
  lazily like other AI towns (explored check, site screen, founding as today; docs 17). These are in addition to the
  regular AI towns of the planning squares.
- **Institutions (datapack game design, 0.1):** a minor faction takes a culture from the biome (as `Founding` does), a
  government from the list its `minor_factions/` templates allow (starting list: Mining Free Town, Clan Chiefdom, Holy
  Lordship, Polis and Merchant Republic; Military Order State, Sultanate and Ecclesiastical Principality not offered),
  and a religion from 07. A Free City (4.2) keeps the culture and religion it had and takes one of these governments.
- **Unique bonus:** each template in `minor_factions/` names a bonus from its government's documented economy (for
  example a mining town's ore and emeralds) and a resource the suzerain may buy at its own price.

### 9.2 Envoys

- **Earning:** every 10 days a faction gains floor(Influence / 25) envoy tokens (0..4), and spends nothing else; the
  Influence itself is not spent (D-V12: the spec says envoys come "from Influence"; Influence stays for 01 and 07 uses).
- **Sending:** a token placed with a minor faction stays there until war between them or a denouncement of the minor
  faction ends it (then all that faction's envoys there return as tokens).
- **Bonuses** (this project's own; the 1/3/6 steps are the spec's, see R-V10):

| Envoys placed | Bonus to the sender |
|---|---|
| 1 | +5 opinion with the minor faction; its market prices -5% for the sender |
| 3 | +1 culture a day in the sender's nearest settlement; the template's small bonus |
| 6 | the template's large bonus |

### 9.3 Suzerain

The faction with the most envoys there, and at least 3, is suzerain; on a tie the current suzerain keeps it, else no
one is. The suzerain gets the unique bonus and resource access, and may **levy** the minor faction's guards: up to 4
guards for 10 days at 8 emeralds each, once per 30 days (they fight in its next engagement, 01's war strength). AI
factions place envoys by strategy: Hegemonic and Opportunist (04) toward minor factions near their rivals, Balance
toward those near the runaway leader.

*Worked example.* Scott has 4 envoys with a mining town, AI X 4, AI Y 3. A tie at 4 with no current suzerain: no one is
suzerain. Scott places a fifth: 5 > 4 >= 3: Scott is suzerain and may levy 4 guards for 32 emeralds.

### 9.4 Conquest and liberation

A minor faction can be conquered (its town captured, section 12) or liberated (restored if it was destroyed, 12).

### 9.5 As built (Phase 6 part 1, 0.144.0-overhaul21 provisional): minor faction templates and towns placed in the world

- **Templates.** Data `minor_factions/<id>.json` (5 files from `tools/textgen/overhaul.py`, schema
  `minor_faction.schema.json`, validator `minor_faction_checks`, loaded into `Content.minorFactions` as
  `data/MinorFactionDef`): `government`, `weight` (1), a `small` and a `large` bonus (kind one of influence, stability,
  legitimacy, emeralds, defense, strength, prices, and an amount), a `resource` the suzerain may buy and the `tiers` the
  town may start at (hamlet, village). The five: mining_free_town (5 emeralds every 10 days; +10 % war strength; ore),
  clan_chiefdom (+5 % defense; +10 % war strength; food), holy_lordship (+2 Stability; +3 Legitimacy; luxury), polis
  (+0.25; +0.75 Influence a day; stone), merchant_republic (8 emeralds every 10 days; 10 % lower prices; goods). The
  bonuses are game design (corrected spec, design 0.1) and do nothing until part 2 (suzerains) reads them.
- **Governments of minor factions.** `MinorFactions.governments(content)`: the templates' governments the content has,
  else Phase 3's list. Free Cities (4.2) now draw from it, so a Free City may also become a Polis or a Merchant Republic
  (D-V128).
- **Where.** Pure `overhaul/order/MinorFactions`: a region is chosen when `floorMod(roll(seed, region), minorPerRegions)
  == 0`, `roll` = `Rng.mix` of the world seed, a salt and the region id's hash. A chosen region holds a town when it is a
  minor site (`minorSite`: in a province, not the province's generated or current capital site, no settlement). 01's
  `SiteWatcher.planMinors` runs after the planning rings each scan (40 ticks): for each player, each generated region of
  the player's dimension within the planner's radius (`planRadiusRegions` x the planner's region size + 512 blocks) that
  is a chosen minor site gets the usual checks (distance to settlements, colony nearby, site screen, explored chunks,
  region settled) under key `minor|<dimension>|<region>`, so its planned and rejected marks stay apart from the
  planner's regions. The site is the middle of the region's site chunk (`MinorFactions.site`).
- **The town.** `MinorFactions.found` (in `SiteWatcher.plan` for those keys): culture from the biome
  (`Founding.chooseCulture`), a template drawn by weight, an ABSTRACT settlement at one of the template's tiers, a new AI
  faction with `minor` set, the template's government (`Governments.setUp`), style pack by culture and government, a
  colour away from its neighbours, history FOUNDED, relations with AI factions whose capital is within `relationRadius`
  (as a new AI faction in `Founding`), and a `MinorRecord` with origin `world` (D-V129). Then as any planned town:
  `SettlementPlannedEvent` and 08's `afterFounding` (a capital record; 08's capital kit skips minor factions).
- **Independence.** `FreeCities.joinDay` never moves a world minor faction's town (D-V130); only conquest (Phase 7) or
  later diplomacy takes it. Its Ledger line reads "An independent town (a minor faction) since day N", the `allegiance`
  command's line the same.
- **Config** `[overhaul.minors]`: `worldMinors` (true), `minorPerRegions` (6, 2..50); `OverhaulConfig.minorSettings()`
  is off while regions are off; `RegionService.tick` sets `MinorFactions.settings`.
- **Command** `/colonynations overhaul minors`: every minor faction (government, origin, town, tier, day formed), then
  how many of this dimension's generated regions are chosen minor sites and how many are settled.
- **Tests** `OverhaulMinorFactionsTest` (7): the five templates; about 1 region in 6 chosen (6,000 ids) and the roll
  fixed by seed; only neutral non-capital sites in a province; draw by weight; a planned town, its faction, record and
  neighbours, same roll same result; a world minor never joins by pressure; the site chunk. No GameTest in this part
  (R-V83).

### 9.6 As built (Phase 6 part 2, 0.145.0-overhaul22 provisional): envoys, suzerains and levies

- **Tokens.** Pure `overhaul/order/MinorEnvoys`. Every 10 overhaul days (`OverhaulRecord.envoyDay`, the grant day rounded
  down to a multiple of 10) each faction with a government that is not a minor faction gains floor(Influence / 25)
  tokens (0..4) into `OverhaulRecord.envoyTokens`; Influence is not spent (D-V12). At most `TOKEN_CAP` 8 unplaced
  (D-V131, a game choice: the spec sets no limit, and an AI with Influence 100 would otherwise hoard 40 in 100 days).
- **Sending.** `send(state, sender, minor, day)`: refused when the switch is off, the sender ended, the target is not a
  standing minor faction, or it is the sender itself, at war with it, a denouncement stands either way between them, or
  no token is left (`Verdict`, lang `colonynations.overhaul.envoy.verdict.*`). The envoy goes to `MinorRecord.envoys`.
  Each day (`MinorEnvoys.day`, at the end of `DiplomacyDay.run`) the envoys of a faction at war with the minor faction,
  or with a denouncement standing between them, come back as tokens (up to the cap); envoys of an ended faction are
  dropped; all envoys come back when the minor faction ends.
- **Opinion.** One envoy or more: an opinion modifier `colonynations.overhaul.envoy.modifier` of +5 (FIXED, no expiry) on
  the relation between the sender and the minor faction; gone with the last envoy and when envoys are switched off.
  The design's -5 % prices at the minor faction's market and the 3- and 6-envoy bonuses came in part 3 (D-V132, 9.7).
- **Suzerain.** `suzerain(envoys, current)`: the most envoys and at least 3; on a tie for the most the current suzerain
  keeps it when tied, else no one. `MinorRecord.suzerain`, `suzerainSince` (Colony Nations day). Design 9.3's worked
  example is a unit test; placed one at a time the first faction to reach 3 becomes suzerain and keeps ties.
- **Levy.** The suzerain may levy guards: one per 3 people of the minor town, at most 4, for 10 days, at 8 emeralds
  each paid to the minor faction (`Treasury.pay`, `Category.MERCENARIES`: an AI pays now, a player's faction owes a due),
  once per 30 days (`lastLevyDay`). In `Wars.engage` (after war coordination's boost, before the raid-free engagement)
  each side adds `levyStrength`: guards x (0.5 + 0.5 x the minor town's average building level) x the minor faction's
  war factor (01's `Wars.factor`), then the levy goes home (`levyUsed`): "they fight in its next engagement" (D-V133).
  A levy also ends when the suzerainty passes to another faction.
- **AI placement** (design 9.3 last lines, D-V134): on an AI faction's review day (every 10 days by its id) it places all
  its tokens one at a time where `aiScore` is highest: closeness e^(-d / 2000) from its capital to the minor town (0 in
  another dimension) x max(0, 1 + 1 for each of its Hegemonic or Opportunist strategy records (04) whose target has a
  settlement within 1,500 blocks of the town + 1 for each Balance record with a runaway leader there + 0.5 when this
  envoy makes it suzerain - 0.5 when it already leads by 2). Nothing below 0.05. With 04 off there are no strategy
  records, so the nearest minor faction gets the tokens.
- **Ledger.** The leader page of a minor faction (Diplomacy chapter): envoys there (the reader's and those of factions
  the reader knows), the suzerain or the rule, "+5 opinion" while the reader has one there, tokens to send, placed, next
  grant and days to it; for a Sovereign or Lord "Send envoy" (`envoy_send`) or why not; for the suzerain "Levy guards"
  (`envoy_levy`) with guards, days and price, or the running levy, or the day it may be levied again.
- **Config** `[overhaul.minors]`: `envoys` (true), `aiEnvoys` (true), `levies` (true); off on GameTest servers
  (`diplomacyRules=false`; hook `DiplomacyService.testEnvoys`). **Command** `overhaul minors` adds an envoys and suzerain
  line per minor faction; `overhaul minors envoy <faction> <minor>` and `overhaul minors levy <faction> <minor>` (op).
- **Saved:** `MinorRecord.envoys`, `suzerain`, `suzerainSince`, `levyBy`, `levyGuards`, `levyDay`, `lastLevyDay`;
  `OverhaulRecord.envoyTokens`, `envoyDay`, `envoyRunDay` (additive, schema 2).
- **Tests** `OverhaulEnvoysTest` (7): the suzerain rule and the worked example, sending and the levy due, the levy fights
  once and waits 30 days, tokens from Influence with the cap, war and denouncement send envoys home and the opinion goes,
  AI placement near its prey, repair. GameTest `OverhaulEnvoyGameTests` (batch `colonynations_oenvoy`, X 950000): "the
  suzerain needs at least 3 envoys and the most envoys" through the leader page's buttons, then the levy and a save.

### 9.7 As built (Phase 6 part 3, 0.146.0-overhaul23): what envoys give

Pure `overhaul/order/MinorEnvoys`; recomputed at the end of each overhaul day's envoy step (`apply`), after the AI has
placed its tokens. All numbers are this project's own (spec 10: "this project's own bonuses"; R-V10).

| Envoys of the faction there | It gets |
|---|---|
| 1 or more | +5 opinion (part 2); the minor faction's market prices x 0.95 for it (`tradeFactor`) |
| 3 or more | +1 culture a day in its settlement nearest the town (same dimension; ties: the lower id), `OverhaulRecord.envoyCulture`, added to C(s) in `BorderService.culture`; the template's small bonus |
| 6 or more, or suzerain | the template's large bonus (once, not twice for a suzerain with 6) |
| suzerain | the template's resource bought at the town's own price; the levy (part 2) |

- **Bonus kinds** (data `minor_factions/`, `MinorFactionDef.BONUSES`) go to `GovState.envoys` (rewritten each overhaul day,
  like 08's `GovState.capital`): `stability` and `legitimacy` move the stat's target (`GovStats.target`); `influence` is
  added per day (`GovStats.influencePerDay`); `strength` multiplies 01's war factor by (1 + v) (`Wars.factor`, so AI war
  choices see it); `defense` multiplies the defender's side by (1 + v) in an engagement (`Wars.engage`; the lang says
  "defense of your settlements"); `emeralds` are paid every 10 overhaul days on the token grant day as trade income
  (`Treasury.income`, `Category.TRADE`), made by the minor faction's trade and not taken from its treasury (D-V136);
  `prices` multiplies the price factor at that minor faction's markets by (1 - v) (D-V135). Several minor factions add up.
- **Prices.** The factor is used like the market fair's (buying x f, selling pays x (2 - f)) in `TradeService.terms` and
  `personTerms`, never below 0.5. The trade screen's "x % lower" line already reads the fair factor.
- **Resource access** (spec "resource access"; D-V137): `Market.Terms.own` (new component; the old constructors keep
  null) names the resource the buyer pays the town's own price for: base x market, without the relation, agreement or
  third-party factors, when that is lower than the normal price (at Allied the normal price can be lower and stays).
- **Ledger.** The leader page of a minor faction lists what envoys there give (1, 3, 6 or suzerain, the resource) and, in
  green, what the reader's envoys give it now (prices, the culture and its town, the bonuses, the resource).
- **Off.** With `overhaul.minors.envoys` off every `GovState.envoys` and the culture map are cleared on the next overhaul
  day, and the price factor and resource access stop at once; envoys stay placed.
- **Tests** `OverhaulEnvoyBonusTest` (5): the 1/3/6/suzerain steps and the price factor, stat targets, war factor and
  emeralds on the grant day only, culture to the nearest town and the defense bonus, the resource at the town's own
  price (lower than Cold, unchanged at Allied), switching off. GameTest `OverhaulEnvoyGameTests` now uses a merchant
  republic and checks the suzerain's rows, price factor and resource.

---

## 10. Coalition Crises and the Grand Council

### 10.1 Coalition Crises

**Triggers** (data `crises/`): a faction captures another faction's capital (08's occupation); razes a settlement; captures
a holy city (a settlement with 08's Great Temple, `great_temple`); passes 04's runaway threshold (D-P40's R >= 0.5 in the
eyes of at least half the AI factions that know it). At most one crisis per target at a time and `maxCrises` (2) in the
world.

**Joining.** Each AI faction F that knows the target T scores:

    J(F) = 0.5 x Threat(F <- T) + 0.3 x G(F <- T) / 100 - 0.3 x opinion(F -> T) / 100 + 0.2 x agendaFit
           - 0.4 x [F is allied with or a client of T]
    joins the coalition if J >= 0.25; joins T's side if J <= -0.25 and F is allied with or a client of T; else stays out

Threat from 04 (`power/threat`, 0..1); agendaFit 1 if an agenda condition names the trigger (for example a zealot and a
holy city), else 0. Scott chooses his side on the crisis card (or none).

*Worked example.* T took a capital. F: threat 0.6, G 40, opinion -20, agenda fit 0, not allied: J = 0.30 + 0.12 + 0.06 + 0
- 0 = **0.48**: F joins the coalition.

**Goals and resolution** (per crisis type, `crises/`): capital taken: coalition "free the capital (end T's occupation)
within 40 days", T "hold it 40 days"; raze: coalition "take one of T's settlements within 60 days"; holy city: as the
capital; runaway: coalition "take any settlement of T or force a peace term within 80 days", T "lose no settlement for 80
days". The first side whose goal is met wins; if the time runs out, the defending goal (T's) is met.
- **Winners:** each member +15 Influence, +10 opinion with each other member for 100 days, Reliability +5.
- **Losers:** -10 opinion with every winner for 100 days, -20 Influence; T, if it lost, also G 20 held by each winner.

### 10.3 As built (Phase 6 part 4, 0.147.0-overhaul24 provisional): Coalition Crises

- **Data** `crises/<id>.json` (4, from `tools/textgen/overhaul.py`, schema `crisis.schema.json`, validator
  `crisis_checks`; `data/CrisisDef`): `capital_taken` (trigger `capital`, goal `free`, 40 days, agendas honour_bound,
  homeland_defense), `settlement_razed` (`raze`, `take`, 60), `holy_city_taken` (`holy_city`, `free`, 40, zealot,
  faith_propagation), `runaway_power` (`runaway`, `take_or_peace`, 80, hegemony, schemer); rewards per type (win +15
  Influence, +10 opinion, +5 Reliability; lose -20 Influence, -10 opinion; opinion for 100 days). Grievance rule
  `crisis_lost` (G 20). Crisis types are game design, not historical claims (corrected spec, design 0.1).
- **Pure `overhaul/diplomacy/Crises`** (state in `DiplomacyRecord.crises`, `crisisWatch`, `crisisSeq`; at most
  `HISTORY` 10 resolved kept). `day` (Colony Nations day, from `DiplomacyDay` after envoys) reads today's trigger
  conditions as keys "trigger|settlement|victim|target" and starts a crisis only for a key that was not there yesterday
  (D-V138): **capital** = 08's `CapitalRecord.takenCapital` still held by an enemy in a running war
  (`Capitals.occupier`); **holy city** = a standing Great Temple core (level >= 1) of a faction held by an occupier or
  owned by another faction; **runaway** = 04's `StrategyRecord.runaway` >= 0.5 from at least half (and at least 2) of the
  AI factions that know the target (D-P40's numbers); **raze** = Phase 7 calls `Crises.razed`. One crisis per target,
  at most `maxCrises` running.
- **Joining** (design 10.1 exactly, `Crises.score`): the victim joins the coalition first; each AI faction that knows T
  joins at J >= 0.25 unless bound to T, takes T's side at J <= -0.25 when bound (allied, or a client by vassal treaty);
  agendaFit = one of its agendas (public or hidden) is named by the type. Members join every running war against T as
  allies of T's enemy, supporters as T's allies (`War.attackerAllies` / `defenderAllies`, which add strength in
  `Wars.side`); no new war is declared (D-V139).
- **Goals** (`goalMet`): `free` = the settlement is neither T's nor occupied by T; `take` = a coalition member owns or
  occupies a settlement T held at the start; `take_or_peace` = that, or a war that ended after the start with a
  coalition member as winner against T. Coalition wins when the goal is met or T is gone; T's side wins when the time runs
  out or the coalition is empty. Rewards (`reward`): winners Influence (clamped 0..100), Reliability, FIXED opinion
  modifier `crisis.modifier.won` between winners who have met; losers Influence and `crisis.modifier.lost` toward each
  winner; T, when it lost, `crisis_lost` from each winner.
- **The player** (spec "Scott chooses his side"): the Realm Ledger page `diplomacy/crises` (`overhaul/ledger/CrisisPage`,
  linked from the own leader page) lists running crises (goal, last day, coalition, T's side) and the last ones; the
  Sovereign or a Lord presses "Join coalition", "Take its side" (only when bound to T) or "Stay out", once
  (`Crises.choose`, verdicts OK/OFF/UNKNOWN/INVOLVED/NOT_BOUND/CHOSEN); each reward is shown before choosing (Rule 10).
  A player victim is in the coalition from the start. Unmet factions show as "Unknown faction" (D-V140).
- **News**: `CrisisStartedEvent`, `CrisisResolvedEvent` (API events) and a gold chat line to every player.
- **Config** `[overhaul.crises]` `enabled` (true), `maxCrises` (2, 1..10); off on GameTest servers unless
  `DiplomacyService.testCrises`. Commands `/colonynations overhaul crises` and `... crises start <trigger> <target>
  [victim]` (op; the victim's capital is the settlement to free).
- **Tests**: `OverhaulCrisesTest` (8: the worked example J = 0.48, a captured capital with joiners and war allies,
  coalition win with rewards and grievances, time-out win for T, holy city and runaway triggers, the player's choice,
  limits and a save round trip, off); GameTest `OverhaulCrisisGameTests` (batch `colonynations_ocrisis`, X 960000): a
  crisis posts its event and the player joins the coalition from the Ledger page.

### 10.2 Grand Council (optional, Phase 8, default off)

An assembly of all factions that met one another, meeting every 60 days: each member proposes at most one resolution
from a fixed list (data: trade rules, embargo on a faction, recognise a claim, ban razing for 120 days); votes are 1 per
faction plus 1 per 10 Influence spent; a passed resolution binds all members for 120 days and breaking it is breaking a
treaty (8.3). Off by default; designed in detail in Phase 8 only if Scott turns it on (spec 6.8).

---

## 11. Sieges

### 11.1 The siege

- **Start:** an army camped around a settlement. AI against AI: abstract (01's war engagements): an engagement of type
  siege at a chosen settlement starts the siege record. Against a loaded AI town: the existing capture clock (player
  forces in the Town Hall area) is the assault (11.3). Against Scott's colonies: the siege is the timer, raids and
  interdiction; block damage stays off (MineColonies protection, 01).
- **Surrender timer** (in-game days, counted in game time, 13.1):

      T = clamp(2 + 0.5 x foodDays + 0.5 x guards, 2, 20)      x 2 if the settlement has a harbour and is not blockaded
      x 1.2 with a Military governor (6)

  foodDays as in 5.1; a harbour = the settlement's role `port` (`settlement_roles/port`) or `terrain` coastal with a
  port building; blockaded = the besieger has naval capacity (03's naval drive, a `bridge_harbor` project, or the
  Jarldom's ship levy decree for the defender only) and a coastal settlement within 64 chunks. Lifting the siege (no
  besieging engagement for `siegeLapseDays` 3) resets it. When T runs out the settlement surrenders: capture (12).

*Worked example.* 12 food days, 6 guards: T = 2 + 6 + 3 = **11 days**; a harbour, not blockaded: **22 days**; with a
Military governor 26.4. The same town blockaded: 11 (13.2 with the governor).

- **Siege works:** the besieger builds equipment E, +1 a day (+0.5 with 08's Arsenal core building `arsenal`); an assault
  is possible once E >= E_req = 2 (unwalled) or 4 (walled: province and faction capitals, outposts with a wall level).
- **Assault:** AI against AI: one roll P = S / (S + held) as `war/Sieges` does today; success = capture now. Player
  forces against an AI town: the existing capture clock (`WarService.captureStep`, 300 s in the Town Hall area) is the
  assault and needs E >= E_req only for walled towns (D-V13: for the player the equipment is abstract).
- **Scott's colonies:** an AI siege uses the timer, `WarService.launchRaid` raids (only while raiders cannot break
  blocks) and interdiction (caravans stopped, output x 0.75). When the timer runs out, Scott's colony pays a surrender
  term instead of changing hands (an indemnity of 20% of his faction's 30-day income and the war's target
  settlement occupied in the war score), unless `playerColoniesCanBeCaptured` (default false; Q-V4): capture would
  remove him from his own colony (ground truth item 5).

### 11.2 Timers and saves

A siege record keeps its start game tick, accrued days and equipment, saved in `WorldState`; game time stops while the
single-player game is paused (ground truth item 8), so quitting mid-siege and reloading resumes exactly. The GameTest
"siege and grievance timers freeze while paused and resume exactly after save and reload" checks the record against
game time (a paused integrated server cannot be driven from a GameTest: the test stops ticking the timers the way a
pause does and saves and reloads the record; the real pause is an in-game check, R-V12).


### 11.3 As built (Phase 7 part 1, 0.148.0-overhaul25 provisional): siege camps between AI factions

Pure `overhaul/siege/SiegeCamps` and `SiegeRecord`, saved in `OverhaulRecord.sieges` by the besieged settlement's id
(additive; schema stays 2). Config `[overhaul.sieges]`: `enabled` (true), `lapseDays` (3, 1..30); off on the GameTest
server (the diplomacy property) unless `DiplomacyService.testSieges` is set. Off: every siege engagement assaults at
once, as before Phase 7, and saved camps wait (a camp left over is lifted by the lapse rule once sieges are on again).

- **Where the camp comes from.** 01's engagement (`Wars.engage`, AI against AI, the attacker ahead with p >= 0.5) picks
  the town as before, except that a town the attacker already camps around in this war comes first
  (`Wars.campOrTarget`, `SiegeCamps.camp`: the oldest camp). `SiegeCamps.assault` starts the camp on the first
  engagement (base timer set then) and answers whether the works are enough; if not, the engagement is a field battle
  and the camp keeps building. Enough works: the assault is 01's siege roll unchanged (P = S / (S + held)).
- **Timer.** Base = clamp(2 + 0.5 x foodDays + 0.5 x guards, 2, 20) x 1.2 with a Military governor (06's `Governors.of`),
  set when the camp starts. foodDays = food stock / the town's daily food need (`Economy.consumption`; 10 when nobody
  eats); guards = `WallDay.guards` (guard towers 1 each, barracks its level, at most the people). Each day the timer is
  the base x 2 while the town has a harbour and is not blockaded (checked daily, so ships arriving shorten it).
  Harbour = role `port`, or terrain `coastal` with a fisherman's hut (D-V142). Blockaded = the besieger has naval
  capacity (03's `TerritoryInputs.naval`: naval drive or Seafaring; or a working `bridge_harbor` project) and a standing
  coastal settlement of its own in the same dimension within 64 chunks (1,024 blocks) of the town.
- **Works.** +1 a day, +0.5 with a standing 08 Arsenal core building (`CapitalRecord.core` type `arsenal`); needed 2,
  or 4 against a walled town: a faction capital, a province capital (`SiteTiers.provinceCapital`), an AI capital with a
  wall (`OverhaulRecord.walls` level > 0) or an outpost with a wall level.
- **Days.** `SiegeCamps.day` runs in `Wars.day` for each running war before its engagement, once per Colony Nations day
  (`lastDay`: the same day twice counts nothing, so a paused game, which starts no day, freezes the camp; a save and
  reload resumes it exactly). A camp is lifted when the war no longer runs, the town is a ruin, changed hands or is
  occupied, the besieger is gone, or no engagement went for it for the war's engagement interval plus `lapseDays`
  (D-V141). Camps of ended wars are pruned each day.
- **Surrender.** When the days reach today's timer the town surrenders: `Wars.siegeWon` with log key
  `siege_surrendered`, the same capture as a won assault (outposts change hands through `Cession.capture`, other towns
  are occupied; +15, +25 for the capital; losses and captives as a won siege; news SIEGE_WON) (D-V143).
- **Command** `/colonynations overhaul sieges`: each camp with besieger, day of today's timer, works of those needed.

Not in this part: capture choices (12, part 7b), Scott's colonies under an AI siege and the Ledger siege tracker (part
7c, built in 12.4), and the Jarldom's ship levy decree as naval capacity (D-V144).

Tests: `war/OverhaulSiegesTest` (8: the worked example of 11.1 (11, 22, 13.2, 26.4; blockaded 11), town inputs,
works before the assault through `Wars.engage`, surrender through `Wars.day`, harbour and blockade, lifting, save
round trip, off); GameTests `OverhaulSiegeGameTests` (batch `colonynations_osiege`, X 970000): "a harbour doubles the
siege timer unless blockaded" (T 8, then blockaded 4, surrender on day 5) and "siege timers freeze while paused and
resume exactly after save and reload".

---

## 12. Capture choices

Offered to the capturer when a siege ends in capture (a decision card for Scott in the Ledger's War chapter, spec 8;
chosen by an AI from its agenda, government and goal). Choices and their availability are data (`capture_options/`),
game design (0.1). Defaults, from the corrected spec's table:

| Choice | Effect (starting values) | Availability |
|---|---|---|
| Occupy | the settlement changes hands intact; O conquest term (5.1); Allegiance starts at 40; captives held there released | all |
| Loot and Occupy | as Occupy, plus the capturer takes 30% of the town's stock and purse (06; Scott's share delivered as emeralds); AI simulated town: every building -1 level (min 1); REAL AI colony: its stores emptied by 50% where chunks are loaded (no level change until `ISchematicProvider#setBuildingLevel` side effects are known, R-V13); Scott's colony (only if capture is allowed): stores only, no block damage; extra Conq -20; G 25 to the owner; opinion -20; captives taken | all |
| Sack | loot as above, then leave: the town stays with its owner, buildings -1 level (AI), part of the population killed (starting value 30%), O -40 there; G 30; captives taken | factions with 02's Raiding and Tribute goal, or governments flagged `canSack` in datapack |
| Raze | the settlement is burned and left as ruins; its population is killed (`razeOutcome` `casualties`, the default) or becomes refugees (`refugees`, below); captives held there killed; its region becomes neutral; G 50 to the owner, third parties as 8.4; a Coalition Crisis trigger | all, against AI towns; never against Scott's colonies by default (`razePlayerColonies` false) |
| Liberate | the settlement goes to its original owner, a faction that no longer exists, which is restored with it (a new `Nation` with the old id, name and government); captives freed; opinion of it +40 toward the liberator | only if the original owner was destroyed (ended) |
| Subjugate | the owner becomes a client state (vassal treaty, 04) of the capturer and keeps the settlement; captives taken | only if it is the owner's last settlement |

**Raze outcome** (world setting `razeOutcome`, D-V112): `casualties` (the default, as in the strategy series) or
`refugees`. Deaths: a simulated town's population goes to 0; in a REAL colony the citizens are removed (Phase 7 decides
how, through MineColonies' API, and records it in the ground truth first). Ruins: Removal's RUINS mode, so every
container stays where it was (ground truth item 6; never `deleteColony` with `canDestroy`, never REMOVE). The region
stops counting a ruin as its settlement (D-V14), so it is neutral although MineColonies keeps the ruin's claims (the
claims protect the ruin's blocks).

**Refugees** (with `razeOutcome` `refugees`). A razed settlement's population is shared among settlements within 128
chunks of factions that are not the razer and not at war with the razed settlement's owner, weighted by
1 / (1 + distance / 16), each receiving at most 25% of its own population; the rest goes to the nearest such settlement.
Each receiver gets O -10 for 20 days and the people (simulated: population; REAL: citizens moved with
`core/OutpostFates.leave`'s method, `OutpostColonies.moveAll`, or added as simulated population when the receiver is
simulated).

*Worked example (refugees).* A razed town of 40: receivers A (60 people, 10 chunks away, weight 1/(1 + 10/16) = 0.615)
and B (20 people, 40 chunks away, weight 1/(1 + 40/16) = 0.286). Uncapped shares are 40 x 0.615/0.901 = 27.3 and
40 x 0.286/0.901 = 12.7. The caps are 25% of each receiver's own population: A 15, B 5. So A takes 15 and B takes 5, and
the 20 left over go to the nearest receiver, A. Result: A gets 35 and B gets 5, and both get O -10 for 20 days.

**Captives** are the captured defenders and part of the population. The capturer keeps, ransoms or exchanges them
through the deal screen (8.11). Kept captives use 01's captive mechanics (`war/Captives`) where it provides them,
otherwise they are released after a set time; 01 applies its own rules to its own mechanics (for example its
courtship exclusion and Colony Relations' veto).

### 12.1 As built (Phase 7 part 2a, 0.149.0-overhaul26 provisional): Occupy, Loot, Sack and Raze for AI captures

Data `capture_options/` (schema `capture_option.schema.json`, validator `capture_checks`, written by
`tools/textgen/overhaul.py`), read into `Content.captureOptions`. Each option: `order`, `when` (`all`, `sack`,
`liberate`, `subjugate`), `holds` (`occupy`, `leave`, `ruin`, `liberate`, `client`), `simulatedOnly`, `lootShare`,
`levelLoss`, `killShare`, `orderHarm` and `orderDays`, `grievance` (a `grievance_rules/` id), `opinion` and `opinionDays`,
`captives` (`take`, `release`, `kill`, `free`), `sackGovernments`, `sackGoals`, and the AI weights `aiBase`, `aiGoals`,
`aiGrievance` (per grievance point against the owner) and `aiCapital` (when the town is the owner's capital). This part
ships Occupy, Loot, Sack and Raze; Liberate and Subjugate come in the next part.

Pure `overhaul/capture/Captures`; config `[overhaul.capture]`: `enabled` (true), `razeOutcome` (`casualties`, or
`refugees`), `razePlayerColonies` (false). Off on the GameTest server unless `DiplomacyService.testCapture` is set. Off:
every capture is 01's occupation, as before Phase 7.

- **When.** `Wars.siegeWon` (a won assault or a surrender, D-V143), after 01's capture: an outpost that changed hands
  through `Cession.capture` keeps 05's rule and gets no choice; otherwise, when both factions are AI, the captor picks
  with `Captures.choose` and `Captures.apply` runs after the war log line (`capture_<id>`). Scott's choice and AI
  captures of his colonies are part 7c.
- **Open options** (`Captures.refusal`): Raze is refused against a colony of a player faction unless
  `razePlayerColonies` is on ("player"); Sack and Raze are refused against REAL colonies in this part ("real", D-V146);
  Sack needs the captor's government in `sackGovernments` (the Jarldom, D-V150) or its goal or second goal in
  `sackGoals` (Raiding and Tribute); Liberate and Subjugate answer "later".
- **The AI's choice.** Weight = `aiBase` + `aiGoals` of its goal (+ half for its second goal) + `aiGrievance` x the
  captor's grievance score against the owner + `aiCapital` for the owner's capital. The highest weight wins; ties go
  by `order`, so the result is the same on every run. Defaults: Occupy 1.0 (+0.5 for a capital); Loot 0.6 (+0.8
  Raiding and Tribute, +0.3 Mineral Wealth); Sack 0.3 (+0.9 Raiding and Tribute); Raze 0.05 + 0.012 per grievance
  point (so it wins only above about 80 grievance points against a town that is not a capital).
- **Effects** (`Captures.apply`):
  - Occupy: 01's occupation unchanged (D-V145); captives that the owner holds in this town, its capital, are released;
    none taken.
  - Loot: 30% of every stock to the captor's capital, 30% of the town's purse to the captor's treasury
    (`MoneyLedger.transferUpTo`, category `PLUNDER`); a simulated town's buildings -1 level (at least 1); public order
    -20 for 30 days there (D-V148); grievance `loot` and opinion -20 for 60 days to the owner; 01's captives taken.
  - Sack (simulated towns only): loot as above, 30% of the people killed (at least 1 left), O -40, grievance `sack`
    (new rule, 30), opinion -30; the town leaves `occupied`, so it stays with its owner at the peace; captives taken.
  - Raze (simulated towns only): the town becomes a RUIN with no people (`casualties`) or its people go as refugees
    (`refugees`), captives the owner held there are killed, grievance `raze` (50) and opinion -50, it leaves
    `occupied`, `OverhaulRecord.razedBy` records the razer (read with `Captures.razedBy`, for 08's loss cause), and
    `Crises.razed` runs (10.3's raze trigger).
- **Refugees** (`Captures.refugees`, `share`): standing towns in the same dimension within 128 chunks, not the
  razer's and not at war with the owner (the owner's own towns count), weight 1 / (1 + chunks / 16), each capped at 25%
  of its own people, the rest to the nearest; each gets O -10 for 20 days. A REAL receiver gets the people added to
  its recorded population only (D-V149). Design 12's worked example gives A 35, B 5.
- **Public order.** `OrderRecord.harm`, `harmDay`, `harmDays` (additive): one timed term per town, added to the
  conquest term of 5.1; a new harm keeps the stronger of the two (`PublicOrder.harm`).
- **Command** `/colonynations overhaul capture <captor> <settlement>`: each option with its weight or why it is closed.

Tests: `war/OverhaulCaptureTest` (8: options and refusals, the AI's choice, loot, sack, raze casualties, the refugee
worked example, captives, off); GameTests `OverhaulCaptureGameTests` (batch `colonynations_ocapture`, X 980000): "raze
is refused against player colonies by default" and "raze follows razeOutcome (casualties by default, refugees when
set)".

### 12.2 As built (Phase 7 part 2b, 0.151.0-overhaul27 provisional): Liberate and Subjugate

Two more options in `capture_options/` and `Captures`:

- **Liberate** (`when` `liberate`, `holds` `liberate`; real colonies with 12.3): open when the town's original owner
  has ended and is an AI faction other than the captor and the owner. The original owner is the first owner the overhaul
  saw: `OverhaulRecord.origins` (settlement id to faction id), filled each day by `Captures.noteOrigins` from `Wars.day`
  before any engagement, never overwritten, pruned when a settlement is gone (D-V151; a town that changed hands before
  this version has its owner on the first day it ran, R-V95). Effect: the ended faction's record (01 keeps it, with its
  id, name, government and relations) is restored (`endedDay` -1) with the town as its capital (`Factions.moveSettlement`,
  then `Factions.checkCapitals`, so the old owner's capital moves on or the old owner ends); the town leaves `occupied`;
  every captive of the restored faction that the captor or the owner holds is released home (`Captives.release`); the
  restored faction starts with +40 opinion of the liberator for 120 days. The faction changes (FOUNDED, SETTLEMENT_LEFT
  and _JOINED, CAPITAL_CHANGED) wait in `Captures.drain()`, which `WarService.announce` posts next to `Cession.drain()`.
  AI weight 0.2, so an AI rarely liberates (R-V94).
- **Subjugate** (`when` `subjugate`, `holds` `client`): open when the town is its owner's last settlement and 04's
  vassal rules allow it (the vassal treaty is on and subordinate, the captor is no vassal, the owner is not the captor's
  lord, the captor has fewer than `maxPerLord` vassals; an AI never subjugates a player's faction). Effect: 01's captives
  taken, the town leaves `occupied` (it stays with its owner), opinion -20, and the war id goes to
  `OverhaulRecord.subjugations`; `Wars.day` then ends the war that same day (after the engagement, or at the start of the
  next day for a GameTest or admin engagement) with 01's `vassal_treaty` peace term, the captor the winner
  (`Wars.makePeace`, so 04's `Subordination.submit`) (D-V152). AI weight 1.6, above Occupy at a capital (1.5).
- **Sack's AI weight** for Raiding and Tribute rises from +0.9 to +1.2 (sack 1.5 against loot 1.4), because with 0.9
  no AI ever chose Sack over Loot; at a capital Occupy (1.5) ties and comes first by order (D-V153).
- `Wars.siegeWon` is now public (GameTests drive captures through it).

Tests: `war/OverhaulCaptureTest` (10: adds liberate, subjugate and the Wars.day peace); GameTest
`OverhaulCaptureGameTests.lootSackAndSubjugateTakeCaptivesLiberateFreesThem` (spec 10 test "loot, sack and subjugate
take captives; liberate frees them": a Raiding and Tribute faction sacks a town, then loots the town a fallen faction
founded, liberates it (that faction restored, the 4 captives the owner held from it freed), and subjugates a faction's
last town, which becomes its vassal).

### 12.3 As built (Phase 7 part 2c, same version): Sack, Raze and Liberate of real AI colonies

Sack, Raze and Liberate no longer carry `simulatedOnly`; a real colony is refused ("real") only while no server runs the
real side (`Captures.realHands`, set by `DiplomacyService.tick`; false in pure tests) or while it is MATERIALIZING
(`Captures.changesColony`: the option kills, burns or hands the colony over). Scott's colonies stay out: Raze needs
`razePlayerColonies`, and AI captures of player colonies come in part 3. The pure step records the same numbers as for a
simulated town (killed from the recorded population, refugees by 12's rule, RUIN) and queues a `Captures.RealJob`;
`DiplomacyService.postCaptures` (called by `WarService.announce` after each war news, next to `Cession.drain()`) posts the
faction changes, hands a liberated real colony to the restored faction's FakePlayer (`OrderService.handOver`, as a Free
City's or a confederation's colony; an outpost through 05's `OutpostFates.handOver`) and runs the jobs in
`overhaul/server/CaptureColonies`, with only what Colony Nations already uses for its own removals (ground truth 6):

- **kill** (Sack): that many adult citizens who are not captives leave (entity discarded, `removeCivilian`; those
  without a job first, then the newest), as `Removal.emptyOut` removes them: no death, no grave, carried items lost
  (D-V154).
- **raze**: each REAL receiver gets its share as citizens (`OutpostColonies.moveSettlers`: name, gender, skills,
  saturation and inventory, spawned at its Town Hall, else centre; children and captives are not moved), then
  `Removal.emptyOut` removes everyone left and turns "move in" off. The colony, its buildings, containers and claims stay
  (never `deleteColony`, never REMOVE), the settlement is a RUIN (D-V155).
- Loot's level loss still skips real colonies (R-V13).

GameTest `OverhaulRealCaptureGameTests.sackAndRazeOfARealColony` (batch `colonynations_orealcapture`, X 1,010,000): a
real AI colony of 10 citizens is sacked (3 leave, 7 stay), then razed with `refugees`: the 7 move to a neutral real
colony 400 blocks away, the razed colony stays with nobody, the settlement is a RUIN and `razedBy` names the razer.

### 12.4 As built (Phase 7 part 3, 0.152.0-overhaul28 provisional): Scott's capture choice and AI sieges of his colonies

**AI sieges of a player's colony (design 11.1, last item; D-V156, D-V157).** Config `[overhaul.sieges]` gains
`playerColonies` (true) and `indemnity` (0.2, 0..1). In 01's AI-against-player engagement (`Wars.engage`), when no joint
project or outpost is the target and the AI side is ahead (p >= 0.5), the AI camps around the player's colony nearest
its capital that is not an outpost (`SiegeCamps.besiegeColony`, target `Wars.campTarget`; or keeps its camp there; a
player's outpost is besieged and taken only by 05's rules, `Sieges.besiegeOutpost` and `Fates`, D-V160). Like every
AI-against-player engagement it needs 01's `government.war.againstPlayers` (default off, D-G15). The engagement stays a field
battle: no assault, no block damage. A raid of that AI on the colony keeps the camp standing (`SiegeCamps.engaged`);
the camp lapses as any other (11.3) when the AI stops being ahead. Timer = 11.1's with 10 food days (D-V156), so with no
guards 7 days, a Military governor x 1.2, an unblockaded harbour x 2. When the days reach the timer, `Wars.surrendered`:
the colony stays the player's (`colony.nation` unchanged, MineColonies untouched); the player's faction owes the AI
`indemnity` x 30 x its average daily income of the last 30 days (D-V157) as a due (06), the colony is held by the AI in
the war (`War.heldBy`, +0.5 a day to the AI's score, returned at the peace), +15 to the AI's score (+25 for the player's
capital), war log `siege_surrender_term`, news `SURRENDERED` ("Oakvale gave in to the siege of Northfolk: 60 emeralds
owed ..."). An occupied colony is not besieged again in that war (R-V98). Each new camp around a player's colony raises a
critical Ledger alert (War chapter, group `siege`) once (`SiegeRecord.told`, checked once a second by
`DiplomacyService.tellSieges`). Not built: interdiction's output x 0.75 (R-V97).

*Worked example.* The player's books show 300 emeralds in over the last 30 days (10 a day). An AI ahead in the war camps
around his colony (no guards): T = 2 + 0.5 x 10 + 0 = 7 days. On day 7 the colony gives in: owed 0.2 x 30 x 10 = 60
emeralds, the colony is held by the AI until the peace (`OverhaulPlayerSiegeTest`).

**The player's capture choice (spec 10 sections 7.2 and 8; D-V158, D-V159).** When the player's faction takes an AI
town with 01's capture clock (`WarService` CAPTURED, after `Sieges.captured` and 05's `Fates.capturedInWar`),
`DiplomacyService.playerCaptured` records a `CaptureChoice` (`OverhaulRecord.choices`, by settlement id: war, captor,
owner, day, last day = day + `[overhaul.capture] decideDays` 3) and raises a decision alert (War chapter, group `capture`)
linking to the new Ledger page `war/captures` (`overhaul/ledger/CapturePage`). The page lists each waiting town and
every option of `capture_options/`: open ones with their effect text and a preview from the town's record now (emeralds
and goods taken, people killed, opinion change), closed ones with the reason (`Captures.refusal`: sack, liberate,
subjugate, vassal, real, player, gone). The Sovereign or a Lord (05's `Outposts.mayCharter`) presses one:
`Captures.decide` re-checks it and applies it as an AI captor's choice (`Captures.apply`; loot money to the player's
faction account, 06), logs `capture_<id>`, and `DiplomacyService.postCaptures` runs Liberate's faction changes and a real
colony's jobs (12.3). Each Colony Nations day `Wars.day` calls `Captures.expire`: a choice past its last day gets Occupy;
a choice whose war ended or whose town is no longer held is dropped. No captives are taken by a player (D-V158).

**Ledger.** `war/sieges` (`overhaul/ledger/SiegePage`): each camp around the reader's faction's settlements or kept by it,
"Day d of T, siege works w of n; k day(s) left", the surrender term for a player's colony, a pin button; tracker kind
`siege` (entity = settlement id; bar = days / timer; null once the camp is gone or the reader is not a side). The War
chapter's cover (`TownHallPages.war`, agreed with the Ledger thread) links both pages with counts
(`SiegePage.coverLines`).

Tests: `war/OverhaulPlayerSiegeTest` (4: the camp and the surrender term through `Wars.engage` and `Wars.day`, the
switches, the capture choice (open and closed options, Loot, expiry to Occupy, save round trip, peace), off); GameTest
`OverhaulPlayerSiegeGameTests.aiSiegeOfAPlayerColonyAndThePlayersCaptureChoice` (batch `colonynations_oplayersiege`,
X 1,020,000): the server marks the camp told, the siege page and tracker show it, the surrender term, then the capture
page with three previews and the Loot button pressed by the faction's owner.

---

## 13. Time, pacing and performance

### 13.1 Which clock spec 10 counts

Facts (ground truth item 8, which reuses the Realm Ledger's ground truth sections 6 and 7):
- The single-player game stops ticking while a pausing screen is open in a world not opened to LAN, so both of
  Minecraft's counters stop.
- Sleeping and `/time` change only the *day time*. The *game time* (total ticks) moves only in the server's own tick.
- Colony Nations' `state.day` comes from day time. A forward jump of k days adds k to it but runs the new-day work once
  (code survey 8). So today a slept night counts as a day in every Colony Nations system.

Spec 10's default is the other way round: "daily systems count elapsed total ticks, so a skipped night does not count".
The Realm Ledger thread asked Scott the same question for the whole project (spec 09's Q-L1; Q-V5 here). **Answered
2026-12-08 17:35Z: a slept night is a day** (D-V113): from then on the overhaul day is the overworld's day time / 24,000,
the same count as Colony Nations' day, and the two clocks agree (R-V14 closed). The design below is the record of the
first version.

**Design (D-V15).**
- Every spec 10 deadline (siege end, friendship and denouncement ends, a promise's due date, cooldowns) is saved as an
  absolute game-time tick. Every daily spec 10 rule (culture, grievance decay, decree upkeep, Allegiance and Public
  Order updates, envoy income, crisis checks) runs once per *overhaul day*: `overhaulDay = floor(gameTime / 24000)` of
  the overworld, with the last processed overhaul day saved.
- All of it reads one accessor, `OverhaulClock`. If Scott answers Q-L1 that a slept night should count, the accessor
  switches to the project-wide day and no spec 10 rule changes. Until he answers, spec 10 uses its own default.
- Game time never jumps (no command or sleep moves it), so at most one overhaul day starts per tick and there is no
  catch-up. Nothing runs while the game is closed (spec "Target environment").
- **Mixed clocks until Q-L1 is settled.** Colony Nations' own daily systems keep counting day-time days. Where spec 10
  reads one of their quantities (food days, a treasury), it reads the current value and never sums "per Colony Nations
  day", so neither clock counts anything twice. After a slept night, the economy has had a day and spec 10 has not
  (R-V14).

*Worked example.* Scott sleeps at game tick 1,000,000 (overhaul day floor(1,000,000 / 24,000) = 41). Day time jumps to
the next multiple of 24,000: Colony Nations starts its next day and runs its new-day work. Game time moves on by one
tick, so spec 10 stays on day 41. Its day 42 starts at tick 42 x 24,000 = 1,008,000, which is 8,000 ticks later
(6 minutes 40 seconds of play at 20 ticks a second).

### 13.2 Save, reload and quitting mid-action

- Game time is saved with the world (`level.dat`, key `Time`; day time is `DayTime`: Minecraft Wiki, "Java Edition
  level format"), and every spec 10 timer is a game tick or an overhaul day saved in the world's Colony Nations data
  (14.1). So a reload resumes every timer at the same tick.
- Quitting mid-siege keeps the siege record (11.2). Quitting with an after-capture choice open keeps the town
  "occupied, choice pending": it is treated as Occupy until Scott chooses, and the decision card comes back on reload.
  The AI never chooses for him.
- Wall-clock time is never used in a rule. `System.nanoTime` is used only to measure the per-tick budget (13.3).
- The pause itself cannot be driven from a GameTest (the test server has no client). The GameTest checks that timers
  move only with game time and survive a save and reload; the real pause is an in-game check for Scott (R-V12).

### 13.3 Scheduler and budgets

Spec target: on the integrated server with 12 AI factions and 6 minor factions, under 1.5 ms per tick on average and no
tick over 5 ms from this module, and no visible frame hitch (the renderer shares the machine).

- **Worker threads** for heavy one-off work: region generation runs on its own daemon thread at minimum priority, on
  the `core/TerrainWorker` pattern (generator reads only, results through a queue, the worker touches no world or saved
  state). The server thread inserts at most one finished region per tick.
- **One scheduler on the server thread** runs the rest as small work units (one settlement, one province, one pair of
  factions, one AI decision). It stops when the tick's budget `overhaul.budgetMicros` (starting value 1,000 us) is
  spent, checking the time between units. A unit that measures over 1 ms is logged and split in the next build.
- **Daily work is spread.** At an overhaul-day rollover the day's units are queued, not run on that tick (the same idea
  as the Single-Player Audit's SP-7 for Colony Nations' own dawn).

*Estimated daily work* (starting estimates for planning, not measurements; Phase 1 adds per-unit counters and Phase 8
measures them in the soak):

| Unit | Count (12 + 6 factions, about 60 settlements, 20 provinces) | Estimate each | Total |
|---|---|---|---|
| Allegiance of a settlement | 60 | 20 us | 1.2 ms |
| Public Order of a province | 20 | 20 us | 0.4 ms |
| Culture growth and next-chunk choice | 60 | 150 us | 9.0 ms |
| Grievance decay, one ordered pair | 18 x 17 = 306 | 2 us | 0.6 ms |
| AI diplomacy, one faction (deals, agendas) | 18 | 300 us | 5.4 ms |
| Envoys and suzerain, one minor faction | 6 | 20 us | 0.1 ms |
| Crisis check | 1 | 200 us | 0.2 ms |
| **Day total** | | | **16.9 ms** |

At 1,000 us a tick the day's work ends in about 17 ticks (under one second of play). Averaged over the 24,000 ticks of
a day it is 16.9 / 24,000 = 0.0007 ms a tick; the per-tick work (active sieges, sync packets within 03's 8 KB/s budget)
adds to that. The 5 ms ceiling holds because no tick runs more than the budget plus one unit.

- **Measurement.** Per-unit counters (count, total, worst) shown by `/colonynations overhaul perf`, and a GameTest that
  fails when a unit's worst time passes 1 ms, as the capital generator's GameTest already checks its worst tick. The
  Phase 8 soak reports server tick time and client frame time in a single-player world.

### 13.4 AI pace (world setting)

`overhaul.aiPace` = `slow`, `normal` (default, spec open decision) or `fast`. It scales AI choices only, never Scott's
numbers, and never culture output:

| Setting | slow | normal | fast |
|---|---|---|---|
| Interval between AI expansion attempts (new settlement or outpost) | x 2 | x 1 | x 0.67 |
| AI chunk purchases a day | x 0.5 | x 1 | x 1.5 |
| AI war-willingness threshold (01 war evaluation) | +15 | 0 | -10 |
| Grievance level at which an AI acts on a casus belli (8.4) | +10 | 0 | -10 |

*Worked example.* An AI check that runs every 8 days at `normal` runs every 16 days at `slow` and every 5.36, so every 6
whole days (rounded up), at `fast`. An AI that would declare war at willingness 60 needs 75 at `slow`.

---

## 14. Data, saves, network and API

### 14.1 Saved data

| Store | Where | Holds |
|---|---|---|
| Region store | one `SavedData` file per dimension, `<dimension>/data/colonynations_overhaul_regions.dat` | generator signature (hash of `region_gen/` data and the region config values), generated cells, region records (1.1), province records (id, regions, capital site, name), provisional claims (3.2). Chunk sets use the run-length bitmap per storage block that `territory/RegionCodec` already uses. |
| Module state | new fields in `WorldState` (Colony Nations' versioned JSON state), record version 1 each, as Outposts and Capitals added theirs | per settlement: site tier, culture stock, claimed chunks, overflow chunks, Allegiance; per province: Public Order, decrees, governor; diplomacy: visibility, agendas (with revealed flags), grievances, promises, Reliability, treaty additions, envoy tokens, crises; sieges; pending capture choices; ruins; the migration record (15) |

- **Versioned and migratable** (Rule 6): each record carries its version; an older record is upgraded on load, never
  dropped. A signature mismatch in the region store (new `region_gen/` data or config) keeps every region already
  generated; only cells generated after the change use the new rules, and the log says so.
- **Removing the module or Colony Nations** leaves MineColonies' colonies, claims, citizens and items as they are:
  spec 10 changes a colony only through MineColonies' API (permissions for caps and capture, `setOwner` only for AI
  colonies, ruins through Removal's RUINS mode), and moves no item except the emeralds and goods its rules name. The
  two stores are then ignored.

### 14.2 Network

- **Server-authoritative.** Clients get page snapshots (16) and map layers, nothing else.
- **Map layers.** A region layer per block of 32 x 32 chunks: a run-length list of region entries per chunk plus the
  entries (region and province keys, names, flags, owner), under 03's visibility rule (`known`, `explored`,
  `everything`). As built (1.5, D-V22) it is the module's own payload with its own byte budget beside 03's 8 KB/s, so
  03's sync code is unchanged. Ownership keeps 03's payloads, filled from culture borders.
- **Hidden information stays on the server.** A hidden agenda, an unrevealed grievance, a minor faction's envoy counts
  beyond the visibility level and an AI's deal reasons are never sent; the page providers read through the Ledger's
  filtered context (spec 09; Ledger design section 3).

### 14.3 Datapack content

New folders under `data/<namespace>/colonynations/`, each added the way the code survey (section 9) describes: the name
in `Content.FOLDERS`, a `*Def` class, a schema in `schemas/`, an entry and checks in `tools/validate_data.py`, and data
generated from a new `tools/textgen/overhaul.py` (never hand-edited):

| Folder | What | Validator checks |
|---|---|---|
| `region_gen/` | suitability weights, biome weights, resource values, name lists | weights sum to 1; every biome tag known |
| `settlement_tiers/` | the four site tiers, hut caps, walls | caps >= 0 |
| `culture_sources/` | culture per day by source (2.2) | numbers >= 0 |
| `decrees/` | shared pool and government decrees (7) | Rule 9: at least one benefit and one cost; a government decree names a known government |
| `agendas/` | leader agendas (8.2) | known conditions; lang text |
| `grievance_rules/` | grievance events and weights (8.4) | decay in (0, 1] |
| `treaties/` | exists (01); spec 10 adds treaty types (8.6) | Rule 9 for new types |
| `minor_factions/` | minor faction templates (9) | known government, culture and bonus |
| `crises/` | Coalition Crisis types (10) | rewards and costs both present |
| `capture_options/` | choices and availability (12) | every choice has an effect and a cost (Rule 9); `canSack` names known governments |

All player-facing text uses translation keys in the generated `en_us.json` (Rule 7).

### 14.4 Public API

`api/OverhaulApi` (a static entry like `api/NationsApi`), version 1:
- **Queries:** region and province of a chunk; owner of a region or province; Allegiance of a settlement with its
  pressure breakdown; Public Order of a province; grievances between two factions; Reliability; agendas as seen by a
  given faction (respecting visibility).
- **Registration** (at mod setup, before data loads): culture sources, decrees, agendas, treaty types, crisis types and
  capture options. A datapack entry with the same id replaces a registered one, so a pack can always change or disable
  it.
- **Events**, posted on `NeoForge.EVENT_BUS` on the server thread as subclasses of the existing
  `api/event/NationsEvent`: `RegionClaimedEvent`, `ProvinceCompletedEvent`, `ChunkAcquiredEvent` (culture or purchase),
  `AllegianceCollapsedEvent` (Free City), `DecreeIssuedEvent`, `GrievanceAddedEvent`, `PromiseBrokenEvent`,
  `CrisisStartedEvent`, `CrisisResolvedEvent`, and `SettlementCapturedEvent` with its outcome (occupied, looted,
  sacked, razed, liberated, subjugated). Notifications only; none is cancellable.

*As built (Phase 8 part 3, 0.153.0-overhaul29, D-V162):* queries `OverhaulApi.regionAt`, `region`, `province`,
`reliability`, `grievance`, `denounces`, `friends`, `visibility`, `agendas`, `promises`, and now `allegiance` and
`publicOrder` (records `OverhaulOrders.AllegianceInfo`: Allegiance, target, foreign pressure by faction;
`OverhaulOrders.OrderInfo`: order, target, province key, the province's Public Order, output factor). Events posted:
`RegionClaimedEvent`, `ProvinceCompletedEvent`, `GrievanceAddedEvent`, `PromiseBrokenEvent`, `CrisisStartedEvent`,
`CrisisResolvedEvent`, and now `AllegianceCollapsedEvent`, `DecreeIssuedEvent` and `SettlementCapturedEvent` (outcome =
the `capture_options/` id); a chunk gained by culture or purchase is 03's `ChunkOwnerChangedEvent`. Not built: the
registration calls (datapack entries add or change every one of those types).

### 14.5 Commands

Under the existing root `/colonynations` (`command/NationsCommands`), permission level 2: `overhaul region` (the region
and province here), `overhaul settlement <id>` (tier, culture, Allegiance breakdown), `overhaul province <id>`,
`overhaul diplomacy <faction>` (as the player's faction sees it), `overhaul perf`, and `overhaul migrate status`.
As built so far: `overhaul region`, `overhaul perf`, `overhaul border` and `overhaul migrate [retry]` (2.4; `migrate`
alone shows the status).

---

## 15. Migration from the territory model (03)

Spec deliverable 3: worlds already using 03 move to regions and provinces with no lost claims. It runs once per
dimension, the first time the world loads with `overhaul.enabled` and `overhaul.regions` on.

**What 03 holds today.** 03's saved owner map (`TerritoryMap` in `colonynations_territory.dat`, per chunk: owner,
runner-up, contested flag) and the colony claims it read from MineColonies. The owner map is rebuilt from settlements
anyway (code survey 1.3), so the only thing that could be lost is a chunk a faction owns today; that is what migration
protects.

**Steps.**
1. **Keep a copy.** Copy `colonynations_territory.dat` to `colonynations_territory.v1.bak` in the same folder. It is a
   new file next to the old one; nothing is deleted.
2. **Existing settlements become fixed sites (D-V16).** Region generation runs first for the cells that hold
   settlements, with every existing settlement centre used as its cell's site instead of the best candidate. Where two
   settlements of different factions are less than 16 chunks apart (closer than any two generated sites can be), they
   share one region (section 1.2): the older is the region's settlement and the newer is kept as a MINOR settlement
   that does not own the region. A cell with two settlements more than 16 chunks apart gets two sites.
3. **Borders from today's ownership.** Each chunk 03 gives faction F goes to F's settlement whose region contains it.
   A chunk of F that lies in a region F does not hold goes to F's nearest settlement as an *overflow chunk* (D-V4):
   kept, never grown from, lost only by capture or cession. Contested chunks go to 03's owner. Every colony claim is
   forced in, as always (2.1).
4. **Site tiers.** The faction's capital (08's record) becomes FACTION_CAPITAL, 05's outposts OUTPOST, the settlement on
   a province's capital site PROVINCE_CAPITAL, the rest MINOR. A town above its new hut cap keeps every hut
   (3.1).
5. **Diplomacy.** Opinion and trust stay as they are. Reliability starts at 60, plus 5 for each kept treaty and minus 15
   for each broken one in the existing counters, clamped 0 to 100. Each held casus belli claim (today's
   `war/Grievance`) becomes a grievance score of 60, the casus belli level (8.4), so no claim is lost.
6. **Check and report.** The migration record saves, per faction, the chunks owned before and after. After must be at
   least before (claims only add). A shortfall stops the migration for that dimension, keeps 03's model running there
   and logs every missing chunk. `/colonynations overhaul migrate status` and the Ledger's Territory chapter show it.

*Worked example.* Faction F owns 412 chunks under 03 around two towns, T1 and T2. T1's region contains 300 of them, T2's
region 95, and 17 lie in a neighbouring neutral region. After migration T1 holds 300, T2 holds 95 plus the 17 as overflow
chunks (T2 is nearer). Total 412 = 412: the check passes.

**Rollback.** Switching `overhaul.regions` off brings back 03's influence model, which rebuilds ownership from
settlements as it does on every load; the `.v1.bak` copy is there if the rebuild ever disagreed. Spec 10's stores stay
in the world and are used again if the switch goes back on.

*As built (Phase 2 part 2):* steps 1, 3 and 6 with the culture borders (section 2.4); the copy is the saved file
`colonynations_territory_v1_bak.dat`; step 2 (fixed sites, D-V16) is not built (R-V22); steps 4 and 5 come with Phases 3
and 5. Switching `overhaul.borders.enabled` off is the same rollback for borders alone.

---

## 16. Pages in the Realm Ledger (spec 09)

Spec 10 adds no window and no key. Its pages register with the Ledger's registry (`registerPage`,
`registerDecisionSource`, `registerTrackable`: Ledger design section 3) as server-side page providers that return
snapshots, in the chapters the Ledger reserved for spec 10 (Ledger design section 4):

| Ledger chapter | Spec 10 pages |
|---|---|
| II. Settlements | Province page: regions, owner, Public Order with its breakdown, decrees (issue and revoke), governor. Settlement page: site tier, Allegiance with its pressure breakdown (4.1), culture progress to the next chunk, the buy-chunk action with its price, hut cap use. |
| IV. Diplomacy | Leader page: agendas ("Unknown" until revealed), attitude breakdown, Reliability with its history, grievances both ways, promises, visibility level. Deal screen with the willingness bar and the counter-offer (8.7). Minor factions page: envoys, suzerain race, bonuses. Coalition Crises page. Grand Council page when it is on. |
| V. War | Siege timers as Ledger trackers (the Ledger's HUD layer). The after-capture choice as a decision card that previews each option's consequences (12). |
| VI. Territory | Region and province layers' legend, the migration report (15). |

- Map layers stay on Xaero through 03's highlighters (1.3); names and icons appear on the schematic map (F6) and in
  these pages (Q-V6).
- The Ledger's Phase 1 book shell merged as PR #131 (0.105.0-ledger1: chapters, covers and link ids
  `<chapter>/<page>[/<entity>]`); its registry (`ledger/api/LedgerApi`, page providers, snapshots) comes in Ledger
  Phase 2. Until then spec 10 shows its numbers through the commands in 14.5 and builds no page of its own (spec 09 owns
  every faction-wide screen).
- Every row and action names its source and number, so the math is shown (Rule 10).

---

## 17. How Scott's 2026-12-08 chat rules fit

These rules came after the specs, in chat. They stay in force; spec 10 is fitted around them.

| Scott's rule (PR) | Fit with spec 10 |
|---|---|
| Expansion border: a new settlement within min(5 x border radius, 15) chunks of a holding; an outpost within twice that and at most 30 chunks (PR #126) | **Conflict 1, decided: regions replace it while `regions` is on (D-V17).** |
| Founding sites: refuse water, rough terrain and structures; level and blend the ground; drain liquids (PR #120); flatten planned town sites in new chunks (PR #121, open) | Fits. Region sites use the same refusals (1.1: water scores 0, roughness above 7.0 scores 0), so a region's site passes screening. Screening still runs on real chunks at founding and may move the town inside its region. Under `regions`, a planned site is its region's site, so PR #121's flattening works on region sites. |
| One AI town 300 to 1,200 blocks due north, east, south or west of spawn (PR #120) | Fits. The town takes the region site in its direction inside that band if there is one; otherwise its own point becomes its region's site (founding moves the site, 1.2). |
| A faction's first settlement is its capital, with six capital huts at level 1, at least three level-3 residences, and its leader in the Palace in the top council seat, wearing a skin for its culture and government (PRs #123 to #125) | Fits. Where the capital may stand was **Conflict 2, decided: Scott's rule wins (D-V18).** FACTION_CAPITAL has no hut cap (3.1), so the kit is never capped. |
| Work only in the MineColonies Addons Test instance | Every spec 10 install and in-game check goes there, with a backup first. |

**Conflict 1: how far a faction can found its next settlement.** Regions are 32 to 64 chunks across, so
neighbouring town sites are usually 30 to 60 chunks apart, beyond the expansion border's 15 chunks. Asked 2026-12-08
07:52Z with two options: (a) keep the 15/30-chunk border on top of regions, so expansion goes outpost first; (b) regions
replace it. **Scott chose (b) at 08:40Z** ("Regions replace it").

- **D-V17.** While `overhaul.regions` is on, a faction may found a settlement in any neutral region that shares a
  boundary with a region it holds, or that holds one of its outposts (1.2). The expansion border's settlement check
  (`Founding.joinable`, `core/ExpansionBorderGuard`) is skipped for settlements; regions and the one-settlement rule
  do the limiting. Outposts keep 05's own `outposts.maxDistanceChunks` (30); the border's "twice the settlement
  radius" outpost check is skipped too, since the settlement radius it doubles no longer limits anything (this
  project's reading, told to Scott on 2026-12-08). With `regions` off, PR #126's border works exactly as today.
- The code changes sit in the Outposts thread's classes, so the Phase 2 PR adds an "overhaul regions on" branch at
  those call sites and tells that thread first; the rule itself is not rewritten.

**Conflict 2: where a faction's capital stands.** Spec 10 puts a faction capital on a province capital site; Scott's
rule makes the first settlement the capital wherever it is founded. Asked with two options: (a) Scott's rule wins, and
the capital's region becomes its province's capital site; (b) spec 10 wins, and first towns go only on province
capital sites. **Scott chose (a) at 08:40Z** ("A is correct").

- **D-V18.** A faction's first settlement is its capital wherever it stands (PRs #123 to #125 unchanged), and its
  region becomes the capital site of its province, replacing the most suitable site chosen in 1.1 step 3. The
  near-spawn town keeps its 300 to 1,200-block band.
- **One faction capital per faction** (08: one capital record per faction; if it is lost, 08's transfer order picks
  the next). Province capitals are a separate, lower rank (3.1): the settlement on a province's capital site, so a faction
  holds one for each such site it holds. They get walls, no hut cap and the governor's seat, and issue Provincial
  Decrees once the faction owns the whole province (7), but get none of 08's capital huts, Palace or leader. Scott
  asked this on 2026-12-08 and was told so.

## 18. Phase 8: the soak in the unit tests (part 1; no version change)

Scott chose "Skip it for now" for the Grand Council on 2026-12-09 (decision card, D-V161): Phase 8 is the soak, the balance
pass and the completion report; 10.2 stays a documented idea.

**What runs.** `faction/OverhaulSoakTest` puts spec 10's day on top of `FactionSoakTest`'s world through the new
`FactionSoakTest.Layer` hook (`setup` once after the ten factions, `day` at the end of each day before the money check,
so its cost is in the day's time; null by default, so every other soak is unchanged). Setup adds two AI factions (Polis at
x 9000 z 0, Monarchy at x 9000 z 3000: 12 in all) and six minor factions (`MinorFactions.found`, between the capitals;
relations within 3000 blocks). Each day: `OrderDay.run` (governors, Allegiance, Public Order, Free Cities, decrees) then
`DiplomacyDay.run` (visibility, agendas, grievances, promises, Reliability, pacts, alliances, confederation,
denouncements, envoys and suzerains, Coalition Crises), as `OrderService` and `DiplomacyService` call them; sieges and
capture choices run inside 01's war day (`Wars.day`). Every switch at its shipped default (all on, `OverhaulConfig`);
the test saves and restores the static settings. Government events on, territory and Balance of Power off (their own
soaks cover them). Not in it: regions and provinces (they need the region generator over terrain; part 2), real
colonies, the player, Public Order's output term on simulated towns (kept by the server's `OrderService`), the client
and its frame time (the in-game soak, roadmap).

**Checks.** Three seeds x 200 days: six minors founded, at least 12 AI factions, 01's money check every day (every
emerald explained by the ledger), the overhaul's own day under 50 ms; the same seed twice gives the same report.

**Results** (sandbox, 2026-12-09; "seen" = distinct over the run):

| | seed 1 | seed 2 | seed 3 |
|---|---|---|---|
| AI factions / minors standing at the end | 12 / 6 | 12 / 6 | 12 / 6 |
| Treaties seen | 87 | 65 | 106 |
| Wars seen | 1 | 5 | 0 |
| Siege camps seen | 1 | 5 | 0 |
| Captures by choice | subjugate 1 | occupy 2, subjugate 2 | none |
| Coalition Crises | 0 | 0 | 0 |
| Free Cities formed | 0 | 0 | 0 |
| Suzerain pairs seen | 11 | 12 | 10 |
| Grievances raised (events) / pairs at the end | 479 / 4 | 746 / 7 | 559 / 8 |
| AI denouncements | 0 | 30 | 15 |
| Promises asked / kept / broken | 4 / 0 / 0 | 3 / 0 / 0 | 4 / 0 / 0 |
| Lowest Allegiance of a town not a capital | 55.9 (day 99) | 56.1 (day 107) | 55.6 (day 17) |
| Worst spec 10 day after day 1 (ms) | 11.4 | 12.7 | 3.0 |
| Spec 10 time over 200 days (ms) | 498 | 280 | 268 |

Readings (R-V101): no crisis without a raze (none was chosen: AI captures picked Occupy and Subjugate). No town's
Allegiance came near the break-away line (0, `OrderDay`; the other way out, a province at Public Order -100, needs
provinces): the lowest was 55.6. By the formula (4.1) a town falls that far only when conquered (-25 for 30 days) with
foreign towns pressing within 64 chunks (up to -30), and this soak's capitals stand 3000 blocks (about 187 chunks)
apart; part 2 measures it on a denser world with regions before any tuning. Promises: AI factions asked 3 or 4 a run
(`Promises.aiAsk`: an outpost near its border, settling near its border, missionaries); none was promised and then kept
or broken in 200 days. Wars are 01's rate (D-G21, R-G20). The harness bug found on the way (the base soak unclaimed any
faction not among its ten, so a town joining an added faction deleted that faction and its money) is fixed in the hook:
the layer's factions count as the soak's own.

### 18.2 Part 2: the soak with regions and provinces

`OverhaulSoakTest#twoHundredDaysWithRegionsAndProvinces` lays a synthetic region grid over the soak world
(`OverhaulSoakTest.grid`: one region per 32 x 32 chunk cell, its site at the cell's centre, a province of 2 x 2 regions;
46 x 26 cells = 1,196 regions, 299 provinces) and sets it as the region service does (`RegionRules.stores`), so the
soak's founding follows D-V17 (a faction takes a town only in a neutral region next to one it holds) and the order day
sees provinces. Each day the layer refreshes ownership from the settlements (`RegionStore.refreshOwnership`, as
`RegionService.ownership`) before `OrderDay.run`.

| | seed 1 | seed 2 | seed 3 |
|---|---|---|---|
| Regions held, most at once (18 at the start: 12 capitals, 6 minors) | 22 | 19 | 20 |
| Provinces whole, most at once | 0 | 0 | 0 |
| Free Cities | 0 | 0 | 0 |
| Lowest Allegiance of a town not a capital | 69.9 | 69.9 | 68.7 |
| Wars / siege camps / captures | 3 / 3 / subjugate 1 | 7 / 6 / subjugate 4 | 1 / 1 / subjugate 1 |
| Coalition Crises | 0 | 0 | 0 |
| Worst spec 10 day after day 1 (ms) | 7.4 | 14.1 | 3.3 |

Reading (R-V100): factions grew by only 1 to 4 regions in 200 days. `FactionSoakTest`'s founding draws one random site a
day anywhere in a 18,000 x 9,000 block world, and under D-V17 only a site in a region next to a held one can join, so
few do; the server plans sites per region and screens them (17-founding-sites), so this soak understates expansion under
regions. No province was ever whole and no Free City formed, so neither Public Order rebellions in a province nor
break-away were exercised here. The soak still shows the region and province rules run every day for 200 days with 12
factions and 6 minors without breaking the money check, in under 15 ms a day. Expansion, provinces and Free Cities are
measured in the in-game soak on Scott's PC (roadmap), not tuned from this one.

### 18.3 The in-game soak on Scott's PC (2026-12-09) and what it changed

Scott ran 0.153.0-overhaul29 in MineColonies Addons Test: a new world ("Soak 153") with a repeating command block
adding 600 ticks of day time every 40 ticks, to day 205 (about seven minutes), then `/colonynations overhaul perf` and
`/tick query`; the numbers below were read from the world's `latest.log` and save afterwards.

| Measure | Result |
|---|---|
| Frame rate (client, Scott's F3) | 190 to 200 fps throughout |
| Server tick | mean 7.3 ms (P50 7.2, P95 8.5, P99 11.3) |
| Worst spec 10 tick | 18.5 ms, once (`region.plan`); "Can't keep up" 4 times, all in the first 2.5 minutes |
| Region generation | 3.86 ms a parcel, about 12.6 s a cell on the worker thread; 136 regions, 68 provinces |
| Factions | 51 AI factions (3 minor), each one ABSTRACT town |
| Diplomacy | 207 treaties, 15 wars (2 running), 1 siege, 1 decree, 42 governors, 0 crises, 0 Free Cities |
| Reliability | 37.6 to 100 |
| Culture borders | never started: the migration was still waiting for 49 settlement cells |

Two findings changed the code in Phase 8 part 4:

- **No faction grew** (R-V102): see 1.7 (D-V164).
- **Borders never started** (D-V163): `BorderService.migrate` waited for the region cell of every settlement, and in a
  fast soak the cells arrive slower than towns are planned. Now it waits at most `overhaul.borders.migrateWaitDays`
  (1 day; -1 waits forever, the old rule) after it started (`MigrationRecord.waitOver`), then moves the dimension to
  culture borders with the cells it has. Chunks in cells not generated yet stay with the faction as overflow of its
  nearest settlement and are sorted into their region when the cell arrives (`BorderMap.update`), so nothing is lost.

Not changed: the one 18.5 ms tick (R-V103); Allegiance and crises (R-V101) wait for a soak in which factions grow.

