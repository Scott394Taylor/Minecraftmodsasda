package com.aexm.colonynations.overhaul.order;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.WallDay;
import com.aexm.colonynations.overhaul.border.BorderRecord;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Composition;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Allegiance of one settlement (spec 10 section 4.1; docs/overhaul/design.md 4.1 and 4.3). Each overhaul day:
 * <pre>
 *     A* = clamp(50 + F_same + F_cap + F_gov + F_hap + F_gar + F_rel + F_conn - P_foreign - F_conq, 0, 100)
 *     A  &lt;- A + clamp(0.15 x (A* - A), -4, +4)
 * </pre>
 * The faction capital skips F_same and F_cap and never falls below 30 (D-V8). Distances are straight lines in chunks
 * between Town Halls in one dimension. Pure.
 */
public final class Allegiance
{
    public static final double START = 70;
    public static final double START_CAPTURED = 40;
    public static final double START_FREE_CITY = 60;
    public static final double CAPITAL_FLOOR = 30;
    public static final double BASE = 50;
    public static final double RATE = 0.15;
    public static final double MAX_STEP = 4;
    /** Reach of F_same and P_foreign, and the distance scale of their fall-off (chunks). */
    public static final double RADIUS = 64;
    public static final double FALLOFF = 16;
    public static final double SAME_WEIGHT = 0.15;
    public static final double SAME_MAX = 20;
    public static final double CAPITAL_TERM = 15;
    public static final double CAPITAL_RANGE = 96;
    public static final double PROVINCE_TERM = 8;
    public static final double PROVINCE_RANGE = 64;
    public static final double GOVERNOR_TERM = 10;
    public static final double HAPPY_WEIGHT = 2;
    public static final double GUARD_WEIGHT = 2;
    public static final double GUARD_MAX = 10;
    public static final double RELIGION_WEIGHT = 10;
    public static final double CONNECTED_WEIGHT = 5;
    public static final double CUT_OFF_TERM = -15;
    public static final double FOREIGN_WEIGHT = 0.15;
    public static final double FOREIGN_MAX = 30;
    public static final double CONQUEST_TERM = 25;
    public static final int CONQUEST_DAYS = 30;
    /** An outpost presses as this many people (design 3.2 and 4.1). */
    public static final double OUTPOST_PEOPLE = 10;
    /** Pressure counts each point of surplus culture a day as this many people. */
    public static final double SURPLUS_WEIGHT = 5;

