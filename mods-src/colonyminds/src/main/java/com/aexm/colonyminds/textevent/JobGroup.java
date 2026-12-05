package com.aexm.colonyminds.textevent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

/**
 * Job group file: {@code data/<ns>/colonyminds/job_groups/<group>.json}, listing MineColonies job registry ids.
 * The file name is the group name used by {@code {job_group}} in pool ids and by {@code job_group} conditions.
 */
public record JobGroup(int format, List<String> jobs)
{
    public static final Codec<JobGroup> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.INT.fieldOf("format").forGetter(JobGroup::format),
        Codec.STRING.listOf().fieldOf("jobs").forGetter(JobGroup::jobs)
    ).apply(i, JobGroup::new));
}
