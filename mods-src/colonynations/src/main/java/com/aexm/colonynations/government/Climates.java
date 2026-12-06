package com.aexm.colonynations.government;

import com.aexm.colonynations.data.ClimateDef;
import com.aexm.colonynations.data.Content;

import java.util.Set;

/**
 * Climate of a place from its biome tags (spec 01 section 1.1; docs/government/design.md "Climate"). The climates
 * are walked in priority order (lowest first, {@link Content#climates} is sorted); the first one that has one of the
 * biome's tags wins. A climate without tags is the fallback (Temperate in the shipped data).
 */
public final class Climates
{
    public static final String FALLBACK = "temperate";

    private Climates()
    {
    }

    public static String classify(final Content content, final Set<String> biomeTags)
    {
        String fallback = null;
        for (final ClimateDef c : content.climates.values())
        {
            if (c.tags.isEmpty())
            {
                if (fallback == null)
                {
                    fallback = c.id;
                }
                continue;
            }
            if (biomeTags != null)
            {
                for (final String tag : c.tags)
                {
                    if (biomeTags.contains(tag))
                    {
                        return c.id;
                    }
                }
            }
        }
        return fallback == null ? FALLBACK : fallback;
    }
}
