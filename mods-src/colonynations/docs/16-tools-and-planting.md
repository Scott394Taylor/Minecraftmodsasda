# Tools and planting in AI towns (0.6.1-tools)

Asked by Scott on 2026-12-06: "To ensure that the NPC factions are able to progress, make sure they always have access
to a vanilla tool to fulfill that purpose. Foresters should always have a axe that can chop a tree in their inventory,
Miners should always have a Pickaxe, and so on. Also grant the NPC factions the ability to plant any resource they need
as long as they have the correct building for growing it."

This applies to real AI towns only (state REAL, not handed to a player) while they are awake (a player is near, the
colony is ACTIVE). Player colonies are never touched. Simulated (abstract) towns need nothing: their production is
`sum of building produces x level x culture bonus` (`sim/Economy`) and never asked for tools or seeds.

## 1. What MineColonies does (1.1.1420, checked in its source)

| Fact | Where |
|---|---|
| A worker checks for its tool before working; if its inventory has none between the minimum level and its hut's maximum, it asks for one (a `Tool` request) and stops (job status STUCK). | `AbstractEntityAIBasic#checkForToolOrWeapon`, `#checkForNeededTool` |
| Tool levels: wood and gold 0, stone 1, iron 2, diamond 3, netherite 4 (`Tier#getAttackDamageBonus`); a vanilla bow, fishing rod, shears, shield, crossbow or flint and steel is 1 (durability / vanilla durability). | `ModEquipmentTypes#initRegisterEquipmentTiers` |
| A hut allows level 1 (stone) at hut level 1, 2 (iron) at 2, 3 at 3, 4 at 4, any at 5. | `IBuilding#getMaxEquipmentLevel` |
| A player who fulfils a request from the citizen window moves the items into the citizen's inventory, then overrules the request with them. | `RequestWindowCitizen` (TransferItemsToCitizenRequestMessage + UpdateRequestStateMessage OVERRULED), `StandardRequestManager#overruleRequest` |
| A farm field is a scarecrow block. The colony registers it when it is placed (Structurize's paste places it the same way) if that spot is already claimed, or when a player right-clicks it. A hut pasted at the edge of a town claims its chunks only after the paste, so its built-in field can be missed. | `BlockScarecrow#setPlacedBy`, `#useItemOn`, Structurize `PlacementHandlers#handleBlockPlacement` |
| A farmer only claims a field that has a seed (picked by a player in the field window), and at most as many fields as its hut level. Without a claimed, seeded field it never plants. | `BuildingFarmer.FarmerFieldsModule`, `EntityAIWorkFarmer#canGoPlanting` |
| The farmer asks for a stack of its field's seed (a `Stack` request of 64) when it has none. | `EntityAIWorkFarmer#canGoPlanting` |
| The forester replants with the sapling of the tree it felled, from its inventory or its hut; it never asks for saplings. | `EntityAIWorkLumberjack#plantSapling` |
| The planter asks for the plant of each plantation field (sugar cane, cactus, ...) and for bone meal on fields that need it; the florist asks for compost. | `EntityAIWorkPlanter#handlePlantingAction`, `#handleBonemealAction`, `EntityAIWorkFlorist` |
| Most style packs' farmer huts have no field built in (in the 1.1.1420 jar: Caledonia, Minecolonies Original, Nordic and others have none; Medieval Oak/Birch/Dark Oak/Spruce level 1, Colonial, Shire, Incan, Desert Oasis, Ancient Athens, Lost Mesa City and Cavern have one). Every pack except Pagoda has separate field blueprints in `infrastructure/fields`, `agriculture/fields(/farm)` or `decorations/fields`. | blueprint palettes, read with a script |

So before this change an AI town's farmer never planted anything (no seed on any field, and in most styles no field at
all), and a worker whose tool broke stayed stuck (nobody answers requests in an AI town unless its warehouse happens to
hold the item).

## 2. What Colony Nations does now