    /**
     * Config section {@code overhaul.allegiance}: {@code enabled}; {@code playerFreeCities} (world setting, default false:
     * a player's faction's settlements rebel instead, Q-V4); {@code joinDays} ({@code freeCityJoinDays}, 20);
     * {@code rebellionDays} (3) and {@code rebellionCooldown} (20) for the player's rebellion.
     */
    public record Settings(boolean enabled, boolean playerFreeCities, int joinDays, int rebellionDays, int rebellionCooldown)
    {
        public static Settings defaults()
        {
            return new Settings(true, false, 20, 3, 20);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /**
     * What the server measures for a REAL colony. {@code happiness} 0..10 ({@code IColony#getOverallHappiness}) or NaN
     * for a simulated town (morale / 10 then); {@code guards} counted ({@code IJob#isGuard}) or -1 for the simulated
     * count; {@code governor} (true forces the governor term; governors themselves are read from the save, design 6.2); {@code food} f of Public Order's Food term (design
     * 5.1: mean citizen saturation / 10, 0..1) or NaN for the town's stock (simulated towns and AI colonies).
     */
    public record Inputs(double happiness, int guards, boolean governor, double food)
    {
        public static final Inputs SIMULATED = new Inputs(Double.NaN, -1, false, Double.NaN);

        public Inputs(final double happiness, final int guards, final boolean governor)
        {
            this(happiness, guards, governor, Double.NaN);
        }
    }

    /** The terms of one day, for the Ledger and the command. */
    public record Terms(boolean capital, double same, double cap, double gov, double hap, double gar, double rel, double conn,
                        double foreign, double conq, double dec, double target)
    {
    }

    private Allegiance()
    {
    }

    /** A* and its terms for {@code s} on overhaul day {@code day}. {@code store} may be null (no province term then). */
    public static Terms terms(final WorldState state, final Settlement s, final RegionStore store, final Inputs in, final OrderRecord rec,
                              final long day)
    {
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        final boolean capital = n != null && s.id.equals(n.capital);
        double same = 0;
        double foreign = 0;
        for (final Settlement o : state.settlements.values())
        {
            if (o == s || o.nation == null || o.state == SettlementState.RUIN || !s.dimension.equals(o.dimension))
            {
                continue;
            }
            final double d = chunks(s, o);
            if (d > RADIUS)
            {
                continue;
            }
            final double w = 1.0 / (1.0 + d / FALLOFF);
            if (o.nation.equals(s.nation))
            {
                if (!capital && !Outposts.isOutpost(o))
                {
                    same += Math.max(0, o.population) * w;
                }
            }
            else
            {
                foreign += pressure(state, o) * w;
            }
        }
        same = capital ? 0 : clamp(SAME_WEIGHT * same, 0, SAME_MAX);
        foreign = clamp(FOREIGN_WEIGHT * foreign, 0, FOREIGN_MAX);

        double cap = 0;
        if (!capital && n != null)
        {
            final Settlement fc = state.settlement(n.capital);
            if (fc != null && fc.state != SettlementState.RUIN && s.dimension.equals(fc.dimension) && s.nation.equals(fc.nation))
            {
                cap += CAPITAL_TERM * Math.max(0, 1 - chunks(s, fc) / CAPITAL_RANGE);
            }
            final Settlement pc = provinceCapital(state, s, store);
            if (pc != null && s.nation.equals(pc.nation) && (fc == null || !pc.id.equals(fc.id)))
            {
                cap += PROVINCE_TERM * Math.max(0, 1 - chunks(s, pc) / PROVINCE_RANGE);
            }
        }
        // Design 6.2: any governor of its faction governing the settlement or its province.
        final double gov = in.governor() || Governors.governed(state, s) ? GOVERNOR_TERM : 0;
        // Provincial Decrees (design 7.1): happiness terms on H, and the decrees' allegiance terms as F_dec.
        final double h = clamp((Double.isFinite(in.happiness()) ? in.happiness() : s.morale / 10.0)
            + com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s, com.aexm.colonynations.overhaul.decree.Decrees.HAPPINESS), 0, 10);
        final double hap = HAPPY_WEIGHT * (h - 5);
        final int guards = in.guards() >= 0 ? in.guards() : WallDay.guards(s);
        final double gar = Math.min(GUARD_MAX, GUARD_WEIGHT * guards);
        final double share = religionShare(state, s);
        final double rel = share < 0 ? 0 : RELIGION_WEIGHT * (2 * share - 1);
        final double conn = s.cutOff ? CUT_OFF_TERM : s.connectivity < 0 ? 0 : CONNECTED_WEIGHT * clamp(s.connectivity / 100.0, 0, 1);
        final double conq = conquest(rec, day);
        final double dec = round(com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s,
            com.aexm.colonynations.overhaul.decree.Decrees.ALLEGIANCE));
        final double target = clamp(BASE + same + cap + gov + hap + gar + rel + conn - foreign - conq + dec, 0, 100);
        return new Terms(capital, round(same), round(cap), gov, round(hap), gar, round(rel), round(conn), round(foreign), round(conq),
            dec, round(target));
    }

    /** The day's move: A + clamp(0.15 x (A* - A), -4, +4), within 0..100; the faction capital at least 30 (D-V8). */
    public static double step(final double a, final double target, final boolean capital)
    {
        final double next = clamp(a + clamp(RATE * (target - a), -MAX_STEP, MAX_STEP), 0, 100);
        return round(capital ? Math.max(CAPITAL_FLOOR, next) : next);
    }

