package com.aexm.colonynations.project;

import com.aexm.colonynations.data.ProjectDef;
import com.aexm.colonynations.util.MathUtil;

import java.util.Map;

/**
 * Funding math for joint projects (docs/04, worked example there).
 * <pre>
 *   owed(party, r)  = cost[r] * share(party) * (alliance ? 0.8 : 1)
 *   funded(party)   = average over resources of min(1, paid[r] / owed[r])
 *   project funded  = funded(a) &gt;= 1 and funded(b) &gt;= 1
 *   reneging        = deadline passed with funded(party) &lt; 1  -&gt; broken agreement (Trust -15, Opinion -20)
 * </pre>
 */
public final class Funding
{
    public static final double ALLIANCE_DISCOUNT = 0.8;
    public static final double RENEGE_TRUST = -15;
    public static final double RENEGE_OPINION = -20;

    private Funding()
    {
    }

    public static double share(final JointProject p, final String party)
    {
        return party.equals(p.a) ? p.shareA : 1 - p.shareA;
    }

    public static double owed(final ProjectDef def, final JointProject p, final String party, final String resource, final boolean alliance)
    {
        return def.cost.getOrDefault(resource, 0.0) * share(p, party) * (alliance ? ALLIANCE_DISCOUNT : 1.0);
    }

    public static double funded(final ProjectDef def, final JointProject p, final String party, final boolean alliance)
    {
        if (def.cost.isEmpty())
        {
            return 1;
        }
        final Map<String, Double> paid = p.paid.getOrDefault(party, Map.of());
        double sum = 0;
        int n = 0;
        for (final String r : def.cost.keySet())
        {
            final double owed = owed(def, p, party, r, alliance);
            sum += owed <= 0 ? 1 : MathUtil.clamp(paid.getOrDefault(r, 0.0) / owed, 0, 1);
            n++;
        }
        return sum / n;
    }

    public static boolean fullyFunded(final ProjectDef def, final JointProject p, final boolean alliance)
    {
        return funded(def, p, p.a, alliance) >= 0.999 && funded(def, p, p.b, alliance) >= 0.999;
    }

    /** Party that reneged when the deadline passed, or null. If both failed, party a is reported first. */
    public static String reneged(final ProjectDef def, final JointProject p, final long day, final boolean alliance)
    {
        if (p.fundingDeadlineDay < 0 || day < p.fundingDeadlineDay)
        {
            return null;
        }
        if (funded(def, p, p.a, alliance) < 0.999)
        {
            return p.a;
        }
        if (funded(def, p, p.b, alliance) < 0.999)
        {
            return p.b;
        }
        return null;
    }
}
