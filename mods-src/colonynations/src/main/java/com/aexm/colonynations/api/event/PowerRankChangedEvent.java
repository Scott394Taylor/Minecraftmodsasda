package com.aexm.colonynations.api.event;

/**
 * A faction's Balance of Power world rank changed (spec 04 Public API "BoP rank changed"; docs/power/design.md section
 * 6). Posted each dawn after the Power Index is worked out, once per faction whose rank moved; never on a faction's
 * first day. Rank 1 is the strongest. {@code bop} is the new score, 0 to 100.
 */
public class PowerRankChangedEvent extends NationsEvent
{
    private final String factionId;
    private final int oldRank;
    private final int newRank;
    private final double bop;

    public PowerRankChangedEvent(final String factionId, final int oldRank, final int newRank, final double bop)
    {
        this.factionId = factionId;
        this.oldRank = oldRank;
        this.newRank = newRank;
        this.bop = bop;
    }

    public String factionId()
    {
        return factionId;
    }

    public int oldRank()
    {
        return oldRank;
    }

    public int newRank()
    {
        return newRank;
    }

    public double bop()
    {
        return bop;
    }
}
