package com.aexm.colonyfreight.courier;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.requestsystem.StandardFactoryController;
import com.minecolonies.api.colony.requestsystem.data.IRequestSystemDeliveryManJobDataStore;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.constant.NbtTagConstants;
import com.minecolonies.api.util.constant.TypeConstants;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Finds a MineColonies courier's own task queue without reflection (docs/00 section 10, rank 6b).
 * <p>
 * The queue lives in a request-system data store (API type {@link IRequestSystemDeliveryManJobDataStore}).
 * The job keeps the store's token in a private field, but writes it into its public {@code serializeNBT} output
 * under {@link NbtTagConstants#TAG_RS_DMANJOB_DATASTORE}. We read the token from there once per job object and
 * look the store up through the request manager's public data store manager, the same call the job itself makes.
 * Moving a token between the Warehouse queue and this queue is exactly what MineColonies' own
 * {@code JobDeliveryman#getCurrentTask} does, so the courier AI sees nothing unusual.
 */
public final class CourierQueues
{
    private record Cached(JobDeliveryman job, IToken<?> token)
    {
    }

    private static final Map<String, Cached> CACHE = new HashMap<>();

    private CourierQueues()
    {
    }

    public static void clear()
    {
        CACHE.clear();
    }

    @Nullable
    public static IRequestSystemDeliveryManJobDataStore store(final IColony colony, final int citizenId, final JobDeliveryman job)
    {
        final String key = colony.getDimension().location() + "|" + colony.getID() + "|" + citizenId;
        Cached cached = CACHE.get(key);
        if (cached == null || cached.job() != job)
        {
            final HolderLookup.Provider provider = colony.getWorld().registryAccess();
            final CompoundTag tag = job.serializeNBT(provider);
            if (!tag.contains(NbtTagConstants.TAG_RS_DMANJOB_DATASTORE))
            {
                return null;
            }
            final IToken<?> token = StandardFactoryController.getInstance().deserializeTag(provider, tag.getCompound(NbtTagConstants.TAG_RS_DMANJOB_DATASTORE));
            if (token == null)
            {
                return null;
            }
            cached = new Cached(job, token);
            CACHE.put(key, cached);
        }
        return colony.getRequestManager().getDataStoreManager().get(cached.token(), TypeConstants.REQUEST_SYSTEM_DELIVERY_MAN_JOB_DATA_STORE);
    }
}
