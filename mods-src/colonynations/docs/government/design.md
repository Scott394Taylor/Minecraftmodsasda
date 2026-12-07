# Government (Factions module 01): design, Phases 0 to 3

Spec: `01_Government_System_Subagent_Prompt_v2.md` (shared rules: `00_Shared_Project_Rules.md`). History:
[historical-basis.md](historical-basis.md). Code facts: [ground-truth.md](ground-truth.md). Open points:
[risks-and-questions.md](risks-and-questions.md). Plan: [roadmap.md](roadmap.md).

Every number below is in a data file or a named constant, and each worked example is a unit test (named in
brackets). Phase 1: the pure-Java tests (140 then, 23 of them new) passed locally and in CI, and both government
GameTests passed on PR 21 (runs 47632274642 and 47632859269). Phase 2 (sections 11 to 15) adds 30 pure tests
(234 in all pass locally) and one GameTest; its CI run is recorded in the PR. Phase 3 part 1 (section 16) adds 16
(250 pass locally); part 2 (section 17) adds 7 (257). The Government tab has not been
opened by a person yet: CI has no client, so the window layout and the bookmark spacing are unchecked until it is
played.

## 1. Where it lives

The spec's "Factions core" is Colony Nations (`mods-src/colonynations`). Government v2 is a set of packages inside
that mod, not a separate mod, because it replaces Colony Nations' five governments and shares its save file, its
Town Hall page and its simulation. It has its own switch: config `government.enabled` (Rule 8).

| Package | Contents | Needs Minecraft |
|---|---|---|
| `data` | `GovernmentDef`, `GovTraitDef`, `LeaderTraitDef`, `ClimateDef`, `PolicyDef` (Phase 2), loaded by `Content` | no |
| `government` | `Climates`, `GovernmentSelector`, `TraitRoller`, `Governments`, `GovState`, `Council`; Phase 2: `Policies`, `GovStats`, `Successions`, `Delegation`, `GovernmentDay` (pure rules); Phase 6: `Reforms` | no |
| `council` | six job entries, `CouncilSeatModule`, `JobCouncillor`, `EntityAICouncillor` | yes |
| `core/GovernmentService` | server logic: state upkeep, player choice, appointments, the Government page | yes |
| `ui` | `WindowGovernment`, the Government bookmark in `TownHallTabs` | client |
| `api/event` | `GovernmentChangedEvent`, `LeaderChangedEvent`; Phase 6: `StabilityThresholdEvent` | yes |
| `persist` | save schema 2 and its migration | no |

No Mixins. The spec's `policy` and `succession` packages are classes in `government` (Phase 2); `ai`, `war` and
`integration` arrive with their phases ([roadmap.md](roadmap.md)). The admin command is in `command`.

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

Phase 3 part 1 (built, section 16): each open ministry of an AI faction reports a need from the simulation state,
the leader picks the best plan with government weights (through goals), leader traits and seat effectiveness E,
and the chosen course changes the simulated towns, the stats and diplomacy through existing Colony Nations code.
Still planned: carrying out the course with Colony Freight for logistics and MineColonies' raid manager for raids
([ground-truth.md](ground-truth.md) question 3) arrives with the war phases.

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

Stability, Legitimacy and Authority did not change over time in Phase 1. From Phase 2 they drift towards a target
(section 12).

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
Government tab; from Phase 3 it scales ministry results (section 16).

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
choose and confirm (player colonies before a government is chosen). Phase 2 adds: on the overview, Popular Support
with the Stability target, the Holy Lordship's mode and the last succession; a Policies page (section 11) with the
advisor feed (section 14); a Delegation page (section 14). Foreign nations' government, traits and leader traits
appear on the Nations page once the player has dealt with them; with detail they now also show the heir and the
policies in force.

All text is in `en_us.json` under `colonynations.gov.*`, `colonynations.government.*`, `colonynations.office.*`,
`colonynations.institution.*`, `colonynations.gov_trait.*`, `colonynations.leader_trait.*`,
`colonynations.climate.*` (generated from `tools/textgen/government.py`).

## 8. Save data and migration

`Nation.gov` (`GovState`): climate, seed, since-day, the two government traits, the two leader traits, stability,
legitimacy, authority, influence, war support, council names, and whether a player has chosen. Phase 2 adds
`policies`, `rejectedUntil`, `heir`, `heirSince`, `mode`, `electedDay`, `lastSuccession`, `support`, and for
player factions `delegation`, `reserve` and `advice`. All are additive fields with defaults (an older schema 2 save
loads with no policies, no heir and Advisory ministries), so the save schema stays at 2 and no migration is
needed; `GovState.repair` fills missing collections. Phase 5 part 2 adds `JointProject.heldBy`,
`War.occupiedByDefender` and `Settlement.hostileTo`, also additive (an older save loads with nobody holding anything).
Phase 6 adds `lowDays`, `reformStage`, `reformTo`, `reformEnds`, `reformByPlayer`, `reformPaid`, `reformCooldown` and
`disorderUntil` to `GovState`, additive too (an older save loads with no unrest and nothing under way;
`ReformsTest.reformStateSurvivesASave`).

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
| `policies` | true | Phase 2: policies, the AI's policy reviews, delegation and the Policies and Delegation pages; off, policies in force have no effect (they work again when switched back on) |
| `statChange` | true | Phase 2: the daily drift of the stats and Influence income (section 12) |
| `electionDays` | 120 (10 to 3650) | Phase 2: days between the Polis's elections of generals (section 13) |
| `ministries` | true | Phase 3: seat effectiveness E and the AI council's course change outcomes (section 16); off, they have no effect (kept in the save) |
| `war.enabled` | true | Phase 4: AI factions declare war on each other and wars are fought (section 18); off, no new war is declared and running wars go on until peace (talks or `maxWarDays`) |
| `war.truceDays` | 60 (0 to 3650) | Phase 4: days after a peace or an accepted ultimatum in which neither side may declare on the other |
| `war.declareThreshold` | 8 (0 to 1000) | Phase 4: declaration value D an AI faction needs before it declares (section 18.4) |
| `war.maxWarDays` | 120 (10 to 3650) | Phase 4: a war still running after this many days ends in a white peace |
| `war.maxActiveWars` | 4 (0 to 100) | Phase 4: wars running at once in the world (0: none) |
| `war.warDistance` | 4000 (100 to 100000) | Phase 4: blocks between capitals beyond which a rival is out of reach |
| `war.battleIntervalDays` | 5 (2 to 60) | Phase 4: days between engagements of a war; peace talks fall halfway between |
| `war.addonModIds` | empty | Phase 4: further mod ids that count as a war addon (R-G6), besides War 'N Taxes |
| `war.againstPlayers` | **false** | Phase 5: wars may involve a player's faction (section 19). Off by default because spec 01 allows AI-versus-player war "only when enabled"; turning it off ends such wars in a white peace and drops waiting ultimatums |
| `war.playerVsPlayer` | false | Phase 5: two players' factions may fight each other (needs `againstPlayers`); ignored while a war addon is loaded |
| `war.raidsMayBreakBlocks` | false | Phase 5: run war raids through MineColonies even while its raiders may break blocks or doors (19.3) |
| `war.interdictRadius` | 600 (0 to 10000) | Phase 5: how close (blocks) a caravan's road must pass to an enemy settlement to be at risk (19.4) |
| `war.ultimatumDays` | 3 (1 to 30) | Phase 5: days a player's faction has to answer an AI's ultimatum (19.2) |
| `war.captureRadius` | 16 (4 to 64) | Phase 5 part 2: blocks around an AI town's Town Hall a player must hold to take it (20.3) |
| `war.captureSeconds` | 300 (10 to 3600) | Phase 5 part 2: seconds the Town Hall area must be held with no guard in it (20.3) |
| `war.hostileGuards` | true | Phase 5 part 2: while at war, the player faction's members get MineColonies' Hostile rank in the AI's real towns, so their guards attack them (20.3) |
| `reforms` | true | Phase 6: unrest, AI reforms, the player's Reform page and risings (section 21); off, nothing is counted and a reform or rising under way waits |
| `revolutions` | true | Phase 6: an AI faction in unrest with Legitimacy below 40 may rise (21.4); off, no new rising. Player factions are never overthrown (D-G19) |
| `reformCost` | 40 (0 to 100) | Phase 6: Influence a player's reform costs (21.6) |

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
  appoint a citizen to a seat, the citizen holds the job, the Town Hall still has no resolvers; Phase 2: the
  Policies and Delegation pages build, a decree costs 20 Influence, a policy cannot be adopted twice, repeal works,
  delegation cycles).
- Phase 2 unit tests: `PoliciesTest` (10), `GovStatsTest` (5), `SuccessionsTest` (8), `DelegationTest` (7); the
  Phase 5 faction soak (`FactionSoakTest`) now runs the government day too (section 15).
- Phase 3 unit tests: `MinistriesTest` (16): E range and determinism, closed and vacant seats, Wise, player seats,
  each ministry's need, leader weights, the score, arbitration ties, the council's log, the 10-day rhythm, the effect
  table, proposals and building speed through `WorldSim`. The soak reports council courses, the E range and capital
  Town Hall levels (section 16.3).
- Phase 3 part 2: `LeaderLinesTest` (7): 30 lines per government over every context and band with lang keys, trait
  variants, institution lines cite their own basis, the spec's four examples, Content drops a wrong basis, bands,
  the pick and its trait share. GameTest `FactionPanelGameTests.factionPanelShowsOnlyMetFactions` step 4b: the
  audience shows the ruler and a Polis greeting, a proposal sends an envoy, a second is refused while the first is on
  the road, a forged action is refused.
- Phase 2 GameTest: `GovernmentGameTests.successionGivesAValidLeaderForEveryGovernment` (batch
  `colonynations_government_succession`): for each of the 13 types a stand-in AI faction names an heir if its rule
  has one and is given a new ruler through the server's own path (`AiService.forceSuccession`, as
  `/colonynations leader`); the ruler has a name, the outcome is in the table, stats stay in 0 to 100 and an
  orderly heir-based succession crowns the heir. Spec exit criterion of Phase 2.

- Phase 4 unit tests: `WarsTest` (11): strength and the declaration value with the worked examples of 18.3 and 18.4,
  truces, the honour rules, a declaration breaks treaties and gives the victim a casus belli, players stay out,
  grievances from incidents and broken treaties, siege or battle (18.5), peace terms and acceptance (18.6), white
  peace only for a side that wants out, the ultimatum, and save and load. The soak reports wars (18.8).
- Phase 4 GameTest: `WarGameTests.warDeclarationRespectsTrucesAndHonour` (batch `colonynations_war`), the spec's
  exit criterion, on the live save with the server config's rules: an honor-bound faction may not declare without a
  casus belli, nor while a treaty binds it; with the treaty withdrawn and a casus belli it may; a white peace sets a
  truce that refuses a new declaration from either side until it ends; a faction without the trait declares through
  a trade agreement on the server's own path (`WarService.declare`: event bus, news), which breaks the treaty and
  gives the victim a `broken_treaty` casus belli; a player faction is refused; a hostility hook that says no cancels;
  the war and the truce survive a save round trip.

- Phase 5 unit tests: `PlayerWarsTest` (11): ultimatum first and meeting it, a refused or ignored ultimatum means war,
  the switches end wars, abstract raids never hurt the colony (19.3 worked example), MineColonies raids score when they
  end (and the limits), caravan interdiction (19.4), peace offers wait for the player, AI answers to proposals,
  two players negotiate themselves, the War Room's declarations, save and load. `WarsTest.playerWarsFollowTheSwitches`.
- Phase 5 GameTest: `PlayerWarGameTests.aiWarOnAPlayerColony` (batch `colonynations_playerwar`), spec deliverable 9
  "No player block damage with default config": a real colony, default config refuses; with `againstPlayers` on an
  ultimatum comes first, the War Room answers it (a stranger cannot), the raid under MineColonies' default config
  changes no block and no citizen, a forged acceptance is refused, a white peace from the War Room ends the war, a
  declaration from the War Room starts one and switching off ends it.

- Phase 5 part 2 unit tests: `SiegesTest` (9): benefits of a contested project serve only its holder and come back at
  peace, the side ahead besieges between raids (20.2 worked example), a failed siege and a holder's local defence, a
  player ahead besieges too, holding scores daily, the capture clock, taking towns on the defender's and the
  attacker's list (with liberation and peace), save and load.
- Phase 5 part 2 GameTest: `SiegeGameTests.siegesAndCaptures` (batch `colonynations_siege`): a player's real colony
  and an AI faction with a real town (FakePlayer-owned colony) share a monument; the war pauses its prestige, gives the
  player the Hostile rank in the AI town, the second engagement besieges the monument, standing in the Town Hall area
  starts a capture (shown in the War Room), leaving ends it, holding it takes the town (+15), and a white peace gives
  everything back and removes the rank.

- Phase 6 unit tests: `ReformsTest` (12): unrest counts 20 days below 35 and is reported once, the crisis chance
  (21.2 worked examples), an AI reform from crisis to new government (21.3), the council rejects a reform as often as a
  policy (4,000 debates), the player's reform project with cost, abandon and cooldown, a player is never overthrown, a
  rising fades or becomes a revolution (21.4), a Nordic Spruce Jarldom can only have a coup, Kingdom stays Monarchy
  through 180 revolutions, the same-government opinion moves with a reform, save and load, every text exists. The
  faction soak reports unrest, reforms and risings.
- Phase 6 GameTest steps in `GovernmentGameTests.governmentAndCouncilInARealTown`: the Reform page builds, a reform
  costs `reformCost`, abandoning it gives half back, a start during the cooldown is refused, a decreed reform runs its
  debate and transition through the server's news path and changes the government; the AI town's faction then rises
  through the admin command's path (`GovernmentService.forceRevolution`) and gets a new ruler, the revolution's stats
  and disorder, with the Kingdom and Nordic Spruce pairings intact.

The spec's 200-day soak belongs to Phase 6 part 2.

## 11. Policies (Phase 2)

