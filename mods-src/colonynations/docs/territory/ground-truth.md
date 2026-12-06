# Territory and Borders (spec 03): Phase 0 Ground Truth

Answers to spec 03's Phase 0 questions, with the file or page each answer comes from. Anything not read from a source
in this session is labelled `UNVERIFIED` with the fallback the design uses. Pinned versions: Minecraft 1.21.1,
NeoForge 21.1.x, MineColonies 1.1.1420 (tag `v1.21.1-1.1.1420`; paths below are relative to its `src/main/java/`).

## 1. Xaero's World Map and Minimap: drawing chunk overlays

Source: the reconnaissance report and compatibility notes of an open-source NeoForge 1.21.1 addon that draws chunk
overlays on both Xaero maps, [HexaHexes/tensura-xaero-integration](https://github.com/HexaHexes/tensura-xaero-integration)
(`RECONNAISSANCE.md` sections 3.1 to 3.4, `COMPATIBILITY.md` section 4). Its authors decompiled Xaero's World Map
**1.47.0** (mod id `xaeroworldmap`) and Xaero's Minimap **26.6.0** (`xaerominimap`); every finding below is marked
"verified" there for those two versions only.

- **No API artifact.** "Neither Xaero mod publishes an API artifact or a documented third-party overlay API"
  (`COMPATIBILITY.md` 4). The public classes in the jars are the only interface, and nothing promises they stay the same.
- **Overlay = highlighter callback.** World Map: `xaero.map.highlight.AbstractHighlighter` and
  `xaero.map.highlight.ChunkHighlighter` (`protected ChunkHighlighter(boolean coveringOutsideDiscovered)`,
  `calculateRegionHash`, `regionHasHighlights`, `chunkIsHighlit`, `getChunkHighlitColor` returning 256 colours per chunk,
  subtle and blunt block tooltips). Minimap: separate classes of the same shape in `xaero.common.minimap.highlight`.
  Colour ints are `blue << 24 | green << 16 | red << 8 | alpha` (`DimensionHighlighterHandler.applyChunkHighlightColors`).
- **Fog of war is built in.** With `coveringOutsideDiscovered = false` Xaero never draws or tooltips a highlighter on a
  chunk the player has not mapped.
- **Redraw.** A region repaints when the highlighter's `calculateRegionHash` for it changes; a constant hash never
  repaints. `DimensionHighlighterHandler.clearCachedHash(rx, rz)` is public. Map regions are 32 x 32 chunks, the same
  size as this module's grid regions.
- **Minimap redraw** (read for Phase 3; `RECONNAISSANCE.md` "Forcing a minimap redraw", and the addon's
  `client/XaeroMinimapAccess.java`): "`MinimapWriter.getDimensionHighlightHandler()` is public and
  `DimensionHighlighterHandler.requestRefresh(regionX, regionZ)` bumps the writer's highlight version when the region
  is inside the loading canvas (and `requestRefresh()` for the whole canvas)". The writer is reached through
  `BuiltInHudModules.MINIMAP.getCurrentSession()` (`xaero.hud.minimap.module.MinimapSession`), `getProcessor()`
  (`xaero.common.minimap.MinimapProcessor`), `getMinimapWriter()` (`xaero.common.minimap.write.MinimapWriter`). The
  Minimap highlighter overrides `regionHasHighlights`, `chunkIsHighlit`, `getColors`, `addChunkHighlightTooltips` and
  `addBlockHighlightTooltips` (the last two take `xaero.hud.minimap.info.render.compile.InfoDisplayCompiler`).
- **Registration is the gap.** `WorldMapSession.init` builds a `HighlighterRegistry`, registers Open Parties and Claims'
  highlighters itself when OPAC is present (`SupportMods.pac()`), then calls `end()`, which makes the list
  unmodifiable; `register` after that throws `UnsupportedOperationException`. There is no NeoForge event for it. The
  Minimap keeps its own registry in a private field with no getter, and the World Map's hook that would forward
  highlighters to it is an empty method in 1.21.1. Both projects that draw overlays use **one mixin per map at
  `HighlighterRegistry.end()` HEAD**, client-only, with `requiredMods` so it never applies without that map. A second
  addon read in this session (package `de.coincraft.mapzones`, "tested with Xaero's World Map 1.47.0") uses the same
  injection point; its repository URL was not recorded, so it counts as corroboration only.

**Consequence for this project:** CLAUDE.md forbids Mixins unless Scott decides otherwise. The Xaero layer (Phase 2)
therefore waits for Scott's decision D-T1 ([risks-and-questions.md](risks-and-questions.md)). Phase 1 does not touch
Xaero at all; territory computes and works without any map mod (spec 03 hard constraint).

**Which Xaero versions the pack has** (Phase 2): the pack manifest (`pack/manifest.json` on branch
`chore/repo-scaffold`, the 2026-12-02 audit of the instance) lists Xaero's World Map **1.47.0**
(`xaeroworldmap-neoforge-1.21.1-1.47.0.jar`, CurseForge file 9067277) and Xaero's Minimap **26.6.0**
(`xaerominimap-neoforge-1.21.1-26.6.0.jar`, file 9067173): exactly the versions the source above verified. The
manifest is a snapshot; if the pack updates Xaero, the hook must be checked again (R-T1). Colony Nations compiles
against file 9067277 (compile only).

**`requiredMods` in a `[[mixins]]` entry** (Phase 2): NeoForge's current mods.toml documentation lists it ("Mod IDs that
must be present for these mixins to be applied", [docs.neoforged.net](https://docs.neoforged.net/docs/gettingstarted/modfiles/)),
and both overlay addons use it on NeoForge 21.1 (the reference builds against 21.1.259; the pack runs 21.1.268). The
1.21.1 page of the documentation does not mention it, and the FancyModLoader version that added it was not found:
`UNVERIFIED` for 21.1.268. Fallback if it is ignored: the Mixin config is client-only and `required: false`, so a
client without Xaero's World Map only logs that the target class was not found, and a dedicated server never applies
client Mixins.

## 2. How the MineColonies map addons and Open Parties and Claims register their layers

| Addon | Mechanism | Status |
|---|---|---|
| Open Parties and Claims | Xaero's World Map registers OPAC's highlighters itself inside `WorldMapSession.init` (section 1) | Verified through the source above |
| Xaero's World Map x MineColonies ([listing](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)) | Not read: no source found | `UNVERIFIED`; most likely a highlighter registered the same way |
| MapColonies ([listing](https://www.modpackindex.com/mod/232608/mapcolonies-minecolonies-addon-for-xaeros-minimap)) | Not read: no source found | `UNVERIFIED` |
| FTB Chunks ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/ftb-chunks-forge)) | Its own map. In the pack: FTB Chunks 2101.1.24 and "FTB Chunks x Xaero's Compat" 1.4.0 (pack manifest, Phase 2), which shows FTB claims on Xaero's maps; how it registers is not read | In pack (manifest); mechanism `UNVERIFIED` |

**Draw order:** highlighters registered at `end()` HEAD come after OPAC's in the list. Whether a later highlighter is
drawn above or below an earlier one is `UNVERIFIED`; Phase 2 checks it in game. The design keeps territory translucent
and leaves colony claims to the claim addons (spec 03 section 3.1), so either order stays readable.

## 3. Reading terrain without loading or generating chunks

All three answers are used by code already on `main` (`worldgen/TerrainProbe.java`, which CI compiles):

- **Biome:** `ChunkGenerator#getBiomeSource().getNoiseBiome(quartX, quartY, quartZ, randomState.sampler())`
  (`TerrainProbe.biomeTags`). This asks the biome source directly; no chunk is created.
- **Height estimate:** `ChunkGenerator#getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG | OCEAN_FLOOR_WG, level,
  randomState)` (`TerrainProbe.baseHeight`). It runs the noise router for one column; no chunk is created. Its cost on
  the pack's real generator (with Terralith and other worldgen mods) is `UNVERIFIED`: the GameTest world is superflat,
  so the in-game test only measures the flat generator. Phase 5 measures it (R-T3).
- **Already-generated chunks:** only **loaded** chunks are cheap. `ServerChunkCache#getChunkNow(x, z)` returns a loaded
  chunk or null without loading; its heightmaps (`LevelChunk#getHeight(Heightmap.Types, x, z)`) and blocks are in
  memory. A generated chunk that is not loaded sits in a region file; reading it is disk work, so this module does not
  do it. Instead every chunk starts from the generator estimate and is refined the first time it loads
  (NeoForge `ChunkEvent.Load`, posted for every chunk load).

## 4. Biome tags

NeoForge's `c:` biome tags (`net/neoforged/neoforge/common/Tags.java`, class `Tags.Biomes`, read in Government Phase 0):
`c:is_ocean`, `c:is_deep_ocean`, `c:is_shallow_ocean`, `c:is_river`, `c:is_mountain`, `c:is_mountain/peak`,
`c:is_mountain/slope`, `c:is_hill`, `c:is_windswept`, `c:is_plateau`, `c:is_forest`, `c:is_taiga`, `c:is_jungle`,
`c:is_swamp`, `c:is_desert`, `c:is_badlands`, `c:is_plains`. The data also lists the vanilla `minecraft:is_*` tags of
the same meaning. Lakes have no biome tag, so a depth rule classifies them (water at least 3 blocks deep over the ocean
floor heightmap). Whether Terralith's and other modded biomes carry these tags is `UNVERIFIED` (R-T2); an untagged
biome falls back to plains (1.0) plus the slope bands, so mountains still cost by relief.

## 5. Colony claims (spec 03 section 1: claims always inside their faction's territory)

- `ColonyUtils.getOwningColony(ChunkAccess)` (`com/minecolonies/api/util/ColonyUtils.java:154`) reads a chunk's
  owning colony from its claim data.
- `IColony#getLoadedChunks()` (`api/colony/IColony.java:390`, `core/colony/Colony.java:1913`) is the set of the colony's
  claimed chunks that are loaded now (filled by `ChunkClaimData` and `ChunkDataHelper` on load).
- A new colony claims `initialColonySize` chunks around its centre (`ChunkDataHelper.claimColonyChunks`,
  `core/util/ChunkDataHelper.java:82`; default 4, `api/configuration/ServerConfiguration.java:171`). Huts claim more.
- So: claims are known exactly for loaded chunks; unloaded claimed chunks are learnt when they load. Territory never
  writes claims or protection.

## 6. Server-to-client sync of the MineColonies map addons

`UNVERIFIED` (no source read for either addon). Phase 2 uses the pattern the spec asks for: compressed per-region
snapshots (32 x 32 chunks, run-length encoded) when a player first needs a region, then deltas, inside a stated
bandwidth budget.
