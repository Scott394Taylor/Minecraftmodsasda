package com.aexm.colonyminds.core;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.data.ColonyMindsSavedData;
import com.aexm.colonyminds.pathing.HazardContext;
import com.aexm.colonyminds.pathing.HazardMap;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-thread facade over the save data and short-lived caches. Everything here must be called on the
 * server thread; values handed to the pathfinding thread are immutable copies.
 */
public final class ColonyMindsState
{
    private static final int THREAT_RANGE = 32;
    private static final long THREAT_REFRESH_TICKS = 20;

    private record ThreatCache(long time, BlockPos center, List<HazardContext.Threat> threats)
    {
    }

    private static final Map<String, ThreatCache> THREATS = new HashMap<>();
    /** citizen key → (bad target, until game time). */
    private static final Map<String, Map.Entry<BlockPos, Long>> BAD_TARGETS = new HashMap<>();

    private ColonyMindsState()
    {
    }

    @Nullable
    public static MinecraftServer server()
    {
        return ServerLifecycleHooks.getCurrentServer();
    }

    /** Today's day index per {@link GameDays} (overworld clock); 0 when no server is running. */
    public static long today()
    {
        final MinecraftServer server = server();
        return server == null ? 0 : GameDays.dayOf(server.overworld().getDayTime());
    }

    public static String key(final IColony colony)
    {
        return ColonyMindsSavedData.colonyKey(colony.getDimension().location().toString(), colony.getID());
    }

    /** Colony data, created on first use; null when no server is running. */
    @Nullable
    public static ColonyData colonyData(@Nullable final IColony colony)
    {
        final MinecraftServer server = server();
        if (colony == null || server == null)
        {
            return null;
        }
        return ColonyMindsSavedData.get(server).colony(key(colony));
    }

    public static void markDirty()
    {
        final MinecraftServer server = server();
        if (server != null)
        {
            ColonyMindsSavedData.get(server).setDirty();
        }
    }

    /** Hostile mobs, swelling creepers and primed TNT near a position, cached per colony for one second. */
    public static List<HazardContext.Threat> threatsNear(final IColony colony, final BlockPos pos)
    {
        final long now = colony.getWorld().getGameTime();
        final String k = key(colony);
        final ThreatCache cached = THREATS.get(k);
        if (cached != null && now - cached.time() < THREAT_REFRESH_TICKS && cached.center().closerThan(pos, 16))
        {
            return cached.threats();
        }
        final List<HazardContext.Threat> out = new ArrayList<>();
        final AABB box = new AABB(pos).inflate(THREAT_RANGE);
        for (final net.minecraft.world.entity.Entity e : colony.getWorld().getEntities((net.minecraft.world.entity.Entity) null, box,
            e -> e instanceof Enemy || e instanceof PrimedTnt))
        {
            if (e instanceof Creeper creeper)
            {
                out.add(new HazardContext.Threat(e.getX(), e.getY(), e.getZ(), 7, creeper.getSwellDir() > 0 ? 15.0 / 8.0 : 1.0));
            }
            else if (e instanceof PrimedTnt)
            {
                out.add(new HazardContext.Threat(e.getX(), e.getY(), e.getZ(), 7, 15.0 / 8.0));
            }
            else
            {
                out.add(new HazardContext.Threat(e.getX(), e.getY(), e.getZ(), 8, 1.0));
            }
        }
        final List<HazardContext.Threat> immutable = List.copyOf(out);
        THREATS.put(k, new ThreatCache(now, pos.immutable(), immutable));
        return immutable;
    }

    public static void recordHazard(final ICitizenData citizen, final BlockPos pos, final float heat, final int cause)
    {
        final ColonyData data = colonyData(citizen.getColony());
        if (data == null || !ColonyMindsConfig.PATHING_ENABLED.get())
        {
            return;
        }
        data.hazards.record(pos, heat, cause, citizen.getId(), citizen.getColony().getWorld().getGameTime(), ColonyMindsConfig.HAZARD_HALF_LIFE_TICKS.get());
        markDirty();
    }

    public static void recordStuck(final Mob mob)
    {
        if (mob instanceof AbstractEntityCitizen citizen && citizen.getCitizenData() != null)
        {
            recordHazard(citizen.getCitizenData(), citizen.blockPosition(), 0.3f, HazardMap.CAUSE_STUCK);
        }
    }

    public static void markBadTarget(final AbstractEntityCitizen citizen, final BlockPos target)
    {
        if (citizen.getCitizenData() == null)
        {
            return;
        }
        final String k = key(citizen.getCitizenData().getColony()) + "#" + citizen.getCitizenData().getId();
        BAD_TARGETS.put(k, Map.entry(target.immutable(), citizen.level().getGameTime() + 2400));
    }

    public static boolean isBadTarget(final ICitizenData citizen, final BlockPos target)
    {
        final Map.Entry<BlockPos, Long> e = BAD_TARGETS.get(key(citizen.getColony()) + "#" + citizen.getId());
        return e != null && e.getKey().equals(target) && citizen.getColony().getWorld().getGameTime() < e.getValue();
    }

    public static void reportStuck(final Mob mob)
    {
        if (mob instanceof AbstractEntityCitizen citizen && citizen.getCitizenData() != null && ColonyMindsConfig.HAZARD_REPORTS.get())
        {
            ColonyMinds.LOGGER.debug("[colonyminds] {} reports being stuck at {}", citizen.getCitizenData().getName(), citizen.blockPosition());
            com.aexm.colonyminds.pathing.HazardReporter.reportStuck(citizen.getCitizenData(), citizen.blockPosition());
        }
    }

    /** Clears caches when the server stops. */
    public static void clear()
    {
        THREATS.clear();
        BAD_TARGETS.clear();
    }
}
