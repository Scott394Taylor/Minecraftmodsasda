package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.war.War;

import java.util.Set;

/**
 * Where spec 10 Phase 5's Reliability, grievances, declared friendship and denouncement (docs/overhaul/design.md 8.3 to
 * 8.5 and 8.8) reach into 01's treaties and wars, so each call site in 01 is one line. Pure. With the module off
 * ({@link Settings#off()}, the value until the server reads the config, so 01's own tests and soaks are unchanged) every
 * hook does nothing, every term is 0 and every refusal null.
 */
public final class DiplomacyRules
{
    /**
     * Server config {@code overhaul.diplomacy}: Reliability, grievances, declared friendship with denouncement, the days a
     * break counts as early, the days a denouncement runs, and whether AI factions denounce.
     */
    public record Settings(boolean reliability, boolean grievances, boolean friendship, int earlyBreakDays, int denounceDays,
                           boolean aiDenounces)
    {
        public static Settings off()
        {
            return new Settings(false, false, false, 20, 30, true);
        }

        public static Settings defaults()
        {
            return new Settings(true, true, true, 20, 30, true);
        }

        public boolean any()
        {
            return reliability || grievances || friendship;
        }
    }

    public static volatile Settings settings = Settings.off();

    /** The declared friendship treaty (data {@code treaties/declared_friendship.json}, {@code system} {@value #SYSTEM}). */
    public static final String FRIENDSHIP = "declared_friendship";
    public static final String SYSTEM = "friendship";
    /** An alliance needs a friendship running or held within this many days (design 8.5). */
    public static final int FRIENDSHIP_MEMORY_DAYS = 30;
    /** The alliances that need a friendship and that no AI faction signs with an Oath-breaker (design 8.3, 8.5). */
    public static final Set<String> ALLIANCES = Set.of("alliance", "defensive_pact");

    private DiplomacyRules()
    {
    }

    /** The module system {@code system} (a treaty's {@code TreatyDef.system}) runs now. */
    public static boolean offers(final String system)
    {
        return SYSTEM.equals(system) && settings.friendship() || Alliances.offers(system);
    }

    // ------------------------------------------------------------------------------------------------ 01's treaties

    /**
     * 01's {@code Treaties.breakTreaty}: {@code breaker} broke {@code t}. Counted once a day per pair (a war declaration
     * breaks every treaty between the two at once): Reliability -15 (-25 within {@code earlyBreakDays} of signing), none
     * when the breaker holds a grievance of 60 or more against the other (design 8.4); the other side gets the grievance
     * {@code treaty_break} (30, x 1.5 early).
     */
    public static void treatyBroken(final WorldState state, final Content content, final Treaty t, final String breaker, final long day)
    {
        final Settings s = settings;
        if (!s.any() || t == null || breaker == null)
        {
            return;
        }
        final String other = breaker.equals(t.a) ? t.b : t.a;
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final String pair = breaker + ">" + other;
        final Long last = rec.breaks.get(pair);
        if (last != null && last == day)
        {
            return;
        }
        rec.breaks.put(pair, day);
        rec.breaks.entrySet().removeIf(e -> e.getValue() < day);
        final boolean early = day - t.signedDay < s.earlyBreakDays();
        if (s.reliability() && !victim(state, breaker, other))
        {
            Reliability.change(state, breaker, -(early ? Reliability.EARLY_BREAK : Reliability.BREAK));
        }
        if (s.grievances())
        {
            Grievances.add(state, content, other, breaker, Grievances.TREATY_BREAK, early, day);
        }
    }

    /** 01's {@code Treaties.kept} (a treaty ran to its end or was renewed): both sides +2 Reliability. */
    public static void treatyKept(final WorldState state, final Treaty t)
    {
        if (!settings.reliability() || t == null)
        {
            return;
        }
        Reliability.change(state, t.a, Reliability.KEPT);
        Reliability.change(state, t.b, Reliability.KEPT);
    }

    // ------------------------------------------------------------------------------------------------ 01's wars

    /**
     * 01's {@code Wars.declare}: {@code a} declared war on {@code d} with casus belli {@code cb} (null = none). Reliability
     * -20 within 30 days after the last peace between them, -25 for a surprise war (no casus belli and no notice: a
     * denouncement of at least 10 days, design 8.3), neither for a victim holding G &gt;= 60; {@code d} gets the grievance
     * {@code war} (30) or {@code surprise_war} (60).
     */
    public static void warDeclared(final WorldState state, final Content content, final String a, final String d, final String cb,
                                   final long day)
    {
        final Settings s = settings;
        if (!s.any() || a == null || d == null)
        {
            return;
        }
        final boolean surprise = surprise(state, a, d, cb, day);
        if (s.reliability() && !victim(state, a, d))
        {
            final long peace = lastPeace(state, a, d);
            if (peace >= 0 && day - peace <= Reliability.PEACE_DAYS)
            {
                Reliability.change(state, a, -Reliability.WAR_AFTER_PEACE);
            }
            if (surprise)
            {
                Reliability.change(state, a, -Reliability.SURPRISE_WAR);
            }
        }
        if (s.grievances())
        {
            Grievances.add(state, content, d, a, surprise ? Grievances.SURPRISE_WAR : Grievances.WAR, false, day);
        }
    }

