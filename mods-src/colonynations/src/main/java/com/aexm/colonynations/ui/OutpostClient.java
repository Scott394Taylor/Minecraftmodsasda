package com.aexm.colonynations.ui;

import com.aexm.colonynations.network.OutpostColoniesPayload;

import java.util.Set;

/**
 * Client side of the Outpost bookmark (spec 05 Phase 3c part 2, docs/outposts/design.md 13): the player's own faction's
 * real outpost colonies, as the server last sent them ({@link OutpostColoniesPayload}). Until one arrives nothing is an
 * outpost, so no bookmark shows; the server builds and checks the page in every case.
 */
public final class OutpostClient
{
    private static volatile Set<String> colonies = Set.of();

    private OutpostClient()
    {
    }

    public static void onColonies(final OutpostColoniesPayload payload)
    {
        colonies = Set.copyOf(payload.colonies());
    }

    /** Leaving a world: forget them. */
    public static void clear()
    {
        colonies = Set.of();
    }

    public static boolean isOutpost(final String dimension, final int colonyId)
    {
        return colonies.contains(dimension + "|" + colonyId);
    }
}
