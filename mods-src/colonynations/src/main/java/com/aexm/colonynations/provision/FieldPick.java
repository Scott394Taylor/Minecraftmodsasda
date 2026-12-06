package com.aexm.colonynations.provision;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Which field blueprint an AI town lays out next to a farmer that has no field. Pure Java, unit tested.
 * <p>
 * Candidates are the blueprints with a farm field block (MineColonies' scarecrow, {@code minecolonies:blockhutfield})
 * in the field folders of the town's style packs, ranked in the town's pack order ("Minecolonies Original" is always
 * last). From each pack only its best field is tried: not sloped (those are made for hillsides), smallest footprint
 * (it has to fit inside the claim next to the farmer), then by name so the choice is the same every time. If the
 * town's own style has no field that fits, the next pack's is tried.
 */
public final class FieldPick
{
    /** Folders searched in every pack (the MineColonies 1.1.1420 styles keep farm fields in one of these). */
    public static final List<String> FOLDERS = List.of("infrastructure/fields", "agriculture/fields", "agriculture/fields/farm", "decorations/fields");

    /** A field blueprint; {@code packRank} is the pack's place in the town's pack list. */
    public record Candidate(int packRank, String pack, String name, int sizeX, int sizeZ)
    {
        int area()
        {
            return sizeX * sizeZ;
        }

        boolean sloped()
        {
            return name != null && name.toLowerCase(Locale.ROOT).contains("slope");
        }
    }

    private static final Comparator<Candidate> BEST = Comparator.comparing(Candidate::sloped).thenComparingInt(Candidate::area)
        .thenComparing(c -> c.name() == null ? "" : c.name());

    private FieldPick()
    {
    }

    /** The best candidate of each pack, in pack order (a new list). */
    public static List<Candidate> order(final List<Candidate> candidates)
    {
        final Map<Integer, Candidate> best = new TreeMap<>();
        for (final Candidate c : candidates)
        {
            best.merge(c.packRank(), c, (a, b) -> BEST.compare(a, b) <= 0 ? a : b);
        }
        return new ArrayList<>(best.values());
    }
}
