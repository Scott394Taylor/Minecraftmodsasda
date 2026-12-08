# 01 — Architecture overview

Working title **Colony Minds**, mod id `colonyminds`, package `com.aexm.colonyminds` (same owner prefix as Colony Trade). Targets MC 1.21.1, NeoForge ≥ 21.1.200, MineColonies ≥ 1.1.1420 (see `00-ground-truth.md`).

## Design principles (from the brief, plus what the source forced)

1. **No Mixins.** MineColonies' `AGENTS.md` says Mixin addons are unsupported. Every feature uses the API, NeoForge events, datapack tags, or a public method on a core class (listed in the risk register).
2. **MineColonies keeps priority.** Colony Minds never overrides eating, sleeping, sickness, mourning, raids or work. It only acts in the gaps MineColonies leaves (idle/leisure time, path costs, chat) and through requests the player approves.
3. **Server-authoritative.** All logic runs on the logical server. Clients get read-only snapshots for the citizen "Mind" tab and the approval list.
4. **Own save file.** All data lives in `ColonyMindsSavedData` (overworld `DimensionDataStorage`, file `data/colonyminds.dat`), versioned, with migrations. MineColonies' citizen/colony NBT is never written. Happiness modifiers and interactions that Colony Minds adds to MineColonies objects disappear on their own if the mod is removed (Ground Truth §4 and §8).
5. **Time-sliced.** One scheduler walks all citizens of all colonies round-robin with a per-tick budget, so 100+ citizens cost a bounded amount per tick (`06-performance.md`).
6. **Config everywhere.** World settings for global switches and numbers: a NeoForge SERVER config, `colonyminds-server.toml`, which applies to one world when a copy sits in `<world>/serverconfig/`. It is not edited in game yet: the Realm Ledger's World Settings page lists only Colony Nations' own configs (checked with the Ledger thread, 2026-12-08); listing Colony Minds there would need a small registration hook on the Ledger side (open question Q11). Per-colony settings are stored in the save file and edited by the player from the Mind tab or `/colonyminds` (CR-CM-4).

## Mixin list

**Empty.** Features that would have needed one, and what replaces them:

| Wanted | Why it would need a Mixin | Replacement |
|---|---|---|
| Add hazard cost to *every* path job (tree finding, random walk, raider paths) | Jobs are built inside private/protected navigator methods and core AIs (`new PathJob…` in 10 core files) | Hazard costs apply to `walkTo` jobs (the main "go to position" path used by `EntityNavigationUtils.walkToPos`, i.e. most work/leisure walking) plus the dangerous-blocks tag, which every job already respects. Other jobs: upstream API request (Open questions Q1). |
| Change `CitizenAI#calculateNextState` (private) | Private method | Add Colony Minds' own leisure states as an EVENT transition that only fires when MineColonies has chosen IDLE (same pattern as `EntityAICitizenWander`). |
| Set `leisureTime` | No setter in the API | Not changed. Daily scheduling chooses *what* a citizen does with leisure MineColonies grants, not *when*. |
| Persist data inside `CitizenData` NBT | No extension point | Own `SavedData`. |
| Fire a "born" event | `CitizenAddedSource.BORN` is never posted | Detect births on our scan: a citizen id we have not seen, `isChild()`, with a non-empty parent name (`getParents()`). |

## Modules and packages

