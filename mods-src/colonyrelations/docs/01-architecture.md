# 01 — Architecture

Mod id `colonyrelations` (one constant: `ColonyRelations.MOD_ID`), package `com.aexm.colonyrelations`.

## Rules

1. **No Mixins, reflection or access transformers.** MineColonies' `AGENTS.md` doesn't support addons that patch internals, and
   the spec asks to avoid "reckless" modification. Every hook is in `00-ground-truth.md`.
2. **Server-authoritative.** Clients send intents (`RequestCitizenSocial`, `PerformSocialAction`) and display what the server
   sends (`CitizenSocialView`, `DialogueLine`). Clients never compute stats.
3. **Own save, per colony.** `ColonyRelationsSavedData` stores a `ColonyBook` in the colony's dimension as
   `colonyrelations_<colonyId>.dat`, with `schemaVersion` and a migration hook. MineColonies' NBT is never written.
4. **RomanceGate is last.** Every stat change: `RelationshipStatChangeEvent` listeners → trait multipliers and diminishing
   returns → RomanceGate. States: `RelationshipStateChangeEvent` → RomanceGate. Reads re-apply the gate.

## Packages

```
api/        PUBLIC, versioned (ColonyRelationsAPI.API_VERSION = 1): IColonyRelationsAPI, IRelationshipManager,
            IRelationship, PartyRef, Stat, Reason, Tier, RomanticState, Trait, Memory, StatChange,
            event/RelationshipStatChangeEvent, event/RelationshipStateChangeEvent
core/       pure: RomanceGate, StatMath, TierRules, Compatibility, TraitRoller, RelationshipRecord, ColonyBook
            server: RelationsService (IRelationshipManager), SocialService (actions + tab content),
            SocialScheduler (1/60 of citizens per second), MineColoniesHooks (event bus)
core/life/  Phase 2. pure: LifeEngine (courtship rules), LifeClock (colony clock), LifeTuning, Relations, LifeView,
            LifeSignal. game: LifePaths (runs the engine each colony hour; ring, wedding, births, deaths, housing),
            ServiceRelations (Relations over RelationsService), Moods (timed happiness/speed/leave), Housing,
            ColonyStorage
events/     Phase 2: EventDef + EventLoader (datapack relationship_events), EventService (fire, alert, window,
            choose, defaults, scheduled items), Effects (effect and requirement types)
content/    datapack loaders: traits, gift_tastes, dialogue, job_groups; Dialogue (fragment assembly)
data/       ColonyRelationsSavedData
network/    payloads + registration (Phase 2: EventOpenPayload to the client, EventChoicePayload to the server)
client/     Relationships bookmark (ScreenEvent + BlockUI Loader), WindowCitizenRelations, WindowRelationEvent
command/    /colonyrelations
config/     server config (all spec keys)
```

Effects live in `events/Effects` rather than their own package. Still planned: `dialogue` window (Phase 3), journal and
family tree windows (Phases 3–4).

## Data flow

```mermaid
flowchart LR
  MC[MineColonies event bus] --> H[MineColoniesHooks]
  T[ServerTickEvent] --> S[SocialScheduler]
  P[Player clicks in Relationships tab] --> N[PerformSocialAction] --> SS[SocialService]
  H --> R[RelationsService]
  S --> R
  SS --> R
  R -->|listeners, traits, diminishing, RomanceGate| B[(ColonyBook / colonyrelations_ID.dat)]
  SS --> V[CitizenSocialView] --> UI[WindowCitizenRelations]
  DP[datapacks: traits, gift_tastes, dialogue, job_groups] --> SS
```

## Phase 2 flow

```mermaid
flowchart LR
  S[SocialScheduler, every second] --> L[LifePaths.tick: colony clock, up to 6 hours]
  L --> E[LifeEngine: hour and daily rules]
  E -->|signals| L
  L --> EV[EventService.fire] --> C[chat alert with Resolve] --> W[WindowRelationEvent]
  W -->|EventChoicePayload| EV2[EventService.choose] --> FX[Effects]
  L -->|each hour| D[EventService.hourly: defaults, scheduled items, wedding at noon] --> FX
  MCD[CitizenDiedModEvent] --> G[LifePaths.onDeath: grief, Grief event] --> F[forget records]
```

## Next to Colony Minds

Scott decided (2026-12-05) that Colony Relations owns relationships. When `colonyrelations` is loaded, Colony Minds'
`relationshipsActive()` is false: its relationship graph stops changing (its `applyDelta` returns zero) and its proximity driver
stops, so nothing is counted twice. Colony Minds keeps pathing, autonomy and its own text events. Both mods add a citizen-window
bookmark; Colony Relations' sits at y 8, Colony Minds' at y 222.

## Performance

Scheduler: once per second each colony evaluates ⌈n/60⌉ citizens; a turn scans the colony's citizen list once (O(n)), so a
150-citizen colony does 3 × 150 = 450 cheap checks per second. Drift is lazy (computed on read for the days missed).
`/colonyrelations debug perf` prints the measured average ms per tick (target < 0.5 ms for 150 citizens).