`core/Provisioner` runs every `provisionIntervalTicks` (default 200 = 10 s) for every awake AI town, and once when a
town wakes. Items are made from nothing.

1. **Tool kit** (`provision/JobKit`): each worker always carries these, at the best level its hut allows within
   `providedToolMaxLevel` (`provision/ToolChoice`):

   | Job | Tools |
   |---|---|
   | Forester (lumberjack) | axe |
   | Miner, quarrier | pickaxe, shovel |
   | Builder | pickaxe, shovel, axe |
   | Farmer | hoe |
   | Fisher | fishing rod |
   | Knight / archer / marksman | sword / bow / crossbow |
   | Shepherd | shears, axe |
   | Cowhand, swineherd, chicken and rabbit herders | axe |
   | Beekeeper, florist, alchemist | shears |
   | Undertaker | shovel |
   | Nether miner | pickaxe, shovel, axe, sword, flint and steel |

   A worker that already has a tool of the type at an allowed level gets nothing.
2. **Tool requests**: any tool a worker asks for (armour excluded) is put in its inventory and the request is
   overruled with it, the same two steps as a player's fulfil. If its inventory already holds a matching tool, the
   request is just closed with that one. Level rule (`ToolChoice`): the highest level from the request's minimum up to
   `min(hut maximum, max(minimum, providedToolMaxLevel))`; if none exists there (shears with the cap at wood), the
   lowest level that fits the hut. So a miner that meets a block needing diamond still gets a diamond pickaxe, up to its
   hut's limit, because otherwise it cannot work.
3. **Farm fields** (`settlement/FarmFields`): scarecrows inside a farmer hut that the colony missed are registered
   (each hut searched once per hut level and session). Every
   field without a seed gets one (`provision/CropPlan`): the seed that grows what the town's workers are asking for
   (open item requests: potatoes for a cook, wheat for a baker, ...; the most demand per field already growing it),
   otherwise the staple with the fewest fields (wheat, potato, carrot, beetroot). A seed already set, by the town or a
   player, is never changed. The farmer claims the field on its next colony tick.
