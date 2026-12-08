package com.aexm.colonynations.ledger.track;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Order of the decision queue (D-L8, docs/ledger/design.md section 7.1): {@code U = P / max(t, 0.05)}, P the priority
 * weight (Critical 3, Decision 2, Info 1), t the realm days left. A decision without a deadline has U = 0 and sorts
 * after the rest; ties and deadline-free decisions go oldest first. Pure.
 */
public final class Urgency
{
    /** The smallest time left counted, in realm days, so a decision due now stays finite. */
    public static final double FLOOR = 0.05;

    /**
     * One open decision: an id, its priority, the realm days left (negative: no deadline) and the realm day it opened.
     */
    public record Pending(String id, Alert.Priority priority, double daysLeft, long since)
    {
        public Pending
        {
            if (id == null || priority == null)
            {
                throw new IllegalArgumentException("bad pending decision");
            }
        }

        public boolean deadline()
        {
            return daysLeft >= 0;
        }
    }

    private Urgency()
    {
    }

    public static double score(final Pending p)
    {
        return p.deadline() ? p.priority().weight() / Math.max(p.daysLeft(), FLOOR) : 0;
    }

    /** The queue, most urgent first. */
    public static List<Pending> order(final Collection<Pending> in)
    {
        final List<Pending> out = new ArrayList<>(in);
        out.sort(Comparator.comparingDouble(Urgency::score).reversed()
            .thenComparingLong(Pending::since)
            .thenComparing(Pending::id));
        return out;
    }
}
