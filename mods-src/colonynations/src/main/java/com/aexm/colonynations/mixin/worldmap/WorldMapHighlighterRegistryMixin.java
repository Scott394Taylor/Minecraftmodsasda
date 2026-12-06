package com.aexm.colonynations.mixin.worldmap;

import com.aexm.colonynations.integration.xaero.WorldMapTerritoryHighlighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.highlight.AbstractHighlighter;
import xaero.map.highlight.HighlighterRegistry;

/**
 * The one Mixin into Xaero's World Map that Scott allowed (decision D-T1, 2026-12-06; docs/territory/risks-and-questions.md).
 * Xaero builds its highlighter list in {@code WorldMapSession.init} and {@code end()} makes it unmodifiable, with no
 * event or API to add one (ground-truth.md section 1). This adds the territory layer just before that. Client only,
 * applied only when Xaero's World Map is installed ({@code requiredMods} in neoforge.mods.toml), and the config is
 * not required, so a changed Xaero logs an error instead of stopping the game. Nothing else of Xaero is touched.
 */
@Mixin(value = HighlighterRegistry.class, remap = false)
public abstract class WorldMapHighlighterRegistryMixin
{
    @Shadow
    public abstract void register(AbstractHighlighter highlighter);

    @Inject(method = "end", at = @At("HEAD"))
    private void colonynations$registerTerritory(final CallbackInfo ci)
    {
        register(new WorldMapTerritoryHighlighter());
    }
}
