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
 * Phase 1 does the sleep-side sync. Applying abstract progress to the real colony on wake ({@link HandOff#plan}:
 * place/upgrade buildings) is Phase 2; until then the plan is only logged.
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
                continue;
            }
            final IColony colony = RealColonies.colony(s);
            final boolean now = colony != null && colony.isActive();
            final boolean before = awake.contains(s.id);
            if (now && !before)
            {
                awake.add(s.id);
                final int steps = HandOff.plan(s, RealColonies.snapshot(colony, s)).size();
                if (steps > 0)
                {
                    ColonyNations.LOGGER.debug("[colonynations] {} woke with {} pending build steps (applied from Phase 2)", s.name, steps);
                }
                NeoForge.EVENT_BUS.post(new SettlementWakeEvent(s.id, s.colonyId));
                TownKeeper.runSafely(service, s);
            }
            else if (!now && before)
            {
                awake.remove(s.id);
                if (colony != null)
                {
                    // Buildings: real wins. Population stays abstract in Phase 1: citizens are not handed off yet
                    // (MineColonies spawns its own few on first activation), and copying that count back would shrink
                    // a town to a hamlet. Deviation D3 in docs/phase-1-report.md.
                    HandOff.syncBuildings(s, RealColonies.snapshot(colony, s));
                }
                s.lastSimDay = state.day;
                service.markDirty();
                NeoForge.EVENT_BUS.post(new SettlementSleepEvent(s.id, s.colonyId));
            }
        }
    }
}
