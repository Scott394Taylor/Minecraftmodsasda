package com.aexm.colonynations.clergy;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.ai.IStateAI;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.TickingTransition;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.minecolonies.core.entity.pathfinding.navigation.EntityNavigationUtils;
import net.minecraft.core.BlockPos;

/**
 * Religion Phase 2b part 2 (spec 07; docs/religion/design.md section 16): a citizen going to a service or festival and
 * staying there. Scott's decision D-R1 (2026-12-07) allows one Mixin into MineColonies' citizen AI
 * ({@code mixin/citizen/CitizenAIServiceMixin}); it builds one of these for every citizen, next to MineColonies' own
 * minimal AIs, and sends the citizen into {@link ServiceState#GO_TO_SERVICE} when {@code core/ServiceKeeper} says so. Like
 * MineColonies' {@code EntityAICitizenWander} (core/entity/ai/minimal/EntityAICitizenWander.java at tag
 * v1.21.1-1.1.1420) it only adds {@link TickingTransition}s for its own states to {@code EntityCitizen#getCitizenAI()};
 * MineColonies' own choice (sleep, food, sickness, raids) still runs first, and when the service ends its next choice
 * (work or idle) takes the citizen out of these states.
 * <p>
 * Where: the nearest temple of the colony at level 1 or more ({@link BuildingTemple}), else its town hall, re-read once a
 * minute; with neither the citizen keeps the service where it stands (no work either). Walking uses
 * {@code EntityNavigationUtils#walkToBuilding} (core/entity/pathfinding/navigation/EntityNavigationUtils.java:115).
 */
public final class EntityAIService implements IStateAI
{
    /** Our states (MineColonies' {@code IState} is an empty marker interface). */
    public enum ServiceState implements IState
    {
        GO_TO_SERVICE,
        AT_SERVICE
    }

    /** Ticks between two path checks while walking, and between two looks while at the service. */
    private static final int WALK_RATE = 20;
    private static final int STAY_RATE = 40;
    /** How long a chosen place is kept before the colony's buildings are read again. */
    private static final long PLACE_TICKS = 1200;

    private final EntityCitizen citizen;
    private IBuilding place;
    private long placeTick = Long.MIN_VALUE;

    public EntityAIService(final EntityCitizen citizen)
    {
        this.citizen = citizen;
        citizen.getCitizenAI().addTransition(new TickingTransition<>(ServiceState.GO_TO_SERVICE, () -> true, this::walk, WALK_RATE));
        citizen.getCitizenAI().addTransition(new TickingTransition<>(ServiceState.AT_SERVICE, () -> true, this::stay, STAY_RATE));
    }

    private IState walk()
    {
        final IBuilding b = place();
        if (b == null || EntityNavigationUtils.walkToBuilding(citizen, b))
        {
            return ServiceState.AT_SERVICE;
        }
        return ServiceState.GO_TO_SERVICE;
    }

    private IState stay()
    {
        final IBuilding b = place();
        if (b != null && !EntityNavigationUtils.walkToBuilding(citizen, b))
        {
            return ServiceState.GO_TO_SERVICE;
        }
        if (b != null)
        {
            final BlockPos p = b.getPosition();
            citizen.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 1.5, p.getZ() + 0.5);
        }
        return ServiceState.AT_SERVICE;
    }

    private IBuilding place()
    {
        final long now = citizen.level().getGameTime();
        if (now - placeTick < PLACE_TICKS && (place == null || !place.isDeconstructed()))
        {
            return place;
        }
        placeTick = now;
        place = null;
        final ICitizenData data = citizen.getCitizenData();
        final IColony colony = data == null ? null : data.getColony();
        if (colony == null)
        {
            return null;
        }
        place = nearestTemple(colony, citizen.blockPosition());
        if (place == null)
        {
            place = colony.getServerBuildingManager().getTownHall();
        }
        return place;
    }

    /** The colony's built temple (level 1+) nearest {@code from}, or null. */
    public static IBuilding nearestTemple(final IColony colony, final BlockPos from)
    {
        IBuilding best = null;
        double bestDist = Double.MAX_VALUE;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b instanceof BuildingTemple && b.getBuildingLevel() > 0 && !b.isDeconstructed())
            {
                final double d = b.getPosition().distSqr(from);
                if (d < bestDist)
                {
                    bestDist = d;
                    best = b;
                }
            }
        }
        return best;
    }
}
