# 07. Compatibility and risk register

Likelihood and impact: L (low), M (medium), H (high). "Owner" is who acts if the risk happens.

## Policy risk (read first)

| # | Risk | L | I | Mitigation |
|---|---|---|---|---|
| R0 | **MineColonies does not support addons.** Their `AGENTS.md` says addons that use Mixins, bytecode changes or reflection on MineColonies are unsupported and that users must be told so. Colony Minds uses none of those, but it does call public methods on core (non-API) classes (Ground Truth §7). MineColonies' team may still decline bug reports from a world running it. | H | M | No Mixins/reflection/ATs. Every core call is listed in Ground Truth §7. Before reporting a MineColonies bug, reproduce it without Colony Minds. Long term: propose a small upstream path-cost API (Open Q1). |

## Technical risks

| # | Risk | L | I | Mitigation | Owner |
|---|---|---|---|---|---|
| R1 | A MineColonies update renames or changes a core method we call (`getCitizenAI`, `walkTo`, `modifyCost`, `StandardInteraction` constructor, `AbstractWindowCitizen`, `MainWindowCitizen#getCitizen`) | M | H (crash at class load or at the call) | Compile against the pack's exact file (CurseMaven). Bump `minecolonies_file_id` with the pack and let CI fail first. mods.toml requires MineColonies `[1.1.1420,)`; tighten to an upper bound if an update breaks it | Claude, per pack update |
| R2 | Another mod registers a navigator for citizens after us (registry: last registered wins) | M | L | Our predicate only claims citizens in LAYER mode; `CompatDetector` logs the effective mode. If someone else wins, hazard costs are simply off | Claude |
| R3 | Pathfinding Edition installed: it `@Overwrite`s `computeCost`, `search` and `exploreInDirection` | L (not in the pack today) | M | AUTO → DEFER when its mod id is present: we don't register the navigator, keep the rest. LAYER with it is untested (Open Q3) | Scott (decides if it is ever added) |
| R4 | MindOfTheColony installed: Mixins into `CitizenData` NBT and `CitizenManager` | L (not in the pack) | L | We store nothing in MineColonies' NBT and don't touch `CitizenManager`, so no overlap is expected. Its 1.21.1 targets are not public (UNVERIFIED) | Claude |
| R5 | Path cost code reads unsafe world data from the path thread | M | H (rare crash or wrong path) | Only the job's own `CachingBlockLookup` and immutable snapshots are read off-thread. The dark check (light engine) is off by default until verified (Open Q5) | Claude |
| R6 | Hazard costs make some targets unreachable (e.g. a farmer's field next to cactus, a fisherman's pond) | M | M (citizen stops working) | Costs are finite (cap 20 per node); only MineColonies' own `isDangerous` makes nodes impassable. Adding cactus to `dangerousblocks` makes cactus blocks themselves impassable: a planter that harvests cactus may need it removed (config/datapack) | Scott (tell us), Claude (fix) |
| R7 | Leisure states fight MineColonies' AI (citizen stuck between states) | M | M | States are added after MineColonies' own `decideAiTask` EVENT, start only from IDLE, always return to IDLE after a dwell time, and raids/rain/sleep keep MineColonies' priority. `autonomy.leisureLayer = false` disables them | Claude |
| R8 | Save data corruption or schema change | L | H | Own `SavedData` file `colonyminds.dat`, versioned (`SCHEMA_VERSION`), codecs with defaults; unknown/missing data → fresh minds, never a crash. Backups before every instance change (charter) | Claude |
| R9 | Removing the mod leaves traces | L | L | Nothing is written into MineColonies' data. Interactions without our validator are dropped by MineColonies; addon happiness modifiers are not in `VALID_HAPPINESS_MODIFIERS` and are dropped on load. Left over: `colonyminds.dat` (harmless, deletable) | Claude |
| R10 | Player authority: an autonomous action spends resources without consent | L | H | Upgrades are only *requested* through `IBuilding#requestUpgrade`; the builder still needs the player's resources delivered. AUTONOMOUS mode is opt-in per colony, limited by type allow-list, max level and a 7-day budget. The requester passed to MineColonies is the owner or, for stand-in-owned colonies, the single-player host (no presence gate, SP-2). Default is REQUEST | Scott (chooses the level) |
| R11 | Text content: inappropriate or stereotyped lines | L | M | Lines are written per profession, not gender; gendered variants only change pronouns/wording; general-audience review in the PR; datapacks can replace any pool | Scott (review) |
| R12 | Age rule bypass by another mod or datapack (romance with a child) | L | H | Enforced in the data layer on every delta, on state evaluation, and in the periodic sweep; events cannot re-add it (Doc 04 C2); unit tests pin it | Claude |
| R13 | Performance worse than estimated | M | M | Budgets are config values; profiling step in 06; known hot spot has a planned fix | Claude |
| R14 | Mind tab overlaps MineColonies' tabs or breaks the citizen window | M | L | Wrapped in try/catch so MineColonies' window always opens; position to be checked in game (Open Q6) | Claude |
| R15 | Network: client without Colony Minds joins | L | L | Payloads are registered as optional; bubbles just don't show | Claude |
| R16 | Build environment: this cloud sandbox can't reach NeoForge/CurseMaven | H | L | Builds and tests run in GitHub Actions only (same as Colony Trade) | Claude |
