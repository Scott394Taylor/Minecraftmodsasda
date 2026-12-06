package com.aexm.colonynations.council;

import com.aexm.colonynations.config.NationsConfig;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.api.colony.requestsystem.resolver.IRequestResolver;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * One council seat of a Town Hall: a MineColonies worker module for one job. It differs from a normal worker
 * module in one way: MineColonies does not hire jobless citizens into it by itself unless the server config says so
 * (government.councilAutoFill), because a young colony needs its few citizens as builders and farmers. The seat is
 * filled from the Government tab ({@code core/GovernmentService}) or from MineColonies' own hire window.
 * <p>
 * It also adds no request resolvers: a stock Town Hall has none, and councillors request nothing in Phase 1, so the
 * Town Hall stays the same for the request system in new and in existing colonies.
 */
public class CouncilSeatModule extends WorkerBuildingModule
{
    private final String seat;

    public CouncilSeatModule(final String seat, final JobEntry entry, final Skill primary, final Skill secondary)
    {
        super(entry, primary, secondary, true, b -> CouncilJobs.seatLimit(b, seat));
        this.seat = seat;
    }

    public String seat()
    {
        return seat;
    }

    @Override
    public List<IRequestResolver<?>> createResolvers()
    {
        return List.of();
    }

    @Override
    public void onColonyTick(@NotNull final IColony colony)
    {
        if (NationsConfig.government() && NationsConfig.COUNCIL_JOBS.get() && NationsConfig.COUNCIL_AUTO_FILL.get())
        {
            super.onColonyTick(colony);
        }
    }
}