    /** F_conq: 25 x (1 - days since capture / 30), 0 after 30 days or never captured. */
    public static double conquest(final OrderRecord rec, final long day)
    {
        if (rec == null || rec.captured < 0 || day < rec.captured)
        {
            return 0;
        }
        final long since = day - rec.captured;
        return since >= CONQUEST_DAYS ? 0 : CONQUEST_TERM * (1 - since / (double) CONQUEST_DAYS);
    }

    /** pressure_k = people + 5 x surplus culture a day; an outpost counts as 10 people. */
    public static double pressure(final WorldState state, final Settlement k)
    {
        final double people = Outposts.isOutpost(k) ? OUTPOST_PEOPLE : Math.max(0, k.population);
        final BorderRecord b = state.overhaul == null ? null : state.overhaul.borders.get(k.id);
        return people + SURPLUS_WEIGHT * (b == null ? 0 : Math.max(0, b.lastSurplus));
    }

    /**
     * The Free City join rule's pressures (design 4.2): per faction other than the settlement's own, 0.15 x the sum over
     * its standing settlements and outposts within 64 chunks of pressure / (1 + d / 16). Sorted by faction id.
     */
    public static Map<String, Double> pressureByFaction(final WorldState state, final Settlement s)
    {
        final Map<String, Double> out = new TreeMap<>();
        for (final Settlement o : state.settlements.values())
        {
            if (o == s || o.nation == null || o.nation.equals(s.nation) || o.state == SettlementState.RUIN || !s.dimension.equals(o.dimension))
            {
                continue;
            }
            final double d = chunks(s, o);
            if (d <= RADIUS)
            {
                out.merge(o.nation, FOREIGN_WEIGHT * pressure(state, o) / (1.0 + d / FALLOFF), Double::sum);
            }
        }
        final Map<String, Double> rounded = new LinkedHashMap<>();
        out.forEach((k, v) -> rounded.put(k, round(v)));
        return rounded;
    }

    /** The settlement holding the capital region of {@code s}'s province, or null (no store, no region or no holder). */
    public static Settlement provinceCapital(final WorldState state, final Settlement s, final RegionStore store)
    {
        if (store == null)
        {
            return null;
        }
        final RegionRecord r = store.regionAt(s.x >> 4, s.z >> 4);
        final ProvinceRecord p = r == null || r.province == null ? null : store.province(r.province);
        final RegionRecord cr = p == null || p.capital == null ? null : store.region(p.capital);
        return cr == null ? null : RegionRules.holder(store, state, s.dimension, cr, null);
    }

    /**
     * Share of the town's counted people in its faction's state religion (spec 07), or -1 when unknown (religion module
     * off, no state religion, no count): F_rel is then 0.
     */
    public static double religionShare(final WorldState state, final Settlement s)
    {
        if (!com.aexm.colonynations.religion.Religion.settings.enabled() || state.religion == null || s.nation == null)
        {
            return -1;
        }
        final ReligionRecord.State st = state.religion.states.get(s.nation);
        final ReligionRecord.Town town = state.religion.towns.get(s.id);
        if (st == null || st.religion == null || town == null)
        {
            return -1;
        }
        final int total = Composition.total(town.counts);
        return total <= 0 ? -1 : town.counts.getOrDefault(st.religion, 0) / (double) total;
    }

    /** Straight distance in chunks between two Town Halls. */
    public static double chunks(final Settlement a, final Settlement b)
    {
        return Math.hypot(a.x - b.x, a.z - b.z) / 16.0;
    }

    static double clamp(final double v, final double lo, final double hi)
    {
        return Math.max(lo, Math.min(hi, v));
    }

    static double round(final double v)
    {
        return Math.round(v * 100.0) / 100.0;
    }
}
