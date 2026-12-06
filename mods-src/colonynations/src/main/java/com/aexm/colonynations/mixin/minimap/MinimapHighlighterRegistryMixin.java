package com.aexm.colonynations.mixin.minimap;

import com.aexm.colonynations.integration.xaero.MinimapTerritoryHighlighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.common.minimap.highlight.AbstractHighlighter;
import xaero.common.minimap.highlight.HighlighterRegistry;

/**
 * The one Mixin into Xaero's Minimap that Scott allowed (decision D-T1, 2026-12-06; docs/territory/risks-and-questions.md),
 * the Minimap's twin of {@code mixin/worldmap/WorldMapHighlighterRegistryMixin}. Xaero's {@code MinimapSession} builds
 * its own highlighter list, freezes it with {@code end()} and keeps it in a private field (ground-truth.md section 1);
 * this adds the territory layer just before that. Client only, applied only when Xaero's Minimap is installed
 * ({@code requiredMods}), config not required. Nothing else of Xaero is touched.
 */
@Mixin(value = HighlighterRegistry.class, remap = false)
public abstract class MinimapHighlighterRegistryMixin
{
    @Shadow
    public abstract void register(AbstractHighlighter highlighter);

    @Inject(method = "end", at = @At("HEAD"))
    private void colonynations$registerTerritory(final CallbackInfo ci)
    {
        register(new MinimapTerritoryHighlighter());
    }
}
