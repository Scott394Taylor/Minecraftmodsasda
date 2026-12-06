# Factions (spec 02) — Phase 0 Ground Truth

Pinned versions: MineColonies 1.1.1420 (tag `v1.21.1-1.1.1420`), BlockUI 1.0.212 (tag `v1.21.1-1.0.212-snapshot`, the version MineColonies 1.1.1420 builds against), NeoForge 21.1.x on Minecraft 1.21.1.
Paths below are relative to `src/main/java/` of the named repository. Where this report reuses an answer from the Colony Nations ground truth ([../00-ground-truth.md](../00-ground-truth.md)) it says so.

## 1. Can one owner hold several colonies?

**Not through MineColonies' normal UI.**
- `com/minecolonies/core/network/messages/server/CreateColonyMessage.java:156-160`: a Town Hall founds a colony only when `IColonyManager#getIColonyByOwner(world, sender)` returns null, so a player who owns a colony cannot found a second one.
- `com/minecolonies/core/colony/ColonyManager.java:584-600` (`getColonyByOwner`) returns the first colony whose `getPermissions().getOwner()` equals the UUID. The API assumes one owned colony per player.
- The server config `allowinfinitecolonies` (`com/minecolonies/api/configuration/ServerConfiguration.java:132`, default `false`) only shows an "abandon" button in the Town Hall (`core/client/gui/townhall/WindowTownHallDeleteAbandonColony.java:55`), so a player can give up the old colony and found a new one. MineColonies' own config text calls it "buggy" (`assets/minecolonies/lang/manual_en_us.json:106`).

**Programmatically, yes.** `IColonyManager#createColony(world, pos, player, name, pack)` takes any `Player`. Colony Nations already founds every AI colony with a per-settlement `FakePlayer` owner (`core/FakeOwners.java`; ground truth item 1). A colony's MineColonies owner and its faction are therefore independent.

**Decision for Phase 1:** a faction holds settlements by Colony Nations' own record (`Settlement.nation`), not by MineColonies ownership.
- A player's faction contains the colony they own, plus every colony that joins it later (by treaty, outpost founding from spec 05, or capture).
- Each such colony keeps its own MineColonies owner.
- The open decision "one player, one faction" (default no) holds: a player belongs to at most one faction.

## 2. Ranks across colonies

`com/minecolonies/api/colony/permissions/IPermissions.java` gives everything needed to grant faction members access in every faction colony, from server code, with no Mixin:
- `addPlayer(UUID, String, Rank)` (line 88) and `setPlayerRank(UUID, Rank, Level)` (line 142). `setPlayerRank` fires `ColonyPlayerRankChangedModEvent`.
- `getRankOwner()`, `getRankOfficer()`, `getRankFriend()`, `getRankNeutral()`, `getRankHostile()` (lines 51-75).
- `addRank(String)` (line 182) adds a custom rank. Its permissions come from `setPermission(Rank, Action, boolean)` (line 173).
- `removePlayer(UUID)` (line 175).
- `Rank#isColonyManager()` (`api/colony/permissions/Rank.java:87`).

Ranks are stored per colony; MineColonies has no colony-to-colony rank. So Colony Nations keeps the faction rank and writes the matching colony rank into every faction colony.

**Mapping (Phase 1):**

| Faction rank | Colony rank in the faction's other colonies |
|---|---|
| Sovereign | Officer |
| Lord | Officer |
| Member | Friend |

- A colony's MineColonies owner stays its owner.
- A rank that Colony Nations wrote is removed when the member leaves.
- A rank that the owner set by hand is never touched: Colony Nations records which ranks it wrote.

## 3. Colony events

Verified in `com/minecolonies/api/eventbus/events/`, all posted on `IMinecoloniesAPI.getInstance().getEventBus()`:

