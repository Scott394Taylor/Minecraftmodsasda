package com.aexm.colonyrelations.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/**
 * {@code data/<ns>/job_groups/<group>.json}: {@code {"jobs": ["minecolonies:builder", ...]}}. The file name is the
 * group id used by dialogue filters. Jobs in no group (other mods' jobs, unemployed) are in group "general".
 */
public record JobGroup(List<String> jobs)
{
    public static final String GENERAL = "general";

    public static final Codec<JobGroup> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.listOf().fieldOf("jobs").forGetter(JobGroup::jobs)
    ).apply(i, JobGroup::new));

    /** Group id ("builders", "guards", ...) for a job registry id, or {@link #GENERAL}. */
    public static String groupOf(final ResourceLocation job)
    {
        if (job == null)
        {
            return GENERAL;
        }
        final String id = job.toString();
        for (final Map.Entry<ResourceLocation, JobGroup> e : DataLoader.JOB_GROUPS.entries().entrySet())
        {
            if (e.getValue().jobs().contains(id))
            {
                return e.getKey().getPath();
            }
        }
        return GENERAL;
    }
}
