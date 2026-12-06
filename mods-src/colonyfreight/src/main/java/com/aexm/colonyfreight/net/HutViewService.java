package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.core.FreightText;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Phase 6, server side of the Deliveries tab every hut gets (docs/04 "Hut window additions"): the building's
 * district, the expected wait for a new request of each class (median lead time of the last 7 days in its district,
 * colony-wide when the district has fewer than 5 finished tasks of that class), and its open courier tasks with ETA.
 */
public final class HutViewService
{
    private HutViewService()
    {
    }

    public static void sendView(final ServerPlayer player, final int colonyId, final ResourceLocation dimension, final BlockPos pos)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(colonyId, ResourceKey.create(Registries.DIMENSION, dimension));
        if (colony == null || !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            return;
        }
        final IBuilding building = colony.getServerBuildingManager().getBuilding(pos);
        final ColonyFreightData data = building == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return;
        }
        PacketDistributor.sendToPlayer(player, new HutViewPayload(pos, lines(colony, data, pos.asLong())));
    }

    static List<Component> lines(final IColony colony, final ColonyFreightData data, final long hut)
    {
        final long now = colony.getWorld().getGameTime();
        final List<Component> out = new ArrayList<>();
        final String district = data.districtPlan.assignment().get(hut);
        out.add(district == null
            ? Component.translatable("colonyfreight.hut.no_district")
            : Component.translatable("colonyfreight.hut.district", district));

        final MutableComponent expected = Component.translatable("colonyfreight.hut.expected");
        for (final PriorityClass c : PriorityClass.values())
        {
            final long lead = FreightViews.expectedLead(data, hut, c, now);
            expected.append(Component.translatable("colonyfreight.hut.expected_class", Component.translatable("colonyfreight.class." + c.key()),
                lead < 0 ? "-" : FreightText.duration(lead)));
        }
        out.add(expected);

        final List<TaskBoard.Record> mine = new ArrayList<>();
        for (final TaskBoard.Record r : data.board.records())
        {
            if (r.hutPos == hut)
            {
                mine.add(r);
            }
        }
        mine.sort(Comparator.comparingInt((TaskBoard.Record r) -> -r.effective).thenComparingLong(r -> r.firstSeen));
        if (mine.isEmpty())
        {
            out.add(Component.translatable("colonyfreight.hut.no_tasks"));
        }
        for (final TaskBoard.Record r : mine)
        {
            if (out.size() >= HutViewPayload.MAX_LINES - 1)
            {
                break;
            }
            final long eta = FreightViews.eta(data, r, now);
            final Component who = r.courierId < 0
                ? Component.translatable("colonyfreight.board.queued")
                : FreightText.citizenName(colony, r.courierId);
            out.add(Component.translatable("colonyfreight.hut.task",
                Component.translatable("colonyfreight.class." + r.classification.priorityClass().key()),
                Component.translatable("colonyfreight.kind." + r.kind.name().toLowerCase(Locale.ROOT)),
                r.item.isEmpty() ? "-" : r.count + "x " + r.item,
                FreightText.duration(now - r.firstSeen),
                eta < 0 ? Component.translatable("colonyfreight.gui.eta.unknown") : Component.translatable("colonyfreight.gui.eta", FreightText.duration(eta)),
                who));
        }
        out.add(Component.translatable("colonyfreight.hut.note"));
        return out;
    }
}
