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
            Phase 4: Kin (family check without the partner, F1), Reputation (profile points, Loyalty multiplier),
            SocialViews (the Social page and the family tree, built on the server)
core/life/  Phase 2. pure: LifeEngine (courtship rules), RomanceRules (Phase 3: the romance gates and chances shared by
            players and citizens), LifeClock (colony clock), LifeTuning, Relations, LifeView, LifeSignal. game: LifePaths (runs the engine each colony hour; ring, wedding, births, deaths, housing),
            ServiceRelations (Relations over RelationsService), Moods (timed happiness/speed/leave), Housing,
            ColonyStorage; Phase 4: Family (adoption, adoptable children, the leader's child)
core/romance/ Phase 3. PlayerRomance (dialogue answers and pages), Dates (sessions, spots, topics), PlayerMarriage
            (wedding, upkeep, Steward, jealousy, neglect, loss), PlayerBonds (a player's partner across colonies),
            Journal (the Relationship Journal's rows); Phase 4: Household (the Leader's Household and its children)
block/      Phase 3: DateBenchBlock (ModBlocks)
events/     Phase 2: EventDef + EventLoader (datapack relationship_events), EventService (fire, alert, window,
            choose, defaults, scheduled items), Effects (effect and requirement types)
content/    datapack loaders: traits, gift_tastes, dialogue, job_groups; Dialogue (fragment assembly)
data/       ColonyRelationsSavedData
network/    payloads + registration (Phase 2: EventOpenPayload to the client, EventChoicePayload to the server;
            Phase 3: DialogueRequest/DialogueView, JournalRequest/Journal; Phase 4: SocialRequest/SocialView,
            FamilyTree; protocol 3)
client/     Relationships bookmark (ScreenEvent + BlockUI Loader), WindowCitizenRelations, WindowRelationEvent,
            Phase 3: WindowDialogue, WindowJournal, ClientKeys (Talk; the Journal key is retired in 0.7.0, D51)
            Phase 4: SocialTab (Town Hall bookmark), WindowSocial (Town Hall page), WindowSocialBook (stand-alone),
            SocialLists, WindowFamilyTree
integration/ 0.5.0: Vetoes (IMC method `romance_veto`: other mods name unfree citizens, read by RomanceGate's rule 1b)
             0.6.0: Faiths (IMC `citizen_faith`, `faith_affinity`, `rite_officiant` from Colony Nations' Religion:
             the faith factor on the affinity baseline, the officiant at weddings and funerals). Every IMC
             receiver reads only its own methods (getIMCStream(Predicate)): FML's stream removes what it passes.
command/    /colonyrelations
config/     server config (all spec keys)
```

Effects live in `events/Effects` rather than their own package. In-game tests live in `src/gametest` (never in the jar) and run on CI in a GameTest server with MineColonies.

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

## Phase 3 flow

```mermaid
flowchart LR
  K[Talk key, mouse 4 / Talk… button] --> RQ[DialogueRequestPayload] --> PR[PlayerRomance.handle]
  PR -->|answers| RR[RomanceRules: gates and chances] --> R[RelationsService]
  PR --> D[Dates: spot, walk, topics]
  PR --> PM[PlayerMarriage: proposal, wedding scheduled]
  PR --> VW[DialogueViewPayload] --> WD[WindowDialogue]
  LE[LifeEngine, citizens] --> RR
  L[LifePaths each colony hour] --> PM2[PlayerMarriage: wedding, upkeep, Steward at 7, neglect] --> EV[EventService: personal events]
  J[/colonyrelations journal] --> JB[Journal.build] --> WJ[WindowJournal]
  L[Realm Ledger People chapter, IMC ledger_register] --> LP[integration/LedgerPages] --> JB
```

## Phase 4 flow

```mermaid
flowchart LR
  LE[LifeEngine.triggers, daily] -->|Love Triangle, Feud, Broken Engagement, Secret Admirer| EV[EventService.fire]
  LP[LifePaths daily] -->|Adoption Request, Rival Suitors| EV
  DEATH[LifePaths.onDeath] -->|Inheritance Dispute| EV
  HH[Household.daily] -->|leader's child, Household Arrival| EV
  FX[Effects: elope] -->|Elopement| EV
  CMD[/colonyrelations debug fire/] --> HR[EventService.fireByHand] --> EV
  EV --> W[WindowRelationEvent, up to 5 choices] --> CH[EventService.choose] --> FX2[Effects: pick, court, fight, adopt, reputation...]
  FX2 --> REP[Reputation marks] --> RS[RelationsService: Loyalty gains x1.2]
  TH[Town Hall window] --> TAB[SocialTab bookmark] --> SR[SocialRequestPayload] --> SV[SocialViews.build] --> WS[WindowSocial]
  WS -->|Family tree| FT[SocialViews.family] --> WF[WindowFamilyTree]
```

Personal events (`"personal": true`: Neglect, Jealousy, and in Phase 4 Rival Suitors and Household Arrival) belong to the player in their `player` role: only that player
is alerted, sees them in `/colonyrelations event list` and may answer; "leader" in their effects means that player.

## Next to Colony Minds

Scott decided (2026-12-05) that Colony Relations owns relationships. When `colonyrelations` is loaded, Colony Minds'
`relationshipsActive()` is false: its relationship graph stops changing (its `applyDelta` returns zero) and its proximity driver
stops, so nothing is counted twice. Colony Minds keeps pathing, autonomy and its own text events. Both mods add a citizen-window
bookmark; Colony Relations' sits at y 8, Colony Minds' at y 222.

## Performance

Scheduler: once per second each colony evaluates ⌈n/60⌉ citizens; a turn scans the colony's citizen list once (O(n)), so a
150-citizen colony does 3 × 150 = 450 cheap checks per second. Drift is lazy (computed on read for the days missed).
`/colonyrelations debug perf` prints the measured average ms per tick (target < 0.5 ms for 150 citizens).
