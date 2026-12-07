/**
 * The six capital-only huts and their jobs (spec 08 Phase 4; docs/capitals/design.md section 6 and 15.7). Registered in
 * MineColonies' own registries ({@code minecolonies:buildings}, {@code minecolonies:jobs}) through NeoForge's
 * DeferredRegister, the way the temple ({@code clergy/}) and the council seats are. No Mixin and no reflection here; the
 * placement rule and the take-down net are in {@code core/CapitalHutKeeper}, the pure rules in {@code capital/CapitalHuts}.
 */
package com.aexm.colonynations.capitalhut;
