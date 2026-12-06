package com.aexm.colonynations.api.event;

/**
 * The threat one faction perceives from another crossed a level (spec 04 Public API "Threat threshold crossed";
 * docs/power/design.md section 11.5). Posted each dawn after the threat run, once per pair whose level changed, in
 * either direction; not on the very first run. Levels: 0 low, 1 significant, 2 severe (thresholds in
 * {@code threat_coefficients/}, with hysteresis). {@code threat} is the new score, 0..1.
 */
public class ThreatThresholdCrossedEvent extends NationsEvent
{
    private final String observerId;
    private final String sourceId;
    private final int oldLevel;
    private final int newLevel;
    private final double threat;

    public ThreatThresholdCrossedEvent(final String observerId, final String sourceId, final int oldLevel, final int newLevel, final double threat)
    {
        this.observerId = observerId;
        this.sourceId = sourceId;
        this.oldLevel = oldLevel;
        this.newLevel = newLevel;
        this.threat = threat;
    }

    /** The faction that feels threatened. */
    public String observerId()
    {
        return observerId;
    }

    /** The faction it feels threatened by. */
    public String sourceId()
    {
        return sourceId;
    }

    public int oldLevel()
    {
        return oldLevel;
    }

    public int newLevel()
    {
        return newLevel;
    }

    public double threat()
    {
        return threat;
    }
}
