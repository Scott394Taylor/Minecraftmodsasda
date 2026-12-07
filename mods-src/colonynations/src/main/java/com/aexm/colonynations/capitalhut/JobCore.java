package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.capital.CoreHuts;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.core.colony.jobs.AbstractJob;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * The core buildings' jobs (design 7.3; the Great Temple's clergy belong to the Religion module) share this class, as the
 * capital huts' jobs share {@link JobCapital}: the registry entry MineColonies sets on the job
 * ({@code JobEntry#produceJob}, MineColonies 1.1.1420 {@code api/colony/jobs/registry/JobEntry.java:115}) tells which
 * one it is. Workers wear a stock MineColonies model ({@link CoreHuts#model}).
 */
public class JobCore extends AbstractJob<EntityAICore, JobCore>
{
    public JobCore(final ICitizenData citizen)
    {
        super(citizen);
    }

    /** {type, job} of this job, or null before the registry entry is set. */
    public String[] coreJob()
    {
        return getJobRegistryEntry() == null ? null : CoreHuts.ofJob(getJobRegistryEntry().getKey().getPath());
    }

    @NotNull
    @Override
    public EntityAICore generateAI()
    {
        return new EntityAICore(this);
    }

    @NotNull
    @Override
    public ResourceLocation getModel()
    {
        final String[] tj = coreJob();
        return tj == null ? super.getModel() : ResourceLocation.fromNamespaceAndPath("minecolonies", CoreHuts.model(tj[1]));
    }
}
