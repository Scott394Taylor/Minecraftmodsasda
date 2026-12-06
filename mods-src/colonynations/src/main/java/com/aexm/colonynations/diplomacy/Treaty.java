package com.aexm.colonynations.diplomacy;

import java.util.LinkedHashMap;
import java.util.Map;

/** A signed treaty between two nations. {@code expiresDay < 0} = permanent. */
public final class Treaty
{
    public String id;
    public String type;
    public String a;
    public String b;
    public long signedDay;
    public long expiresDay = -1;
    public Map<String, Double> terms = new LinkedHashMap<>();
    /** Balance of Power Phase 3c: the lord of a treaty of submission (tribute or vassal treaty), else null. */
    public String lord;
    /** Day the subordinate side last paid tribute under this treaty (-1 = not yet). */
    public long paidDay = -1;

    /** The side that is not {@code id} (null when {@code id} is neither side). */
    public String other(final String id)
    {
        return id.equals(a) ? b : id.equals(b) ? a : null;
    }

    public boolean involves(final String nation)
    {
        return nation.equals(a) || nation.equals(b);
    }

    public boolean between(final String x, final String y)
    {
        return (x.equals(a) && y.equals(b)) || (x.equals(b) && y.equals(a));
    }
}
