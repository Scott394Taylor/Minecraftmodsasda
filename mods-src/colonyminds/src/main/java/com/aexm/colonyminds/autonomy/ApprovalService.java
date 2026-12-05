package com.aexm.colonyminds.autonomy;

import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.data.PendingRequest;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.colony.interactionhandling.InteractionValidatorRegistry;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.core.colony.interactionhandling.StandardInteraction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * The player-authority gate (docs B4). Every action that changes the colony goes through here and is checked
 * against MineColonies' permissions on the server.
 */
public final class ApprovalService
{
    public static final String ADVICE_KEY = "colonyminds.advice.upgrade";
    private static final long SEVEN_DAYS = 7 * 24000L;

    private ApprovalService()
    {
    }

    public static void registerValidators()
    {
        InteractionValidatorRegistry.registerStandardPredicate(Component.translatable(ADVICE_KEY),
            citizen -> citizen.getWorkBuilding() != null && citizen.getWorkBuilding().getBuildingLevel() < citizen.getWorkBuilding().getMaxBuildingLevel());
    }

    /** ADVISORY: a chat line only. */
    public static void advise(final ICitizenData citizen, final PendingRequest request)
    {
        citizen.triggerInteraction(new StandardInteraction(
            Component.translatable(ADVICE_KEY + ".text", citizen.getName(), request.reasonArgs().isEmpty() ? "" : request.reasonArgs().get(0)),
            Component.translatable(ADVICE_KEY), ChatPriority.CHITCHAT));
    }

    /** A player pressed Approve or Deny. Re-checks MANAGE_HUTS on the server. */
    public static boolean decide(final ServerPlayer player, final IColony colony, final int requestId, final boolean approve)
    {
        if (!colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS))
        {
            return false;
        }
        final ColonyData data = ColonyMindsState.colonyData(colony);
        if (data == null)
        {
            return false;
        }
        PendingRequest found = null;
        for (final PendingRequest p : data.pending)
        {
            if (p.id() == requestId)
            {
                found = p;
                break;
            }
        }
        if (found == null)
        {
            return false;
        }
        data.pending.remove(found);
        ColonyMindsState.markDirty();
        return !approve || execute(player, colony, found);
    }

    /** AUTONOMOUS: only allowed types, under the level cap and 7-day budget, with an online manager as the requester. */
    public static void tryAutonomous(final ICitizenData citizen, final PendingRequest request, final ColonyData data)
    {
        final IColony colony = citizen.getColony();
        final IBuilding building = colony.getServerBuildingManager().getBuilding(BlockPos.of(request.target()));
        final long now = colony.getWorld().getGameTime();
        data.autoUpgradeTimes.removeIf(t -> now - t > SEVEN_DAYS);
        final ServerPlayer manager = onlineManager(colony);
        final boolean allowed = building != null
            && data.settings.autoBuildingTypes().contains(building.getBuildingType().getRegistryName().toString())
            && building.getBuildingLevel() + 1 <= data.settings.maxAutoLevel()
            && data.autoUpgradeTimes.size() < data.settings.maxAutoUpgradesPer7Days()
            && manager != null;
        if (!allowed)
        {
            data.pending.add(request); // falls back to the approval list
            return;
        }
        if (execute(manager, colony, request))
        {
            data.autoUpgradeTimes.add(now);
        }
    }

    private static boolean execute(final ServerPlayer player, final IColony colony, final PendingRequest request)
    {
        final IBuilding building = colony.getServerBuildingManager().getBuilding(BlockPos.of(request.target()));
        if (building == null)
        {
            return false;
        }
        return switch (request.kind())
        {
            case "upgrade_work", "upgrade_home" -> {
                // BlockPos.ZERO = any builder (AbstractBuilding#requestWorkOrder). The player only receives research warnings.
                building.requestUpgrade(player, BlockPos.ZERO);
                yield true;
            }
            default -> false; // job_change / volunteer: IAssignsCitizen#assignCitizen, not in the skeleton yet
        };
    }

    @Nullable
    private static ServerPlayer onlineManager(final IColony colony)
    {
        if (ColonyMindsState.server() == null)
        {
            return null;
        }
        for (final ServerPlayer p : ColonyMindsState.server().getPlayerList().getPlayers())
        {
            if (colony.getPermissions().hasPermission(p, Action.MANAGE_HUTS))
            {
                return p;
            }
        }
        return null;
    }
}
