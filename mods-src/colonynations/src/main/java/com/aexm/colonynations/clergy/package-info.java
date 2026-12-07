/**
 * The temple hut and the clergy job (spec 07 Phase 2a; docs/religion/design.md section 4). Registered in MineColonies'
 * own registries ({@code minecolonies:buildings}, {@code minecolonies:jobs}) through NeoForge's DeferredRegister, the same
 * way Colony Freight registers its Depot and Colony Nations its council jobs. No Mixin and no reflection here; the one
 * citizen-AI Mixin Scott allowed for services (D-R1) lives in the Phase 2b package.
 */
package com.aexm.colonynations.clergy;
