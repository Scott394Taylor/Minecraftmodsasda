package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.ColonyFreight;
import com.google.common.reflect.TypeToken;
import com.minecolonies.api.colony.requestsystem.StandardFactoryController;
import com.minecolonies.api.colony.requestsystem.factory.IFactoryController;
import com.minecolonies.api.colony.requestsystem.location.ILocation;
import com.minecolonies.api.colony.requestsystem.resolver.IRequestResolverFactory;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.constant.TypeConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.NotNull;

/**
 * Saves and loads {@link DepotRequestResolver} inside MineColonies' request system (same shape as MineColonies'
 * WarehouseRequestResolverFactory). Registered once in common setup on both sides.
 * <p>
 * The serialization id must be unique among every factory in the game. MineColonies 1.1.1420 uses 1..60; this id
 * is far above that. If another mod already took it, registration throws, Colony Freight logs it, and Depots then
 * create no resolver (they still restock, but huts are served by the Warehouse as before).
 */
public class DepotRequestResolverFactory implements IRequestResolverFactory<DepotRequestResolver>
{
    public static final short SERIALIZATION_ID = 31_401;

    private static final String NBT_TOKEN = "Token";
    private static final String NBT_LOCATION = "Location";

    private static volatile boolean registered;

    /** True once the factory is registered; Depots only create resolvers then. */
    public static boolean registered()
    {
        return registered;
    }

    public static void register()
    {
        if (registered)
        {
            return;
        }
        try
        {
            StandardFactoryController.getInstance().registerNewFactory(new DepotRequestResolverFactory());
            registered = true;
        }
        catch (final IllegalArgumentException e)
        {
            ColonyFreight.LOGGER.error("Colony Freight: could not register the Depot request resolver (serialization id {} taken?). "
                + "Depots will restock but not serve huts.", SERIALIZATION_ID, e);
        }
    }

    @NotNull
    @Override
    public TypeToken<? extends DepotRequestResolver> getFactoryOutputType()
    {
        return TypeToken.of(DepotRequestResolver.class);
    }

    @NotNull
    @Override
    public TypeToken<? extends ILocation> getFactoryInputType()
    {
        return TypeConstants.ILOCATION;
    }

    @NotNull
    @Override
    public DepotRequestResolver getNewInstance(@NotNull final IFactoryController factoryController, @NotNull final ILocation location,
                                               @NotNull final Object... context)
    {
        return new DepotRequestResolver(location, factoryController.getNewInstance(TypeConstants.ITOKEN));
    }

    @NotNull
    @Override
    public CompoundTag serialize(@NotNull final HolderLookup.Provider provider, @NotNull final IFactoryController controller,
                                 @NotNull final DepotRequestResolver resolver)
    {
        final CompoundTag compound = new CompoundTag();
        compound.put(NBT_TOKEN, controller.serializeTag(provider, resolver.getId()));
        compound.put(NBT_LOCATION, controller.serializeTag(provider, resolver.getLocation()));
        return compound;
    }

    @NotNull
    @Override
    public DepotRequestResolver deserialize(@NotNull final HolderLookup.Provider provider, @NotNull final IFactoryController controller,
                                            @NotNull final CompoundTag nbt)
    {
        final IToken<?> token = controller.deserializeTag(provider, nbt.getCompound(NBT_TOKEN));
        final ILocation location = controller.deserializeTag(provider, nbt.getCompound(NBT_LOCATION));
        return new DepotRequestResolver(location, token);
    }

    @Override
    public void serialize(final IFactoryController controller, final DepotRequestResolver input, final RegistryFriendlyByteBuf buffer)
    {
        controller.serialize(buffer, input.getId());
        controller.serialize(buffer, input.getLocation());
    }

    @Override
    public DepotRequestResolver deserialize(final IFactoryController controller, final RegistryFriendlyByteBuf buffer) throws Throwable
    {
        final IToken<?> token = controller.deserialize(buffer);
        final ILocation location = controller.deserialize(buffer);
        return new DepotRequestResolver(location, token);
    }

    @Override
    public short getSerializationId()
    {
        return SERIALIZATION_ID;
    }
}
