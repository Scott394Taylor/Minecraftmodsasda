package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DepotService;
import com.aexm.colonyfreight.core.DistrictService;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.google.common.reflect.TypeToken;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.colony.requestsystem.location.ILocation;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.IConcreteDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.INonExhaustiveDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.AbstractDeliverymanRequestable;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Delivery;
import com.minecolonies.api.colony.requestsystem.resolver.IRequestResolver;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.constant.RSConstants;
import com.minecolonies.api.util.constant.TypeConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Serves item requests of huts in the Depot's district from the Depot's racks (docs/02 section 3).
 * <p>
 * It works like MineColonies' Warehouse resolver ({@code AbstractWarehouseRequestResolver}, 1.1.1420): when the
 * Depot holds the whole requested count, the request is resolved at once and, on completion, one Delivery per
 * rack stack is created from the Depot rack to the requester, which MineColonies' couriers carry. Its priority is
 * one above the Warehouse's, so MineColonies' RequestHandler tries it first; when it cannot serve (other district,
 * not enough stock, Depot not built or not the district's active Depot) the Warehouse resolver takes the request as
 * before. It never serves Warehouses or other Depots (so Depots do not pass stock around), concrete or
 * non-exhaustive deliverables (left to the Warehouse's own special resolvers), and never asks for anything itself.
 */
public class DepotRequestResolver implements IRequestResolver<IDeliverable>
{
    /** One above CONST_WAREHOUSE_RESOLVER_PRIORITY (150), below building resolvers (200). */
    public static final int PRIORITY = RSConstants.CONST_WAREHOUSE_RESOLVER_PRIORITY + 1;

    @NotNull
    private final ILocation location;
    @NotNull
    private final IToken<?> token;

    public DepotRequestResolver(@NotNull final ILocation location, @NotNull final IToken<?> token)
    {
        this.location = location;
        this.token = token;
    }

    @Override
    public IToken<?> getId()
    {
        return token;
    }

    @NotNull
    @Override
    public ILocation getLocation()
    {
        return location;
    }

    @Override
    public TypeToken<? extends IDeliverable> getRequestType()
    {
        return TypeConstants.DELIVERABLE;
    }

    @Nullable
    private BuildingDepot depot(final IColony colony)
    {
        final IBuilding b = colony.getServerBuildingManager().getBuilding(location.getInDimensionLocation());
        return b instanceof BuildingDepot d ? d : null;
    }

    @Override
    public boolean canResolveRequest(@NotNull final IRequestManager manager, final IRequest<? extends IDeliverable> request)
    {
        final IColony colony = manager.getColony();
        if (colony.getWorld() == null || colony.getWorld().isClientSide || !FreightConfig.loaded() || !FreightConfig.DEPOTS_SERVE.get())
        {
            return false;
        }
        final IDeliverable wanted = request.getRequest();
        if (wanted instanceof IConcreteDeliverable || wanted instanceof INonExhaustiveDeliverable)
        {
            return false;
        }
        final ILocation from = request.getRequester().getLocation();
        if (from.equals(location) || !from.getDimension().equals(location.getDimension()))
        {
            return false;
        }
        final BuildingDepot depot = depot(colony);
        final ColonyFreightData data = FreightState.data(colony);
        if (depot == null || data == null || depot.getBuildingLevel() < 1)
        {
            return false;
        }
        final BlockPos requesterPos = from.getInDimensionLocation();
        final IBuilding requester = colony.getServerBuildingManager().getBuilding(requesterPos);
        if (requester instanceof BuildingDepot || requester instanceof IWareHouse)
        {
            return false;
        }
        final String district = DistrictService.districtOf(data, depot.getID());
        if (district == null || !district.equals(DistrictService.districtOf(data, requesterPos)) || !DepotService.isActive(colony, data, depot))
        {
            return false;
        }
        return DepotService.count(colony, depot.getContainers(), wanted::matches) >= wanted.getCount();
    }

    @Nullable
    @Override
    public List<IToken<?>> attemptResolveRequest(@NotNull final IRequestManager manager, @NotNull final IRequest<? extends IDeliverable> request)
    {
        // canResolveRequest checked the full count is here: resolved now, deliveries follow on completion.
        return new ArrayList<>();
    }

    @Override
    public void resolveRequest(@NotNull final IRequestManager manager, @NotNull final IRequest<? extends IDeliverable> request)
    {
        manager.updateRequestState(request.getId(), RequestState.RESOLVED);
    }

    @Nullable
    @Override
    public List<IRequest<?>> getFollowupRequestForCompletion(@NotNull final IRequestManager manager,
                                                             @NotNull final IRequest<? extends IDeliverable> completed)
    {
        final IColony colony = manager.getColony();
        if (colony.getWorld() == null || colony.getWorld().isClientSide)
        {
            return null;
        }
        final BuildingDepot depot = depot(colony);
        if (depot == null)
        {
            return null;
        }
        final List<IRequest<?>> deliveries = new ArrayList<>();
        int remaining = completed.getRequest().getCount();
        for (final DepotService.Found f : DepotService.find(colony, depot.getContainers(), completed.getRequest()::matches))
        {
            final int count = Math.min(remaining, f.stack().getCount());
            final ItemStack stack = f.stack().copy();
            stack.setCount(count);
            completed.addDelivery(stack);
            final ILocation start = manager.getFactoryController().getNewInstance(TypeConstants.ILOCATION, f.container(), colony.getDimension());
            final Delivery delivery = new Delivery(start, completed.getRequester().getLocation(), stack,
                AbstractDeliverymanRequestable.getDefaultDeliveryPriority(true));
            final IToken<?> t = manager.createRequest(this, delivery);
            deliveries.add(manager.getRequestForToken(t));
            remaining -= count;
            if (remaining <= 0)
            {
                break;
            }
        }
        return deliveries.isEmpty() ? null : deliveries;
    }

    @Override
    public void onAssignedRequestBeingCancelled(@NotNull final IRequestManager manager, @NotNull final IRequest<? extends IDeliverable> request)
    {
    }

    @Override
    public void onAssignedRequestCancelled(@NotNull final IRequestManager manager, @NotNull final IRequest<? extends IDeliverable> request)
    {
    }

    @Override
    public void onRequestedRequestComplete(@NotNull final IRequestManager manager, @NotNull final IRequest<?> request)
    {
    }

    @Override
    public void onRequestedRequestCancelled(@NotNull final IRequestManager manager, @NotNull final IRequest<?> request)
    {
    }

    @NotNull
    @Override
    public MutableComponent getRequesterDisplayName(@NotNull final IRequestManager manager, @NotNull final IRequest<?> request)
    {
        return Component.translatable("com.colonyfreight.building.depot");
    }

    @Override
    public int getPriority()
    {
        return PRIORITY;
    }

    @Override
    public boolean isValid()
    {
        return true;
    }
}
