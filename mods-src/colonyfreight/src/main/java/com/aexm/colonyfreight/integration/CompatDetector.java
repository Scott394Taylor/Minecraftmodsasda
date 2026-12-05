package com.aexm.colonyfreight.integration;

import com.aexm.colonyfreight.ColonyFreight;
import net.neoforged.fml.ModList;

/**
 * Runtime detection of companion and overlapping addons (docs/07-compatibility.md). Phase 1 only detects and
 * logs; the narrow interfaces below get real implementations in Phase 5.
 * <p>
 * Mod ids of the three in-house companions are known (this repo). Ids of the third-party overlapping addons
 * are UNVERIFIED (none of them is in the Arcanus Ex Machina pack, so they could not be checked against a jar);
 * they are listed so the log says plainly whether one was found.
 */
public final class CompatDetector
{
    public static final String COLONY_MINDS = "colonyminds";
    public static final String COLONY_RELATIONS = "colonyrelations";
    public static final String COLONY_NATIONS = "colonynations";

    /** UNVERIFIED mod ids, matched only for the log line. */
    private static final String[][] OVERLAPPING = {
        {"Create: Colony Logistics", "colony_logistics"},
        {"Supply Lines", "supplylines"},
        {"Create: MineColonies Link", "minecolonies_create_link"},
        {"Compatibility addon for MineColonies", "minecolonies_compatibility"},
        {"ColonyLink", "colonylink"},
        {"MineColonies: Transit Networks", "transitnetworks"},
    };

    private CompatDetector()
    {
    }

    public static boolean loaded(final String modId)
    {
        return ModList.get().isLoaded(modId);
    }

    public static void logFindings()
    {
        ColonyFreight.LOGGER.info("[colonyfreight] companions: colonyminds={}, colonyrelations={}, colonynations={}",
            loaded(COLONY_MINDS), loaded(COLONY_RELATIONS), loaded(COLONY_NATIONS));
        for (final String[] o : OVERLAPPING)
        {
            if (loaded(o[1]))
            {
                ColonyFreight.LOGGER.info("[colonyfreight] found overlapping addon {} ({}); Colony Freight only reorders queues, see docs/07", o[0], o[1]);
            }
        }
    }
}
