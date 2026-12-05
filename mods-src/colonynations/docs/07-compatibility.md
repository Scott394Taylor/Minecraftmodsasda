# 07 Compatibility

None of these mods is in Arcanus Ex Machina (checked `pack/manifest.json`). Notes are for the future and for anyone using Colony Nations elsewhere.

| Mod | Status | Plan |
|---|---|---|
| **Colony Trade** (in-house, PR #8) | separate mod, overlapping caravans | Same caravan speed (1000 blocks/day) and warehouse delivery. Colony Trade = routes inside one player's realm; Colony Nations = trade between nations. No hard dependency. Open question Q1. |
| **Colony Relations** (in-house, PR #10) | soft dependency | Marriage alliance treaty needs it (`requiresMod`). Its relationships are per colony; a marriage between two colonies' leaders is not supported there yet (Q4). |
| **Colony Minds** (in-house, merged) | no overlap | none |
| **Trade Post** (GPL-3, NeoForge 1.21.1, no Mixins) | optional | `useTradePostCoins`: use its coins as currency when installed. Both add Town Hall tabs via ScreenEvent; our re-layout includes unknown bookmarks only if they use the same column. |
| **Colonies at War** (GPL-3, no Mixins) | complementary | Colony Nations stops at hostility. `HostilityEvent` and `INationsApi` let a bridge declare wars from our standings. Its own standing per colony pair would duplicate ours; a bridge should pick one. |
| **War 'N Taxes** | unverified | Modrinth lists 1.20.x Forge only; I cannot confirm a 1.21.1 NeoForge build. If one exists: its vassal/tribute could hook into `HostilityEvent`. |
| **Tensura x MineColonies** (GPL-3, 11 Mixins) | conflicts in theme | Also spawns faction villages and its own diplomacy tiers; running both doubles NPC towns. It pins MineColonies 1.1.1368. Not supported together. |
| **Dynasty** | unknown, no source | Self-building NPC villages and diplomacy; would overlap heavily. Not supported together. |
| **ColonyAutopilot** (GPL-3, 36 Mixins incl. Town Hall window) | possible UI clash | It mixes into the Town Hall window; our tab is added after Init and should survive, but untested. It must not be pointed at AI colonies (it would manage colonies it does not own only if their owner asks, and our owner is a fake player). |
| **Stylecolonies** (in pack) | works | Its packs appear in `StructurePacks`; cultures could list them in a datapack override. |
| **Xaero's maps** (in pack) | works | Colonies show as normal MineColonies colonies. |
