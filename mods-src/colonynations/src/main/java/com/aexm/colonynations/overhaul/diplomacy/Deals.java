package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.AgendaDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The deal screen's rules (spec 10 section 6.5; docs/overhaul/design.md 8.7 and 8.11), Phase 5 part 3a. Pure.
 * <ul>
 *   <li>Willingness: U' = U + V_pay, where U is 01's evaluator result for the treaty (which already holds part 1's
 *       V_rel - V_griev and, through opinion, the leader's agenda opinions) and V_pay = emeralds offered x v
 *       ({@link Settings#emeraldUtility}). W = clamp(50 + 2.5 x U', 0, 100); the AI accepts when U' &gt;= 0.</li>
 *   <li>The bar's reasons: U split into its terms ({@link Term}); the agenda terms are taken out of V_relation
 *       (0.25 x the leader's agenda opinions), so nothing is counted twice.</li>
 *   <li>Counter-offer: refused with a soft reason, the AI asks for X = payment + ceil(-U' / v) emeralds when X is at most
 *       {@link Settings#maxPayment} and within the proposer's means (an AI's funds; a player's faction owes it as a due,
 *       so only while the Emerald Economy is on). A counter-offer is no refusal: no cooldown; it holds
 *       {@link Settings#counterDays} days and is re-judged when accepted.</li>
 *   <li>Payment at signing: {@code Treasury.pay} from the proposer to the AI's treasury (an AI pays now, a player's
 *       faction owes a due, Emerald Economy design 2.5), category GIFT.</li>
 *   <li>AI to AI: a refused AI proposer pays the counter-offer itself when it costs at most half its own gain and a
 *       quarter of its funds ({@link #aiOffer}).</li>
 * </ul>
 * 01's deals have one treaty each, so the spec's "drop the term with the most negative value" has nothing to drop: the
 * AI asks for emeralds or refuses with its largest reason (D-V107).
 */
public final class Deals
{
    public record Settings(boolean deals, double emeraldUtility, int maxPayment, boolean aiPayments, int counterDays)
    {
        public static Settings off()
        {
            return new Settings(false, 0.25, 100, true, 10);
        }

        public static Settings defaults()
        {
            return new Settings(true, 0.25, 100, true, 10);
        }

        public boolean any()
        {
            return deals;
        }

        /** Payments can be part of a deal. */
        public boolean payments()
        {
            return deals && emeraldUtility > 0 && maxPayment > 0;
        }
    }

    public static volatile Settings settings = Settings.off();

    /** The bar: W = MID + SCALE x U'. */
    public static final double MID = 50;
    public static final double SCALE = 2.5;
    /** The agenda terms' share of V_relation: 01's V_relation weighs each opinion point 0.25. */
    public static final double AGENDA_WEIGHT = 0.25;
    /** Payments the deal page offers (those up to {@link Settings#maxPayment}). */
    public static final int[] OFFERS = {5, 10, 25, 50, 100};
    /** An AI proposer pays at most this share of its own gain (its utility for the treaty) ... */
    public static final double AI_KEEPS = 0.5;
    /** ... and at most this share of its funds. */
    public static final double AI_FUNDS_SHARE = 0.25;
    public static final int BAR = 10;
    public static final String LOG_PAID = "colonynations.overhaul.deal.log.paid";
    public static final String LOG_COUNTER = "colonynations.overhaul.deal.log.counter";

    public enum Verdict
    {
        ACCEPT,
        COUNTER,
        REFUSE
    }

    /** One reason on the bar. */
    public enum Term
    {
        /** The treaty itself for this leader: its factors, goals, strategies, faith (01, 02, 04, 07). */
        TERMS,
        /** Opinion and trust, without the agenda opinions. */
        RELATION,
        /** The leader's public agenda (part 2a). */
        AGENDA,
        /** The leader's hidden agenda (part 2a). */
        SECRET,
        /** The leader's neediest resource. */
        NEEDS,
        /** The treaty's risk with this partner. */
        RISK,
        /** The government's acceptance threshold. */
        BAR,
        /** The proposer's Reliability (part 1). */
        RELIABILITY,
        /** The leader's grievances against the proposer (part 1). */
        GRIEVANCE,
        /** Emeralds offered. */
        PAYMENT,
        /** Shown in place of the terms the viewer cannot see. */
        OTHER;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }

        public String key()
        {
            return "colonynations.overhaul.deal.term." + id();
        }
    }

    public record Part(Term term, double value)
    {
    }

    /**
     * How the AI judges a deal. {@code ask} is the whole payment it asks for (COUNTER); {@code reason} is 01's reason
     * (ACCEPTED, a soft one, or the hard rule that refuses); {@code worst} the most negative term (null when none).
     */
    public record Deal(Verdict verdict, double utility, int willingness, List<Part> parts, int ask, ProposalEvaluator.Reason reason, Term worst)
    {
        public boolean accepted()
        {
            return verdict == Verdict.ACCEPT;
        }

        /** The {@code n} terms that weigh most, largest first; zero terms left out. */
        public List<Part> top(final int n)
        {
            return parts.stream().filter(p -> Math.abs(p.value()) >= 0.005)
                .sorted(Comparator.comparingDouble((Part p) -> -Math.abs(p.value()))).limit(n).toList();
        }
    }

    /** A counter-offer the AI made (saved): it signs {@code treaty} with {@code proposer} for {@code ask} emeralds. */
    public static final class Counter
    {
        public String proposer;
        public String ai;
        public String treaty;
        public int ask;
        /** Colony Nations day it was made. */
        public long day;

        public Counter()
        {
        }

        Counter(final String proposer, final String ai, final String treaty, final int ask, final long day)
        {
            this.proposer = proposer;
            this.ai = ai;
            this.treaty = treaty;
            this.ask = ask;
            this.day = day;
        }

        /** Days left on Colony Nations day {@code day} (0 = the last day). */
        public long daysLeft(final long day)
        {
            return this.day + settings.counterDays() - day;
        }
    }

    private Deals()
    {
    }

    // ------------------------------------------------------------------------------------------------ the bar

    /** W = clamp(50 + 2.5 x U', 0, 100), whole points. */
    public static int willingness(final double utility)
    {
        if (!Double.isFinite(utility))
        {
            return 0;
        }
        return (int) Math.round(Math.max(0, Math.min(100, MID + SCALE * utility)));
    }

    /** V_pay of {@code emeralds}: emeralds x v while payments are on. */
    public static double payValue(final int emeralds)
    {
        final Settings s = settings;
        return s.payments() && emeralds > 0 ? emeralds * s.emeraldUtility() : 0;
    }

    /** A ten-cell text bar of {@code willingness} (0..100). */
    public static String bar(final int willingness)
    {
        final int full = Math.max(0, Math.min(BAR, Math.round(willingness / 10f)));
        return "█".repeat(full) + "░".repeat(BAR - full);
    }

    /** The proposer can pay in a deal: an AI from its treasury; a player's faction as a due, while the Emerald Economy is on. */
    public static boolean canPay(final Nation proposer)
    {
        return proposer != null && settings.payments() && (proposer.isAi() || EconomySettings.get().enabled());
    }

    /** What the proposer could pay now: an AI's funds; a player's faction is limited by {@link Settings#maxPayment} alone (a due). */
    public static double means(final WorldState state, final Nation proposer, final long day)
    {
        return proposer.isAi() ? Treasury.funds(state, proposer, day) : Double.MAX_VALUE;
    }

    /**
     * The terms of {@code res} (how {@code ai} values the treaty from {@code proposer}, 01's evaluator with part 1's
     * terms) plus a payment of {@code payment} emeralds. They add up to U' (to rounding).
     */
    public static List<Part> parts(final WorldState state, final Content content, final Nation ai, final Nation proposer,
                                   final ProposalEvaluator.Result res, final int payment)
    {
        final List<Part> out = new ArrayList<>();
        final DiplomacyRules.Settings d = DiplomacyRules.settings;
        final double rel = d.reliability() ? Reliability.value(Reliability.of(state, proposer.id)) : 0;
        final double griev = d.grievances() ? Grievances.valueTerm(state, ai.id, proposer.id) : 0;
        double pub = 0;
        double secret = 0;
        if (Visibility.settings.agendas() && ai.isAi())
        {
            final Relation r = state.relation(ai.id, proposer.id);
            final AgendaDef p = Agendas.publicOf(content, ai);
            final AgendaDef h = Agendas.hiddenOf(content, ai);
            pub = p == null ? 0 : AGENDA_WEIGHT * Agendas.value(r, p.id, ai.id);
            secret = h == null ? 0 : AGENDA_WEIGHT * Agendas.value(r, h.id, ai.id);
        }
        out.add(new Part(Term.TERMS, round(res.terms() - rel + griev)));
        out.add(new Part(Term.RELATION, round(res.relation() - pub - secret)));
        out.add(new Part(Term.AGENDA, round(pub)));
        out.add(new Part(Term.SECRET, round(secret)));
        out.add(new Part(Term.NEEDS, round(res.needs())));
        out.add(new Part(Term.RISK, round(-res.risk())));
        out.add(new Part(Term.BAR, round(-res.threshold())));
        out.add(new Part(Term.RELIABILITY, round(rel)));
        out.add(new Part(Term.GRIEVANCE, round(-griev)));
        out.add(new Part(Term.PAYMENT, round(canPay(proposer) ? payValue(payment) : 0)));
        return out;
    }

    /**
     * How {@code ai} answers {@code proposer}'s deal: {@code res} (01's evaluator, {@code Diplomacy.evaluate}) plus
     * {@code payment} emeralds. Null while the deal rules are off (01 answers alone).
     */
    public static Deal judge(final WorldState state, final Content content, final Nation ai, final Nation proposer,
                             final ProposalEvaluator.Result res, final int payment, final long day)
    {
        return judge(state, content, ai, proposer, res, payment, 1, day);
    }

    /**
     * Same, with {@code payment} emeralds paid {@code installments} times, one every {@link Pacts#EVERY} days (part 3b2,
     * design 8.13), counted as {@link Pacts#equivalent} emeralds now. One payment while recurring payments are off or the
     * total is above the cap. A counter-offer asks one payment now on top of that.
     */
    public static Deal judge(final WorldState state, final Content content, final Nation ai, final Nation proposer,
                             final ProposalEvaluator.Result res, final int payment, final int installments, final long day)
    {
        final int n = installments(payment, installments);
        return judgeNow(state, content, ai, proposer, res, n > 1 ? Pacts.equivalent(payment, n) : payment, day);
    }

    /**
     * How many installments a deal with {@code payment} emeralds per installment really uses: {@code installments} when
     * recurring payments are on, there is more than one and their sum stays within {@link Settings#maxPayment()}; else 1.
     */
    public static int installments(final int payment, final int installments)
    {
        return installments > 1 && payment > 0 && Pacts.recurring() && (long) payment * installments <= settings.maxPayment() ? installments : 1;
    }

    private static Deal judgeNow(final WorldState state, final Content content, final Nation ai, final Nation proposer,
                                 final ProposalEvaluator.Result res, final int payment, final long day)
    {
        final Settings s = settings;
        if (!s.any() || ai == null || proposer == null || res == null)
        {
            return null;
        }
        if (ProposalEvaluator.hard(res.reason()))
        {
            return new Deal(Verdict.REFUSE, res.utility(), 0, List.of(), 0, res.reason(), null);
        }
        final boolean pays = canPay(proposer);
        final int offered = pays ? Math.max(0, payment) : 0;
        final List<Part> parts = parts(state, content, ai, proposer, res, offered);
        final double u = round(res.utility() + payValue(offered));
        final int w = willingness(u);
        if (u >= 0)
        {
            return new Deal(Verdict.ACCEPT, u, w, parts, offered, ProposalEvaluator.Reason.ACCEPTED, worst(parts));
        }
        final ProposalEvaluator.Reason reason = res.accepted() ? ProposalEvaluator.Reason.LOW_VALUE : res.reason();
        if (pays)
        {
            final int ask = offered + (int) Math.ceil(-u / s.emeraldUtility() - 1e-9);
            if (ask <= s.maxPayment() && ask <= means(state, proposer, day))
            {
                return new Deal(Verdict.COUNTER, u, w, parts, ask, reason, worst(parts));
            }
        }
        return new Deal(Verdict.REFUSE, u, w, parts, 0, reason, worst(parts));
    }

    private static Term worst(final List<Part> parts)
    {
        Part w = null;
        for (final Part p : parts)
        {
            if (p.value() < 0 && (w == null || p.value() < w.value()))
            {
                w = p;
            }
        }
        return w == null ? null : w.term();
    }

    // ------------------------------------------------------------------------------------------------ signing

    /**
     * After {@code proposer} and {@code ai} signed {@code treaty}: {@code payment} emeralds go to the AI's treasury (an AI
     * pays now; a player's faction owes a due) and the pair's counter-offer for it ends. Returns what was paid or owed.
     */
    public static double signed(final WorldState state, final Nation proposer, final Nation ai, final String treaty, final int payment,
                                final long day, final int ledgerCap)
    {
        clear(state, proposer.id, ai.id, treaty);
        if (payment <= 0 || !canPay(proposer))
        {
            return 0;
        }
        final double paid = Treasury.pay(state, proposer, Account.faction(ai.id), payment, day, Category.GIFT);
        final double booked = proposer.isAi() ? paid : payment;
        state.log(new LedgerEntry(day, proposer.id, ai.id, LOG_PAID, List.of(Ledger.nation(proposer.id), Ledger.nation(ai.id),
            String.valueOf(Math.round(booked)), Ledger.treaty(treaty))), ledgerCap);
        return booked;
    }

    /** Saves the AI's counter-offer (replacing an older one for the same treaty) and logs it. */
    public static Counter counter(final WorldState state, final String proposer, final String ai, final String treaty, final int ask,
                                  final long day, final int ledgerCap)
    {
        clear(state, proposer, ai, treaty);
        final Counter c = new Counter(proposer, ai, treaty, ask, day);
        state.overhaul.diplomacy.counters.add(c);
        state.log(new LedgerEntry(day, ai, proposer, LOG_COUNTER, List.of(Ledger.nation(ai), Ledger.treaty(treaty), String.valueOf(ask))),
            ledgerCap);
        return c;
    }

    /** The counter-offer {@code ai} made {@code proposer} for {@code treaty} that still holds on Colony Nations day {@code day}, or null. */
    public static Counter counterOf(final WorldState state, final String proposer, final String ai, final String treaty, final long day)
    {
        if (!settings.any())
        {
            return null;
        }
        for (final Counter c : state.overhaul.diplomacy.counters)
        {
            if (c.proposer.equals(proposer) && c.ai.equals(ai) && c.treaty.equals(treaty) && c.daysLeft(day) >= 0 && c.day <= day)
            {
                return c;
            }
        }
        return null;
    }

    /** The counter-offers {@code ai} made {@code proposer} that still hold. */
    public static List<Counter> counters(final WorldState state, final String proposer, final String ai, final long day)
    {
        final List<Counter> out = new ArrayList<>();
        if (!settings.any())
        {
            return out;
        }
        for (final Counter c : state.overhaul.diplomacy.counters)
        {
            if (c.proposer.equals(proposer) && c.ai.equals(ai) && c.daysLeft(day) >= 0 && c.day <= day)
            {
                out.add(c);
            }
        }
        return out;
    }

    static void clear(final WorldState state, final String proposer, final String ai, final String treaty)
    {
        state.overhaul.diplomacy.counters.removeIf(c -> c.proposer.equals(proposer) && c.ai.equals(ai) && c.treaty.equals(treaty));
    }

    /** Drops counter-offers that lapsed or whose factions are gone (the daily run). Returns how many. */
    public static int prune(final WorldState state, final long day)
    {
        final int before = state.overhaul.diplomacy.counters.size();
        state.overhaul.diplomacy.counters.removeIf(c -> c.daysLeft(day) < 0 || gone(state, c.proposer) || gone(state, c.ai));
        return before - state.overhaul.diplomacy.counters.size();
    }

    private static boolean gone(final WorldState state, final String id)
    {
        final Nation n = state.nation(id);
        return n == null || n.ended();
    }

    // ------------------------------------------------------------------------------------------------ AI to AI

    /**
     * What AI proposer {@code proposer} pays to have its refused proposal signed after all: the counter-offer
     * ({@code answer} is the other side's judgement without payment), when it is at most {@link Settings#maxPayment},
     * costs at most {@link #AI_KEEPS} of {@code ownUtility} (its own gain, valued at v per emerald) and at most
     * {@link #AI_FUNDS_SHARE} of its funds. 0 = no payment.
     */
    public static int aiOffer(final WorldState state, final Nation proposer, final ProposalEvaluator.Result answer, final double ownUtility,
                              final long day)
    {
        final Settings s = settings;
        if (!s.payments() || !s.aiPayments() || proposer == null || !proposer.isAi() || answer == null || answer.accepted()
            || ProposalEvaluator.hard(answer.reason()))
        {
            return 0;
        }
        final int ask = (int) Math.ceil(-answer.utility() / s.emeraldUtility() - 1e-9);
        if (ask <= 0 || ask > s.maxPayment() || ask * s.emeraldUtility() > ownUtility * AI_KEEPS
            || ask > Treasury.funds(state, proposer, day) * AI_FUNDS_SHARE)
        {
            return 0;
        }
        return ask;
    }

    private static double round(final double v)
    {
        return Math.round(v * 100) / 100.0;
    }
}
