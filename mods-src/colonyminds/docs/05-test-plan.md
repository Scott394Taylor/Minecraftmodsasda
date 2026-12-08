# 05. Test plan

Three layers. Each one runs without a person watching, except the last.

| Layer | What it covers | Where it runs | Status |
|---|---|---|---|
| L1. Plain JUnit 5 | Pure-Java models: cost formula, utility/softmax, trait generation, no-repeat picker, age rule, value clamping, relationship keys | `gradle test` in CI (no Minecraft on the classpath needed) | **Written, 21 tests, passing** (run locally with the JUnit console launcher on 2026-12-05; CI runs them on every push) |
| L2. NeoForge GameTests | Behaviour inside a real server with MineColonies loaded | `gradle runGameTestServer` (run config already in `build.gradle`) | **Planned** (list below). Not written yet: they need a colony fixture, see "GameTest fixture" |
| L3. Manual checklist | UI, feel, compatibility with the real pack | Scott's single-player instance, after a backup | Planned (list below) |

## L1. JUnit (src/test/java)

| Test class | Asserts |
|---|---|
| `HazardCostModelTest` | safe node costs 0; cost never negative and capped at `E_max`; drops ≤ 3 free, 5-block drop = 6; guards ignore threats but not terrain; `M` formula (0.5 hp, 20 armour, cautious → 1.47); threat falloff linear and clamped |
| `UtilityModelTest` | probabilities sum to 1; unavailable activities get P = 0 and DEFER is always available; P(visit) rises with social need; distance lowers utility by exactly `0.004 × Δd`; lower temperature is greedier |
| `TraitGeneratorTest` | 2000 generated and 2000 inherited trait sets never contain an exclusive pair; intensities in (0, 1] |
| `WeightedNoRepeatPickerTest` | no immediate repeats with memory 3 over 500 picks; still picks when every option is in memory; weight-0 options never picked; empty list → null |
| `AgeRuleAndValuesTest` | romance only for two unrelated adults (all 5 combinations); rivalry only within an age group; romance delta dropped when not allowed; clamping; key order-independence and pack/unpack round trip |

## L2. GameTests (planned)

GameTests live in `src/test/java/.../gametest`, namespace `colonyminds`, enabled by the `gameTestServer` run's `neoforge.enabledGameTestNamespaces` property. Template structures are small `.nbt` files under `data/colonyminds/structure/`.

**GameTest fixture.** MineColonies has no public "create a test colony" helper. Colonies are created through `IColonyManager#createColony(ServerLevel, BlockPos, Player, String colonyName, String pack)` (`api/colony/IColonyManager.java` line 50), which needs a player. Plan: use `GameTestHelper#makeMockServerPlayerInLevel()` as the owner, place a town hall block, call `createColony`, then spawn citizens with `ICitizenManager#spawnOrCreateCitizen()` (`api/colony/managers/interfaces/ICitizenManager.java` line 22). **UNVERIFIED** that this works headless; if it does not, L2 falls back to testing our own classes against a hand-built `ColonyData` and leaves MineColonies integration to L3.

| ID | Scenario | Pass criterion |
|---|---|---|
| G-A1 | Straight corridor with a lava pocket 1 block beside the path; citizen walks end to end | path never enters a node adjacent to lava when a 2-block detour exists |
| G-A2 | Cactus row across a field with a gap 4 blocks away | citizen takes the gap (needs the `dangerousblocks` tag entry) |
| G-A3 | Path across farmland vs. a path 6 blocks longer on a road | road chosen; `onCrops` weight 4 per node > extra distance |
| G-A4 | Citizen set on fire | `CM_ESCAPE_FIRE` state entered within 20 ticks; reaches water or stops burning; hazard cell recorded |
| G-A5 | Citizen boxed in for 200 ticks | escalation tiers 2, 4, 6 in order (recalc, bad target, report interaction); teleport only if `allowLastResortTeleport` |
| G-A6 | Hazard memory decay | heat halves after `hazardHalfLifeTicks` (± 1 tick); cleared by breaking the hazard block |
| G-A7 | `navigatorMode = DEFER` | `getNavigation()` returns MineColonies' own class, not `HazardAwareNavigator` |
| G-B1 | 20 citizens, leisure time, sociable trait | at least one `CM_VISIT_FRIEND` decision recorded with reason key; citizen returns to `IDLE` after dwell |
| G-B2 | Raid flag set (`isRaided()`) | no leisure activity is started (MineColonies' own SLEEP transition wins) |
| G-B3 | Autonomy REQUEST, upgradeable workplace | `PendingRequest` created; no work order exists until approve; approve creates exactly one upgrade work order |
| G-B4 | Autonomy AUTONOMOUS, budget 1/7 days | second upgrade within 7 in-game days is refused; a slept night advances the window; a colony owned by a stand-in still runs with the host as requester |
| G-C1 | Child + adult, 1000 positive deltas incl. romance | romance stays 0, state never `partner`/`spouse`, never `rival` |
| G-C2 | Two adults, related (parent/child) | romance stays 0 |
| G-C3 | Save, reload, values unchanged; remove the mod's data file → colony loads normally | data round trip; removal safety |
| G-C4 | Text event with `trigger.to = colonyminds:friend` | fires exactly once when the pair crosses into friend; not on other state changes |
| G-C5 | 1000 random-tick rolls, one speaker | no line repeats within `noRepeatMemory`; colony gap respected |

## L3. Manual checklist (Scott's instance, after a backup)

1. Load the world with Colony Minds added. Log shows `CompatDetector` findings and no errors.
2. Open a citizen window: the Mind bookmark appears under the existing tabs and does not overlap (position is a guess, Open Q6).
3. Mind tab shows traits, needs, and after one in-game day, decisions with reasons.
4. Speech bubbles appear above citizens and disappear after about 5 seconds; chat lines only if a text event asks for chat.
5. `/colonyminds autonomy request` in a colony; wait a day; `/colonyminds requests` lists a request; approve it from the Mind tab; a builder work order appears.
6. Set a citizen on fire with flint and steel near water: it runs to the water.
7. Leave the world, remove the Colony Minds jar, reload: colony and citizens load fine; happiness modifiers named `colonyminds_*` are gone after load.
8. Spark profile (see 06) with all features on for 10 minutes in the biggest colony.
