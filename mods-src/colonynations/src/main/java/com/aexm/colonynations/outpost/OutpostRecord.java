package com.aexm.colonynations.outpost;

import java.util.ArrayList;
import java.util.List;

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
    /** Phase 4 (design 11.2, 5.6): the resource that gave an AI resource outpost its R term (ore, stone, wood, food), or null. */
    public String resource;
    /** Cost distance to the parent at founding (design 3.2), in chunk-cost units. */
    public double distance;
    /** Emeralds paid at founding (design 3.4). */
    public double paid;
    /** 0 none, 1 palisade, 2 stone, 3 towers (design 7.7; Phase 2b). */
    public int wallLevel;
    /**
     * Phase 2b part 2 (design 7.7): the level the wall is being raised to; above {@link #wallLevel} while building, the fee
     * for it paid. 0 = nothing started.
     */
    public int wallTarget;
    /**
     * Phase 2b part 3 (design 7.6): the MineColonies work order of the wall piece being built by the outpost's builder
     * (0 = none), the loop cell it builds (-1 = none) and the level it builds it at.
     */
    public int wallOrder;
    public int wallOrderCell = -1;
    public int wallOrderLevel;
    /** Phase 2b part 3b (design 7.9): the order puts back a damaged piece (no raise under way needs it). */
    public boolean wallOrderRepair;
    /** Phase 2b part 3b (design 7.9): pieces found damaged by the last wall check; -1 = never checked. */
    public int wallDamaged = -1;
    /**
     * Phase 2b part 3: why raising the wall stopped (a lang key suffix: {@code removed}, {@code refused},
     * {@code blueprint}), or null while it goes on. A stopped raise is resumed without a new fee.
     */
    public String wallStop;
    /** Phase 2b part 3 (design 7.8): guards of a real outpost at the last count ({@code IJob#isGuard}); -1 = not counted. */
    public int guards = -1;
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
    /** Phase 3a (design 3.4): days in a row the AI faction could not pay the outpost's whole upkeep (abandonment is Phase 5a). */
    public int unpaidDays;
    /** Faction it was taken from (Phase 5a), or null. */
    public String capturedFrom;
    /** Charter progress (design 9.4; Phase 5a): day the road was found (-1 none), days held since, emeralds paid. */
    public long charterRoadDay = -1;
    public int charterDays;
    public double charterPaid;
    /**
     * Phase 5a (design 9.4): the day the outpost was chartered into a full settlement, -1 while it is an outpost. A
     * chartered settlement keeps its record for history and for its wall's term in the settlement's defense.
     */
    public long charteredDay = -1;
    /** True when the record was rebuilt on load from the settlement's role (design 2.3 "Downgrade"). */
    public boolean rebuilt;
    /**
     * Phase 1b (design 5.2): counted huts of the real colony at the last count, -1 while it has none or was never counted
     * (level-0 huts count, so this can be above the simulated building list).
     */
    public int realHuts = -1;
    /**
     * Phase 1b (design 5.2): ids of the colony ranks whose {@code PLACE_HUTS} Colony Nations switched off at the cap, so
     * exactly those are switched back on below it (or when cap enforcement is switched off).
     */
    public List<Integer> placeHutsOff = new ArrayList<>();
    /**
     * Phase 2a (design 7.1 to 7.4): the wall plan, or null before the first plan. Planned on real heightmaps for a loaded
     * real outpost, on the territory's height estimates otherwise ({@code WallPlan.real}).
     */
    public com.aexm.colonynations.outpost.wall.WallPlan wall;
    /**
     * Phase 5b part 2 (design 12.2, D-O105): id of the wall style the wall is built in, set when the first level is started
     * and cleared once no piece stands and nothing is being raised ({@code WallDay.pin}); null before. A new owner or a change
     * of government keeps building, repairing and checking the wall in it. Additive (design 2.3): a record saved before
     * Phase 5b part 2 loads with null, and a standing wall with null was built in its culture's style.
     */
    public String wallStyle;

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
        wallTarget = Math.max(0, Math.min(3, wallTarget));
        wallOrder = Math.max(0, wallOrder);
        wallOrderCell = wallOrder == 0 ? -1 : Math.max(-1, wallOrderCell);
        wallOrderLevel = Math.max(0, Math.min(3, wallOrderLevel));
        guards = Math.max(-1, guards);
        wallDamaged = Math.max(-1, wallDamaged);
        wallOrderRepair = wallOrderRepair && wallOrder != 0;
        if (placeHutsOff == null)
        {
            placeHutsOff = new ArrayList<>();
        }
        placeHutsOff.removeIf(java.util.Objects::isNull);
        realHuts = Math.max(-1, realHuts);
        if (wall != null)
        {
            wall.repair();
        }
    }
}
