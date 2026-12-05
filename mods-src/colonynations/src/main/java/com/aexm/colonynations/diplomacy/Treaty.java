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

    public boolean involves(final String nation)
    {
        return nation.equals(a) || nation.equals(b);
    }

    public boolean between(final String x, final String y)
    {
        return (x.equals(a) && y.equals(b)) || (x.equals(b) && y.equals(a));
    }
}
