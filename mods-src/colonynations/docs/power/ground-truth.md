# Balance of Power (spec 04): Phase 0 ground truth

Answers to spec 04's Phase 0 deliverable ("which data sources exist in MineColonies (guards, equipment, research,
happiness) and in the other modules, with file paths"). Pinned versions: Minecraft 1.21.1, NeoForge 21.1.x, MineColonies
**1.1.1420** (tag `v1.21.1-1.1.1420`). MineColonies paths below are relative to its `src/main/java/com/minecolonies/`
and were read in this session from a sparse clone of that tag; Colony Nations paths are relative to
`src/main/java/com/aexm/colonynations/` in this repository. Anything not read from a source is labelled `UNVERIFIED`
with the fallback the design uses.

## 1. MineColonies

All of these are read through MineColonies' public API, server side, from colony data that exists whether or not the
colony's chunks are loaded. Nothing is written. No Mixin and no reflection (CLAUDE.md).

### 1.1 Guards

| What | Where | Notes |
|---|---|---|
| A colony's citizens | `IColony#getCitizenManager()` (`api/colony/IColony.java:217`) -> `ICitizenManager#getCitizens()` (`api/colony/managers/interfaces/ICitizenManager.java:81`), `getCurrentCitizenCount()` (`:109`) | Colony Nations already reads the count (`core/RealColonies.java:42`) |
| Is a citizen a guard | `ICitizenData#getJob()` (`api/colony/ICitizenData.java:67`) -> `IJob#isGuard()` (`api/colony/jobs/IJob.java:290`) | Already used by the war system to count a colony's guards (`core/WarService.java`, around line 460) |
| Which guard | `IJob#getJobRegistryEntry()` (`IJob.java:33`) -> `JobEntry#getKey()` (`api/colony/jobs/registry/JobEntry.java:137`); ids in `api/colony/jobs/ModJobs.java`: `minecolonies:knight` (`:28`), `ranger` (`:27`, constant `ARCHER_ID`), `marksman` (`:29`), `huscarl` (`:30`), `druid` (`:58`) | |
| Guard buildings | `IGuardBuilding` (`api/colony/buildings/IGuardBuilding.java:10`); ids in `api/colony/buildings/ModBuildings.java`: `guardtower` (`:24`), `barracks` (`:11`), `barrackstower` (`:12`), `gatehouse` (`:63`), `archery` (`:9`), `combatacademy` (`:16`) | Building levels: `ICommonBuilding#getBuildingLevel()` (`api/colony/buildings/ICommonBuilding.java:20`) through `IColony#getServerBuildingManager()` (`IColony.java:213`) -> `getBuildings()` (`api/colony/managers/interfaces/ICommonRegisteredStructureManager.java:59`) |

### 1.2 Training (skill)

- `ICitizenData#getCitizenSkillHandler()` (`ICitizenData.java:154`) -> `ICitizenSkillHandler#getLevel(Skill)`
  (`api/entity/citizen/citizenhandlers/ICitizenSkillHandler.java:66`); `Skill` enum in `api/entity/citizen/Skill.java`.
- Highest citizen level: `MAX_CITIZEN_LEVEL` = 99 (`api/util/constant/CitizenConstants.java:184`).
- Each guard type's primary skill (`apiimp/initializer/ModGuardTypesInitializer.java`): knight Adaptability (`:28`,
  secondary Stamina), ranger Agility (`:39`, secondary Adaptability), marksman Agility (`:50`), huscarl Adaptability
  (`:61`, secondary Stamina), druid Mana. The design maps a guard's job id to that primary skill; a guard job this
  table does not know uses the best of Adaptability, Agility and Mana (a simplification, labelled in the design).

### 1.3 Equipment

- A citizen's inventory is part of its colony data: `ICitizen#getInventory()` (`api/colony/ICitizen.java:50`;
  `ICitizenData` extends `ICivilianData` extends `ICitizen`) -> `InventoryCitizen#getArmorInSlot(EquipmentSlot)`
  (`api/inventory/InventoryCitizen.java:273`) and `getHeldItem(InteractionHand)` (`:120`).
- **Armour tier:** `ItemStackUtils#getArmorLevel(ItemStack)` (`api/util/ItemStackUtils.java:299`) maps a piece to
  MineColonies' own request levels: leather and gold 1, chainmail 2, iron 3, diamond 4, netherite 5
  (`VANILLA_ARMOR_DISTRIBUTION`, `:78` to `:99`); other armour is compared by armour plus 4 x toughness with the vanilla
  pieces of its slot (`getArmorValue`, private), 5 if better than all. An empty slot counts 0 in the design.