| Need | Event |
|---|---|
| colony created | `colony/ColonyCreatedModEvent` |
| colony deleted | `colony/ColonyDeletedModEvent` |
| colony renamed or flag changed | `colony/ColonyNameChangedModEvent`, `colony/ColonyFlagChangedModEvent` |
| colony team colour changed | `colony/ColonyTeamColorChangedModEvent` |
| player rank changed | `colony/ColonyPlayerRankChangedModEvent` |
| building added, removed, or construction done | `colony/buildings/BuildingAddedModEvent`, `BuildingRemovedModEvent`, `BuildingConstructionModEvent` (carries the `WorkOrderBuilding`) |
| citizen added, died, buried, removed, or job changed | `colony/citizens/CitizenAddedModEvent`, `CitizenDiedModEvent`, `CitizenBuriedModEvent`, `CitizenRemovedModEvent`, `CitizenJobChangedModEvent` |
| player enters or leaves a colony | `colony/permissions/PlayerEnteringModEvent`, `PlayerLeavingModEvent` |
| colony manager loaded or unloaded | `ColonyManagerLoadedModEvent`, `ColonyManagerUnloadedModEvent` |

There is **no raid event.** Poll `IColony#getRaiderManager()` instead:
- `isRaided()` is at `api/colony/managers/interfaces/IRaiderManager.java:103`.
- `willRaidTonight()` is at line 39 of the same file.
- Colony Nations already does this (ground truth item 7).

## 4. Keybind that opens a BlockUI window

- **Registration:** NeoForge `RegisterKeyMappingsEvent` on the mod bus, with `KeyMapping` and `KeyConflictContext.IN_GAME`. Read the key on `ClientTickEvent.Post` with `consumeClick()`.
  - MineColonies does exactly this in `com/minecolonies/api/client/ModKeyMappings.java:20-29`. It has one key, "toggle goggles", which is unbound by default (`InputConstants.UNKNOWN`).
  - Our own Colony Relations addon does the same in `mods-src/colonyrelations/.../client/ClientKeys.java`.
- **Opening the window:** the panel sends a request payload. The server answers with a view payload, and the client opens a `BOWindow` subclass with `.open()`.
  - Colony Nations already opens `WindowNations` and `WindowGovernment` this way from Town Hall tabs (`ui/TownHallTabs.java:77-81`).
  - A key handler calls the same request. The window needs no Town Hall: `WindowNations` takes the Town Hall view today, so Phase 2 adds a constructor without one.

**Default key, after the conflict check:**

