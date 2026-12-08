# 03 — Workstream B: individual decision-making

## Where the decision layer sits

MineColonies decides, every 10 state-machine ticks, between work, eating, sleeping, sickness, mourning, rain idle and IDLE (`CitizenAI#calculateNextState`, Ground Truth §3). That logic is private and stays untouched.

Colony Minds acts only in three places:

1. **Leisure activities.** When MineColonies has put a citizen in `CitizenAIState.IDLE`, a Colony Minds EVENT transition (registered after MineColonies' own, so MineColonies' `decideAiTask` is always checked first) may move the citizen into one of Colony Minds' own `IState`s. This is exactly how MineColonies' `EntityAICitizenWander` adds `GO_TO_LEISURE_SITE` and `READ_A_BOOK`. When MineColonies wants something else (work time, hunger, night, raid), its `decideAiTask` returns a new state and our activity ends.
2. **Requests and advisories.** Career and upgrade ideas become chat interactions or entries in an approval list. Nothing changes until the player approves, unless the colony is set to Autonomous for that decision type.
3. **Explanations.** Every decision writes a `DecisionRecord` shown in the citizen's Mind tab.

### Attaching to the citizen AI safely

`CitizenActivityHook` runs from the scheduler. For each loaded `EntityCitizen` whose `getEntityStateController().getState() == EntityState.ACTIVE_SERVER` (so `initTasks()` has already built `CitizenAI`) and that is not yet in a `WeakHashMap<EntityCitizen, Boolean>`, it adds:

