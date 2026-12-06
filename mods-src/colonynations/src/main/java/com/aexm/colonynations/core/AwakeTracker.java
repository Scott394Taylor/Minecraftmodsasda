package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.SettlementSleepEvent;
import com.aexm.colonynations.api.event.SettlementWakeEvent;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.HandOff;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.colony.IColony;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Set;

/**
 * Hybrid hand-off (docs/01-architecture.md section 3). A real AI settlement is "awake" while MineColonies ticks its
 * colony (state ACTIVE, i.e. a player is close). While awake MineColonies is the truth and the abstract simulation
 * leaves it alone; when it falls asleep the real colony is copied into the abstract record ({@link HandOff#sync}) and
 * abstract time restarts from today, so no day is counted twice.
 * <p>
 * On wake, {@link TownKeeper} runs once (citizens toward the abstract population) and {@code Construction} builds
 * what the record gained meanwhile ({@link HandOff#plan}: place/upgrade buildings).
 */
final class AwakeTracker
{
    private AwakeTracker()
    {
    }

    static void update(final NationsService service, final Set<String> awake)
    {
        final WorldState state = service.state();
        for (final Settlement s : state.settlements.values())
        {
            if (s.playerOwned || s.state != SettlementState.REAL)
            {
                awake.remove(s.id); // a ruin (Removal) is never awake again
                continue;
            }
            final IColony colony = RealColonies.colony(s);
            final boolean now = colony != null && colony.isActive();
            final boolean before = awake.contains(s.id);
            if (now && !before)
            {
                awake.add(s.id);
                final int steps = HandOff.plan(s, RealColonies.snapshot(state, colony, s)).size();
                if (steps > 0)
                {
                    ColonyNations.LOGGER.debug("[colonynations] {} woke with {} pending build step(s)", s.name, steps);
                    service.construction().wakeAll();
                }
                NeoForge.EVENT_BUS.post(new SettlementWakeEvent(s.id, s.colonyId));
                TownKeeper.runSafely(service, s);
                Provisioner.runSafely(service, s);
                service.fieldPlots().wakeAll();
            }
            else if (!now && before)
            {
                awake.remove(s.id);
                if (colony != null)
                {
                    // Buildings: real wins. Population: the larger of the two (Phase 2). Real growth (births) is
                    // kept; a real colony that is still filling up (TownKeeper adds citizens while a player is near)
                    // does not shrink the town.
                    final HandOff.RealSnapshot real = RealColonies.snapshot(state, colony, s);
                    HandOff.syncBuildings(s, real);
                    s.population = Math.max(s.population, real.population());
                }
                s.lastSimDay = state.day;
                service.markDirty();
                NeoForge.EVENT_BUS.post(new SettlementSleepEvent(s.id, s.colonyId));
            }
        }
    }
}
