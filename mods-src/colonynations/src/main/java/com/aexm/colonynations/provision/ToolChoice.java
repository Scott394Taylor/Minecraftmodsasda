package com.aexm.colonynations.provision;

/**
 * Which tool tier an AI town worker is handed. Pure Java, unit tested.
 * <p>
 * Tool levels are MineColonies' ({@code ModEquipmentTypes#vanillaToolLevel}): 0 wood (and gold), 1 stone, 2 iron,
 * 3 diamond, 4 netherite; a bow, fishing rod, shears, shield or flint and steel is level 1. A worker only uses a tool
 * whose level is between the minimum its task needs and its hut's maximum ({@code IBuilding#getMaxEquipmentLevel}:
 * hut level 1 = stone, 2 = iron, 3 = diamond, 4 = netherite, 5 = any).
 * <pre>
 *   ceiling = min(max, max(min, cap))     cap = providedToolMaxLevel, but never below what the task needs
 *   pick    = the candidate with the highest level in [min, ceiling]
 *             else the one with the lowest level in [min, max] (a tool that only exists above the cap, like shears
 *             with the cap at wood, is still handed out: the worker cannot work without it)
 *             else -1
 * </pre>
 * So by default (cap 2) a worker in a level-3 hut gets an iron tool, not a diamond one; a miner who meets a block that
 * needs a diamond pickaxe (min 3) still gets one, because otherwise it could not work.
 */
public final class ToolChoice
{
    private ToolChoice()
    {
    }

    public static int ceiling(final int min, final int max, final int cap)
    {
        return Math.min(max, Math.max(min, cap));
    }

    /** Index into {@code levels} of the tool to hand out, or -1. Ties go to the earlier candidate. */
    public static int pick(final int[] levels, final int min, final int max, final int cap)
    {
        final int top = ceiling(min, max, cap);
        int best = -1;
        for (int i = 0; i < levels.length; i++)
        {
            final int l = levels[i];
            if (l >= min && l <= top && (best < 0 || l > levels[best]))
            {
                best = i;
            }
        }
        if (best >= 0)
        {
            return best;
        }
        for (int i = 0; i < levels.length; i++)
        {
            final int l = levels[i];
            if (l >= min && l <= max && (best < 0 || l < levels[best]))
            {
                best = i;
            }
        }
        return best;
    }
}
