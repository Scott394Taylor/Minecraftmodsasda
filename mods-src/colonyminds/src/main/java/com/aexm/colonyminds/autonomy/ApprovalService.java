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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import com.aexm.colonyminds.core.GameDays;
import org.jetbrains.annotations.Nullable;

/**
 * The player-authority gate (docs B4). Every action that changes the colony goes through here and is checked
 * against MineColonies' permissions on the server.
 */
public final class ApprovalService
{
    public static final String ADVICE_KEY = "colonyminds.advice.upgrade";
    private static final int BUDGET_DAYS = 7;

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

    /**
     * AUTONOMOUS: only allowed building types, under the level cap and the 7-day budget (days per {@link GameDays}).
     * The requester handed to MineColonies is {@link #requester(IColony)}: nothing waits for a second human.
     */
    public static void tryAutonomous(final ICitizenData citizen, final PendingRequest request, final ColonyData data)
    {
        final IColony colony = citizen.getColony();
        final IBuilding building = colony.getServerBuildingManager().getBuilding(BlockPos.of(request.target()));
        final long today = ColonyMindsState.today();
        data.autoUpgradeDays.removeIf(d -> !GameDays.withinLastDays(d, today, BUDGET_DAYS));
        final ServerPlayer requester = requester(colony);
        final boolean allowed = building != null
            && data.settings.autoBuildingTypes().contains(building.getBuildingType().getRegistryName().toString())
            && building.getBuildingLevel() + 1 <= data.settings.maxAutoLevel()
            && data.autoUpgradeDays.size() < data.settings.maxAutoUpgradesPer7Days()
            && requester != null;
        if (!allowed)
        {
            data.pending.add(request); // falls back to the approval list
            return;
        }
        if (execute(requester, colony, request))
        {
            data.autoUpgradeDays.add(today);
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

    /**
     * The player MineColonies' {@code IBuilding#requestUpgrade(Player, BlockPos)} needs (it only sends that player
     * research warnings). Single-player audit SP-2 / CR-CM-1: this is not a presence gate. In order:
     * <ol>
     *     <li>the colony owner, when in the world;</li>
     *     <li>any player in the world with MANAGE_HUTS in this colony;</li>
     *     <li>the single-player host, for colonies held through a stand-in owner (e.g. a faction FakePlayer);</li>
     *     <li>null only on a dedicated server with nobody who qualifies; the request then waits in the approval list.</li>
     * </ol>
     */
    @Nullable
    static ServerPlayer requester(final IColony colony)
    {
        final MinecraftServer server = ColonyMindsState.server();
        if (server == null)
        {
            return null;
        }
        final ServerPlayer owner = colony.getPermissions().getOwner() == null ? null
            : server.getPlayerList().getPlayer(colony.getPermissions().getOwner());
        if (owner != null)
        {
            return owner;
        }
        for (final ServerPlayer p : server.getPlayerList().getPlayers())
        {
            if (colony.getPermissions().hasPermission(p, Action.MANAGE_HUTS))
            {
                return p;
            }
        }
        for (final ServerPlayer p : server.getPlayerList().getPlayers())
        {
            if (server.isSingleplayerOwner(p.getGameProfile()))
            {
                return p;
            }
        }
        return null;
    }
}