```
com.aexm.colonyminds
├── ColonyMinds                      mod entry: config, payloads, listeners
├── api/                             PUBLIC, versioned (ColonyMindsApi.API_VERSION)
│   ├── ColonyMindsApi               static accessor, returns IColonyMindsApi
│   ├── IColonyMindsApi              relationships(), textEvents(), states()
│   ├── relationship/                IRelationshipApi, RelationshipKey, RelationshipValues, RelationshipDimension,
│   │                                RelationshipState, RelationshipStates, IRelationshipStateRegistry, AgeRule
│   ├── event/                       RelationshipChangedEvent, RelationshipStateChangedEvent, TextEventFiredEvent
│   └── textevent/                   ITextEventTriggerRegistry, TextEventTrigger
├── core/
│   ├── ColonyScheduler              round-robin, per-tick budget
│   ├── MineColoniesHooks            subscribes to MineColonies' event bus
│   ├── ColonyScan                   detects births, raid start/end, new citizens
│   └── CompatDetector               Pathfinding Edition / MindOfTheColony detection
├── data/                            ColonyMindsSavedData (+ codecs, version, migrations), CitizenMind, ColonySettings
├── pathing/                         HazardCostModel (pure), HazardMap, HazardAwareNavigator, HazardPathJobMoveToLocation,
│                                    EscalatingStuckHandler, HazardListener, HazardReporter
├── autonomy/                        Trait, Need, NeedState, UtilityModel (pure), Activity, ActivityStates,
│                                    CitizenActivityHook, CareerAdvisor, UpgradeAdvisor, AutonomyLevel, DecisionRecord
├── relationship/                    RelationshipGraph, RelationshipManager (implements IRelationshipApi), Drivers
├── textevent/                       TextEventDefinition (+ codec), TextPool, TextEventLoader (reload listener),
│                                    TextEventSelector (weighted, no-repeat), Conditions, Placeholders, TextDisplay
├── network/                         payloads (S2C mind snapshot, approvals list; C2S request, decide, settings)
└── client/                          Mind tab on the citizen window, approvals window (BlockUI)
```

## Data flow

```mermaid
flowchart LR
  subgraph MineColonies
    EB[MineColonies EventBus]
    CIT[CitizenData / EntityCitizen]
    NAV[IPathNavigateRegistry]
    INT[Interactions / chat]
    HAP[Happiness handler]
    WO[Work orders / requestUpgrade]
  end
  subgraph NeoForge
    TICK[ServerTickEvent.Post]
    DMG[LivingDamageEvent.Post]
    RL[AddReloadListenerEvent]
    NET[Payloads]
  end
  EB --> HOOKS[MineColoniesHooks]
  TICK --> SCHED[ColonyScheduler]
  DMG --> HL[HazardListener]
  RL --> TEL[TextEventLoader]

  SCHED --> SCAN[ColonyScan: births, raids]
  SCHED --> AUT[Autonomy: needs + utility]
  SCHED --> REL[Relationship drivers: proximity, coworkers]
  SCHED --> TES[TextEventSelector]
  HOOKS --> REL
  HOOKS --> TES
  SCAN --> REL
  SCAN --> TES

  HL --> HM[HazardMap per colony]
  HM -. immutable snapshot .-> HCM[HazardCostModel]
  NAV --> HAN[HazardAwareNavigator] --> HCM
  HAN --> ESH[EscalatingStuckHandler] --> HM

  AUT --> ACT[Activity states on citizen AI]
  AUT --> REQ[Requests / advisories]
  REQ --> INT
  REQ --> APPROVALS[Approval list] --> WO
  REL --> TES
  TES --> INT
  TES --> HAP
  REL --> HAP
  AUT & REL & HM --> SD[(ColonyMindsSavedData)]
  SD --> NET --> UI[Mind tab / approvals UI]
```

## How the three workstreams interact

* **A → B:** the hazard map feeds the `safety` need (a citizen whose route or workplace is in a hot spot gets a higher safety need and may ask to change route or job), and the `cautious` trait scales hazard costs.
* **B → C:** traits feed relationship drift (sociable citizens gain familiarity faster; rivalry needs an `irritable`-style mismatch) and text-event conditions. Social need is satisfied by text events that involve two citizens.
* **C → B:** friends weigh "visit friend" leisure higher; a partner's job and home affect career suggestions (move closer to partner's work).
* **A → C:** surviving the same raid or hazard together is a relationship driver; a hazard death drives grief.
* **All → text events:** game events (raid end, death, birth, building complete, job change) are triggers for the data-driven text events, which are the main player-visible output of B and C.

## Lifecycle

1. `FMLCommonSetupEvent`: subscribe to MineColonies' event bus; register the navigator predicate (unless Pathfinding Edition is present and config says defer); register interaction validators.
2. `AddReloadListenerEvent`: load text events and pools from `data/*/colonyminds/text_events` and `text_pools`.
3. `ServerStartedEvent`: load `ColonyMindsSavedData`, run migrations.
4. Every server tick: `ColonyScheduler` spends at most `scheduler.citizenBudgetPerTick` citizen evaluations.
5. Colony/citizen removed: drop that colony's or citizen's rows on the next scan; deleted-colony data is dropped immediately on `ColonyDeletedModEvent`.
