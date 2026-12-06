package com.aexm.colonynations.nation;

import com.aexm.colonynations.data.NameList;

import java.util.SplittableRandom;

/** Name generation from a culture's name list. Names are proper nouns; the nation "form" is a translation key. */
public final class Names
{
    private Names()
    {
    }

    public static String settlement(final NameList list, final SplittableRandom rng)
    {
        if (list == null || list.settlementPrefixes.isEmpty())
        {
            return "Settlement";
        }
        final String prefix = list.settlementPrefixes.get(rng.nextInt(list.settlementPrefixes.size()));
        final String suffix = list.settlementSuffixes.isEmpty() ? "" : list.settlementSuffixes.get(rng.nextInt(list.settlementSuffixes.size()));
        return prefix + suffix;
    }

    public static String leader(final NameList list, final SplittableRandom rng)
    {
        if (list == null || list.leaderFirst.isEmpty())
        {
            return "Elder";
        }
        final String first = list.leaderFirst.get(rng.nextInt(list.leaderFirst.size()));
        final String last = list.leaderLast.isEmpty() ? "" : " " + list.leaderLast.get(rng.nextInt(list.leaderLast.size()));
        return first + last;
    }

    /** Translation key of the nation's name form, e.g. colonynations.nationform.kingdom ("Kingdom of %s"). */
    public static String form(final NameList list, final SplittableRandom rng)
    {
        if (list == null || list.nationForms.isEmpty())
        {
            return "colonynations.nationform.realm";
        }
        return list.nationForms.get(rng.nextInt(list.nationForms.size()));
    }
}
