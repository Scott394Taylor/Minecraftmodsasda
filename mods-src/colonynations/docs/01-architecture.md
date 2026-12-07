# 01 Architecture and the settlement decision

## 1. The question

How do AI settlements exist in the world: as real MineColonies colonies, as abstract data, or both?

## 2. Options

| | A. Always real | B. Always abstract (fake towns) | C. Hybrid |
|---|---|---|---|
| What exists | a MineColonies colony per settlement from world gen | records plus decorative structures, no colony | records everywhere; a real colony once a player comes near |
| Works with MineColonies features (citizens, guards, Town Hall, gate-house diplomacy) | yes | no (Tensura's faux towns strip the huts) | yes, where it matters |
| Cost with 30+ settlements | low while INACTIVE, but every colony is created at world gen, which is impossible (WorldGenRegion has no colony manager) and churns ids | lowest | lowest: abstract sim is ~30-45 µs per settlement-day |
| Growth while unvisited | MineColonies does nothing while INACTIVE | simulated | simulated, applied on wake |
| Removal safety | colonies stay | nothing to clean | founded colonies stay as normal colonies |

## 3. Decision: hybrid, materialize once, never go back

1. **Planning (abstract).** `SiteWatcher` plans regions around players (default 3 regions = 4500 blocks). Each region gets at most one site, picked from `seed + region` so it is the same every time. Biome and height come from the generator; no chunk is loaded. Existing worlds: a site whose chunks players spent more than 1 minute in (summed inhabited time of 5 sample chunks) is rejected for good (Scott's decision 2026-12-05). A settlement and possibly a new nation are recorded.
2. **Simulation (abstract).** Every settlement not awake runs the economy once per in-game day (`sim/Economy`), time-sliced at `settlementsPerTick` (default 2) per server tick.
3. **Materialization.** When a player is within `foundRadius` (176 blocks) and the site's chunks are loaded, `Materializer` checks the ground, resolves blueprints, creates the colony with the nation's FakePlayer as owner and pastes the buildings. From then on the colony is real and stays real.
4. **Sleep and wake.** MineColonies itself keeps the colony INACTIVE (zero ticks) when nobody is near (ground truth item 2). `AwakeTracker` polls `IColony#isActive` every second. On sleep the real buildings are copied into the record (real wins) and abstract time resumes from today. On wake, Phase 2 applies what the abstract settlement built meanwhile (`HandOff.plan`: PLACE / UPGRADE steps).
5. **Never de-materialize.** Deleting and recreating colonies would churn colony ids and citizens and break other mods' references.

Hand-off rules:

| Field | Sleep (real to abstract) | Wake (abstract to real, Phase 2) |
|---|---|---|
| Buildings | real wins; unplaced abstract buildings are kept | new and upgraded buildings are pasted (`Construction`, [11](11-phase-2.md)) |
| Population | max(abstract, real) (Phase 2) | citizens move in toward the abstract count (Phase 1+); jobless adults move out down to max(abstract, `initialCitizenAmount`) (Phase 2), never killed |
| Stock | stays abstract (warehouse contents are not read) | not written to the warehouse |
| Days | `lastSimDay = today`, so no day is simulated twice | |

## 4. Performance budget (spec: ≥30 AI settlements with no TPS loss)

| Item | Budget | Measured |
|---|---|---|
| Abstract settlement-day | < 0.5 ms | 27-43 µs mean (SoakTest, 79 settlements, 100 days) |
| Per tick, simulation | 2 settlement-days | < 0.1 ms |
| Whole world day, 79 settlements | < 50 ms total, spread over 40 ticks | ~3 ms |
| Planning scan | every 40 ticks, at most 4 regions | one generator height + biome sample per region; disk reads async |
| Materialization | one settlement at a time | Structurize's queue spreads blocks over ticks |
| Real AI colony nobody is near | 0 | INACTIVE (no tick) |
| Save | gzip JSON | 204 KB raw for 79 settlements, much smaller packed |

No chunk is force-loaded. Planning never loads chunks; founding only happens on chunks a player already loaded.

## 5. Data flow

```mermaid
flowchart LR
    DP[Datapacks: cultures, governments, personalities, treaties, events, projects, goods, buildings] --> DL[NationsDataLoader]
    DL --> C[Content]
    P[Players move] --> SW[SiteWatcher]
    SW -- region files, async --> EX{Explored?}
    EX -- no --> F[Founding: nation + settlement]
    EX -- yes --> RJ[Region rejected]
    F --> WS[(WorldState, gzip JSON in colonynations.dat)]
    CLK[Overworld day clock] --> NS[NationsService]
    NS -- 2 per tick --> SIM[Economy + BuildPlanner]
    SIM --> WS
    NS --> MAT[Materializer]
    MAT -- createColony, Structurize paste --> MC[(MineColonies colony)]
    MC -- isActive, buildings --> AW[AwakeTracker / HandOff]
    AW --> WS
    MCE[MineColonies events: colony created, deleted, renamed] --> PN[Player nations]
    PN --> WS
    WS --> API[INationsApi + NeoForge events]
    WS --> UI[Town Hall Nations tab, Phase 3]
```

## 6. Mixins

One into MineColonies, allowed by Scott (Religion D-R1, 2026-12-07). A Mixin must be listed here with target, reason and the upstream API request.

| Mixin | Target | Why | Since |
|---|---|---|---|
| `mixin/worldmap/WorldMapHighlighterRegistryMixin` (config `colonynations.worldmap.mixins.json`, client only, `requiredMods = ["xaeroworldmap"]`, not required) | Xaero's World Map `xaero.map.highlight.HighlighterRegistry#end`, HEAD: registers `integration/xaero/WorldMapTerritoryHighlighter` | Xaero has no API or event for third-party map layers; `end()` makes the highlighter list unmodifiable (docs/territory/ground-truth.md section 1). Scott allowed exactly this and one for the Minimap (decision D-T1, 2026-12-06). Upstream request: none filed yet | 0.27.0-territory2 |
| `mixin/minimap/MinimapHighlighterRegistryMixin` (config `colonynations.minimap.mixins.json`, client only, `requiredMods = ["xaerominimap"]`, not required) | Xaero's Minimap `xaero.common.minimap.highlight.HighlighterRegistry#end`, HEAD: registers `integration/xaero/MinimapTerritoryHighlighter` | Same reason as above for the Minimap's own registry, which `MinimapSession` keeps in a private field (ground-truth.md section 1). The second and last Mixin D-T1 allows. Upstream request: none filed yet | 0.28.0-territory3 |
| `mixin/citizen/CitizenAIServiceMixin` (config `colonynations.citizen.mixins.json`, `requiredMods = ["minecolonies"]`, not required) | MineColonies' `com.minecolonies.core.entity.ai.workers.CitizenAI`: constructor RETURN adds `clergy/EntityAIService` (states GO_TO_SERVICE, AT_SERVICE as `TickingTransition`s, as MineColonies' own minimal AIs); private `calculateNextState()` RETURN, cancellable: when MineColonies chose WORK or IDLE and `core/ServiceKeeper.decide` says the citizen attends a service now, returns GO_TO_SERVICE | MineColonies has no API for a new citizen activity (docs/religion/ground-truth.md Q2.7) and its citizen AI decides in a private method. Scott allowed exactly one Mixin into MineColonies' citizen AI for services and festivals (Religion decision D-R1, 2026-12-07; his card warned of more risk on MineColonies updates, R-R30). Upstream request: none filed yet | 0.52.0-religion2b2 |

## 7. Colony Trade overlap

Colony Trade (PR #8) does trade routes and caravans between a player's own colonies. Colony Nations stays a separate mod with no hard dependency on it (PR #8 is not merged). To keep the two consistent, Colony Nations uses the same caravan speed (1000 blocks per in-game day, `caravanBlocksPerDay`) and delivers to the warehouse the same way. Colony Trade keeps routes inside one player's realm; Colony Nations handles trade between nations. This is flagged to Scott as an open question in 09.

## 8. Packages

`api` (query API, events), `nation`, `settlement` (records, hand-off, materializer), `worldgen` (site planner, watcher, terrain probe), `sim`, `diplomacy`, `trade`, `project`, `event` (Phase 6 runtime), `ui` and `network` (Phase 3), `data` (datapack loader), `mixin` (one client Mixin into Xaero's World Map, one into Xaero's Minimap and one into MineColonies' citizen AI, section 6), `config`, `command`, plus `core` (service, hooks) and `persist` (save).
