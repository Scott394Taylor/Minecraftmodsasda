package com.aexm.colonynations.outpost;

/**
 * One outpost's saved state (spec 05 "Data, persistence": versioned records; docs/outposts/design.md section 2.2), kept in
 * {@code WorldState.outposts} by settlement id. Plain data so it saves as JSON with the rest of the world state. Phase 1a
 * fills the founding fields; the wall (Phase 2), supply (Phase 3) and charter (Phase 5a) fields keep their defaults until
 * those phases use them. New fields are additive: an older record loads with Gson's defaults and {@link #repair()}.
 */
public final class OutpostRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    /** Settlement id of the parent: the faction's own non-outpost settlement that supplies it (design 3.1 rule 2). */
    public String parent;
    /** Day founded, and the day the current owner took it (founding or, from Phase 5a, capture). */
    public long foundedDay;
    public long heldSince;
    /** {@code player}, or for AI factions which seat chose it: {@code resource} or {@code defense} (design 11.3). */
    public String purpose;
    /** Cost distance to the parent at founding (design 3.2), in chunk-cost units. */
    public double distance;
    /** Emeralds paid at founding (design 3.4). */
    public double paid;
    /** 0 none, 1 palisade, 2 stone, 3 towers (design 7.7; Phase 2b). */
    public int wallLevel;
    /** Defense rating of design 7.8 (Phase 2b). */
    public double defense;
    /** Supply state of design section 8 (Phase 3); -1 = not yet run. */
    public double supplyDays = -1;
    public double morale = -1;
    public double readiness = -1;
    public int lowMoraleDays;
    /** Cut off as design 8.1 defines it (Phase 3). */
    public boolean cutOff;
    public int cutOffDays;
    /** Faction it was taken from (Phase 5a), or null. */
    public String capturedFrom;
    /** Charter progress (design 9.4; Phase 5a): day the road was found (-1 none), days held since, emeralds paid. */
    public long charterRoadDay = -1;
    public int charterDays;
    public double charterPaid;
    /** True when the record was rebuilt on load from the settlement's role (design 2.3 "Downgrade"). */
    public boolean rebuilt;

    public void repair()
    {
        if (version <= 0)
        {
            version = VERSION;
        }
        if (purpose == null)
        {
            purpose = "player";
        }
        wallLevel = Math.max(0, Math.min(3, wallLevel));
    }
}
