package com.aexm.colonynations.war;

/**
 * Government Phase 7 part 3 (docs/government/design.md section 25): a real MineColonies citizen with captive status.
 * MineColonies has no place for addon data on a citizen (docs/government/ground-truth.md section 9), so the status lives
 * in this mod's save ({@code WorldState.captiveCitizens}), keyed by the citizen's UUID: MineColonies reuses citizen ids
 * (`CitizenManager#createAndRegisterCivilianData`), so the id alone could point at a newcomer. Plain public fields.
 */
public final class CaptiveMark
{
    /** The settlement (Colony Nations id) whose colony the citizen lives in. */
    public String settlement;
    /** MineColonies citizen id in that colony. */
    public int citizen;
    /** The citizen's UUID ({@code ICivilianData#getUUID}), as text. */
    public String uuid;
    /** The faction that holds the captive. */
    public String holder;
    /** The faction the captive was taken from. */
    public String home;
    /** Day the citizen arrived as a captive. */
    public long since = -1;

    public CaptiveMark()
    {
    }

    public CaptiveMark(final String settlement, final int citizen, final String uuid, final String holder, final String home, final long since)
    {
        this.settlement = settlement;
        this.citizen = citizen;
        this.uuid = uuid;
        this.holder = holder;
        this.home = home;
        this.since = since;
    }
}
