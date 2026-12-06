# Government (Factions module 01): design, Phase 0 and Phase 1

Spec: `01_Government_System_Subagent_Prompt_v2.md` (shared rules: `00_Shared_Project_Rules.md`). History:
[historical-basis.md](historical-basis.md). Code facts: [ground-truth.md](ground-truth.md). Open points:
[risks-and-questions.md](risks-and-questions.md). Plan: [roadmap.md](roadmap.md).

Every number below is in a data file or a named constant, and each worked example is a unit test (named in
brackets). The pure-Java tests (140, of which 23 are new) pass locally and in CI. The MineColonies-dependent parts
compiled in CI on PR 21 and both government GameTests passed there in two runs (47632274642 and 47632859269). The
Government tab itself has not been opened by a person yet: CI has no client, so the window layout and the bookmark
spacing are unchecked until it is played.

## 1. Where it lives

The spec's "Factions core" is Colony Nations (`mods-src/colonynations`). Government v2 is a set of packages inside
that mod, not a separate mod, because it replaces Colony Nations' five governments and shares its save file, its
Town Hall page and its simulation. It has its own switch: config `government.enabled` (Rule 8).

| Package | Contents | Needs Minecraft |
|---|---|---|
| `data` | `GovernmentDef`, `GovTraitDef`, `LeaderTraitDef`, `ClimateDef`, loaded by `Content` | no |
| `government` | `Climates`, `GovernmentSelector`, `TraitRoller`, `Governments`, `GovState`, `Council` (pure rules) | no |
| `council` | six job entries, `CouncilSeatModule`, `JobCouncillor`, `EntityAICouncillor` | yes |
| `core/GovernmentService` | server logic: state upkeep, player choice, appointments, the Government page | yes |
| `ui` | `WindowGovernment`, the Government bookmark in `TownHallTabs` | client |
| `api/event` | `GovernmentChangedEvent`, `LeaderChangedEvent` | yes |
| `persist` | save schema 2 and its migration | no |

No Mixins. The spec's other packages (`policy`, `ai`, `war`, `succession`, `integration`, `command`) arrive with
their phases ([roadmap.md](roadmap.md)).

### Data flow

Phase 1 (built):

```
datapack JSON (governments, traits, climates, cultures)
        │ Content (validated on load; tools/validate_data.py in CI)
        ▼
Founding (AI nation) ──► GovernmentSelector ──► Governments.setUp ──► Nation.gov (GovState) ──► save (schema 2)
   culture, biome tags      weights, choice        traits, stats          │
                                                                          ▼
Town Hall ► Government tab ◄── NationsViewPayload ◄── GovernmentService.view (server checks rank, config, seat)
   buttons ──► action "gov:..." ──► GovernmentService.adopt / appoint / dismiss ──► CouncilSeatModule (MineColonies)
```

Planned for Phase 3 (not built; shown because the spec asks for it): each ministry scores proposals from the
simulation state, the leader arbitrates between them using government weights and traits, and the chosen action is
carried out by the existing Colony Nations services (diplomacy, trade, joint projects), by Colony Freight for
logistics, and by MineColonies' raid manager for raids ([ground-truth.md](ground-truth.md) question 3).

```
ministries (steward, envoy, marshal, works, spiritual) ─► proposals with utility
        ▼
leader arbitration (government weights × leader traits × seat effectiveness E)
        ▼
actions: Colony Nations diplomacy/trade/projects │ Colony Freight logistics │ MineColonies raids
```

## 2. Climate

A settlement's climate is the first climate, in ascending `priority`, that has a tag among the biome tags of the
settlement's centre; Temperate (no tags, priority 1000) is the fallback (`government/Climates.classify`).

| Priority | Climate | Biome tags |
|---|---|---|
| 10 | Subterranean | `c:is_cave`, `c:is_underground` |
| 20 | Frozen | `c:is_icy`, `c:is_snowy_plains`, `c:is_aquatic_icy` |
| 30 | Arid | `c:is_desert`, `c:is_badlands` |
| 40 | Savanna | `c:is_savanna` |
| 50 | Tropical | `c:is_jungle`, `c:is_swamp`, `c:is_tree/jungle` |
| 60 | Highland | `c:is_mountain`, `c:is_windswept`, `c:is_plateau`, `c:is_hill` |
| 70 | Maritime | `c:is_beach`, `c:is_ocean`, `c:is_stony_shores`, `c:is_mushroom` |
| 80 | Cold | `c:is_taiga`, `c:is_snowy`, `c:is_cold/overworld` |
| 1000 | Temperate | (fallback) |

