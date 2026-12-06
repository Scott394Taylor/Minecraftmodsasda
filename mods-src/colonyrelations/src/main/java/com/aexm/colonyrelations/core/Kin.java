package com.aexm.colonyrelations.core;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.util.Tuple;

/**
 * Family as MineColonies records it: parent, child or sibling, in either direction.
 * <p>
 * Not {@code ICitizenData#isRelatedTo}: in 1.1.1420 that also returns true for the citizen's partner
 * ({@code CitizenData#isRelatedTo}, line 806: {@code partner == data.getId()}). MineColonies sets partners for the
 * parents of every child (ReproductionManager) and this mod sets them for spouses (preferMarriedParents), so with
 * isRelatedTo a married couple counted as family, RomanceGate refused them, and the next read of their records wiped
 * the marriage (found in Phase 4; docs/phase-4-report.md, F1).
 */
public final class Kin
{
    private Kin()
    {
    }

    public static boolean related(final ICitizenData a, final ICitizenData b)
    {
        return a.getId() != b.getId() && (oneWay(a, b) || oneWay(b, a));
    }

    private static boolean oneWay(final ICitizenData a, final ICitizenData b)
    {
        if (a.getSiblings().contains(b.getId()) || a.getChildren().contains(b.getId()))
        {
            return true;
        }
        final Tuple<String, String> parents = a.getParents();
        final String name = b.getName();
        return parents != null && name != null && !name.isEmpty() && (name.equals(parents.getA()) || name.equals(parents.getB()));
    }
}
