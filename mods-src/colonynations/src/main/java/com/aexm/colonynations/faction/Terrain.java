package com.aexm.colonynations.faction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Terrain profile of a capital region (spec 02 section 3.1; docs/factions/design.md section 13.2). Pure logic: the
 * caller samples biome tags (from the generator's biome source, so no chunk is loaded) at the centre and on two rings
 * of {@link #POINTS} points each, at {@link #NEAR} and {@link #FAR} blocks, and names which tag ids count for which
 * kind of ground.
 * <ul>
 *   <li>coastal: any ring sample is ocean or beach;</li>
 *   <li>island: at least {@link #ISLAND_SHARE} of the far ring is ocean (also coastal);</li>
 *   <li>riverine: the centre or any near-ring sample is a river;</li>
 *   <li>mountain, plains, forest, desert: the centre, or at least {@link #MAJORITY} of all samples, has that ground;</li>
 *   <li>inland: not coastal.</li>
 * </ul>
 */
public final class Terrain
{
    public static final int NEAR = 64;
    public static final int FAR = 192;
    public static final int POINTS = 8;
    public static final double ISLAND_SHARE = 0.75;
    public static final double MAJORITY = 0.35;
    /** Kinds of ground the caller maps to biome tag ids. */
    public static final List<String> GROUND = List.of("ocean", "beach", "river", "mountain", "plains", "forest", "desert");

    private Terrain()
    {
    }

    /** The sample points: centre first, then the near ring, then the far ring (x, z pairs). */
    public static List<int[]> points(final int x, final int z)
    {
        final List<int[]> out = new ArrayList<>();
        out.add(new int[] {x, z});
        for (final int r : new int[] {NEAR, FAR})
        {
            for (int i = 0; i < POINTS; i++)
            {
                final double a = 2 * Math.PI * i / POINTS;
                out.add(new int[] {x + (int) Math.round(r * Math.cos(a)), z + (int) Math.round(r * Math.sin(a))});
            }
        }
        return out;
    }

    /**
     * Terrain ids (in {@link Goals#TERRAIN} order) from samples taken at {@link #points}: {@code samples.get(i)} holds
     * the biome tag ids at point i. {@code ground} maps each kind of {@link #GROUND} to the tag ids that mean it.
     */
    public static List<String> classify(final List<? extends Collection<String>> samples, final Map<String, Set<String>> ground)
    {
        final List<String> out = new ArrayList<>();
        if (samples.isEmpty())
        {
            return out;
        }
        final Collection<String> centre = samples.get(0);
        final List<? extends Collection<String>> near = samples.subList(1, Math.min(samples.size(), 1 + POINTS));
        final List<? extends Collection<String>> far = samples.size() > 1 + POINTS ? samples.subList(1 + POINTS, samples.size()) : List.of();
        final List<? extends Collection<String>> ring = samples.subList(1, samples.size());
        final boolean coastal = count(ring, ground, "ocean") + count(ring, ground, "beach") > 0;
        final boolean island = !far.isEmpty() && count(far, ground, "ocean") >= ISLAND_SHARE * far.size();
        final boolean riverine = is(centre, ground, "river") || count(near, ground, "river") > 0;
        for (final String t : Goals.TERRAIN)
        {
            final boolean has = switch (t)
            {
                case "coastal" -> coastal || island;
                case "island" -> island;
                case "riverine" -> riverine;
                case "inland" -> !coastal && !island;
                default -> is(centre, ground, t) || count(samples, ground, t) >= MAJORITY * samples.size();
            };
            if (has)
            {
                out.add(t);
            }
        }
        return out;
    }

    private static boolean is(final Collection<String> tags, final Map<String, Set<String>> ground, final String kind)
    {
        final Set<String> ids = ground.get(kind);
        if (ids == null)
        {
            return false;
        }
        for (final String tag : tags)
        {
            if (ids.contains(tag))
            {
                return true;
            }
        }
        return false;
    }

    private static int count(final List<? extends Collection<String>> samples, final Map<String, Set<String>> ground, final String kind)
    {
        int n = 0;
        for (final Collection<String> s : samples)
        {
            if (is(s, ground, kind))
            {
                n++;
            }
        }
        return n;
    }
}
