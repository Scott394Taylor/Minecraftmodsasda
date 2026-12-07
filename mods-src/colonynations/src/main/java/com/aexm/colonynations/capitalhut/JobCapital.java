package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.capital.CapitalHuts;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.core.colony.jobs.AbstractJob;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * The six capital hut jobs (steward, herald, treasurer, factor, artisan, host; design 6.1) share this class: MineColonies
 * sets each job's registry entry when it makes the job ({@code JobEntry#produceJob}, MineColonies 1.1.1420
 * {@code api/colony/jobs/registry/JobEntry.java:115}), so the entry tells which job it is. Workers wear a stock
 * MineColonies model (no new textures; {@link CapitalHuts#model}).
 */
public class JobCapital extends AbstractJob<EntityAICapital, JobCapital>
{
    public JobCapital(final ICitizenData citizen)
    {
        super(citizen);
    }

    /** The capital hut this job belongs to, or null before the registry entry is set. */
    public String hut()
    {
        return getJobRegistryEntry() == null ? null : CapitalHuts.hutOfJob(getJobRegistryEntry().getKey().getPath());
    }

    @NotNull
    @Override
    public EntityAICapital generateAI()
    {
        return new EntityAICapital(this);
    }

    @NotNull
    @Override
    public ResourceLocation getModel()
    {
        final String hut = hut();
        return hut == null ? super.getModel() : ResourceLocation.fromNamespaceAndPath("minecolonies", CapitalHuts.model(hut));
    }
}
