package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Government Phase 7 part 2: the Sultanate's institutions (spec 01 section 1.2 "Sultanate" and section 1.5 "Taxes on
 * religious minorities"; Historical Basis section 13; docs/government/design.md section 24). Pure: no Minecraft
 * classes, unit-tested in {@code SultanateTest}. Each mechanic belongs to an institution in the government data, so
 * only a government whose data lists it (the Sultanate) has it. Part 2 acts on AI factions and the towns Colony Nations
 * simulates; citizens of real colonies have no faith until the Religion module (07) and get their statuses in part 3.
 * <ul>
 *   <li><b>Jizya</b> (24.1, S1, S2): each simulated town's people of a protected religion pay a per-head tax into the
 *       treasury: {@code payers = population x protected share x 0.25}, {@code 0.15} emeralds a payer a day. The
 *       protected share is a stand-in until module 07 (config {@code government.sultanate.protectedShare}, 0.3).</li>
 *   <li><b>Devshirme levy</b> (24.2, S3): every 60 days, {@code 0.05} of the protected people of each town that is not
 *       a major city (the capital, any City-tier town) go into training: four of five to the Janissary corps, one of
 *       five to palace service (Authority +1). Stability -2; the levied towns' morale -5.</li>
 *   <li><b>Janissary corps</b> (24.3, S4): salaried, {@code 0.2} emeralds each a day from the treasury, then the
 *       capital's purse; Loyalty +1 a day when paid in full, -3 when unpaid; an accession donative of 5 each when a new
 *       ruler takes power; below Loyalty 25 the corps revolts for its pay (Stability -10, Authority -5, Legitimacy -5,
 *       arrears paid as far as funds go, Loyalty back to 50). Strength in war: 3 each x (0.5 + Loyalty / 200).</li>
 *   <li><b>The ruler's fifth</b> (24.4, S4): one fifth of the captives the faction takes goes to the corps.</li>
 * </ul>
 * Every number here is game balance (R-G27).
 */
public final class Sultanate
{
    public static final String JIZYA = "jizya";
    public static final String DEVSHIRME = "devshirme";
    public static final String JANISSARIES = "janissaries";
    public static final String RULERS_FIFTH = "rulers_fifth";

    public static final double DEFAULT_PROTECTED_SHARE = 0.3;
    public static final double PAYER_SHARE = 0.25;
    public static final double JIZYA_RATE = 0.15;
    public static final int LEVY_DAYS = 60;
    public static final double LEVY_RATE = 0.05;
    public static final int PALACE_EVERY = 5;
    public static final double PALACE_AUTHORITY = 1;
    public static final double LEVY_STABILITY = -2;
    public static final double LEVY_MORALE = -5;
    public static final int LEVY_NOTICE_DAYS = 10;
    public static final double STARTING_SHARE = 0.05;
    public static final int STARTING_MIN = 2;
    public static final double PAY = 0.2;
    public static final double START_LOYALTY = 70;
    public static final double LOYALTY_PAID = 1;
    public static final double LOYALTY_UNPAID = 3;
    public static final double DONATIVE = 5;
    public static final double DONATIVE_LOYALTY = -30;
    public static final double REVOLT_LOYALTY = 25;
    public static final double REVOLT_STABILITY = -10;
    public static final double REVOLT_AUTHORITY = -5;
    public static final double REVOLT_LEGITIMACY = -5;
    public static final double AFTER_REVOLT_LOYALTY = 50;
    public static final double RETIRE = 0.005;
    public static final double FIFTH = 0.2;
    public static final double JANISSARY_POWER = 3;
    private static final int LEVY_SALT = 17;

    /** Server config {@code government.sultanate.enabled}, set each tick by the server (tests keep the default). */
    public static volatile boolean active = true;
    /** Server config {@code government.sultanate.protectedShare}: stand-in for module 07's faiths. */
    public static volatile double protectedShare = DEFAULT_PROTECTED_SHARE;

    public enum Kind
    {
        LEVY,
        DONATIVE,
        DONATIVE_SHORT,
        REVOLT
    }

    /** Something the institutions did that a player may hear of: count of people, emeralds paid. */
    public record News(Kind kind, String faction, int count, double emeralds)
    {
    }

    private Sultanate()
    {
    }

    // ------------------------------------------------------------------------------------------------ queries

