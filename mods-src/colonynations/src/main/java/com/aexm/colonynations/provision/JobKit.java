package com.aexm.colonynations.provision;

import java.util.List;
import java.util.Map;

/**
 * The vanilla tools a worker in an AI town always carries (Scott, 2026-12-06: "Foresters should always have a axe that
 * can chop a tree in their inventory, Miners should always have a Pickaxe, and so on"). Pure Java, unit tested.
 * <p>
 * Keys are MineColonies job ids (paths of {@code ModJobs}, MineColonies 1.1.1420), values MineColonies equipment type
 * ids ({@code ModEquipmentTypes}: note the fishing rod is {@code "rod"} and flint and steel {@code "flintandsteel"}).
 * Each list is the tool the job's AI checks for before it can work at all ({@code checkForToolOrWeapon} in the
 * worker AI); tools a job only needs now and then (a builder's hoe, a planter's shears) come through the request pass
 * of {@code Provisioner} instead.
 */
public final class JobKit
{
    private static final Map<String, List<String>> KITS = Map.ofEntries(
        Map.entry("lumberjack", List.of("axe")),
        Map.entry("miner", List.of("pickaxe", "shovel")),
        Map.entry("quarrier", List.of("pickaxe", "shovel")),
        Map.entry("builder", List.of("pickaxe", "shovel", "axe")),
        Map.entry("farmer", List.of("hoe")),
        Map.entry("fisherman", List.of("rod")),
        Map.entry("knight", List.of("sword")),
        Map.entry("ranger", List.of("bow")),
        Map.entry("marksman", List.of("crossbow")),
        Map.entry("shepherd", List.of("shears", "axe")),
        Map.entry("cowboy", List.of("axe")),
        Map.entry("swineherder", List.of("axe")),
        Map.entry("chickenherder", List.of("axe")),
        Map.entry("rabbitherder", List.of("axe")),
        Map.entry("beekeeper", List.of("shears")),
        Map.entry("florist", List.of("shears")),
        Map.entry("alchemist", List.of("shears")),
        Map.entry("undertaker", List.of("shovel")),
        Map.entry("netherworker", List.of("pickaxe", "shovel", "axe", "sword", "flintandsteel")));

    private JobKit()
    {
    }

    /** Equipment type ids the job always carries; empty for jobs that need no tool (cook, courier, ...). */
    public static List<String> forJob(final String jobId)
    {
        return jobId == null ? List.of() : KITS.getOrDefault(jobId, List.of());
    }

    /** Every job that has a kit (for docs and tests). */
    public static Map<String, List<String>> all()
    {
        return KITS;
    }
}