Example [CouncilTest]: tags {`c:is_icy`, `c:is_snowy`, `c:is_cold/overworld`} match Frozen (20) and Cold (80);
Frozen wins because 20 < 80.

## 3. Selection

For an AI nation founded with culture `c`, climate `k`, planned style pack `s` and personalities `P`:

```
w(g) = C(c, g) × K(g, k) × S(g, s) × Π over p in P of (1 + nudge(g, p))
```

- `C(c, g)`: the culture's weight for the government (`cultures/<c>.json` `governments`); a government the culture
  does not list has weight 0 and cannot be chosen.
- `K(g, k)`: `governments/<g>.json` `climates[k]`, or `otherClimates` when the climate is not listed.
- `S(g, s)`: 2 if `s` is in the government's `stylePacks`, else 1.
- `nudge(g, p)`: the government's `personalityNudge[p]`, 0 if absent.
- **Forced pairing:** if `s` is in some government's `forcedStylePacks`, only those governments are candidates
  (Nordic Spruce gives Jarldom, always). The name form follows the government: a nation named as a Kingdom is a
  Monarchy and the reverse.
- The government is drawn with probability `w(g) / Σ w` from a seed stored in the nation, so a save reproduces it.

Worked example [GovernmentSelectorTest]: culture Valeborn, climate Temperate, pack Medieval Oak, personalities
peaceful and proud.

| Government | C | K | S | Π(1 + nudge) | w | Chance |
|---|---|---|---|---|---|---|
| Monarchy | 4 | 2.0 | 2 | 1.3 | 20.8 | 20.8 / 25.3 = 82.2 % |
| Ecclesiastical Principality | 2 | 1.0 | 2 | 1.0 | 4.0 | 15.8 % |
| Merchant Republic | 1 | 0.5 | 1 | 1.0 | 0.5 | 2.0 % |

Sum 20.8 + 4.0 + 0.5 = 25.3.

**Player colonies** have no culture, so the player chooses once from the governments that fit the colony
(`GovernmentSelector.eligibleForPlayer`): if the colony's style pack forces a government, only that one; otherwise
every government that lists the pack in `stylePacks`, or lists the colony's climate with `K ≥ 1`, or has
`otherClimates ≥ 1`. If nothing fits, or config `government.playerAnyGovernment` is true, all 13 are offered. The
"or" rule is a design choice (D-G3). Adopting a government adds `Relations.SAME_GOVERNMENT` (+3) to the base
opinion with each AI nation that has the same government, as Colony Nations already does between AI nations.

## 4. Traits

**Government traits** (16, institutional): two are drawn without repeats.

```
w(t) = t.weight × t.governments[g] × t.climates[k] × culture.traitWeights[t]      (a missing factor counts as 1)
```

Worked example [TraitRollerTest]: Seafaring for a Northfolk Jarldom on a Maritime site:
`1 (weight) × 3 (jarldom) × 2 (maritime) × 2 (Northfolk) = 12`. In the same roll, Bureaucratic has no entry for
Jarldom, Maritime or Northfolk, so it is `1 × 1 × 1 × 1 = 1`, and Corrupt (base weight 0.25, no other entry) is
`0.25`.

**Leader traits** (12, personal): two are drawn by `weight`; when one is drawn, every trait it `excludes` (and every
trait that excludes it) leaves the pool. A new leader after a succession rolls new leader traits; the government
traits stay.

Phase 1 uses each trait's `stability`, `legitimacy`, `authority`, `warSupport` and `influence` entries for the
starting stats (next section). The other benefit and drawback keys in the data (for example `pirateResistance`)
are shown in the Government tab as text and take effect when their systems exist (Phases 2 to 5). They are listed
as not yet active in [risks-and-questions.md](risks-and-questions.md) (R-G5).

