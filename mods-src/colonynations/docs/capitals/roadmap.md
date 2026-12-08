# Capitals (spec 08): Roadmap

Phase 0, 2026-12-07. One pull request per phase (a phase may split into parts when it grows). Each code phase takes the
next free minor version when it merges (the agreed rule between the Factions threads: whoever merges second rebases on
`main` and takes the next minor). Exit criteria are the spec's deliverable 6 GameTests, split across phases, plus the
checks named here. Scott granted full permission for specs 00-08 (2026-12-06): phases run without a stop between them,
and green PRs are merged by the thread. Questions Q-C1..Q-C8 ([risks-and-questions.md](risks-and-questions.md)) are
flagged, with defaults built.

The spec's phase list (deliverable 8) is Phase 1 designation and transfer, 2 capital-only huts, 3 core buildings with
shipped blueprints, 4 generation pipeline, 5 runtime generation and balance. This roadmap keeps its content but adds a
capture phase and builds the generator before the blueprints that need it (D-C7):

| Here | Spec phase | Scope | Exit |
|---|---|---|---|
| 0 | Phase 0 | Ground truth, design, risk register, roadmap, Historical Basis section 21 (docs only, no version change) | Every spec Phase 0 question answered with a path or `UNVERIFIED` plus a fallback; every unlock cited or dropped |
| 1 | Phase 1 | Designation and transfer (design 2-5) | GameTests 1-5 below; unit tests `CapitalsTest` |
| 2 | (none; spec 1.2 capture, open decision on captured buildings) | Capture and cession (design 4.2, 7.7), mitma | GameTest 10 below |
| 3 | Phase 4 (moved earlier) | Offline generator, the seven steps, validator, preview command | GameTests 8-9 below for the shipped generator; byte-identical output per seed |
| 4 | Phase 2 | The six capital-only huts, their jobs, placement rules, effects, blueprints in 3 packs | GameTest 6 below; Scott's in-game review of the 3 packs |
| 5 | Phase 3 (system) | Core building slots, unlocks data, AI choice, player window, replacement, formulas, pillars, upkeep | GameTest 7 below |
| 6 | Phase 3 (content) | The 15 core buildings, levels 1-5, in 3 packs | every blueprint passes V1-V7; Scott's review |
| 7 | Phase 5 | Runtime generation, cache, fallback, balance soak | GameTests 8-9 at runtime; an unknown pack generates or falls back with one log line |

## Phase 1: designation and transfer

Split in two PRs. **Part 1** (0.45.0-capitals1, built): records, order, invariant, sync, shock bands, events, commands,
config, API, GameTests 1-5 (design 15.1). **Part 2**: crown marks, the selection window in the Faction panel, news with a
click action (0.47.0-capitals1b, built: design 15.2). Deferred from Phase 1: the capital tier floor (R-C22) and growth priority for real AI colonies (design
15.1).

- `capital/CapitalRecord` (version 1, `WorldState.capitals`, schema stays 2), `capital/Capitals` (pure: order, invariant,
  selection window, shock), `core/CapitalService` (refresh at load and dawn, causes, payloads, news).
- `Founding.found`: the invariant of design 3.1 (no new random draw).
- `Factions.nextCapital`: steps 3-4 of design 4.3 (message the Outposts thread before the change, R-C39).
- Player settlements: daily tier and population sync from `IColony` (D-C8, R-C18).
- Leader move or succession (D-C23); shock bands: field `capitalLoss` in `TG: government.py`, validator check.
- Events `CapitalDesignatedEvent`, `CapitalLostEvent`, `CapitalTransferredEvent`; `CapitalChangedEvent` unchanged.
- UI: crown marks (own pixel art), selection window in a first version of the Core Buildings window, news with a click
  action. Commands `capital info|select|confirm|set`. Config section `capitals` (design 10.3).
- Also: capital tier floor and `city` template guard (R-C22); outpost-as-capital role (R-C24, message Outposts first).
- GameTests (batch `colonynations_capital`):
  1. AI capital is the first settlement and hosts the leader.
  2. Player selection window: one change, then confirmed; a second change refused.
  3. Capital is most populous and highest tier at generation (forced joiner rolls).
  4. Transfer order on loss (tier, then population, then connectivity; outposts last).
  5. No settlements left destroys the faction.

## Phase 2: capture and cession

