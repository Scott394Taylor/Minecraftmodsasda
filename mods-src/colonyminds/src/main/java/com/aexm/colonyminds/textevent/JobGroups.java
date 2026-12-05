package com.aexm.colonyminds.textevent;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * Maps a citizen to its job group using the datapack job-group files. Children are always "child";
 * unemployed adults and unknown jobs are "general".
 */
public final class JobGroups
{
    public static final String CHILD = "child";
    public static final String GENERAL = "general";

    private JobGroups()
    {
    }

    public static String groupOf(final ICitizenData citizen)
    {
        if (citizen.isChild())
        {
            return CHILD;
        }
        if (citizen.getJob() == null)
        {
            return GENERAL;
        }
        final String job = citizen.getJob().getJobRegistryEntry().getKey().toString();
        for (final Map.Entry<ResourceLocation, JobGroup> e : TextDataLoader.JOB_GROUPS.entries().entrySet())
        {
            if (e.getValue().jobs().contains(job))
            {
                return e.getKey().getPath();
            }
        }
        return GENERAL;
    }
}