## 5. Starting stats

```
stat = clamp(0, 100, government.stats[stat] + Σ government-trait effects + Σ leader-trait effects)
```

The four stats are Stability, Legitimacy, Authority and War Support. War Support has base 50 for every
government. Influence starts at 0; it is earned over time from Phase 2 on.

Worked example [TraitRollerTest]: a Shogunate (stability 70, legitimacy 60, authority 65) with government traits
Isolationist (+8 stability) and Frugal (−5 legitimacy) and leader traits Charismatic (+8 legitimacy) and Brave
(+10 War Support):

| Stat | Base | Government traits | Leader traits | Result |
|---|---|---|---|---|
| Stability | 70 | +8 | 0 | 78 |
| Legitimacy | 60 | −5 | +8 | 63 |
| Authority | 65 | 0 | 0 | 65 |
| War Support | 50 | 0 | +10 | 60 |

The per-trait numbers are in `government_traits/*.json` and `leader_traits/*.json`. When a leader is replaced, each
stat moves by the new leader traits' effect minus the old leader traits' effect
[TraitRollerTest.aNewLeaderMovesTheStatsByTheTraitDifference].

Stability, Legitimacy and Authority do not change over time in Phase 1. Their change rules are Phase 2.

## 6. Council

Six seats: the leader's and one per ministry. The Town Hall level opens them.

| Seat | Opens at Town Hall level | Primary skill | Secondary skill |
|---|---|---|---|
| Leader (in a player colony: Regent) | 1 | Intelligence | Mana |
| Steward (treasury) | 2 | Intelligence | Knowledge |
| Envoy (diplomacy) | 3 | Mana | Knowledge |
| Marshal (war) | 4 | Strength | Agility |
| Works (building) | 5 | Creativity | Intelligence |
| Spiritual (culture) | 5 | Focus | Mana |

Ministry seats open at Town Hall levels 0 to 5: 0, 0, 1, 2, 3, 5. The spec fixes how many seats each level gives;
the order in which the ministries open is my choice (D-G2). Each government has its own historical office name for
each seat (`colonynations.office.<government>.<seat>`), sourced or labeled in the Historical Basis.

Effectiveness of a seat holder with primary skill `p` and secondary skill `s` (each 0 to 99):

```
E = 0.5 + (2p + s) / 297          297 = 3 × 99
```

So E runs from 0.5 (both 0) to 1.5 (both 99), and a vacant seat counts as 0.5. Worked example [CouncilTest]:
`p = 30`, `s = 15` gives `0.5 + (60 + 15) / 297 = 0.5 + 0.2525 = 0.7525`. In Phase 1, E is shown on the
Government tab; it starts to scale ministry results in Phase 3.

### Council seats as MineColonies jobs

- Six job entries (`colonynations:council_<seat>`) are registered in MineColonies' job registry.
- Six `CouncilSeatModule`s (a `WorkerBuildingModule` subclass) are added to the Town Hall's module list in common
  setup. A module holds one citizen once the Town Hall level opens its seat, else none. The limit depends only on
  the building level, so it is the same while a colony is still loading.
- **No automatic hiring** unless config `government.councilAutoFill` is true (default false). A stock worker module
  hires the first jobless citizen; six of them would take a young colony's first citizens away from building and
  farming. Seats are filled from the Government tab (jobless adults only; children never), and appointing replaces
  the holder.
