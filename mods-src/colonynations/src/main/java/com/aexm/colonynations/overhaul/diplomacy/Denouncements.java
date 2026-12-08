package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.war.Wars;

import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Denouncement (spec 10 section 6.4; docs/overhaul/design.md 8.5 and 8.8): a timed public condemnation, {@code denounceDays}
 * (30) Colony Nations days. Making one ends the open borders between the two (01's withdrawal, no breach), blocks new open
 * borders and a declared friendship while it runs, gives the denounced the grievance {@code denounce} (20), sets the
 * opinion modifier {@link #MODIFIER} (-20) on their relation for its length, and starts the formal-war clock: from
 * {@link #FORMAL_WAR_DAYS} days on the denouncer holds 01's casus belli {@link #FORMAL_WAR} against the denounced while
 * the denouncement runs. Friends, allies, factions at war and factions never met cannot be denounced. Delegations and
 * embassies (design 8.1) arrive with visibility in Phase 5 part 2. Pure.
 */
public final class Denouncements
{
    public static final int FORMAL_WAR_DAYS = 10;
    /** 01's casus belli a denouncement gives after {@link #FORMAL_WAR_DAYS} days (data {@code casus_belli/formal_war.json}). */
    public static final String FORMAL_WAR = "formal_war";
    public static final String MODIFIER = "colonynations.overhaul.modifier.denounced";
    public static final double OPINION = -20;
    /** An AI faction denounces the same faction again only after this many days (game balance). */
    public static final int AI_COOLDOWN = 60;
    /** An AI faction denounces a faction it holds at least this grievance against (game balance). */
    public static final double AI_GRIEVANCE = 40;
    static final String OPEN_BORDERS = "open_borders";

    /** Why a denouncement was refused; OK when it was made. */
    public enum Verdict
    {
        OK,
        /** Declared friendship and denouncement are switched off. */
        OFF,
        INVALID,
        UNMET,
        AT_WAR,
        FRIENDS,
        ALLIED,
        ALREADY;

        public String key()
        {
            return "colonynations.overhaul.denounce." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public enum Kind
    {
        /** {@code from} denounced {@code to}. */
        DENOUNCED,
        /** {@code from} now holds the casus belli formal war against {@code to}. */
        FORMAL_WAR,
        /** The denouncement ran out. */
        ENDED
    }

    /** One thing the server tells the players who know both factions. */
    public record News(Kind kind, String from, String to)
    {
    }

    private Denouncements()
    {
    }

    public static String key(final String from, final String to)
    {
        return from + ">" + to;
    }

    /** The denouncement {@code from} makes of {@code to} running today, or null. */
    public static Denouncement running(final WorldState state, final String from, final String to, final long day)
    {
        if (from == null || to == null)
        {
            return null;
        }
        final Denouncement d = state.overhaul.diplomacy.denouncements.get(key(from, to));
        return d != null && d.running(day) ? d : null;
    }

    /** Either of the two denounces the other today. */
    public static boolean between(final WorldState state, final String x, final String y, final long day)
    {
        return running(state, x, y, day) != null || running(state, y, x, day) != null;
    }

    /**
     * {@code from} gave notice before a war on {@code to}: it has denounced {@code to} at least {@link #FORMAL_WAR_DAYS}
     * days ago and the denouncement still runs (design 8.3: a war without casus belli is then no surprise war).
     */
    public static boolean notice(final WorldState state, final String from, final String to, final long day)
    {
        final Denouncement d = running(state, from, to, day);
        return d != null && day - d.day >= FORMAL_WAR_DAYS;
    }

    /** Whether {@code from} may denounce {@code to} today. */
    public static Verdict check(final WorldState state, final Content content, final String from, final String to, final long day)
    {
        if (!DiplomacyRules.settings.friendship())
        {
            return Verdict.OFF;
        }
        if (from == null || to == null || from.equals(to) || Grievances.alive(state, from) == null || Grievances.alive(state, to) == null)
        {
            return Verdict.INVALID;
        }
        if (state.relation(from, to) == null)
        {
            return Verdict.UNMET;
        }
        if (Wars.atWar(state, from, to))
        {
            return Verdict.AT_WAR;
        }
        if (DiplomacyRules.friends(state, content, from, to, day))
        {
            return Verdict.FRIENDS;
        }
        for (final String t : Grievances.ALLIED)
        {
            if (Treaties.covers(state, content, from, to, t, day))
            {
                return Verdict.ALLIED;
            }
        }
        if (running(state, from, to, day) != null)
        {
            return Verdict.ALREADY;
        }
        return Verdict.OK;
    }

    /** {@code from} denounces {@code to} today (after {@link #check}). */
    public static Verdict denounce(final WorldState state, final Content content, final String from, final String to, final long day,
                                   final int ledgerCap)
    {
        final Verdict v = check(state, content, from, to, day);
        if (v != Verdict.OK)
        {
            return v;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final long until = day + Math.max(FORMAL_WAR_DAYS + 1, DiplomacyRules.settings.denounceDays());
        rec.denouncements.put(key(from, to), new Denouncement(from, to, day, until));
        rec.lastDenounced.put(key(from, to), day);
        for (final Treaty t : Treaties.between(state, from, to, day))
        {
            if (OPEN_BORDERS.equals(t.type))
            {
                Treaties.withdraw(state, content, t, from, day, ledgerCap);
            }
        }
        // Part 2 (design 8.5, 8.9): delegations and embassies are sent home both ways
        Visibility.expel(state, from, to);
        final var r = state.relationOrCreate(from, to);
        r.modifiers.removeIf(m -> MODIFIER.equals(m.reason));
        Relations.addModifier(r, new OpinionModifier(MODIFIER, OPINION, day, until, OpinionModifier.Mode.FIXED));
        if (DiplomacyRules.settings.grievances())
        {
            Grievances.add(state, content, to, from, Grievances.DENOUNCE, false, day);
        }
        state.log(new LedgerEntry(day, from, to, "colonynations.overhaul.log.denounced", List.of(Ledger.nation(from), Ledger.nation(to))),
            ledgerCap);
        rec.news.add(new News(Kind.DENOUNCED, from, to));
        return Verdict.OK;
    }

    /**
     * The day's denouncements: each that has run {@link #FORMAL_WAR_DAYS} days gives the denouncer the casus belli formal
     * war (lasting no longer than the denouncement); each that ran out, or whose faction is gone, ends.
     */
    public static void day(final WorldState state, final Content content, final long day, final int ledgerCap)
    {
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        for (final Iterator<Map.Entry<String, Denouncement>> it = rec.denouncements.entrySet().iterator(); it.hasNext(); )
        {
            final Denouncement d = it.next().getValue();
            if (day >= d.until || Grievances.alive(state, d.from) == null || Grievances.alive(state, d.to) == null)
            {
                it.remove();
                if (day >= d.until)
                {
                    state.log(new LedgerEntry(day, d.from, d.to, "colonynations.overhaul.log.denounce_ended",
                        List.of(Ledger.nation(d.from), Ledger.nation(d.to))), ledgerCap);
                    rec.news.add(new News(Kind.ENDED, d.from, d.to));
                }
                continue;
            }
            if (!d.formalWar && day - d.day >= FORMAL_WAR_DAYS && content.casusBelli.containsKey(FORMAL_WAR))
            {
                final Grievance g = Wars.addGrievance(state, content, d.from, d.to, FORMAL_WAR, day);
                if (g != null)
                {
                    g.until = Math.min(g.until, d.until);
                    d.formalWar = true;
                    state.log(new LedgerEntry(day, d.from, d.to, "colonynations.overhaul.log.formal_war",
                        List.of(Ledger.nation(d.from), Ledger.nation(d.to))), ledgerCap);
                    rec.news.add(new News(Kind.FORMAL_WAR, d.from, d.to));
                }
            }
        }
        rec.lastDenounced.entrySet().removeIf(e -> day - e.getValue() > AI_COOLDOWN);
    }

    /**
     * The faction the AI faction {@code n} denounces today, or null (design 8.8): the one it holds the largest grievance
     * against, at least {@link #AI_GRIEVANCE}, that it may denounce and has not denounced in the last {@link #AI_COOLDOWN}
     * days; none while it already denounces someone.
     */
    public static String aiTarget(final WorldState state, final Content content, final Nation n, final long day)
    {
        if (n == null || !n.isAi() || n.ended())
        {
            return null;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        for (final Denouncement d : rec.denouncements.values())
        {
            if (n.id.equals(d.from) && d.running(day))
            {
                return null;
            }
        }
        String best = null;
        double most = AI_GRIEVANCE;
        for (final GrievanceScore g : rec.grievances.values())
        {
            if (!n.id.equals(g.holder) || g.value < most)
            {
                continue;
            }
            final Long last = rec.lastDenounced.get(key(n.id, g.target));
            if (last != null && day - last < AI_COOLDOWN || check(state, content, n.id, g.target, day) != Verdict.OK)
            {
                continue;
            }
            best = g.target;
            most = g.value;
        }
        return best;
    }
}
