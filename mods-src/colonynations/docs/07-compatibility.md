# 07 Compatibility

None of these mods is in Arcanus Ex Machina (checked `pack/manifest.json`). Notes are for the future and for anyone using Colony Nations elsewhere.

| Mod | Status | Plan |
|---|---|---|
| **Colony Trade** (in-house, PR #8) | separate mod, overlapping caravans | Same caravan speed (1000 blocks/day) and warehouse delivery. Colony Trade = routes inside one player's realm; Colony Nations = trade between nations. No hard dependency. Open question Q1. |
| **Colony Relations** (in-house, PR #10) | soft dependency | Marriage alliance treaty needs it (`requiresMod`). Its relationships are per colony; a marriage between two colonies' leaders is not supported there yet (Q4). |
| **Colony Minds** (in-house, merged) | no overlap | none |
| **Trade Post** (GPL-3, NeoForge 1.21.1, no Mixins) | optional | `useTradePostCoins`: use its coins as currency when installed. Both add Town Hall tabs via ScreenEvent; our re-layout includes unknown bookmarks only if they use the same column. |
| **Colonies at War** (GPL-3, no Mixins) | complementary | Colony Nations stops at hostility. `HostilityEvent` and `INationsApi` let a bridge declare wars from our standings. Its own standing per colony pair would duplicate ours; a bridge should pick one. |
| **War 'N Taxes** | detected (Government Phase 4) | A NeoForge 1.21.1 build exists on CurseForge (project 1129258, file 8532793, `WarNTaxes-NeoForge-5.0.3.jar`). Colony Nations detects its mod id `minecolonytax` (read from the jar's `neoforge.mods.toml` in CI run 47659708905 and checked on every run, `war/WarAddons`) and logs it. Spec 01: it owns player-vs-player war and taxation when present. Since Government Phase 5, player-vs-player war in Colony Nations (`government.war.playerVsPlayer`) is refused and running ones end while it is loaded; AI-versus-player war (`againstPlayers`, off by default) still runs. |
| **Fyrd 'N Fealty** | unverified | Spec 01 names it (faction realms with taxes, wars and spies). No download or mod id found. Its id can be added to config `government.war.addonModIds` to be treated like War 'N Taxes. |
| **Tensura x MineColonies** (GPL-3, 11 Mixins) | conflicts in theme | Also spawns faction villages and its own diplomacy tiers; running both doubles NPC towns. It pins MineColonies 1.1.1368. Not supported together. |
| **Dynasty** | unknown, no source | Self-building NPC villages and diplomacy; would overlap heavily. Not supported together. |
| **ColonyAutopilot** (GPL-3, 36 Mixins incl. Town Hall window) | possible UI clash | It mixes into the Town Hall window; our tab is added after Init and should survive, but this is untested. |
| **Stylecolonies** (in pack) | works | Its packs appear in `StructurePacks`; cultures could list them in a datapack override. |
| **Xaero's maps** (in pack) | works | Colonies show as normal MineColonies colonies. |

## MineColonies raids (Government Phase 5)

With `government.war.againstPlayers` on, an AI faction at war with a player's faction raids the player's colony through
MineColonies' own raid manager (`IRaiderManager#raiderEvent`, raider type from the AI culture, no ships), but only while
MineColonies' server config has `raidersbreakblocks = false` and `raidersbreakdoors = false` (both true by default),
or Colony Nations' `government.war.raidsMayBreakBlocks` is on. Otherwise the raid is settled without raiders and the
colony is not touched. MineColonies' own refusals apply too (Peaceful difficulty, `enableColonyRaids` off, nobody
important near, colony too small). A war raid counts as the colony's raid for MineColonies' raid timer. CustomRaids is
not in the pack and is not used.

## MineColonies ranks during a war (Government Phase 5 part 2)

While a player's faction is at war with an AI faction (with `againstPlayers` on and `government.war.hostileGuards` on,
the default), Colony Nations gives the faction's members MineColonies' Hostile rank in the AI faction's real colonies,
so their guards attack them and they may fight back (design 20.3). It changes only a Neutral rank, records what it
gave in `Settlement.hostileTo`, and takes only those back at peace, the same way it handles Friend ranks for open
borders. MineColonies' default Hostile rank may hurt citizens and visitors and see the map border, and has no right to
place or break blocks (`core/colony/permissions/Permissions.java` `loadRanks`, lines 208-213, at the pinned tag);
MineColonies' `pvp_mode`, which lets a hostile player break a Town Hall, is never changed.