    /** A war {@code a} declares on {@code d} with {@code cb} would be a surprise war (design 8.3). */
    public static boolean surprise(final WorldState state, final String a, final String d, final String cb, final long day)
    {
        return cb == null && !(settings.friendship() && Denouncements.notice(state, a, d, day));
    }

    /** The day the last war between the two ended (kept by 01 for 120 days), or -1. */
    public static long lastPeace(final WorldState state, final String x, final String y)
    {
        long out = -1;
        for (final War w : state.wars)
        {
            if (!w.running() && w.between(x, y))
            {
                out = Math.max(out, w.endDay);
            }
        }
        return out;
    }

    /** 01's ultimatum or demand by {@code id} (design 8.3): Reliability -5. */
    public static void threat(final WorldState state, final String id)
    {
        if (settings.reliability())
        {
            Reliability.change(state, id, -Reliability.THREAT);
        }
    }

    /**
     * 01's {@code Wars.review}, after an AI faction chose to go to war on {@code d} with {@code cb}: true when it holds back
     * this time (design 8.8). With declared friendship and denouncement on, an AI faction without a casus belli first
     * denounces the target (when {@code aiDenounces} and the denouncement is allowed) and waits until the denouncement is
     * {@link Denouncements#FORMAL_WAR_DAYS} days old, so its war is no surprise war and it holds the casus belli formal
     * war by then.
     */
    public static boolean aiHoldsBack(final WorldState state, final Content content, final Nation n, final Nation d, final String cb,
                                      final long day, final int ledgerCap)
    {
        final Settings s = settings;
        if (!s.friendship() || cb != null || n == null || d == null || !n.isAi())
        {
            return false;
        }
        final Denouncement running = Denouncements.running(state, n.id, d.id, day);
        if (running != null)
        {
            return day - running.day < Denouncements.FORMAL_WAR_DAYS;
        }
        return s.aiDenounces() && Denouncements.denounce(state, content, n.id, d.id, day, ledgerCap) == Denouncements.Verdict.OK;
    }

    /** Declared friends: neither may denounce or declare war on the other (01's {@code Wars.check} reason "friends"). */
    public static boolean friends(final WorldState state, final Content content, final String x, final String y, final long day)
    {
        return settings.friendship() && x != null && y != null && Treaties.covers(state, content, x, y, FRIENDSHIP, day);
    }

    /** A friendship runs between the two, or ran within the last 30 days (design 8.5: needed for an alliance). */
    public static boolean friendshipHeld(final WorldState state, final Content content, final String x, final String y, final long day)
    {
        if (friends(state, content, x, y, day))
        {
            return true;
        }
        final Long last = state.overhaul.diplomacy.friendships.get(Relation.key(x, y));
        return last != null && day - last <= FRIENDSHIP_MEMORY_DAYS;
    }

    // ------------------------------------------------------------------------------------------------ 01's deals

    /**
     * Added to {@code evaluator}'s value of a deal with {@code other} (01's {@code Diplomacy.evaluate} and
     * {@code AiDiplomacy.value}, design 8.7): V_rel = 0.3 x (R_other - 50) minus V_griev = 0.3 x G(evaluator &lt;- other).
     */
    public static double treatyValue(final WorldState state, final Nation evaluator, final Nation other)
    {
        final Settings s = settings;
        if (!s.any() || evaluator == null || other == null)
        {
            return 0;
        }
        double v = 0;
        if (s.reliability())
        {
            v += Reliability.value(Reliability.of(state, other.id));
        }
        if (s.grievances())
        {
            v -= Grievances.valueTerm(state, evaluator.id, other.id);
        }
        return v;
    }

    /**
     * A hard refusal of a new {@code def} between {@code evaluator} and {@code other}, or null (design 8.3, 8.5): no
     * alliance or defensive pact with an Oath-breaker, nor without a friendship held; no open borders and no friendship
     * while either denounces the other. Never for a renewal ({@code renewing}): a running treaty is judged on its value
     * alone, so an AI faction never breaks one because of these rules (01 breaks a treaty whose value falls below -10).
     */
    public static ProposalEvaluator.Reason refusal(final WorldState state, final Content content, final Nation evaluator, final Nation other,
                                                   final TreatyDef def, final long day, final boolean renewing)
    {
        final Settings s = settings;
        if (!s.any() || renewing || def == null || evaluator == null || other == null)
        {
            return null;
        }
        final boolean alliance = ALLIANCES.contains(def.id);
        if (alliance && s.reliability() && Reliability.level(Reliability.of(state, other.id)) == Reliability.Level.OATH_BREAKER)
        {
            return ProposalEvaluator.Reason.UNRELIABLE;
        }
        if (alliance && s.friendship() && !friendshipHeld(state, content, evaluator.id, other.id, day))
        {
            return ProposalEvaluator.Reason.NEEDS_FRIENDSHIP;
        }
        if (s.friendship() && (Denouncements.OPEN_BORDERS.equals(def.id) || FRIENDSHIP.equals(def.id))
            && Denouncements.between(state, evaluator.id, other.id, day))
        {
            return ProposalEvaluator.Reason.DENOUNCED;
        }
        return null;
    }

    private static boolean victim(final WorldState state, final String holder, final String target)
    {
        return settings.grievances() && Grievances.value(state, holder, target) >= Grievances.CASUS_BELLI_AT;
    }
}
