package com.aexm.colonytrade.supply;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Supply routes and caravans on the road, saved with the world (data/colonytrade_supply.dat in the overworld).
 * Cargo is saved here while travelling, so nothing is lost if the game closes mid-journey.
 */
public final class SupplyData extends SavedData
{
    private static final String NAME = "colonytrade_supply";

    public final List<SupplyRoute> routes   = new ArrayList<>();
    public final List<Caravan>     caravans = new ArrayList<>();

    public static SupplyData get(final MinecraftServer server)
    {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(SupplyData::new, SupplyData::load, null), NAME);
    }

    public SupplyRoute find(final ColonyKey supplier, final ColonyKey receiver)
    {
        for (final SupplyRoute r : routes)
        {
            if (r.supplier.equals(supplier) && r.receiver.equals(receiver))
            {
                return r;
            }
        }
        return null;
    }

    public boolean hasCaravanOn(final SupplyRoute route)
    {
        for (final Caravan c : caravans)
        {
            if (c.supplier.equals(route.supplier) && c.receiver.equals(route.receiver))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        final ListTag routeList = new ListTag();
        for (final SupplyRoute r : routes)
        {
            routeList.add(r.save());
        }
        tag.put("routes", routeList);

        final ListTag caravanList = new ListTag();
        for (final Caravan c : caravans)
        {
            caravanList.add(c.save(registries));
        }
        tag.put("caravans", caravanList);
        return tag;
    }

    private static SupplyData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final SupplyData data = new SupplyData();
        final ListTag routeList = tag.getList("routes", Tag.TAG_COMPOUND);
        for (int i = 0; i < routeList.size(); i++)
        {
            data.routes.add(SupplyRoute.load(routeList.getCompound(i)));
        }
        final ListTag caravanList = tag.getList("caravans", Tag.TAG_COMPOUND);
        for (int i = 0; i < caravanList.size(); i++)
        {
            data.caravans.add(Caravan.load(caravanList.getCompound(i), registries));
        }
        return data;
    }
}
