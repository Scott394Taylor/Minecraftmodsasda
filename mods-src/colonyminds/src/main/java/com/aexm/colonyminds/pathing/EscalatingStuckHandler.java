package com.aexm.colonyminds.pathing;

import com.aexm.colonyminds.core.ColonyMindsState;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.entity.pathfinding.IStuckHandler;
import com.minecolonies.core.entity.pathfinding.navigation.MinecoloniesAdvancedPathNavigate;
import net.minecraft.world.entity.Mob;

/**
 * Decorator around MineColonies' stuck handler (docs A5). MineColonies' handler does the actual unsticking;
 * this one watches its stuck level and adds memory, a re-plan, and a report.
 */
public final class EscalatingStuckHandler implements IStuckHandler<MinecoloniesAdvancedPathNavigate>
{
    @SuppressWarnings("rawtypes")
    private final IStuckHandler delegate;
    private final Mob mob;
    private int handledLevel;

    @SuppressWarnings("rawtypes")
    public EscalatingStuckHandler(final IStuckHandler delegate, final Mob mob)
    {
        this.delegate = delegate;
        this.mob = mob;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void checkStuck(final MinecoloniesAdvancedPathNavigate navigator)
    {
        delegate.checkStuck(navigator);
        final int level = delegate.getStuckLevel();
        if (level < handledLevel)
        {
            handledLevel = 0;
        }
        if (level >= 2 && handledLevel < 2)
        {
            handledLevel = 2;
            ColonyMindsState.recordStuck(mob);
            navigator.recalc();
        }
        if (level >= 4 && handledLevel < 4)
        {
            handledLevel = 4;
            if (mob instanceof AbstractEntityCitizen citizen && navigator.getSafeDestination() != null)
            {
                ColonyMindsState.markBadTarget(citizen, navigator.getSafeDestination());
            }
        }
        if (level >= 6 && handledLevel < 6)
        {
            handledLevel = 6;
            ColonyMindsState.reportStuck(mob);
        }
    }

    @Override
    public void resetGlobalStuckTimers()
    {
        delegate.resetGlobalStuckTimers();
        handledLevel = 0;
    }

    @Override
    public int getStuckLevel()
    {
        return delegate.getStuckLevel();
    }
}