    /** Whether the faction's government data lists the institution (the Sultanate's do). */
    public static boolean has(final Content content, final Nation n, final String institution)
    {
        if (n == null || n.government == null || content == null)
        {
            return false;
        }
        final GovernmentDef g = content.governments.get(n.government);
        if (g == null || g.institutions == null)
        {
            return false;
        }
        for (final GovernmentDef.Institution i : g.institutions)
        {
            if (i != null && institution.equals(i.id))
            {
                return true;
            }
        }
        return false;
    }

    /** Whether the mechanics run for this faction: switched on, an AI faction, with at least one of the institutions. */
    public static boolean applies(final Content content, final Nation n)
    {
        return active && n != null && n.isAi() && !n.ended() && n.gov != null
            && (has(content, n, JIZYA) || has(content, n, DEVSHIRME) || has(content, n, JANISSARIES) || has(content, n, RULERS_FIFTH));
    }

    private static boolean simulated(final Settlement s)
    {
        return s != null && s.state != SettlementState.REAL && !s.playerOwned;
    }

    /**
     * People of a protected religion in a simulated town. With Religion (spec 07) on, the town's people outside the state
     * religion at the last daily run (docs/religion/design.md section 6.3 {@code protected_minority_tax}); before its
     * first count, or with Religion off, the stand-in share {@link #protectedShare}.
     */
    public static double protectedPeople(final Settlement s)
    {
        if (!simulated(s))
        {
            return 0;
        }
        final int counted = com.aexm.colonynations.religion.Religion.minority(s.id);
        return counted >= 0 ? Math.min(counted, Math.max(0, s.population)) : Math.max(0, s.population) * MathUtil.clamp(protectedShare, 0, 1);
    }

    /** Jizya payers in a town: adult men of means stand in as a quarter of the protected people. */
    public static double payers(final Settlement s)
    {
        return protectedPeople(s) * PAYER_SHARE;
    }

