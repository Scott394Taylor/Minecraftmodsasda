package com.aexm.colonynations.api.event;

/**
 * A faction's Stability crossed a threshold (spec 01 "Public API": Stability threshold crossed; Government Phase 6,
 * docs/government/design.md section 21). Posted on the day Stability falls below {@code threshold} ({@code below} true)
 * and on the day it is back at or above it ({@code below} false). The threshold is the unrest line,
 * {@code government.Reforms.UNREST} (35); unrest itself (20 days below it) and what follows come as news.
 */
public class StabilityThresholdEvent extends NationsEvent
{
    private final String nationId;
    private final double threshold;
    private final boolean below;
    private final double stability;

    public StabilityThresholdEvent(final String nationId, final double threshold, final boolean below, final double stability)
    {
        this.nationId = nationId;
        this.threshold = threshold;
        this.below = below;
        this.stability = stability;
    }

    public String nationId()
    {
        return nationId;
    }

    public double threshold()
    {
        return threshold;
    }

    /** True when Stability fell below the threshold, false when it rose back to it or above. */
    public boolean below()
    {
        return below;
    }

    public double stability()
    {
        return stability;
    }
}