Spec 01 section 2.1: policies and decrees with slots, costs and approval. 23 policies (`policies/*.json`, generated
from `tools/textgen/policies.py`): 10 shared ones, which are game mechanics and make no historical claim, and one
unique policy per government, which is a historical claim and cites its source in the Historical Basis (the
validator fails a unique policy whose `basis` does not name a source listed in that government's section).

| Unique policy | Government | Source |
|---|---|---|
| Royal Decrees | Monarchy | basis-monarchy S2 |
| Raiding and Trading Season | Jarldom | basis-jarldom S8, S7 |
| Alternate Attendance | Shogunate | basis-shogunate S1 |
| Inundation Corvée | Pharaonic Throne | basis-pharaonic_throne S3, S4 |
| Labour Tribute | Sapa Empire | basis-sapa_empire S1 |
| Liturgies | Polis | basis-polis S4 |
| State Convoys | Merchant Republic | basis-merchant_republic S5 |
| Fosterage | Clan Chiefdom | basis-clan_chiefdom S4 |
| Monument Records | Holy Lordship | basis-holy_lordship S5 |
| Tithes | Ecclesiastical Principality | basis-ecclesiastical_principality S3 |
| Mining Freedom | Mining Free Town | basis-mining_free_town S5 (S3 until Phase 7 part 3b, R-G3) |
| Recruitment | Military Order State | basis-military_order_state S1 |
| Janissary Corps | Sultanate | basis-sultanate S4 |

The effect sizes of every policy (unique ones included) are game balance, not historical claims. Jizya and
devshirme stay with Phase 7 (spec section 1.5) and are not policies here.

```
slots          = 1, 1, 2, 2, 3, 4 for Town Hall level 0..5        (an AI faction counts its capital's tier: hamlet 1 .. city 4)
cost           = 20 Influence (every policy)
decree         : Authority >= 60, the leader adopts at once
council vote   : p = clamp(0.5 + (Legitimacy - 50) / 100 + (Stability - 50) / 200, 0.2, 0.95)
rejected       : half the cost comes back; the same policy cannot be put again for 10 days
groups         : tax (light/heavy), trade (open markets/protectionism), borders (open/closed): one per group;
                 a policy of the same group replaces the old one and needs no free slot
repeal         : free
effects        : stability, legitimacy, authority, warSupport shift the stat's target (section 12);
                 influence is points a day; morale, production, build, consumption act on simulated (AI) towns
```

Worked examples [PoliciesTest]: Stability 40, Legitimacy 60, Authority 50: `0.5 + 0.10 − 0.05 = 0.55`, and 4,000
votes pass 55% ± 3%. Legitimacy 0, Stability 0: `0.5 − 0.5 − 0.25 = −0.25`, clamped to 0.2. A decree with 30
Influence leaves 10. A rejected vote with 30 Influence leaves `30 − 20 + 10 = 20`, and the policy is heard again on
the tenth day. With one slot, Light Taxes then Heavy Taxes leaves only Heavy Taxes.

A player's policies apply to the government's stats and Influence only. MineColonies colonies have no hook for
morale, output, building speed or food use that this mod can set without Mixins, so those four effects reach the
simulated AI towns only (`sim/WorldSim`, `sim/Economy`); the Policies page says so (R-G12).

**AI policy review**, every 10 days per faction (staggered by faction id):

```
score(p) = 1 + goals[primary] + 0.5 × goals[secondary] + 2 (own unique policy)
           ± 1 when Stability < 40 (sign of the policy's Stability effect) + 2 for rationing during a famine
```

It puts the best affordable policy it lacks to its council; when its slots are full it first repeals its worst
policy, but only if that scores below two thirds of the best one. Worked example [PoliciesTest]: a Monarchy with
primary goal Hegemony and secondary Territorial Expansion scores Heavy Taxes `1 + 1.0 + 0.5 × 0.5 = 2.25` and
Royal Decrees `1 + 0.5 + 2 = 3.5`; with Stability 30 Heavy Taxes drops to 1.25.

## 12. How the stats change (Phase 2)

```
resting(stat)  = section 5 for the current traits and leader (government base + trait effects)
target(stat)   = clamp(0, 100, resting + policy effects + (stat = Stability ? (support − 50) × 0.2 : 0))
each day       : stat += clamp((target − stat) × 0.05, −1, +1)
Influence      : += 0.5 + Legitimacy / 100 + policy influence effects, capped at 100
support        : Popular Support 0..100. AI: population-weighted mean morale of its towns.
                 Player: MineColonies overall happiness (IColony#getOverallHappiness, 1 to 10) × 10, averaged over loaded colonies;
                 since Phase 7 part 3 the mean happiness of the franchise only (adults who are not captives, section 25.6)
```

A shock (a succession, below) moves a stat at once; the drift closes 5% of the gap a day, so half of a shock is
gone after `ln 2 / 0.05 ≈ 13.9` days.

Worked examples [GovStatsTest]: a gap of 10 closes by 0.5 on the first day; a gap of 40 by 1 (the cap). After a
−20 shock, `20 × 0.95^14 = 9.76` is left after 14 days. Legitimacy 60 earns `0.5 + 0.6 = 1.1` Influence a day, 0.8
with Light Taxes (−0.3). The Shogunate of section 5 (resting Stability 78) with support 70 has target
`78 + (70 − 50) × 0.2 = 82`; with Alternate Attendance (+8) 90, so from 78 it rises `(90 − 78) × 0.05 = 0.6` on
the first day.

All rates and caps are game balance (labeled), not historical claims. Config `government.statChange` switches the
drift and Influence income off.

## 13. Succession (Phase 2)

Who rules next follows each government's succession rule, which is in its data and sourced in the Historical
Basis (R-G2 resolved: Monarchy S9 to S11, Shogunate S7, Pharaonic Throne S7 and S8; see that file for the labels).
How much a succession shakes the stats is game balance.

| Rule | Governments | Heir | Contested | Contested S / L | Orderly S / L | No heir S / L | Orderly outcome |
|---|---|---|---|---|---|---|---|
| hereditary | Monarchy, Pharaonic Throne, Sapa Empire | yes | 10% | −10 / −10 | −2 / 0 | −15 / −15 | the heir took the throne |
| hereditary_ceremonial | Shogunate | yes | 5% | −10 / −10 | −2 / +5 | −15 / −10 | the heir succeeded, confirmed by the throne |
| thing_confirmed | Jarldom | no | 30% | −8 / −5 | 0 / +5 | | the Thing confirmed the successor |
| elected_yearly | Polis | no | | | 0 / +5 | | elected |
| elected_life | Merchant Republic | no | | | −3 / +5 | | elected |
| tanistry | Clan Chiefdom | yes | 30% | −10 / −5 | −2 / 0 | −15 / −10 | the heir took the throne |
| dual_mode, Divine Kingship | Holy Lordship | yes | 15% | −10 / −10 | −2 / 0 | −15 / −15 | the heir took the throne |
| dual_mode, Council Rule | Holy Lordship | no | | | 0 / −3 | | chosen by the council |
| chapter_election | Ecclesiastical Principality, Military Order State | no | | | 0 / +5 | | elected |
| council_election | Mining Free Town | no | | | 0 / +3 | | elected |
| open_dynastic | Sultanate | no | always | −10 / 0 | | | the princes contested the throne |

- An heir-based ruler names an heir 10 days into the reign. A contested succession puts the heir on the throne
  half the time, a rival the other half. With no heir named, the succession is a crisis.
- A Holy Lordship whose Stability is below 25 when its ruler dies turns from Divine Kingship to Council Rule (the
  overview shows the mode).
- The Sultanate's open succession is always contested among princes. It is resolved without any killing: rival
  princes are set aside (spec 01: a killing is never an NPC action).
- The Polis elects its generals every `government.electionDays` days (120 by default, a game compression of the
  yearly election). The leading general is elected again with chance
  `clamp(0.25 + support / 200 + (Legitimacy − 50) / 200, 0.1, 0.9)` (Legitimacy +3); otherwise a new general is
  elected (a succession).
- How often a ruler dies stays the government's `successionChance` per decision interval, as before Phase 2.

Worked examples [SuccessionsTest]: a Monarchy with no heir gives the crisis outcome with −15 / −15; with an heir,
20,000 successions are contested 10% ± 1% of the time and the heir wins half the contests. Support 60 and
Legitimacy 50 give a re-election chance of `0.25 + 0.3 + 0 = 0.55`. A Holy Lordship at Stability 20 switches to
Council Rule and names no heir afterwards. Every one of the 13 types gives a named ruler and a known outcome over
20 seeds each.

Player factions have no succession: the player is the sovereign (spec section 4).

## 14. Player delegation (Phase 2)

Spec 01 section 4: the player is the sovereign; each ministry acts according to a delegation level; a Regent runs
Delegated ministries while the player is offline. In Phase 2 policies are the only government action, so delegation
covers policies; the same levels will govern diplomacy, trade and war as those ministries start acting (Phases 3
to 5).

Each shared policy belongs to a ministry by subject (a game-design assignment, not a historical claim): Steward
(taxes, rationing, trade), Envoy (borders), Marshal (conscription), Works (public works), Spiritual (festivals). A
government's unique policy belongs to the sovereign and is never delegated. Every 10 days each staffed, open
ministry picks a candidate:

```
candidate : a policy of the ministry, not in force, that raises a stat below 40 and lowers none
score     = Σ over stats below 40 of effect(stat) × (40 − stat)
Advisory  : proposes it in the advisor feed (Adopt button); the player decides. Not repeated within 30 days.
Delegated : puts it to the council (same cost and vote as the player) if Influence − cost ≥ reserve, while the
            owner is online or a citizen holds the leader's seat (the Regent); otherwise proposes
Autonomous: puts it to the council whenever it can pay
```

Ministries never repeal. A vacant or closed seat does nothing. The reserve steps through 0, 20, 40 (default), 60,
80. The advisor feed keeps the last 8 entries; the Policies page shows the newest 5.

Worked examples [DelegationTest]: Stability 30: the Steward scores Light Taxes `4 × (40 − 30) = 40` and
Protectionism `3 × 10 = 30`, and excludes Heavy Taxes and Open Markets (they lower Stability). With 70 Influence and
reserve 40 a Delegated Steward decrees Light Taxes (`70 − 20 = 50 ≥ 40`); with 50 it only proposes
(`30 < 40`); offline with no Regent it proposes; with a Regent it acts.

Smarter Citizens' autonomy model (spec section 4) is not used: Colony Minds' autonomy levels apply to citizens'
work, not to government decisions, so the three levels above are this module's own (D-G10).

## 15. Phase 2 soak

`FactionSoakTest` (10 AI factions, 100 days, seeds 1 to 3) now runs the government day after the AI's leader
changes. Results (local run): 58 policies adopted and 15 rejected by councils; 15 different policies held at day
100; 3 successions (2 elections, 1 confirmed heir; successions are rare at the governments' chances); mean
Stability 71.8, Legitimacy 60.9, Authority 60.5, War Support 58.2, Influence 67.5; Stability ranged from 54.6 to
99.0 across factions. Mean day 2.41 ms, worst of days 2 to 100 12.64 ms (day 1 31.88 ms with class loading).
Earlier faction results barely moved (expansion 24 against seclusion 4 settlements, unchanged; complementary
treaties 0.85 per 100 pair-days against 0.88 before, because policies change towns' morale and output).

Influence accumulates faster than the AI spends it and one faction reached Stability 99: both are left for the
Phase 6 balance pass (R-G13). The test asserts at least 30 adoptions, at least 5 different policies, and mean
Stability and Legitimacy between 20 and 90.

## 16. Ministries drive the simulation (Phase 3, part 1)

Spec 01 sections 3.1 and 3.2: each council seat owns a planning domain, the leader arbitrates between them, every
candidate is scored as (benefit to needs) × (government trait weights) × (leader trait weights) − (cost and risk),
and decisions are logged with a readable reason that a player with diplomatic insight can see. Phase 3 is built in
two parts: this part (ministries, seat effectiveness, the AI council and its log) and part 2 (leader portraits, the
conversation window and 30 leader lines per government type). Code: `government/Ministries` (pure), called from
`GovernmentDay`, `GovStats`, `WorldSim` and `AiDiplomacy`. Config `government.ministries` (default true) switches
all of it off; E and the council's course are kept in the save either way.

### 16.1 Seat effectiveness E changes outcomes

E is section 6's `0.5 + (2p + s) / 297`. It is now stored per ministry in the faction's state each day:

- **AI minister:** the two skills are rolled from the government seed, the ministry and the minister's name, each
  from 15 to 75 (constants `SKILL_MIN`, `SKILL_MAX`), so the same minister always has the same E, from
  `0.5 + 45/297 = 0.65` to `0.5 + 225/297 = 1.26`. A Wise leader adds its `seatBonus` 0.1 to every seat (R-G5: the
  first leader-trait effect beyond stats). E is clamped to 0.5 to 1.5.
- **Player:** the citizen on the seat (section 6); an open seat left vacant counts 0.5.
- **A seat the Town Hall has not opened** counts 1, so it has no effect either way.

Worked example [MinistriesTest]: primary 60, secondary 40 gives `0.5 + 160/297 = 1.0387`; with a Wise leader
1.1387. Player at Town Hall 3 with a Treasury councillor of E 1.2 and no envoy: Steward 1.2, Envoy 0.5 (open,
vacant), Marshal 1.0 (opens at level 4).

Always-on effects (game balance, named in `Ministries.effect`):

| Ministry | Effect of E | Reaches |
|---|---|---|
| Steward | production + 0.10 (E − 1) | simulated towns |
| Works | building speed + 0.20 (E − 1) | simulated towns |
| Spiritual | morale + 4 (E − 1); Legitimacy target + 4 (E − 1) | simulated towns; every faction |
| Marshal | War Support target + 6 (E − 1) | every faction |
| Envoy | Influence + 0.3 (E − 1) a day; AI proposal chance × (0.5 + 0.5 E) | every faction; AI factions |

Worked example [MinistriesTest]: E Steward 1.2, Works 0.8, Spiritual 1.25, Marshal 1.1, Envoy 0.9 gives production
+2%, building −4%, morale +1, Legitimacy target +1, War Support target +0.6, Influence −0.03 a day. The player's
example above: Envoy 0.5 costs `0.3 × (0.5 − 1) = −0.15` Influence a day, which the Council page shows. As with
policies (R-G12), production, building and morale reach only towns Colony Nations simulates; a player faction
feels E through Legitimacy, War Support and Influence.

### 16.2 The AI council

Every 10 days (staggered by faction id, 5 days apart from the policy review) an AI faction's council meets. Each
open ministry reports a need from 0 to 1 and a reason:

| Ministry | Need | Reason |
|---|---|---|
| Steward | share of its towns in famine, if that is at least the mean food need; else the mean food need (`Settlement.need(FOOD)`) | famine / food |
| Works | share of its towns whose population has reached their housing | housing |
| Marshal | max over factions at Unfriendly or Hostile of `clamp(their strength / ours − 0.5, 0, 1)` | threat |
| Envoy | share of the factions it has relations with that have no treaty with it | treaties |
| Spiritual | the larger of `clamp((60 − mean morale) / 40)` and `clamp((50 − Legitimacy) / 50)` | morale / legitimacy |

The leader scores each plan and picks the best:

```
score = need × government weight × leader weight × E − cost        (0 when need < 0.1: nothing pressing)
government weight : Steward sqrt(food × production need weights)   Works sqrt(housing × prestige)
                    Marshal sqrt(defense need × raid action)       Envoy propose_trade action
                    Spiritual sqrt(faith × prestige treaty factors)
leader weight     : product of the leader traits' "ministries" entries (data, game design)
cost              : focus cost (Steward 0, Envoy 0.1, Works 0.3, Marshal 0.3, Spiritual 0.4) × the Steward's need
```

The government weight comes only through the faction's goals (section 13 of the Factions design), whose weights
other than 1 each cite the Historical Basis; Phase 3 makes no new historical claim. The leader-trait weights are game
design (leader traits are personal and fictional, spec section 1.4): Brave Marshal 1.3; Greedy Steward 1.3, Spiritual
0.8; Cruel Marshal 1.2, Spiritual 0.8; Charismatic Envoy 1.2, Spiritual 1.2; Paranoid Marshal 1.3, Envoy 0.7; Honorable
Envoy 1.2; Cunning Envoy 1.3; Pious Spiritual 1.4; Ambitious Works 1.3, Marshal 1.1; Cautious Steward 1.2, Marshal 0.8;
Generous Spiritual 1.2, Steward 0.9. Ties go to the plan the leader's traits favour more, then to the ministries'
order (Steward, Envoy, Marshal, Works, Spiritual), which is the spec's "ties break by leader personality".

Worked example [MinistriesTest]: two towns, each with food need 0.4 and morale 20, Legitimacy 80, no goals, no leader
traits. Steward: need 0.4, cost 0, score `0.4 × E_steward`. Spiritual: morale need `(60 − 20) / 40 = 1`, cost
`0.4 × 0.4 = 0.16`, score `E_spiritual − 0.16`. Envoy and Marshal: no other faction, need 0. With both E at 1 the
council chooses Spiritual (0.84 against 0.40).

The chosen ministry is the council's course until the next council. Its effects, times that ministry's E:

| Course | Effect |
|---|---|
| Steward | production + 0.10, food use − 0.05 |
| Works | building speed + 0.25 |
| Marshal | War Support target + 8, town defense + 0.5 a day |
| Envoy | Influence + 0.3 a day, proposal chance × (1 + E) |
| Spiritual | morale + 6, Legitimacy target + 4; food use + 0.05 (feasts; not scaled by E) |

Worked example [MinistriesTest]: one simulated day of building with a Works course. Overseer E 1.25:
`0.20 × 0.25 + 0.25 × 1.25 = +36.25%`; E 0.75: `−0.05 + 0.1875 = +13.75%`; the better overseer gathers
`1.3625 / 1.1375 = 1.198` times the build points. Envoy E 1.2: proposal chance × 1.1, under an Envoy course × 2.42.

A change of course (ministry or reason) is written to the faction history as "The council set its course: <office>,
because <reason>", for example "The council set its course: Steward, because food stores are short". The office is the
government's own title (section 6; titles still `UNVERIFIED` in R-G1 are descriptive labels). A pause with nothing
pressing is not recorded, and returning to the course last recorded is not recorded again. The Faction panel shows
these lines only to a viewer who has dealt with the faction (insight Dealt or more) or belongs to it; the overview
shows the current course on the same condition. A player faction has no council course: the player is the sovereign
(D-G1) and delegation (section 14) is how the ministries act for them (D-G12).

Admin: `/colonynations government <faction>` adds a line with each ministry's E and the course, its reason, its need
and the day it was set.

### 16.3 Soak and tick cost

`FactionSoakTest` (10 AI factions, 100 days, seeds 1 to 3), local run: councils changed course 14 times (Steward for
food 11, Envoy for treaties 3); E ranged from 0.73 to 1.18; at day 100, 27 of 30 capitals had Town Hall 2 (Steward
only) and 3 had Town Hall 3 (Steward and Envoy), so Works, Marshal and Spiritual never opened in the soak (R-G15).
Mean day 1.84 to 2.08 ms over two local runs, worst of days 2 to 100 11.5 to 16.6 ms (Phase 2: 2.41 and 12.64 ms), well
under one 50 ms tick. Other results: expansion 24 against seclusion 4 settlements (unchanged), complementary treaties
0.81 per 100 pair-days (0.85 in Phase 2), conflicting 0.17; 58 policies adopted and 15 rejected (unchanged); mean
Influence 68.7 (67.5). The test asserts at least two different ministries chose a course and that ministers differ in
E. On the CI runner (PR 33, run 47654879577) the same councils and E range, mean day 2.44 ms and worst of days 2 to
100 17.97 ms.

## 17. Leaders speak in character (Phase 3, part 2)

Spec 01 section 5.3: every diplomatic action happens in conversation with a named leader, in person or through an
envoy; the greeting's tone depends on government, leader traits and relations; the AI answers in character with a
reason; at least 30 lines per government type across relation tiers and contexts, plus trait-flavoured variants;
dialogue reflects each government's real institutions, and titles and office names match the Historical Basis.

### 17.1 The lines

`tools/textgen/leader_lines.py` writes `leader_lines/<government>.json` (30 lines for each of the 13 types, 390 in
all) and `leader_lines/trait_<trait>.json` (a greeting, an acceptance and a refusal for each of the 12 leader traits,
36 in all). Each government has 9 greetings (3 per band: hostile for Hostile and Unfriendly, neutral for Cold, Neutral
and Cordial, warm for Friendly and Allied), 4 acceptances, 5 refusals and 3 each of demand, threaten, war and peace.

Historical accuracy (spec 00 Rule 1): 190 of the 390 government lines name one of that government's institutions
(the institutions in `governments/<id>.json`, each citing its section of the Historical Basis). Such a line lists the institution and the
generator adds that institution's own source (`basis-<gov> S<n>`); `Content` drops a line whose institution or
basis does not match, and the validator and `LeaderLinesTest` fail on it. A line says nothing beyond the institution's
own description, so the lines add no historical claim. The spec's four examples are there and tested: a Polis
refusal "No treaty binds us until the Assembly votes, and it voted no." (Assembly, polis S1); a Jarl "This is a
matter for the next Thing, not for me alone." (the Thing, jarldom S1); a Doge "I must defer to the Great Council,
and the Great Council says no." (merchant_republic S1); a Sapa "Agreed. We will pay in goods from the storehouses,
not in coin." (storehouse network and no internal market, sapa_empire S1). No honorifics are used ("Your Majesty"
and the like are not in the Historical Basis); the speaker is shown with the ruler's title from the government data
("Jarl Ingrid"). Office names that R-G1 still lists as `UNVERIFIED` are avoided in the lines (for example the
Pharaonic "General"). Trait lines are personality (leader traits are fictional, spec section 1.4) and may not name
an institution.

### 17.2 Which line is spoken

`LeaderLines.pick` (pure): the candidates are the government's lines for the context (for a greeting, of the band)
and the trait lines of the leader's traits. With a trait line available, the leader speaks one with probability 0.3
(`TRAIT_CHANCE`, game design), otherwise a government line; each pick is uniform. The roll is seeded by the leader's
seed, the context and a salt (the day, and for an answer the treaty), so the same answer reads the same that day.
Worked example [LeaderLinesTest]: a Jarl with the Paranoid trait answering 3000 acceptances speaks a trait line
900 times on average (binomial standard deviation `sqrt(3000 × 0.3 × 0.7) = 25`); the test accepts 800 to 1000.

### 17.3 Where leaders speak

- **Answers to proposals and renewals** (`DiplomacyService.answerText`), in person or when an envoy returns: the
  leader's acceptance or refusal line in italics, then the plain result with the evaluator's reason, for example
  `Doge Marco: "I must defer to the Great Council, and the Great Council says no." <faction> refused Trade
  Agreement: <reason>`, where the reason is the evaluator's own text (for example "They see little value in it for themselves."). The reason stays the
  mechanical one (spec B2), so the in-character line never hides why.
- **The audience** (Faction panel, Diplomacy tab of a met AI faction): "Audience" header, the ruler's title, name and
  capital ("Jarl Ingrid of Frostholm", spec 5.2), the greeting for the band of the standing between the two factions,
  and, for the Sovereign and Lords of the viewer's faction (the Q-F3 default), a button per proposal or renewal the
  AI would consider (the same list as talking in person, without gifts). A button sends an envoy from the viewer's
  capital with the existing envoy rules (travel time, risk, one envoy at a time); the answer arrives in chat in the
  leader's words. The server checks rank, insight, cooldowns and the action itself; a forged action is refused
  (GameTest). The leader's portrait is the one the Faction panel already shows at the top of the detail view (spec 02
  Phase 2: a MineColonies citizen model whose look comes from the leader's seed, so it changes with the leader).
- Demand, threaten, war and peace lines are in the data and tested for coverage. Since Phase 4 the war lines speak
  when a faction declares, the demand lines when an ultimatum is accepted and the peace lines when a peace is signed
  (section 18.7); the threaten lines wait for the player's ultimatums and the War Room (Phase 5).

The audience is a section of the Faction panel rather than a separate window (D-G13): it reuses the panel's
server-built rows, portrait and packet, which are already tested, and the panel is where a player meets foreign
factions. No new client code was needed.

## 18. War between AI factions (Phase 4)

Spec 01 section 3.4: Rivalry → Grievances (casus belli) → Ultimatum → Declaration → Active War → Peace or Truce;
war goals; the declaration decision "expected value of the war goal × War Support × leader aggression − military
strength gap − war weariness − treaty and honor penalties" with the formula shown; honor-bound governments need a valid
casus belli; AI-vs-AI war resolved abstractly through campaigns, with reports to players who know both factions;
peace through leaders, war score deciding the terms, truces blocking re-declaration. Phase 4 builds all of that for AI
factions. In Phase 4 a faction with a player in it was never at war; Phase 5 (section 19) adds those wars behind the
`againstPlayers` switch (off by default). Captives (section 1.5) are Phase 7.

Code: `war/Wars` (pure: grievances, strength, declaration, campaign, peace), `war/War` and `war/Grievance` (saved in
`WorldState.wars` and `WorldState.grievances`), `core/WarService` (the daily run, news, events, leader lines). Data:
`casus_belli/`, `war_goals/`, `peace_terms/`, generated by `tools/textgen/war.py`. These are game rules, not historical
claims, and every number below is game balance (constants in `Wars`, config `government.war`, section 9).

### 18.1 Grievances and casus belli

A grievance is a casus belli one faction holds against another until a set day. It comes from:

| Casus belli | Lasts | Justification J | Goals it justifies | Source |
|---|---|---|---|---|
| Border dispute | 120 days | 0.6 | tribute, humiliation, border settlement | AI incident `border_skirmish` (the victim holds it) |
| Broken treaty | 180 | 1.0 | tribute, resource concession, humiliation | any broken treaty (`Treaties.breakTreaty`), held by the other party |
| Insult | 60 | 0.3 | humiliation | AI incident `insult` |
| Raid | 90 | 0.7 | tribute, resource concession, humiliation | AI incident `raid_blamed` |
| Claim | 365 | 0.8 | border settlement, capture of the capital | a lost settlement; nothing raises it yet (settlements change hands since Capitals Phase 2 part 1; Outposts Phase 5a raises the claim) |

The incidents are the ones Colony Nations' AI diplomacy already rolls between rivals (`AiDiplomacy.BAD`); a
`trade_quarrel` is not a casus belli. A second grievance of the same kind renews the first. A grievance is spent
when a war fought on it ends or an ultimatum on it is met. Without any casus belli a faction may still declare for
tribute or humiliation, at a price (18.4), and since Capital Settlements Phase 2 part 1 (Scott's decision D-C28) for
the capture of the capital, between AI factions only (see [../capitals/design.md](../capitals/design.md) section 15.3).

### 18.2 War goals and peace terms

| War goal | Value V | Score needed | Peace term | In Phase 4 |
|---|---|---|---|---|
| Tribute | 40 | 25 | Tribute: a fifth of each treasury entry moves to the winner | yes |
| Resource concession | 35 | 20 | Reparations: a fifth of the loser capital's stock moves to the winner's capital | yes |
| Humiliation | 30 | 15 | Humiliation: loser Legitimacy −10 and Influence −20, winner Legitimacy +5 | yes |
| Border settlement | 50 | 40 | Cession of a settlement | no: Territory (03) and Outposts (05) |
| Capture of the capital | 80 | 60 | Cession of a settlement | no; since Capital Settlements Phase 2 part 1 (0.50.0), see [../capitals/design.md](../capitals/design.md) section 15.3 |
| Vassalization | 90 | 75 | Vassal treaty | no; since Balance of Power Phase 3c (0.35.0), see [../power/design.md](../power/design.md) section 14.4 |
| Release of a vassal | 40 | 30 | Release of the vassal | no; since Balance of Power Phase 3c (0.35.0), section 14.4 there |

Terms also carry an acceptance cost: white peace 0, humiliation 15, tribute 20, reparations 25. Prisoner exchange
and ransom are in the data as unavailable terms for Phase 7. An unavailable goal is never chosen and an unavailable
term does nothing; the data says which module brings each, and the validator checks that an available goal has an
available term.

### 18.3 Strength

```
power(settlement) = Strength.of(settlement) + max(0, defence)
                    Strength.of = round(population × (0.5 + 0.5 × mean building level))   (the Nations strength rating)
factor(faction)   = (0.5 + Stability / 200) × E(Marshal) × max(0.1, 1 + Σ guardStrength of its government traits)
strength(faction) = Σ power over its settlements that no enemy occupies × factor
side(faction)     = strength + 0.5 × the strength of each ally
P                 = side(attacker) / (side(attacker) + side(defender))
```

Allies are AI factions with a running alliance with the faction (or a defensive pact, when it defends) and no such
treaty with the enemy. The spec's inputs map as follows: guards and their training through population and building
level (abstract towns have no individual guards); defences through the settlement's defence, which the Marshal's
course raises (section 16.2); morale through Stability; the Marshal's skill through E; allies at half strength;
climate in sieges (18.5). Terrain is not modelled: abstract settlements carry no terrain data (a simplification).
Today only Enlightened has a guardStrength (−0.1).

Worked example [WarsTest]: two Monarchies with Stability 50, no traits, E 1; each hamlet has population 3, defence
1 and six level-1 buildings, so power `3 + 1 = 4` and factor `(0.5 + 0.25) × 1 × 1 = 0.75`. A with two hamlets has
strength 6, D with one has 3, and `P = 6 / 9 = 0.67`.

### 18.4 Declaring

Every 10 days (staggered by faction id) an AI faction reviews its rivals: AI factions it stands Unfriendly or Hostile
with, whose capital is in the same dimension within `warDistance` blocks of its own. For each rival it values every
casus belli it holds (and none) with every available goal that casus belli justifies:

```
D = V × P × J × (War Support / 100) × A − G − W − Pen
J   = the casus belli's justification; 0.5 without one
A   = leader aggression = clamp(1 + Σ riskTaking of leader traits + 0.1 per restless − 0.1 per calm personality, 0.5, 1.5)
G   = strength gap = 40 × max(0, (side(defender) − side(attacker)) / (side(attacker) + side(defender)))
W   = 0.5 × war weariness
Pen = Σ over treaties between them of 0.5 × |the treaty's break opinion|, + 15 without a casus belli
```

The best plan goes ahead when D ≥ `declareThreshold` (8) and the hard rules allow it, checked in this order:
war switched off; a player's faction while `againstPlayers` is off (`players_off`), or two players' factions while
`playerVsPlayer` is off (`pvp_off`) or a war addon is loaded (`pvp_addon`) (section 19.1); already at war with each other; a truce runs; the goal is unavailable or
not justified (or the grievance has run out); `honour_treaty`: a government or ruler that cannot break treaties
(Honor-bound, Honorable) never declares while a treaty binds the two; `honour_no_cb`: an Honor-bound government needs
a casus belli (spec 3.4); `busy`: one offensive war at a time; `limit`: `maxActiveWars` wars in the world; and
`cancelled`: another mod cancelled the `HostilityEvent` of kind `war`. J multiplies V (a reading of "expected value":
a weak cause wins less support), and the no-casus-belli penalty is how "honor penalties" apply to governments that are
not honor-bound (D-G14).

**Ultimatum.** If the target's own chance `1 − P` is below 0.3, it gives in instead: the goal's term is applied at
once, a truce starts and the grievance is spent; no war is fought. Otherwise the attacker declares.

Worked example [WarsTest], A and D as in 18.3, A's ruler Brave (riskTaking +0.2, so A = 1.2), War Support 60, A
holds Broken treaty against D, no treaties between them: the best plan is Broken treaty for tribute,
`D = 40 × 0.6667 × 1.0 × 0.6 × 1.2 − 0 − 0 − 0 = 19.2` (≥ 8: war, since D's own chance 0.33 is above 0.3). Without
a casus belli: `40 × 0.6667 × 0.5 × 0.6 × 1.2 − 15 = −5.4`. D against A: `G = 40 × (6 − 3) / 9 = 13.33`, D below 0.
Ultimatum [WarsTest]: five hamlets against one give `P = 15 / 18 = 0.83`, the target's 0.17 is below 0.3, it pays
tribute (a fifth of 50 = 10) and a truce starts.

A declaration breaks every treaty between the two (the attacker is the breaker, so the victim gains a Broken treaty
casus belli and the usual treaty-break opinion and trust losses apply), adds a fixed "At war" opinion of −40 until
peace, records the war in both factions' histories and the world ledger, and without a casus belli costs the
attacker Legitimacy −5 and −10 opinion with every other faction it has relations with (decaying over 120 days).

### 18.5 The campaign

Each day of a war: the attacker's score rises by 0.5 per occupied settlement, and every faction at war gains 0.5
war weariness (others lose 1, to 0; weariness lowers War Support's target by 0.5 per point, section 12). Every
`battleIntervalDays` (5) days there is an engagement, with `P` from 18.3 and a seeded roll u:

- **Siege** when `P ≥ 0.5` and the defender has a settlement nobody occupies (the weakest, its capital last). The
  settlement holds with `held = 1.25 × its own power × factor + 0.5 × max(0, side(defender) − that)` (walls and
  reinforcements). The attacker's side is × 0.9 when the settlement is in another climate than the attacker's capital
  (× `1 − 0.1 × max(0, 1 + climateStrain)`, so Hardy's −0.5 makes it × 0.95). `P(siege) = attacker / (attacker + held)`.
  Won: the settlement is occupied (it adds no strength to its owner), score +15, +25 for the capital. Lost: −8.
- **Field battle** otherwise. The attacker wins when `u < P`; the winner gains `5 + 10 × its share of the strength`
  (P or 1 − P). A defender win also frees the last occupied settlement, −5 more.

Casualties: the loser loses 5 % (at least one) and the winner 2 % of the people of its most populous simulated
settlement (a lost siege costs the attacker), never the last person; each person lost adds 0.2 war weariness. Real
MineColonies colonies never lose citizens to an abstract war (a simplification: Phase 4 has no fighting in the world).
The score is the attacker's, from −100 to +100.

Worked example [WarsTest]: A (strength 6) against D (3), D's capital the only settlement: `P = 0.67`, so a siege;
`held = 1.25 × 3 + 0.5 × (3 − 3) = 3.75` and `P(siege) = 6 / (6 + 3.75) = 0.6154`; won, the capital is occupied and
the score is +25 (D's strength drops to 0); lost, −8. A weak attacker (3 against 6) fights in the field: winning gives
`5 + 10 × 1/3 = +8.33`, losing `−(5 + 10 × 2/3) = −11.67`.

### 18.6 Peace

Halfway between engagements the leaders talk. The side ahead (the attacker at 0) offers terms:

- `|score| < 15`: white peace, offered only when the side ahead wants out (weariness ≥ 30 or War Support < 30);
- attacker ahead: the war goal's term if the score reaches the goal's minimum, else humiliation from 15;
- defender ahead by 20 or more: reparations.

The other side accepts when `acceptance = |score| + 0.5 × its weariness + 0.5 × (50 − its War Support) − cost of the
term ≥ 0`. A war that reaches `maxWarDays` (120) ends in a white peace; so does a war whose faction is gone.

Worked example [WarsTest]: score +25 on a tribute war, defender weariness 10 and War Support 40: tribute (25 reaches
its minimum), `acceptance = 25 + 5 + 5 − 20 = 15 ≥ 0`, so peace: a fifth of the defender's 100 currency (20) moves to
the attacker.

### 18.7 Consequences and reports

At peace: the "At war" opinion ends and a "War" opinion of −25 decays over 120 days; a truce of `truceDays` (60)
binds both sides; the term is applied; with `k = clamp(|score| / 50, 0, 2)` the winner gains Legitimacy 5k and
Stability 3k and the loser loses 5k of each (worked example: score 25 gives the winner Legitimacy +2.5); the
loser's allies think 5 worse of the winner (120 days); the grievance is spent; occupied settlements go back.

Players whose faction has met both sides get each declaration, ultimatum, battle, siege and peace in chat (gold, peace
aqua) and in their ledger, with the leader's words: a war line at the declaration, a demand line at an accepted
ultimatum and a peace line at peace (section 17.3). The Faction panel shows a faction's wars ("At war with X since day
N: war score S, goal G, casus belli C", the score from that faction's side) and truces, and its history lists wars,
ultimatums and peace. Other mods get `WarDeclaredEvent`, `BattleResolvedEvent` and `PeaceSignedEvent`, and can stop a
war by cancelling the `HostilityEvent` of kind `war`. Admin: `/colonynations war` lists running wars.

War addons (R-G6): Colony Nations looks for War 'N Taxes by its mod id and for any id in `war.addonModIds`, and logs
what it finds. Since Phase 5, player-vs-player war stays off while such an addon is loaded (spec 3.4 and its
compatibility rules; section 19.1).

### 18.8 Soak

`FactionSoakTest` (10 AI factions, 100 days, seeds 1 to 3) now runs the war day. Local run: one war (seed 2: declared,
a siege won, tribute after 7 days, final score 26) and one accepted ultimatum (seed 3) in 3000 faction-days; mean day
2.24 ms, worst of days 2 to 100 12.73 ms (Phase 3: 1.84 to 2.08 and 11.5 to 16.6 ms). On the CI runner (PR 36, run
47659830441) the same wars, mean day 4.09 ms and worst of days 2 to 100 15.43 ms. Wars are rare because rivals
must stand Unfriendly or worse and hold a grievance, and the soak's factions mostly stand Cold or better (R-G20). The
balance pass and the 200-day soak that reports wars are Phase 6's exit criterion.

## 19. Wars that involve a player's faction (Phase 5, part 1)

Spec 01 section 3.4, "AI vs player (only when enabled)": themed raids on the player colony through MineColonies' raid
system, arriving from the enemy's direction, styled to the enemy culture; caravan interdiction on contested routes;
sieges of objectives; never block damage to player colonies by default; player-vs-player delegated to War 'N Taxes if
installed, otherwise off by default. Hard constraints: "Player colonies are never damaged by AI factions unless the
player has enabled war against them in config **and** is at war with that faction", and "war declarations ... always
need the player" (section 4). Section 5.4: the War Room shows war goals, war score, armies and strength estimates,
active raids and sieges, allies' contributions and a peace proposal composer.

Part 1 (this section) builds the switches, ultimatums, raids, interdiction, peace with a player and the War Room.
Part 2 (section 20) builds sieges of objectives and the capture of AI towns. Code: `war/Wars` (pure), `war/Demand`, `core/WarService` (the game side),
`core/WarRoom` (the panel rows). Every number is game balance, not a historical claim.

### 19.1 Switches

| Config (`government.war`) | Default | Effect |
|---|---|---|
| `againstPlayers` | false | A war may involve a player's faction. Off: `check` refuses with `players_off`, a running such war ends in a white peace the next day, and waiting ultimatums are dropped (`Wars.endSwitchedOff`) |
| `playerVsPlayer` | false | Two players' factions may fight (needs `againstPlayers`). Refused with `pvp_off`; with a war addon loaded (`addonModIds`, War 'N Taxes) with `pvp_addon`, and running ones end |
| `raidsMayBreakBlocks` | false | See 19.3 |

With the defaults nothing in this section happens: Colony Nations never touches a player's colony.

### 19.2 Ultimatum first

An AI faction reviews a player's faction like any rival (18.4: Unfriendly or worse, in reach, best plan D ≥ 8). It
never declares on a player's faction straight away: it sends an ultimatum demanding the goal's term (tribute,
reparations or humiliation) and waits `ultimatumDays` (3). The player's Sovereign answers in the War Room:

- **Meet**: the term is applied as after a lost war, a truce starts, the grievance is spent (as an AI that gives in,
  18.4).
- **Refuse**, or no answer by the day after the deadline: the AI declares, if the rules still allow it (its casus
  belli may have run out).

While an ultimatum waits, the AI sends no other to that faction. The news reaches every member of the player's faction
with the ruler's threaten line (section 17).

Worked example [PlayerWarsTest]: five hamlets against a player's one-colony faction holding 50 currency, Broken treaty
held: an ultimatum for tribute until day 103 (sent day 100). Met on day 101: 10 currency moves (a fifth of 50), truce
to day 161.

### 19.3 Raids

In a war between an AI faction and a player's, every other engagement (18.5) is the AI's raid on the player's real
colony nearest its capital (same dimension), and the others are sieges of contested joint projects (20.2) or field
battles. No settlement of a player is ever besieged or occupied, and the player's colony never loses a citizen to the
abstract war.

A raid goes through MineColonies' raid manager (`IRaiderManager#raiderEvent`, ground truth section 3) only when all of
these hold; otherwise it is settled abstractly:

1. MineColonies' raiders cannot break blocks or doors: its server config `raidersbreakblocks` and `raidersbreakdoors`
   are both false (both default to true, `api/configuration/ServerConfiguration.java:180,184`), or `raidsMayBreakBlocks`
   is on. This is how "never block damage by default" is kept: with the defaults of both mods, no raider spawns.
2. The colony is active and not already raided.
3. MineColonies agrees (`forcedSpawn` false, so its own `canRaid()` applies: not Peaceful, colony raids on, someone
   important near; and the colony is big enough for its raid level).

The raid's type is the AI culture's `raidType` (Valeborn and Stonehold `barbarian_raid`, Northfolk `norsemen_raid`,
Sunreach `egyptian_raid`, Jadecourt `amazon_raid`; a look and feel choice for invented cultures, not a historical
claim), without ships, and MineColonies sizes the horde. "From the enemy's direction": of five spawn points
MineColonies' own `calculateSpawnLocation()` proposes, the one most toward the AI's capital is passed as the location
(a best effort; MineColonies picks when none fits). A war raid also counts as the colony's raid for MineColonies (it
resets the nights since the last raid, `RaidManager.java:325-326`).

**MineColonies raid scoring.** Raiders of that colony and its citizens who die while the raid runs are counted (any
cause, an approximation). When MineColonies reports the colony no longer raided (checked every 5 seconds; a raid that
never started counts as over after one Minecraft day), the AI gains `clamp(4 × citizens lost − 1 × raiders killed,
−10, +15)` war score from its side, and each citizen lost adds 0.2 to the player faction's war weariness.

**Abstract raid.** Like a siege that cannot take the colony: the colony holds with `held = 1.25 × its power × factor +
0.5 × max(0, side(player) − that)`, the AI's side × climate (18.5), `P(raid) = AI / (AI + held)`. Won: +8 for the AI.
Lost: −5 and the AI's largest simulated town loses 5 % of its people (at least one).

Worked examples [PlayerWarsTest]: an AI with five hamlets (side 15) raids a player's colony with the hamlet's numbers
(power 4, factor 0.75): `held = 1.25 × 3 + 0.5 × (3 − 3) = 3.75`, `P = 15 / 18.75 = 0.8`. A MineColonies raid that
cost 2 citizens and 3 raiders: `4 × 2 − 3 = +5`; 10 citizens: +40, capped at +15; 20 raiders and no citizen: −10.
When the player attacked, the defending AI's +4 counts against the attacker: score −4.

A player's colonies are measured before each war day while `againstPlayers` is on (buildings, citizens, defence from
the building profiles; read only), so strengths reflect what the colony has.

### 19.4 Caravan interdiction

Each caravan of a player's faction at war is rolled once against each war it meets:

- one already on its way to the enemy is **seized** (trade with a faction at war is refused from then on, like an
  embargo);
- otherwise, when its road (a straight line from the colony to the town) passes within `interdictRadius` (600) blocks
  of an enemy settlement, it is **intercepted** with chance `0.5 × P(enemy against the player)`.

An intercepted or seized caravan is lost (reported on its arrival day, naming the enemy) and the enemy gains 3 war
score. Worked example [PlayerWarsTest]: a road from (0, 0) to (4000, 0) passes an enemy town at (2000, 0) at distance
0; both sides have strength 3, so `P = 0.5` and the chance is 0.25 (the test expects 70 to 130 of 400 caravans); a
town 2000 blocks off the road is safe. Distance to a road: a point at (2000, 300) is 300 from it, a point
at (5000, 0) 1000 (past its end).

### 19.5 Peace with a player

The player's Sovereign answers for their faction, so in a war with a player nothing is decided for them:

- At the talks (18.6) the AI's terms, when it is ahead, become an **offer** that waits until the day before the next
  talks; an AI behind offers to give in when its own acceptance would be 0 or more; a white peace is offered only
  when the AI wants out. The player accepts or declines in the War Room.
- The player may **propose** white peace, or one of tribute, humiliation and reparations in either side's favour. An
  AI answers at once: a white peace when it wants out or is not 15 ahead; a term in its own favour always; a term it
  pays when `acceptance = score from the winner's side + 0.5 × its weariness + 0.5 × (50 − its War Support) − cost ≥ 0`
  (18.6 with the score taken from the winner's side). Two players' factions send each other offers.

Worked examples [PlayerWarsTest]: AI attacker 25 ahead on a tribute war: tribute is offered; accepted, a fifth of the
player's 100 currency (20) moves. AI 22 behind: reparations `22 + 0 + 0.5 × (50 − 60) − 25 = −8`, no offer; 35
behind: 5, it offers reparations. A player 30 ahead proposes reparations: `30 − 5 − 25 = 0`, accepted (at 28: −2,
refused). A player's white peace is refused by a fresh AI 20 ahead and accepted at 10.

### 19.6 War Room

On a foreign faction's card in the Faction panel (spec 02), Diplomacy tab, above the audience: the own card's five tab
buttons are taken (D-G16). It shows, for the viewer's faction against that one:

- a waiting ultimatum (term, casus belli, deadline) with **Meet** and **Refuse**;
- the war: goal, casus belli, start day, war score from the viewer's side, attacker or defender; battles, sieges,
  raids and both sides' losses; the strength of the viewer's side and the enemy's as a band (weaker, about as strong,
  stronger, much stronger: ratio below 2/3, up to 1.5, up to 3, above), allies on both sides, a running raid with its
  count so far, the towns each side holds of the other's, each contested joint project and who holds it, and a capture
  under way or how to start one (section 20);
- a peace offer with **Accept** and **Decline**, or the viewer's own offer waiting;
- the proposal composer (white peace; each term for us or for them);
- with no war: truces, and the declarations the rules allow (`Wars.declarable`: each casus belli held with each goal
  it justifies, then tribute and humiliation without one, and the capture of the capital where it could happen, which
  for a player's faction is never; at most 6), or why none is possible.

Only the Sovereign gets the buttons (spec 01 section 4: war declarations always need the player; D-G16). Every action
(`war:meet:<id>`, `war:refuse:<id>`, `war:accept:<war>`, `war:decline:<war>`, `war:propose:<war>:<term>:<us|them|none>`,
`war:declare:<cb|none>:<goal>`) is checked again on the server (`WarService.act`): the viewer's rank, the switch, that
the ultimatum or war is between the viewer's faction and the card's, and the declaration rules.

### 19.7 News

Each side's members hear everything about their own war in chat (ultimatum and raid starts in red), with the AI
ruler's threaten, war and peace lines; ultimatums, raids, interceptions and offers are private to the two sides; the
rest goes to players who know both, as in 18.7. With MineColonies' default config the player is told once per raid
that it was settled without raiders, and why. `BattleResolvedEvent` also fires for raids.

### 19.8 Not built yet

- Sieges of outposts and border settlements (they need modules 05 and 03); joint projects are built in section 20.
- Delegating war to a council (spec section 4 keeps declarations with the player anyway).
- Captives from raids and sieges (Phase 7).

## 20. Sieges of objectives and taking towns (Phase 5, part 2)

Spec 01 section 3.4, AI vs player: "Sieges of objectives: contested outposts, border settlements, or joint projects.
Never block damage to player colonies by default", and "The player can attack enemy settlements: capturing a
settlement means holding its Town Hall area against defenders for a set time". Outposts (module 05) and border
settlements (module 03) do not exist yet, so the objectives are joint projects (D-G18). Code: `war/Sieges` (pure,
`SiegesTest`), `war/Wars.engage`, `project/Projects.serves`, `core/WarService` (hostile ranks, the capture clock),
`core/WarRoom`. Every number is game balance, not a historical claim; the siege numbers are those of 18.5.

### 20.1 Contested objectives

A joint project (Phase 5 of the nations spec, docs/14) is an **objective** once it is built (COMPLETE, or DECAYING for
want of upkeep) and its two nations, the player's faction and the AI faction, are at war. `JointProject.heldBy` says
which side holds it; at the start of every war **nobody** does (D-G18). While it is contested:

| Benefit | Serves |
|---|---|
| prestige, research speed, raid warning, the player's draws from a shared granary, defence of the funding colony | the player's side only while it holds the project |
| town morale and defence, the AI town's use of a shared granary | the AI side only while it holds the project |
| caravan speed and risk, water crossing, market fair prices, the opinion modifiers between the two | nobody (trade between them is refused anyway, 19.4) |

Upkeep and condition run as before (docs/14). At peace `heldBy` is cleared and the project serves both sides again.
A new joint project is refused while the two are at war (it counts as an embargo, as trade does).

### 20.2 Sieges of objectives

In a war between an AI faction and a player's, an engagement that is not a raid (19.3) goes to an objective when there
is one: the side ahead (`P = side(attacker) / (side(attacker) + side(defender))`; the attacker when `P ≥ 0.5`, else
the defender) besieges an objective it does not hold, one that nobody holds first, then the lowest id. When it holds
them all, the engagement is a field battle (18.5).

```
P(siege) = S_besieger / (S_besieger + held)
held     = 1.25 × local + 0.5 × max(0, S_other − local)
local    = power × factor of the holder's settlement nearest the site (same dimension); 0 when nobody holds it
won:  the besieger holds it; +15 war score for its side; the other side's nearest simulated town loses 5 % of its people
lost: −8 for the besieger's side; its largest simulated town loses 5 % of its people
```

A real colony never loses anyone (18.5). Each day, a side gains 0.5 war score for every objective it holds, as for an
occupied town (18.5). `w.sieges` counts objective sieges and captures, and the raid turn is now every other one of
battles + raids + sieges (unchanged for part 1, where AI-versus-player sieges were always 0).

Worked examples [SiegesTest]: an AI with five hamlets (side 15) against a player's one-colony faction (side 3, power 4
× factor 0.75): nobody holds the Temple or Monument, so `held = 0 + 0.5 × 3 = 1.5` and `P = 15 / 16.5 = 0.909`; won,
the AI holds it (+15) and the player's prestige from it stays at 0. Held by the player: `local = 4 × 0.75 = 3`,
`held = 1.25 × 3 + 0.5 × max(0, 3 − 3) = 3.75`, `P = 15 / 18.75 = 0.8`; lost, −8 for the AI. A player's faction
whose colony is the stronger side besieges an objective the AI holds (the score is kept from the attacker's side).

### 20.3 Taking a town

A member of a player's faction at war with an AI faction (with `againstPlayers` on) takes one of its **real** towns
(a MineColonies colony; an abstract town has nothing to stand in) that is not already occupied by holding its Town
Hall area:

- **Area**: `captureRadius` (16) blocks around the Town Hall block, across and up or down (the colony centre when the
  colony has no Town Hall building).
- **Defenders**: living guard citizens of that colony (`IJob#isGuard`, MineColonies API) in the area. While their
  factions are at war (and `hostileGuards` is on), the player faction's members get MineColonies' **Hostile** rank in
  the AI faction's real towns: MineColonies' guards then attack them (`AbstractEntityAIGuard.java:834`: a player whose
  rank in the colony is hostile is a target) and they may fight the guards back
  (`ColonyPermissionEventHandler.java:685`). Only a Neutral rank is changed; the ranks given are recorded in
  `Settlement.hostileTo` and only those are taken back at peace, as with open borders (Phase 3). MineColonies' default
  Hostile rank may also hurt the town's citizens and has no right to place or break blocks (ground truth section 3).
- **Clock** (once a second, `Sieges.step`): it runs while a member of that faction and no defender is in the area,
  stands still while a defender is in it, and the attempt ends when nobody of the faction is in it (leaving or dying).
  After `captureSeconds` (300) the town is taken. The progress shows above the hotbar; a capture under way is kept in
  memory only (a server restart ends it).
- **Taken**: the town is occupied by the player's side (`War.occupied` when the player attacked,
  `War.occupiedByDefender` when it defends), +15 war score for that side (+25 for the AI's capital), counted as a
  siege. As in 18.5 nothing in the world changes hands: the town adds nothing to the AI's strength, the player's side
  gains 0.5 a day for it, and the AI frees it again by winning a field battle (liberation, +5, now for either side) or
  at peace. Capital transfer belongs to module 08.

Worked example [SiegesTest]: an AI attacker with three hamlets; the defending player takes the second (score −15 from
the attacker's side), then the capital (−25 more); a day later −1 more for the two held; the AI wins a battle and
frees the capital (`+5 + 10 × P + 5`); peace frees the other.

### 20.4 What a player sees

- News: "X took the Temple or Monument at Y from Z after a siege", "Z held ... against a siege by X", "X took Y from Z
  by holding its Town Hall" (public to players who know both sides, as sieges in 18.7). `BattleResolvedEvent` fires
  with kinds `objective_taken`, `objective_held` and `captured`.
- On entering an enemy Town Hall area: a chat line with the time and radius; then the clock or "N guard(s) in the Town
  Hall area" above the hotbar; a failed attempt is told to the faction.
- On getting the Hostile rank: "The guards of Y will attack you on sight".
- War Room (19.6): each contested project and who holds it, the towns each side holds, a capture under way or how to
  start one.

### 20.5 Not verified in a real game

The GameTest (CI) checks the rank, the clock, the occupation and the War Room on real colonies, but no guard is in
its colonies, so that MineColonies' guards really engage a hostile player near an AI Town Hall (and that the AI colony
ticks while only a hostile player is near) is read from MineColonies' source, not seen (R-G23).

## 21. Reforms and revolutions (Phase 6, part 1)

Spec 01 section 2.2: "Long low Stability can lead to **reform** (peaceful change of government type, chosen from
culturally eligible types) or **revolution** (event chain; new government, Stability reset low, temporary output
loss). Players can pursue reform deliberately through a multi-stage project." Section 2 lists what low Stability
triggers: "unrest, revolts, coups, reforms". Code: `government/Reforms` (pure, `ReformsTest`), `Governments.reform`,
`GovernmentDay.run` (calls it daily after the stats move), `core/GovernmentService` (news, the Reform page). These
are game mechanics: no government in the Historical Basis is said to have changed this way, and every number below
is game balance (D-G20), not a historical claim.

### 21.1 Unrest

```
unrest day : Stability < 35
lowDays    : unrest days in a row (back to 0 on a day at 35 or more)
in unrest  : lowDays >= 20   (news on day 20, history "unrest")
```

`StabilityThresholdEvent` (API, spec "Stability threshold crossed") fires on the day Stability falls below 35 and on
the day it is back at 35 or more. Worked example [ReformsTest]: Stability held at 30 gives the crossing on day 1 and
unrest on day 20, and nothing more; 35 ends it.

### 21.2 An AI faction's crisis

```
when   : on the faction's review day (every 10 days, staggered by faction id, as policy reviews), in unrest,
         the government at least 120 days old, no cooldown running, nothing under way
chance : p = clamp(0.25 + (35 - Stability) / 50, 0.25, 0.75)
target : weighted pick from the selection weights of section 3 (culture x climate x style pack x personalities)
         for the capital, the current government left out; a style pack with a fixed pairing keeps only that
         pairing, so a Nordic Spruce Jarldom has no target
then   : Legitimacy >= 40 and a target -> the ruler opens a reform (21.3)
         Legitimacy <  40               -> a rising (21.4), with or without a target (config revolutions)
```

Worked examples [ReformsTest]: Stability 30 gives `0.25 + 5 / 50 = 0.35`; 34 gives 0.27; 10 gives
`0.25 + 25 / 50 = 0.75`; 0 is capped at 0.75. A Valeborn Monarchy (culture weights Monarchy 4, Ecclesiastical
Principality 2, Merchant Republic 1) can change to the Ecclesiastical Principality or the Merchant Republic; Northfolk
with a Caledonia capital to the Clan Chiefdom, Military Order State or Monarchy, with a Nordic Spruce capital to
nothing.

### 21.3 Reform

| Stage | Days | What happens |
|---|---|---|
| Debate | 10 | At the end the council votes with the policy approval of section 11: the ruler decrees it at Authority 60 or more, otherwise it passes with chance `clamp(0.5 + (L - 50) / 100 + (S - 50) / 200, 0.2, 0.95)` |
| Rejected | | AI: Legitimacy -5 and no new crisis for 60 days. Player: half the Influence back and no new reform for 30 days |
| Transition | 20 | Stability -10 at once |
| Change | | The new government (21.5), Legitimacy -10 |

Worked examples [ReformsTest]: Authority 30, Legitimacy 40, Stability 20 gives `0.5 - 0.10 - 0.15 = 0.25`, and 4,000
debates are rejected 75% (within 3 points) of the time. A Monarchy at Stability 20, Legitimacy 60, Authority 70 in
unrest opens a reform on a review day after day 120; the ruler decrees it 10 days later (Stability 20 to 10); 20 days
after that the faction has its new government, Legitimacy 60 to 50, a new name form (no longer "Kingdom of"), the same
ruler.

### 21.4 Rising, revolution and coup

- **Rising**: 10 days; Stability -5 at once. At the end it **fades** if Stability is back at 35 or more (no new
  crisis for 60 days); otherwise a **revolution**.
- **Revolution**: the faction takes the rising's target (picked at the crisis as for a reform). With no target the
  rising is a **coup**: the government stays. A coup in a Holy Lordship under Divine Kingship below Stability 25
  turns it to Council Rule, the rule of section 13.
- Either way a **new ruler** through the succession code with the outcome "revolution" or "coup" (no heir, none of
  the succession rule's shocks): a new name, personalities and leader traits; every opinion base is worked out again;
  the new ruler reviews AI treaties; `LeaderChangedEvent` and the leader news, as for any succession.
- Then Stability 20, Legitimacy 30, no policies, half the Influence and 30 days of **disorder**: the production
  modifier of the faction's simulated towns gets -0.25 (output x 0.75; `WorldSim`). No new crisis for 120 days.

Worked example [ReformsTest]: a Monarchy with Influence 60 whose rising (target Merchant Republic) ends on day 400 at
Stability 15 becomes a Merchant Republic with a new ruler, Stability 20, Legitimacy 30, Influence 30 and no policies;
its towns produce 25% less on days 400 to 429 and normally from day 430. The same rising at Stability 40 fades.

### 21.5 The change of government

`Governments.reform`, used by reforms and revolutions:

- new institutional traits (section 4 weights for the new government, the capital's climate and the culture; a new
  seed from the old one and the day);
- Authority set to the new government's resting value (section 5); Stability, Legitimacy, War Support, Influence,
  war weariness and the council stay (a reform also keeps the ruler);
- an AI faction takes the new government's name form (each government has one and only the Monarchy has "Kingdom of",
  so a Kingdom that changes government changes its name: the Kingdom-Monarchy pairing holds; 180 revolutions in
  `ReformsTest`); a player's faction keeps its colony's name;
- policies unique to the old government end, shared ones stay; the heir stays only under an heir-based rule; the Holy
  Lordship starts in Divine Kingship; a Polis's election clock starts again;
- opinion: the base with each partner moves by `Relations.SAME_GOVERNMENT` (3) for the government it now shares or no
  longer shares (a revolution works every base out again with the new ruler);
- `GovernmentChangedEvent`.

### 21.6 The player's reform (Government tab, Reform page)

The page lists the governments that suit the colony (section 3's player rule, D-G3) except the current one, with
the council's chance. **Start** costs `reformCost` (40) Influence; then the debate and the transition of 21.3. While
it runs the page shows the stage and the day it ends, and **Abandon**: during the debate half the Influence comes back,
during the transition Legitimacy falls by 5; either way no new reform for 30 days (also 30 days after a change).
Player factions are never overthrown (D-G19): the player is the sovereign (spec section 4, D-G1). Unrest shows on the
Overview and as news; there is no crisis, rising or coup.

### 21.7 What players see

- News, in chat and in the ledger, to the faction's own members and to every player faction that knows it: unrest,
  a reform opened, rejected, decreed or approved, the change, a rising, its end, a revolution or a coup (with the
  leader news for the new ruler).
- Faction history (`government`: the government and what happened).
- Faction panel, foreign card: unrest (20 days or more), a reform or rising under way, a revolution's disorder.
- Government tab: the Reform page and menu line, unrest and a reform under way on the Overview.
- Operators: `/colonynations government <faction>` adds a reform line; `/colonynations government <faction> revolt`
  makes an AI faction's rising win now (test tooling).

### 21.8 Soak

The 100-day faction soak (section 15) now runs this. At the current balance no faction's Stability fell below 54.7
by day 100 (3 seeds), so no unrest and no change happened. Government events and the balance pass (part 2) are where
Stability gets shocks; the 200-day soak of part 2 reports the government changes (R-G24, section 22.8).

## 22. Government events (Phase 6, part 2)

Spec 01 deliverable 5 asks for "15+ government events" and lists 18; section 1.4 says "Succession crises, contested
elections, and coups are events"; deliverable 10 asks for "a 200-in-game-day AI-vs-AI soak test with 10 factions,
reporting wars declared, treaties formed, government changes, and tick cost". Code: `government/GovEvents` (pure,
`GovEventsTest`), `data/GovEventDef`, data `government_events/` from `tools/textgen/gov_events.py` (schema
`schemas/government_event.schema.json`), `core/GovernmentService` (news, the Events page).

### 22.1 The events and their sources (spec 00 Rule 1)

24 events; 20 can happen now. Which governments an event names is a historical claim: the event cites sources of
those governments' Historical Basis sections and its in-game note says what the source documents and what is a **game
situation** (Historical Basis, "Government events"). Six events are for any government and make no claim: holy day,
corruption scandal, bumper harvest, council feud, the burden of war, hunger in the towns. The four that need captives,
the jizya or the devshirme levy (jizya exemption dispute, resistance to the levy, captives flee, ransom offer) are in
the data with `available: false` and `needs: Government Phase 7 ...`; they never fire. The validator and
`GovEventsTest` check: 15 or more can happen; an event naming governments cites a source of each one's section and no
other government's; an any-government event cites nothing; the default answer is open to players and costs no
Influence; only an AI-only answer may replace the ruler; Council Rule only for the Holy Lordship; every lang key.

| Event | Governments | When | Answers (AI-only in brackets) |
|---|---|---|---|
| A disputed succession | Monarchy | after a contested succession | great council; land grants; (the claimant takes the throne) |
| A plot in the royal household | Pharaonic Throne | while an heir is named | secret hearing; proclaim the heir; (a different heir) |
| A rival court | Sapa Empire | when a new ruler takes power | win the nobles; rally the governors; (the half-brother prevails) |
| The barons demand concessions | Monarchy, holding heavy taxes or conscription | review day | concede (both end); council; refuse |
| A challenge at the Thing | Jarldom | review day | answer at the Thing; compensation; (the challenger) |
| A vassal lord fails to attend | Shogunate, holding alternate attendance | review day | delay; loan; order |
| A poor flood year | Pharaonic Throne (x3 with inundation corvée) | review day | open the granaries; keep the works |
| A storehouse shortfall | Sapa Empire (x3 with labour tribute) | review day | extra work turns; audit the accounts |
| An ostracism vote | Polis | review day | let it run; canvass; (the leader is ostracized) |
| A deadlocked election | Merchant Republic | when a new ruler takes power | more rounds; a compromise candidate |
| A contested tanist | Clan Chiefdom | while an heir is named | a brehon; fosterage; (the kin choose again) |
| The divine king's standing fails | Holy Lordship | Divine Kingship, Stability below 45 | a monument; share power (Council Rule) |
| A disputed chapter election | Ecclesiastical Principality, Military Order State | when a new ruler takes power | second ballot; seniors confirm |
| The deep mines flood | Mining Free Town (x3 with mining freedom) | review day | shallower workings; drainage works |
| Any-government events (6) | any | review day; war; famine | two or three answers each |

### 22.2 When an event happens

```
review event     : on the faction's review day (every 10 days, staggered as policy reviews), at least MIN_GAP (30)
                   days after its last event (or after its government began), with chance government.eventChance (0.3)
which            : weighted pick among events that are available, for its government, whose trigger holds and whose
                   required policy (if any) it holds
weight           : weight (1; any-government events 0.5) x 3 when the faction holds one of the event's policies
triggers         : review (always), famine (one of its towns starving), war (at war), heir (an heir is named),
                   divine_low (Holy Lordship under Divine Kingship below Stability 45)
succession event : AI factions only, on the day a new ruler took power (not by a revolution or coup), chance 0.5;
                   succession = any new ruler, succession_contested = the succession rule's outcome was "contested"
                   or "princes" (section 13)
```

Worked examples [GovEventsTest]: the first review day 30 days after an event is eligible, and each has chance 0.3, so
on average 0.7 / 0.3 = 2.33 misses come first: the expected gap is `30 + 10 x 2.33 = 53.3` days, 188 events in
10,000 days (one run: within 25). A Sultanate now has four candidates (the generic review events, 0.5 each); a
Pharaonic Throne holding inundation corvée weighs the poor flood 3 against 1. Over 1,000 orderly new Sapa rulers about
500 bring the rival court; none after a coup.

### 22.3 Effects

```
stat, no days   : a shock now (GovStats.shock, clamped 0..100)
stat, days      : the stat's target moves by amount for that many days (GovStats.target adds GovEvents.effect);
                  the stat drifts toward it at 5% of the gap a day (section 12) and back after
production      : the faction's simulated towns' production modifier, for that many days (WorldSim)
morale          : their morale target, for that many days
influence       : Influence now (clamped 0..100); a negative amount is a cost: an answer needs that much
repeal          : the policy ends, if held
council_rule    : a Holy Lordship under Divine Kingship turns to Council Rule (no heir)
new_heir        : the heir is set aside; the ruler names another after HEIR_DAYS (section 13)
ruler           : AI factions: a new ruler through the succession code with the named outcome (claimant,
                  challenger, ostracism), as a revolution's ruler is made (section 21.4)
```

An event's own effects apply first, whatever the answer. Lasting effects end on their day (checked at the start of
each faction's day) and are saved (`GovState.mods`). Worked example [GovEventsTest]: a poor flood on day 100 gives
town output -15% until day 130 and a Stability target -8 until day 140; "keep the works" adds output +10% and a
Stability target -8 until day 130 (target -16 for 30 days), "open the granaries" adds morale +5 until day 130 and
Stability +3 now.

### 22.4 An AI ruler's answer

```
utility(answer) = sum over its effects of
    stat         amount x w(stat) x (days > 0 ? days / 20 : 1)
                 w = 1 + max(0, 50 - value) / 50 for Stability and Legitimacy; 0.5 for Authority and War Support
    influence    amount x 0.4
    production   amount x days x 2
    morale       amount x days / 20
    repeal       -3 when the policy is held
    council_rule -3;  new_heir -2
    ruler        -10, or +15 when Legitimacy is below 30
choice = argmax(utility + uniform noise in [-2, 2]) over the answers it can pay for (the default when none)
```

Worked examples [GovEventsTest]: barons at Stability 50, Legitimacy 50, holding heavy taxes: concede `-3 + 0 + 5 x 1 -
5 x 0.5 = -0.5`, summon the council `-15 x 0.4 + 3 = -3`, refuse `6 x 0.5 - 8 x 1 x 40 / 20 = -13`; at Stability 20
refusing is `3 - 8 x 1.6 x 2 = -22.6`. A Jarldom at Legitimacy 20 values the challenger `15 - 3 x 1.6 = 10.2` against
`4 x 1.6 - 3 = 3.4` for answering at the Thing, so the challenger takes power (a new ruler, outcome "challenger").

### 22.5 The player's faction (Government tab, Events page)

The event waits on the **Events** page (menu line in warning colour with the deadline) for `responseDays` (5) days:
its text, what already happened, the historical note, and the answers with their effects. An answer the faction
cannot pay for is shown greyed with its cost. AI-only answers are never offered: the player is the sovereign and is
never replaced (D-G1, D-G19). With no answer by the deadline the default (the first answer, free) applies and the
news says so. One event at a time. Town output and morale effects change only the towns Colony Nations simulates
(as policies, R-G12); a player's own colonies change through the stats and Influence.

### 22.6 What players see

- News in chat and the ledger: an AI faction's event and its ruler's answer to every player faction that knows it;
  the player's own event (answer by day N), a defaulted answer, an answer given (ledger).
- Faction history `gov_event` (event, answer); foreign card: an event in the last 30 days.
- Government tab: the Events page, a pending event and lasting effects on the Overview.
- Operators: `/colonynations government <faction>` adds an events line; `/colonynations government <faction> event
  <id>` makes an event happen now, whatever its trigger (test tooling).
- Config `government.events` (true), `government.eventChance` (0.3).

### 22.7 Balance pass

Every number in this section is game balance. Three passes on the 200-day soak (22.8):

| Pass | Change | Events (3 seeds) | Lowest Stability | Days below 35 | Government changes |
|---|---|---|---|---|---|
| 0 | events off | 0 | 50.1 | 0 | 0 |
| 1 | events as first written (chance 0.25, every event weight 1) | 84 | 50.1 | 0 | 0 |
| 2 | crisis events get lasting Stability penalties (-3 to -8 for 20 to 60 days); any-government events weight 0.5 | 84 | 48.3 | 0 | 0 |
| 3 | stronger penalties (-4 to -10), chance 0.3 (as built) | 98 | 46.9 | 0 | 0 |

Finding: at the Phase 2 resting levels (Stability 50 to 70 by government, plus Popular Support and policies), an AI
faction at peace sits near Stability 70 and events move it by 5 to 15 points for a few weeks. Unrest (35 for 20 days)
needs a lost war, famine or a run of crises on top, which the 200-day soak did not produce. AI governments therefore
change rarely; the reform and revolution chain itself is tested in `ReformsTest` and the GameTest. This is D-G21: say
if AI governments should change more often (the lever would be lower resting Stability or a stronger unrest feedback,
not the event chance).

### 22.8 The 200-day soak

`FactionSoakTest#twoHundredDaysWithTenAiFactionsAndGovernmentEvents`: the faction soak of section 15 (10 AI factions,
5 cultures, a new site every day, AI diplomacy, wars, successions, policies, ministries, reforms) for 200 days with
events on, seeds 1 to 3. Local run (cloud sandbox, pure Java, as built):

| | 3 seeds x 200 days x 10 factions |
|---|---|
| Wars declared | 3 (2 peaces with tribute, 1 ultimatum met; 3 sieges won) |
| Treaties formed | 108 |
| Government changes | 0 (no unrest: lowest Stability 46.9; see 22.7) |
| Successions | 7 (3 elected, 2 heir, 1 heir confirmed, 1 Thing confirmed) |
| Government events | 98 of 12 kinds (holy day, corruption, feud, harvest most often; storehouse 12, mines 6, flood 4, Thing 4, attendance 3, plot 2, tanist 1, chapter 1) |
| Mean Stability / Legitimacy at day 200 | 70.6 / 60.8 |
| Tick cost | mean day 2.0 to 2.2 ms; worst of days 2 to 200 13.7 to 16.5 ms in two runs; day 1 of seed 1 (class loading) 38.6 ms, reported apart |

The test asserts: every day under 50 ms, at least 45 events of at least 10 kinds, mean Stability and Legitimacy
between 20 and 90. The 100-day soak keeps events off, so its Phase 5 checks stay as measured.


## 23. War captives (Phase 7, part 1)

Spec 01 section 1.5 "Captive labor" and section 3.4 "Captives": "battles, sieges, and raids produce captives ... Each
captive is ransomed, exchanged, put to documented labor, or released"; "the count is set by casualties and war score
(show the formula)"; "real MineColonies citizens with a captive status when loaded; an abstract count in the AI
simulation". Phase 7 is split in three (D-G22): part 1 (this section) builds the abstract captives of the simulation,
their costs, labour and exits; part 2 the Sultanate's jizya, devshirme levy, Janissary loyalty and the ruler's fifth;
part 3 captive status for real citizens of loaded towns (never children, no romance, never guards), the institution
audit and R-G3. Code: `war/Captives` and `war/CaptiveGroup` (pure, `CaptivesTest` 16 tests), `WorldState.captives`,
hooks in `Wars` and `Sieges`, government data `captiveLabor` and `captiveExits` (`tools/textgen/government.py`),
peace term `clause` (`tools/textgen/war.py`), `core/GovernmentService` (Captives page, news, ransom delivery). Every
number in this section is game balance (R-G26).

### 23.1 Taking captives

```
captives = min(lost, round(lost x 0.5 x (1 + lead / 100)))      lead = the taker's war score, clamped 0..100
where    : a battle (the winner takes from the loser's casualties), a settlement siege (won: the attacker takes from
           the defender's; lost: the defender from the attacker's), an objective siege (taken or held), an abstract
           raid on a player colony that the AI loses (the player's faction takes from the raider)
also     : Trust between the two -2 per taking; a Holy Lordship holding Monument Records +1 Legitimacy per taking
           (captures recorded on monuments, Holy Lordship S5)
```

Only towns Colony Nations simulates lose people in a war (`Wars.casualties` never touches a REAL settlement), so a
player's colony never loses a citizen and a player's faction can only hold captives, never lose them. Worked examples
[CaptivesTest]: lead 0, 1 lost: `1 x 0.5 = 0.5`, rounds to 1; lead 20, 4 lost: `4 x 0.5 x 1.2 = 2.4` → 2; lead 60, 10
lost: `10 x 0.5 x 1.6 = 8`; lead 100, 3 lost: `3 x 0.5 x 2 = 3` (never more than were lost); a taker behind by 50
counts lead 0: 2 lost → 1. Captives are a count per holder, home faction and war (`CaptiveGroup`, saved).

### 23.2 Holding and its costs (section 1.5 "Costs")

```
ratio      = captives held / free population (people of the holder's standing settlements, at least 1), 2 decimals
Stability  : target - 40 x min(ratio, 0.375)                     (at most -15)
flight     : each captive, each day, flees home with chance 0.003 + 0.02 x ratio
revolt     : above ratio 0.25, chance min(0.05, 0.08 x (ratio - 0.25)) a day: Stability -8 now, town output -10% for
             30 days, half of each group (rounded up) flees home
opinion    : the home faction's opinion of the holder -5 - 2 per captive (at most -25); its allies' -5 (both renewed
             daily, gone 2 days after the last captive leaves)
going home : the home faction's largest simulated town grows by the count
```

Worked examples [CaptivesTest]: 2 captives in a faction of 10 people: ratio 0.2, Stability target −8; flight 0.007 a
day, so over 30 days `1 - 0.993^30 = 19%` of them flee. Ratio 0.375 or more: target −15, revolt chance `0.08 x 0.125 =
0.01` a day. A revolt at Stability 50 leaves 42; 5 captives: 3 flee (half rounded up). 3 captives: the home faction's
opinion −11.

### 23.3 Labour (only where the model documents it)

```
who     : governments whose data has captiveLabor (Historical Basis "Captive labour"): Jarldom farm work (S7), Polis
          state mines (S7), Pharaonic Throne crown estates (S5, S6, labeled scholarly inference)
where   : the capital, if Colony Nations simulates it
output  : + daily production of that resource (farm: food, mine: ore) x morale factor x 0.5 x min(1, captives /
          capital population)                       (they work at half a free citizen's rate)
config  : government.captives.enableCaptiveLabor (default true, spec 01 1.5); off: captives are held, ransomed,
          exchanged or released but never work
```

Worked example [CaptivesTest]: a Jarldom capital of 10 holding 2: food +`0.5 x 2 / 10` = +10%. A player's faction
gets no labour: its captives are abstract and its colony's work is done by its real citizens (part 3 gives captives
a status on real citizens). An abstract count never serves as guards.

### 23.4 Exits

| Government | Exits besides release | Basis |
|---|---|---|
| Jarldom | manumission, ransom, exchange | Jarldom S7 (freed thralls stayed bound to their former owners) |
| Polis | ransom, exchange | Polis S7 |
| Pharaonic Throne | exchange | Pharaonic S5, S6 |
| Holy Lordship | exchange | Holy Lordship S5 |
| Monarchy | ransom, exchange | Monarchy S7, S8 (later period, labeled) |
| All others | ransom, exchange | spec 01 section 3.4's general war exits (game rules) |

```
ransom      : 12 emeralds a captive. The home faction pays from its treasury's currency, then its capital's purse
              (the emerald balance its market pays from, docs/13-phase-4.md "Purse"), for as many as it can afford.
              Only an AI faction pays (a player's people are never captive). An AI holder's emeralds go to its
              treasury; a player's are owed (GovState.ransomDue) and delivered to its capital colony as a payment
              caravan (whole emeralds) on the next new day. Trust +, as a kept agreement.
exchange    : at peace only (23.5)
manumission : Jarldom only: the freed join the holder's largest simulated town (they stay, as S7 documents)
release     : always possible: they go home
AI holders  : on review days (every 10 days): manumission of groups held 120 days or more (where documented); a
              government with labour keeps up to floor(0.2 x free population); the rest is offered for ransom where
              its government ransoms; what is left goes home unless the holder is at war with their faction (they wait
              for the exchange at peace)
```

Worked examples [CaptivesTest]: a home faction with 30 emeralds in its treasury and 22 in its capital's purse
ransoms 4 of 5 for 48 (treasury 30, then 18 from the purse, 4 left); a player holder of 2 is owed 24.

### 23.5 Peace clauses

Spec 01 section 3.4 lists "ransom" and "prisoner exchange" as peace terms. They are built as clauses of every peace
(`clause: true` in `peace_terms/`; the validator checks no war goal uses them as its term), applied in this order:

```
exchange : one for one, as many as the smaller side holds
white    : peace without a winner: everyone left goes home
loser    : releases the winner's people
winner   : ransoms the loser's people as far as the loser can pay (if its government ransoms); a government with
           neither labour nor ransom releases the rest; one with labour keeps them (its review days decide later)
```

Worked example [CaptivesTest]: A holds 3 of D's, D holds 1 of A's, A wins, D has 30 emeralds: 1 for 1 exchanged, then
2 of the 3 ransomed for 24, 1 left with A. A Pharaonic winner (exchange only, labour) keeps its captives for crown
estate work; a Holy Lordship releases them.

### 23.6 Events

The two Phase 6 events that waited for captives now happen (Historical Basis, "Government events"):

| Event | Governments | Trigger | Answers |
|---|---|---|---|
| Captives flee | Jarldom, Polis, Pharaonic Throne | review day, holds captives and its government uses captive labour | a quarter flee (at least one a group); let them go (Authority −3) or free the rest (Legitimacy +3) |
| A ransom offer | Monarchy | review day, holds captives of an AI faction that can pay one ransom | accept (ransom the largest group that can pay, Legitimacy +2) or hold out (Authority +3, Stability target −2 for 20 days) |

### 23.7 What players see

- Government tab: a **Captives** page (menu line with the count): whether the government's model uses captive labour
  and what work, its exits, the count, ratio and Stability cost, each group with buttons to ask a ransom (AI home
  faction, ransoming governments), free (Jarldom) or release; people of the faction held by others; ransom owed.
  Overview: a captives line. Foreign faction card: captives held. War Room: captives each side holds.
- News in chat and the ledger: captives fled, a revolt, ransomed, exchanged, released, freed (to the player factions
  involved, and AI news to those who know the holder). Faction history `captives` (kind and count).
- Operators: `/colonynations government <faction>` adds a captives line; `/colonynations government <faction>
  captives <from> <count>` gives a faction captives of another (test tooling).
- Config `government.captives.enabled` (true; off: everyone held goes home the next day and no more are taken),
  `government.captives.enableCaptiveLabor` (true).

### 23.8 Soak

Local run (cloud sandbox, pure Java, as built), seeds 1 to 3, 200 days, 10 AI factions, events on:

| | Section 22.8 soak (AI wars only) | Five wars forced on day 31 (`twoHundredDaysWithFiveForcedWarsAndCaptives`) |
|---|---|---|
| Wars | 3 declared | 11 forced (4 refused by the declaration rules) + 5 declared; 39 battles, 13 settlement sieges, 15 peaces |
| Captives taken | 3 | 52 |
| Where they went | 3 ransomed on review days | 30 ransomed on review days, 19 at peace (exchange, ransom, release), 1 by an event, 2 still held at day 200 |
| Most held at once | 1 | 6 |
| Highest ratio | 0.06 | 0.33 (Stability target −13.2) |
| Lowest Stability | 46.9 | 46.6 |
| Worst day | 17.1 ms | 13.0 ms |

No captive fled, revolted or was freed in these runs: AI holders ransom most captives on their next review day, so
groups stay small and short-lived. The tests assert: wars take captives, captives never appear from nowhere, most
leave their holders, no faction holds half its population, and (forced wars) every day under 50 ms. Captives taking
Trust moves AI diplomacy slightly: the section 22.8 soak now forms 107 treaties instead of 108.

## 24. The Sultanate's institutions (Phase 7, part 2)

Spec 01 section 1.2 "Sultanate" (mechanics: jizya, devshirme levy, Janissary corps, timar grants) and section 1.5
"Taxes on religious minorities" ("The jizya applies only to the Sultanate"); Historical Basis section 13. Code:
`government/Sultanate` (pure, `SultanateTest` 12 tests), `government/Treasury` (an AI faction's emeralds: treasury
currency, then its capital's market purse; shared with the ransom of section 23), `GovState` fields, the ruler's
fifth in `war/Captives.take`, the corps in `Wars.strength`, two events made available, `core/GovernmentService`
(news, rows). Each mechanic belongs to an institution in the government data (`jizya`, `devshirme`, `janissaries`,
`rulers_fifth`), so only a government whose data lists it has it; the validator keeps the jizya on the Sultanate
alone. Every number in this section is game balance (R-G27).

Part 2 acts on **AI factions and the towns Colony Nations simulates**. Nobody in the game has a faith until the
Religion module (07), so "people of a protected religion" are a stand-in (D-G23): a share of each simulated
Sultanate town, config `government.sultanate.protectedShare` (0.3), a game number and not a historical figure.
Citizens of real colonies (a player's Sultanate, or a loaded AI town) pay no jizya and are never levied until module
07 gives them a faith; their statuses come with part 3.

### 24.1 Jizya (S1, S2)

```
payers  = population x protected share x 0.25     per simulated town; the quarter stands in for "men of means":
                                                    the poor, the elderly, women and religious functionaries are
                                                    exempt (S1), and abstract towns have no ages, sexes or wealth
jizya   = payers x 0.15 emeralds a day x (1 + event modifiers), into the treasury's currency
```

Worked example [SultanateTest]: two towns of 40: `80 x 0.3 x 0.25 = 6` payers, `6 x 0.15 = 0.9` emeralds a day; a real
colony adds nothing; with a +0.5 modifier it is `0.9 x 1.5 = 1.35` (the dispute's "enforce the increase" gives +0.25
for 60 days).
Not built, with reasons: "exempt from the guard levy" (the simulation has no guard levy; part 3 for real citizens);
"conversion ends the payment" (labeled inference in the Historical Basis; conversion is module 07).

### 24.2 Devshirme levy (S3)

```
when     : every 60 days, spread by faction (S3: every 3-4 years, sometimes yearly; game time is compressed)
who      : 0.05 of the protected people of every town that is not a major city (S3: "the major cities were
           exempt", read as the capital and every City-tier town); fractions carry to the next levy; towns with
           the most protected people first; never a town's last person
where to : four in five to the Janissary corps, every fifth to palace service (Authority +1 each) (S3: trained for
           the Janissary infantry or palace duties)
costs    : Stability -2; morale -5 in each town levied ("Opinion and Stability fall among subject-faith citizens");
           relations with factions of their religion wait for module 07
skipped  : an answer to "Resistance to the levy" skips the coming levy
```

Labeled simplification (spec): the documented levy took boys; the abstract levy takes no one in particular, and on
real citizens (part 3) it will act only at the moment a citizen comes of age, never on a child. Worked example
[SultanateTest]: a capital of 40 and two towns of 200: `400 x 0.3 x 0.05 = 6` taken from the first town (ties by id),
5 to the corps, 1 to the palace (Authority 50 → 51), Stability 50 → 48, that town's morale −5; the capital is untouched.
With the second town a City: only the first town's `194 x 0.3 x 0.05 = 2.91` → 2, 0.91 carried.

### 24.3 Janissary corps (S4)

```
founded    : on the faction's first day with the institution: max(2, round(0.05 x its people)), Loyalty 70
pay        : 0.2 emeralds a Janissary a day (S4: salaried), from the treasury, then the capital's purse
Loyalty    : + 1 x share paid - 3 x share unpaid a day (0..100); unpaid pay is arrears
donative   : a new ruler owes 5 emeralds a Janissary (S4: accession donatives); Loyalty -30 x the unpaid share
revolt     : Loyalty below 25 after the day's pay (S4: first revolted for pay in 1449): Stability -10, Authority -5,
             Legitimacy -5; arrears paid as far as funds go, then forgotten; Loyalty 50
retirement : 0.005 of the corps a day joins the largest simulated town (a game number, so the corps renews)
in war     : strength + 3 a Janissary x (0.5 + Loyalty / 200), before the faction factor (section 18.3)
```

Worked examples [SultanateTest]: a faction of 80 founds 4 Janissaries; jizya 0.9 pays 0.8, Loyalty 70 → 71, 0.1 left;
unpaid: 68; half paid: 67; Loyalty 23.5 with 1 emerald: today's 0.8 paid (24.5), then a revolt pays 0.2 of the 1.2
arrears (Stability 50 → 40). A new ruler with 10 emeralds against a donative of 20: Loyalty −15. Four Janissaries at
Loyalty 70 add `4 x 3 x 0.85 = 10.2` strength.

### 24.4 The ruler's fifth (S4)

```
fifth = floor(carry + captives taken x 0.2)     joins the corps instead of being held (AI factions with the institution)
```

S4: the state took one fifth of slaves captured in war, and the first Janissary units came from prisoners of war.
Worked example [SultanateTest]: 10 lost at lead 0: 5 taken, 1 to the corps, 4 held; then 1 taken: 0.2 carried.

### 24.5 Events

| Event | Trigger | Answers |
|---|---|---|
| A jizya exemption dispute (Sultanate S1, S2) | review day, the jizya was collected today | confirm the exemptions and the old rate (Stability +4, Authority −2); enforce the increase (Authority +4, Stability target −6 for 30 days, jizya +25% for 60 days) |
| Resistance to the levy (Sultanate S3, S2) | review day, a levy is due within 10 days | respect every exemption (Stability +4, Authority −3); skip this levy (Legitimacy −3, Stability +6, the coming levy is not made) |

AI utility: jizya `amount x days x 0.2`, skipping a levy −2 (section 22.4). Every one of the 24 events can now happen.

### 24.6 What players see

- News in chat and the ledger, for player factions that know the Sultanate: a levy, an accession donative (paid or
  short), a Janissary revolt. Faction history `sultanate`.
- Foreign faction card: Janissaries, their Loyalty (warning colour below 35) and the jizya a day. War Room: the
  enemy's corps and Loyalty. A player's own Sultanate: an Overview line saying where the institutions act.
- Operators: `/colonynations government <faction>` adds a Sultanate line (corps, Loyalty, arrears, jizya, last levy,
  revolts).
- Config `government.sultanate.enabled` (true), `government.sultanate.protectedShare` (0.3).

### 24.7 Soak

Local run (cloud sandbox, pure Java, as built), the 200-day soak of section 22.8 (one Sultanate among 10 factions):

| Seed | Jizya collected | Levies (people) | Corps (most / at day 200) | Lowest Loyalty | Treasury at day 200 |
|---|---|---|---|---|---|
| 1 | 160.2 | 1 (1) | 2 / 2 | 71 | 102.0 |
| 2 | 66.8 | 0 | 2 / 1 | 71 | 28.2 |
| 3 | 57.8 | 0 | 2 / 1 | 71 | 29.7 |

Two jizya disputes (the AI kept the old rate) and one resistance to the levy (the AI skipped it) happened among the
98 events. Finding: the soak's Sultanate is small (towns of a few dozen people), so the jizya pays its corps about twice
over, Loyalty climbs to 100 and no revolt happens; a levy takes someone only every few hundred days. The tests assert
that a Sultanate collects the jizya, the corps stays below 100 and the levy takes someone in 3 × 200 days. The forced-war
soak (section 23.8) is unchanged: no Sultanate captive reached a fifth.

## 25. Captives as real citizens, and the franchise (Phase 7, part 3a)

Spec 01 section 1.5 "Captive labor": "Representation: real MineColonies citizens with a captive status when loaded; an
abstract count in the AI simulation", "Captives cannot serve as guards and work below free citizens' efficiency",
"Captive status excludes courtship, romance, and marriage", "Labeled departure: child citizens are never given captive
status"; hard constraint on the franchise ("configurable (default: all adult citizens)"). Code: `war/CaptiveCitizens`
and `war/CaptiveMark` (pure, `CaptiveCitizensTest` 12 tests), `core/CaptiveKeeper` (applies it to a colony),
`government/Franchise` (pure, `FranchiseTest` 2), `integration/RelationsLink` (tells Colony Relations), and Colony
Relations 0.5.0 (`integration/Vetoes`, rule 1b of `RomanceGate`). Every number here is game balance (R-G28).

The abstract count of section 23 stays the truth. Real citizens show it while they can be seen, and the real world
wins when it differs (a captive citizen who died or was removed is gone from the count).

### 25.1 Where captives live, and how many

```
site     = the holder's capital, if it is a real colony (state REAL, a colony id); none otherwise
when     = every 40 ticks, while that colony is loaded and active (an AI capital: awake, a player is near)
how many = AI capital : min(held, floor(beds x 0.25))           captives take up to a quarter of the beds
           player     : min(held, beds - free citizens)          only free beds: no citizen of yours moves out
order    = home factions with the most captives first; at most `town_life.newCitizensPerRun` arrive per check
```

An AI capital's free people take the rest of its beds: Town life (`TownKeeper`) now fills it to
`min(population, beds - captives wanted)` free citizens and counts free citizens as `citizens - captive citizens`; its
moving out never removes a captive, and it never trains one. A real colony's population, as written back to the
abstract record (`RealColonies.snapshot`: when an AI town falls asleep, and for player towns before each day's war), counts free citizens only.
Worked examples [CaptiveCitizensTest]: an AI capital with 20 beds holding 9: `floor(20 x 0.25) = 5` live there; with
11 beds `floor(2.75) = 2`; a player's colony with 20 beds and 16 citizens takes `20 - 16 = 4`, a full one none.
Holding 2 of faction d and 4 of e with 5 wanted: 3 of e arrive at the first check (3 per check), then 1 of e and 1 of d.

### 25.2 Captive status

- Stored in this mod's save (`WorldState.captiveCitizens`: settlement, citizen id, UUID, holder, home, since), because
  MineColonies has no addon slot on a citizen (ground truth section 9). Keyed by **UUID**: MineColonies reuses free
  citizen ids for newcomers (`CitizenManager#createAndRegisterCivilianData`, lines 327-337: "This ensures that citizen
  IDs are getting reused"), so an id alone could mark the wrong person.
- **Never a child** (labeled departure): a new captive citizen is an adult (MineColonies' new civilians start with
  `isChild = false`, `CitizenData.java:141`, and `initForNewCivilian` does not change it), a child's mark is dropped
  (`CaptiveCitizensTest#theRealWorldWins`), and a child born in the colony is free.
- **No courtship, romance or marriage**: each check clears a captive's MineColonies partner on both sides
  (`ICitizenData#setPartner(0)`, as MineColonies' own `RelationshipRewardTemplate` parts a couple). Colony Relations
  0.5.0 refuses romance to a citizen another mod reports as unfree (IMC `romance_veto`, a `BiPredicate<IColony,
  Integer>`; Colony Nations sends it when Colony Relations is loaded): rule 1b of its `RomanceGate`, right after the
  child rule and before any setting, so romance stats, romantic states and marriage are all refused, and the gate's
  re-check on every read parts a couple. Not stopped: MineColonies' own births may still pick a captive as a parent
  (`ReproductionManager#trySpawnChild` has no hook; R-G28).
- **No office**: a captive cannot be appointed to a council seat and is not offered on the appointment page.

### 25.3 Work (only where the model documents it)

```
jobs     = the government data's captiveLabor.jobs (Jarldom farmer, Pharaonic Throne farmer, Polis miner); none when
           the model documents no captive labour or enableCaptiveLabor is off
each check: a guard job, or any job not in `jobs`, is taken away (IAssignsCitizen#removeCitizen);
            a jobless captive is put into a built building of one of `jobs` that has room (IAssignsJob#assignCitizen)
skills   = each skill at most max(1, floor(0.5 x the colony's free adults' average of that skill))
```

The skill cap is how "work below free citizens' efficiency" reaches real citizens (in simulated towns it is the 0.5
rate of 23.3). The validator checks that `jobs` are the MineColonies job ids of the work (farm: `farmer`, mine:
`miner`, build: `builder`; `ModJobs.java` lines 13-17). MineColonies hires jobless adults by itself every 500 ticks,
so a captive without a documented job (a Monarchy's, or a Jarldom's when every farm is full) may be hired into any job,
a guard tower included, and is taken off it at the next check, up to 2 seconds later (R-G28).
Worked example [CaptiveCitizensTest]: free adults average 12 in a skill: a captive keeps at most 6; average 13.9: 6.

### 25.4 Leaving

| What happened | Real citizens |
|---|---|
| Ransom, exchange, release, flight, revolt (the count of a home falls) | that many leave the colony, newest first (removed, never killed) |
| Manumission (Jarldom S7) | those living as citizens stay where they are, now free (their town's population + 1 each); the rest join the largest simulated town as before |
| The capital moves, captives or `realCitizens` are switched off | all leave; they arrive at the new site when it is a real colony |
| A captive citizen died or was removed | the count of that home falls by one (real wins) |
| The settlement became a ruin or lost its colony | the marks are dropped; the count stays (held abstractly) |

Worked examples [CaptiveCitizensTest]: 3 living, 2 ransomed: the two newest leave; a Jarldom frees 3 of whom 2 live in
its capital of 20: the capital counts 22 and one joins the largest simulated town.

### 25.5 What players see

- The Captives page adds "N of them live in <capital> as citizens with captive status ..." or that they are held as
  a count.
- In the colony they are ordinary-looking citizens; Colony Relations shows no romance options for them.
- Config `government.captives.realCitizens` (true). Off: captives stay a count and captive citizens leave.
- GameTest `GovernmentGameTests` (step "real captives"): 2 captives arrive as adults with no partner and no
  undocumented job, the romance veto names them and no free citizen, a second check changes nothing, and a release
  sends them away.

### 25.6 The franchise

Popular Support of a player faction (section 12) is now the mean happiness of the citizens in its franchise, per
loaded colony (each citizen's `ICitizenHappinessHandler#getHappiness`, the values MineColonies averages for
`getOverallHappiness`), times 10, averaged over colonies; 50 when none counts.

```
counts(citizen) = adult and not a captive, and, with polisFranchise = HISTORICAL in a Polis, a man
```

- Default `government.polisFranchise = ALL_ADULTS`: every adult citizen who is not a captive (spec default; a
  labeled departure for the Polis). Children never count (before part 3 they did, through
  `getOverallHappiness`). Captives never count: they are not citizens of the faction that holds them (D-G24).
- `HISTORICAL`: a Polis counts adult men only, as the Athenian Assembly was "the body of male citizens 18 years of
  age or over" (Historical Basis section 6, S8). Foreigners (metics) have no in-game counterpart. Other governments
  have no documented franchise in this mod and are unchanged.
- `FranchiseTest` is the validator rule of deliverable 9 "Franchise defaults to all adult citizens".

## 26. Content rules, the institution audit and the Mining Free Town's source (Phase 7, part 3b)

Spec 01 deliverable 9 lists six content-validator rules; Phase 7's exit asks that all of them be enforced and R-G3 be
resolved. Part 3b adds the last two rules, checks every institution against the code, and replaces the thesis that
the Mining Free Town's mechanics rested on. Version 0.24.0-government7d.

| Rule (spec 01 deliverable 9) | Where it is enforced |
|---|---|
| Every institution in a government definition cites a Historical Basis entry for that government's model | `tools/validate_data.py` (`government_checks`), `GovernmentContentTest#everyInstitutionCitesItsGovernmentsHistoricalBasis` (since Phase 0) |
| The jizya appears only on the Sultanate | validator (institutions and government events), `GovernmentContentTest#theJizyaIsOnlyOnTheSultanate`, `SultanateTest` (Phase 7 part 2) |
| No NPC performs a rite involving killing | validator `content_rule_checks` (26.1, new) |
| No person appears as an item or trade listing | validator `content_rule_checks` (26.2, new) |
| Captive status never applies to child citizens and blocks romance mechanics | `CaptiveCitizensTest` (children dropped, never arrive), Colony Relations `RomanceGateTest` (rule 1b), GameTest step `realCaptives` (part 3a, section 25) |
| Franchise defaults to all adult citizens | `FranchiseTest`, config default `government.polisFranchise = ALL_ADULTS` (section 25.6) |

The validator runs in CI before the build (`.github/workflows/colonynations.yml`) and fails the build on any problem.
Both new rules run a self-test first (`content_rule_selftest`): sample texts and item ids that must be caught and
ordinary ones that must pass, so a rule that stops matching fails loudly instead of passing everything.

### 26.1 No NPC performs a rite involving killing

Spec 01 section 1.5 (Holy Lordship): "Any rite involving killing is codex-only (Rule 1)"; the Historical Basis adds
bloodletting (Holy Lordship, "Codex only"). In this mod the codex is the history notes (lang keys ending `.note`,
shown as "History: ..." on the Basis and Events pages). Everything else is something a player sees an NPC say or
do, a choice, a name or a description, and the validator checks it:

```
words(text)  = lower-case runs of letters
fails if  words ∩ RITE_KILLING ≠ ∅                        sacrifice (all forms), immolate (all forms), bloodletting
      or  words ∩ KILLING ≠ ∅  and  words ∩ RITE ≠ ∅       a killing word next to a rite word in the same text
```

The same test runs over every data document (its file name and every identifier in it, lang keys excluded), so an
event choice called `sacrifice_captives` fails even if its text were harmless. Worked examples (self-test):
"The priests sacrifice captives at the temple." fails (rite of killing); "A ritual execution ends the festival."
fails (execution + ritual, festival); "Killings and insults can be settled by payment instead of war." (Jarldom,
Feud Compensation) passes, because no rite word is in it; "People of %1$s are leaving small offerings." passes,
because no killing word is in it. All 3,551 lang values and 288 data files pass.

Labeled limit: a word list cannot read meaning. A text that describes a killing rite without any of these words
would pass; the list is the floor, and each new text still goes through Rule 1 review. The Sultanate's open
succession is resolved without any killing (section 13), and no Java code makes an NPC kill anyone in a rite.

### 26.2 No person appears as an item or trade listing

Spec 01 section 1.5, captive labour limits: "Captives are never items or trade listings." The validator checks:

- every namespaced item id anywhere in the data (today only `trade_goods/*.json` `item`; biome tags `c:` and
  incident ids are not items): its path must not contain a word for a person (slave, captive, thrall, prisoner,
  hostage, servant, serf, villager, citizen, person, people, child, worker, peasant, janissary, recruit, human, man,
  woman, boy, girl, body, corpse, head, skull and plurals; whole words only, so `manuscript` passes) and must not be
  a spawn egg (a creature as an item);
- every trade good: its id, its resource and its name must not name a person;
- every event `give` and `receive` effect (the only effects that move goods between a player and a faction): its
  resource must not name a person.

Captives are counts in `WorldState.captives` and, in a loaded capital, citizens with a mark (sections 23 and 25);
ransom pays emeralds for people, never the other way. The Merchant Republic's documented slave trade (Historical
Basis S8) stays in the codex.

### 26.3 The institution audit

[institution-audit.md](institution-audit.md) checks all 77 institutions in the government data against the code.
Each institution now carries a status in its data (`status`, and `module` for one that waits):

| Status | Count | What it means |
|---|---|---|
| `mechanic` | 28 | A rule of its own: unique policy, succession rule, government event, captives, the Sultanate's institutions |
| `office` | 7 | A council seat with the institution's historical name; the seat's effectiveness drives its ministry |
| `planned` | 33 | Not in play yet; Phase 7 part 3c builds them |
| `waits` | 9 | Needs a later Factions module: 04 (fealty), 06 (ration economy, no internal market, mint, mine wages), 07 (temple exemption, conquest and conversion, communal autonomy), 08 (mitma) |

The Institutions page of the Government tab shows the status after each institution ("in play", "a council seat",
"not in play yet", "comes with the Religion module"), so the page no longer reads as if every description were a
rule. `GovernmentContentTest#everyInstitutionHasAStatusAndTheAuditAgrees` fails when the data and the audit table
disagree (status, module or source), and the generator fails when the status table names an institution the
government does not have. So, of the 77 institutions, 35 act in play today (28 mechanics and 7 seats), 33 are
planned for part 3c and 9 wait for later modules.

### 26.4 R-G3: the Mining Free Town's source

The Mining Free Town's mining freedom, mining court and mine wages cited a law student's diploma thesis (Kutišová
2013, S3). They now cite a published legal-history study, H. Bulín, "Nejstarší kodifikace procesního práva v
Čechách", *Právněhistorické studie* 2 (1956), in Czech (Historical Basis section 11, S5). Bulín documents, for the
code of Wenceslaus II: shares (kuksy) held by mining companies, the search right, grants of mines and "the so-called
mining freedom", the king's income from granted mines (urbura); a mining court of the urburer or his judge with at
least two sworn jurors, who alone find the law; miners working "mostly as wage labourers", who could sue for
withheld wages. Two details are only in the thesis: the urbura's fraction (one-eighth, later one-tenth) and the 32
shares of a mine. They stay labeled "secondary (thesis)", and no mechanic uses them. The unique policy Mining
Freedom, the goal weight for Mineral Wealth and the Mining Free Town's leader lines now cite S5. R-G3 is resolved.

## 27. The 33 institutions that had no rule (Phase 7, part 3c)

Spec 01 section 1.5: "Every government includes the documented institutions of its model as mechanics, harsh ones
included." The audit of part 3b (section 26.3) found 33 institutions in the data with a description and a source but
no rule. Part 3c gives each one a rule, in the pure class `government/Institutions.java`, and flips its status to
`mechanic` in `tools/textgen/government.py` and in [institution-audit.md](institution-audit.md). Divine Kingship (a
mechanic since Phase 2) also gains the battle rule its description promised. Version 0.25.0-government7e.

What each institution was, and its source, is in the Historical Basis (the source column below is that government's
label there). **Every number in this section is game balance**, chosen to be felt but smaller than a policy (policies
move a target by 5 to 10). Where the rule is a simplification of the institution, the last column says so.

A rule belongs to the institution id in the government data, not to the government: `Institutions.has(content, n,
id)` is true while the faction's government lists the institution (and its status is not `waits`), so a reform that
changes the government changes the rules with it. Each id appears in exactly one government (`InstitutionsTest`).

### 27.1 The rules

| Government | Institution (source) | Rule | Who | Labeled simplification |
|---|---|---|---|---|
| Monarchy | royal_progress (S1) | Every 30 days (staggered by faction id) the ruler visits the simulated town with the lowest morale: its morale +10, Legitimacy +1 | AI | A town's morale stands for the spec's "Stability rises" (towns have morale, factions have Stability) |
| Monarchy | baronial_council (S6) | Heavy Taxes and Conscription always go to the council vote, whatever Authority | all | Only the two policies that raise levies or taxes |
| Monarchy | demesne_labour (S5) | Capital output +5% | simulated towns | The tenants are not counted; the demesne is a share of output |
| Jarldom | retinue (S3) | War strength x1.1 while the capital is fed, x0.9 while it is in famine | all | Pay is not modelled (the Hall's Loyalty to pay waits for module 06's wages) |
| Jarldom | ship_levy (S2) | War strength +5% per coastal or island settlement, at most +20% | all | No ships exist in play; the Viking-Age date stays labeled as debated |
| Jarldom | skald (S4) | Legitimacy target +2 x E(spiritual seat); Influence +0.1 x E a day | all | |
| Jarldom | feud_compensation (S5) | On review days a grievance over a border dispute, an insult or a raid between two AI factions at peace is settled: the offender pays 10 emeralds (if it can), the grievance ends, opinion +5 for 30 days | AI pairs | Players keep their own tools (peace, tribute) |
| Shogunate | rice_assessment (S2) | Each town's share of war strength x clamp(0.5 + 0.5 x food made / food needed, 0.75, 1.25) | all | Taxes are not assessed per domain (module 06 has none yet) |
| Shogunate | closed_ports (S5) | An AI Shogunate trades only with a faction that holds a trade agreement with it; otherwise trade is refused as under an embargo | AI | One rule for all foreigners; the designated partners are "holders of a trade agreement" |
| Shogunate | status_order (S6) | Stability target +2; war strength x1.05 | all | Warriors are not separate citizens, so their bar from trade and land is not modelled |
| Pharaonic Throne | nome_governors (S3) | A simulated town in famine gets food from the capital: min(25% of the capital's stock, 3 days of the town's need) | AI | |
| Pharaonic Throne | flood_measure (S4) | River towns' output + the year's flood, uniform in [-15%, +15%], one number per faction per 120-day year | simulated towns | A game year is 120 days |
| Sapa Empire | storehouse_network (S1) | As nome governors, from the best-stocked town that is not itself in famine | AI | |
| Sapa Empire | relay_runners (S1) | Envoys to the faction travel as on a trade road: speed x1.5, risk x0.25 (a better road stays better) | all | Messages other than envoys have no travel time |
| Sapa Empire | quipu_keeper (S3) | Food use -5% | simulated towns | Better accounts stand for less waste |
| Sapa Empire | inspectors (S2) | Authority target +2; the corruption scandal event is half as likely | all | |
| Polis | assembly (S1) | An AI Polis whose Popular Support is below 40 declares no war (war review) and signs no treaty (refusal reason `assembly`) | AI | Peace is not put to the vote, so a war can always end |
| Polis | sortition (S1) | AI councillors' skills are drawn from 5..95 instead of 15..75 | AI | |
| Polis | metics (S6) | Growth +10% in simulated towns; AI factions collect 0.002 emeralds a person a day | simulated towns / AI | Metics are not separate people; the tax is a share of the whole town |
| Merchant Republic | great_council (S1) | No decree: every policy and every reform goes to the council vote | all | |
| Merchant Republic | council_of_ten (S3) | Stability target +2; when an AI faction's crisis would start a rising, half of the time the plot is uncovered instead (no rising, 60-day cooldown, history line) | all / AI | Counter-espionage has no system to act on |
| Merchant Republic | arsenal (S4) | Building +10% | simulated towns | No ships exist in play, so the shipyard is building speed |
| Merchant Republic | hired_companies (S6) | An AI faction at war pays 0.5 emeralds a day; on a day the pay is met (or the day after) its war strength is x1.2 | AI | |
| Clan Chiefdom | brehon_judges (S2) | As feud compensation | AI pairs | Tension comes with module 04; until then the settlement raises opinion |
| Clan Chiefdom | poet (S4) | Legitimacy target +2 x E(spiritual seat); while at war, each enemy's Legitimacy target -2 (satire, a lasting effect renewed daily) | all | |
| Clan Chiefdom | cattle_wealth (S4) | On review days, chance 0.25 for each Unfriendly or Hostile AI neighbour at peace of a cattle raid: min(20, 10% of their capital's food) moves to the raider's capital, opinion -5 for 30 days, and the victim gains a raid grievance (`incident:raid_blamed`) | AI pairs | Herds are not counted apart from food |
| Holy Lordship | divine_kingship (S1) | While the king rules (not Council Rule), Legitimacy +3 for each battle won, -3 for each battle lost | all | |
| Holy Lordship | subordinate_lords (S4) | Morale +5 in every town but the capital; Authority target -3 | simulated towns / all | The lords are not people in play |
| Ecclesiastical Principality | church_estates (S4) | Capital output +5% | simulated towns | The estates are a share of output |
| Ecclesiastical Principality | almonry (S3) | Morale +5 in a town in famine or below morale 40 | simulated towns | Alms do not move food |
| Mining Free Town | mining_court (S5) | Stability target +2 while Mining Freedom is adopted | all | |
| Mining Free Town | ore_depletion (S1) | Output -1% for every 30 days since the government began or since the last drainage works, at most -15%; the `mines_flood` event's answer `drainage_works` has the new choice-only effect `drain`, which starts the count again | simulated towns | |
| Military Order State | commanderies (S1) | A town's own building defence x1.25 | simulated towns | |
| Sultanate | timar (S5) | Output -5% in every town but the capital (its revenues go to the cavalry); those towns' war strength x1.1 | simulated towns / all | |

"All" means player factions too. Rules on simulated towns act only where Colony Nations runs the abstract economy
(`WorldSim`); a player's colonies are MineColonies colonies and are not changed. "AI" rules run in
`Institutions.day`, which returns early for a player faction after the satire rule.

### 27.2 Where the rules act

| Hook | Rules |
|---|---|
| `GovStats.target` + `Institutions.stat` | skald, poet (Legitimacy); status order, Council of Ten, mining court (Stability); inspectors, subordinate lords (Authority) |
| `GovStats.influencePerDay(content, Nation)` + `Institutions.influence` | skald (also shown on the Policies page) |
| `Policies.approval(content, n, policy)` + `Institutions.decreeAllowed` | baronial council, Great Council (policies in `Policies.adopt`, reforms in `Reforms.vote`, both pages of the Government tab) |
| `Ministries.aiEffectiveness` | sortition (`aiSkills(seed, ministry, name, 5, 95)`) |
| `WorldSim.catchUp` + `Institutions.town` | production (demesne labour, church estates, timar, flood, ore depletion), build (arsenal), consumption (quipu-keeper), growth (metics, new fourth field of `Economy.Mods`), morale (subordinate lords, almonry), defence (commanderies) |
| `Wars.strength` | per town `Institutions.power` (rice assessment, timar); whole host `Institutions.war` (retinue, ship levy, status order, hired companies) |
| `Wars` battle | `Institutions.battle` (Divine Kingship) |
| `Wars.review`, `ProposalEvaluator.evaluate` | assembly (no war, no treaty; reason `colonynations.reason.assembly`) |
| `Reforms.day` | Council of Ten |
| `GovEvents.candidates`, `GovEvents.apply` | inspectors (weight x0.5), effect `drain` (ore depletion) |
| `Envoys.send` | relay runners (`Institutions.relay(route)`) |
| `TradeService.terms`, `personTerms` | closed ports (counted as an embargo; the refusal text now names both) |
| `GovernmentDay.run` -> `Institutions.day` | satire, royal progress, famine relief, hired companies' pay, metics' tax, compensation, cattle raids |

New saved fields (additive, older saves get the defaults): `GovState.companiesPaidDay` and `GovState.drainedDay`
(both -1). New history type `institution` (a = royal_progress, council_of_ten, cattle_wealth or compensation; b = the
other town or faction). The Institutions page shows each rule under its institution ("In play: ...", lang
`colonynations.institution.effect.<id>`, from `tools/textgen/institutions.py`), and a Monarchy's or Merchant
Republic's Policies page says which policies its council always votes on. Config `government.institutions.enabled`
(default true) switches every rule of this section off; the Institutions page then says "switched off in the config".

### 27.3 Worked examples (`InstitutionsTest`, 19 tests)

- Skald with the spiritual seat's E = 1.2: Legitimacy target +2.4, Influence +0.12 a day.
- A Monarchy at Authority 90: Light Taxes decreed (approval 1); Heavy Taxes and Conscription voted, approval
  0.5 + (50 - 50)/100 + (50 - 50)/200 = 0.5; a reform decreed. A Merchant Republic at Authority 90 votes on all.
- Rice assessment: food made 6 for a need of 4 (surplus 2): 0.5 + 0.5 x 6/4 = 1.25; made 2: 0.75; made 3: 0.875.
- Jarldom, fed capital, 2 coastal or island towns: 1.1 x 1.10 = 1.21; 7 such towns: 1.1 x 1.20 = 1.32; capital in
  famine: 0.9 x 1.20 = 1.08.
- Hired companies with 1 emerald: paid day 100 (0.5 left) and 101 (0 left), unpaid on 102, so x1.2 on days 100 to
  102 and x1 from day 103.
- Ore depletion from day 0: day 95 is 3 steps of 30 days, output -3%; day 3000, -15%; drainage works on day 300,
  then 0 on day 310 and -1% on day 330.
- Nome governors: the capital holds 40 food, a famished town needs 4 a day: min(10, 12) = 10 moves. Storehouses:
  the best-stocked town holds 200: min(50, 12) = 12 moves.
- Feud compensation: an insult grievance and a conquest claim against an offender with 15 emeralds: the insult is
  settled (10 paid, 5 left, opinion +5), the conquest claim stays; a later raid grievance stays because 5 < 10.
- Cattle raid on a capital with 300 food: min(20, 30) = 20 moves; about one Hostile neighbour in four is raided on a
  review day (40 trials, between 4 and 19).
- Council of Ten at Stability 10, Legitimacy 20: crisis chance 0.75; of the crises, about half (within 0.08 over 400
  trials) are uncovered.
- Relay runners: 900 blocks at 100 blocks a day take 9 days, to a Sapa Empire 6.

### 27.4 Soak

The 200-day soak (`FactionSoakTest#twoHundredDaysWithTenAiFactionsAndGovernmentEvents`, 10 AI factions, 3 seeds)
now reports what the daily rules did: 120 compensations (54, 38, 28) and 13 cattle raids (9, 3, 1); no famine, so no
relief; no Monarchy in the soak, so no royal progress. Compared with `main` before part 3c (same seeds): wars declared 2
(was 3), treaties formed 108 (was 107), lowest Stability 47.0 (was 46.9), events 98 (same), worst day 15.1 ms (was
13.8). Compensation settles many small grievances; that is the institution's documented purpose, and it may be
why one fewer war started (R-G30).