    /** Today's jizya of the whole faction, with event modifiers ({@code jizya} mods: +0.25 = a quarter more). */
    public static double jizya(final WorldState state, final Content content, final Nation n)
    {
        if (!has(content, n, JIZYA))
        {
            return 0;
        }
        double payers = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            payers += payers(s);
        }
        final double rate = JIZYA_RATE * Math.max(0, 1 + GovEvents.effect(n.gov, JIZYA));
        return MathUtil.round2(payers * rate);
    }

    /** S3 "the major cities were exempt": read as the capital and every City-tier town. */
    public static boolean exempt(final Nation n, final Settlement s)
    {
        return s == null || s.id.equals(n.capital) || s.tier == SettlementTier.CITY;
    }

    /** The faction's levy days: every {@value #LEVY_DAYS} days, spread by faction id. */
    public static boolean levyDay(final Nation n, final long day)
    {
        return Math.floorMod(day + LEVY_SALT + (n.id == null ? 0 : n.id.hashCode()), LEVY_DAYS) == 0;
    }

    /** The next levy day after {@code day} (exclusive). */
    public static long nextLevyDay(final Nation n, final long day)
    {
        long d = day + 1;
        while (!levyDay(n, d))
        {
            d++;
        }
        return d;
    }

    /** Whether a levy is due within {@value #LEVY_NOTICE_DAYS} days (trigger {@code levy_due} of the resistance event). */
    public static boolean levyDue(final WorldState state, final Content content, final Nation n, final long day)
    {
        return has(content, n, DEVSHIRME) && nextLevyDay(n, day) - day <= LEVY_NOTICE_DAYS && !skipped(n.gov)
            && Factions.holdings(state, n).stream().anyMatch(s -> !exempt(n, s) && protectedPeople(s) > 0);
    }

    /** Whether an event answer has skipped the coming levy ({@code levy} mod below 0). */
    public static boolean skipped(final GovState st)
    {
        return GovEvents.effect(st, "levy") < 0;
    }

    /** The corps' strength in war: 3 a Janissary x (0.5 + Loyalty / 200). */
    public static double power(final Nation n)
    {
        if (n == null || n.gov == null || n.gov.janissaries <= 0)
        {
            return 0;
        }
        return n.gov.janissaries * JANISSARY_POWER * (0.5 + MathUtil.clamp(n.gov.janissaryLoyalty, 0, 100) / 200.0);
    }

    /** Daily pay of the corps. */
    public static double pay(final GovState st)
    {
        return st == null || st.janissaries <= 0 ? 0 : MathUtil.round2(st.janissaries * PAY);
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * One day of the institutions for one AI faction (before its stats move): the corps is founded the first time, the
     * jizya is collected, a levy is made on levy days, Janissaries retire, a new ruler pays the accession donative, the
     * corps is paid and may revolt.
     */
    public static List<News> day(final WorldState state, final Content content, final Nation n, final long day)
    {
        final List<News> out = new ArrayList<>();
        if (!applies(content, n))
        {
            return out;
        }
        final GovState st = n.gov;
        final boolean corps = has(content, n, JANISSARIES);
        if (corps && st.janissaries < 0)
        {
            st.janissaries = Math.max(STARTING_MIN, (int) Math.round(STARTING_SHARE * freePeople(state, n)));
            st.janissaryLoyalty = START_LOYALTY;
            st.donativeFor = n.leaderSince;
        }
        // Emerald Economy Phase 4b part 2 (economy design 11.1): each town's purse pays its jizya (was created money)
        final double jizyaRate = has(content, n, JIZYA) ? JIZYA_RATE * Math.max(0, 1 + GovEvents.effect(n.gov, JIZYA)) : 0;
        st.jizyaToday = jizyaRate <= 0 ? 0 : com.aexm.colonynations.economy.tax.Taxes.townLine(state, n, Factions.holdings(state, n),
            s -> payers(s) * jizyaRate, day);
        if (has(content, n, DEVSHIRME) && levyDay(n, day))
        {
            final News levy = levy(state, content, n, day);
            if (levy != null)
            {
                out.add(levy);
            }
        }
        if (corps && st.janissaries > 0)
        {
            retire(state, n);
            if (n.leaderSince >= 0 && n.leaderSince != st.donativeFor)
            {
                out.add(donative(state, n, day));
            }
            final double due = pay(st);
            final double paid = Treasury.spend(state, n, due, day, com.aexm.colonynations.economy.treasury.Category.JANISSARIES);
            // the corps keeps its own arrears (janissaryArrears); Bankruptcy counts them and only learns that pay was due
            com.aexm.colonynations.economy.treasury.Bankruptcy.due(state, n.id, due, 0, day);
            final double share = due <= 0 ? 1 : paid / due;
            st.janissaryArrears = MathUtil.round2(st.janissaryArrears + due - paid);
            st.janissaryLoyalty = MathUtil.round2(MathUtil.clamp(st.janissaryLoyalty + LOYALTY_PAID * share - LOYALTY_UNPAID * (1 - share), 0, 100));
            if (st.janissaryLoyalty < REVOLT_LOYALTY)
            {
                out.add(revolt(state, n, day));
            }
        }
        return out;
    }

    /** People of the faction's standing settlements (at least 1). */
    static int freePeople(final WorldState state, final Nation n)
    {
        int pop = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            pop += Math.max(0, s.population);
        }
        return Math.max(1, pop);
    }

    /**
     * Design 24.2: {@value #LEVY_RATE} of the protected people of every town that is not a major city (fractions carry
     * over). Four in five go to the corps, every fifth to palace service. Skipped while an event answer skips it.
     */
    static News levy(final WorldState state, final Content content, final Nation n, final long day)
    {
        final GovState st = n.gov;
        if (skipped(st))
        {
            st.mods.removeIf(m -> "levy".equals(m.key));
            Factions.record(n, day, FactionEvent.SULTANATE, "levy", "skipped:0");
            return null;
        }
        double want = st.levyCarry;
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (!exempt(n, s))
            {
                want += protectedPeople(s) * LEVY_RATE;
            }
        }
        int take = (int) Math.floor(want);
        st.levyCarry = MathUtil.round2(want - take);
        if (take <= 0)
        {
            return null;
        }
        // Take them from the towns with the most protected people first, never a town's last person.
        final List<Settlement> towns = new ArrayList<>(Factions.holdings(state, n).stream().filter(s -> !exempt(n, s) && protectedPeople(s) > 0).toList());
        towns.sort((a, b) -> Double.compare(protectedPeople(b), protectedPeople(a)) != 0 ? Double.compare(protectedPeople(b), protectedPeople(a))
            : a.id.compareTo(b.id));
        int taken = 0;
        for (final Settlement s : towns)
        {
            if (taken >= take)
            {
                break;
            }
            final int n2 = Math.min(take - taken, Math.max(0, Math.min((int) Math.ceil(protectedPeople(s)), s.population - 1)));
            if (n2 <= 0)
            {
                continue;
            }
            s.population -= n2;
            s.morale = MathUtil.round2(MathUtil.clamp(s.morale + LEVY_MORALE, 0, 100));
            taken += n2;
        }
        if (taken <= 0)
        {
            return null;
        }
        final int palace = taken / PALACE_EVERY;
        if (has(content, n, JANISSARIES))
        {
            st.janissaries = Math.max(0, st.janissaries) + taken - palace;
        }
        GovStats.shock(st, "authority", PALACE_AUTHORITY * palace);
        GovStats.shock(st, "stability", LEVY_STABILITY);
        st.lastLevyDay = day;
        st.lastLevy = taken;
        Factions.record(n, day, FactionEvent.SULTANATE, "levy", "levied:" + taken);
        return new News(Kind.LEVY, n.id, taken, 0);
    }

    /** Janissaries retire ({@value #RETIRE} a day, fractions carry over) into the largest simulated town. */
    static void retire(final WorldState state, final Nation n)
    {
        final GovState st = n.gov;
        final double r = st.retireCarry + st.janissaries * RETIRE;
        final int out = Math.min(st.janissaries, (int) Math.floor(r));
        st.retireCarry = MathUtil.round2(r - out);
        if (out > 0)
        {
            st.janissaries -= out;
            final Settlement home = com.aexm.colonynations.war.Wars.largest(state, n);
            if (home != null)
            {
                home.population += out;
            }
        }
    }

    /** S4: the corps received an accession donative. What is not paid costs Loyalty (-30 x the unpaid share). */
    static News donative(final WorldState state, final Nation n, final long day)
    {
        final GovState st = n.gov;
        st.donativeFor = n.leaderSince;
        final double due = MathUtil.round2(st.janissaries * DONATIVE);
        final double paid = Treasury.spend(state, n, due, day, com.aexm.colonynations.economy.treasury.Category.JANISSARIES);
        final double unpaid = due <= 0 ? 0 : 1 - paid / due;
        if (unpaid > 0)
        {
            st.janissaryLoyalty = MathUtil.round2(MathUtil.clamp(st.janissaryLoyalty + DONATIVE_LOYALTY * unpaid, 0, 100));
            Factions.record(n, day, FactionEvent.SULTANATE, "donative", "short:" + (int) Math.round(paid));
            return new News(Kind.DONATIVE_SHORT, n.id, st.janissaries, paid);
        }
        Factions.record(n, day, FactionEvent.SULTANATE, "donative", "paid:" + (int) Math.round(paid));
        return new News(Kind.DONATIVE, n.id, st.janissaries, paid);
    }

    /** S4: the corps revolts for its pay. Stability -10, Authority -5, Legitimacy -5; arrears paid as far as funds go. */
    static News revolt(final WorldState state, final Nation n, final long day)
    {
        final GovState st = n.gov;
        GovStats.shock(st, "stability", REVOLT_STABILITY);
        GovStats.shock(st, "authority", REVOLT_AUTHORITY);
        GovStats.shock(st, "legitimacy", REVOLT_LEGITIMACY);
        final double paid = Treasury.spend(state, n, st.janissaryArrears, day, com.aexm.colonynations.economy.treasury.Category.JANISSARIES);
        st.janissaryArrears = 0;
        st.janissaryLoyalty = AFTER_REVOLT_LOYALTY;
        st.janissaryRevolts++;
        Factions.record(n, day, FactionEvent.SULTANATE, "revolt", "paid:" + (int) Math.round(paid));
        return new News(Kind.REVOLT, n.id, st.janissaries, paid);
    }

    /**
     * Design 24.4, S4 (the state took one fifth of captives): of {@code captives} an AI holder with the ruler's fifth
     * takes, a fifth (fractions carry over) joins the Janissary corps instead of being held. Returns how many.
     */
    public static int fifth(final Content content, final Nation holder, final int captives)
    {
        if (!active || captives <= 0 || holder == null || !holder.isAi() || holder.gov == null || !has(content, holder, RULERS_FIFTH))
        {
            return 0;
        }
        final GovState st = holder.gov;
        final double f = st.fifthCarry + captives * FIFTH;
        final int out = Math.min(captives, (int) Math.floor(f));
        st.fifthCarry = MathUtil.round2(f - out);
        if (out > 0 && has(content, holder, JANISSARIES))
        {
            st.janissaries = Math.max(0, st.janissaries) + out;
        }
        return out;
    }
}
