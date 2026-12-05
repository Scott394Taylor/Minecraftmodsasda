package com.aexm.colonyminds.pathing;

import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.minecolonies.api.entity.pathfinding.IStuckHandler;
import com.minecolonies.api.util.CompatibilityUtils;
import com.minecolonies.core.entity.pathfinding.PathfindingUtils;
import com.minecolonies.core.entity.pathfinding.navigation.MinecoloniesAdvancedPathNavigate;
import com.minecolonies.core.entity.pathfinding.navigation.PathingStuckHandler;
import com.minecolonies.core.entity.pathfinding.pathjobs.PathJobMoveToLocation;
import com.minecolonies.core.entity.pathfinding.pathresults.PathResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Citizen navigator registered through MineColonies' {@code IPathNavigateRegistry}.
 * <p>
 * Same as MineColonies' navigator except: {@code walkTo} builds a {@link HazardPathJobMoveToLocation} with a
 * {@link HazardContext} captured here on the server thread, and any stuck handler MineColonies sets is wrapped
 * in {@link EscalatingStuckHandler}.
 */
public class HazardAwareNavigator extends MinecoloniesAdvancedPathNavigate
{
    public HazardAwareNavigator(@NotNull final Mob entity, final Level world)
    {
        super(entity, world);
    }

    @Nullable
    @Override
    protected PathResult<PathJobMoveToLocation> walkTo(final BlockPos desiredPos, final double speedFactor, final boolean safeDestination)
    {
        @NotNull final BlockPos start = PathfindingUtils.prepareStart(ourEntity);
        final HazardPathJobMoveToLocation job = new HazardPathJobMoveToLocation(
            CompatibilityUtils.getWorldFromEntity(ourEntity),
            start,
            desiredPos,
            (int) ourEntity.getAttribute(Attributes.FOLLOW_RANGE).getValue(),
            ourEntity,
            HazardContext.capture(ourEntity));
        return setPathJob(job, desiredPos, speedFactor, safeDestination);
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void setStuckHandler(final IStuckHandler stuckHandler)
    {
        IStuckHandler delegate = stuckHandler;
        if (ColonyMindsConfig.loaded() && !ColonyMindsConfig.ALLOW_TELEPORT.get())
        {
            // Same as MineColonies' citizen handler but without the last-resort teleport.
            delegate = PathingStuckHandler.createStuckHandler();
        }
        super.setStuckHandler(new EscalatingStuckHandler(delegate, ourEntity));
    }
}
