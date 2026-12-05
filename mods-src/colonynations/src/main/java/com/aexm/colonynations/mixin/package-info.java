/**
 * Intentionally empty. Colony Nations uses no Mixins (spec: "API and events first, Mixins minimal, listed and
 * justified"). MineColonies' AGENTS.md says it does not support addons that patch its internals, so every integration
 * point goes through its public API, its event bus, Structurize's public placement API and NeoForge events. If a
 * Mixin ever becomes necessary it must be added to the list in docs/01-architecture.md section 6 with its target,
 * reason and the API request filed upstream.
 */
package com.aexm.colonynations.mixin;
