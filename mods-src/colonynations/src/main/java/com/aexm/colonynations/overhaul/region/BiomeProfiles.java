package com.aexm.colonynations.overhaul.region;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The biome table of {@code region_gen/} (design 1.1 step 1): for each biome tag group, how habitable it is and what
 * resources it offers (farmland, timber, stone, ore, fish; each 0..1). A parcel's profile is the first entry, by
 * priority (lowest first, then id), that has one of the parcel's biome tags; the entry without tags is the fallback.
 * Values are game balance (design 1.1), not historical claims. Pure.
 */
public final class BiomeProfiles
{
    /** One entry. {@code fish} is what a water parcel of this biome yields (a lake in plains, a river, the sea). */
    public record Profile(String id, int priority, List<String> tags, double habitability, double farmland, double timber, double stone,
                          double ore, double fish)
    {
    }

    private final List<Profile> profiles;
    private final int fallback;

    public BiomeProfiles(final Collection<Profile> entries)
    {
        final List<Profile> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt(Profile::priority).thenComparing(Profile::id));
        if (sorted.size() > 255)
        {
            sorted.subList(255, sorted.size()).clear();
        }
        int fb = -1;
        for (int i = 0; i < sorted.size(); i++)
        {
            if (sorted.get(i).tags() == null || sorted.get(i).tags().isEmpty())
            {
                fb = i;
                break;
            }
        }
        if (fb < 0)
        {
            sorted.add(new Profile("fallback", Integer.MAX_VALUE, List.of(), 0.5, 0.3, 0.3, 0.3, 0.1, 0.3));
            fb = sorted.size() - 1;
        }
        this.profiles = List.copyOf(sorted);
        this.fallback = fb;
    }

    /** Index of the profile for a parcel's biome tags. */
    public int classify(final Set<String> biomeTags)
    {
        if (biomeTags != null && !biomeTags.isEmpty())
        {
            for (int i = 0; i < profiles.size(); i++)
            {
                final List<String> tags = profiles.get(i).tags();
                if (tags == null)
                {
                    continue;
                }
                for (final String t : tags)
                {
                    if (biomeTags.contains(t))
                    {
                        return i;
                    }
                }
            }
        }
        return fallback;
    }

    public Profile get(final int index)
    {
        return index >= 0 && index < profiles.size() ? profiles.get(index) : profiles.get(fallback);
    }

    public int size()
    {
        return profiles.size();
    }

    /** Text that changes when any entry changes (part of the generator signature). */
    public String signature()
    {
        final StringBuilder b = new StringBuilder();
        for (final Profile p : profiles)
        {
            b.append(p.id()).append('|').append(p.priority()).append('|').append(p.tags()).append('|').append(p.habitability()).append('|')
                .append(p.farmland()).append('|').append(p.timber()).append('|').append(p.stone()).append('|').append(p.ore()).append('|')
                .append(p.fish()).append(';');
        }
        return Integer.toHexString(b.toString().hashCode());
    }
}
