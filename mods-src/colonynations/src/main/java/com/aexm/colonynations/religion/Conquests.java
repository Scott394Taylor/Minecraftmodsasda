package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.government.Reforms;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Religion Phase 4b (spec 07 sections 4.2 and 4.3; docs/religion/design.md sections 6.4 and 19): settlements that change
 * hands. Pure Java (unit-tested in {@code ConquestTest}).
 * <ul>
 *   <li>A settlement is <b>taken</b> when a running war's side occupies it ({@code War.occupied} or
 *       {@code occupiedByDefender}) or when a peace term or ultimatum cedes it ({@code war/Cession}'s listeners). The record
 *       keeps the first day the same holder took it, so an occupation that ends in a cession counts from the occupation.</li>
 *   <li>The <b>holder</b> of a settlement is the faction occupying it in a running war, else its own faction. The holder's
 *       state religion and policy apply to its conversions (design 6.4: "the new holder's policy then applies").</li>
 *   <li>The policy factors of design 6.3 that depend on a conquest: {@code conquest_conversion} P_to 4.0 within
 *       {@link Settings#days} of the taking (else 2.0), {@code incorporation} P_to 1.5 in a settlement the holder took.</li>
 *   <li>The cost of {@code conquest_conversion} (the 1260 Prussian rising, Historical Basis F65): for {@link Settings#days}
 *       after the taking the settlement rolls a rising, chance {@link #RISING_RATE} x minority share a day; a rising costs
 *       the holder {@link #RISING_SHOCK} Stability (the shock of a government rising, {@code Reforms.RISING_SHOCK}) and is
 *       written to its history. The exit (the Christburg treaty, F65: converts keep their own law and personal freedom):
 *       once converts bring the minority below {@link #RISING_STOP}, no more risings are rolled.</li>
 *   <li>The Sultanate's {@code communal_autonomy} (F229, F231): under {@code protected_minority_tax}, each protected
 *       community of at least {@link #AUTONOMY_SHARE} of a settlement keeps its own worship, as if half served
 *       ({@link #AUTONOMY_COVERAGE}); a game simplification of "a degree of legal autonomy" and "the right to practice
 *       their religion".</li>
 * </ul>
 * Records of settlements the holder no longer holds are dropped each day.
 */
public final class Conquests
{
    /** Design 6.4: the rising chance per day is this times the minority share. */
    public static final double RISING_RATE = 0.002;
    /** Design 6.4: below this minority share the converts' rights hold and no rising is rolled. */
    public static final double RISING_STOP = 0.2;
    /** Stability a rising costs the holder: the shock of a government rising (Reforms.RISING_SHOCK). */
    public static final double RISING_SHOCK = Reforms.RISING_SHOCK;
    /** Design 6.3: P_to of {@code conquest_conversion} in a settlement taken within the window, and after it. */
    public static final double CONQUEST_P_TO = 4.0;
    public static final double CONQUEST_P_TO_LATER = 2.0;
    /** Design 6.3: P_to of {@code incorporation} in a conquered settlement. */
    public static final double INCORPORATION_P_TO = 1.5;
    /** F231's "major religious communities": a share of the settlement at least this keeps communal autonomy. */
    public static final double AUTONOMY_SHARE = 0.10;
    /** Devotion coverage a self-governing protected community counts as having (a game number). */
    public static final double AUTONOMY_COVERAGE = 0.5;
    public static final String COMMUNAL_AUTONOMY = "communal_autonomy";
    /** The two institutions whose rules live here (shown as in play on the Government tab's Institutions page). */
    public static final Set<String> INSTITUTIONS = Set.of(Religion.CONQUEST_CONVERSION, COMMUNAL_AUTONOMY);
    /** History id of a rising: {@code colonynations.institution.history.conquest_conversion}. */
    public static final String RISING_HISTORY = Religion.CONQUEST_CONVERSION;
    /** Days since a taking for a settlement nobody took. */
    public static final long NOT_TAKEN = -1;

    /**
     * {@code enabled}: off, no settlement counts as taken (no conquest factors, no risings) and no record is made.
     * {@code days}: the window of design 6.3 and 6.4. {@code policyInfluence}: what a policy change costs (design 6.3).
     */
    public record Settings(boolean enabled, int days, double policyInfluence)
    {
        public static Settings defaults()
        {
            return new Settings(true, 100, 25);
        }

        public Settings withEnabled(final boolean on)
        {
            return new Settings(on, days, policyInfluence);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** A rising rolled today in {@code settlement} against {@code holder}. */
    public record Rising(String settlement, String holder, double minority)
    {
    }

    private Conquests()
    {
    }

    public static void reset()
    {
        settings = Settings.defaults();
    }

    /** A peace term or ultimatum ceded {@code settlement} from {@code from} to {@code to} (war/Cession's listener). */
    public static void ceded(final ReligionRecord rec, final String settlement, final String from, final String to, final long day)
    {
        if (!settings.enabled() || rec == null || settlement == null || to == null)
        {
            return;
        }
        final ReligionRecord.Conquest old = rec.conquests.get(settlement);
        final ReligionRecord.Conquest c = new ReligionRecord.Conquest();
        c.settlement = settlement;
        c.holder = to;
        c.from = from;
        c.day = old != null && to.equals(old.holder) ? Math.min(old.day, day) : day;
        c.risings = old != null && to.equals(old.holder) ? old.risings : 0;
        c.occupied = false;
        rec.conquests.put(settlement, c);
    }

    /** The faction occupying {@code settlement} in a running war, or null. */
    public static String occupier(final WorldState state, final String settlement)
    {
        if (state == null || settlement == null)
        {
            return null;
        }
        for (final War w : state.wars)
        {
            if (!w.running())
            {
                continue;
            }
            if (w.occupied.contains(settlement))
            {
                return w.attacker;
            }
            if (w.occupiedByDefender.contains(settlement))
            {
                return w.defender;
            }
        }
        return null;
    }

    /** The faction whose state religion and policy apply in {@code s} today: its occupier, else its own faction. */
    public static String holder(final WorldState state, final Settlement s)
    {
        if (s == null)
        {
            return null;
        }
        final String occ = settings.enabled() ? occupier(state, s.id) : null;
        final Nation n = occ == null ? null : state.nation(occ);
        return n != null && !n.ended() && !occ.equals(s.nation) ? occ : s.nation;
    }

    /** Days since {@code holder} took {@code settlement}, or {@link #NOT_TAKEN}. */
    public static long taken(final WorldState state, final String settlement, final String holder, final long day)
    {
        if (!settings.enabled() || state == null || settlement == null || holder == null)
        {
            return NOT_TAKEN;
        }
        final ReligionRecord.Conquest c = state.religion.conquests.get(settlement);
        return c == null || !holder.equals(c.holder) ? NOT_TAKEN : Math.max(0, day - c.day);
    }

    /** Whether {@code taken} days since a taking still fall in the window. */
    public static boolean recent(final long taken)
    {
        return taken >= 0 && taken < settings.days();
    }

    /**
     * P_to under a policy whose factor depends on a conquest (design 6.3), or NaN for the others: {@code taken} days since
     * the holder took the settlement ({@link #NOT_TAKEN} when it did not).
     */
    public static double pTo(final String policy, final long taken)
    {
        if (Religion.CONQUEST_CONVERSION.equals(policy))
        {
            return recent(taken) ? CONQUEST_P_TO : CONQUEST_P_TO_LATER;
        }
        if (Religion.INCORPORATION.equals(policy))
        {
            return taken >= 0 ? INCORPORATION_P_TO : 1.0;
        }
        return Double.NaN;
    }

    /**
     * Today's occupations: a record for each settlement a running war's side holds (kept from the first day of the same
     * holder), and every record dropped whose holder no longer holds the settlement or whose settlement is gone.
     */
    public static void observe(final WorldState state, final long day)
    {
        final ReligionRecord rec = state.religion;
        if (!settings.enabled())
        {
            return;
        }
        for (final War w : state.wars)
        {
            if (!w.running())
            {
                continue;
            }
            occupy(state, rec, w.occupied, w.attacker, w.defender, day);
            occupy(state, rec, w.occupiedByDefender, w.defender, w.attacker, day);
        }
        rec.conquests.values().removeIf(c -> !holds(state, c));
        for (final ReligionRecord.Conquest c : rec.conquests.values())
        {
            final Settlement s = state.settlements.get(c.settlement);
            c.occupied = s != null && !c.holder.equals(s.nation);
        }
    }

    private static void occupy(final WorldState state, final ReligionRecord rec, final List<String> held, final String holder,
                               final String enemy, final long day)
    {
        if (held == null || holder == null)
        {
            return;
        }
        for (final String id : held)
        {
            final Settlement s = state.settlements.get(id);
            if (s == null || holder.equals(s.nation))
            {
                continue;
            }
            final ReligionRecord.Conquest old = rec.conquests.get(id);
            if (old != null && holder.equals(old.holder))
            {
                continue;
            }
            final ReligionRecord.Conquest c = new ReligionRecord.Conquest();
            c.settlement = id;
            c.holder = holder;
            c.from = s.nation != null ? s.nation : enemy;
            c.day = day;
            c.occupied = true;
            rec.conquests.put(id, c);
        }
    }

    private static boolean holds(final WorldState state, final ReligionRecord.Conquest c)
    {
        final Settlement s = state.settlements.get(c.settlement);
        final Nation h = state.nation(c.holder);
        if (s == null || s.state == SettlementState.RUIN || h == null || h.ended())
        {
            return false;
        }
        return c.holder.equals(s.nation) || c.holder.equals(occupier(state, s.id));
    }

    /**
     * Design 6.4: each settlement taken within the window by a holder under {@code conquest_conversion} rolls a rising
     * (a stable draw of the settlement and the day) while the minority (people outside the holder's state religion) is
     * at least {@link #RISING_STOP}. A rising costs the holder Stability and goes into its history.
     */
    public static List<Rising> risings(final WorldState state, final Content content, final long day)
    {
        final List<Rising> out = new ArrayList<>();
        if (!settings.enabled())
        {
            return out;
        }
        final ReligionRecord rec = state.religion;
        for (final ReligionRecord.Conquest c : rec.conquests.values())
        {
            final Nation h = state.nation(c.holder);
            final ReligionRecord.State st = rec.state(c.holder);
            if (h == null || h.ended() || st == null || !Religion.CONQUEST_CONVERSION.equals(st.policy) || !recent(day - c.day))
            {
                continue;
            }
            final double minority = minority(rec.town(c.settlement), st.religion);
            if (minority < RISING_STOP || Religion.unit(c.settlement + "|rising|" + day) >= RISING_RATE * minority)
            {
                continue;
            }
            c.risings++;
            if (h.gov != null)
            {
                GovStats.shock(h.gov, "stability", RISING_SHOCK);
            }
            final Settlement s = state.settlements.get(c.settlement);
            Factions.record(h, day, FactionEvent.INSTITUTION, RISING_HISTORY, s == null || s.name == null ? c.settlement : s.name);
            out.add(new Rising(c.settlement, c.holder, minority));
        }
        return out;
    }

    /** Share of a town's free people outside {@code religion} (0 for an empty or uncounted town). */
    public static double minority(final ReligionRecord.Town town, final String religion)
    {
        if (town == null || religion == null)
        {
            return 0;
        }
        final int people = Composition.total(town.counts);
        return people <= 0 ? 0 : 1.0 - town.counts.getOrDefault(religion, 0) / (double) people;
    }

    /** Whether {@code n}'s protected communities run their own worship (design 19.5): the policy and the institution. */
    public static boolean autonomy(final Content content, final Nation n, final ReligionRecord.State st)
    {
        return st != null && Religion.PROTECTED_MINORITY_TAX.equals(st.policy) && Institutions.has(content, n, COMMUNAL_AUTONOMY);
    }

    /**
     * Devotion target of a tradition outside the state religion (design 3.2: no clergy, T = 20); under communal autonomy a
     * protected community of at least {@link #AUTONOMY_SHARE} counts as half served.
     */
    public static double minorityTarget(final boolean autonomy, final double share)
    {
        return Devotion.target(autonomy && share >= AUTONOMY_SHARE ? AUTONOMY_COVERAGE : 0, 0, 0, 0);
    }
}
