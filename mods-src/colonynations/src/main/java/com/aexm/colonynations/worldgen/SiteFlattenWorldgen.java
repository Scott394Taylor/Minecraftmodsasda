package com.aexm.colonynations.worldgen;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers the ground-levelling feature {@code colonynations:site_flatten} (docs/17-founding-sites.md section 17.8)
 * and keeps the snapshot of planned sites it reads up to date. The configured feature, placed feature and biome
 * modifier are data files under {@code data/colonynations/}.
 */
public final class SiteFlattenWorldgen
{
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, ColonyNations.MOD_ID);
    public static final DeferredHolder<Feature<?>, SiteFlattenFeature> SITE_FLATTEN =
        FEATURES.register("site_flatten", () -> new SiteFlattenFeature(NoneFeatureConfiguration.CODEC));

    /** The snapshot's key last published, so an unchanged set of sites is not rebuilt into a new snapshot. */
    private static String lastKey;

    private SiteFlattenWorldgen()
    {
    }

    public static void register(final IEventBus modBus)
    {
        FEATURES.register(modBus);
    }

    /**
     * Publishes the planned sites for world-gen threads: every ABSTRACT settlement that is not a player's and not an
     * outpost, at its planned centre and height. Null while {@code flattenSites} or spawning is off.
     */
    public static void refresh(final NationsService service)
    {
        if (!NationsConfig.SPAWNING.get() || !NationsConfig.FLATTEN_SITES.get())
        {
            clear();
            return;
        }
        final Map<String, List<SiteFlatten.Site>> sites = new HashMap<>();
        final StringBuilder key = new StringBuilder();
        for (final Settlement s : service.state().settlements.values())
        {
            if (s.state != SettlementState.ABSTRACT || s.playerOwned || s.dimension == null || Outposts.isOutpost(s))
            {
                continue;
            }
            sites.computeIfAbsent(s.dimension, d -> new ArrayList<>()).add(new SiteFlatten.Site(s.x, s.z, s.y));
            key.append(s.dimension).append(s.x).append(',').append(s.z).append(',').append(s.y).append(';');
        }
        final SiteFlatten.Params params = new SiteFlatten.Params(NationsConfig.FLATTEN_RADIUS.get(), NationsConfig.FLATTEN_APRON.get(), 1);
        key.append(params);
        final String k = key.toString();
        if (k.equals(lastKey) && SiteFlatten.snapshot() != null)
        {
            return;
        }
        final Map<String, List<SiteFlatten.Site>> frozen = new HashMap<>();
        sites.forEach((d, l) -> frozen.put(d, List.copyOf(l)));
        SiteFlatten.publish(new SiteFlatten.Snapshot(Map.copyOf(frozen), params));
        lastKey = k;
    }

    /** Server stopped (or flattening off): world-gen threads see no sites. */
    public static void clear()
    {
        SiteFlatten.publish(null);
        lastKey = null;
    }
}
