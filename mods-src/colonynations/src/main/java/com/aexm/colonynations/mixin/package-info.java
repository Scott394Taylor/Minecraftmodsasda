/**
 * Colony Nations patches nothing of MineColonies: MineColonies' AGENTS.md says it does not support addons that patch
 * its internals, so every integration point goes through its public API, its event bus, Structurize's public placement
 * API and NeoForge events. The only Mixins are listed in docs/01-architecture.md section 6, each with its target and
 * reason. Today that is one: {@code worldmap.WorldMapHighlighterRegistryMixin}, which registers the territory layer
 * in Xaero's World Map (Scott's decision D-T1, 2026-12-06; Xaero offers no registration call). Client only, applied
 * only when Xaero's World Map is installed. Scott allowed one more for Xaero's Minimap (spec 03 Phase 3) and no other.
 */
package com.aexm.colonynations.mixin;
