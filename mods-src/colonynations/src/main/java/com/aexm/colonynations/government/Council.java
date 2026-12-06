package com.aexm.colonynations.government;

import java.util.List;

/**
 * Council seats (spec 01 sections 1.4 and 3.1; docs/government/design.md "Council"). Six seats: the leader's and one
 * per ministry. The Town Hall level opens them: level 1 the leader only, level 2 one ministry, 3 two, 4 three,
 * 5 all five. The order in which ministries open (Steward, Envoy, Marshal, then Works and the Spiritual seat) is a
 * design choice flagged in docs/government/risks-and-questions.md (D-G2).
 */
public final class Council
{
    public static final String LEADER = "leader";
    public static final String STEWARD = "steward";
    public static final String WORKS = "works";
    public static final String MARSHAL = "marshal";
    public static final String ENVOY = "envoy";
    public static final String SPIRITUAL = "spiritual";

    /** Every seat, in the order they open. */
    public static final List<String> SEATS = List.of(LEADER, STEWARD, ENVOY, MARSHAL, WORKS, SPIRITUAL);
    /** The five ministries, in the order they open. */
    public static final List<String> MINISTRIES = List.of(STEWARD, ENVOY, MARSHAL, WORKS, SPIRITUAL);

    /** Highest MineColonies skill level. */
    public static final int MAX_SKILL = 99;

    private Council()
    {
    }

    /** Town Hall level at which {@code seat} opens; 99 for an unknown seat. */
    public static int unlockLevel(final String seat)
    {
        return switch (seat)
        {
            case LEADER -> 1;
            case STEWARD -> 2;
            case ENVOY -> 3;
            case MARSHAL -> 4;
            case WORKS, SPIRITUAL -> 5;
            default -> 99;
        };
    }

    public static boolean open(final String seat, final int townHallLevel)
    {
        return townHallLevel >= unlockLevel(seat);
    }

    /** Ministry seats open at a Town Hall level: 0, 0, 1, 2, 3, 5 for levels 0..5. */
    public static int ministrySeats(final int townHallLevel)
    {
        int n = 0;
        for (final String m : MINISTRIES)
        {
            if (open(m, townHallLevel))
            {
                n++;
            }
        }
        return n;
    }

    /**
     * How well a seat holder runs the ministry, from the seat's primary and secondary skill levels (0..99):
     * <pre>E = 0.5 + (2 * primary + secondary) / 297</pre>
     * 297 = 3 * 99, so E runs from 0.5 (both skills 0) to 1.5 (both 99); a vacant seat counts as 0.5.
     */
    public static double effectiveness(final int primary, final int secondary)
    {
        final int p = Math.max(0, Math.min(MAX_SKILL, primary));
        final int s = Math.max(0, Math.min(MAX_SKILL, secondary));
        return 0.5 + (2.0 * p + s) / (3.0 * MAX_SKILL);
    }

    public static final double VACANT = 0.5;
}
