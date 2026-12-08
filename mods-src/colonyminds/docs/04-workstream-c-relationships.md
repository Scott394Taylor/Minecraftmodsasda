# 04 — Workstream C: relationship framework skeleton and text events

## C1. Data model

One graph per colony, stored in `ColonyMindsSavedData`.

```
RelationshipKey   = unordered pair (citizenA, citizenB), A < B, packed into a long
RelationshipValues {
  float familiarity   // 0..100   how well they know each other
  float affinity      // −100..100 like / dislike
  float trust         // 0..100
  float rivalry       // 0..100
  float romance       // 0..100   ALWAYS 0 unless both are adults and not related
  ResourceLocation state
  long lastInteraction  // game time
}
```

Only pairs that have interacted are stored (sparse). At 100 citizens the worst case is 4,950 pairs; in practice proximity limits it to a few hundred (see `06-performance.md`).

**Family is not duplicated.** Parent, child, sibling and partner links are read live from MineColonies (`ICitizenData#getChildren`, `getSiblings`, `getParents`, `getPartner`, `isRelatedTo`; Ground Truth §5). The API exposes them as derived, read-only `FamilyLink`s.

### States

Built-in states (`colonyminds:` namespace), evaluated after every value change, with hysteresis (enter / leave thresholds) so a pair does not flicker:

| State | Enter when | Leave when | Romantic |
|---|---|---|---|
| `stranger` | default | | no |
| `acquaintance` | familiarity ≥ 15 | familiarity < 10 | no |
| `friend` | familiarity ≥ 40 and affinity ≥ 30 | affinity < 20 or familiarity < 30 | no |
| `close_friend` | familiarity ≥ 70, affinity ≥ 60, trust ≥ 50 | affinity < 50 or trust < 40 | no |
| `rival` | rivalry ≥ 50 and rivalry ≥ affinity + 50 | rivalry < 35 | no |
| `partner` | romance ≥ 60 and affinity ≥ 50 (adults, not related, neither has a MineColonies partner) | romance < 40 | **yes** |
| `spouse` | mirrored: MineColonies' `getPartner()` links the two | MineColonies link removed | **yes** |

Priority when several match: spouse > partner > rival > close_friend > friend > acquaintance > stranger.

**Spouse and MineColonies' partner field.** MineColonies already sets partners itself when a child is born (`ReproductionManager` lines 159–160) and through quests. Colony Minds **reads** that field and never writes it by default, because writing it changes who MineColonies picks as parents. A config switch `relationships.writePartnerToMineColonies` (default `false`) would let a future content mod make Colony Minds partners into MineColonies partners; this is a decision for you (Open questions Q2).

## C2. Age rule (enforced in the data layer)

`AgeRule` (`api/relationship/AgeRule.java`) is the single gate, used by `RelationshipGraph` itself, not by content. It is pure Java (booleans in, boolean out) so it is unit-tested without Minecraft (`AgeRuleAndValuesTest`):

```java
public static boolean romanceAllowed(boolean aIsChild, boolean bIsChild, boolean related) {
    return !aIsChild && !bIsChild && !related;
}
public static boolean rivalryAllowed(boolean aIsChild, boolean bIsChild) {
    return aIsChild == bIsChild;
}
```

The MineColonies adapter is `IRelationshipApi#romanceAllowed(ICitizenData a, ICitizenData b)`, which passes `a.isChild()`, `b.isChild()` and `a.isRelatedTo(b) || b.isRelatedTo(a)`.

* `RelationshipGraph#applyDelta` clamps any romance delta to 0 (and drops it from the fired event) when `romanceAllowed` is false.
* State evaluation never enters a state whose `RelationshipState#romantic()` is true unless `romanceAllowed` holds. This covers states registered by other mods.
* The daily scan (and load from disk) resets romance to 0 and drops any romantic state on pairs that fail the rule, covering data from old saves or another mod.
* Text events: `romance` effects are applied through the same graph method, so they are clamped too, and the selector skips events whose conditions require a romantic state when the pair fails the rule.
* A pair that includes a child may only reach stranger, acquaintance, friend and close_friend. `rival` is allowed between two children (playground squabbles) but blocked for child–adult pairs. Family links are always visible.
* When a child grows up (`isChild()` turns false, seen by the scan), nothing changes automatically: romance starts at 0.

## C3. Relationship drivers

All deltas are per occurrence, then scaled: `Δ' = Δ × socialFactor`, where `socialFactor = 1 + 0.25·(sociable_a + sociable_b) − 0.25·(reserved_a + reserved_b)` for familiarity and affinity. Rivalry deltas use `1 + 0.5·(irritable_a + irritable_b)`.