4. **New fields** (`settlement/FieldPlots`, one at a time for the server): a farmer hut (level 1+) that has fewer than
   min(hut level, `aiFieldsPerFarmer`) fields, after counting unclaimed fields, gets one laid out: the best field
   blueprint of each of the town's style packs in pack order (`provision/FieldPick`: not sloped, smallest footprint,
   then name), at the nearest spot on an 8-block grid up to 64 blocks from the farmer that is loaded, inside the
   colony's claim, flat and dry, and clear of buildings and other fields. It is pasted like a decoration (the
   scarecrow registers itself; any it missed is registered) and seeded. If the town's own style's field does not fit (Caledonia's is 39 x 26), the next
   pack's is tried, "Minecolonies Original" (11 x 11) last. New buildings (`Construction`) keep off fields.
5. **Growers** (`provision/GrowerRules`): a farmer, forester, planter or florist that asks for something it plants
   (seeds, saplings, flowers, crops, sugar cane, cactus, bamboo, cocoa, vines, kelp and other plants), or the
   planter's bone meal, or the florist's compost, gets it, at most 64 per request. Other buildings get nothing for free
   (a cook asking for potatoes has to wait for the farmer).
6. **Saplings**: a forester that is felling a tree always has that tree's sapling, one per stump (at most 4), so the
   forest is replanted; this works for modded trees too, since the sapling comes from the tree itself.

7. **Cures** (added for issue #24): a sick citizen gets one of each cure item of its disease that it does not carry.
   MineColonies makes citizens sick at random (`CitizenDiseaseHandler#update`, called every 60 ticks while the colony is active from
   `Colony.java:403-406`: `nextInt(diseasemodifier x 33333) < 10 x citizen modifier`, so 10 in 166665, about 1 in
   16667 per check with the defaults, once the colony has more citizens than `initialcitizenamount`). A sick citizen looks for a hospital, and
   with none it wanders and checks its inventory for the cure (`EntityAISickTask#searchHospital`, `#wander`,
   `#checkForCure`). AI towns have no hospital, so before this a sick citizen never worked again. With the cure in its
   inventory it cures itself in 60 AI steps (`REQUIRED_TIME_TO_CURE`), using the items up.

AI towns today build farmers and foresters but no plantation or florist (`BUILDINGS` in `tools/textgen/content.py`);
the rules for those are in place for when they do (see Q18 in [09](09-risks-open-questions.md)).

## 3. Config (`provisioning` section of `colonynations-server.toml`)

| Key | Default | Meaning |
|---|---|---|
| `provideTools` | true | Tool kits and tool requests |
| `providedToolMaxLevel` | 2 (0-4) | Best tier handed out unasked: 0 wood, 1 stone, 2 iron, 3 diamond, 4 netherite |
| `aiTownsPlant` | true | Fields registered and seeded, fields laid out, growers' requests, saplings |
| `aiFieldsPerFarmer` | 1 (0-5) | Fields laid out per farmer (built-in ones count); 0 = never lay out fields |
| `cureSickCitizens` | true | Sick citizens are handed their disease's cure items |
| `provisionIntervalTicks` | 200 (20-6000) | Ticks between runs per awake AI town |

`/colonynations status` adds a line: tools handed out, tool and planting requests filled, fields registered and
seeded, saplings, and what the field layout is doing.

## 4. Tests

- Unit (`provision/ProvisionRulesTest`, 7 tests): kits per job (equipment ids as MineColonies spells them), tool tier
  by hut level and cap, a task above the cap, tools that only exist above the cap, growers' rules, seed choice with and
  without demand, field blueprint order.
- In game (`ProvisionGameTests#toolsAndPlanting`, batch `colonynations_provision`, CI job "In-game tests"): an AI
  village in Caledonia style at (29000, 3000) with a `QuietPlayer` watching. Every worker with a kit must carry its
  tools within its hut's level (a forester and a farmer at least); a shears request by the forester must be filled
  within two runs; the same town marked player-owned must get nothing; a field must be laid out (Caledonia's farmer huts have
  none), seeded and claimed by the farmer; crops must grow on it, with at least one seed request filled; with oak trees
  grown next to the forester, the forester must be handed a sapling of the tree it fells; a citizen made sick with a
  random MineColonies disease must be handed its cure and be well again within 3000 ticks.

Results (CI run 47616098571, commit 2f67c96; all 6 GameTests passed): the Caledonia village's workers carried farmer
iron hoe, builder iron pickaxe/shovel/axe (level-2 huts), forester stone axe, miner stone pickaxe and shovel, guard
stone sword (level-1 huts), fisher fishing rod; the forester's shears request was filled in 199 ticks; nothing for the
town marked player-owned; FieldPlots laid out Caledonia's own field_big1 (39 x 26) next to the farmer, its scarecrow
registered itself during the paste and was seeded with wheat; the farmer tilled and planted it (first crop after
23203 ticks, one seed request filled); with 7 oaks grown next to the forester's hut, it was handed a sapling 189 ticks
later. The first run (2175b0a) showed the same, but FieldPlots wrongly reported "no scarecrow" for a field that
worked (it only counted fields it registered itself), which put the town on the 1-hour cooldown; fixed in 2f67c96.

## 5. Known limits

- Tools are free. Citizens can drop their inventory when they die, so a player could farm AI towns for tools; that is
  why the unasked tier is capped (iron by default). Killing a townsperson already costs the player standing with that
  town (`diplomacy/Reputations`: -25 for 60 days).
- Armour is not handed out (Scott asked for tools); guards that ask for armour still wait.
- Fields are laid out only inside the colony's claim; a town with no flat, dry, free spot near its farmer gets none
  (logged, retried every 5 minutes; an hour if a pasted field had no scarecrow, so a broken blueprint never fills the
  claim).
- Not yet seen in a real client on Scott's world: how fields look next to each style's farmer, and whether 200 ticks is
  quick enough for workers whose tool breaks mid-task (they wait at most that long).