- **Weapon tier:** `Compatibility#getItemLevel(ItemStack)` (`api/compatibility/Compatibility.java:129`, -1 when the item
  has no tier). `ModEquipmentTypes#initRegisterEquipmentTiers` (`api/equipment/ModEquipmentTypes.java:234`) registers
  every item at start-up: a tiered item (swords) at `(int) tier.getAttackDamageBonus()`, armour at its armour level, a
  bow by its durability relative to the vanilla bow. The attack bonus of each vanilla tier (wood and gold 0, stone 1,
  iron 2, diamond 3, netherite 4) is vanilla data not read here: `UNVERIFIED`; the design only uses the level MineColonies
  returns, whatever it is.

### 1.4 Research

- `IColony#getResearchManager()` (`IColony.java:304`) -> `IResearchManager#getResearchEffects()`
  (`api/research/IResearchManager.java:51`) -> `IResearchEffectManager#getEffectStrength(ResourceLocation)`
  (`api/research/IResearchEffectManager.java:17`), 0 when the colony has not researched it.
- Military effect ids (`api/research/util/ResearchConstants.java`): `ARCHER_DAMAGE` (`:105`), `HEALTH_BOOST` (`:111`),
  `MELEE_DAMAGE` (`:112`), `ARCHER_ARMOR` (`:119`), `MELEE_ARMOR` (`:130`), and in the same file `ARMOR_DURABILITY`,
  `BLOCK_ATTACKS`, `SHIELD_USAGE`, `PLATE_ARMOR`, `RETREAT`, `GUARD_CRIT`. Their strengths mean different things
  (additions, multipliers, unlocks), so the design counts how many are unlocked rather than adding strengths.

### 1.5 Happiness

- `IColony#getOverallHappiness()` (`IColony.java:205`); per citizen `ICitizenHappinessHandler#getHappiness(IColony,
  ICitizenData)` (`api/entity/citizen/citizenhandlers/ICitizenHappinessHandler.java:52`).
- Colony Nations already turns happiness into the government's Stability (`core/GovernmentService.java`, around line
  842), and Stability is part of the war system's morale factor (section 2.1). Balance of Power therefore reads
  happiness only through Stability, so it is not counted twice.

## 2. Colony Nations (this repository)

### 2.1 Military

| Input | Where |
|---|---|
| A settlement's fighting power: `Strength.of` (population x (0.5 + 0.5 x average building level)) + its defence | `war/Wars.java` `power(Settlement)`; `settlement/Strength.java` `of` |
| Fortifications and walls (simulated towns): `Settlement.defense`, from buildings' `defense` profiles | `sim/Economy.java` `defense(...)`; `settlement/Settlement.java` field `defense` |
| A faction's host: power of its unoccupied holdings x institutions, the Janissary corps, x morale from Stability x the Marshal's effectiveness x government traits' `guardStrength` x war institutions | `war/Wars.java` `strength(state, content, nation)` and `factor(content, nation)` |
| War record: wars with `winner`, `endDay`, `occupied`, `occupiedByDefender`, casualties | `war/War.java`; `WorldState.wars` |
| Naval capacity: the expansion drive's naval flag, or a finished harbour project | `territory/TerritoryInputs.java` `harbour(...)`; `expansion_drive/*.json` |
| Outposts (spec 05) | Not built yet: counted as 0 until module 05 |

### 2.2 Diplomacy

| Input | Where |
|---|---|
| Treaties in force between two factions, by type (`alliance`, `defensive_pact`, `marriage_alliance`, `non_aggression`, `trade_agreement`, `research_exchange`, `open_borders`) | `diplomacy/Treaties.java` `between(state, x, y, day)` (`:58`); `diplomacy/Treaty.java`; `treaties/*.json` |
| Influence (government stat, 0 to 100, `GovStats.INFLUENCE_CAP`) | `government/GovState.java` field `influence`; cap in `government/GovStats.java:31` |
| Trust (0 to 100, default 50; broken treaties lower it) and opinion | `diplomacy/Relation.java` fields `trust`, `base`, `modifiers`; `WorldState.relations` |
| Treaties kept and broken (reputation) | `nation/Nation.java` fields `treatiesKept`, `treatiesBroken` |
| Vassals | Not available: spec 01's `vassal_treaty` peace term and `vassalization` war goal are `available: false` until this module; counted as 0 in Phase 1 |
| Marriage alliances | The `marriage_alliance` treaty above |
| Shared religion bloc (spec 07) | Not built yet: 0 until module 07 |