Split in two PRs. **Part 1** (0.50.0-capitals2a, built: design 15.3): a held capital passes on (`CAPTURED`), the shared
peace term `cede_settlement` (`war/Cession`) with `capture_capital`, GameTest 10. `capture_capital` is fought for on a
`claim` (no source until Outposts Phase 5a) or, by Scott's D-C28, as a war of conquest without a casus belli. **Part 2**
(0.60.0-capitals2b, built: design 15.4): mitma (D-C18, D-C30). Captured core buildings (D-C5) come with the core
buildings.

- `capture_capital` war goal available; `cede_settlement` extended to full AI settlements (shared with Outposts Phase
  5a, D-C19: message that thread first); casus belli `claim` raised by `settlement_lost`.
- `CAPTURED` loss from `WarService.captureStep` on the capital; captured core buildings usable or disabled (D-C5).
- Mitma (D-C18): the Sapa Empire's resettlement institution with its documented costs and exits, codex text, citing
  `basis-sapa_empire` or HB 21; the institution audit row moves from `waits` to `mechanic`.
- GameTest 10: an AI town changes faction record through a peace term; a player colony's MineColonies owner and
  permissions are untouched after capture.

## Phase 3: generator

One PR (0.62.0-capitals3, built: design 15.5 and 15.6), in two parts. **Part 1**: blueprint reader and writer, the
palettes of the three Q-C4 themes with a CI check against the pinned jar, seed and random numbers in Python and Java
with shared vectors, light, paths and the V1-V7 checks with self-tests. **Part 2**: archetypes per government (cited to
HB 21 "Forms", else `default`), grammar, layout, light, materials limited to blocks MineColonies' own blueprints use,
export, and the 390 blueprints of the six capital-only huts checked in CI (`--check` with digests: every blueprint
passes V1-V7, and the same bytes on every run, which are GameTests 8 and 9's checks).

- `tools/capitalgen/` (Python): palette extraction, archetypes (`archetypes.py`), grammar, layout, materials, validate
  (V1-V7), export; deterministic seed and SplitMix64 (design 8.5); `--check` in CI.
- Still open: the 1.21.1 light rule from the game source (R-C29; the target stays a parameter).
- Moved to Phase 4 (D-C36): shipping the packs, `/colonynations capital preview` (op 2) and the paste GameTest (R-C12),
  since a pasted blueprint needs the hut blocks that Phase 4 registers.

## Phase 4: capital-only huts

Split into parts (D-C37, D-C44).

### Phase 4 part 1 (built, 0.65.0-capitals4a, design 15.7)

- Six huts registered: blocks, items, block entities, `BuildingEntry`, buildings (`BuildingCapital`, max level 5), jobs
  with a minimal AI (walk to the hut, work in the office), worker module producers, recipes, loot tables, models
  (D-C40).
- Capital-only placement through `AbstractBlockHut#canPlaceAt` (build tool, hand placement, reactivation; D-C38,
  D-C41), greying of the build tool cost line from the last synced capital (D-C42), `requestUpgrade` refusal outside
  the capital, the take-down safety net on `BuildingAddedModEvent` (D-C39), config `capitals.capitalHuts`.
- The 3 packs of Q-C4 from the generator (design 15.6) shipped as "Colony Nations Capitals: <Theme>" (390
  blueprints, `--check` in CI); `/colonynations capital preview` (op 2).
- GameTest 6 (`CapitalHutGameTests`): every shipped blueprint loads, huts refused outside the capital (build tool path
  and the take-down net), a pasted Feast Hall becomes a `BuildingCapital` whose worker gets a `JobCapital` (R-C12).

### Phase 4 part 2 (built, 0.71.0-capitals4b, design 15.9)

- Government effects of design 6.1 through the staffing share (D-C44, D-C45): Palace Authority and Legitimacy targets
  and the level-5 policy slot (D-C50), Envoy Hall Influence per day and faster envoys from the capital (D-C49), Luxury
  Workshop capital happiness (D-C47), Feast Hall festival every 30 days held from the Government page with warehouse
  food (D-C48). Upkeep shown, not charged (D-C46). Government page rows. AI capitals get none (R-C51).
- `HutEffectsTest`; GameTest 6 extended (dawn run reads a staffed Feast Hall; festival refusals).

### Phase 4 part 3 (built, 0.77.0-capitals4c, design 15.12)

- The player Treasury takes over spec 06's stand-in (design 6.4, D-C54; agreed with the Economy thread), upkeep charged
  as a due through `Treasury.upkeep` with the grace rule (D-C55), the Treasury's tax and the Exchange's trade, price
  drift or storehouse numbers in `GovState.capital` for the Emerald Economy to read (D-C56), the Luxury Workshop's
  goods as items in its racks (D-C57).
- GameTest 6 extended: Treasury count, keep rule and take; upkeep due once a day; unpaid idles the huts; luxury items.

### Phase 4 part 4 (built, 0.75.0-capitals4d, design 15.10)

- Palace (2 x L) and Envoy Hall (L) housing: `CapitalLivingModule` and `BED` before the worker module (D-C51, R-C53).
- GameTest 6 extended: a pasted Envoy Hall houses a resident, raises the citizen cap and hires a herald.

### Phase 4 part 5 (built, 0.75.0-capitals4d, design 15.11)

- Per-government hut names from HB 21 (D-C52, D-C53) as generated lang keys, shown on Colony Nations' own pages
  (R-C54). The rest of the `capital_huts/` data (effects, jobs, beds as data) stays in code until a datapack needs it.

### Phase 4 review

- Scott reviews the huts in a test world (Q-C8, design 15.8).

## Phase 5: core building system

### Phase 5 part 1 (built, 0.80.0-capitals5a, design 15.13)

- Data `core_buildings/`, `core_unlocks/` (77 unlocks from HB 21, checked by the generator and the validator), pure
  `capital/CoreBuildings` and `capital/CoreDay`, `core/CoreBuildingKeeper`, the AI's review, upkeep, effects, Balance of
  Power providers, the Great Temple's pilgrimage destination, `CoreBuildingEvent`, `capital core`, config. Tests
  `CoreBuildingsTest`, `CoreDayTest`.

### Phase 5 part 2 (built, 0.80.0-capitals5a, design 15.14)

- The 15 huts for players (blocks, buildings, 19 jobs, `canPlaceAt`: capital, unlock, slot, one of each), binding to a
  slot, the take-down net, levels and fees as dues, removal (replace cost and cooldown), the Great Temple on Religion's
  `BuildingTemple` and clergy job, GameTest 7 (a fourth core building is refused). Tests `CoreHutsTest`.

### Phase 5 part 3 (built, 0.84.0-capitals5b, PR #102 merged b72a50a, design 15.15)

- The Core Buildings page of the Faction panel (from the capital's crown row) and the "Core Buildings" tab of the Palace
  and the core huts (D-C66), the Sovereign's two-press "Demolish" (D-C67 to D-C69), `CoreViewTest`, GameTest 7 stages,
  the in-game check list (design 15.16, R-C62, R-C63). Phase 5 is complete; next Phase 6 (the core buildings'
  blueprints).

### Phase 5 as planned in Phase 0

- `core_buildings/`, `core_unlocks/` data from `TG: capitals.py` with `basis` per unlock (validator: anchors exist, no
  `UNVERIFIED` unlocked, 5-7 per government, Rule 9).
- Slots, one of each, fourth refused, replacement cost and cooldown, rebuild discount, AI choice (design 7.4), power
  input providers (design 7.6), upkeep through `Treasury.spend`, effects through `WorldSim` and government hooks.
- Window `ui/WindowCoreBuildings` complete; `CoreBuildingEvent`; command `capital core`.
- The Great Temple extends Religion's temple building (D-C22) once Religion Phase 2a is on `main`.
- GameTest 7: a fourth core building is refused.

## Phase 6: core content

- The 15 core buildings, levels 1-5, in the 3 packs, through the generator; per-building codex text.
- Exit: every blueprint passes V1-V7 in CI; levels 1-5 present (R-C6); Scott's review.

### Phase 6 part 1 (built, 0.86.0-capitals6, design 15.17)

- Phase 6 is split (D-C70). Part 1: one neutral `default` plan per core building through `tools/capitalgen`, with a
  work block per job (D-C71): 15 buildings x 3 packs x 5 levels = 225 blueprints, all passing V1 to V7, in the capital
  huts' three packs under `core/` (D-C72; 615 in all). `CoreHuts.FORMS` and `path`, the preview command for core
  buildings, GameTest `theCoreBlueprintsLoadFromTheJar` (CI pending), the check list (design 15.18). R-C61 is resolved.

### Phase 6 part 2 (built, 0.86.0-capitals6, design 15.19)

- 21 documented government forms (D-C73: only where HB 21 quotes a physical description with a source id and the
  government unlocks the building) x 3 packs x 5 levels = 315 more blueprints, all passing V1 to V7 (930 in all).
  Forms with no grammar, a weak quote or no unlock were not built (design 15.19). No new codex text: the codex note per
  government exists since Phase 5 (D-C59); each form's note is in `archetypes.py` and design 15.19. New R-C67.
- Phase 6 is complete; next Phase 7 (runtime generation and balance). Scott's review (Q-C8) stays open.

## Phase 7: runtime generation and balance

- Java port of the steps (`capital/gen/`), shared test vectors with the Python generator, worker thread, main-thread
  budget 1 ms per tick (Rule 5, profiler numbers in the PR), cache per pack name, pack version and generator version,
  fallback with one log line.
- Balance soak: `FactionSoakTest` with capitals on (shock frequency, core-building mix per government, upkeep share of
  income) reported in the PR.
- Exit: GameTests 8-9 at runtime; an installed pack with no shipped theme generates or falls back with one log line.

### Phase 7 part 1 (built, tests and docs only, design 15.20)

- The balance soak: `FactionSoakTest.twoHundredDaysWithCapitalsOn` runs spec 08's pure day (capital moves and shocks,
  `Capitals.refresh`, `CoreDay.run`) in the 200-day soak of 10 AI factions, three seeds, with and without it. Capital
  losses: 0 by war (R-C69), 13 by the day-120 captures (D-C74), shock -25.4 Legitimacy and -16.9 Stability on average,
  half gone in about 14 days; core upkeep 29% and fees 59% of income while building up (R-C68), no arrears; the core
  buildings each government ends with are in design 15.20. No balance number changed; no version change.
- Next: part 2, the Java port of the generator and runtime generation.

### Phase 7 part 2 (merged, PR #110, 7f988b0, 0.91.0-capitals7, design 15.21 to 15.23)

- Part 2a: the seven generator steps in Java (`capital/gen/`), reading the archetypes, hut tables, attested blocks and
  palettes from JSON that `gen_capitals.py` writes (D-C75); all 930 shipped blueprints come out byte for byte
  (`CapitalGeneratorTest`, D-C76); a palette test vector shared with Python (`GenPackTest`).
- Part 2b: `core/CapitalGenService` generates "Colony Nations Capitals: <pack>" for a player capital's style pack without
  a shipped theme (D-C77) on a background thread, writes it to the instance's `blueprints/` with an index and reuse key
  (D-C78), registers it with Structurize from that thread (D-C79), falls back per building and form with one log line
  (D-C80), posts `BlueprintGeneratedEvent`; config `capitals.gen.runtime`, `capitals.gen.maxAttempts`; command
  `capital gen [<pack>]`; GameTests `CapitalGenGameTests` (palettes read in game equal the shipped ones; "Caledonia"
  generated, 310 blueprints load, reused, longest server tick within 1 ms x runner speed).
- Exit met: GameTests 8 and 9 at runtime (every generated blueprint passed V1-V7 or is a logged fallback, and loads;
  generation is deterministic and reused); an installed pack with no shipped theme generates or falls back with one log
  line. Spec 08's roadmap is complete; Scott's review (Q-C8, check lists 15.8, 15.16, 15.18, 15.23) stays open.

### After the roadmap: Scott's answers (0.94.0-capitals8, design 15.24)

- Q-C6 built: a capital an enemy took is the capital again when freed in the same war (D-C81). Q-C4, Q-C5, Q-C7 and
  Q-C8 answered with no code change (D-C82). Q-C1 to Q-C3 stay open.

### After the roadmap: AI capitals with their huts and leader (0.101.0-capitals9, design 15.25)

- Part 1 (PR #123, merged 391f89d): an AI faction's capital is founded with the six capital huts at level 1 and three level-3
  residences (D-C84), its huts from its style's capital pack (D-C85).
- Part 2 (0.102.0-capitals10, design 15.26): the faction leader is a citizen of the capital who lives in the Palace and
  holds the council leader seat in the Town Hall (D-C87, D-C88). PR #124, merged 28c7d00.
- Leader skins (0.103.0-capitals11, PR #125, merged 2e65b95, design 15.27): the leader wears its own skin for its culture and government,
  65 looks of original art, and is a citizen of its name's sex (D-C89, D-C90, D-C91).

## Dependencies

| On | For | Phase |
|---|---|---|
| Outposts (05) | `nextCapital` outpost rule; shared `cede_settlement` | 1, 2 |
| Emerald Economy (06) | `Treasury.funds/spend`; player treasury stand-in; mint cap | 4, 5 |
| Religion (07) | temple building class and clergy job; pilgrimage hook | 5 |
| Balance of Power (04) | `registerPowerInput` (on `main`) | 5 |
