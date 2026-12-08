package com.aexm.colonynations.overhaul.order;

/**
 * One governor (spec 10 section 4.3; docs/overhaul/design.md 6 and 6.2), saved in {@code OverhaulRecord.governors} by
 * its target: {@code province:<dimension>|<province>|<faction>} (a province key of {@link PublicOrder#provinceKey}) or
 * {@code settlement:<id>}. Days are overhaul days ({@code OverhaulClock}).
 */
public final class GovernorRecord
{
    /** The faction that appointed the governor. */
    public String faction;
    /** The target key (see the class comment). */
    public String target;
    /** The council seat (a ministry id of 01) whose holder governs; the seat counts as vacant meanwhile. */
    public String seat;
    /** The holder's name, refreshed each day. */
    public String name;
    /** The specialisation ({@link Governors.Spec#id}). */
    public String spec;
    /** Overhaul day of the appointment. */
    public long since = -1;
    /** Overhaul day of the last day's pay (-1: never). */
    public long paid = -1;

    /** Whether the record can stand (a damaged save may lack a field). */
    public boolean valid()
    {
        return faction != null && target != null && seat != null && spec != null && Governors.Spec.byId(spec) != null;
    }

    public void repair()
    {
        if (since < -1) since = -1;
        if (paid < -1) paid = -1;
        if (name == null) name = "";
    }
}
