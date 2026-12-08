package com.aexm.colonynations.overhaul.decree;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One Provincial Decree in force (spec 10 section 5; docs/overhaul/design.md 7.1), saved in {@code OverhaulRecord.decrees}
 * by {@link Decrees#key}. Days are overhaul days ({@code OverhaulClock}). {@code terms} is a copy of the decree file's
 * effects and drawbacks, refreshed each day, so every reader works without the datapack content.
 */
public final class DecreeRecord
{
    public String faction;
    /** The province key ({@code PublicOrder.provinceKey}): "dimension|province|faction". */
    public String province;
    public String decree;
    /** Overhaul day it was issued. */
    public long issued = -1;
    /** Overhaul day it ends ({@code durationDays}); -1 runs until revoked. */
    public long until = -1;
    /** Overhaul day of the last emerald upkeep (-1: none yet). */
    public long paid = -1;
    /** Overhaul day the next Influence upkeep falls due (-1: none). */
    public long influenceDue = -1;
    /** The one settlement its {@code _target} terms reach (null: none). */
    public String target;
    /** Emeralds a pledge brought in when issued (Phase 4 part 2, {@code pledge}): paid back when it is revoked. */
    public double lump;
    public Map<String, Double> terms = new LinkedHashMap<>();

    public boolean valid()
    {
        return faction != null && province != null && decree != null;
    }

    /** Clamps values a hand-edited or damaged save could carry. */
    public void repair()
    {
        if (terms == null)
        {
            terms = new LinkedHashMap<>();
        }
        terms.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !Double.isFinite(e.getValue()));
        if (issued < -1) issued = -1;
        if (until < -1) until = -1;
        if (paid < -1) paid = -1;
        if (influenceDue < -1) influenceDue = -1;
        if (!Double.isFinite(lump) || lump < 0) lump = 0;
    }
}