| Driver | Detection | familiarity | affinity | trust | rivalry | Rate limit |
|---|---|---|---|---|---|---|
| Proximity | scheduler: two citizens within 6 blocks | +0.5 | 0 | 0 | 0 | once per pair per 2,400 ticks |
| Same workplace | same `getWorkBuilding()` | +2 | +0.5 | +0.5 | 0 | once per pair per day |
| Same home | `doesLiveWith` | +2 | +1 | +0.5 | 0 | once per pair per day |
| Shared meal | both in the same restaurant building while MineColonies state is EATING | +1 | +1 | 0 | 0 | once per pair per day |
| Survived a raid together | raid end (scan sees `isRaided()` go false), both alive, both in colony | +5 | +5 | +5 | −5 | per raid |
| Colleague death | `CitizenDiedModEvent`: for each coworker / housemate / friend of the deceased | 0 | 0 | 0 | 0 | queues a grief text event; affinity +2 among the mourners (shared grief) |
| Birth | scan detects new child: parents and siblings | +10 (child ↔ family) | +10 | +10 | 0 | once |
| Building completed | `BuildingConstructionModEvent`: builder ↔ building's workers | +3 | +3 | +2 | 0 | per event |
| Job change | `CitizenJobChangedModEvent`: new coworkers | +3 | 0 | 0 | 0 | per event |
| Gift | text event effect (future content) | 0 | +5 | +2 | 0 | per event |
| Conflict | text event effect in `rivalry` category | 0 | −3 | −2 | +5 | per event |

Decay (daily): familiarity −0.5 after 3 days without contact (floor 10 for coworkers or family); affinity moves 1% toward 0; rivalry −1; romance −0.5 after 5 days without contact.

## C4. Public API

Versioned with `ColonyMindsApi.API_VERSION = 1` (semantic: additive changes keep the number, breaking changes bump it). Java interfaces are in `src/main/java/com/aexm/colonyminds/api/` (see the skeleton). Summary:

* `IRelationshipApi`: `getValues`, `getState`, `getRelationships(citizen)`, `applyDelta(colony, a, b, delta, cause)`, `familyLinks(citizen)`, `romanceAllowed(a, b)`.
* `IRelationshipStateRegistry`: `register(RelationshipState)`; a state has an id, a priority, `romantic()`, and an enter/leave predicate on `RelationshipValues`. Registration only during `FMLCommonSetupEvent` (the registry freezes afterwards).
* `ITextEventTriggerRegistry`: register new trigger types (`TextEventTrigger` id + how to collect the citizens involved) so content mods can add events like "gift given".
* NeoForge events on `NeoForge.EVENT_BUS` (server thread): `RelationshipChangedEvent` (cancellable, delta is mutable, romance already clamped), `RelationshipStateChangedEvent` (after the fact, not cancellable), `TextEventFiredEvent` (cancellable, before display).

## C5. Text event system

### Files (datapack-loadable)

* Events: `data/<namespace>/colonyminds/text_events/<path>.json`
* Text pools: `data/<namespace>/colonyminds/text_pools/<path>.json`
* Job groups: `data/<namespace>/colonyminds/job_groups/<group>.json`

Loaded by a `SimpleJsonResourceReloadListener` registered in `AddReloadListenerEvent`; invalid files are logged and skipped. JSON Schemas are in `src/main/resources/schemas/`.

### Event definition

```json
{
  "format": 1,
  "category": "smalltalk",
  "trigger": { "type": "colonyminds:random_tick" },
  "participants": { "other": "nearby" },
  "conditions": {
    "speaker": { "age_group": "adult", "job_group": ["kitchen"], "traits": { "any_of": ["sociable"] }, "happiness": { "min": 4 } },
    "other":   { "age_group": "any" },
    "pair":    { "state": ["acquaintance", "friend", "close_friend"] },
    "world":   { "time_of_day": ["day", "evening"], "weather": ["clear"] }
  },
  "weight": 10,
  "cooldown_ticks": 6000,
  "pair_cooldown_ticks": 12000,
  "text_pools": ["colonyminds:smalltalk/general", "colonyminds:smalltalk/{job_group}"],
  "display": ["log", "bubble"],
  "effects": {
    "relationship": { "familiarity": 1.0, "affinity": 0.5 },
    "happiness": { "id": "colonyminds_social", "value": 1.2, "days": 1 },
    "satisfies": ["social"]
  }
}
```