- The modules create **no request resolvers**, so the Town Hall stays out of the request system as in a stock game.
- A councillor walks to the Town Hall and holds a sitting once a minute, which costs a little food and gives 2 work
  experience (the researcher's rate), so seat skills grow with service. Councillors use MineColonies' noble model
  and the leader's seat the aristocrat model.
- In a player colony the player is the sovereign; the leader seat is the Regent (spec default "the player rules").
- AI towns get no councillor citizens in Phase 1: nobody appoints there. An AI nation's council is the named
  ministers in `GovState.council`; real AI councillors are a Phase 3 question (D-G4).
- Removing the mod: unknown module data is skipped and a citizen with an unknown job loads jobless
  ([ground-truth.md](ground-truth.md) questions 1 and 2).

## 7. Government tab

A second bookmark on the Town Hall (below Nations) opens `WindowGovernment`, which reuses the Nations page's row
list. The server builds every page (`GovernmentService.view`) and only for players who may manage the colony.

Pages: overview (government, model and period, climate, traits, the five stats), council (seat, office name,
holder, skills, E, appoint or dismiss), appoint (jobless adults with their E for the seat), traits (benefit and
drawback text), institutions (name and what it does; the source of each is in the appendix), historical basis
(model, period, the appendix section, and a note that departures from history are labeled there),
choose and confirm (player colonies before a government is chosen). Foreign nations' government, traits and leader
traits appear on the Nations page once the player has dealt with them.

All text is in `en_us.json` under `colonynations.gov.*`, `colonynations.government.*`, `colonynations.office.*`,
`colonynations.institution.*`, `colonynations.gov_trait.*`, `colonynations.leader_trait.*`,
`colonynations.climate.*` (generated from `tools/textgen/government.py`).

## 8. Save data and migration

`Nation.gov` (`GovState`): climate, seed, since-day, the two government traits, the two leader traits, stability,
legitimacy, authority, influence, war support, council names, and whether a player has chosen.

Save schema goes from 1 to 2 (`persist/WorldStateJson.migrate1to2`):

| Old government | New government |
|---|---|
| `council` | `polis` |
| `monarchy` | `monarchy` |
| `merchant_republic` | `merchant_republic` |
| `theocracy` | `ecclesiastical_principality` |
| `tribal_chiefdom` | `clan_chiefdom` |

An AI nation whose name uses the Kingdom form becomes a Monarchy and one using the Jarldom form a Jarldom, so the
two fixed pairings also hold for old saves. Names do not change. The new `gov` state is created at run time
(`GovernmentService.ensureAll`, every 200 ticks) from a seed derived from the nation, so it is the same on every
load. Polis keeps the old Council's decision numbers (5 days, threshold 8.0, succession chance 0.004), so migrated
nations behave as before. Test: `WorldStateJsonTest.schema1GovernmentsMigrateToGovernmentV2`.

A schema 1 save opened with this version is rewritten as schema 2 on the next save. Going back to an older build of
the mod afterwards is not supported: the older build loads a newer schema "as far as understood" with a warning
(`persist/WorldStateJson`), and it does not know the eight new government ids. The backup taken before each install
is the way back (risk R-G7).

The founding random stream is unchanged: the old government roll is replaced by one seed draw, so worlds generate
the same nations in the same places as before (all earlier simulation and soak tests still pass unchanged).

## 9. Config (server, section `government`)

| Key | Default | Effect |
|---|---|---|
| `enabled` | true | whole Government module; off removes the Government bookmark, and no government can be adopted and no seat staffed |
| `councilJobs` | true | council seats can be staffed |
| `councilAutoFill` | false | MineColonies may hire jobless citizens into open seats by itself |
| `playerAnyGovernment` | false | the player may choose any of the 13 governments |

With `enabled` false the seat modules are still present on the Town Hall (the module list must be the same on
client and server and is fixed at startup), but nobody can be appointed. AI nations keep a government and its state
either way, because Colony Nations' diplomacy reads its decision numbers from the government.

## 10. Tests

- Unit (pure Java, run locally and in CI): `GovernmentSelectorTest`, `TraitRollerTest`, `CouncilTest`,
  `GovernmentContentTest` (13 governments, 16 and 12 traits, every institution cites a source listed in its
  government's Historical Basis section, jizya only on the Sultanate, captive labour only on Jarldom, Polis and
  Pharaonic Throne, Kingdom form only on Monarchy), and the migration test.
- Data validation in CI: `tools/validate_data.py` repeats the content rules on the JSON files and the appendix.
- GameTests (CI only): `GovernmentGameTests.councilJobsAndContentAreRegistered` (jobs in the registry, six modules
  on the Town Hall, content loaded) and `governmentAndCouncilInARealTown` (found a town, adopt a government,
  appoint a citizen to a seat, the citizen holds the job, the Town Hall still has no resolvers).

The spec's remaining GameTests (succession, war, block damage, 200-day soak) belong to their phases.
