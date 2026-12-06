/**
 * Colony Nations patches nothing of MineColonies: MineColonies' AGENTS.md says it does not support addons that patch
 * its internals, so every integration point goes through its public API, its event bus, Structurize's public placement
 * API and NeoForge events. The only Mixins are listed in docs/01-architecture.md section 6, each with its target and
 * reason. There are two, the two Scott allowed (decision D-T1, 2026-12-06; Xaero offers no registration call):
 * {@code worldmap.WorldMapHighlighterRegistryMixin} and {@code minimap.MinimapHighlighterRegistryMixin}, which register
 * the territory layer in Xaero's World Map and Xaero's Minimap. Client only, each applied only when its map is
 * installed. No other Mixin without asking Scott.
 */
package com.aexm.colonynations.mixin;
