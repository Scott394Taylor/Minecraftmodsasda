package com.aexm.colonyminds.core;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.autonomy.CitizenActivityHook;
import com.aexm.colonyminds.autonomy.DecisionService;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.data.ColonyData;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Round-robin, time-sliced evaluation of all citizens of all colonies (docs/06-performance.md).
 * <p>
 * Each server tick spends at most {@code citizenBudgetPerTick} citizen turns. A citizen is never evaluated
 * twice within {@code minTurnIntervalTicks}. Colony-level work (scan for births and raids, hazard snapshot)
 * runs once per colony per 100 ticks, also round-robin.
 */
public final class ColonyScheduler
{
    private record Turn(IColony colony, int citizenId)
    {
    }

    private static final Deque<Turn> QUEUE = new ArrayDeque<>();
    private static final Map<String, Long> LAST_TURN = new HashMap<>();
    private static final Map<String, Long> LAST_COLONY_SCAN = new HashMap<>();
    private static final long COLONY_SCAN_INTERVAL = 100;

    private ColonyScheduler()
    {
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        if (!ColonyMindsConfig.loaded())
        {
            return;
        }
        final long now = event.getServer().overworld().getGameTime();
        if (QUEUE.isEmpty())
        {
            refill();
        }
        int budget = ColonyMindsConfig.CITIZEN_BUDGET_PER_TICK.get();
        final int minInterval = ColonyMindsConfig.MIN_TURN_INTERVAL_TICKS.get();
        while (budget > 0 && !QUEUE.isEmpty())
        {
            final Turn turn = QUEUE.pollFirst();
            final String k = ColonyMindsState.key(turn.colony()) + "#" + turn.citizenId();
            if (now - LAST_TURN.getOrDefault(k, Long.MIN_VALUE / 2) < minInterval)
            {
                continue;
            }
            LAST_TURN.put(k, now);
            budget--;
            try
            {
                runTurn(turn.colony(), turn.colony().getCitizenManager().getCivilian(turn.citizenId()));
            }
            catch (final RuntimeException e)
            {
                // Never let Colony Minds break a server tick.
                ColonyMinds.LOGGER.error("[colonyminds] citizen turn failed for {}", k, e);
            }
        }
    }

    private static void refill()
    {
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            for (final ICitizenData citizen : colony.getCitizenManager().getCitizens())
            {
                QUEUE.addLast(new Turn(colony, citizen.getId()));
            }
            maybeScanColony(colony);
        }
    }

    private static void maybeScanColony(final IColony colony)
    {
        final long now = colony.getWorld().getGameTime();
        final String key = ColonyMindsState.key(colony);
        if (now - LAST_COLONY_SCAN.getOrDefault(key, Long.MIN_VALUE / 2) < COLONY_SCAN_INTERVAL)
        {
            return;
        }
        LAST_COLONY_SCAN.put(key, now);
        final ColonyData data = ColonyMindsState.colonyData(colony);
        if (data != null)
        {
            ColonyScan.scan(colony, data);
            data.hazards.maybePublish(now, ColonyMindsConfig.HAZARD_HALF_LIFE_TICKS.get(), 100);
        }
    }

    private static void runTurn(final IColony colony, @Nullable final ICitizenData citizen)
    {
        if (citizen == null)
        {
            return;
        }
        final ColonyData data = ColonyMindsState.colonyData(colony);
        if (data == null)
        {
            return;
        }
        citizen.getEntity().ifPresent(entity -> {
            if (entity instanceof EntityCitizen ec && ColonyMindsConfig.AUTONOMY_ENABLED.get())
            {
                final CitizenActivityHook hook = CitizenActivityHook.attachIfReady(ec);
                if (hook != null)
                {
                    DecisionService.onTurn(citizen, ec, hook, data);
                }
            }
        });
    }

    public static void clear()
    {
        QUEUE.clear();
        LAST_TURN.clear();
        LAST_COLONY_SCAN.clear();
    }
}