| Key | Taken by | Source |
|---|---|---|
| K, J | Xaero's World Map x MineColonies | spec 00 and its [listing](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies) |
| B, M, Y | Xaero's Minimap (new waypoint, settings) and Xaero's World Map (open map) | [CurseForge Xaero FAQ](https://blog.curseforge.com/xaeros-minimap-mod-frequently-asked-questions/) |
| G | Fyrd 'N Fealty's book; also Colony Relations "Talk" (ours) | [modpackindex listing](https://www.modpackindex.com/mod/247260/minecolonies-fyrd-n-fealty); `ClientKeys.java` |
| J | Colony Relations "Journal" (ours); spec 00 says it must move | `ClientKeys.java` |
| U | Xaero's Minimap waypoints menu | `UNVERIFIED` (commonly cited, not found in a source I read) |

- **Default chosen: O (flagged).** I found no default use of O in the list above or in vanilla 1.21.1's controls.
  - **I cannot confirm** that no other mod in the ~378-mod pack binds O: I have no list of the pack's default bindings.
  - Phase 2 adds a startup check that logs any other key mapping that shares the panel key. Phase 2 also reads the PC instance's `options.txt` (read only) to list the actual bindings.
- **Shared keybind registry:** Phase 2 adds `docs/factions/keybinds.md` plus a `KeybindRegistry` class in Colony Nations that lists every key the in-house addons register.
  - Colony Relations' Journal moves off J there, as spec 00 asks.

## 5. Leader portraits

- BlockUI has `com/ldtteam/blockui/controls/EntityIcon.java`, which renders any `Entity` in a window (`setEntity(Entity)`, line 79; `setYaw` and `setPitch`).
  - MineColonies uses it for the citizen page (`core/client/gui/townhall/WindowCitizenPage.java:148`).
  - It needs a client-side entity. A leader of an unloaded or simulated settlement has no entity on the client.
- **Plan:**
  - Create a client-only citizen entity with `ModEntities.CITIZEN.create(level)` (`api/entity/ModEntities.java:30`).
  - Set its look from the leader's seed: `setFemale` (`api/entity/citizen/AbstractEntityCitizen.java:339`), `setTextureId` (line 483), and the `DATA_STYLE` synced field (line 84) set to the faction's style pack.
  - Show it in an `EntityIcon`. The entity is never added to the level.
- **`UNVERIFIED`:** that the citizen renderer draws correctly for an entity that has no colony on the client.
  - **Fallback:** the faction banner (`IColony#getColonyFlag()`, `api/colony/IColony.java:110`) drawn as an `ItemIcon`.
  - This is tested in Phase 2, and the fallback is used if the citizen renders blank.

## 6. Colony data for the panel

| Value | API |
|---|---|
| population | `IColony#getCitizenManager().getCurrentCitizenCount()` and `getMaxCitizens()` (`api/colony/managers/interfaces/ICitizenManager.java:88,109`) |
| buildings and levels | `IColony#getServerBuildingManager().getBuildings()`, `IBuilding#getBuildingLevel()`, `getBuildingType()` |
| Town Hall level | `getServerBuildingManager().getTownHall()` (`api/colony/managers/interfaces/ICommonRegisteredStructureManager.java:33`) then `getBuildingLevel()` |
| happiness | `IColony#getOverallHappiness()` (`api/colony/IColony.java:205`) |
| guards | citizens whose `getJob().isGuard()` (`api/colony/jobs/IJob.java:290`) |
| raid state | `getRaiderManager().isRaided()` |
| colour and flag | `getTeamColonyColor()`, `getColonyFlag()` (`api/colony/IColony.java:103,110`) |

- These values are only live for a loaded, real colony.
- Simulated settlements (Colony Nations' abstract state) report their simulated population, tier, buildings and strength (`settlement/Settlement.java`, `settlement/Strength.java`), as the Nations bookmark already does.

## 7. Overlapping addons

None of the following is in Scott's pack (pack manifest check in [../00-ground-truth.md §8](../00-ground-truth.md)); details are in [../07-compatibility.md](../07-compatibility.md).

| Mod | Hooks it occupies (from that check) | Effect on Factions |
|---|---|---|
| Dynasty | no public source | none known |
| Tensura x MineColonies | 11 Mixins, vanilla Structure villages | none in this pack |
| Colonies at War | War Room building, `WarBridge` API, no Mixins | none in this pack |
| War 'N Taxes | no public source; Forge 1.20.x | none in this pack |
| Fyrd 'N Fealty (new in spec 02) | key **G** for its book (listing above); factions, taxes, wars, spies, vassalage | Its MC version, loader, licence and source are not stated on the listing, so **I cannot confirm** which hooks it uses. It is not in the pack. Its G key is avoided. |

## Also verified for later phases (spec 02 section 2)

- **Migration (Phase 3):** MineColonies has no citizen-transfer API. The closest public path is:
  1. Serialise the citizen.
  2. Remove it from the old colony with `IEntityManager#removeCivilian` (`api/colony/managers/interfaces/IEntityManager.java:99`).
  3. Recreate it in the new colony with `ICitizenManager#resurrectCivilianData(CompoundTag, resetId, Level, BlockPos)` (`api/colony/managers/interfaces/ICitizenManager.java:74`), which MineColonies uses for graveyard resurrection.

  This is `UNVERIFIED` as a transfer. **Fallback:** remove the citizen and add a new citizen with the same name (abstract migration).
- **Knowledge (Phase 3):** `IResearchManager` (`api/research/IResearchManager.java`) exposes `getResearchTree()` and `getResearchEffects()`.
  - Partial sharing would mean reading one colony's completed research and granting progress in another.
  - This is `UNVERIFIED`. **Fallback:** a flat research-speed bonus that Colony Nations models itself, with no change to MineColonies research.

## Risks found in Phase 0

These are recorded in [risks-and-questions.md](risks-and-questions.md):
- One owned colony per player.
- `allowinfinitecolonies` is unreliable.
- The panel key is unconfirmed across the pack.
- Portrait rendering is `UNVERIFIED`.
- Migration and knowledge sharing are `UNVERIFIED`.
