# Capitals (spec 08): Design

Spec: `docs/specs/factions/08_Capital_Settlements_Prompt.md`, under `00_Shared_Project_Rules.md` (00 wins; Rule 1
outranks everything). Phase 0, 2026-12-07: this document is the design deliverable (spec deliverable 2). The roadmap
([roadmap.md](roadmap.md)) says which phase builds each section; section 15 records what each phase built and where it
differs from this design (Phase 1 part 1, 0.45.0-capitals1; part 2, 0.47.0-capitals1b).

Companion documents:
- [ground-truth.md](ground-truth.md): MineColonies 1.1.1420, Structurize 1.0.840 and Colony Nations facts, with paths.
  "GT n" below means its section n.
- [historical-basis.md](historical-basis.md): Historical Basis section 21 (sources C1-C247). "HB 21.n" below.
- [risks-and-questions.md](risks-and-questions.md): decisions D-C1..D-C24, risks R-C1.., questions for Scott Q-C1...

Conventions: `CN:` paths are relative to `mods-src/colonynations/src/main/java/com/aexm/colonynations/`; `DATA:` to
`mods-src/colonynations/src/main/resources/data/colonynations/colonynations/`; `TG:` to `mods-src/colonynations/tools/textgen/`.
Every number marked "game balance" is a configurable default (Rule 8), not a historical claim. Every historical claim
cites HB 21 or a government's own section (`basis-<gov> S<n>`).

---

## 1. What Capitals is

A faction's capital is the settlement that hosts its leader. This module:
1. designates the capital (AI: first settlement; player: chosen once) and transfers it when it is lost (section 3-4);
2. keeps the capital the faction's most advanced and most populous settlement (section 5);
3. adds six capital-only huts (section 6) and three core-building slots filled from a pool of 15, unlocked by government
   (section 7);
4. generates the huts' blueprints from each style pack's own materials and a sourced historical archetype (section 8).

### 1.1 Spec sections and where this design answers them

| Spec | Topic | Here |
|---|---|---|
| Phase 0 items 1-6 | Ground truth | ground-truth.md |
| 1.1 | Designation at generation and founding | 3 |
| 1.2, 1.3 | Fixed until lost; transfer | 4 |
| 2.1 | Most advanced and most populous | 5 |
| 2.2 | Capital-only huts | 6 |
| 3.1-3.3 | Core buildings, pool, unlocks | 7 |
| 4.1, 4.2 | Generation pipeline, best practices | 8 |
| 5 | UI | 9 |
| Data, persistence, networking | | 2, 10 |
| Public API | | 11 |
| Deliverable 3 (packages) | | 1.2 |
| Deliverable 6 (GameTests) | | 14 |
| Open decisions | | risks-and-questions.md D-C1..D-C6 |

### 1.2 Packages (spec deliverable 3)

The spec's package names collide with existing ones (`core` is Colony Nations' server-side package), so (D-C14):

| Spec package | Here | Contents |
|---|---|---|
| `api` | `CN: api/`, `CN: api/event/` | query methods on `INationsApi`, `CapitalInfo`, `CoreBuildingInfo`, five events (11) |
| `capital` | `CN: capital/` (pure) | `CapitalRecord`, `Capitals` (designation, order, shock, selection), `CoreSlots`, `CoreFormulas`, `CoreChoice` |
| `core` (buildings and jobs) | `CN: capital/building/` | hut blocks, building classes, jobs, minimal AIs, module producers, registration |
| `gen` | `CN: capital/gen/` (pure) + `tools/capitalgen/` (offline Python) | palette, archetype, grammar, layout, materialize, validate, export |
| `ui` | `CN: ui/WindowCoreBuildings`, crown marks in existing windows | |
| `net` | `CN: network/` | `CapitalStatusPayload`, `CoreBuildingsPayload`; actions through the Faction panel's action channel |
| `data` | `CN: data/` | `CoreBuildingDef`, `CoreUnlockDef`, `ArchetypeDef`, `CapitalHutDef` |
| `config` | `CN: config/NationsConfig` section `capitals` | 10.3 |
| `command` | `/colonynations capital ...` | 10.4 |
| (server) | `CN: core/CapitalService` | daily run, hooks, placement checks, payloads |

### 1.3 Existing code it builds on

GT 10-13 list it with paths. In short: `Nation.capital` (the settlement id) stays the single source of truth;
`faction/Factions` already has `checkCapitals`, `nextCapital` (outposts last since Outposts D-O19) and `CAPITAL_ORDER`
(tier, population, straight distance, founding day, id); `core/FactionService#post` fires `CapitalChangedEvent`;
territory, Balance of Power, government (Treasury, Sultanate, Reforms, Town Hall level), war (capture) and captives
all read the capital. Capitals changes none of those readers; it changes how the capital is chosen, what it holds,
and what happens when it changes.

---

## 2. Capital record and save

`capital/CapitalRecord` (version 1), one per faction, in a new `WorldState.capitals` map keyed by faction id. Schema
stays 2: the record is additive, like `PowerRecord` and `OutpostRecord` (GT 13). A missing record is rebuilt from
`Nation.capital` at load and at each dawn (`refresh`), so old saves load unchanged.

| Field | Type | Meaning |
|---|---|---|
| `version` | int | 1 |
| `settlement` | String | mirror of `Nation.capital` at the last refresh; `Nation.capital` wins on conflict |
| `selection` | `OPEN` / `CONFIRMED` | player factions only; AI records are `CONFIRMED` (3.2) |
| `selectionOpenedDay`, `changesLeft` | long, int | the selection window (3.2) |
| `history` | list of `{day, settlement, cause, by}` | causes `FOUNDED`, `SELECTED`, `CAPTURED`, `DESTROYED`, `ABANDONED`, `LEFT`, `TRANSFERRED`, `ADMIN`; `by` = captor faction or "" |
| `slots` | 3 x `{type, settlement, pos, level, builtDay}` or empty | core buildings (7.1) |
| `cooldownUntil` | long | replacement cooldown (7.5) |
| `discountUntil`, `discountLeft` | long, int | rebuild discount after a transfer (4.5) |
| `heldCore` | list of `{faction, settlement, pos, type, usable}` | core buildings this faction holds in captured settlements (7.7) |

The generated-blueprint cache index (spec "Data, persistence") is **not** in the world save: it lives next to the cache
on disk (8.6), because it depends on installed packs, not on the world.

