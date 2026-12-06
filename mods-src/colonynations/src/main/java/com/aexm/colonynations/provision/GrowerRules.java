package com.aexm.colonynations.provision;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * What an AI town hands a building that grows things, when one of its workers asks for it (Scott, 2026-12-06: "grant
 * the NPC factions the ability to plant any resource they need as long as they have the correct building for growing
 * it"). Pure Java, unit tested; {@code Provisioner} decides the kind of an item.
 * <ul>
 *   <li>Farmer (fields): seeds and other things that are planted (the seed set on its field).</li>
 *   <li>Forester (lumberjack): saplings, so felled trees are replanted.</li>
 *   <li>Planter (plantation): sugar cane, cactus, bamboo, kelp, vines and the rest, plus bone meal, which some
 *       plantation fields need before anything grows.</li>
 *   <li>Florist: compost, which it needs to grow flowers.</li>
 * </ul>
 * Any other building (a cook asking for potatoes, a baker for wheat) gets nothing for free: that food has to be grown.
 */
public final class GrowerRules
{
    public enum Kind
    {
        /** Seeds, saplings, crops, flowers and other things planted in the ground. */
        PLANT,
        BONE_MEAL,
        COMPOST,
        OTHER
    }

    private static final Map<String, Set<Kind>> RULES = Map.of(
        "farmer", EnumSet.of(Kind.PLANT),
        "lumberjack", EnumSet.of(Kind.PLANT),
        "plantation", EnumSet.of(Kind.PLANT, Kind.BONE_MEAL),
        "florist", EnumSet.of(Kind.PLANT, Kind.COMPOST));

    private GrowerRules()
    {
    }

    /** MineColonies building id (path of {@code ModBuildings}) and the kind of the requested item. */
    public static boolean allows(final String building, final Kind kind)
    {
        return building != null && kind != null && RULES.getOrDefault(building, Set.of()).contains(kind);
    }

    public static boolean isGrower(final String building)
    {
        return building != null && RULES.containsKey(building);
    }

    /** Most items handed over for one request (the farmer asks for a stack of 64 seeds). */
    public static int amount(final int requested, final int maxStack)
    {
        return Math.max(1, Math.min(Math.min(requested, 64), Math.max(1, maxStack)));
    }
}
