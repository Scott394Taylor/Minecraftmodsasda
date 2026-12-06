package com.aexm.colonynations.api.event;

/**
 * An AI faction changed the strategy it follows toward another faction (spec 04 Public API "Strategy changed";
 * docs/power/design.md section 12.5). Posted each dawn after the strategy run, once per pair whose strategy changed;
 * not on the very first run. Strategy ids: balance, bandwagon, buck_pass, opportunist, hegemonic, seclusion,
 * accommodate; {@code oldStrategy} is null when it had none toward the target, {@code newStrategy} null when it has none
 * any more. {@code score} is the new strategy's score (0 when none).
 */
public class StrategyChangedEvent extends NationsEvent
{
    private final String observerId;
    private final String targetId;
    private final String oldStrategy;
    private final String newStrategy;
    private final double score;

    public StrategyChangedEvent(final String observerId, final String targetId, final String oldStrategy, final String newStrategy, final double score)
    {
        this.observerId = observerId;
        this.targetId = targetId;
        this.oldStrategy = oldStrategy;
        this.newStrategy = newStrategy;
        this.score = score;
    }

    /** The faction that chose. */
    public String observerId()
    {
        return observerId;
    }

    /** The faction it responds to. */
    public String targetId()
    {
        return targetId;
    }

    public String oldStrategy()
    {
        return oldStrategy;
    }

    public String newStrategy()
    {
        return newStrategy;
    }

    public double score()
    {
        return score;
    }
}