* `trigger.type`: `colonyminds:random_tick` or a game event: `colonyminds:raid_ended`, `colonyminds:citizen_died`, `colonyminds:citizen_born`, `colonyminds:building_completed`, `colonyminds:job_changed`, `colonyminds:state_changed` (with `"to": "<state>"`), plus registered ones.
* `participants.other`: `none`, `nearby` (closest citizen ≤ 8 blocks), `coworker`, `housemate`, `friend`, `rival`, `partner`, `deceased` (name only), `newborn`, `subject` (the citizen the game event is about).
* Conditions: `job` (registry ids), `job_group`, `gender` (`male`/`female`/`any`), `age_group` (`adult`/`child`/`any`), `traits` (`all_of`/`any_of`/`none_of`), `happiness` (`min`/`max`, MineColonies' 0–10 scale), pair `state` list, pair value ranges (`familiarity`, `affinity`, …), `time_of_day` (`morning` 0–3999, `day` 4000–10999, `evening` 11000–13999, `night` 14000–23999), `weather` (`clear`/`rain`/`thunder`).
* `{job_group}` in a pool id is replaced by the speaker's group; missing pools are skipped.

### Text pools

```json
{ "format": 1,
  "gender_subject": "other",
  "entries": [
    { "key": "colonyminds.text.grief.general.1", "weight": 1 },
    { "variants": { "male": "…male", "female": "…female", "neutral": "…neutral" }, "weight": 1 } ] }
```

Variants are picked by the gender of `gender_subject` (`speaker` or `other`). If the variant is missing, or `text.genderedVariants = false` in config, the `neutral` key is used. Lines are translation keys; placeholders are positional so the client translates them: `%1$s` citizen, `%2$s` other, `%3$s` job, `%4$s` building, `%5$s` colony (the brief's `{citizen}`, `{other}`, … map to these in order; the generator in `tools/textgen` converts them).

### Selection

1. Random tick: when a citizen's scheduler turn comes and it is awake and not working (or the event allows working), roll `p = text.chancePerTurn` (default 0.08). Game events fire immediately for the citizens involved.
2. Collect candidate events with a matching trigger. Drop those on cooldown (per citizen per event, per pair per event, and a colony-wide minimum gap of `text.colonyMinGapTicks`, default 200).
3. Resolve `other` and check all conditions, including the age rule.
4. Weighted random choice by `weight`.
5. Merge the event's pools, drop keys in the speaker's no-repeat ring buffer (last 8 keys, config), weighted random choice; if all are excluded, clear the oldest half and retry once.
6. Fire `TextEventFiredEvent`; if not cancelled, display and apply effects.

### Display (config, default `log` + `bubble`)

* `chat`: `Component.translatable(key, args)` to the player when within 32 blocks of the speaker (distance only, CR-CM-7).
* `bubble`: S2C payload to players tracking the entity; the client draws the text above the citizen for 5 s in `RenderLivingEvent.Post` (UNVERIFIED alongside MineColonies' own citizen name/status rendering; needs an in-game check).
* `log`: last 20 lines per citizen in the Mind tab.

## C6. Starter content

* `assets/colonyminds/lang/en_us.json`: **494 unique sentences** (404 single lines: 224 job-specific across 14 job groups plus 180 general, and 30 lines × 3 gender variants = 90). Counted and checked for duplicates by `tools/textgen/gen_data.py`.
* 58 text pools (10 categories × job group, general and gendered), 13 example events (≥ 5 required) and 14 job-group files covering all 50 MineColonies jobs, all under `data/colonyminds/colonyminds/`. `tools/validate_data.py` checks every file against `schemas/` and checks that every pool key exists in `en_us.json`.

### Job groups (all 50 MineColonies jobs in 1.1.1420)

| Group | Jobs (`minecolonies:` ids) |
|---|---|
| builder | builder |
| logistics | deliveryman |
| mining | miner, quarrier, netherworker |
| forestry | lumberjack |
| farming | farmer, planter, florist, composter, beekeeper |
| husbandry | shepherd, cowboy, swineherder, chickenherder, rabbitherder, stablemaster |
| fishing | fisherman |
| kitchen | baker, cook, chef, cookassistant |
| crafting | blacksmith, stonemason, sawmill, fletcher, glassblower, dyer, mechanic, concretemixer, alchemist |
| processing | smelter, stonesmeltery, crusher, sifter |
| guard | knight, marksman, ranger, huscarl, druid, cavalry, combattraining, archertraining |
| scholar | researcher, student, teacher, enchanter |
| care | healer, undertaker |
| child | pupil, and any citizen with `isChild()` regardless of job |
| general | unemployed adults and any job not listed (other mods' jobs) |

## Update 2026-12-05: Colony Relations owns relationships

Scott decided that relationships live in the separate Colony Relations addon (`mods-src/colonyrelations`). When it is installed,
`ColonyMinds.relationshipsActive()` is false: `RelationshipManager#applyDelta` changes nothing and the proximity driver is skipped,
so the two mods never count the same relationship twice. Without Colony Relations, workstream C behaves as described above.
