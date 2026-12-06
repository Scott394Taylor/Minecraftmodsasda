package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/**
 * A conversation with a town's people whose right answer depends on the town's culture
 * (data/.../encounters). Text keys: colonynations.encounter.&lt;id&gt;.&lt;culture&gt;.text and
 * colonynations.encounter.&lt;id&gt;.option.&lt;option&gt;.
 */
public final class EncounterDef
{
    public String id;
    public double weight = 1.0;
    /** Lowest standing at which the town will have this conversation (default: Unfriendly). */
    public String minStanding = "unfriendly";
    public List<Option> options = new ArrayList<>();

    public static final class Option
    {
        public String id;
        /** Virtues the answer shows; each culture weighs them (CultureDef#virtues). */
        public List<String> virtues = new ArrayList<>();
    }
}
