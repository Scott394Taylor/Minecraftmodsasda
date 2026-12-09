package com.aexm.colonynations.overhaul.capture;

/**
 * A capture choice waiting for a player's faction (spec 10 sections 7.2 and 8; docs/overhaul/design.md 12.4): the player's
 * faction took {@code settlement} from {@code owner} in war {@code war} on Colony Nations day {@code day}. Until it picks
 * an option in the Ledger's War chapter (or {@code until} passes, when Occupy applies) the town is occupied, as 01 leaves
 * it. Saved in {@code OverhaulRecord.choices} by settlement id.
 */
public final class CaptureChoice
{
    public String settlement;
    public String war;
    public String captor;
    public String owner;
    public long day = -1;
    /** The last Colony Nations day to choose; after it Occupy applies. */
    public long until = -1;

    public CaptureChoice()
    {
    }

    public boolean valid()
    {
        return settlement != null && war != null && captor != null && owner != null && day >= 0 && until >= day;
    }
}