### 2.3 Economics

| Input | Where |
|---|---|
| Emeralds the faction can pay now (treasury currency + its capital's market purse) | `government/Treasury.java` `funds(state, nation, day)` (`:23`) |
| Production per day by resource | `sim/Economy.java` `production(settlement, content, culture)` (`:33`) |
| Trade volume with each partner | `diplomacy/Relation.java` field `tradeVolume` |
| Population (sum of its holdings' `population`; a real colony's count excludes captives when it is synced) | `faction/FactionDirectory.java` `population(state, nation)` (`:168`); `core/RealColonies.java` `snapshot` |
| Territory (chunks held, spec 03) | `territory/TerritoryMap.java` `counts()` per dimension, through `core/TerritoryService.java` `dims()` |
| Connectivity of the faction network (spec 02) | `settlement/Settlement.java` field `connectivity`; `nation/Nation.java` field `network` |
| Emerald income (spec 06) | Not built yet: Phase 1 derives income from the change in `Treasury.funds` over the stored history |

### 2.4 Government, goals, territory (for later phases)

- Leader and government traits, Stability, Legitimacy: `government/GovState.java`; trait data `leader_traits/*.json`,
  `government_traits/*.json` (Paranoid, Ambitious, Cautious, Honor-bound, Militaristic and so on, Phase 2 and 3).
- Goals (Territorial Expansion, Raiding, Hegemony and so on): `faction/Goals.java`, `goals/*.json` (Phase 2 intent).
- Border adjacency and capital cost distance (spec 03 Phase 4): API `territoryAdjacency`, `territoryNeighbours`
  (`api/NationsApi.java`), `core/TerritoryAdjacency.java` (Phase 2 proximity).
- The territory module's hook for this one: `TerritoryInputs.balanceOfPower` (a multiplier per faction, 1 until set).

## 3. Theory (spec 04 "Verified context" and its `UNVERIFIED` labels)

- **Balance of threat.** Stephen Walt, "Alliance Formation and the Balance of World Power", *International Security*
  (1985), developed in *The Origins of Alliances* (1987) ([Wikipedia, "Balance of threat"](https://en.wikipedia.org/wiki/Balance_of_threat)).
  States weigh a rising power's aggregate strength (size, population, latent power, economic capacity), geographic
  proximity, offensive capability and hostile intent; "very weak states are more likely to bandwagon with the rising
  threat". The page tags one sentence, that states seeing those qualities will balance against the power, with
  [citation needed]; the same four sources of threat are in Walt's own article abstract: "Threats are a function of
  power, geographic proximity, offensive capability, and perceived intentions" (Walt, "Testing Theories of Alliance
  Formation: The Case of Southwest Asia", *International Organization* 42(2), 1988, pp. 275-316,
  [doi:10.1017/S0020818300032823](https://doi.org/10.1017/S0020818300032823)).
- **Buck-passing** (spec label `UNVERIFIED`): verified to the level of a reputable encyclopedia citing the original.
  [Wikipedia, "Buck passing"](https://en.wikipedia.org/wiki/Buck_passing) defines it as "a strategy in power politics
  whereby a state tries to get another state to deter or fight an aggressor state", citing John Mearsheimer, *The
  Tragedy of Great Power Politics* (Norton, 2001), pp. 157-58 and chapter 8, and notes that Mearsheimer, Thomas
  Christensen and Jack Snyder find it "particularly common in multipolar" systems (Christensen and Snyder, "Chain Gangs
  and Passed Bucks", *International Organization* 44(2), 1990, pp. 137-68). The book itself was not read in this
  session. The design keeps the term and drops the `UNVERIFIED` label, citing these.
- **Power transition** (spec label `UNVERIFIED`): [Wikipedia, "Power transition theory"](https://en.wikipedia.org/wiki/Power_transition_theory):
  A. F. K. Organski first published it in *World Politics* (1958); "the danger of systemic war is greatest when a
  rising challenger catches up with or even overtakes a declining hegemon" (Steve Chan's summary, quoted from Ma and
  Kang, *Beyond Power Transitions*, Columbia University Press, 2024, p. 23). Organski's book was not read in this
  session. Same treatment as buck-passing.
- Each government's foreign-policy weights (spec 04 section 3.1) need their own citations; they are researched in
  Phase 3 and go into `docs/government/historical-basis.md` section 16, next to the goal weights (section 14) and the
  expansion drive (section 15), using the same model and period per government.
