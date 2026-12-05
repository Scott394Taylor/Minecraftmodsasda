package com.aexm.colonyminds.core;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import net.neoforged.fml.ModList;

/**
 * Detects addons that change the same MineColonies systems (docs 00, "Adjacent addons").
 */
public final class CompatDetector
{
    /** Pathfinding Edition for MineColonies (GPL-3.0), mod id from its neoforge.mods.toml. */
    public static final String PATHFINDING_EDITION = "colonypathingedition";
    /** MindOfTheColony (MIT), mod id from its mods.toml. */
    public static final String MIND_OF_THE_COLONY = "mindofthecolony";

    private CompatDetector()
    {
    }

    public static boolean pathfindingEdition()
    {
        return ModList.get().isLoaded(PATHFINDING_EDITION);
    }

    public static boolean mindOfTheColony()
    {
        return ModList.get().isLoaded(MIND_OF_THE_COLONY);
    }

    /** Resolves AUTO. */
    public static ColonyMindsConfig.NavigatorMode navigatorMode()
    {
        final ColonyMindsConfig.NavigatorMode mode = ColonyMindsConfig.NAVIGATOR_MODE.get();
        if (mode != ColonyMindsConfig.NavigatorMode.AUTO)
        {
            return mode;
        }
        return pathfindingEdition() ? ColonyMindsConfig.NavigatorMode.DEFER : ColonyMindsConfig.NavigatorMode.LAYER;
    }

    public static void logFindings()
    {
        if (pathfindingEdition())
        {
            ColonyMinds.LOGGER.info("[colonyminds] Pathfinding Edition detected: per-node hazard costs default to DEFER");
        }
        if (mindOfTheColony())
        {
            ColonyMinds.LOGGER.info("[colonyminds] MindOfTheColony detected: no shared hooks, both run side by side");
        }
    }
}
