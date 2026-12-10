# Religion (spec 07): as-built notes

Moved here word for word from `.claude/rules/factions.md` on 2026-12-10 so they are no longer attached to every
session that opens a Colony Nations file. Read this file before you change this module. Add new notes for this
module at the end of this file, oldest first, one bullet per phase or decision.

- Religion (spec 07) Phase 0 (docs only, version unchanged; cloud thread "Build Religion faction module", branch
  `claude/project-thread-f56kkx`): `mods-src/colonynations/docs/religion/` (ground-truth: MineColonies has no religious
  hut or job, no API for a new citizen activity, jar style packs cannot add to other packs; design with conversion,
  devotion, Stability, custom, friction formulas and worked examples; roadmap 0, 1, 2a, 2b, 3, 4, 5a, 5b; risks
  R-R1..R-R21, decisions D-R1..D-R22) and Historical Basis section 20 in its own file `docs/religion/historical-basis.md`
  (nine traditions, F1-F246; stub `basis-religion` in the government file). Sources corrected the spec: Clan Chiefdom is
  Latin Christianity (Gaelic Irish church), Jarldom's period spans the conversion (c. 995-1000), Inca is an ethnic core
  with an imposed state cult, Shogunate sent no missionaries, Ottoman Islam had no missionary office (dervishes as a
  reading), Mining Free Town had two confessions (Catholic, Utraquist). Open for Scott: D-R1 (a Mixin so citizens walk
  to services; default no Mixin: clergy AI, MineColonies' pause, leisure controller).
- Religion Phase 1 (0.42.0-religion1; religion design section 12): data `traditions/` (nine) from
  `tools/textgen/religion.py`, schema `tradition.schema.json`, `data/TraditionDef` in `Content.traditions`, validator
  `religion_checks` (anchors and F ids of section 20, one state religion per government, missionary/apostle only for
  universalizing or mixed traditions, scripture heuristic). Pure `religion/` (`Religion` settings, policies' k and
  defaults, `minority` hook; `Devotion`; `Composition`; `ReligionDay`; `ReligionRecord` in `WorldState.religion`,
  version 1, schema stays 2). `core/ReligionService` runs at dawn between governments and power; real colonies' citizens
  by UUID (children take a parent's tradition by name via `ICitizenData#getParents()`; captives keep their home
  religion, not counted). Stability term clamp(25 (share - 0.8), -10, 5), a loss times k, in `GovState.religion`, added
  by `GovStats.target`. Sultanate: `protectedPeople` reads the counted non-Muslims (group `other`, start =
  `protectedShare`, D-R24); Mining Free Town starts 30% Utraquist. Config `religion` (`enabled`, `genericLabels`,
  `stabilityEnabled`, `devotionRate`, `startUtraquistShare`, `playerDefault`); API `stateReligion`,
  `religiousComposition`, `factionReligiousComposition`, `devotion`, `citizenFaith`; `StateReligionChangedEvent`; panel
  row "State religion"; `/colonynations religion faction|town|citizens|now|set`. Tests `TraditionsContentTest` (4),
  `ReligionTest` (10), pure suite 520/520; GameTests `ReligionGameTests` (batch `colonynations_religion`, X 280000).
  New D-R23..D-R25, R-R22, R-R23; R-R21 resolved. Merged as PR #66 (merge 6005b85, CI green, 23/23 GameTests).
- Religion D-R1 (Scott, decision card 2026-12-07 03:41 UTC, "Add one Mixin for services"): one Mixin into MineColonies'
  citizen AI so citizens walk to the temple at service and festival times; built in Phase 2b; with D-T1's two Xaero
  Mixins it is the third and last allowed without asking again.
- Religion Phase 2a part 1 (0.44.0-religion2a; religion design section 13): temple hut `colonynations:blockhuttemple`,
  building `colonynations:cn_temple` (`clergy/BuildingTemple`, max level 5, own block-entity type), job
  `colonynations:clergy` (`JobClergy`, `EntityAIClergy`), worker module `ClergyModules.CLERGY_WORK` (key
  `colonynations_clergy_work`, built inside the building entry supplier so runtime ids match), workers 1,1,2,2,3.
  Pure `religion/Temples`; `ReligionDay.Temple` coverage (real: `ReligionService.temples`; simulated: building records
  `cn_temple`), state religion only (D-R26). 55 generated blueprints in five jar packs "Colony Nations Temples: <Theme>"
  (`tools/blueprints/gen_temples.py`, CI `--check`); D-R27 sizes/materials are game choices; R-R24 not seen in game.
  `TemplesTest` (4); GameTests temple hires clergy, 55 blueprints load. Spec 08's Great Temple extends `BuildingTemple`
  and reuses the clergy job.
- Religion Phase 2a part 2 (same build and PR #69; design section 14): AI towns plan `cn_temple`
  (`building_profiles/cn_temple.json` from `religion.py`, D-R30; `BuildPlanner` skips it unless `Temples.plannable`),
  build it from the temple packs (`Materializer.templeBlueprint`, used by `Construction` too) and staff it by
  MineColonies' auto-hiring. Titles via `Temples.clergyTitle` on the panel and in `religion town`; MineColonies' windows
  keep "Clergy" (D-R29). `gen_temples.py --check` only scans `temples_*` (Outposts owns `walls/`). Merged as PR #69
  (merge dbe21c1, CI green, 26/26 GameTests).
- Religion Phase 2b part 1 (0.49.0-religion2b1; religion design section 15): 25 customs (`customs/`, Rule 9, sourced
  F ids, pilgrimages wait for 5a) on a 120-day year (`religion.yearDays`); pure `religion/Customs` (calendar, m = 0.5 +
  D/100, paid shares, `Overlap` with festival_calendar/almonry/church_estates: larger applies, `townMods` read by
  `WorldSim`). `ReligionDay` for AI factions only (D-R32): money through `Treasury` under `Category.RELIGION` (sink
  `treasury`; `treasury_per_50` and `income_share` paid to town purses), `B_customs`, `GovState.religion` stability
  (share term + customs) and legitimacy. `CustomsTest` (9, money conserved). D-R31..D-R33, R-R27..R-R29. Next: part 2
  (D-R1 Mixin, happiness modifier, relief, leisure, `temple_exemption`, player factions, deadlock GameTest).
- Religion Phase 2b part 2 (0.52.0-religion2b2, PR #76 merged b06c3cd, CI green, 34/34 GameTests; religion design section 16): the D-R1 Mixin is built
  (`mixin/citizen/CitizenAIServiceMixin` on MineColonies' `CitizenAI` constructor and `calculateNextState()` RETURN;
  config `colonynations.citizen.mixins.json`, not required, marker `ServiceKeeper.Hooked`). Citizens chosen by
  `religion/Services` (pure) walk to the nearest temple or the Town Hall (`clergy/EntityAIService`) instead of work or
  idle during a custom's hours; `core/ServiceKeeper` (minute tick from `NationsService`) puts happiness modifier
  `colonynations_religion` (weight 2, factor 1 + 4 h, relief below 4 until 5, D-R34) on adherents. Player factions keep
  customs (D-R32 ended), purse customs unpaid for them (D-R35); no pause or leisure fallback, no benefit without the
  Mixin (D-R36). `temple_exemption` multiplies a Pharaonic town's levy by 1 - clergy/population. `ServicesTest` (6),
  GameTest `ServiceGameTests` (batch `colonynations_service`, X 286000 Z 50000). R-R30 (MineColonies update risk), R-R31.
  R-R32: a 10-hour festival keeps adherents at the service nearly all day; GameTests that wait on real workers over a day
  pin their colony to no services (`ServiceKeeper.testToday = Map.of(id, Services.Today.NONE)`, null at the end).
- Religion Phase 3 (0.61.0-religion3; religion design section 17): pure `religion/Spread` (p = min(1, base x K x
  (1 - d/100) x C x H x P); K = share x u + border pull, max over foreign factions of 0.5 u sigma e^(-dist/300) within
  `conversionBorderRadius` 600 or across a shared Territory border; policy table design 17.1; one draw over all targets),
  simulated towns by stochastic rounding (converts join at 30), migrants via one line in `faction/Network.migrate`
  (weighted draw). Real citizens (`ReligionDay.convertReal`): free adults with a faith older than today; share weighs town
  1, spouse 3 (`ICitizenData#getPartner`), coworkers 1 (same `getWorkBuilding` position). Config `religion.conversion`,
  `conversionBase` 0.01, `conversionBorderRadius`, `conversionBorderDecay`; `Town.converts` saved. `ConversionTest` (8),
  GameTest `ConversionGameTests` (batch `colonynations_conversion`, X 289000 Z 50000). D-R37, R-R33..R-R36.
- Religion Phase 4a (0.63.0-religion4a; religion design section 18): pure `religion/Missions` (rows by government, ethnic
  never, apostles universalizing only; temple slots; 17 refusals with lang `colonynations.religion.mission.fail.<id>`;
  mission 5 Influence, 30 days, K_m = 1 - 0.5^n; congregation 20 Influence + 10 emeralds, K_g 0.5, needs 10%; channels
  join the pull; a missionary out lowers its temple's coverage; AI review once a day when goal weight x free slots > 1
  within 600 blocks). Saved `ReligionRecord.missions`, `congregations`, `nextId`, `missionsDay`. `ConversionEvent` via
  `Spread.Veto` (per real citizen, per simulated town and day), `CongregationFoundedEvent`. Config `religion.missions*`,
  `congregation*`, `missionReviewDays`, `missionRadius`; admin `religion missions|mission|congregation`. `MissionsTest`
  (10), GameTests `MissionGameTests` (batch `colonynations_mission`, X 292000). D-R38, R-R37..R-R40.
- Religion Phase 4b (0.68.0-religion4b; religion design section 19): pure `religion/Conquests` (taken settlements by
  occupation and cession in `ReligionRecord.conquests`; the occupier's religion and policy decide conversions there;
  `conquest_conversion` 4.0 for 100 days then 2.0, `incorporation` 1.5; risings 0.002 x minority, Stability -5, stop below
  20%; `communal_autonomy` devotion for protected communities >= 10%) and `religion/ReligionPolicies` (allowed per
  government, 25 Influence, `Policies.approval(.., "religion_policy")`, half back + 10-day cooldown on rejection, reset on
  a reform). Occupied towns count as the sender's own for missions. Both institutions `mechanic`. Config
  `religion.conquest`, `conquestDays`, `policyChangeInfluence`; admin `religion conquests|policy`. `ConquestTest` (10).
  D-R39, R-R41..R-R43. Next: 5a.
- Religion Phase 5a part 1 (0.72.0-religion5a; religion design section 20): pure `religion/FaithRelations` (Shared faith
  +10, Religious friction -8 f for pairs in contact by border or mission, pious leader -5 added, f in
  `ReligionRecord.friction` for `ThreatDay.facts`, intent.religion 0.10; treaty value +5 in `Diplomacy.evaluate` and
  `AiDiplomacy.value`; Goals `other_religion`; bloc provider `diplomacy.latent.ext_religious_bloc`; incidents -10 fading
  60 days, kept 120 days, `ReligiousIncidentEvent`). Config `religion.relations`; admin `religion relations`.
  `FrictionTest` (14). D-R40, R-R44..R-R46. Next: 5a part 2.
- Religion Phase 5a part 2 (0.72.0-religion5a; religion design section 21): pure `religion/HolyWars` (casus belli
  `holy_war` in `war.py`, no source; tradition data `holyWar` rows with basis: Latin monarchy, merchant_republic,
  ecclesiastical_principality, military_order_state; Islam sultanate needs `spiritual_seat`; needs a relation, a
  different state religion and an incident in 120 days (both ways) or 30% co-religionists in a target settlement; renewed
  daily, removed when the grounds lapse or the switch is off; run by `ReligionService` after the incidents) and
  `religion/StateReligions` (player reform: `Policies.approval(content, n, null)`, 60 Influence, half back and 30-day
  cooldown when turned down, 20-day transition with -20 in the religion Stability term, Legitimacy -10, policy reset,
  `chosen`; AI Jarldom conversion on the missions review day 0.02, x2 with a Latin mission or congregation). Faction
  history type `religion`. Config `religion.holyWar`, `reform`, `reformInfluence`, `jarldomConversion`; admin `religion
  holywar [<faction>]`, `religion reform <faction> [<tradition>]`. `HolyWarTest` (15; 60 factions 0.75-0.97 ms a day).
  D-R41, R-R45 closed, R-R47..R-R49. Next: 5a part 3 (pilgrimages: message Capitals first; Colony Relations IMC).
- Religion Phase 5a part 3 (0.72.0-religion5a; religion design section 22): pure `religion/Pilgrimages`: static registry
  `registerDestinations(id, Provider)` (`Provider.destinations(WorldState, tradition)` -> `Destination(settlementId,
  factionId, weight)`; agreed with Capitals, keep stable), own provider `colonynations:capital_temple` (capital's highest
  temple >= 3 from `ReligionRecord.Town.temple`, weight 1), a centre must be standing, held by the named faction of that
  state religion; published reach gates `Customs.kept` for customs of kind `pilgrimage` (pilgrimage, ise_pilgrimage,
  eleusis, hajj in `religion.py`, pause 0.02 hours 10); `State.pilgrimageTo` (highest weight, then nearest);
  `ReligionDay.Result.departures` -> news. Config `religion.pilgrimages`; admin `religion pilgrimages`. `PilgrimageTest`
  (9), `CustomsTest` 29 customs. D-R42, R-R50..R-R51.
- Religion 5a part 4 (design 23; same PR): IMC to Colony Relations 0.6.0-faith from `integration/FaithLink`
  (`citizen_faith`, `faith_affinity`, `rite_officiant`); pure `religion/Rites`; tradition data `rites` with cited bases
  (validator + `TraditionsContentTest`, sources F1-F248). Any IMC receiver must use `getIMCStream(Predicate)`: the
  unfiltered stream removes other mods' messages (R-R52). D-R43, R-R53. Merged with PR #89 (fd88312).
- Religion 5b (0.76.0-religion5b; design 24-26): Town Hall Religion page = server rows in `core/ReligionViews` (prefix
  `rel`, dispatched in `DiplomacyService.view` before the diplomacy-off check like `gov`), client `ui/WindowReligion`
  (a `WindowNations`), bookmark `TownHallTabs.REL_TAB_ID` while `NationsConfig.religion()`. Long rows: send one
  translatable row and let `WindowNations.fit` continue it (never `getString()` a translatable on the server). Temple
  tab = `clergy/TempleInfoModule` (no NBT; rows from `core/TempleViews` in `serializeToView`, codec
  `NationsViewPayload.Row.CODEC`) + `ui/TempleInfoModuleView` + `ui/WindowTemple`; producer `ClergyModules.TEMPLE_INFO`
  after `CLERGY_WORK` (runtime ids must match on both sides). Mission/apostle labels use the tradition's own titles
  (`Missions.row(...).title`). `ReligionSoakTest` (200 days, 10 factions) prints `[soak] religion ...`; report
  `docs/religion/soak-report.md`. D-R44, D-R45, R-R54..R-R56. Map layer not built (optional in spec 07).