* `AIEventTarget<>(AIBlockingEventType.EVENT, this::wantsActivity, this::startActivity, 100)`: condition is "current state is IDLE, leisure layer enabled, a decision is due"; returns null when the utility model picks "let MineColonies decide" (so MineColonies' wander runs as usual).
* One `TickingTransition` per Colony Minds activity state.
* The emergency AI_BLOCKING targets from Workstream A.

## B1. Citizen profile

```
CitizenMind {
  int schemaVersion
  Map<Trait, Float> traits        // 2–3 traits, intensity 0.5–1.0
  Map<String, Float> jobAffinity  // job group -> −1..1
  Goal goal                       // one long-term goal
  NeedState needs
  Deque<DecisionRecord> decisions // last 20
  ...
}
```

**Traits** (10, in 4 opposite pairs plus 2 singles; a citizen never gets both sides of a pair):

| Pair | Effect summary |
|---|---|
| ambitious / lazy | career and upgrade drive; duty need |
| cautious / bold | hazard multiplier, retreat health, guard affinity |
| sociable / reserved | social need growth, relationship drift speed |
| diligent / easygoing | duty vs leisure balance |
| curious (single) | study activity, scholar affinity, skill-training choice |
| irritable (single) | rivalry drift, conflict events |

**Generation** (on first sight of a citizen; `CitizenAddedModEvent` or scan):

```
pick k = 2 (60%) or 3 (40%)
for each pick: choose a trait uniformly among those not excluded by an already picked opposite
intensity = 0.5 + 0.5·U(0,1)
```

**Inheritance** (births detected by the scan, parents resolved by name in the same colony): each parent trait is copied with probability 0.4 (intensity = parent's ± 0.1), then filled randomly up to k. Opposite-pair conflicts keep the first.

**Job affinity** for job group g (groups in `04-workstream-c-relationships.md`):

```
skillFit(g)    = (level(primary_g) + 0.5·level(secondary_g)) / 1.5     // skill levels from ICitizenSkillHandler#getLevel
colonyFit(g)   = mean skillFit(g) over the colony's adults
affinity(g)    = clamp( tanh((skillFit(g) − colonyFit(g)) / 10) + Σ traitBonus(t, g) + N(0, 0.15), −1, 1 )
```

`primary_g` / `secondary_g` are the most common `IBuildingWorkerModule#getPrimarySkill/getSecondarySkill` among that group's buildings in the colony (read at evaluation time). Trait bonuses: curious +0.3 scholar; bold +0.3 guard; cautious −0.3 guard and −0.2 mining; sociable +0.2 kitchen and logistics; reserved +0.2 forestry, fishing, mining. Affinity is regenerated only if `schemaVersion` changes; otherwise it drifts (B3).

**Goals** (one per adult): `MASTER_CRAFT` (reach skill 50 in primary), `BETTER_HOME` (home level ≥ 3), `CLOSE_FRIENDS` (3 friends), `LEAD_WORKPLACE` (work building max level), `QUIET_LIFE` (no job change for 20 days). Picked with weights from traits (ambitious favours MASTER_CRAFT and LEAD_WORKPLACE; sociable CLOSE_FRIENDS; easygoing QUIET_LIFE). Goals add +0.2 to matching decisions below. Children get no goal until they become adults.

## B2. Needs and daily life

Needs are in [0, 1] (1 = urgent). Recomputed when the citizen's turn comes in the scheduler (each citizen at most once every 200 ticks, `minTurnIntervalTicks`; with 100 citizens and 4 turns per tick that is about every 200 ticks, `06-performance.md`).

| Need | Formula | Notes |
|---|---|---|
| food | `1 − saturation / 60` (`ICitizenData.MAX_SATURATION = 60`) | Read only. MineColonies does the eating. |
| rest | `clamp((timeOfDay − 11000) / 2000, 0, 1)` | Read only. MineColonies does sleep. Follows the clock, so it jumps when the player sleeps through the night (expected). |
| safety | `max(nearbyThreat, hazardHeat(home cell), hazardHeat(work cell), recentRaid)` | `recentRaid` = 1 decaying to 0 over 1 day after a raid ends |
| social | `+ (1/48000)·s per tick since last social event`, reset to 0 by any two-citizen text event; `s` = 1.5 sociable, 0.5 reserved, 1 else | |
| leisure | `+ 1/24000 per tick in WORKING`, `− 1/6000 per tick in a leisure activity` | |
| duty | `0.5 + 0.3·ambitious + 0.2·diligent − 0.3·lazy − 0.2·easygoing`, clamped | Only used to break ties toward "let MineColonies decide" (go back toward work sooner). |

### Activities (only offered while MineColonies has chosen IDLE)

| Activity | Target | Satisfies |
|---|---|---|
| `VISIT_FRIEND` | the home or workplace of the highest-affinity friend who is idle and within 64 blocks | social |
| `GATHER_AT_LEISURE` | `getRandomLeisureSite()` | social, leisure |
| `STUDY` | the colony's library/university building | leisure; curious "skill" goal |
| `REST_AT_HOME` | home building | leisure, safety |
| `STROLL_SAFE` | random point ≤ 16 blocks on low-heat cells near home | leisure |
| `DEFER` | none: return null, MineColonies' own wander decides | baseline |

### Utility

```
U(a) = Σ_k W[a][k] · need_k  +  Σ_t B[a][t] · intensity_t  +  R(a)  −  0.004 · distance(a)
```

Weights `W` (need → activity):

| a \ k | social | leisure | safety | duty |
|---|---|---|---|---|
| VISIT_FRIEND | 0.9 | 0.3 | 0 | −0.2 |
| GATHER_AT_LEISURE | 0.6 | 0.5 | 0 | −0.2 |
| STUDY | 0 | 0.4 | 0 | 0.1 |
| REST_AT_HOME | 0 | 0.3 | 0.8 | 0 |
| STROLL_SAFE | 0.1 | 0.5 | −0.3 | 0 |
| DEFER | 0 | 0 | 0 | 0.4, plus constant 0.35 |

Trait bonuses `B`: sociable +0.2 VISIT_FRIEND and GATHER; reserved +0.2 REST and STROLL; curious +0.3 STUDY; cautious +0.2 REST; lazy +0.15 REST.

Relationship term `R(VISIT_FRIEND) = 0.3 · affinity(best friend) / 100`, 0 otherwise.

**Choice:** softmax with temperature τ = 0.15 over the activities, `P(a) = exp(U(a)/τ) / Σ exp(U(b)/τ)`. Rejected alternatives: argmax, which makes every sociable citizen do the same thing at the same time; and argmax plus random noise, which is harder to tune than one temperature. A chosen activity runs until its target is reached plus a dwell of 600 to 1,800 ticks, or MineColonies changes state.

Worked example: sociable (0.8), social need 0.7, leisure 0.4, safety 0.1, duty 0.5, friend 30 blocks away with affinity 60:
`U(VISIT) = 0.9·0.7 + 0.3·0.4 − 0.2·0.5 + 0.2·0.8 + 0.3·0.6 − 0.12 = 0.87`; `U(DEFER) = 0.4·0.5 + 0.35 = 0.55`; `U(GATHER) = 0.6·0.7 + 0.5·0.4 − 0.1 + 0.16 − 0.004·d`. With d = 40 → 0.52. With STUDY = 0.21, REST = 0.12 and STROLL = 0.24 (no trait bonuses apply to them here), `P(VISIT) ≈ 0.80`, `P(DEFER) ≈ 0.10`.

## B3. Career decisions (evaluated once per in-game day per adult)

**Day rule (single-player audit SP-3 / CR-CM-5, Scott's answer to Q-L1 on 2026-12-08: a slept night is a day).** A day is `floor(dayTime / 24000)` of the overworld clock (`core/GameDays`). Sleeping starts a new day; `/time set` backwards is tolerated (a run happens on any change of day index, budget stamps from the "future" stop counting). Durations that are not days (hazard half-life, dwell times, cooldowns) stay in elapsed game ticks. With `doDaylightCycle false` the day never changes, so daily decisions pause.

| Decision | Score | Fires when | Output |
|---|---|---|---|
| Request job change to group g | `S = affinity(g) − affinity(current) + 0.3·ambitious·(skillFit(g) − skillFit(cur))/20 + goalBonus − 0.4·[days in job < 5]` | `S > 0.5` and a building of group g has a free worker slot | request (approval list) |
| Volunteer for open position (unemployed only) | `S = affinity(g) + 0.2·ambitious` over groups with free slots | best `S > 0` | request; Advisory colonies get a chat line only |
| Choose a skill to train | `argmax over skills: (curious·0.5 + goalBonus) + (cap − level)/cap` | daily | changes STUDY preference and the reason shown; no XP is granted |

Approving a job change calls `IAssignsCitizen#assignCitizen(ICitizenData)` (API, `api/colony/buildings/modules/IAssignsCitizen.java` line 28) on the target building's worker module after removing the citizen from the old one, on the server, as the approving player. Job affinity drifts after each day of work: `affinity(cur) += 0.01·(happiness − 5)/5`.

## B4. Upgrade decisions and autonomy levels

Candidates (checked once per in-game day per colony, see the day rule in B3, at most 3 per day):

* the citizen's work building: `level < getMaxBuildingLevel()`, not `isPendingConstruction()`, no open work order for it;
* the citizen's home building (same checks);
* equipment: MineColonies already auto-requests tools and armour, so this is **advisory only** ("I could use better armour").

Score for building upgrade `b` proposed by citizen `c`:

```
S = 0.4·ambitious_c + 0.3·[level_b < mean level of colony buildings] + 0.2·[goal is LEAD_WORKPLACE or BETTER_HOME] + 0.1·(1 − happiness_c/10)
```

Proposal when `S ≥ 0.5`. One proposal per building per 5 days.

| Level (per colony) | What citizens may do | Player authority check |
|---|---|---|
| `ADVISORY` | chat interaction only | none needed; nothing happens |
| `REQUEST` (default) | add a pending entry to the colony approval list (and a chat line) | Approve in the UI requires `Action.MANAGE_HUTS` in that colony; server re-checks on the packet |
| `AUTONOMOUS` | queue an upgrade for allowed building types, within budget | a player is passed to `IBuilding#requestUpgrade(player, BlockPos.ZERO)` (`BlockPos.ZERO` = any builder; MineColonies only sends that player research warnings). It is the colony owner, else a player with `MANAGE_HUTS`, else the single-player host (for colonies held through a stand-in owner such as a faction FakePlayer). In single player it is always the player while the world runs; this is not a presence gate (SP-2 / CR-CM-1). Only a dedicated server with nobody qualifying falls back to the approval list |

Autonomous budget (per colony settings): allowed building types (list), `maxAutoLevel` (default 3), `maxAutoUpgradesPer7Days` (default 1, counted in in-game days per the B3 day rule, stored as day indices), and "only if no other building work order is open". **Limitation, stated plainly:** an item-cost budget (for example "spend at most 64 stone bricks") is not checked, because the resource list of an upgrade exists only after MineColonies has created and loaded the work order's blueprint. The count- and level-based budget is the closest workable version (Open questions Q4).

Citizens never start removals, never place or break blocks, and never take items from the warehouse. All building work goes through MineColonies' normal builder and request system.

## B5. Explainability

`DecisionRecord { long gameTime; String decisionType; String outcome; String reasonKey; List<String> reasonArgs; float score }`, last 20 per citizen, saved. Reason strings are translation keys, for example:

* `colonyminds.reason.job_change` = "Asked to move to the %1$s: %2$s, high %3$s." → "Asked to move to the Library: curious, high Intelligence."
* `colonyminds.reason.activity.visit_friend` = "Went to see %1$s (good friends, felt lonely)."

## UI additions

* **Mind tab** on the citizen window (added to `MainWindowCitizen` with BlockUI's `Loader`, as Colony Trade adds its town hall tab): traits, goal, needs as bars, job affinities (top 3), last 10 decisions, top 5 relationships. Read-only. Data from `CitizenMindSnapshotPayload` (S2C) on request.
* **Approvals window**: opened from a button on the Mind tab and from `/colonyminds approvals`. Lists pending requests with Approve / Deny. The server keeps MineColonies' `MANAGE_HUTS` check as a guard, so the player approves in their own colonies and sees citizens of colonies they don't manage (for example AI faction colonies) read-only (CR-CM-7).
* **Colony settings** in the approvals window: autonomy level, allowed types, budget numbers, text display mode.

## Config (server)

`autonomy.enabled`, `autonomy.leisureLayer`, `autonomy.careerRequests`, `autonomy.defaultLevel` (ADVISORY/REQUEST/AUTONOMOUS, default REQUEST), `autonomy.maxDecisionsPerTick`, `autonomy.softmaxTemperature`.
