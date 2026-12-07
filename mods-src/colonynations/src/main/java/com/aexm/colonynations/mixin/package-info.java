/**
 * Colony Nations patches MineColonies in one place only. MineColonies' AGENTS.md says it does not support addons that
 * patch its internals, so every other integration point goes through its public API, its event bus, Structurize's
 * public placement API and NeoForge events. The only Mixins are listed in docs/01-architecture.md section 6, each with
 * its target and reason, and Scott allowed each one:
 * <ul>
 *   <li>{@code worldmap.WorldMapHighlighterRegistryMixin} and {@code minimap.MinimapHighlighterRegistryMixin} (decision
 *       D-T1, 2026-12-06; Xaero offers no registration call) register the territory layer in Xaero's World Map and
 *       Xaero's Minimap. Client only, each applied only when its map is installed.</li>
 *   <li>{@code citizen.CitizenAIServiceMixin} (Religion decision D-R1, 2026-12-07) lets citizens walk to the temple at
 *       service and festival times: MineColonies' citizen AI has no hook for a new activity.</li>
 * </ul>
 * No other Mixin without asking Scott.
 */
package com.aexm.colonynations.mixin;