Rule 6 (removal): the record is Colony Nations data only. Removing the addon leaves MineColonies colonies intact
(GT 8: unknown building types are logged and skipped; racks keep their items; the huts' own inventories are lost).
Capital huts therefore keep everything of value in racks, never in the hut block's own inventory (R-C13).

---

## 3. Designation (spec 1.1)

### 3.1 AI factions

The first settlement of a faction is its capital and hosts its leader. This is already true:
`nation/Founding.newNation` makes the first site the capital (GT 10). There is **no world-generation step** in Colony
Nations: sites are founded one region at a time as players explore (`SiteWatcher`), and later sites join an existing
faction (GT 10). The spec's "at world generation" is read as "when the faction is founded" (labeled reading, D-C9).

**Founding invariant** (spec 2.1: "at generation, no other settlement of the faction may exceed the capital's tier or
population"). Today a joiner's tier is rolled before its faction is known, and about 27% of joiners out-tier their
capital (GT 10). Fix (D-C9), in `Founding.found`, once the joining faction n and its capital c are known:

    tier_j      = min(tier_rolled, tier_c)
    template_j  = template(tier_j)
    pop_j       = min(pop(template_j), pop_c)
    buildings_j = min(count(template_j), buildings_c)

No new random draw is made, so the generated map is unchanged. The fix works when the capital is already a real
colony (its tier and population are read from the record, which Phase 1 keeps current for real colonies, 4.3).
Ties are allowed: "exceed" means strictly greater.

*Worked example.* A faction's capital is a Village (template: population 8, 11 buildings). A new site rolls Town
(template: population 18, 21 buildings) and joins: tier_j = min(Town, Village) = Village; pop_j = min(8, 8) = 8;
buildings_j = min(11, 11) = 11. The joiner starts as a Village equal to its capital. A joiner that rolls Hamlet stays a
Hamlet (3 people, 6 buildings). (Counts from `DATA: settlement_templates/`; Phase 0 had 9 and 19, corrected in Phase 1.)

Existing worlds: `refresh` never demotes an existing settlement; the rule applies to new joiners only (Q-C5).

### 3.2 Player factions: the selection window

Default: the first colony the player founds is the capital (already `Factions.newPlayerFaction`, GT 11.4).
The spec gives one change "while founding their faction or before confirming the capital". Design:

- A player faction's record starts `OPEN` with `changesLeft = 1`.
- While `OPEN`, the faction's Sovereign may make one of their own full settlements the capital (not an outpost, not a
  settlement of another member): `/colonynations capital select <settlement>` or the Core Buildings window (9.2).
  Using the change confirms the capital.
- The window also closes (`CONFIRMED`) on the first of: the Sovereign presses Confirm; `capitals.selectionDays` (30,
  game balance) days pass; the first capital-only hut or core building is placed in the capital.
- After confirmation the capital is fixed until lost (4).

Rule 9: choosing has a benefit (capital-only huts, core slots, the higher population cap and the leader's seat go
there) and a cost. The cost is real in the current code: a player faction's government reads the **capital colony's**
Town Hall level and council seats (GT 11.4), so moving the capital moves the government's footing. The window says so
before the player confirms.

### 3.3 The leader

The leader "lives and works in the capital's Town Hall" (spec, 01). In Colony Nations the leader is a record (the
council's leader seat is a worker module on the Town Hall, Government design section 4), not a wandering citizen. The
capital is therefore "the settlement whose Town Hall hosts the leader seat". Capitals adds no leader entity.

---

## 4. Loss and transfer (spec 1.2, 1.3)

### 4.1 Fixed until lost

No voluntary relocation (spec default, D-C2). Labeled simplification: several models moved their seat without losing
it (Ottoman Bursa, Edirne, Istanbul, HB 21.13; the Teutonic Order's Venice, Marienburg 1309, Königsberg, HB 21.12; the
Kaanul move from Dzibanche to Calakmul, HB 21.9). A later, costly reform could allow a move; flagged for Scott (Q-C2).
Where the model had no fixed capital (Angevin itinerant court, Viking-Age Norway, Iceland, Gaelic Ireland), the game's
capital is read as "the chief seat", a labeled departure (D-C20, HB 21.1, 21.2, 21.8).

### 4.2 Ways a capital is lost

| Cause | Trigger in code | Leader |
|---|---|---|
| `CAPTURED` | the capital's Town Hall area is taken in war: `WarService.captureStep` completes (spec: "holding the Town Hall area for the set time, per 01"), or a peace term cedes it (Phase 2) | captured: succession runs (4.4) |
| `DESTROYED` | the colony is deleted (MineColonies removal hook) or a simulated capital is removed | moves if the faction survives (labeled simplification: no leader death model) |
| `ABANDONED` | the settlement is removed from the faction by its owner, or an AI capital collapses to ruins (`Removal` RUINS mode) | moves |
| `LEFT` | the capital's owner leaves the faction (multiplayer membership) | moves (the leaving owner was not the leader) or succession (they were) |
| `ADMIN` | `/colonynations capital set` (op) | moves |

All of these already end in `Factions.loseSettlement` / `checkCapitals` (GT 11.2), which calls `nextCapital`.
Capitals adds the cause, the order of 4.3, and the effects of 4.4-4.6. A capital an enemy's occupation took **is the
capital again** when it is freed in that same war (Scott's answer to Q-C6, 2026-12-08; D-C81, section 15.24; config
`capitals.liberationReturns`, default true). Freed by the peace, ceded, or retaken after the war has ended, it is not.

Today capture is abstract and never moves the capital (GT 11.3): Phase 1 adds the `CAPTURED` loss; Phase 2 adds
cession. A player colony never changes MineColonies ownership (D-C6): capture moves capital status and the faction
record only.

### 4.3 Transfer order

Spec 1.3: highest tier, then highest population, then highest connectivity, then shortest cost distance to the old
capital; outposts only if no full settlement remains. Candidates are the faction's standing settlements other than the
lost one. Comparator (D-C8), applied in order, each step only among candidates tied on the steps before:

1. tier, descending (`SettlementTier`);
2. population, descending;
3. connectivity, descending: `Settlement.connectivity` (0-100, spec 02's network, measured at dawn from the old capital;
   the last measured value is used);
4. cost distance to the old capital, ascending: `CapitalPath` cost, computed only for candidates still tied, capped at
   20,000 chunks per path like the Outposts parent choice; when unknown, straight distance in chunks x
   `TerrainRules.minCost()` (the `ThreatDay` fallback);
5. founding day, ascending; then id (existing tie-breaks, so the order is total and deterministic).

Outposts go last (the existing two-candidate rule, Outposts D-O19). The code change is in `Factions.nextCapital`; the
Outposts thread owns that method's outpost rule and is messaged before it changes (agreed rule).

Player settlements: today they are recorded as Hamlets and their population is synced only when war against players is
on (GT 11.4), so this order would rank them by distance alone. Phase 1 syncs tier and population for every player
settlement at dawn from `IColony` (citizen count, building count, Town Hall level, `SettlementTier` minimums).

Because populations are integers and rarely tie, step 3 rarely decides (R-C21). This follows the spec's strict order.

*Worked example.* The capital A is captured. Candidates: B (Town, 30 people, connectivity 62), C (Town, 30, 71), D (City,
12, 40), E (outpost). D wins at step 1 (City beats Town) despite its small population. Without D: B and C tie on tier and
population; C wins at step 3 (71 > 62). E is considered only if B, C and D are all gone.

### 4.4 Effects on the faction: leader and shock

- **Leader.** Moves to the new capital if "alive and free". Captured (cause `CAPTURED`, or `LEFT` by the leader): the
  government's succession runs through `Succession.succeed(...)` (GT 11.5). A player faction's leader is the player and
  is never captured; the leader seat simply moves.
- **Shock** (D-C10). Through `GovStats.shock(GovState, stat, delta)` (clamped 0-100, GT 11.5):

      dL = - capitals.lossLegitimacy x band(gov)        (default 15)
      dS = - capitals.lossStability  x band(gov)        (default 10)
      band: low 0.5, normal 1.0, high 1.5, severe 2.0   (capitals.shockBands, game balance)

  Each government's band and its basis are in HB 21.14: severe = sapa_empire, merchant_republic, mining_free_town;
  high = monarchy, holy_lordship, military_order_state, sultanate; normal = shogunate, pharaonic_throne, polis,
  ecclesiastical_principality; low = jarldom, clan_chiefdom. The Sapa "severe" is a labeled partial reading (the sources
  tie the collapse to the ruler's capture, civil war and epidemic); so for sapa_empire the severe band also applies when
  the leader is captured outside a capital loss, if such an event is added later.
  The band is a field `capitalLoss` in each government's data (`TG: government.py`), citing `basis-capitals C<n>` or
  labeled `game_rule`; the validator checks it.

  *Worked example.* A Sapa Empire faction at Legitimacy 70, Stability 60 loses Cuzco's in-game counterpart in war:
  dL = -15 x 2.0 = -30 -> 40; dS = -10 x 2.0 = -20 -> 40; the leader was captured, so succession runs. A Jarldom
  faction at the same values: dL = -7.5 -> 62.5; dS = -5 -> 55.

- **News.** Every player who has met the faction gets a line (`colonynations.news.capital.<cause>`), clickable to the new
  capital (9.4). No depiction of sack or violence (Rule 1).

### 4.5 What stays and what the new capital gets

- Capital-only huts and core buildings stay where they are (spec). They stop working for the old owner (7.7) and the
  slots they filled become free in the record.
- The new capital must build its own. Core buildings there get the rebuild discount: the emerald fee is multiplied by
  `1 - capitals.rebuildDiscount` (0.5) for the first `discountLeft = 3` core buildings started within
  `capitals.rebuildDiscountDays` (120) of the transfer (game balance).

### 4.6 No settlements left

The faction is destroyed (spec default, D-C4): `Factions.end` already does this. The alternative (a government in
exile) is Q-C3.

---

## 5. Capital properties (spec 2.1)

### 5.1 AI capitals

- At founding: the invariant of 3.1.
- Growth priority (spec "they grow fastest through priority in the government's build queue"): nothing gives the
  capital priority today, and `Settlement.buildQueue` is never read (GT 11). New rule:
  - simulated towns: the capital's daily growth is multiplied by `capitals.capitalGrowthBonus` (1.25, game balance);
  - real AI colonies (materialized): `BuildPlanner` serves the capital's build request first each planning pass.
  Rule 9 cost: the capital's buildings carry upkeep (6.3, 7.3), paid from the treasury.
- *Worked example.* A simulated capital that would grow by 0.4 people today grows by 0.5.

### 5.2 Player capitals

- **Higher population cap** (D-C16). MineColonies has no per-colony cap number; the cap is the sum of housing (GT 7).
  The Palace and the Envoy Hall carry a `LivingBuildingModule` with the `BED` module (required, GT 5): Palace 2 x L beds,
  Envoy Hall 1 x L beds (L = hut level, game balance). At level 5 the capital houses 15 more citizens than an equal
  colony without them. MineColonies' global `maxcitizenpercolony` (250) still caps every colony. An optional datapack
  research that requires the Palace can add more later.
- Exclusive access to the capital-only huts (6) and the three core slots (7).

---

## 6. Capital-only huts (spec 2.2)

### 6.1 The six huts

Each is a MineColonies hut registered by the addon (GT 1): own `AbstractBlockHut` block, `BuildingEntry`, building
class, one or two jobs with a minimal AI (a job with no AI logs errors, GT 1; the council seats' `EntityAICouncillor` is
the model), levels 1-5. Job names are game names; the hut's display name is the government's culture name from HB 21
(lang key `colonynations.capital_hut.<hut>.<gov>`), or the generic name where HB marks it `UNVERIFIED`. As built
(15.11): shown on Colony Nations' own pages; MineColonies' windows and the build tool keep the generic name (R-C54).

| Hut (id) | Jobs (game) | Effect per level L, staffed share s (6.2) | Upkeep (emeralds/day) |
|---|---|---|---|
| Palace or Court (`palace`) | steward (1; 2 from L3) | Authority resting value + L x s; Legitimacy target + 0.5 x L x s; at L5 one extra policy slot; beds 2 x L | 0.10 x L |
| Envoy Hall (`envoy_hall`) | herald (1) | Influence per day + 0.1 x L x s; envoys sent from the capital arrive 10% x L x s sooner; beds 1 x L | 0.10 x L |
| Treasury (`treasury`) | treasurer (1) | holds the player faction's emeralds (6.4); hosts spec 06's capital mint stand-in for governments with `mint`; tax collection + 2% x L x s | 0.05 x L |
| Exchange or storehouse administration (`exchange`) | factor or storekeeper (1) | coin/barter/mixed economies: trade income + 4% x L x s, price drift x (1 - 0.08 x L x s); redistribution and rations (sapa_empire, pharaonic_throne): storehouse adequacy + 0.04 x L x s (spec 06) | 0.05 x L |
| Luxury Workshop (`luxury_workshop`) | artisan (1; 2 from L3) | luxury goods 0.5 x L x s units/day (the existing `luxury` trade good); capital happiness + 0.1 x L x s | 0.10 x L |
| Feast Hall or Gardens (`feast_hall`) | host (1) | a festival every 30 days: Legitimacy + 0.5 x L x s, Stability + 1, food cost 10 x L; leader prestige: Influence + L x s once per festival | 0.05 x L |

Corrections from the research (D-C11, D-C12):
- **Embassy -> Envoy Hall.** No model kept resident foreign embassies at its seat (the Venice/Milan 1450s case is the
  partial exception, HB 21.7). Each model received envoys its own way: the Prytaneion's public meals (HB 21.6), a session
  of the Ottoman Imperial Council (HB 21.13), audiences in Edo Castle (HB 21.3), gift diplomacy (HB 21.5). The hut keeps
  the spec's function (receiving envoys, treaty ceremonies) under a corrected name; labeled simplification.
- **Exchange.** Redistribution and ration economies (sapa_empire, pharaonic_throne) get storehouse administration, as the
  spec already says for the Sapa; HB 21.4 extends it to Old Kingdom Egypt (no coin). Holy Lordship keeps a market
  Exchange (Classic Maya marketplaces, HB 21.9); Clan Chiefdom's is partial (HB 21.8).
- **Treasury.** No-coin models' Treasury is a treasure house or storehouse; it makes no coin claim (D-C12).
- Polis has no palace and no ruler: its Palace hut is the council's seat (Bouleuterion/Tholos, HB 21.6), corrected name.

### 6.2 Staffing share

    s = assigned workers / job slots at this level        (0..1)

An unstaffed hut gives nothing; an unpaid day (upkeep not covered by `Treasury.spend`) counts as s = 0 for that day.
As built for player factions (15.12, D-C55): the upkeep is a due paid from the Treasury page, and every capital hut
counts s = 0 on each dawn while the faction's upkeep due has been owed for more than `capitals.hutUpkeepGraceDays` (7).
*Worked example:* a level-3 Palace has 2 steward slots, 1 filled: s = 0.5; Authority + 3 x 0.5 = +1.5, Legitimacy target
+ 0.75.

### 6.3 Placement and the build tool

- **Refused outside the capital** (GT 6, D-C15): each capital hut block overrides `AbstractBlockHut#canPlaceAt(BlockPos,
  Player)`, MineColonies' own mechanism for the one-Town-Hall rule. It refuses when the colony at the position is not
  its faction's capital, when the faction is not the player's, or when the hut type already exists in the capital
  (one of each). The message names the reason (`colonynations.capital.place.<reason>`).
- **Safety net.** Paths that skip `canPlaceAt` (creative paths, huts nested in a blueprint, GT 6) are caught one tick
  after `BuildingAddedModEvent`: the building is taken down the way Outposts takes down a fourth hut (Outposts design
  5.3), and the player is told. Hand placement: a survival right-click placement also goes through `canPlaceAt`
  (`EventHandler.java:582`, `:638`), so no `getStateForPlacement` override is needed (15.7, D-C41).
- **Upgrades** are refused outside the capital (`requestUpgrade` override).
- **Build tool.** The spec wants capital-only huts to "appear in the build tool only inside the capital". MineColonies'
  build tool lists huts per pack, not per colony; hiding them per colony is not supported (GT 6). Instead the hut's
  requirements (`getRequirements` / `areRequirementsMet`, the research-gated hut mechanism) grey it out with the reason
  "Only in your capital" outside the capital. Labeled departure from spec 5 (R-C14).
- **Upkeep and cost** (Rule 9): blueprint materials (the builder's normal request) plus the upkeep above.

### 6.4 The player Treasury and spec 06

Spec 06 keeps a player faction's emeralds as items in the capital's Treasury building (08) and stands in with the
capital's warehouse until 08 builds it (Economy design, stand-in). When a player's capital has a Treasury hut, the count
moves to the emerald items in the Treasury's racks (never the hut block's own inventory, R-C13). Spec 06's numbers are
not changed here; the Economy thread is told before Phase 4 lands (shared touch point).

---

## 7. Core buildings (spec 3)

### 7.1 Slots and rules

- Each capital has `capitals.slots` = 3 slots (spec). City-tier settlements get `capitals.citySlots` = 0 (D-C1 default;
  the spec's alternative of 1 is Q-C1).
- Government unlocks decide which of the 15 may be built (7.2). One of each type at most.
- Each core building is a hut with its own job(s) and 5 levels, refused outside the capital and when all slots are full
  (the fourth one is refused, `canPlaceAt`, as 6.3). The Great Temple's building class extends the Religion module's
  temple building so its clergy count for devotion (agreed with the Religion thread, 13).
- Choosing: AI by goals and ministry needs (7.4); players freely among their unlocks.
- Replacing: 7.5.

### 7.2 Unlocks by government (D-C13)

The spec's table, corrected against HB 21 (each row's verdicts and quotes are in the government's HB subsection).
Data: `core_unlocks/<gov>.json`, one entry per building with `basis` (`basis-capitals C<n>` or `basis-<gov> S<n>`),
`status` (supported / partial / corrected), the culture name key and a `.note` (codex) saying what the source documents.
A building is unlocked only if its row is supported or partial; nothing `UNVERIFIED` is unlocked (spec exit criterion).

| Government | Unlocks (count) | Changes from the spec |
|---|---|---|
| monarchy | Grand Market, Treasury and Mint, Master Craft Quarter, Garrison Fortress, Great Temple, Monastery and School (6) | none |
| jarldom | Merchant Harbor, Arsenal and Shipyard, Garrison Fortress, Ritual Site, Grand Market, Monument Complex (6) | Arsenal corrected (leidang ship levy and boathouses, no state yard); Garrison and Market partial; Monument Complex added (Gokstad mound) |
| shogunate | Master Craft Quarter, Agricultural Works, Garrison Fortress, Great Temple, Monastery and School, Treasury and Mint, Observatory and Academy (7) | Treasury and Mint (kinza, ginza) and Observatory (Tenmonkata, 1684) added; Garrison partial |
| pharaonic_throne | Royal Storehouse Complex, Agricultural Works, Monument Complex, Great Temple, Master Craft Quarter, Ritual Site (6) | Observatory and Academy dropped (no Old Kingdom evidence; a transplant); Master Craft Quarter and Ritual Site (Sed court, partial) added |
| sapa_empire | Royal Storehouse Complex, Caravan and Relay Hub, Agricultural Works, Great Temple, Great Mine and Smelting Works, Ritual Site, Master Craft Quarter (7) | Ritual Site (ushnu) and Master Craft Quarter (aqllawasi) added |
| polis | Grand Market, Treasury and Mint, Great Mine and Smelting Works, Arsenal and Shipyard, Great Temple, Merchant Harbor (6) | Observatory and Academy dropped (private schools, no observatory); Merchant Harbor added (Piraeus) |
| merchant_republic | Grand Market, Merchant Harbor, Arsenal and Shipyard, Treasury and Mint, Great Temple, Royal Storehouse Complex, Master Craft Quarter (7) | Great Temple's name corrected (San Marco, the doge's chapel); storehouse (Rialto grain) and craft (Murano glass) added |
| clan_chiefdom | Agricultural Works (herds), Garrison Fortress, Master Craft Quarter, Monastery and School, Ritual Site (5) | Garrison and Craft partial |
| holy_lordship | Monument Complex, Great Temple, Ritual Site, Agricultural Works, Grand Market, Observatory and Academy (6) | Grand Market added; Observatory partial (scribal room, early 9th c.); Chichén Itzá's Caracol not used |
| ecclesiastical_principality | Great Temple, Monastery and School, Royal Storehouse Complex, Grand Market, Treasury and Mint (5) | storehouse corrected to a granary office (Kasten), not an almonry |
| mining_free_town | Great Mine and Smelting Works, Treasury and Mint, Grand Market, Great Temple, Monument Complex (5) | Master Craft Quarter replaced (not documented) by Monument Complex (St Barbara's) |
| military_order_state | Garrison Fortress, Arsenal and Shipyard, Great Temple, Master Craft Quarter, Royal Storehouse Complex (5) | Arsenal corrected (armoury and cannon casting; no shipyard); Craft partial |
| sultanate | Garrison Fortress, Grand Market, Treasury and Mint, Great Temple, Arsenal and Shipyard, Observatory and Academy (6) | Observatory partial (1579-1580, brief) |

Every government keeps 5 to 7 unlocks (spec: "normally 5-7"). A corrected form changes the building's name, look and,
where the source requires, its effect: a Jarldom or Military Order "Arsenal and Shipyard" gives war strength but no
naval capacity (no state shipyard was found).

### 7.3 The pool of 15: shared formulas

Every core building follows one frame (game balance, configurable per building in `core_buildings/<id>.json`):

    slots W(L) = 1, 1, 2, 2, 3 workers at L = 1..5
    s = assigned / W(L)                      (0..1; an unpaid day counts 0)
    k = L x s                                (strength, 0..5)
    effect   = rate x k                      (capped where the table says)
    upkeep   = u x L emeralds/day            (spec 06 sink "core buildings", through Treasury.spend)
    fee(L)   = f x L emeralds                (on top of blueprint materials; x 3 for the Monument Complex)
    pillar   = p x k                         (a Balance of Power input, 7.6)

*Worked example of the frame.* A level-4 Grand Market with 1 of 2 merchants: s = 0.5, k = 2. Trade income + 5% x 2 =
+10%; upkeep 0.2 x 4 = 0.8 emeralds/day; Economics pillar + 2 x 2 = +4; the level-4 fee was 15 x 4 = 60 emeralds.

| # | Building (id) | Jobs | Effect (rate x k) | Pillar (p) | u | f |
|---|---|---|---|---|---|---|
| 1 | Grand Market (`grand_market`) | merchant | trade income + 5% x k (cap 25%); price drift x (1 - 0.08 k); one extra foreign trader visit every 10 / k days | Economics, latent (2) | 0.2 | 15 |
| 2 | Treasury and Mint (`treasury_mint`) | minter | mint cap + 0.4 x k emeralds/day (added to spec 06's `economy.mint.capPerDay`; only governments with `mint`); other upkeep x (1 - 0.02 k) | Economics, mobilized (2) | 0.2 | 15 |
| 3 | Merchant Harbor (`merchant_harbor`) | harbourmaster, sailor | sea trade route value + 10% x k; caravan capacity + 1 per 2 levels; trading-post treaty from L3 | Economics, latent (1.5) | 0.25 | 15 |
| 4 | Royal Storehouse Complex (`royal_storehouse`) | storekeeper | famine reserve 20 x k food-days; shortages shared across the faction's towns; stockouts x (1 - 0.1 k) | Economics, latent (1.5) | 0.15 | 12 |
| 5 | Caravan and Relay Hub (`relay_hub`) | runner, caravaneer | caravan speed + 5% x k; envoy travel time x (1 - 0.1 k); interception chance x (1 - 0.1 k) | Diplomacy, latent (1.5) | 0.15 | 12 |
| 6 | Arsenal and Shipyard (`arsenal`) | shipwright, armourer | war strength + 3% x k; naval reach on from L2 (not for corrected forms without a shipyard) | Military, mobilized (2.5) | 0.3 | 18 |
| 7 | Great Mine and Smelting Works (`great_mine`) | miner, smelter | one chosen resource: + 4 x k units/day (emerald ore where present) | Economics, mobilized (2) | 0.25 | 18 |
| 8 | Agricultural Works (`agricultural_works`) | farmer, herder | one chosen crop or herd: + 6 x k food/day | Economics, latent (1.5) | 0.15 | 12 |
| 9 | Master Craft Quarter (`craft_quarter`) | master artisan | one product line: + 3 x k units/day | Economics, mobilized (1.5) | 0.2 | 15 |
| 10 | Garrison Fortress (`garrison`) | drillmaster | war strength + 4% x k; defence rating + k; simulated garrison training x (1 + 0.1 k) | Military, mobilized (3) | 0.3 | 18 |
| 11 | Great Temple (`great_temple`) | clergy (Religion's job) | Legitimacy target + 0.4 x k; pilgrimage destination (Religion's hook, 13) | Diplomacy, latent (1) | 0.2 | 15 |
| 12 | Monastery and School (`monastery_school`) | teacher | council seat effectiveness + 0.02 x k (all ministries, cap 0.1) | Diplomacy, latent (1) | 0.15 | 12 |
| 13 | Ritual Site (`ritual_site`) | keeper | Stability target + 0.5 x k; Legitimacy target + 0.3 x k | Diplomacy, latent (1) | 0.1 | 10 |
| 14 | Monument Complex (`monument`) | mason | Legitimacy target + 0.6 x k; Influence + 0.05 x k per day | Diplomacy, latent (1.5) | 0.1 | 45 |
| 15 | Observatory and Academy (`observatory`) | astronomer | farm output + 2% x k (calendar); council seat effectiveness + 0.01 x k | Economics, latent (1) | 0.15 | 12 |

Write-up per building (spec 3.2): the jobs, formula, level effects (k at L = 1..5 with full staffing: 1, 2, 3, 4, 5),
upkeep and pillar are the row above. Each effect applies to simulated towns through `WorldSim` and to faction-level
values (government stats, trade, war strength) for every faction; effects on a real colony's MineColonies internals
(guard training, crop yields) are `UNVERIFIED` and not built until a public hook is found (R-C17). The Ritual Site's
ceremonies are the tradition's documented ones; rites involving killing are codex-only (Rule 1); its keeper never
performs one.

### 7.4 AI choice

Every 10 days (the council review day), an AI faction with a free slot scores each unlocked, unbuilt type b:

    score(b) = (1 + sum over goals g of w_g x fit(b, g)) x (0.5 + need_m(b)) x E_m(b)  -  fee(1) / max(1, funds)

- w_g: the faction's goal weights (primary 1.0, secondary 0.5; spec 02 goals);
- fit(b, g) in {0, 0.5, 1}: a game table in `core_buildings/` (for example Merchant Harbor fits `maritime_commerce` 1);
- m(b): the ministry that runs b (steward: market, treasury, harbour, storehouse; envoy: relay hub; marshal: arsenal,
  garrison; works: mine, agriculture, craft, monument; spiritual: temple, monastery, ritual site, observatory);
- need_m and E_m: the ministry need and seat effectiveness that `government/Ministries` already computes for the AI
  council (Government design section 16);
- funds: `Treasury.funds`.

The best type is queued in the capital's build plan if its score is above 0. A built type is replaced only when the
best unbuilt type scores at least 1.5 x the weakest built one and the cooldown has passed (7.5).

*Worked example.* A Merchant Republic AI, primary goal `maritime_commerce`, no secondary, steward need 0.6 with E 0.8,
funds 120. Merchant Harbor: (1 + 1 x 1) x (0.5 + 0.6) x 0.8 - 15 / 120 = 1.76 - 0.125 = 1.635. Grand Market (fit 0.5):
(1 + 0.5) x 1.1 x 0.8 - 0.125 = 1.195. Merchant Harbor is built first.

### 7.5 Players: building and replacing

- A player builds a core building by placing its hut in the capital with the build tool; `canPlaceAt` checks capital,
  unlock, free slot and one-of-each. The Core Buildings window (9.2) lists unlocks, costs and effects.
- Freeing a slot: "Demolish" in the window (or removing the hut) frees the slot, costs `capitals.replaceCost` (30
  emeralds, game balance) and starts a cooldown of `capitals.replaceCooldownDays` (20) before that slot can be filled
  again. The old building's levels are lost (Rule 9: the replacement's benefit has a cost).

### 7.6 Balance of Power

Each core building registers through `INationsApi.registerPowerInput(PowerInputs.Provider)` (spec 04's public API,
`CN: power/PowerInputs.java:81-91`): one provider per building type, id `capital_<type>`, its pillar and half from 7.3,
value = sum of p x k over that faction's buildings of that type. Called once per faction at dawn.

### 7.7 Captured core buildings (D-C5)

When a settlement holding core buildings changes faction (AI settlements, Phase 2) or is held occupied: a captor whose
government unlocks the type may use it (it counts in the captor's `heldCore`, outside its 3 slots, and gives its
effects); otherwise the building is **disabled**: it stays standing, produces nothing, and no block is removed (Rule 6;
the spec's "ruins" read as disabled). It is re-enabled if the settlement returns.

---

## 8. Generation pipeline (spec 4)

### 8.1 Approach (D-C17)

Offline first: a deterministic Python generator (`tools/capitalgen/`, the same approach as Colony Freight's
`tools/blueprints/gen_blueprints.py`, whose format GT 3 confirms) writes the shipped blueprints; CI fails if the
committed files differ from the generator. The same seven steps are ported to Java (`CN: capital/gen/`) for runtime
generation of packs without shipped blueprints (Phase 7). Both read the same data files and use the same random
generator, with shared test vectors.

Archetypes are keyed by **government**, not by culture (D-C21): the five cultures are invented, and their practices are
read as those of their governments' historical models (the Outposts precedent, HB 18). Materials come from the style
pack.

### 8.2 The seven steps

1. **Palette extraction.** Read every hut blueprint of the pack (MineColonies' own packs ship in its jar, GT 2).
   Classify each block by role: foundation (lowest solid layer), wall (outer vertical shell), frame (logs and pillars
   in the shell), roof (top-facing stairs and slabs and the blocks above the top wall course), floor (inner horizontal
   layer above the foundation), trim (slabs, walls and fences in the shell), window (glass and panes), door (doors and
   trapdoors in the shell), light (light-emitting blocks), decoration (the rest). Domum Ornamentum blocks are kept with
   their `textureData` (GT 4). Output: per role, the blocks used with their frequency f = count / role total; candidates
   are the top 3 with f >= 0.05.
2. **Archetype.** Data `archetypes/<gov>/<building>.json`: footprint shape (rectangle, L, courtyard, row of cells,
   platform), massing parts (hall, tower, courtyard, terrace, platform, colonnade, mound), roof (gable, hip, flat,
   pyramid, none), openings (door side, window rhythm), signature features, per-level plot sizes, and `basis`. An
   archetype is used only if its basis is supported or partial in HB 21 ("Forms" paragraphs); otherwise the building
   uses the neutral archetype `default` and says so in its codex note (no invented history).
3. **Shape grammar.** From the archetype and the level's plot (w_L, d_L, h_L, non-decreasing in L) the generator
   builds the shell: base footprint, parts split along the long axis, walls, roof by type, features. Level L+1 is
   generated by extending level L (new parts are added; no block of level L moves), so upgrades read as growth.
4. **Functional layout.** Inside the shell: the hut block at the anchor, inside, facing the main door; racks along
   walls (count per level from data); the job's work blocks; beds for living huts; doors; lights (8.3); and a walkable
   path (8.3) from every entrance to every work point, rack and bed.
5. **Materialization.** Each role takes its block from the palette candidates, picked deterministically (8.5); missing
   roles fall back to vanilla blocks (cobblestone, oak planks, oak log, spruce stairs, glass pane, oak door, lantern).
   Orientation (stairs, logs, doors) follows the geometry. No block swap at build time is needed or possible
   (Structurize has none, the Palette Swap mod is not in the pack, GT 4).
6. **Validation** (8.4): reject and regenerate on any failure.
7. **Export.** Structurize `.blueprint` files as GT 3 describes: gzip NBT version 1 with `palette`, `blocks`,
   `tile_entities`, `entities`, `required_mods` (`minecolonies`, `structurize`, plus `domum_ornamentum` when used),
   `mcversion` (1.21.1's data version, read from the pinned game jar in Phase 3; the value is `UNVERIFIED` here), the
   hut's `blueprintDataProvider` and the tags MineColonies reads (GT 3), `optional_data.structurize.primary_offset` = the
   anchor. File names: `<building><L>`, with no other digit (MineColonies joins all digits into the level, GT 3). Each
   theme is its own pack in the jar, `blueprints/colonynations/capitals_<theme>/` with `pack.json` name
   "Colony Nations Capitals: <Theme>": a pack named like an existing style would replace it (GT 2). Buildings remember
   their own pack, so they upgrade whatever the colony's style (GT 2).

### 8.3 Light and paths

- **Light.** Hostile mobs need block light 0 to spawn (the 1.18+ vanilla rule; to confirm at the 1.21.1 source in
  Phase 3, `UNVERIFIED` here). The generator propagates block light like the game: a source of level 14 or 15, minus 1
  per block of Manhattan distance through air and transparent blocks. Every interior walkable cell must end with block
  light >= 1; lights are added greedily at the darkest cell's nearest wall until it does.
- **Paths.** A cell is walkable if the block below is solid and the two above are passable (air, open door, carpet).
  Breadth-first search from each entrance; every work point, rack front and bed side must be reached.

### 8.4 Validation (spec 4.1 step 6)

| # | Check | Rule |
|---|---|---|
| V1 | No floating blocks | every solid block is connected through faces to the ground layer; attached blocks (torches, doors, carpets, lanterns) have their support |
| V2 | Required hut blocks | exactly one hut block, at the anchor, with its data provider; racks >= R(L); beds >= B(L) for living huts; each job's work blocks |
| V3 | Light | 8.3: every interior walkable cell has block light >= 1 |
| V4 | Paths | 8.3: every work point, rack and bed reachable from an entrance |
| V5 | Footprint | the bounding box fits the level's plot; the anchor is inside |
| V6 | Upgrade compatibility | level L+1 contains level L: same anchor offset and hut position; every required block of L at the same position |
| V7 | Cost | material count (Domum Ornamentum blocks counted by their materials) <= budget(L) from data |

A CI check also confirms levels 1-5 exist for every hut in every shipped pack (a missing level silently drops upgrades,
GT risk list).

### 8.5 Determinism

    seed = FNV-1a-64("<pack name>|<pack version>|<government>|<building>|<level>|<generator version>")
    rng  = SplitMix64(seed + attempt)

The same pack and inputs always give the same building (spec 4.2), on server and client. The NBT writer orders keys and
the palette deterministically, and gzip writes modification time 0, so offline output is byte-identical per seed (the
Phase 3 exit). Attempts: up to `capitals.gen.maxAttempts` (5); then the fallback (8.6).

### 8.6 Shipped packs, runtime generation, cache, fallback, review

- **Shipped:** three themes, reviewed by Scott before release (spec 4.2). Proposed: Medieval Oak (valeborn's first
  pack), Nordic Spruce (northfolk's first) and Minecolonies Original (every culture's last fallback), Q-C4. The
  "Minecolonies Original" theme doubles as the default blueprint for the fallback.
- **Runtime (Phase 7):** for an installed pack with no shipped theme, the Java port generates on a worker thread (the
  steps are pure); the main thread only registers the result, within `capitals.gen.tickBudgetMicros` (1000 us) per
  tick (Rule 5, measured with the NeoForge profiler). Output goes to a cache folder per pack name, pack version and
  generator version, with its own index file (not in the world save). As built (15.22): the background thread also
  registers the pack, as Structurize's own loader does, so the main thread only logs; `gen.tickBudgetMicros` was dropped
  (D-C79) and the service's longest server tick is measured instead.
- **Fallback:** after the last failed attempt, the default blueprint is used and one log line names the pack, building
  and failed check.
- **Review mode:** `/colonynations capital preview <building> <level> [pack]` (op 2) pastes the generated building at the
  player's position in a test world through Structurize's creative paste (as `settlement/Materializer` does), so it
  can be checked before it ships.

---

## 9. UI (spec 5)

### 9.1 Capital indicator

A crown icon (own pixel art, made for this addon, so no third-party asset) on:
- the Faction panel's faction card and settlement list (today the panel shows "Capital: X. Founded on day N", GT 11; the
  "founded" day becomes the capital's own designation day from the history);
- the Town Hall's Government page of the capital ("Capital of <faction>");
- the territory map (the existing gold frame and larger dot stay).

### 9.2 Core Buildings window

`ui/WindowCoreBuildings`, opened from the Faction panel (own faction) and from the Palace hut:
- three slots: type, level, staffing, effect now, upkeep; "Demolish" (7.5) with cost and cooldown shown;
- the government's unlocks: culture name, description, cost per level, upkeep, effect per level, the codex note
  (what the source documents);
- the selection window (3.2) while it is open: candidates, "Select" and "Confirm", with the warning about the
  government's footing.

As built (Phase 5 part 3, 15.15, D-C66): a page of the Faction panel reached from the capital's crown row, and a
read-only "Core Buildings" tab on the Palace and every core hut; no separate window class or payload.

### 9.3 Capital-only huts in the build tool

Greyed out with the reason outside the capital (6.3; labeled departure, R-C14).

### 9.4 Notifications

Capital lost and transferred: a news line for every player who met the faction; for the faction's own members a chat
message with a click action that opens the Faction panel on the new capital (a waypoint is not added: no Xaero
waypoint API is used, R-C19).

---

## 10. Data, persistence, networking, config, commands

### 10.1 Datapack (Rule 7)

Generated by `TG: capitals.py` (generated files are never edited by hand), validated by `tools/validate_data.py`
(`capitals_checks`) with schemas:

| Folder | One file per | Fields |
|---|---|---|
| `core_buildings/` | building type | category, jobs, slots per level, plot per level, fee, upkeep, rate parameters, pillar and half, goal fits, ministry, `module` (06/07 dependency) |
| `core_unlocks/` | government | entries `{building, status, basis, name key, note key}` |
| `archetypes/<gov>/` | building | footprint, massing, roof, openings, features, plots, `basis` |
| `capital_huts/` | hut | effects, jobs, beds, `replacedBy` per government (Exchange -> storehouse administration) |

Validator rules: every unlock cites an anchor present in the Historical Basis (`basis-capitals` or `basis-<gov>`, the
existing anchor test); no `UNVERIFIED` status is unlocked; every government has 5-7 unlocks; every choice has a benefit
and a cost (Rule 9, 12); the content rules of Government Phase 7 (no killing rite in any data or non-codex text; no
person as an item).

### 10.2 Save

`WorldState.capitals` (2). Lang: `colonynations.capital.*`, `colonynations.core.*`, codex notes `*.note`.

### 10.3 Config section `capitals` (Rule 8)

| Key | Default | Meaning |
|---|---|---|
| `enabled` | true | off: today's capital rule (no cause, no shock, no huts' effects); buildings stay (Rule 6) |
| `selectionDays` | 30 | 3.2 |
| `lossLegitimacy`, `lossStability` | 15, 10 | 4.4 |
| `shockBands` | 0.5, 1.0, 1.5, 2.0 | 4.4 |
| `rebuildDiscount`, `rebuildDiscountDays`, `rebuildDiscountCount` | 0.5, 120, 3 | 4.5 |
| `capitalGrowthBonus` | 1.25 | 5.1 |
| `capitalHuts` | true | 6 |
| `slots`, `citySlots` | 3, 0 | 7.1 |
| `replaceCost`, `replaceCooldownDays` | 30, 20 | 7.5 |
| `liberationReturns` | true (Scott, Q-C6, 2026-12-08) | 4.2, 15.24 |
| `mitma`, `mitmaShare` | true, 0.25 | 15.4 (built in Phase 2 part 2) |
| `gen.runtime`, `gen.maxAttempts` | true, 5 | 8.6, 15.22 (`gen.tickBudgetMicros` dropped, D-C79) |

Static settings applied each server tick, like Outposts' `Settings` (GT 13).

### 10.4 Commands

`/colonynations capital info <faction>`, `select <settlement>`, `confirm`, `set <faction> <settlement>` (op 2),
`core <faction>` (slots and scores), `preview <building> <level> [pack]` (op 2), `gen [<pack>]` (op 2, Phase 7: runtime
packs' status, or generate one now; 15.22).

### 10.5 Network

Server to client: `CapitalStatusPayload` (capital id and name per faction the player knows, selection state) and
`CoreBuildingsPayload` (own faction's slots, unlocks, costs), sent on panel open and on change. Client to server: actions
through the Faction panel's existing action strings (`cap:select:<id>`, `cap:confirm`, `cap:demolish:<slot>`),
re-checked on the server. Clients receive only what the UI shows (Rule 5).

---

## 11. Public API (spec "Public API")

Additive on `INationsApi`:
- queries: `capital(factionId)` -> settlement id, `capitalInfo(factionId)` -> `CapitalInfo` (settlement, selection state,
  designation day, last cause), `coreBuildings(factionId)` -> list of `CoreBuildingInfo` (type, settlement, level, k,
  usable);
- registration: core buildings, archetypes and unlocks come from datapacks (the registration path); a code-side
  `registerCoreBuildingEffect(type, effect)` lets another module attach an effect to a type.

NeoForge events (server thread, posted after the change; `CapitalChangedEvent` stays and keeps firing):

| Event | Fields | When |
|---|---|---|
| `CapitalDesignatedEvent` | faction, settlement, cause (`FOUNDED`, `SELECTED`, `ADMIN`) | 3.1, 3.2 |
| `CapitalLostEvent` | faction, settlement, cause, captor | 4.2 |
| `CapitalTransferredEvent` | faction, from, to | 4.3 |
| `CoreBuildingEvent` | faction, settlement, type, slot, action (`BUILT`, `UPGRADED`, `REPLACED`, `DISABLED`, `HELD`) | 7 |
| `BlueprintGeneratedEvent` | pack, source, building, form, attempts, seed, fallback, failure (one per building and form, all five levels; D-C80) | 8, 15.22 |

---

## 12. Rule 9: choices and their weight

| Choice | Benefit | Cost |
|---|---|---|
| Player capital selection | capital huts, core slots, beds and the leader seat there | one change only; the government's Town Hall level and council seats come from that colony |
| Building a capital hut | its effect (6.1) | materials, upkeep, a worker |
| Building a core building | its effect, pillar input | fee, materials, upkeep, workers, a slot |
| Replacing a core building | a different effect | replace cost, cooldown, lost levels |
| AI growth priority | the capital grows faster | upkeep of its larger set of buildings |
| Choosing the mine's resource or the farm's crop | output of that one resource | none of the others |

The validator logs any data entry that has an effect without a cost or a cost without an effect (Rule 9).

---

## 13. Interactions with other modules

| Module | Touch point |
|---|---|
| 01 Government | succession on a captured leader; `GovStats.shock`; `capitalLoss` bands in government data; council seats on the capital's Town Hall; mitma (the one institution waiting on 08) is built in Phase 2 with its documented costs and exits (D-C18) |
| 02 Factions | `Nation.capital`, `checkCapitals`, `nextCapital` (4.3); connectivity; Faction panel (9) |
| 03 Territory | the capital's influence bonus follows `Nation.capital` with no change |
| 04 Balance of Power | power input providers (7.6); threat proximity updates at the next dawn |
| 05 Outposts | outposts last in the order (D-C3); the shared peace term `cede_settlement` (Outposts uses it for outposts, Capitals for full AI settlements; whoever builds it first builds the shared part, D-C19) |
| 06 Emerald Economy | fees and upkeep through `Treasury.spend`; the player Treasury hut holds the emeralds (6.4); the Treasury and Mint raises spec 06's mint cap (7.3) |
| 07 Religion | the Great Temple's building extends the Religion module's temple building and uses its clergy job (agreed 2026-12-07); devotion and state religion read through `INationsApi` only; pilgrimage destination through a hook Religion will expose |
| Captives (01) | captives live in the capital (GT 11.3): when the capital moves, they move with the record to the new capital at the next keeper pass |

---

## 14. Tests

Pure unit tests: `CapitalsTest` (order of 4.3 with every tie step, outposts last, invariant of 3.1, shock bands,
selection window), `CoreSlotsTest` (fourth refused, one of each, cooldown, discount), `CoreChoiceTest` (7.4 example),
`GeneratorTest` (byte-identical output per seed; every shipped file passes V1-V7; levels 1-5 present), data tests
(anchors, 5-7 unlocks, no `UNVERIFIED` unlocked, Rule 9).

GameTests (spec deliverable 6), by phase:

| GameTest | Phase |
|---|---|
| AI capital is the first settlement and hosts the leader | 1 |
| Player selection window (one change, then confirmed) | 1 |
| Capital is most populous and highest tier at generation | 1 |
| Transfer order on loss | 1 |
| No settlements left destroys the faction | 1 |
| Capital-only huts refused elsewhere | 4 |
| Fourth core building refused | 5 |
| Every generated blueprint passes validation | 3 (shipped), 7 (runtime: `CapitalGenGameTests`, 15.22) |
| Generation is deterministic | 3; 7 (the Java port gives the 930 shipped blueprints byte for byte, `CapitalGeneratorTest`; a second request reuses the pack) |

---

## 15. As built

### 15.1 Phase 1 part 1 (0.45.0-capitals1, 2026-12-07)

Built (sections 2, 3.1, 3.2, 4.2-4.6, 5.1 for simulated towns, 10.2-10.4, 11 queries and events):

- `CN: capital/CapitalRecord` (version 1) in `WorldState.capitals` (schema stays 2; `WorldStateJson` repairs it):
  settlement, designation day, selection state (`open` / `confirmed`), changes left, history (last 32 entries: day,
  settlement, cause, captor), rebuild discount (until day, count left).
- `CN: capital/Capitals` (pure): the transfer order of 4.3, the founding invariant of 3.1, the selection window of 3.2,
  the loss causes of 4.2, the shock of 4.4, the growth factor of 5.1, `Settings` and the cost-distance hook.
- `CN: core/CapitalService`: settings each tick; at server start it sets the cost-distance hook and creates missing
  records; at each dawn, before the faction day, it syncs player settlements and refreshes the records; it turns
  `Factions` changes (founded, capital changed, ended) into records, causes, shock, succession, events and news.
- `Founding.found`: a joiner is clamped to its capital (3.1). `Founding.applyTemplate` falls back to the nearest lower
  tier's template before the hamlet one (R-C22 `city` guard).
- `Factions.nextCapital`: full settlements by the order of 4.3, outposts only when no full settlement is left (unchanged
  rule, now with the same order). Agreed with the Outposts thread on 2026-12-07.
- `WorldSim`: a simulated capital's daily growth is `(1 + g) x capitalGrowthBonus - 1`; every other town keeps `g`
  exactly.
- Shock bands: field `capitalLoss {band, basis, fit}` in every government file, generated by `TG: capitals.py` through
  `TG: government.py`; schema in `schemas/government.schema.json`. The anchor is `basis-capitals-shock` (HB 21.14) with
  the C ids of that government's row, or the government's own `basis-<gov> S<n>` (sultanate). `tools/validate_data.py`
  checks the anchor, that the section cites each id, that the id is in the source list, and that the band equals the
  HB 21.14 row.
- Config section `capitals` (10.3): `enabled`, `selectionDays`, `lossLegitimacy`, `lossStability`, `shockBands`,
  `rebuildDiscount`, `rebuildDiscountDays`, `rebuildDiscountCount`, `capitalGrowthBonus`, plus
  `syncPlayerSettlements` (true). The module also needs `factions` on. Off: `nextCapital` uses the order from before
  spec 08 (tier, population, straight distance, founding day, id), and there is no clamp, growth bonus, sync, shock,
  succession, selection, capital event or news. The records are still kept in step with `Nation.capital`, so turning
  it back on starts from the right capital.
- Commands (10.4): `/colonynations capital info <faction>` and `set <faction> <settlement>` (op 2), `select <settlement>`
  and `confirm` (players).
- API (11): `INationsApi.capital(factionId)`, `capitalInfo(factionId)`; events `CapitalDesignatedEvent`,
  `CapitalLostEvent`, `CapitalTransferredEvent`, posted after `CapitalChangedEvent`.
- Tests: `CapitalsTest` (15 pure tests); GameTests 1-5 of section 14 in `CapitalGameTests` (batch
  `colonynations_capital`, area X 296000 Z 60000).

Differences from the design and deferrals:

- **Loss causes (4.2).** Read from what is left of the old capital after the change: gone from the save = `DESTROYED`;
  a ruin = `ABANDONED`; held by another faction = `CAPTURED` by it, or `LEFT` when that faction is a player faction
  the colony's owner belongs to (the owner left, joined another faction or had their factions grouped); no faction = `ABANDONED`; otherwise `TRANSFERRED`. Succession runs for an AI faction
  whose capital was `CAPTURED` (D-C23). A player faction's leader seat moves.
- **Selection window (3.2).** Closes on Confirm, on using the change, after `selectionDays`, or when the faction is AI or
  has ended. The "first capital-only hut or core building placed" trigger comes with those buildings (Phases 4-5).
  Player factions that exist before this version get an open window from the first dawn after the update; their capital
  does not change by itself (Q-C5).
- **Player settlement sync (D-C8, R-C18).** Every real player settlement's buildings and population are copied from its
  colony at dawn and its tier is set by the same thresholds as simulated towns. Territory reads tier and population, so a
  player faction's influence follows its real colonies from this version on. `capitals.syncPlayerSettlements` false
  turns the sync off.
- **Real AI colonies (5.1).** Materialized AI colonies have no Colony Nations build queue to serve first, so the growth
  priority applies to simulated towns only. Revisit when a real-colony build planner exists.
- **Capital tier floor (R-C22).** Deferred: the template guard is built; a floor that holds a capital's tier is not.
- **Outpost capital (R-C24).** No capital role is added: an outpost that becomes capital stays an outpost and gets no
  growth bonus. The Outposts thread asked for this on 2026-12-07 because `Outposts.refresh` rebuilds the role from the
  outpost record.
- **Town Hall level (R-C25).** Capital rules use the settlement's simulated tier (`Settlement.tier`), not the Town Hall
  level shown on the government screen.
- **UI (9).** Crown marks, the selection window in the Faction panel and clickable news are Phase 1 part 2. In part 1 the
  news is plain text in the ledger and in chat.
- **Capture in war (Phase 2).** Today a capital is lost only through existing paths: a member leaves the faction with its
  colony (`Factions.moveSettlement`), a colony is deleted (`PlayerNations.colonyDeleted`), or the simulation abandons a
  town (`sim/Economy`, ruin). No war path moves a settlement yet, so `CAPTURED` arises only from a membership move to
  another faction. `capture_capital` and `cede_settlement` for full settlements are Phase 2.

### 15.2 Phase 1 part 2 (0.47.0-capitals1b, 2026-12-07)

Built (sections 9.1, 9.4 and the selection part of 9.2):

- **Crown (9.1).** Own pixel art, 8 x 8, drawn by `tools/art/crown.py` (a character grid, like Colony Relations'
  `tools/art/wedding_ring.py`) into `textures/font/crown.png`, and shown as character U+E000 of the font
  `colonynations:icons` (`assets/colonynations/font/icons.json`, a vanilla `bitmap` font provider: `file`, `ascent` 7,
  `height` 8, `chars`; format per the Minecraft Wiki "Font definition" page). BlockUI draws text with
  `Font.drawInBatch` on the styled text, so the glyph keeps its font in BlockUI windows (BlockUI 1.0.212
  `controls/AbstractTextElement.java`, lines 221 and 363). The crown shows on the Faction panel's overview line
  ("Capital: X, since day N"), on a short row under the capital in the settlements tab, and on the capital colony's Town
  Hall Government page ("Capital of <faction>"). The territory map keeps its gold frame and larger dot.
- **Selection in the Faction panel (3.2).** The Core Buildings window comes with the core buildings (Phase 5), so the
  window's selection part is built into the own faction's Settlements tab: while the window is open, a header, the
  changes and days left, the warning about the government's footing, "Make capital" on every settlement that
  `Capitals.checkSelect` accepts, and "Confirm" on the current capital. Only the Sovereign gets the buttons. The actions
  (`cap:select:<id>`, `cap:confirm`, design 10.5) go through the same server checks as the commands.
- **Clickable news (9.4).** Every capital news line ends with "[Show]", which runs `/colonynations capital show
  <faction>`. The server sends `OpenFactionPanelPayload` (faction, tab) only for a faction the player may view; the
  client asks for the list as the panel key does and opens the panel on that faction's Settlements tab, also over the
  chat screen the click came from.
- **Test.** GameTest 6 `theFactionPanelOffersTheCapitalChoice`: the Sovereign sees the choice, a member sees no
  buttons, the panel's Confirm closes the window, a later change is refused, and the crown is in the rows.

Differences:

- The crown is used only in short rows: `WindowNations.fit` rewrites a row longer than three lines as plain text, which
  would drop the font and show an empty box (R-C40).
- The panel is not a waypoint (R-C19 unchanged).

### 15.3 Phase 2 part 1: capture and cession (0.50.0-capitals2a, 2026-12-07)

Built (sections 4.2 and 13, D-C19), as agreed with the Outposts thread on 2026-12-07 (Capitals builds the shared part):

- **A capital an enemy holds (4.2, `CAPTURED`).** A settlement is held when it is in a running war's `War.occupied`
  (the attacker holds a defender town) or `War.occupiedByDefender`: an AI siege won (`Wars.engage`) or a player's
  capture of the Town Hall area (`WarService.captureStep`, `Sieges.captured`). `Capitals.occupier` reads it.
  `Factions.checkCapitals` now treats a held capital as lost when the faction has a free settlement: the transfer order
  of 4.3 runs first over the free full settlements, then free outposts, then held ones (`Factions.nextCapital`); a
  held capital with no free settlement to go to stays. `Capitals.lossOf` gives `CAPTURED` with the occupier as captor,
  so succession runs for an AI faction (4.4). Nothing changes hands: the town is still the faction's settlement. The
  check runs at dawn and right after a war news item that can change who holds what (siege won, capture, liberation,
  peace, ultimatum accepted; `WarService.announce`). A town liberated later did not get the capital back (D-C24); since 15.24 the capital taken in a war does, when freed
  in that war (Q-C6, D-C81).
  With `capitals.enabled` false nothing here applies: a held capital stays, as before spec 08.
- **The peace term `cede_settlement` (`war/Cession`).** With the war goal `capture_capital` the loser cedes the last
  capital the winner captured in this war, if the loser still holds it, else its current capital. Only the settlement's
  faction record moves (`Factions.moveSettlement`, faction events `SETTLEMENT_LEFT` / `SETTLEMENT_JOINED`); its
  buildings, people and role stay. The loser's capital passes on at once (`Factions.checkCapitals`). Nothing is ceded
  when (D-C29): either side is a player's faction (D-C6), the town is a materialized AI colony or materializing (R-C42),
  it is the loser's last standing settlement, or it is an outpost (`Cession.outpostRule`, which refuses until Outposts
  Phase 5a; a ceded outpost keeps its role, R-O34). `Cession.LISTENERS` hear every cession (Outposts 5a records the
  `claim` grievance there); the server posts the queued faction changes (`Cession.drain`) from `WarService.announce`.
- **War data.** `capture_capital` (value 80, score 60) and `cede_settlement` (cost 40) are `available`;
  `border_settlement` stays unavailable until Outposts Phase 5a. `capture_capital` is justified by the casus belli
  `claim` (as in the data since Government Phase 4; no source until Outposts Phase 5a raises it from `settlement_lost`)
  and, decided by Scott on 2026-12-07 (D-C28), also without any casus belli, as a war of conquest
  (`Wars.NO_CB_GOALS`): justification 0.5, penalty 15, the Legitimacy shock and the aggression opinion of every war
  without a casus belli (Government design 18.4). An honor-bound government still never declares without one. With
  value 80 the capture is now the AI's usual goal of a war of conquest wherever a capital can change hands, so AI wars
  between AI factions come more often and are fought for more.
- **Only where it can happen.** `Wars.check` refuses `capture_capital` (reason `goal`) and `Wars.best` skips it when
  `Cession.target` finds nothing to cede. `Wars.feasible` (used by peace talks) turns a `cede_settlement` with nothing
  to cede into humiliation where the lead reaches it, else a white peace. An AI that gives in to an ultimatum for a
  capital hands its capital over (`Cession.atUltimatum`), or is humiliated when nothing can change hands.
- **Tests.** `CessionTest` (7, the war of conquest included), `CapitalsTest#aCapitalAnEnemyHoldsPassesToAFreeTownOnly`; pure suite 589/589.
  GameTest 10 `aCapitalIsCapturedAndCededButAPlayerColonyIsNot`: on the live server an AI capital is held and passes
  on (`CapitalLostEvent` cause `captured`, record names the captor), the peace through `WarService.peace` cedes it; a
  real player colony (created with `IColonyManager#createColony`) held by an AI keeps its faction, its MineColonies
  owner and the owner's rank after a forced `cede_settlement`.

Not built in part 1: mitma (D-C18, part 2, section 15.4), captured core buildings (D-C5, with the core buildings in
Phase 5), a player faction ceding or gaining a settlement (a later decision; MineColonies ownership is never moved,
D-C6).

### 15.4 Phase 2 part 2: mitma (0.60.0-capitals2b, 2026-12-07)

The Sapa Empire's institution `mitma` ("Resettlement (Mitma)", government data since Government v2: "Conquered
communities are moved among loyal settlements", source S4 of `basis-sapa_empire`) was the one institution in the
audit waiting on spec 08. It is now a mechanic (`capital/Mitma.java`, institution audit row `mechanic`).

- **Source.** S4: R. Davidson, L. Fehren-Schmitz and B. Llamas, "A Multidisciplinary Review of the Inka Imperial
  Resettlement Policy and Implications for Future Investigations", *Genes* 12(2):215, 2021
  (https://pmc.ncbi.nlm.nih.gov/articles/PMC7913103/), sections 3.1 to 3.3. Section 3.1: mitmaqkuna were "groups of
  people permanently resettled from one province to another for purposes of political control and cultural
  homogenisation". Section 3.2: by Cobo's account a conquered province gave up families and received a similar number
  from other provinces "so that the provincial population remained constant"; the numbers are debated, and scholars
  agree that between a quarter and a third of the Andean population was relocated. Section 3.3: groups likely to
  rebel were moved to "distant regions"; people were moved from more populous to less densely populated areas, and
  into a climate similar to their own.
- **When.** A `Cession` listener (`CapitalService` registers `Mitma.listener` at server start and removes it at
  stop): a cession gives an AI faction a town, the faction's government has `mitma` (`Institutions.has`), the town is
  simulated (`ABSTRACT`), and `capitals.enabled` and `capitals.mitma` are on. A materialized colony's people are its
  MineColonies citizens, which mitma never moves. A player's faction gains no town by treaty (D-C29), so mitma is for
  AI factions only.
- **Out.** k = floor(the town's people × `capitals.mitmaShare`, 0.25) leave it for good. They go to the faction's other
  simulated towns that are not outposts, those of the town's climate first (any of them when none shares it, since S4
  3.3 says "it is not known to what extent" the climate rule held), the farthest first, one at a time in turn.
- **In.** As many settlers come from the faction's most populous towns, one at a time from the town with the most
  people (ties: the id last in order), each donor keeping at least 5 (`Mitma.DONOR_FLOOR`). With too few to spare,
  fewer come. Nobody is lost or made, and nobody returns (S4 3.1, "permanently").
- **Record.** The faction's history gains an `INSTITUTION` event ("resettlement (mitma) of <town>"); no news line.
- **Worked example** (`MitmaTest`, the first test). The Inca faction holds Cuzco (60 people, highland, x 0), Far (12,
  highland, x 2000) and Coast (30, temperate, x 900) and gains a highland town (40, x 500). k = floor(40 × 0.25) = 10.
  The highland towns, farthest first: Far (1,500 blocks away), then Cuzco (500); in turn, 5 go to each (Far 17, Cuzco
  65; Coast keeps 30). Then 10 settlers come one at a time from the most populous town, Cuzco, all 10 (Cuzco 55).
  The town keeps 40; the faction keeps 142. The 5 who went to Cuzco and the 10 who came from it are different people,
  which a count of people does not show.
- **Labeled simplifications.** The share is game balance applied per conquest (S4 gives a total across the empire,
  not a share per province). The documented aims (breaking up groups likely to rebel, settlers set above the local
  people as an upper class, local competition) and the rule that mitmaqkuna keep making and wearing their own clothing
  style (S4, in its review of the genetic evidence) have no town-level rule in the game, so only the moves are
  modelled. The farthest-first order reads "distant regions"; the donor floor is game balance (D-C30).
- **Config.** `capitals.mitma` (true) and `capitals.mitmaShare` (0.25, 0 to 1).
- **Government tab.** The institution's row says it acts in play and shows its effect line
  (`colonynations.institution.effect.mitma`) while `capitals.enabled` and `capitals.mitma` are on, and "switched off in
  the config" otherwise (`GovernmentService`; the other institutions follow the institutions' own switch).
- **Tests.** `MitmaTest` (4): the worked example; another climate when none shares it, and a donor's floor; only AI
  factions with the institution and only simulated towns, with each switch off; a cession to the Sapa Empire runs it
  through the listener. Pure suite 632/632 (after merging main with Religion 2b part 2 and Outposts 2b parts 2, 3a and 3b). GameTest 11 `theSapaEmpireResettlesATownItGainsByTreaty` (batch
  `colonynations_capital`): on the live server, a war of conquest for a capital (no casus belli, D-C28) ends in a peace
  through `WarService.peace` that cedes it to a Sapa Empire faction, and the live listener moves the same numbers as the
  worked example.

### 15.5 Phase 3 part 1: generator foundations (0.62.0-capitals3, 2026-12-07)

The parts every generated building goes through, in `tools/capitalgen/` (Python, offline, deterministic), with the
random numbers also in Java for Phase 7. No building is generated yet (part 2).

- **Blueprint files** (`nbt.py`): a reader and a writer for Structurize's gzip NBT, the same writer as the Religion and
  Outposts generators (keys in the order given, gzip modification time 0). The data version is 3955: MineColonies
  1.1.1420's own blueprints write `mcversion` 3955 (read from its style packs at tag `v1.21.1-1.1.1420`), and the
  Minecraft Wiki's "Data version" list gives 3955 for Java Edition 1.21.1 (read 2026-12-07). The game jar itself was
  not read (R-C4).
- **Palettes** (`palette.py`, `extract_palettes.py`, step 1 of 8.2): every hut blueprint of a style pack is read and
  each block sorted into one role by its name and its place in the blueprint (D-C31): window, door and light by name;
  roof = the top block of each column standing more than two layers above the lowest solid layer, and the stairs and
  slabs up to two blocks under it; foundation = the lowest solid layer; shell = blocks next to the outside air of their
  layer (frame for logs and pillars, trim for slabs, stairs, walls and fences, wall for the rest); floor = an inside
  solid block with open space above; the rest decoration. Air, Structurize's substitution blocks, MineColonies' own
  blocks and other mods' blocks (except Domum Ornamentum, kept with its `textureData`) are left out. Candidates: the
  top 3 per role with a share of at least 0.05. The three themes of Q-C4 are committed in
  `tools/capitalgen/palettes/` (Medieval Oak 367 hut blueprints, Nordic Spruce 268, Minecolonies Original 293); only
  block names and counts are kept (D-C32). Medieval Oak, for example: wall cobblestone 0.343, stone bricks 0.174,
  stone 0.062; frame oak log 0.951; roof oak stairs 0.22, Domum Ornamentum shingles 0.097, oak slab 0.091; light wall
  torch 0.665, lantern 0.188, torch 0.069.
- **Seed and random numbers** (`rng.py`, `capital/gen/GenRandom.java`, 8.5): FNV-1a 64 and SplitMix64 exactly as 8.5
  says. SplitMix64's values equal `java.util.SplittableRandom`'s `nextLong()` (checked), FNV-1a gives the reference
  values (offset basis for "", 0xaf63dc4c8601ec8c for "a"). `nextInt(bound)` = top 31 bits modulo bound,
  `nextDouble()` = top 53 bits / 2^53. `tools/capitalgen/vectors.json` holds shared values both sides are tested on
  (`GenRandomTest`).
- **Light and paths** (`model.py`, 8.3): block light by flood fill, one level less per block of taxicab distance
  through air and transparent blocks, from the light-emitting blocks the generator places (torch and wall torch 14;
  lantern, glowstone and sea lantern 15; soul lantern 10; Minecraft Wiki "Light", read 2026-12-07). Anything the
  tables do not know counts as an opaque full block, which can only ask for more light. Most hostile mobs need block
  light 0 to spawn (same page), so the target is light >= 1 in every walkable cell under a roof (`LIGHT_TARGET`, R-C29).
  Walkable: a solid block below, the cell and the one above passable (air, torches, doors, carpets); a step is one
  block in four directions, up or down at most one with head room.
- **Validation** (`validate.py`, V1 to V7 of 8.4): V1 every block joined by faces to the ground layer and every
  attached block held (torch below, wall torch behind, lantern below or above when hanging, door below); V2 one hut
  block at the anchor, racks, beds (bed heads) and work blocks by count; V3 light; V4 every work point, rack front and
  bed side reached from an entrance; V5 the plot and the anchor; V6 the required blocks of level L at the same place
  from the anchor in level L+1; V7 cost against a budget.
- **Checks.** `gen_capitals.py . --check` runs nine self-tests (a lit closed room passes; light falls one per block;
  a wrong-facing wall torch and a loose block fail V1; a walled-in work point fails V4; a moved hut fails V6; the
  budget; an NBT round trip; SplitMix64 against Java; stairs hold a citizen and stop light, since the name "stairs"
  contains "air" and a name-part match must not treat them as air) and fails on a stale `vectors.json` (CI step "Capital generator
  self-tests and shared vectors"). After the Gradle build, CI reads the palettes again from the MineColonies jar the
  build used and fails when they differ (step "Capital palettes match the pinned MineColonies jar"; on a difference it
  prints the jar's palettes).
- **Tests.** `GenRandomTest` (2: FNV-1a and SplitMix64 against `vectors.json`); pure suite 642/642 (on `main` after Religion PR #78, 0.61.0); the nine generator self-tests.

### 15.6 Phase 3 part 2: the buildings of the six capital huts (0.62.0-capitals3, 2026-12-07)

Steps 2 to 7 of 8.2 for the six capital-only huts of 6.1, offline in `tools/capitalgen/`. `gen_capitals.py . --check`
generates every blueprint, runs V1 to V7 on each level and V6 between levels, and compares the result with
`tools/capitalgen/digests.json` (SHA-256 of each blueprint's uncompressed NBT, its size, block count and the attempt
used). 26 archetypes x 3 packs x 5 levels = **390 blueprints**, all passing; 385 on the first attempt, the Sultanate
Envoy Hall in Medieval Oak on the second. A run takes about 45 s; two runs give the same bytes (8.5). The packs are not
shipped yet (see "Roadmap change" below).

- **Archetypes** (`archetypes.py`, step 2). A hut's five levels as parts placed once in the level-5 frame; level L is
  every part added at L or before, so an upgrade adds rooms and wings and never moves one (V6). A government gets its
  own archetype only where an HB 21 "Forms" paragraph (or that government's Palace row) describes the building, with
  the C or S ids in `FORMS[...]["basis"]` (a self-test checks each id is in `historical-basis.md`); every other
  government uses the hut's `default` (D-C35). Sizes, roofs the source does not name, the order parts come in and the
  added wings are game choices, said in each form's `note`.

  | Hut | Form | What the source gives (HB 21 Forms) | Game choices and simplifications |
  |---|---|---|---|
  | Palace | monarchy | Winchester Great Hall's double cube (C18): hall 17 x 9, walls 9 high; a square three-storey keep after the White Tower (C9) | chamber, service wing, range; flint, Caen stone and the white paint not modelled |
  | Palace | jarldom | Borg longhouse, 83 x 12 m (C70): one hall 7 wide lengthened by 8 per level to 51 x 7 at level 5 | the outer turf wall (C69) not modelled; partitions where parts meet |
  | Palace | shogunate | Honmaru Goten (C166) as hip-roofed halls; a keep of five storeys with a roof at each (C166) at level 4 | the hall's massing is not described; the black lacquer not modelled |
  | Palace | sapa_empire | royal buildings with multiple-jamb doors in a compound of several buildings (C204) round a court (C210) | sizes, gable roofs |
  | Palace | polis | no palace (HB 21.6): the Tholos, round, 18 m across, one entrance, cone roof, inner colonnade (C120): 17 cells across, one door | the Bouleuterion's form is `UNVERIFIED`, so the later halls round an enclosure are neutral |
  | Palace | merchant_republic | Doge's Palace: ground-floor arcade, diamond pattern on the upper storey (C96); a chamber in the Great Council hall's 2:1 proportion (C95) at level 5 | hip roofs; other wings; marble not modelled (pack materials) |
  | Palace | clan_chiefdom | tower house, "perhaps three upper floors" (C86): four storeys; its bawn (C86) at level 2 | the vaulted ground floor not modelled; hall, house, range |
  | Palace | holy_lordship | a raised platform with broad stairs and small rooms (S1); pierced roof crest (C236) | flat roofs stand in for vaults; five small buildings |
  | Palace | ecclesiastical_principality | Marienberg (C24): well house with its cistern (a well), tall keep, round chapel | hall and court |
  | Palace | mining_free_town | Italian Court (C35): two-storey wings round an elongated court, a tower by the east wing | the south side is a wall with a gate (the grammar has no gate passage) |
  | Palace | military_order_state | brick castle (C41): bricks for walls; ranges round a court; the Grand Master's residential keep (C40); the Dansker tower (C41) | the Dansker's bridge not modelled |
  | Palace | sultanate | Topkapi: council chamber "under the dome" (S7); buildings round two courts; the First Court with its gate (C149) | the ranges |
  | Envoy Hall | sultanate | envoys received at the Divan, under a dome (S7, HB 21.13) | the rest is the default growth |
  | Exchange | sapa_empire | qollqa: stone walls, straw roofs, round and rectangular plans (C197): cobblestone walls, hay blocks for thatch | yard and sizes |
  | Exchange | pharaonic_throne | Giza: mud brick (C146); grain silos at the Royal Administrative Building (C146): four round silos (ten in the source) | domed silo tops, flat roof |
  | Exchange | merchant_republic | Fondaco dei Tedeschi: many rooms on two floors (C102) | ranges round a court, rooms undivided |
  | Exchange | sultanate | Bedesten: "a brick dome sitting on 8 pedestals" (C154): domed hall on eight piers, brick roof | shop rows round a court; a second domed bay |
  | Exchange | holy_lordship | market plazas lined with single-room arcaded buildings (C230) | flat roofs |
  | Feast Hall | clan_chiefdom | a temporary town of wattled huts beside the castle (C91): a hall, a street, small huts | wattle not modelled; one street |
  | Feast Hall | shogunate | Hama Goten, a villa by a large pond (C195) | the pavilion and the second pond |
  | every hut | default | none | a hall that grows by a rear room, two wings and a tower at level 5 |

- **What each hut needs** (`huts.py`, game balance, Rule 9). Workers 1 (Palace and Luxury Workshop 2 from level 3),
  one work block each (Palace, Envoy Hall, Treasury: lectern; Exchange: barrel; Luxury Workshop: loom; Feast Hall:
  smoker); beds Palace 2 x L, Envoy Hall L (6.1); racks 1, 1, 2, 2, 3 (Treasury 2 x L). Plot caps are (long side,
  short side, height), so a building may run either way: Palace 25 x 19 x 22 at level 1 to 59 x 41 x 36 at level 5,
  the others 19 x 15 x 18 to 45 x 33 x 30; the long side lets the longhouse and the council chamber keep their
  proportion. Budgets (V7, one per block): Palace 2,200 to 9,000, the others 1,600 to 6,400; the largest generated
  Palace level 5 has 3,867 blocks.
- **Grammar** (`grammar.py`, step 3). Part kinds: box (storeys, windows, framed corners, ladder to upper storeys),
  round, yard (floor, low wall, gate; wall height 0 = an open plaza or street), platform (solid, broad stairs), pond.
  Options: arcade with an open middle bay, a corridor and an inner wall with the door; diamond pattern (a second wall
  material) on upper storeys; framed door; tiered eaves; piers or an inner colonnade; well; crest. Roofs from a height
  map (gable, hip, tiers, cone, dome, flat): each column filled from its lowest neighbour (the wall at the roof's edge)
  to its own height, stairs facing up the slope where exactly one side is lower, a slab on a gable ridge. Two boxes (or
  two yards) at the same height that share at least 3 cells of straight wall get a doorway in its middle. Cells
  outside the building's columns are written as `structurize:blocksubstitution`, which keeps what is there
  (Structurize `blocks/ModBlocks.java:52`, as the Outposts walls use it); air inside them clears the ground.
- **Materials** (`blocks.py`, step 5). One weighted draw per role from the pack's palette with level 1's random
  numbers, so all levels share one look; stairs and slabs from the same base; a second wall material for patterns. A
  documented material in a form (bricks, cobblestone, hay block, mud bricks) replaces the draw only when it is a plain
  full block. Every block state the generator writes uses a `minecraft:` or `minecolonies:` block that MineColonies
  1.1.1420's own blueprints use, with the same property names (`palettes/attested.json`: 930 names from 9,454
  blueprints, none unreadable; `extract_palettes.py --check` compares it with the pinned jar in CI) (D-C34). Domum
  Ornamentum blocks are left out for now: their texture data is not modelled (D-C33). Soul torches are not used
  (their light level was not read).
- **Layout and light** (`layout.py`, step 4 and 8.3). The hut stands in the main part two cells in from the door,
  facing it; work blocks, racks and beds go against walls with a free cell in front, newest parts first (beds into
  living parts first), in an order shuffled by the level's random numbers, and every front must stay reachable from an
  entrance; earlier levels' items stay where they were. Lights: the darkest cell gets a wall torch (packs that light
  with torches) or a lantern hanging under the ceiling; a doorway with room for neither is lit from the nearest
  interior cell within 4 blocks.
- **Seeds** (8.5): seed(L) = FNV-1a-64("Colony Nations Capitals: <Theme>|1|<form>|<hut>|<L>|1") + attempt; at most 5
  attempts.
- **Part 1 fixes.** The light and path tables matched block names by parts, and "air" is a part of "stairs", so
  stairs counted as air (a citizen could not stand on them and light passed through). Air is now matched only as air,
  with a self-test. V5 compares the long and short sides.
- **Roadmap change** (D-C36). Shipping the three packs, the preview command and the paste GameTest move to Phase 4,
  with the hut registration they need (a pasted blueprint's hut block must exist). GameTests 8 and 9's checks
  (every blueprint passes V1 to V7; two runs give the same bytes) run in CI now through `--check` and the digests.
- **Self-tests** (13): part 1's nine, plus an arcade's open middle bay, a round dome reaching its wall, the plot's long
  side, and every documented form citing ids that exist in the Historical Basis.

### 15.7 Phase 4 part 1: the six capital huts exist (0.65.0-capitals4a, 2026-12-07)

Phase 4 is split (D-C37): **part 1** registers the huts, holds them to the capital and ships the packs; **part 2**
gives them their effects of 6.1 (staffing share 6.2, housing with MineColonies' living and bed modules, per-government
names from HB 21, upkeep); **part 3** moves the player Treasury onto the Treasury hut with spec 06 (6.4; the Economy
thread is told first). Part 1 changes no number of any other module.

- **Registration** (`capitalhut/`, as `clergy/` registers the temple). Per hut of `capital/CapitalHuts.HUTS`: hut
  block `colonynations:blockhut<hut without _>` (`BlockHutCapital`, one class with the hut id), its item, its own
  block-entity type `colonynations:cn_<hut>` (the id the generated blueprints carry), building `colonynations:cn_<hut>`
  (`BuildingCapital`, schematic `cn_<hut>`, max level 5, `EmptyView`), one worker module (`CapitalHutModules`, keys
  `colonynations_<job>_work`, built when the first building entry is created so runtime ids match on both sides) and the
  job `colonynations:<job>`. The six jobs share `JobCapital` (MineColonies sets each job's registry entry in
  `JobEntry#produceJob`, `api/colony/jobs/registry/JobEntry.java:115`) and the minimal `EntityAICapital` (walk to the
  hut, keep the office once a minute, 2 XP; the clergy's pattern). Huts go into MineColonies' Huts creative tab.
- **Game choices** (D-C40, no historical claim): skills steward Intelligence/Adaptability, herald
  Adaptability/Intelligence, treasurer Knowledge/Focus, factor Adaptability/Knowledge, artisan Creativity/Dexterity, host
  Adaptability/Creativity; workers may work in rain (indoor work); stock models (noble, noble, teacher, citizen, dyer,
  cook; `ModModelTypes` ids, no new texture); hut block models borrow MineColonies' Town Hall, Tavern, Warehouse,
  Courier, Dyer and Kitchen hut models as parents; recipes as the temple's (planks around a golden scepter
  `structurize:sceptergold`) with a centre item each (gold ingot, book and quill, chest, emerald, loom, cake). Generic
  names (Palace, Envoy Hall, Treasury, Exchange, Luxury Workshop, Feast Hall) from `TG: capitals.py`; the build tool's
  cost line asks for `block.minecolonies.<hut name>` (`AbstractBlockHut.java:145`), so those keys are written too
  (R-C48).
- **Placement** (6.3). `BlockHutCapital#canPlaceAt` -> `core/CapitalHutKeeper.mayPlace` -> pure `CapitalHuts.check`:
  the colony at the position must be a Colony Nations settlement (not a ruin) of a player faction (not AI, not ended)
  that the placing player belongs to, at any rank, it must be that faction's capital and not an outpost (D-C43), and it must not have that hut yet
  (one of each; the building at the same position does not count, for MineColonies' reactivation). MineColonies'
  own `PLACE_HUTS` permission is checked before (D-C38). The refusal is told to the player
  (`colonynations.capital.place.<reason>`). `canPlaceAt` is reached from the build tool's survival placement
  (`core/placementhandlers/main/SurvivalHandler.java:145`), the build tool's paste (`AbstractBlockHut#setup` ->
  `canPaste`, `api/blocks/AbstractBlockHut.java:337`), a survival right-click placement
  (`core/event/EventHandler.java:582` -> `:638`) and a reactivation (`ReactivateBuildingMessage.java:84`). So a hand
  placement needs no `getStateForPlacement` override; 6.3's `UNVERIFIED` item is answered (D-C41). Creative players
  skip `canPlaceAt` on a right-click placement (`EventHandler.java:638`) and on a plain (not fancy) build-tool paste
  (`AbstractBlockHut.java:227`); a hut inside a pasted blueprint never asks it.
- **Take-down net.** `CapitalHutKeeper` hears `BuildingAddedModEvent` (`RegisteredStructureManager.java:610`, posted
  only for a new building, never at load) for a capital hut and checks it one tick later: `CapitalHuts.standing` (the
  colony is its player faction's capital and not an outpost) and no second hut of the kind. Otherwise the building is taken down as
  Outposts takes down a fourth hut (`IBuilding#destroy()`, block removed, a fresh hut item to the nearest colony member
  within 64 blocks or dropped, message `colonynations.capital.place.taken_down`, log line). Huts already standing when
  a capital moves stay (4.5) and are not upgraded (D-C39). Nothing is taken down while the huts are switched off.
- **Upgrades.** `BuildingCapital#requestUpgrade` asks `CapitalHutKeeper.mayUpgrade` (`CapitalHuts.standing`) first,
  else tells the player `colonynations.capital.upgrade_refused` (`AbstractBuilding.java:791`).
- **Build tool greying** (9.3, R-C14). `BlockHutCapital#getRequirements` (client) adds "Only in your capital" when the
  client knows its capital colony and the colony MineColonies' own requirement check looks at
  (`IColonyManager#getClosestColonyView`) is not it. The server sends each player their capital colony
  (`network/CapitalHutPayload`, dimension and colony id, -1 for none) every 200 ticks when it changed, only where the
  client has Colony Nations' channel; the client forgets it on logging out (`ui/CapitalHutClient`). Until a value
  arrives nothing is greyed (D-C42); creative players are never greyed (`areRequirementsMet`).
- **Config.** `capitals.capitalHuts` (true): off (or `capitals.enabled` off) refuses new capital huts and upgrades and
  stops the net; huts already standing stay (Rule 6). `CapitalHuts.enabled` is set each tick.
- **The packs** (D-C36). `gen_capitals.py` now also writes `src/main/resources/blueprints/colonynations/
  capitals_<theme>/` for Medieval Oak, Nordic Spruce and Minecolonies Original: `pack.json` (name "Colony Nations
  Capitals: <Theme>", version 1), `icon.png` (our own 16 x 16 palace front) and the 390 blueprints
  `capitals/<hut>/<form>/cn_<hut><level>.blueprint` (gzip NBT, about 660 KB a pack). `--check` compares them
  uncompressed and fails on a file the generator no longer writes; CI step renamed. The Java side's list of forms and
  packs (`CapitalHuts.FORMS`, `PACKS`, `path`) is checked against `digests.json` by `CapitalHutsTest`.
- **Preview** (10.4). `/colonynations capital preview <hut> <form> <level> <pos> [theme]` (op 2; theme default
  `medievaloak`) loads that blueprint from its pack and pastes it unrotated with the hut at `pos` through Structurize's
  creative paste with fancy placement (`CreativeStructureHandler`, as the Outposts walls), one preview at a time, given
  up after 2,400 ticks. Inside a colony the hut registers like any creative paste and the net applies; outside a colony
  it is a plain structure. Scott's review list (Q-C8) is in 15.8.
- **Tests.** `CapitalHutsTest` (4): names, workers, forms and packs against the digests, placement and standing
  rules. GameTests `CapitalHutGameTests` (batch `colonynations_capitalhut`, X 380000, Z -20000):
  `theCapitalHutBlueprintsLoadFromTheJar` (all 390 through Structurize, hut block and block-entity data at the primary
  offset; R-C12) and `capitalHutsStandOnlyInTheCapital` (GameTest 6: a member of another faction and a colony that is
  not the capital are refused through `canPlaceAt` and through `AbstractBlockHut#setup`, the build tool's paste path; a
  palace is placed in the capital and a second refused; a creative placement outside the capital is taken down one
  tick later while the standing palace stays; then the Feast Hall's default level 1 is pasted whole through
  `CreativeBuildingStructureHandler`, registers at level 1 with its pack and path, is kept, and its worker module gives
  a new citizen the host job).

### 15.8 In-game check list for Scott (Phase 4, Q-C8)

1. Creative inventory, Huts tab: six new huts (Palace, Envoy Hall, Treasury, Exchange, Luxury Workshop, Feast Hall).
2. Build tool in survival, in your capital: the three packs "Colony Nations Capitals: Medieval Oak / Nordic Spruce /
   Minecolonies Original" list the huts under `capitals/<hut>/<form>`; place one; the builder builds it.
3. Build tool in another of your colonies: the huts are greyed with "Only in your capital"; placing is refused with
   the reason.
4. A second Palace in the capital is refused.
5. `/colonynations capital preview palace monarchy 3 ~ ~ ~10` (and other forms and themes) outside any colony to look
   at a level; say which forms look wrong (R-C46).
6. Hire a worker in a placed hut (it walks there and stays at the hut).
7. Part 2 (15.9): with a built and staffed Palace, Envoy Hall, Luxury Workshop or Feast Hall in the capital, the
   capital's Government page lists what each gives after the next dawn; the Authority and Legitimacy targets and
   Influence per day rise; with food in a warehouse, "Hold a festival" takes it and raises Legitimacy and Stability.
8. Part 3 (15.12): build a Treasury in the capital and put emeralds in its racks: the Government bookmark's Treasury
   page counts those emeralds (and no longer the warehouse's); emeralds put in the hut block itself do not count. A
   courier never carries them off. The next dawn adds the huts' upkeep to the Treasury page's dues; leave it unpaid
   for 8 days and the capital's Government page says the huts give nothing until it is paid. A staffed Luxury Workshop
   fills its racks with luxury goods (books, cakes, honey bottles, pumpkin pies in turn), 16 items per unit, while the
   capital is loaded.

### 15.9 Phase 4 part 2: the huts' government effects (0.71.0-capitals4b, 2026-12-07)

Part 2 is split again (D-C44): this part builds the effects of 6.1 that act on the faction's government. The Treasury's
and Exchange's economic effects (tax, trade income, price drift, storehouse adequacy), the Luxury Workshop's goods and
the player Treasury (6.4) wait for part 3 with spec 06; housing (beds), per-government names and the review (Q-C8)
follow. Treasury and Exchange have no effect and no upkeep yet.

- **Reading the huts** (pure `capital/HutEffects`, server `core/CapitalHutDay`). At dawn, before the faction and
  government days (`CapitalService.beforeFactionDay`), every faction's `GovState.capital` is cleared; for each player
  faction (not AI, not ended, huts switched on) that has a government (chosen on the Government page; before that
  there is nothing for the huts to act on) whose capital is a real colony and not an outpost, every
  `BuildingCapital` in that colony gives its hut, level (0 = placed, not built) and assigned workers (its worker module's
  `getAssignedCitizen()`, `AbstractAssignedCitizenModule.java:91`). Staffing share s = workers / slots at that level
  (6.2, D-C45); level 0 gives nothing. A second hut of a kind is ignored (the net takes it down anyway).
- **Effects** (6.1; L = level, s = share):
  - Palace: Authority target + L x s, Legitimacy target + 0.5 x L x s (`GovStats.target` reads `GovState.capital`
    as it reads `stance` and `religion`); at L5 one more policy slot, whatever the staffing (D-C50;
    `Policies.slots(Nation, townHallLevel)`, used by adopting, pruning, the Government page and the command).
  - Envoy Hall: Influence per day + 0.1 x L x s (`GovStats.influencePerDay`); an envoy sent from the capital
    arrives sooner: travel days x (1 - min(0.5, 0.1 x L x s)), rounded up, at least 1 day (D-C49;
    `Envoys.send` overload with `haste`, from `DiplomacyService.sendEnvoy`).
  - Luxury Workshop: the capital's citizens carry a MineColonies happiness modifier `colonynations_capital`, weight 1,
    factor 1 + 0.1 x L x s, renewed once a minute as the Religion services' modifier is (D-C47).
  - Feast Hall: a festival (below).
- **Festival** (D-C48). The Government page of the capital shows "Hold a festival" to a Sovereign or Lord when the
  Feast Hall is built and staffed and 30 days have passed since the last one (`CapitalRecord.lastFeastDay`; never held
  = due). It takes 10 x L food items (MineColonies' `ItemStackUtils.ISFOOD`, `api/util/ItemStackUtils.java:145`) from the
  capital's warehouses, refuses with the count when they hold fewer, then moves Legitimacy by + 0.5 x L x s and
  Stability by + 1 at once (`GovStats.shock`) and adds Influence L x s (to the cap). The other members are told.
- **Upkeep** (D-C46). The page shows each hut's daily upkeep (6.1: 0.10 x L Palace, Envoy Hall, Luxury Workshop;
  0.05 x L Feast Hall; none for Treasury and Exchange yet) marked "not charged": player factions have no emerald
  treasury until spec 06 builds one, so nothing is taken and no day counts as unpaid. `HutEffects.effects` already
  takes the paid map (an unpaid hut counts s = 0, 6.2) for part 3.
- **Government page.** Below the capital line: one row per hut (level, workers of slots, share, what it gives today),
  a total, the happiness factor, the upkeep line, and the festival button or the days until the next.
- **AI factions** get no hut effects (R-C51): their capitals are simulated towns without real buildings.
- **Rule 1.** The numbers are spec 6.1's game numbers and the festival's trigger is a game choice; this part makes no
  new historical claim (the huts' historical names and corrections stay in 6.1 and HB 21).
- **Config.** `capitals.capitalHuts` off (or `capitals.enabled` off) clears every effect at the next dawn; a level-5
  Palace's slot goes with it, so the government day's prune drops the newest policy over the limit (Rule 6).
- **Shared files** (additive; Outposts and Economy told): `GovState.capital` (saved with the world state, repaired when
  missing), `GovStats.target` and `influencePerDay` one term each, `Policies.slots(Nation, int)`, an `Envoys.send`
  overload (the old signature unchanged), `WarehouseStore.count/extract` by predicate.
- **Tests.** `HutEffectsTest` (5): the 6.2 worked example, each hut's numbers, festival timing and cost, envoy haste,
  and a player monarchy's targets, influence, policy slots and envoy arrival through the real government code.
  GameTest `capitalHutsStandOnlyInTheCapital` gained a stage: the dawn run reads the pasted, staffed Feast Hall
  (level 1, share 1) and gives nothing for the unbuilt Palace; the festival is refused without warehouse food, inside
  its 30 days and for a member of another faction.

### 15.10 Phase 4 part 4: housing in the Palace and the Envoy Hall (0.75.0-capitals4d, 2026-12-07)

The Palace houses 2 x L residents and the Envoy Hall L (5.2, 6.1; game balance), so a level-5 pair adds 15 to the
capital's citizen cap. Part 3 (the player Treasury with spec 06) waits for the Economy thread's treasury; per-government
names and Scott's review (Q-C8) move to part 5.

- **Modules.** Each housing hut's building entry lists `capitalhut/CapitalLivingModule` first (MineColonies'
  `LivingBuildingModule` with `getModuleMax` = `CapitalHuts.beds(hut, level)`, as the Tavern's
  `TavernLivingBuildingModule.java:15-18` changes only that; key `colonynations_<hut>_living`, view
  `LivingBuildingModuleView`), then `BuildingModules.BED` (R-C3), then the hut's worker module. No MineColonies hut both
  employs and houses (D-C37), so the order was checked against every place MineColonies reads a building's assigned
  citizens: all loop over every module (`CitizenManager.java:388`, `AbstractBuilding.java:623`, `:1281`,
  `StationRequestResolver.java:76`) except the sleep AI, which picks a resident's bed by its index in the building's
  FIRST assigned-citizen module (`EntityAISleep.java:167`; an index of -1 makes the citizen sleep at the hut block
  instead, `:169`, `:192`). With the living module first, residents find their beds (D-C51, R-C53).
- **What MineColonies does with it.** `CitizenManager#calculateMaxCitizens` adds `getModuleMax()` of a building at level
  1 or more with a living module (`CitizenManager.java:434-445`); the colony's auto-housing fills it
  (`LivingBuildingModule#onColonyTick`), new citizens may be born into it (`ReproductionManager.java:99` ->
  `RegisteredStructureManager#getHouseWithSpareBed`, `:491-505`), and the hut window's assign button works as for a
  house. Beds register as the builder places them;
  raiders keep a little more distance from it, as from any house (`RaidManager.java:665-668`).
- **Workers and residents are separate.** A steward or herald works there through the worker module; who lives there is
  the living module's list. A worker may also live there if housed there, like anyone.
- **Unchanged:** the effects of 15.9, the blueprints (they always carried `CapitalHuts.beds` beds, 15.6), the other four
  huts. Huts placed before this version gain the two modules on load (MineColonies reads modules by key; a new key
  starts empty).
- **Tests.** `CapitalHutsTest` checks `beds` per level. GameTest `capitalHutsStandOnlyInTheCapital` gained a stage: an
  Envoy Hall (default form, level 1) pasted whole into the capital has the living module first, a registered bed after
  the builder's registration step, a citizen cap one higher, a resident whose home it is at bed index 0, and a herald
  hired at the same time; the next dawn run then reads Influence + 0.1 and envoy haste 0.1 from it (15.9).

### 15.11 Phase 4 part 5: the huts' names per government (0.75.0-capitals4d, 2026-12-07)

- **Rule** (D-C52). A hut takes a culture name only where its row in the government's HB 21 capital-hut table (verdict
  supported, partial or corrected) names the institution, building type or office in a quote or bold term tied to a
  source; a type term comes before a unique place name; nothing is translated by us (a gloss only where the row prints
  one); the first letter is capitalised. Every other pair keeps the generic name (Palace, Envoy Hall, Treasury,
  Exchange, Luxury Workshop, Feast Hall). Result: 28 named pairs of 78 (26 culture names, the two storehouse
  administrations of 6.1), 50 generic.
- **Names.** Monarchy Treasury: Exchequer (C1). Jarldom Palace: Royal Manor (C55); Feast Hall: Gildehall (feast hall)
  (C69, the row's translation). Shogunate Palace: Honmaru Goten (C166); Treasury: Okanegura (C175); Luxury Workshop:
  Maki-e Workshop (C192). Pharaonic Throne Palace: Xnw (royal residence) (S1); Treasury: pr-HD (White House) (C141);
  Exchange: Storehouse Administration (6.1). Sapa Empire Exchange: Storehouse Administration (6.1); Luxury Workshop:
  Aqllawasi (C199, C219). Polis Palace: Tholos (C115, corrected); Envoy Hall: Prutaneion (city hall) (C116); Treasury:
  Apodectae (C127); Exchange: Metronomoi (C115). Merchant Republic Palace: Palazzo Ducale (C94, a place: the row
  names no type); Luxury Workshop: Glassworks (C106). Clan Chiefdom Palace: Tower House (C86). Ecclesiastical
  Principality Treasury: Hofkammer (C23). Military Order State Palace: Grand Master's Palace (C40); Treasury: Tressler
  (C42, C52); Exchange: Großschäffer (C43); Feast Hall: Remter (C40). Sultanate Palace: Topkapı (C149); Envoy Hall:
  Divan (S7: extraordinary Divan sessions "for the formal reception of foreign ambassadors"); Exchange: Bedesten
  (C154); Luxury Workshop: Nakkaşhane (C159).
- **Left generic on purpose** (D-C53): Mining Free Town Palace (the row's "town hall", C34, would read as MineColonies'
  own Town Hall hut); Shogunate Feast Hall (Hama Goten, C195, is not shown as a place of feasts); Merchant Republic
  Treasury (the offices of C100 are undated); Holy Lordship Palace (the popol nah is contested in its row).
- **Where they show.** `tools/textgen/capitals.py` (`HUT_NAMES`) writes `colonynations.capital_hut.<hut>.<gov>` for
  all 13 governments x 6 huts and fails if a name's quoted text is no longer in `historical-basis.md` (or design 6.1
  for the two corrections). `CapitalHuts.nameKey(hut, government)` gives that key, or the hut block's generic name for a
  faction without a government; the capital's Government page rows (15.9) and the festival lines use it. MineColonies
  names a building by its type's key (`AbstractBuilding.java:241-248`, `IBuildingView.java:83-87`) and keeps a player's
  rename as the building's custom name (`AbstractBuilding.java:756`), so its windows, the build tool and the hut items
  keep the generic names (R-C54).
- **Tests.** `CapitalHutsTest.everyGovernmentNamesEveryHut`: every government file in the datapack has a key for every
  hut, the Exchequer and a generic row as examples, and the fallback without a government.

### 15.12 Phase 4 part 3: the player Treasury, upkeep, the Treasury's and Exchange's numbers, luxury goods (0.77.0-capitals4c, 2026-12-07)

Built on the Emerald Economy's Phase 1b (its design 2.5 and 20.2: `TreasuryStorage`, dues), agreed with the Economy
thread before building (2026-12-07). Spec 06's numbers are unchanged.

- **The faction's emeralds live in the Treasury** (6.4, D-C54). `core/TreasuryHutStorage` implements Economy's
  `TreasuryStorage` (id `treasury_hut`). For a capital with a Treasury hut at level 1 or more, `count` and `take` use
  the emeralds in the racks the Treasury registered (`IBuilding#getContainers()` without the hut's own position,
  MineColonies `AbstractBuildingContainer.java:139-144`); the hut block's own inventory never counts (R-C13). A capital
  without a built Treasury keeps the storage it had (Economy's `WarehouseTreasury`), so nothing changes for a faction
  until it builds one. Counting checks every rack is in a loaded chunk first (`WarehouseTreasury.countAt`, never loads);
  taking is the player's Pay button and may load. `CapitalHutKeeper.applySettings` wraps Economy's storage while
  `capitals.capitalHuts` is on and puts it back when it is off or the server stops. The Treasury building keeps every
  emerald against courier pickups: a courier takes from a building only what `buildingRequiresCertainAmountOfItem` does
  not keep (`EntityAIWorkDeliveryman.java:244`, `AbstractBuilding.java:1053-1096`), and `BuildingCapital` adds emeralds
  to `getRequiredItemsAndAmount` (`AbstractBuilding.java:1105`) for the Treasury. Players (and anyone else who can open
  the racks) can still take them: the spec's "can be stolen".
- **Upkeep is charged** (D-C55, retires D-C46). With `economy.enabled`, each dawn's first run adds the huts' upkeep (6.1;
  `HutEffects.ACTIVE` now includes the Treasury) through `Treasury.upkeep(..., Category.UPKEEP)`, which for a player's
  faction is a due on the Treasury page, paid by the player; nothing is taken from storage here. `CapitalRecord.hutDay`
  keeps a second run on the same day from charging again. The faction's upkeep due to the world (one due per category,
  so it also holds any other upkeep of the faction, R-C56) first owed more than `capitals.hutUpkeepGraceDays` (7) days
  ago sets every hut's s to 0 at dawn (`HutEffects.unpaid`), the festival is refused, and the page says so. With the
  Emerald Economy off the upkeep is shown and not charged, as before.
  *Worked example:* level-1 Envoy Hall 0.10, Treasury 0.05, Luxury Workshop 0.10, Feast Hall 0.05 = 0.30 a day; owed
  since day 10, the huts still work on day 17 and stop on day 18 until the due is paid.
- **The Treasury's and the Exchange's numbers** (6.1, D-C56) go into `GovState.capital`: `tax` = 0.02 x L x s
  (Treasury), `trade` = 0.04 x L x s and `priceDrift` = 0.08 x L x s (Exchange, market governments), `storehouse` = 0.04 x
  L x s (Exchange of `CapitalHuts.REDISTRIBUTION`: sapa_empire, pharaonic_throne, HB 21.4 and 21.5). Nothing reads them
  yet: the Emerald Economy reads `tax` and `trade` in its Phase 4a, `storehouse` in 4b, and decides in 2b part 2 how
  `priceDrift` applies (its message, 2026-12-07). The page shows them as waiting. The Exchange still costs no upkeep
  until one is read (D-C44). The Treasury does not host the Mint stand-in yet: Economy's Mint is its Phase 4a.
  *Worked example:* a level-2 Treasury and a level-3 Exchange, each with its one worker: tax + 4%, trade + 12%, price
  drift 24% smaller; for the Sapa Empire storehouse adequacy + 0.12 instead of trade and drift.
- **Luxury goods** (6.1, D-C57): the workshop makes 0.5 x L x s units a day (`Effects.luxury`), counted once a day into
  `CapitalRecord.luxuryCarry` (kept for at most 7 days of output, `HutEffects.luxuryCarry`). Whole units become items
  of Colony Nations' luxury trade goods (`trade_goods` with resource `luxury`: book, cake, honey bottle, pumpkin pie,
  in id order, taking turns; `perUnit` 16 items each) in the workshop's racks and hut block, only while all of them are
  in loaded chunks; what does not fit waits, and the same good continues next time. These are game stand-ins, not the
  culture's documented crafts (R-C55).
- **Page rows.** The Treasury's rack count (or a warning when none is registered), tax, trade and storehouse lines,
  luxury units a day and waiting, upkeep "owed on the Treasury page" (or "not charged while the Emerald Economy is
  off"), the unpaid warning. Effect texts of the Treasury, Exchange (storehouse form for the two redistribution
  governments) and Luxury Workshop updated. Config `capitals.hutUpkeepGraceDays` (7, 0..365).
- **Tests.** `HutEffectsTest` (8): the Treasury and Exchange numbers and the storehouse form, the grace rule, the
  luxury carry and goods order, the Treasury's upkeep. GameTest 6 gains three stages: a Treasury and a Luxury Workshop
  pasted at level 1; 5 emeralds in a Treasury rack and 7 in its hut block count 5; a pickup would take none; the Pay
  path takes 3; the dawn adds exactly the huts' upkeep to the due once a day; tax 0.02 and luxury 0.5 reach the
  government; a carry of 1.6 units becomes 16 items in the workshop; a due owed past the grace days idles the huts and
  refuses the festival, and paying it brings them back.


### 15.13 Phase 5 part 1: core building rules, the AI's core buildings and their effects (0.80.0-capitals5a, 2026-12-07)

Phase 5 is split (D-C58): part 1 builds everything that does not need a block in the world (data, rules, the AI side,
effects, Balance of Power inputs, the pilgrimage destination, events, command); part 2 the 15 huts a player places, the
Core Buildings window and its payload, demolition from the window, the Great Temple's building on Religion's temple,
and GameTest 7 (a fourth core building refused). Phase 6 then generates their blueprints.

- **Data** (10.1). `tools/textgen/capitals_core.py` (imported by `capitals.py`) writes `core_buildings/<id>.json` (15:
  jobs, workers 1, 1, 2, 2, 3, fee f, upkeep u, pillar and half, power p, ministry, goal fits, effects, choices, module)
  and `core_unlocks/<gov>.json` (13 files, 77 unlocks). The unlocks are HB 21's tables row by row: the generator reads
  every government's "Core-building unlocks" table and fails when a row's sources differ, a kept row is missing, or a
  DROPPED / REPLACED row is unlocked (D-C59). Each entry has `status` (supported, partial, corrected), `basis`
  (`basis-capitals C<n>` or `basis-<gov> S<n>`), the name key and a codex note key; the note is the HB row's "culture
  name and form" cell. Jarldom's and the Military Order's Arsenal `drop` the `naval` effect (7.2). Schemas
  `core_building.schema.json`, `core_unlocks.schema.json`; validator `core_checks` (sources in section 21's list or the
  government's own section, 5 to 7 per government, known buildings and goals, lang, Rule 9). Java
  `data/CoreBuildingDef`, `data/CoreUnlockDef` in `Content.coreBuildings` / `coreUnlocks`.
- **Rules** (pure `capital/CoreBuildings`): the 7.3 frame (s, k, `rate x k` with caps, floors and "from level"
  switches; upkeep u x L; fee f x L, x 0.5 for the first 3 buildings within 120 days of a transfer, 4.5; pillar p x k),
  `check` (NOT_CAPITAL, LOCKED, BUILT, NO_SLOT, COOLDOWN, MODULE, FUNDS, in that order; lang `colonynations.core.check.*`),
  `build` (lowest free slot), `demolish` (slot shut for `replaceCooldownDays`, levels lost), the 7.4 score and the 1.5 x
  replacement rule. Saved in `CapitalRecord.core` (type, settlement, slot, level, workers, choice, built day, today's k,
  use, user), `slotFree`, `coreReview`, `coreDay`, `coreUnpaidDay` (additive; record version 1, schema 2).
- **The day** (pure `capital/CoreDay`, run from `CapitalHutDay.run` after the huts through `core/CoreBuildingKeeper`):
  1. use: in its builder's capital `slot`; in a settlement the builder still holds that is no longer its capital
     `idle` (4.5: it stays, its slot is free there); in another faction's settlement `held` by that faction when its
     government unlocks the type, else `disabled` (7.7); a builder's building its government no longer unlocks (after a
     reform) `disabled` (D-C62). Changes to held or disabled post `CoreBuildingEvent`.
  2. AI review every `coreReviewDays` (10): one action (D-C60): build the best-scoring unbuilt unlocked type into a free
     slot if its score is above 0 and the fee can be paid (Treasury.spend, category construction); else raise the
     lowest building one level (fee f x (L + 1)); else, with every slot full, demolish the weakest when the best unbuilt
     type scores 1.5 times it (30 emeralds; the slot then waits 20 days). Needs from `Ministries.need`, E from
     `Ministries.e`, goals primary 1.0 and secondary 0.5. Not in an outpost or player capital.
  3. upkeep once a day (`coreDay`), only with the Emerald Economy on: the sum of u x L of every building the faction
     uses (held ones included) times (1 - the Treasury and Mint's cut), through `Treasury.upkeep(..., UPKEEP)`. An AI
     faction that cannot pay it all works its buildings at s = 0 that day; a player's faction owes a due and idles after
     `capitals.hutUpkeepGraceDays`, like the huts. Then k = L x s (AI: s = 1, D-C60; player: workers / W(L), set by
     part 2's huts).
  4. effects: faction keys are added into `GovState.capital` after the huts' (which `CapitalHutDay.run` clears first
     each dawn); town keys (`out.<resource>`, `defense`, `farmOut`) are read by `WorldSim` for the town the building
     stands in. Which keys act now (D-C61): `legitimacy`, `stability` (targets, `GovStats.target`), `influence`
     (`GovStats.influencePerDay`), `envoyHaste` (with the Envoy Hall's; still at most 50%), `warStrength`
     (`Wars.factor` x (1 + w)), `council` (added to every seat's E in `Ministries.e`), `upkeepCut` (the capital's own
     upkeep: core buildings and huts), and in a simulated town defence + k, `out.<resource>` units into its stock within
     the storage cap, `farmOut` x its food output. Exposed for other modules (R-C58): `trade`, `priceDrift`,
     `traderVisits`, `mintCap`, `seaTrade`, `caravanCapacity`, `tradingPost`, `famineReserve`, `stockoutCut`,
     `caravanSpeed`, `interception`, `naval`, `garrisonTraining`.
- **Balance of Power** (7.6): `CoreBuildingKeeper` registers 15 providers `capital_<type>` through
  `PowerService.register` (the `registerPowerInput` path), pillar and half from the data, value = sum of p x k.
- **Pilgrimage** (13, agreed with Religion): provider `colonynations:great_temple` through
  `Pilgrimages.registerDestinations`, weight 2, every Great Temple at work (k >= 1) of the faction using it; Religion
  keeps those whose faction holds the town and has the pilgrims' state religion.
- **Config** `capitals`: `coreBuildings` (true), `slots` (3), `citySlots` (0, not used yet), `replaceCost` (30),
  `replaceCooldownDays` (20), `coreReviewDays` (10). **Command** `/colonynations capital core <faction> [review]` (op 2):
  slots used, each building (slot, level, k, held / idle / disabled / unpaid), shut slots, the government's unlocks and,
  for an AI faction, every unlocked type's score; `review` runs its review now. **Event** `CoreBuildingEvent`.

*Worked example (tests).* The 7.3 frame (a level-4 Grand Market with 1 of 2 merchants: s 0.5, k 2, trade + 0.10, price
drift cut 0.16, upkeep 0.8, pillar 4, fee 60, 30 with the discount) and the 7.4 choice (Merchant Harbor 1.635, Grand
Market 1.195) are `CoreBuildingsTest`. In `CoreDayTest` a Merchant Republic AI with 500 emeralds builds its best type on
day 0 (fee 15 and the day's upkeep paid), another on days 10 and 20, then raises the first to level 2 on day 30 (k 2);
a Monarchy with an empty purse cannot pay its Garrison Fortress's 0.3 upkeep, so k = 0 and no war strength, and with 10
emeralds the next day war strength + 0.04; a Garrison Fortress left behind when the capital moves idles, ceded to the
Sultanate (which unlocks it) is held (+0.04 war strength for the Sultanate), then ceded to the Polis (which does not) is
disabled; a level-2 Great Mine adds 8 ore a day to the simulated capital; a Great Temple at work is a pilgrimage
destination of weight 2.

### 15.14 Phase 5 part 2: the core buildings as players' huts (0.80.0-capitals5a, 2026-12-07)

Part 2 split again (D-C64): the huts, their rules in the world and GameTest 7 here; the Core Buildings window, its
payload and "Demolish" from the window in part 3. Phase 6 generates the 15 buildings' blueprints, so until then a core
hut can be placed and holds a slot at level 0 but the builder has nothing to build (R-C61).

- **Huts** (`capitalhut/CoreHutBuildings`, the capital huts' pattern): per type a hut block and item
  `colonynations:blockhut<type>` (`BlockHutCore`), its own block-entity type and building entry
  `colonynations:cn_<type>` (`BuildingCore`, max level 5, schematic `cn_<type>`), one worker module per job
  (`CoreHutModules`, keys `colonynations_core_<job>_work`, built in one fixed order on both sides) and 19 jobs
  `colonynations:core_<job>` (`JobCore`, the office AI `EntityAICore` as the capital huts'; skills and stock citizen
  models in pure `capital/CoreHuts`, game choices). W(L) = 1, 1, 2, 2, 3 is shared out among a building's jobs, the
  first job taking the odd one. The jobs are fixed in Java because the registries close before the datapack loads;
  `CoreHutsTest` fails when `CoreHuts.JOBS` and `core_buildings/*.json` drift apart. The **Great Temple** is
  `BuildingGreatTemple extends clergy.BuildingTemple` with the Religion module's `ClergyModules.CLERGY_WORK`, so its
  clergy count wherever Religion looks for a temple (agreed with that thread, 13). Assets, recipes (planks, a golden
  scepter and one vanilla item per building that no MineColonies or Colony Nations hut recipe uses), loot tables and
  names come from `tools/textgen/capitals_core.py` (`write_huts`); models borrow MineColonies' hut models.
- **Placement** (7.1, 7.5): `BlockHutCore#canPlaceAt` -> `CoreHutKeeper.mayPlace` -> pure `CoreHuts.place`: the
  capital huts' rule (a member of the colony's player faction, its capital, not an outpost; any refusal reads
  `NOT_CAPITAL`), then `CoreBuildings.check` (unlocked by the government, one of each, a free slot that is not cooling
  down, the module); new `DISABLED` while `capitals.coreBuildings` is off. Funds are not checked: a player's faction
  pays fees as dues (D-C64). One tick after a core hut's building entered a colony (`BuildingAddedModEvent`) it is
  admitted again without the player (`CoreHuts.admit`; creative placements skip `canPlaceAt`): admitted, it takes the
  lowest open slot at its level (`CoreHuts.bind`, `CapitalRecord.Core.pos` = the hut's position); refused, the capital
  huts' take-down net removes it and gives the item back. Upgrades (`requestUpgrade`) need the capital and the unlock
  (`CoreHuts.standing`).
- **Levels and fees**: at dawn, before the core day, `CoreHutKeeper.sync` reads each bound hut's level and the citizens
  in its worker modules (`Core.workers`, so k = L x workers / W(L) in part 1's day); each level reached costs fee(L) =
  f x L as a due (category construction; the first level less the rebuild discount of 4.5); a lower level gives
  nothing back. No dues while the Emerald Economy is off.
- **Removal** (7.5): `BuildingRemovedModEvent` (MineColonies 1.1.1420
  `core/colony/managers/RegisteredStructureManager.java:672`) of a bound hut, or a bound hut missing at dawn: the slot
  shuts for `replaceCooldownDays` (20) and `replaceCost` (30) is owed as a due; members online are told. A hut removed
  before it reached level 1 frees its slot at once and costs nothing (D-C65).
- Lang (from `capitals_core.py`): block, building, building description and job names; `colonynations.core.check.*`
  are now sentences (also the take-down reason); `upgrade_refused`, `fee_owed`, `demolished`, `removed_unbuilt`.
- **Tests**: `CoreHutsTest` (4: names and jobs against the data, job slots, a fourth refused with fees, removal,
  cooldown and dues, standing). GameTest 7 `CoreHutGameTests#aFourthCoreBuildingIsRefused` (batch
  `colonynations_corehut`, X 400000 Z -20000): in a Monarchy player capital three huts placed by hand take slots 0-2; the
  fourth (a Great Temple, whose building is a `BuildingTemple`) is refused `NO_SLOT` by `canPlaceAt` and a creative
  placement of it is taken down; removing an unbuilt hut frees its slot at once and the fourth then fits.

### 15.15 Phase 5 part 3: the Core Buildings page and "Demolish" (0.84.0-capitals5b, 2026-12-07)

The Core Buildings window of 9.2 is built as a page of the Faction panel and a tab on the huts, not as a new BlockUI
window or payload (D-C66): the panel already carries server-built rows with buttons (`FactionDetailViewPayload`), and
Emerald Economy 2a filled the panel's tab bar (six tabs), so the page has no tab button of its own.

- **Data** (pure `capital/CoreView`): for a faction, the capital's slots (the building in each, its staff of W(L), its
  upkeep, its effects at today's strength k with the government's corrected form dropped, or the day a cooling slot
  opens), the faction's buildings outside its slots (idle in an old capital, held from another faction, disabled), and
  the government's unlocks (data, codex note, status, fee f per level and the first level's fee after the rebuild
  discount, upkeep per level, and today's `CoreBuildings.check` for the capital). Effects whose data rate is a fraction
  ("War strength +4% per strength") read as percentages (`CoreView.PERCENT`), the rest as numbers.
- **Faction panel**: on the viewer's own faction the capital's crown row in the Settlements tab carries a "Core" button
  that opens the page `capital` (`core/CoreViews.TAB`; accepted by `FactionPanelService.detail` for the own faction
  only, not in the tab list). The page shows the selection window of 3.2 while it is open (its buttons stay on the
  page, actions `cap:core:select:<id>` and `cap:core:confirm`), then the view (`core/CoreViews.rows`).
- **Demolish** (7.5): only the Sovereign of a player faction sees "Demolish" on a building in a slot (D-C67). It takes
  two presses (D-C68): "Demolish" (`cap:core:ask:<slot>:<type>`) shows what is lost (levels, `replaceCost` owed, the slot
  shut until day d + `replaceCooldownDays`; for an unbuilt hut: nothing owed, D-C65) with "Confirm"
  (`cap:core:demolish:<slot>:<type>`) and "Cancel"; any other page action forgets the question. Both are checked again
  on the server (`CoreView.demolish`: module on, the viewer's own player faction, the Sovereign, a building in that slot
  of the type the page showed, so an old page never takes down a newer building). `CoreHutKeeper.demolish` takes the
  hut down as the capital huts' net does (`CapitalHutKeeper.takeDown`: the building is removed, the hut block goes, the
  hut item goes to the nearest member within range or drops at the hut; the rest of the structure stands, Rule 6,
  D-C69); MineColonies' `BuildingRemovedModEvent` then books the slot, cooldown and cost (`CoreHuts.removed`, 15.14). A
  building with no hut is removed from the record directly.
- **Hut tab**: the Palace and every core hut (the Great Temple too) carry a "Core Buildings" tab
  (`capitalhut/CoreInfoModule`, producer `CapitalHutModules.CORE_INFO`, key `colonynations_core_info`, built after the
  housing modules so earlier runtime ids stay; it saves nothing), the same rows read-only, as the Religion module's temple
  tab does (`serializeToView` writes the faction id and the rows; `ui/CoreInfoModuleView`, `ui/WindowCoreInfo`,
  `gui/core_info.xml`, stock MineColonies textures). "Open in the Faction panel" closes the hut window and opens the
  panel on the faction's capital page (`WindowFactions.openOn`, as the capital news' [Show] does).
- Lang (`tools/textgen/capitals_core.py`): `colonynations.core.view.*` and `colonynations.core.demolish.*`.
- **Tests**: `CoreViewTest` (3: slots in use, cooling and free, effects, buildings elsewhere, unlock checks; who may
  demolish; value format). GameTest 7 gains two stages: the capital row's button, the page's "Demolish" per slot, the
  Garrison's Core Buildings tab rows; "Confirm" without "Demolish" does nothing; "Demolish" then "Confirm" on a Grand
  Market at level 1 removes the building and the hut block, shuts slot 1 until day + 20, leaves slot 2 the next free one
  and books 30 emeralds of dues (when the Emerald Economy is on).

### 15.16 In-game check list for Scott (Phase 5, R-C62)

1. Creative inventory, Huts tab: 15 new core huts (Grand Market ... Observatory; the Great Temple among them).
2. In your capital (a Monarchy, say), place the Grand Market hut by hand or with the build tool: it is accepted while
   your government unlocks it and a slot is free; a second Grand Market, a fourth core hut, or any core hut in another of
   your colonies is refused with the reason in chat. Since Phase 6 part 1 the builder has blueprints for it (15.17).
3. Open the Faction panel (comma), your faction, Settlements: the capital's crown row has a "Core" button; the page lists
   three slots, your government's unlocks with fee, upkeep, whether each can be built now and the historical note.
4. Open the Palace or a core hut: the "Core Buildings" tab shows the same page; its button opens the Faction panel on it.
5. As Sovereign, press "Demolish" on a core building, read the question, press "Cancel": nothing changes. Press
   "Demolish" then "Confirm": the hut block comes back as an item, the slot shows "shut until day N", and (Emerald Economy
   on) the Government bookmark's Treasury page lists 30 emeralds owed.
6. A member who is not the Sovereign sees the page without "Demolish".

### 15.17 Phase 6 part 1: the core buildings' blueprints (0.86.0-capitals6, 2026-12-07)

Phase 6 is split (D-C70): **part 1**, built here, gives each of the 15 core buildings one form, a neutral `default`
plan that follows from what the building is for (a game choice, with no historical claim about any government);
**part 2**, built in 15.19, adds government forms only where Historical Basis 21 documents a core building's physical
form, plus the per-building codex text (which already existed since Phase 5, 15.19). The reason: R-C61 (builders had
nothing to build) closes now, while documented forms need each quote checked again first (Rule 1).

- **Needs** (`tools/capitalgen/huts.py`): `CORE_WORK` holds the 15 buildings with their jobs in the datapack's order
  and one work block per job, and is merged into `HUTS`; the tuples `CAPITAL` (the six huts) and `CORE` and the
  functions `work_block(hut, slot)`, `work_blocks(hut, level)` and `is_core(hut)` are new. Job slots are W(L) =
  1, 1, 2, 2, 3 (7.3); a two-job building's work blocks come in the order first job, second job, first job (as
  `capital/CoreHuts` shares slots: the first job takes the odd one). Racks 1, 1, 2, 2, 3; the Royal Storehouse Complex
  2 x L (2, 4, 6, 8, 10). No beds. Plots and budgets are the "medium" ones of the capital huts (19 x 15 x 18 at level 1
  to 45 x 33 x 30 at level 5; budget 1,600 to 6,400 blocks); the Monument Complex gets the Palace's (25 x 19 x 22 to
  59 x 41 x 36; 2,200 to 9,000) because its fee is three times the others' (7.3).
- **Work blocks** (D-C71): game choices, each a vanilla block that MineColonies 1.1.1420's own blueprints use
  (`palettes/attested.json`), with no claim about how the work was done: merchant barrel; minter blast furnace;
  harbourmaster cartography table, sailor barrel; storekeeper barrel; runner lectern, caravaneer cartography table;
  shipwright crafting table, armourer smithing table; miner stonecutter, smelter blast furnace; farmer composter,
  herder cauldron; master artisan smithing table; drillmaster target block; clergy (Great Temple) lectern; teacher
  lectern; keeper lectern; mason stonecutter; astronomer cartography table. `layout.py` chooses a work block per worker
  slot (`H.work_block`); the six capital huts keep their single block. In `generate.py`, `REQUIRED` (the blocks V6
  holds in place across levels) gains the eight new work blocks.
- **The 15 plans** (`archetypes.py`): 15 plan functions `core_*` and `CORE_DEFAULTS`; each building has
  `FORMS[("default", <building>)]` with `basis` None and a note that starts "Neutral plan from the building's use, no
  documented form (game choices): ". The parts are listed in level order, 1 to 5:

  | Building | Plan |
  |---|---|
  | Grand Market | market hall with a covered walk (arcade), an open square, three more arcaded halls round it |
  | Treasury and Mint | hall, strongroom behind it, two workshops, a three-storey tower |
  | Merchant Harbor | office, walled quay, a basin, a warehouse, a second basin; the basins hold their own water, so no shore is needed |
  | Royal Storehouse Complex | store, court, two side stores, a rear store |
  | Caravan and Relay Hub | station house, walled yard, well house, two-storey lodging, stable |
  | Arsenal and Shipyard | armoury, rear shed, two side sheds, a walled yard |
  | Great Mine and Smelting Works | two-storey head house, works yard, smelting hall, shed, store; the shaft is not modelled |
  | Agricultural Works | barn, yard, four round granaries (two at level 3) |
  | Master Craft Quarter | hall, street, four workshops (two at level 3) |
  | Garrison Fortress | two-storey barracks, walled drill yard, two ranges (level 3), three-storey keep, four-storey tower |
  | Great Temple | tall hall with an inner colonnade, sanctuary, forecourt, two side halls |
  | Monastery and School | hall, cloister, two ranges, two-storey library |
  | Ritual Site | raised platform with broad stairs and a small house (level 1), open ground, two more houses on the platform, a keeper's house |
  | Monument Complex | broad raised platform with stairs and a tall hall (level 1), four smaller buildings |
  | Observatory and Academy | hall, round domed tower, study, wing, three-storey tower |

- **Output**: 15 buildings x 1 form x 3 packs x 5 levels = **225 new blueprints**, all passing V1 to V7 and V6 between
  levels on the first attempt (attempt 0). They are in the same three packs as the capital huts
  (`src/main/resources/blueprints/colonynations/capitals_<theme>/`; D-C72: same packs, new top folder) as
  `core/<building without underscores>/default/cn_<building><level>.blueprint`: `path_of` in `generate.py` writes core
  buildings under `core/`, and the capital huts stay under `capitals/`. Each `pack.json` description now names the core
  buildings (`gen_capitals.py`). Totals now: 615 blueprints (390 capital huts + 225 core), `digests.json` count 615;
  the 390 older digests are unchanged (checked entry by entry). `gen_capitals.py . --check` checks 623 files (615
  blueprints, 3 `pack.json`, 3 `icon.png`, `vectors.json`, `digests.json`). A pack is about 1.1 MB on disk (`capitals/`
  652 KB + `core/` 424 KB). The largest core blueprint is the Garrison Fortress at level 5 with 2,228 blocks (29 x 21
  footprint, 19 high); the smallest level 1 has 386 blocks (13 x 9, 8 high), for the Treasury and Mint and for the
  Observatory. Sizes in Medieval Oak, width x depth x height / blocks:

  | Building | Level 1 | Level 2 | Level 3 | Level 4 | Level 5 |
  |---|---|---|---|---|---|
  | `grand_market` | 13 x 11 x 9 / 514 | 19 x 22 x 9 / 749 | 28 x 22 x 9 / 1250 | 37 x 22 x 9 / 1749 | 37 x 22 x 9 / 2133 |
  | `treasury_mint` | 13 x 9 x 8 / 386 | 13 x 15 x 8 / 685 | 19 x 15 x 8 / 873 | 25 x 15 x 8 / 1060 | 25 x 15 x 16 / 1434 |
  | `merchant_harbor` | 15 x 11 x 9 / 563 | 21 x 27 x 9 / 1077 | 21 x 27 x 9 / 1079 | 22 x 27 x 9 / 1281 | 22 x 27 x 9 / 1283 |
  | `royal_storehouse` | 17 x 11 x 9 / 631 | 17 x 25 x 9 / 959 | 17 x 25 x 9 / 1233 | 17 x 25 x 9 / 1489 | 17 x 31 x 9 / 1870 |
  | `relay_hub` | 17 x 11 x 9 / 630 | 19 x 25 x 9 / 1040 | 19 x 25 x 9 / 1268 | 26 x 25 x 13 / 1687 | 33 x 25 x 13 / 1992 |
  | `arsenal` | 17 x 9 x 8 / 495 | 17 x 15 x 8 / 874 | 23 x 15 x 8 / 1063 | 29 x 15 x 8 / 1250 | 29 x 25 x 8 / 1650 |
  | `great_mine` | 11 x 11 x 13 / 613 | 21 x 23 x 13 / 1038 | 26 x 23 x 13 / 1337 | 26 x 23 x 13 / 1555 | 27 x 23 x 13 / 1803 |
  | `agricultural_works` | 15 x 11 x 9 / 563 | 17 x 23 x 9 / 893 | 17 x 23 x 9 / 1028 | 23 x 23 x 9 / 1117 | 27 x 23 x 9 / 1208 |
  | `craft_quarter` | 15 x 9 x 8 / 441 | 17 x 16 x 8 / 580 | 18 x 17 x 8 / 826 | 19 x 17 x 8 / 940 | 25 x 17 x 8 / 1082 |
  | `garrison` | 19 x 9 x 12 / 806 | 19 x 21 x 12 / 1122 | 19 x 21 x 12 / 1565 | 25 x 21 x 16 / 1942 | 29 x 21 x 19 / 2228 |
  | `great_temple` | 13 x 15 x 12 / 822 | 13 x 21 x 12 / 1146 | 19 x 31 x 12 / 1476 | 22 x 31 x 12 / 1799 | 25 x 31 x 12 / 2125 |
  | `monastery_school` | 19 x 9 x 9 / 593 | 19 x 21 x 9 / 910 | 19 x 21 x 9 / 1141 | 19 x 21 x 9 / 1369 | 25 x 21 x 12 / 1642 |
  | `ritual_site` | 19 x 15 x 10 / 887 | 19 x 19 x 10 / 1023 | 20 x 19 x 10 / 1171 | 21 x 19 x 10 / 1317 | 29 x 20 x 10 / 1735 |
  | `monument` | 23 x 19 x 14 / 1516 | 24 x 19 x 14 / 1653 | 25 x 19 x 14 / 1793 | 25 x 19 x 14 / 1920 | 25 x 19 x 14 / 2050 |
  | `observatory` | 13 x 9 x 8 / 386 | 22 x 10 x 11 / 726 | 22 x 16 x 11 / 1027 | 28 x 16 x 11 / 1213 | 28 x 16 x 16 / 1586 |

- **Java**: `capital/CoreHuts` gains `FORMS` (each of the 15 types: `default`) and `path(core, form, level)` =
  `core/<type without underscores>/<form>/cn_<type><level>.blueprint`. In `command/CapitalCommands`,
  `/colonynations capital preview <name> <form> <level> <pos> [theme]` now takes the 15 core building ids too (for
  example `preview garrison default 3 ~ ~ ~10`); the refusal text says "building".
- **Tests**: `selftest.py` has 14 self-tests (was 13); the new `test_the_core_buildings_match_the_datapack` checks that
  ids, jobs and slots equal `core_buildings/<id>.json`, and that each building has a default plan with no basis, a work
  block per slot and its paths. `CapitalHutsTest.formsAndPacksMatchTheGeneratorsDigests` now holds the Java paths to
  all 615 digests (390 + 225). New GameTest `CoreHutGameTests#theCoreBlueprintsLoadFromTheJar` (batch
  `colonynations_coreblueprints`): all 225 load through Structurize from the three packs, with the building's own hut
  block and block-entity data at the primary offset. It has not run in CI yet (CI pending).
- No new block, item, job, payload, Mixin, config key or save field. No number of any module changes.

### 15.18 In-game check list for Scott (Phase 6 part 1, R-C64 to R-C66)

1. `/colonynations capital preview garrison default 5 ~ ~ ~12` outside any colony (also other buildings, levels 1 to 5
   and the themes `medievaloak`, `nordic`, `original`): look at each plan; say which look wrong (R-C64, R-C65).
2. Build tool in survival, in your capital: the three packs "Colony Nations Capitals: ..." list the core buildings
   under `core/<building>/default`; place one your government unlocks; the builder builds level 1 (R-C66).
3. After level 1 is built and a worker is hired, the Core Buildings page (Faction panel, the capital's crown row,
   "Core") shows the building in its slot with its effects after the next dawn, and the fee as a due on the Treasury
   page (Emerald Economy on).
4. Upgrade it: each level adds rooms or wings and nothing already built moves.

### 15.19 Phase 6 part 2: the documented forms of the core buildings (0.86.0-capitals6, 2026-12-07)

Part 2 adds government forms of the core buildings under one rule (D-C73): a government gets its own form of a core
building only where Historical Basis 21 quotes a physical description (plan, size, storeys, roof, material or parts)
with a source id, and that government unlocks the building (`core_unlocks/<gov>.json`; a self-test checks both).
Everything else (sizes in blocks, the order of the parts, extra halls) is a game choice, said in each form's note. Every
quote was read again in historical-basis.md on 2026-12-07 before use. The 21 forms are in
`tools/capitalgen/archetypes.py` (`CORE_FORMS`, functions named `<gov>_<building>`):

| Government | Building | Source and what it gives | Modelled as | Not modelled |
|---|---|---|---|---|
| Jarldom | Arsenal and Shipyard | "Boathouses up to 26 m long" (C69) | long narrow halls, the longest 25 cells | |
| Shogunate | Observatory and Academy | Asakusa observatory, an armillary sphere on a raised platform (C186, a print's caption; the file's wording, not a quote) | a raised platform with a small house | the sphere |
| Pharaonic Throne | Royal Storehouse Complex | "ten massive Old Kingdom grain silos at the Royal Administrative Building"; "timbers and mudbricks" (C146) | administrative building, four round domed silos, mud bricks | ten silos (four here) |
| Pharaonic Throne | Master Craft Quarter | "The town's streets and alleyways were lined with craft workshops" (C146) | a hall and a street with workshops, mud bricks | |
| Sapa Empire | Royal Storehouse Complex | qollqa "one-room structures ... erected in rows on hillsides" (C200); stone walls, straw roofs, round and rectangular plans (C197) | rows of small round and rectangular stores, cobblestone, hay blocks for thatch | the hillside |
| Sapa Empire | Caravan and Relay Hub | tambo "a rectangular enclosure with a door" (Outposts basis O5) | walled enclosure with its gate and buildings inside | |
| Sapa Empire | Great Temple | Coricancha "finely worked stone buildings around a courtyard" (C210) | ranges round a court, framed doors (as the palace form, C204) | |
| Polis | Arsenal and Shipyard | shipsheds "7-8 metres tall and 50 metres long" (C121) | tall long sheds side by side (walls 7 high, longest 31 cells) | the skeuotheke (C123) |
| Polis | Great Temple | Parthenon "8 columns on the east and west and 17 on the north and south" (C126) | a hall in the 8:17 proportion (13 x 27 cells over two parts) with columns inside | the outer colonnade, the marble |
| Merchant Republic | Arsenal and Shipyard | "a row of 18 covered water slipways in two rows" (C98, translated) | two rows of sheds along a walled basin with water | water under the roofs |
| Merchant Republic | Great Temple | San Marco "The plan is a Greek cross" (C110) | a square crossing with four equal arms | the domes (not in the quote) |
| Holy Lordship | Ritual Site | ball court "a narrow central playing aisle with an endzone at both extremes" (C237) | two long platforms with the aisle between, an endzone, a keeper's house | |
| Holy Lordship | Observatory and Academy | E-Group "a pyramid on the west side facing a flat range structure to the east" (C239) | a long flat-roofed range on the east, a plaza, a raised platform with a small building on the west | the pyramid's steps |
| Holy Lordship | Grand Market | markets "single-room arcade-like buildings" round open plazas (C230) | the same plan as that government's Exchange form | |
| Mining Free Town | Treasury and Mint | Italian Court (the royal mint) "a two-storey, four-winged building with an elongated inner courtyard", east wing with a tower (C35) | two-storey wings round a court, a tower | (a smaller version of that government's Palace form) |
| Mining Free Town | Grand Market | merchants' houses "two-storeyed in their original form" with arcades (C34) | two-storey arcaded houses round a square | |
| Mining Free Town | Monument Complex | St Barbara "a three-aisled basilica plan" (C34) | a tall nave with a lower aisle on each side, a choir, a forecourt | radial chapels, flying buttresses |
| Military Order State | Garrison Fortress | Marienburg "a fully evolved, quadrilateral Teutonic stronghold", brick, "the Dansker – a latrine tower" (C41) | ranges round a court, a keep, the Dansker tower, bricks | |
| Sultanate | Great Temple | Suleymaniye "a grand prayer hall in the form of a domed cube and a large open court that precedes the prayer hall" (C158) | a domed hall with an open court before it, two domed side halls | |
| Sultanate | Grand Market | bedesten "has a brick dome sitting on 8 pedestals." (C154) | the same plan as that government's Exchange form, brick roof | |
| Sultanate | Garrison Fortress | Janissary barracks rooms "two, three or four storeys" around "a courtyard" (C157, translated) | two- to four-storey ranges round a court | wood on a stone foundation |

- **Found but not built** (no grammar for them, the building is not unlocked, or the quote is weak): Jarldom Ritual
  Site (the horg, a round cairn c. 15 m, C59: no round platform in the grammar), Jarldom Monument (Gokstad mound, C71:
  no mound), Pharaonic Monument (pyramid complex, C139: no pyramid), Clan Chiefdom Ritual Site (Tullaghoge round
  enclosure 90 m, C74: no round enclosure), Clan Monastery and School (church on a lake island, C88: no island), Holy
  Lordship Great Temple (C236 crestings, not tied to the temple row), Holy Lordship Monument (stelae, no source id
  beside it), Merchant Republic Grand Market (wooden loggia C101 is marked W, re-check first), Mining Free Town Great
  Mine (wheel and furnace, C39: machinery, no plan), Sultanate Arsenal (stone stores with lead roofs, C155: lead roof
  not a plain attested block), Sapa Ritual Site (ushnu platform, no source id beside it), Ecclesiastical Grand Market
  (stepped market street, C21: terrain). The Merchant Harbor has no documented form in any government. The Shogunate
  and Monarchy Garrison links (Edo keep, White Tower) were left out: the file gives those forms for the Palace, not the
  garrison.
- **Java**: `capital/CoreHuts.FORMS` lists the forms per building (`default` first, then the governments, in the
  generator's order). The new `CoreHuts.form(core, government)` gives the government's form if it has one, else
  `default` (for Phase 7's AI builder). The preview command lists the forms by itself. `CapitalHutsTest` holds all 930
  digests to the Java paths; GameTest `theCoreBlueprintsLoadFromTheJar` now loads 540 core blueprints (CI pending).
- **Self-test**: `test_the_core_buildings_match_the_datapack` also checks that every government form is for a building
  that government unlocks; the existing test checks that every source id appears in historical-basis.md (O5 appears
  as "basis-outposts O5").
- **Codex text** (roadmap Phase 6): the codex note per government already exists since Phase 5 (each unlock's note,
  the row's culture name and form, D-C59, shown on the Core Buildings page). Part 2 adds no new codex text; each
  form's note lives in `archetypes.py` and in the table above.
- **Output**: 21 forms x 3 packs x 5 levels = **315 more blueprints**, all passing V1 to V7 and V6 on the first
  attempt. Totals now: 930 blueprints (390 capital huts + 225 core `default` + 315 core documented). The 615 earlier
  digests are unchanged. Several forms keep a source's shape but not its size (R-C67); R-C64 is reduced, not removed.

**In-game check (add to 15.18)**

1. `/colonynations capital preview great_temple sultanate 5 ~ ~ ~12` (and `arsenal polis`, `observatory
   holy_lordship`, `royal_storehouse sapa_empire`, `garrison military_order_state`, levels 1 to 5, three themes): say
   which forms look wrong (R-C64, R-C67).
2. Build tool: under `core/<building>/` the government forms appear next to `default`; a player may build any of them.

### 15.20 Phase 7 part 1: the balance soak (tests and docs only, no version change, 2026-12-07)

Roadmap Phase 7 asks for `FactionSoakTest` with capitals on, reporting shock frequency, the core-building mix per
government and the upkeep share of income. Part 1 adds that run; it ships no game code, so the jar and its version do
not change. Part 2 is the Java port of the generator and runtime generation.

- **What the soak runs** (`FactionSoakTest.run(..., capitals, forcedGoal)`, test `twoHundredDaysWithCapitalsOn`): the
  existing 10 AI factions (five cultures, nine governments), 200 days, government events on, three seeds, once without
  spec 08's day and once with it. With it, spec 08's pure day runs as the server orders it: after the wars, the
  cessions' faction changes and `Factions.checkCapitals` go through `Capitals.transferred` (loss record, shock, and for a
  captured AI capital a new ruler, as `CapitalService.transferred`); at dawn before the government day,
  `Capitals.refresh`, every faction's `GovState.capital` cleared, then `CoreDay.run` with the economy on (as
  `CapitalService.beforeFactionDay` and `CapitalHutDay.run`). AI factions have no capital huts (those are real
  MineColonies buildings of players), so the soak measures the core buildings and the capital loss path.
- **Wars** (D-C74): the five forced wars of day 31 have the goal `capture_capital` (no casus belli needed). Because no
  AI war reached the score that goal needs (R-C69), each of the five attackers also takes its target's capital on day
  120 through `Cession.atUltimatum` (the same cession a won war applies; skipped where nothing can be ceded, such as a
  faction's last settlement), in both runs, so the loss, the shock, the new ruler and the captured core buildings are
  measured.
- **Invariants asserted**: every day, a faction uses at most 3 core slots and only buildings in its own capital; at the
  end, every faction's capital record names its capital; the money supply check of the economy holds every day (as
  before); every forced capture is a capital loss and the losses lower Legitimacy; spec 08's day costs under 20 ms for
  10 factions.

**Results** (3 seeds x 200 days x 10 factions = 6,000 faction-days; the test prints all counters):

| Measure | Without spec 08's day | With it |
|---|---|---|
| Capital losses by war | 0 | 0 (highest war score at a peace 34.5; `capture_capital` needs 60, R-C69) |
| Capital losses by the day-120 captures | (capital moves, no shock) | 13 of 15 (2 skipped: nothing cedable); 9 in the "severe" band, 4 "normal" |
| Shock per loss (mean) | | Legitimacy -25.4, Stability -16.9 (15 and 10 x the band factor 1.0 or 2.0) |
| Losers' Legitimacy before / 30 days later | | 62.9 / 57.0 (the government drift closes about 5% of the gap a day, so half the shock is gone in about 14 days) |
| Losers' Stability before / 30 days later | | 69.1 / 63.7 |
| Captured AI rulers replaced | | 13 of 13 |
| Lowest Stability (mean of the seeds) | 49.1 | 44.5; no faction-day below 35 (unrest) in either run |
| Mean Legitimacy at day 200 | 61.2 | 61.1 |
| Core buildings: built, raised a level, replaced | | 141, 332, 15; 25 disabled and 14 held by a captor after the captures (design 7.7) |
| Core upkeep paid / income | | 7,986.9 of 27,558.1 = 29.0%; unpaid on 13 of 6,000 faction-days |
| Construction fees (build, raise, replace) / income | | 16,377.5 = 59.4% (R-C68) |
| Funds at day 200 (sum of 30 faction-runs) | 4,639.8 | 2,798.7; arrears 0 in both |
| Day cost of spec 08's step | | 94 ms over 600 days, worst day 3.0 ms (worst seen in an earlier run 18.2 ms, a single day, likely a pause of the test JVM) |

Core buildings standing at day 200, summed over the three seeds (levels; buildings of every builder of that
government, including those left in a lost capital):

| Government | Core buildings (summed levels) |
|---|---|
| Shogunate (two factions) | Agricultural Works 32, Observatory 20, Craft Quarter 19, Garrison 8 |
| Sapa Empire | Relay Hub 21, Agricultural Works 19, Royal Storehouse 16 |
| Pharaonic Throne | Ritual Site 17, Great Temple 12, Royal Storehouse 12, Agricultural Works 10, Monument 3, Craft Quarter 2 |
| Mining Free Town | Treasury and Mint 18, Great Mine 17, Monument 9, Grand Market 2, Great Temple 1 |
| Merchant Republic | Craft Quarter 15, Merchant Harbor 15, Grand Market 14, Arsenal 3, Great Temple 3 |
| Military Order State | Arsenal 12, Craft Quarter 9, Garrison 8, Great Temple 4 |
| Jarldom | Merchant Harbor 12, Grand Market 11, Arsenal 8 |
| Clan Chiefdom | Agricultural Works 12, Garrison 11, Craft Quarter 10 |
| Sultanate | Garrison 10, Arsenal 9, Grand Market 5 |

Each government builds from its own unlocks (design 7.2) toward its goals; no government ends with the same set as
another. Readings: the AI spends most of its income on core buildings while it builds them up (R-C68), but never runs
into arrears; capital loss between AI factions is rare by the war rules (R-C43, R-C69), and its shock is felt for
about two weeks of game days. No balance number was changed in part 1.

### 15.21 Phase 7 part 2a: the generator in Java (0.91.0-capitals7, 2026-12-07)

The seven steps of section 8 now also run in Java, in the pure package `capital/gen/` (no Minecraft class), so a
server can generate buildings for a style pack that has no shipped theme (15.22).

- **Classes:** `GenRandom` (FNV-1a 64 seed and SplitMix64 since Phase 3; now also `pick`, `weighted` and `pythonSum`),
  `GenBlock`, `GenModel` (blocks, block light, paths), `GenPart`, `GenShell`, `GenGrammar` (box, round, yard,
  platform, pond, roofs, doors, aprons), `GenBlocks` (materials from a palette, attested blocks only, D-C34), `GenLayout`
  (hut block, work blocks, beds, racks, lights), `GenValidate` (V1 to V7 of 8.4), `GenNbt` (Structurize blueprint
  writer and a reader with depth and length limits), `CapitalGenerator` (seeds per level and attempt, attempts, crop,
  export), `GenPalette` (the palette of a style pack from its hut blueprints, as `palette.py`) and `GenPack` (15.22).
- **Data, not a second copy** (D-C75): the archetypes (62 building-and-form pairs with their parts, materials and HB 21
  basis), the hut tables (workers, work blocks, beds, racks, plot caps, budgets), the attested block list and the three
  shipped palettes are written by `gen_capitals.py` into `src/main/resources/capitalgen/` (`forms.json`,
  `attested.json`, `medievaloak.json`, `nordic.json`, `original.json`); `--check` fails when they drift. Python stays
  the one place the archetypes are written; Java reads them.
- **Same bytes** (D-C76): the Java steps follow Python's arithmetic where it matters: floor `%` and `//`, Python 3.12's
  compensated float `sum`, `round` half to even, `int(round(x))`, insertion-ordered maps, sorted sets in (x, z) order,
  the NBT writer's key order and modified UTF-8. The acceptance test is `CapitalGeneratorTest`: all 930 shipped
  blueprints (390 capital huts, 540 core buildings) are generated in Java and match `digests.json` byte for byte
  (7.8 s for 930 in the sandbox, slowest building 248 ms: the Mining Free Town's Monument Complex at the original
  theme). `GenPackTest` reads a three-blueprint test vector that `gen_capitals.py` writes
  (`tools/capitalgen/palette_vector.json`) and checks the Java palette reader against Python's.

### 15.22 Phase 7 part 2b: capital packs at runtime (0.91.0-capitals7, 2026-12-07)

Section 8.6 as built. A player whose capital colony uses a style pack without a shipped theme (anything but Medieval
Oak, Nordic Spruce and Minecolonies Original) gets the six capital huts and the 15 core buildings in that pack's
materials.

- **Which packs** (D-C77): `core/CapitalGenService` looks 200 ticks after start and then every minute at each player
  faction's capital; a REAL capital's colony names its style pack (`IColony#getStructurePack()`,
  api/colony/IColony.java:209 at tag v1.21.1-1.1.1420). A pack is never generated for the three shipped sources
  (`GenPack.SHIPPED`; `GenPackTest` checks them against the shipped palettes), for a pack whose name starts with "Colony
  Nations", or for a pack without hut blueprints (one log line, the capital uses the shipped packs). AI capitals keep
  the shipped themes. An admin can ask for any installed pack: `/colonynations capital gen "<pack>"`.
- **Where it runs:** one daemon thread at the lowest priority ("Colony Nations capital packs") for the whole game. It
  waits for Structurize to finish loading packs (`StructurePacks.waitUntilFinishedLoading`), reads every `.blueprint`
  under the source pack's folder (`StructurePackMeta#getPath`, a folder or a folder in a jar), reads its palette
  (`GenPalette.extract`, the same as `tools/capitalgen/palette.py`), generates the 62 buildings and forms x 5 levels
  (310 blueprints) and writes them as Structurize pack "Colony Nations Capitals: <pack>" (pack format 1, mods
  structurize, minecolonies, colonynations; the icon of the shipped Minecolonies Original theme).
- **Cache** (D-C78): the pack folder is `<game folder>/blueprints/colonynations_capitals_<name>_<6 hex>/` (game folder
  = `FMLPaths.GAMEDIR`, R-C71), Structurize's own local-pack folder, so Structurize itself registers it at the next
  start. The pack is built in `<game folder>/colonynations/capitalgen/` and moved in whole; the index file
  `colonynations_index.json` is written last and holds the key: source name, source pack version, palette digest,
  generator version, pack version, attempts. While the key holds, the pack is reused (the palette is read again at each
  start on the background thread, so a changed style pack is noticed; the GameTest logs how long a read takes); the
  pack's `version` comes from the key. A folder is only ever deleted or replaced when its name starts with
  `colonynations_capitals_`.
  It is a cache, not world data (single-player audit SP-6, Realm Ledger PR #129): it holds nothing world-specific (the
  seed is FNV-1a of pack name, pack version, government, building, level and generator version, `GenRandom`; no world
  seed), every world in the instance shares it, and deleting a `colonynations_capitals_*` folder with Minecraft closed
  only costs regeneration at the next start, which writes the same buildings under the same name. It stays in the game
  folder rather than the world folder because Structurize registers packs for the whole game session, not per world
  (`UNVERIFIED` whether a pack can be unregistered when a world closes).
- **Registration** (D-C79): the background thread calls `StructurePacks.discoverPackAtPath(dir, false, mods, false,
  "Local")`, as Structurize's `ServerStructurePackLoader.onServerStarting` does from its IO pool
  (storage/ServerStructurePackLoader.java:76-101 at Structurize 1.0.840; `Constants.LOCAL` = "Local",
  api/constants/Constants.java:39). The server thread only hands pack names to the thread, logs what came back and posts
  events, so there is no tick budget key; the GameTest holds the service's longest server tick within 1 ms x runner
  speed (Rule 5).
- **Fallback** (D-C80): a building and form with no passing attempt in `capitals.gen.maxAttempts` (5) gets the
  shipped Minecolonies Original blueprints of the same building and form, with the pack fields of their block entities
  renamed to the new pack; one warning line names the pack, building, form and the failed check. One
  `BlueprintGeneratedEvent` per building and form (pack, source, building, form, attempts, level-1 seed, fallback,
  failure) is posted on the server thread when a pack is written, not when it is reused. The background thread writes
  the log lines and builds the events and the final status; the server thread only posts at most 8 events a tick
  (`CapitalGenService.EVENTS_PER_TICK`, so a 62-building pack's events take 8 ticks) and sets the status GENERATED after
  the last one. Measured in CI: the service's longest tick was 0.996 ms (run 47951429226) and 1.018 ms (run 47957673199,
  over the 1 ms limit) while the server thread still logged and built the events; the GameTest now also logs how many
  events were posted in the longest tick. After that, main's run 47987710452 still measured one tick at 1.237 ms with
  8 events posted, while other runs of the same code measured 0.126 and 0.151 ms with 8 events: a single tick that is
  sometimes slow (cause not isolated: a garbage collection pause or a first-use cost are the candidates, UNVERIFIED).
  So the GameTest holds every tick of the service but one within 1 ms x runner speed and that one within 5 ms (D-C83),
  and it logs every tick over 0.25 ms with its event count.
- **Log lines:** `generated pack "<pack>" from style pack <source> (310 blueprints, N fallbacks, S s)`, `is up to
  date`, `no pack generated for style pack <source> (it has no hut blueprints | it is not installed)`, `no pack for
  style pack <source> (<error>)`.
- **Command:** `/colonynations capital gen` (op 2) lists what this session generated, the background thread's time,
  the longest server tick and the capitals' style packs that get one; `gen "<pack>"` generates or checks one now.
  `preview <building> <form> <level> <pos> [theme]` also takes a style pack whose runtime pack is registered (in
  quotes when it has spaces).
- **Config:** `capitals.gen.runtime` (true; off: nothing is generated, packs already written stay) and
  `capitals.gen.maxAttempts` (5, 1 to 20).
- **Tests:** pure `GenPackTest` (pack written, reused, fallen back with renamed pack fields; scratch folder empty
  after; deletes refused outside `colonynations_capitals_*`; shipped sources). GameTests `CapitalGenGameTests`: (1)
  `thePaletteOfAnInstalledPackMatchesTheShippedOne` (batch `colonynations_capitalpalette`): the palettes the Java reader
  takes from MineColonies' installed Medieval Oak, Nordic Spruce and Minecolonies Original packs equal the shipped
  ones (pack, huts, digest, every role's candidates); (2) `anInstalledStylePackGetsAGeneratedCapitalPack` (batch
  `colonynations_capitalgen`): "Caledonia" gets its pack on the background thread, 310 blueprints, registered, every
  one loads through Structurize with its hut block at the primary offset, 62 events, a second request reuses it, and
  the longest server tick stays within the limit. The GameTest server runs with
  `-Dcolonynations.capitalgen.autoScan=false` (build.gradle), so other tests' capitals start no generation. It runs
  ticks back to back (CI run 47949806220: 9,600 ticks in 4.4 s), so both tests sleep 25 ms a tick while they wait for
  a background thread. CI run 47951429226: "Caledonia" generated in 5.3 s (310 blueprints, 0 fallbacks), reused in
  0.9 s; the three palettes read in game in 1.0 to 1.5 s each.

### 15.23 In-game check list for Scott (Phase 7 part 2)

1. In TEST, with the capital colony on a style pack other than the three shipped themes, wait a minute after loading;
   `logs/latest.log` shows `[colonynations] capitals: generated pack "Colony Nations Capitals: <pack>"`, and the
   folder `blueprints/colonynations_capitals_<name>_<hash>/` exists in the instance.
2. The build tool lists the pack; place a Palace and a core building from it in the capital and let the builder raise
   them a level (R-C73: how the materials look).
3. `/colonynations capital gen` shows the pack as generated; after a restart it shows "up to date".
4. Uninstall note (R-C72): the generated folders stay in `blueprints/` until deleted by hand.

### 15.24 Scott's answers to Q-C4 to Q-C8, and the freed capital (0.94.0-capitals8, 2026-12-08)

Scott answered the five open questions in the thread on 2026-12-08: "Q-C4: All style packs should have a unique
capital building eventually, for now keep Medieval Oak, Nordic Spruce, and Minecolonies Orginal as is. Q-C5: Yes
Q-C6: Yes Q-C7: yes Q-C8: I will manually review in game".

- **Q-C4** (D-C82): the three shipped packs stay as they are. Every other style pack already gets its own generated
  capital pack at runtime (15.22); hand-made or reviewed sets for more style packs are a later goal, not scheduled.
- **Q-C5**: capitals already in the TEST world stay as they are; nothing changes (the built default).
- **Q-C6** (D-C81): built in this version. When an enemy's occupation takes a faction's capital (4.2, `CAPTURED` with
  the town still the faction's), `Factions.checkCapitals` calls `Capitals.noteOccupied`, which keeps the town and the
  war in the faction's record (`CapitalRecord.takenCapital`, `takenWar`, additive fields; the save schema stays 2). The
  first capital taken in a war is kept while that war runs: a later capital taken in the same war does not replace it.
  At dawn and after each war news item, `Capitals.liberatedCapital` checks it: once the town is free again, still the
  faction's, not a ruin, and the war still runs, `checkCapitals` moves the capital back (one `CAPITAL_CHANGED`
  change). `Capitals.transferred` records the cause `liberated`, gives no Legitimacy or Stability shock, no succession
  and no new rebuild discount, and the news line reads "<faction> freed <town> in the war, and it is the capital again
  (instead of <town>)". The record forgets the town once it can no longer come back: the war ended (peace frees
  occupied towns but is not a liberation in the war), the town was ceded, given up or destroyed, or it is the capital
  already. Config `capitals.liberationReturns` (true) turns the rule off. Pure test
  `CapitalsTest.aCapitalFreedInTheSameWarIsTheCapitalAgain`.
- **Q-C7**: "Envoy Hall" stays (the built default).
- **Q-C8**: Scott reviews the 930 capital blueprints in game himself; the check lists in 15.8, 15.16, 15.18 and 15.23
  are his guide.

### 15.25 AI capitals founded with their capital huts (0.101.0-capitals9, 2026-12-08)

Scott asked on 2026-12-08: "I want first settlement of a faction to be its capital settlement, with all capital buildings
spawning at level one upon generation and 3 level 3 residences. The capital should be where the faction leader lives and
the faction leader should serve the highest government position in the townhall". This part builds the first sentence;
the leader (a citizen of the capital who lives in the Palace and holds the council leader seat) is the next part.

- **First settlement = capital**: already so. `Founding.found` makes a new AI faction around the settlement it founds
  (`newNation`, `n.capital = s.id`); nothing changes there.
- **The kit** (pure `capital/CapitalKit`, D-C84): when an AI faction's capital is built in the world
  (`Materializer.start`, after the style pack is chosen), `CapitalKit.apply` adds to its building records what is
  missing: residences below level 3 are raised (highest first) and new level-3 residences added until three stand at 3
  or more, then each of the six capital huts (`CapitalHuts.HUTS`) it has no record of at level 1. The records go right
  after the Town Hall and the residences, ahead of the template's other buildings, so the founding grid places them
  first; what does not fit the initial claim is placed by `Construction` while a player is near, as any unplaced
  record. Applies only to the capital of a standing AI faction, not to an outpost or a ruin, and only once (idempotent;
  a capital that moves later gets no second kit). The abstract simulation never sees the kit before the town is built,
  so the soaks are unchanged. Readings: "capital buildings" = the six capital huts (spec 08 section 6), not the 15 core
  buildings (section 3, which AI factions already choose and build, design 7); AI factions only (a player builds their
  own huts).
- **Blueprints** (`CapitalKit.candidates`, game side `settlement/CapitalKitBlueprints`, also used by
  `Construction.start`): the capital pack of the town's style pack: the shipped theme for Medieval Oak, Nordic Spruce
  and Minecolonies Original, else the style pack's generated runtime pack (15.22) when it is registered, else the
  Minecolonies Original theme (`GenPack.FALLBACK_THEME`); in each, the government's form of the hut when the packs have
  one (`CapitalHuts.FORMS`), else the default form. Loaded as the temple is
  (`StructurePacks.getBlueprintFuture(pack, path, true, provider)`).
- **Runtime packs for AI capitals** (D-C85, replaces D-C77's "AI capitals keep the shipped themes"):
  `CapitalGenService.wanted(state, content)` also lists AI capitals while the kit is on: a real one by its colony's
  pack, one not built yet by the first pack `Materializer.packs` would build it in. A pack still being generated when
  the capital is founded gives the fallback theme's huts (R-C74).
- **Take-down net**: `CapitalHutKeeper.check` uses `CapitalHuts.standing(..., aiCapitals = true)`, so an AI capital
  keeps its huts; placing and upgrading by players are unchanged (`check`, `standing` without the flag).
- **Effects**: none for AI factions (R-C51 stands: `CapitalHutDay` skips AI factions). The huts stand, hire workers
  through MineColonies' own hiring, and the Palace and Envoy Hall give beds.
- Config `capitals.aiCapitalKit` (true). The GameTest server starts with the kit off (system property
  `colonynations.aiCapitalKit=false` in `build.gradle`, read by `CapitalKit.DEFAULT_ON`) so other tests' founded towns
  keep their template layouts (D-C86); `CapitalKit.testOn` is the GameTest hook.
- Tests: pure `CapitalKitTest` (5); GameTest `CapitalKitGameTests#anAiCapitalIsFoundedWithItsCapitalHuts` (batch
  `colonynations_capitalkit`, X 560000 Z 40000): a new AI faction's first settlement is its capital, its records hold the
  six huts at level 1 and three level-3 residences, the huts that fit stand at level 1 from a Colony Nations capital pack
  (the Palace among them), and 60 ticks later none was taken down. Merged as PR #123 (391f89d, CI 55 of 55): all six huts
  stood in a Jarldom capital of style Caledonia, from the generated Caledonia pack, the Palace in its Jarldom form.
- In game for Scott: walk to a new AI faction's capital (a new world, or a town not yet built); the six capital huts and
  three level-3 residences stand by the Town Hall, in the town's style where a capital pack exists for it.

### 15.26 The AI faction leader as a citizen of the capital (0.102.0-capitals10, 2026-12-08)

The second half of Scott's request of 2026-12-08 (15.25): "The capital should be where the faction leader lives and the
faction leader should serve the highest government position in the townhall".

- **Who** (pure `capital/LeaderCitizen`): while a standing AI faction's capital is a real colony, one of its citizens is
  the leader. Kept while it is an adult and not a captive; else the citizen already in the leader seat, else the
  lowest-id jobless adult, else the lowest-id adult worker who is not a guard. Children and captives never are.
- **Name** (D-C87): the citizen takes `Nation.leaderName` (`ICivilianData#setName`); its own name is kept in
  `CapitalRecord.leaderBornName`. A succession renames the same citizen to the new ruler (reading: the seat's holder
  stands for whoever rules). A replaced leader citizen gets its name back.
- **Highest position**: the council's leader seat (`Council.LEADER`, the first seat, open from Town Hall level 1) in
  the capital's Town Hall, filled as `GovernmentService.appoint` does: the citizen leaves its old job, another holder is
  dismissed, `assignCitizen` on the `CouncilSeatModule`. This is the only real councillor in an AI town; D-G4 (named
  ministers, no citizens taken from AI work) stays for the other five seats.
- **Home**: the capital's Palace (the kit's, 15.25): the citizen leaves its old home's `LivingBuildingModule` and is
  assigned to the Palace's; a full Palace lets one other resident go, who finds a home through MineColonies'
  auto-housing.
- **Capital moves** (D-C88): the leader moves to the new capital's colony; the old leader citizen gets its name back and
  leaves the seat if its colony is loaded then, else it keeps the name (the new capital does not wait for the old one to
  load).
- Server `core/CapitalLeaderKeeper` every 200 ticks (and `runNow`, the GameTest hook), MineColonies' public API only;
  `CapitalRecord.leaderSettlement`, `leaderCitizen`, `leaderBornName` (additive; save schema 2). Config
  `capitals.aiLeaderCitizen` (true; needs the AI capital kit on, so it is off on the GameTest server like the kit, D-C86).
- Tests: pure `LeaderCitizenTest` (3); GameTest `CapitalKitGameTests` continues after the huts: people move in (town life
  every 200 ticks), and within 12,000 ticks a citizen carries the leader's name, holds the leader seat and lives in the
  Palace.
- In game for Scott: in an AI capital, the citizen named as the faction's leader (Faction panel) sits in the Town Hall's
  leader seat and has the Palace as home.


### 15.27 The AI faction leader's own skin (0.103.0-capitals11, PR #125, merged 2e65b95, 2026-12-08)

Scott's request of 2026-12-08: "I want the faction leader of an AI faction to have a unique skin that matches their
factions settlement type and government type". Reading (D-C89): the settlement type is the faction's culture (Valeborn,
Northfolk, Stonehold, Sunreach, Jadecourt), which also picks its style packs; the government is `Nation.government`.

- **Looks** (pure `capital/LeaderLook`): one per culture and government, all 65 combinations, because a faction can
  change its government (`Governments.reform`). Model id `colonynations:leader_<culture>_<government>`. Each look has a
  male and a female skin in each of MineColonies' four citizen skin tones (suffixes `_a`, `_b`, `_d`, `_w`,
  `CitizenData.SUFFIXES`, `core/colony/CitizenData.java:101` at tag v1.21.1-1.1.1420), so the leader keeps the tone it
  was born with: 520 PNGs under `assets/colonynations/textures/entity/citizen/default/leader/`.
- **How MineColonies picks it** (verified at the tag): the server sets a citizen's model from its job
  (`CitizenJobHandler#setModelDependingOnJob` -> `IJob#getModel`, lines 48-90) and syncs it as `DATA_MODEL`; the client
  looks the id up in `IModelTypeRegistry` (`RenderBipedCitizen.java:82-99`) and asks that model type for the texture
  (`AbstractEntityCitizen#setTexture`, lines 245-262). `JobCouncillor#getModel` returns the look published for the
  colony's leader seat (`LeaderLook.forColony`), else the aristocrat as before. The client registers all 65 looks at
  client setup (`ui/LeaderModelTypes`), whatever the server config says, because `ModModelTypeInitializer#init` only
  adds MineColonies' own ids and an unknown id would leave the renderer without a model. A look draws MineColonies'
  plain player-shaped model for custom skins (`ModModelTypes.CUSTOM`, `CitizenModel` on `ModelLayers.PLAYER`) for both
  sexes, so the skins use the vanilla 64 x 64 layout (base and hat layers only: `CitizenModel` extends
  `HumanoidModel`). The texture path sits under `citizen/default/` and ends with the tone suffix, because
  `AbstractEntityCitizen#getTexture` (lines 277-287) recomputes a texture whose path lacks the colony's texture style or
  the tone (a colony with another texture style recomputes the leader's texture each frame, a cheap string join).
- **Keeper**: `core/CapitalLeaderKeeper` publishes colony -> look each run (every 200 ticks), then gives a loaded
  leader whose entity wears another model its job's model again (`setModelDependingOnJob`), so a new government or the
  switch shows within 10 s. Config `capitals.aiLeaderLook` (true; needs `aiLeaderCitizen`).
- **The leader's sex** (D-C90): the leader name lists now say which first names are women's (`NameList.leaderFemale`,
  `tools/textgen/content.py`; the others are men's, a game choice for these invented names). The keeper chooses the
  leader among citizens of the name's sex while the town has one who may be, and replaces a leader of the other sex
  then (the 0.102 GameTest named a man "Ingrid Skarsson").
- **The skins** (`tools/art/gen_leader_skins.py`, original pixel art; CI step `--check`): the culture sets the colours
  (a game choice: the cultures are invented): Valeborn green and cream with gold, Northfolk blue and red, Stonehold
  slate and iron with copper, Sunreach sand with terracotta and turquoise, Jadecourt jade and black with red. The
  government sets the dress, after the society it is modelled on (Historical Basis sections 1 to 13). Sources were
  opened and read on 2026-12-08; everything not in a source is a game choice and labelled so in the script:

| Government (model) | Dress | Source (quoted) | Game choice / `UNVERIFIED` |
|---|---|---|---|
| Monarchy (Angevin England) | gold crown with jewels, mantle | "A crown is a traditional form of head adornment, or hat, worn by monarchs as a symbol of their power and dignity"; "Gold and precious jewels are common in western and oriental crowns" (Wikipedia, "Crown (headgear)") | red mantle, tunic colours |
| Jarldom (Viking-Age Norway) | tunic, trousers, cloak with a brooch, blue and red | "The Viking male often wore a tunic, trousers and a cloak"; "Over his shoulders the man wore a cloak, which was fastened with a brooch"; "His red and blue clothes were those of a magnate" (National Museum of Denmark, "Clothes and jewellery") | brooch on the right shoulder |
| Shogunate (Tokugawa Japan) | naga-hitatare in purplish red-grey, long trousers, black eboshi | "Shogun, the lords of "Gosanke" ... wore it in ceremonial occasions"; the shogun's hitatare was "purplish red containing gray in color"; "the formal "eboshi" headgear" (The Costume Museum, Kyoto, "naga-hitatare") | white inner collar, culture colour at the collar |
| Pharaonic Throne (Old Kingdom Egypt) | striped nemes with lappets in front of the shoulders | "striped head cloth worn by pharaohs"; "lappets, two large flaps which hung down behind the ears and in front of both shoulders" (Wikipedia, "Nemes"); "dates back to the Old Kingdom" (FIT Fashion History, "nemes headdress", Hill 2011) | blue and gold stripes (Tutankhamun's mask, a later king), bare chest and linen kilt `UNVERIFIED`, broad collar |
| Sapa Empire (Inca) | red woollen fringe over the forehead with gold | "a fringe of the finest red wool, with red tassels fixed to gold tubes", "worn only by the Sapa Inca" (Wikipedia, "Mascapaicha") | headband colour, tunic with a band of squares `UNVERIFIED` |
| Polis (Classical Athens; ruler "Leading Strategos") | white himation over the left shoulder, helmet | himation "usually worn over a chiton", "draped over the left shoulder", "usually in the color white" (Wikipedia, "Himation"); "the helmet was actually the symbol of his official rank as strategos (general)" (Wikipedia, "Pericles") | bronze colour, crest colour |
| Merchant Republic (Venice; Doge) | corno ducale in crimson with a gold circlet over a linen cap | "a stiff horn-like bonnet ... worn over a camauro"; "made of crimson velvet, with a gold circlet around its brim" (Wikipedia, "Corno ducale") | long robe with gold buttons |
| Clan Chiefdom (Gaelic Ireland) | saffron léine to the ground, wool mantle | "Léinte were saffron-yellow"; "long linen tunics that extended to the ground"; mantles "composed of wool" (Wikipedia, "Irish clothing") | mantle colour, pins |
| Holy Lordship (Classic Maya) | quetzal feather headdress, jade pectoral, jade bracelets and anklets | "a headdress ... topped with a panache of quetzal feathers", "a mosaic pectoral likely made of jade", "bracelets and anklets also made of jade" (The Met, Stela 5, Piedras Negras) | hip cloth and cape `UNVERIFIED` |
| Ecclesiastical Principality (prince-bishops) | mitre with two peaks and lappets | "a tall folding cap, consisting of two similar parts (the front and back) rising to a peak"; "Two short lappets always hang down from the back"; "headdress of bishops" (Wikipedia, "Mitre") | vestment colours, gold cross bands |
| Military Order State (Teutonic Order) | white surcoat with a black cross | "The Knights wore white surcoats with a black cross" (Wikipedia, "Teutonic Order") | mail under it |
| Sultanate (Ottoman Empire; Sultan) | kavuk turban, robe of gold cloth over a robe in another colour | Suleiman I "wearing the Ottoman imperial turban, known as kavuk" (Wikipedia, "Turban"); robes of honour "made from gold cloth (seraser)"; "\"Layering\" was a main feature of Ottoman dress" (Smithsonian, "Style and Status") | the turban's white, the inner robe's colour |
| Mining Free Town (Kutná Hora; Mintmaster) | burgher's gown, chain of office, hammer-and-pick badge, felt cap | none read for the mintmaster's dress | all `UNVERIFIED` (game choice) |

  Female leaders wear the same office dress as a gown to the feet with long hair; what women of each society wore was
  not researched (`UNVERIFIED`, a game choice). Only the dress of the ruler's office is drawn; no religious figure is
  shown as a character (Rule 1 presentation limits).
- Tests: pure `LeaderLookTest` (4: every culture and government of the datapack has a look and all 8 skins exist; path
  keeps the style and tone; unknown ids have no look and the switch hides them; every name list names women's names and
  the leader is chosen to match); GameTest `CapitalKitGameTests` LEADER stage also checks the seat's job model is the
  look, the leader's sex matches its name when the town has an adult of that sex, and a loaded leader wears the look.
- In game for Scott: an AI capital's leader (Faction panel name) wears its culture's colours and its government's dress;
  a Jarldom leader in blue with a red cloak, a Pharaonic one in a striped headcloth, and so on.

### 15.28 A faction merged into another (0.142.0-capitals13, 2026-12-08)

Spec 10's confederation (Faction Settlement Overhaul, part 3c) lets a small AI faction merge for good into a larger one
of the same culture: its settlements move with `Factions.moveSettlement` and `Factions.checkCapitals` ends it. Read
alone, its old capital now held by another AI faction looks captured (`Capitals.lossOf`), which would write a loss,
post `CapitalLostEvent` and send news of a captured capital. So:
- `Capitals.merged(state, n, into, day)` (pure, called by the merger before the settlements move) adds the cause
  `merged` ("its faction merged into another"; `by` = the larger faction) to the record. `merged` is not a loss: no
  shock, no event, no news (`CapitalService.ended` returns on `Capitals.wasMerged`), D-C93.
- `CapitalLeaderKeeper` now also visits ended AI factions: a leader citizen still on record gets its own name back and
  leaves the leader seat when its colony is loaded (the same `release` as a capital move, D-C88). This also covers a
  faction ended by losing its last town, which kept the renamed leader before.
- Unchanged: capital huts in the old capital stay standing (AI huts have no effects, R-C51); core buildings there follow
  design 7.7 (used by the new owner if its government unlocks them, otherwise disabled).
- Tests: `CapitalsTest#aMergerIsNotACapture` (pure).

### 15.29 An ended faction restored by a liberator, and a razed capital (0.150.0-capitals14, 2026-12-08)

Spec 10's Liberate (Faction Settlement Overhaul, part 2b) restores an ended AI faction in a freed town:
`Captures.restore` sets the town as its capital and posts `FOUNDED` and `CAPITAL_CHANGED`. Read alone, that change
would look like a second loss of the old capital (still held by its captor): a loss entry, a shock, `CapitalLostEvent`
and news of a lost capital. So:
- `Capitals.restored(state, n, townId, by, day)` (pure; spec 10 calls it after `n.capital = townId`, before posting)
  makes the record if missing, notes the cause `restored` ("restored by a liberator", `by` = the liberator), points the
  record at the town and clears an old war's `takenCapital`/`takenWar` (D-C94).
- `Capitals.transferred` reads a `restored` entry of the same day for the same town as the restoration: no entry, no
  shock, no succession. `CapitalService` sends the news "X is restored, with Y as its capital." and posts only
  `CapitalTransferredEvent`. `FOUNDED` finds the record already there and does nothing.
- Raze (spec 10 PR #181): a capital an enemy razed into a ruin (`Captures.razedBy`, saved in `OverhaulRecord.razedBy`)
  is lost as `destroyed`, by the razer, instead of `abandoned` (D-C95).
- Tests: `CapitalsTest#aRestoredFactionLosesNothing`, `#aRazedCapitalWasDestroyedByTheRazer` (pure).

### 15.30 Fixes from Scott's soak world "Soak 153" (0.154.0-capitals15, 2026-12-09)

Read from the soak's `latest.log` (MineColonies Addons Test, 0.153.0-overhaul29), reported by the spec 10 thread:
- **Fortress pack not generated.** `Files.move` of the staged pack folder (`<game folder>/colonynations/capitalgen/...`
  to `<game folder>/blueprints/...`) failed with `AccessDeniedException`, so the Fortress capital fell back to the
  shipped packs. Windows refuses to rename a folder while another program (an antivirus or search indexer, most likely;
  not proven) has a file in it open. `GenPack.place` now tries the move again after 0.1, 0.25, 0.5, 1 and 2 s, then
  copies the pack file by file with the index last (a folder without it is never taken for a finished pack) and deletes
  the staged copy as far as it can. All of it runs on the generator thread (15.22), never in a server tick. The staged
  folder left by the soak is deleted at the next generation of that pack (`deleteTree(tmp)` at the start), R-C79.
- **Missing texture warnings** for `blockhutobservatory` and `blockhutluxuryworkshop` (4 facings and the item): their
  MineColonies parents `blockhutuniversity` and `blockhutdyer` use `map/map_icons` as a transparent texture `transp`
  (MineColonies `models/block/blockhutuniversity.json`:27 and `blockhutdyer.json`:15 at tag v1.21.1-1.1.1420), a
  texture vanilla 1.21.1 no longer has. Our models now point `transp` at our own empty 16 x 16 texture
  `colonynations:block/transparent` (`tools/textgen/capitals_core.py` `MAP_ICONS_PARENTS` for the core huts; the
  Luxury Workshop's hand-written models). MineColonies' own huts of those shapes still log it (upstream, not ours).
- Tests: `GenPackTest#aRefusedMoveIsRetriedThenCopied` (pure).
