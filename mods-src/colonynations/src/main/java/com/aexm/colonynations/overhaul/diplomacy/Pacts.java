package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Spec 10 section 6.5, Phase 5 part 3b2 (docs/overhaul/design.md 8.13): recurring payments, a client state sharing its
 * master's relations, and War Coordination. Pure; every query is neutral while its switch is off. These are this
 * project's own game rules.
 * <ul>
 *   <li><b>Recurring payments</b>: a deal may carry {@value #INSTALLMENTS} payments of A emeralds, one every
 *       {@value #EVERY} days, instead of one payment now. The payee values them at {@value #RECURRING_WEIGHT} of their
 *       total (later money is worth less to it). Saved as {@link Plan}s; a plan ends with its treaty.</li>
 *   <li><b>Client states</b>: a vassal treaty's client takes half of its master's opinion of every faction both know,
 *       as one opinion modifier per relation. (01's vassal treaty already includes an alliance, so an AI client already
 *       joins its master's wars.)</li>
 *   <li><b>War Coordination</b>: a war's attacker or defender asks the allies on its side (the war's ally lists) for
 *       help against one enemy town. An AI ally accepts while its opinion of the asker is 0 or more and the asker's
 *       Reliability is Fair or better. In that side's next engagement the allies who accepted add their full strength
 *       instead of half, and an AI attacker's siege goes for the named town while it is free. The request is then used;
 *       unused, it lapses after {@value #REQUEST_DAYS} days. An AI side that is behind asks by itself.</li>
 * </ul>
 */
public final class Pacts
{
    /** Server config {@code overhaul.diplomacy}: client relations, war coordination, recurring payments. */
    public record Settings(boolean clients, boolean coordination, boolean recurring)
    {
        public static Settings off()
        {
            return new Settings(false, false, false);
        }

        public static Settings defaults()
        {
            return new Settings(true, true, true);
        }

        public boolean any()
        {
            return clients || coordination || recurring;
        }
    }

    public static volatile Settings settings = Settings.off();

    public static final int INSTALLMENTS = 5;
    public static final int EVERY = 10;
    public static final double RECURRING_WEIGHT = 0.8;
    public static final double CLIENT_SHARE = 0.5;
    public static final int REQUEST_DAYS = 10;
    public static final String MASTER_REASON = "colonynations.overhaul.modifier.master";
    public static final String LOG_INSTALMENT = "colonynations.overhaul.pact.log.instalment";
    public static final String LOG_REQUEST = "colonynations.overhaul.pact.log.request";

    /** A recurring payment of a signed treaty (saved in {@code DiplomacyRecord.plans}). */
    public static final class Plan
    {
        public String payer;
        public String payee;
        public String treaty;
        public int amount;
        public int left;
        public long next;

        public Plan()
        {
        }

        public Plan(final String payer, final String payee, final String treaty, final int amount, final int left, final long next)
        {
            this.payer = payer;
            this.payee = payee;
            this.treaty = treaty;
            this.amount = amount;
            this.left = left;
            this.next = next;
        }

        public boolean valid()
        {
            return payer != null && payee != null && treaty != null && !payer.equals(payee) && amount > 0 && left > 0;
        }
    }

    /** A request for help in a war (saved in {@code DiplomacyRecord.help}). */
    public static final class Request
    {
        public String war;
        public String from;
        public String target;
        public long day;
        public List<String> accepted = new ArrayList<>();
        public List<String> refused = new ArrayList<>();
        /** Spent by one engagement; kept until {@link #REQUEST_DAYS} have passed so a side asks at most once in that time. */
        public boolean used;

        public Request()
        {
        }

        public boolean valid()
        {
            return war != null && from != null && target != null && day >= 0;
        }

        public void repair()
        {
            if (accepted == null) accepted = new ArrayList<>();
            if (refused == null) refused = new ArrayList<>();
            accepted.removeIf(java.util.Objects::isNull);
            refused.removeIf(java.util.Objects::isNull);
        }
    }

    /** Extra strength for each side of one engagement and the attacker's siege target, from used requests. */
    public record Boost(double attacker, double defender, String target)
    {
        public static final Boost NONE = new Boost(0, 0, null);
    }

    private Pacts()
    {
    }

    // ------------------------------------------------------------------------------------------------ recurring payments

    /** Recurring payments are offered (with the deal rules' payments). */
    public static boolean recurring()
    {
        return settings.recurring() && Deals.settings.payments();
    }

    /** What {@code amount} emeralds every {@value #EVERY} days for {@code installments} payments is worth to the payee, in emeralds. */
    public static double worth(final int amount, final int installments)
    {
        return installments <= 1 ? Math.max(0, amount) : Math.max(0, amount) * (double) installments * RECURRING_WEIGHT;
    }

    /** The emeralds a plan of {@code amount} x {@code installments} counts as now (whole emeralds, rounded down). */
    public static int equivalent(final int amount, final int installments)
    {
        return (int) Math.floor(worth(amount, installments) + 1e-9);
    }

    /** Starts a plan after a signing: the first payment is due today, then every {@value #EVERY} days. */
    public static Plan start(final WorldState state, final Nation payer, final Nation payee, final String treaty, final int amount, final long day)
    {
        if (!recurring() || payer == null || payee == null || amount <= 0)
        {
            return null;
        }
        final Plan p = new Plan(payer.id, payee.id, treaty, amount, INSTALLMENTS, day);
        state.overhaul.diplomacy.plans.add(p);
        return p;
    }

    /**
     * Pays every due instalment (Colony Nations day {@code day}): an AI pays from its treasury now, a player's faction owes a
     * due. A plan ends when paid out, when its treaty no longer runs between the two, or when a side ended. Returns the
     * number of instalments paid or owed.
     */
    public static int payDue(final WorldState state, final long day, final int ledgerCap)
    {
        if (!recurring())
        {
            return 0;
        }
        int count = 0;
        final List<Plan> plans = state.overhaul.diplomacy.plans;
        for (final Plan p : new ArrayList<>(plans))
        {
            final Nation payer = state.nation(p.payer);
            final Nation payee = state.nation(p.payee);
            if (payer == null || payee == null || payer.ended() || payee.ended() || !running(state, p, day))
            {
                plans.remove(p);
                continue;
            }
            while (p.left > 0 && p.next <= day)
            {
                final double paid = Treasury.pay(state, payer, Account.faction(payee.id), p.amount, day, Category.GIFT);
                final double booked = payer.isAi() ? paid : p.amount;
                state.log(new LedgerEntry(day, payer.id, payee.id, LOG_INSTALMENT, List.of(Ledger.nation(payer.id), Ledger.nation(payee.id),
                    String.valueOf(Math.round(booked)), Ledger.treaty(p.treaty), String.valueOf(p.left - 1))), ledgerCap);
                p.left--;
                p.next += EVERY;
                count++;
            }
            if (p.left <= 0)
            {
                plans.remove(p);
            }
        }
        return count;
    }

    private static boolean running(final WorldState state, final Plan p, final long day)
    {
        for (final Treaty t : Treaties.between(state, p.payer, p.payee, day))
        {
            if (p.treaty.equals(t.type))
            {
                return true;
            }
        }
        return false;
    }

    /** The plans {@code faction} pays or receives. */
    public static List<Plan> plans(final WorldState state, final String faction)
    {
        final List<Plan> out = new ArrayList<>();
        for (final Plan p : state.overhaul.diplomacy.plans)
        {
            if (p.payer.equals(faction) || p.payee.equals(faction))
            {
                out.add(p);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ client states

    /**
     * Once a day: every client of a running vassal treaty takes {@value #CLIENT_SHARE} of its master's opinion (without the
     * master's own share of its master) of each faction both have met, as modifier {@value #MASTER_REASON}; modifiers
     * without a master are removed. Returns how many relations carry one.
     */
    public static int clients(final WorldState state, final long day)
    {
        final java.util.Map<String, Double> wanted = new java.util.LinkedHashMap<>();
        if (settings.clients())
        {
            for (final Treaty t : state.treaties)
            {
                if (!"vassal_treaty".equals(t.type) || t.lord == null || !Treaties.running(t, day) || !t.involves(t.lord))
                {
                    continue;
                }
                final String master = t.lord;
                final String client = t.other(master);
                final Nation c = state.nation(client);
                if (c == null || c.ended())
                {
                    continue;
                }
                for (final Relation r : state.relations.values())
                {
                    if (!r.a.equals(master) && !r.b.equals(master))
                    {
                        continue;
                    }
                    final String x = r.other(master);
                    if (x.equals(client) || state.relation(client, x) == null)
                    {
                        continue;
                    }
                    final OpinionModifier own = modifier(r);
                    final double opinion = Relations.opinion(r, day) - (own == null ? 0 : own.amount);
                    wanted.merge(Relation.key(client, x), CLIENT_SHARE * opinion, Double::sum);
                }
            }
        }
        int count = 0;
        for (final Relation r : state.relations.values())
        {
            final Double want = wanted.get(r.key());
            final OpinionModifier m = modifier(r);
            if (want == null || Math.abs(want) < 0.01)
            {
                if (m != null)
                {
                    r.modifiers.remove(m);
                }
                continue;
            }
            final double value = MathUtil.round2(MathUtil.clamp(want, -50, 50));
            if (m == null)
            {
                r.modifiers.add(new OpinionModifier(MASTER_REASON, value, 0, -1, OpinionModifier.Mode.FIXED));
            }
            else
            {
                m.amount = value;
            }
            count++;
        }
        return count;
    }

    /** The relation's master-share modifier, or null. */
    public static OpinionModifier modifier(final Relation r)
    {
        for (final OpinionModifier m : r.modifiers)
        {
            if (MASTER_REASON.equals(m.reason))
            {
                return m;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ war coordination

    /** The allies on {@code from}'s side of {@code w} (its ally list), or an empty list. */
    public static List<String> side(final War w, final String from)
    {
        return from.equals(w.attacker) ? w.attackerAllies : from.equals(w.defender) ? w.defenderAllies : List.of();
    }

    /** The open request of {@code from} in {@code w}, or null. */
    public static Request request(final WorldState state, final War w, final String from)
    {
        for (final Request r : state.overhaul.diplomacy.help)
        {
            if (r.war.equals(w.id) && r.from.equals(from))
            {
                return r;
            }
        }
        return null;
    }

    /** The enemy town a request names by default: the weakest standing, free one, the capital last. Null if none. */
    public static Settlement weakest(final WorldState state, final War w, final Nation enemy)
    {
        return Factions.holdings(state, enemy).stream()
            .filter(s -> s.state != SettlementState.RUIN && !w.occupied.contains(s.id) && !w.occupiedByDefender.contains(s.id))
            .min(Comparator.comparing((Settlement s) -> s.id.equals(enemy.capital)).thenComparingDouble(Wars::power).thenComparing(s -> s.id))
            .orElse(null);
    }

    /**
     * {@code from} (the war's attacker or defender) asks its allies for help against {@code target}, one of the enemy's
     * standing towns. AI allies answer at once. Null, or a refusal key.
     */
    public static String ask(final WorldState state, final War w, final String from, final String target, final long day, final int ledgerCap)
    {
        if (!settings.coordination())
        {
            return "colonynations.overhaul.pact.request.off";
        }
        if (w == null || !w.running() || from == null || !w.involves(from))
        {
            return "colonynations.overhaul.pact.request.no_war";
        }
        if (side(w, from).isEmpty())
        {
            return "colonynations.overhaul.pact.request.no_allies";
        }
        final String enemy = w.attacker.equals(from) ? w.defender : w.attacker;
        final Settlement s = target == null ? null : state.settlements.get(target);
        if (s == null || !enemy.equals(s.nation) || s.state == SettlementState.RUIN)
        {
            return "colonynations.overhaul.pact.request.target";
        }
        if (request(state, w, from) != null)
        {
            return "colonynations.overhaul.pact.request.open";
        }
        final Request r = new Request();
        r.war = w.id;
        r.from = from;
        r.target = target;
        r.day = day;
        for (final String id : side(w, from))
        {
            final Nation ally = state.nation(id);
            if (ally == null || ally.ended())
            {
                continue;
            }
            if (accepts(state, ally, from, day))
            {
                r.accepted.add(id);
            }
            else
            {
                r.refused.add(id);
            }
        }
        state.overhaul.diplomacy.help.add(r);
        state.log(new LedgerEntry(day, from, enemy, LOG_REQUEST, List.of(Ledger.nation(from), Ledger.nation(enemy), s.name == null ? s.id : s.name,
            String.valueOf(r.accepted.size()), String.valueOf(side(w, from).size()))), ledgerCap);
        return null;
    }

    /** An AI ally takes the request: opinion of the asker 0 or more and the asker's Reliability Fair or better. */
    public static boolean accepts(final WorldState state, final Nation ally, final String from, final long day)
    {
        if (!ally.isAi())
        {
            return false;
        }
        final Relation rel = state.relation(ally.id, from);
        final double opinion = rel == null ? 0 : Relations.opinion(rel, day);
        final double reliability = DiplomacyRules.settings.reliability() ? Reliability.of(state, from) : Reliability.START;
        return opinion >= 0 && Reliability.level(reliability).ordinal() >= Reliability.Level.FAIR.ordinal();
    }

    /**
     * The engagement's boost (called by {@code Wars.engage}): each side's open request is used, its accepted allies add
     * the other half of their strength (with the military alliance factor), and the attacker's request names its siege
     * target. {@link Boost#NONE} while the switch is off or nothing waits.
     */
    public static Boost engagement(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final long day)
    {
        if (!settings.coordination() || state == null || w == null || state.overhaul.diplomacy.help.isEmpty())
        {
            return Boost.NONE;
        }
        final Request ra = open(request(state, w, a.id));
        final Request rd = open(request(state, w, d.id));
        final double extraA = extra(state, content, w, a, ra, day);
        final double extraD = extra(state, content, w, d, rd, day);
        final String target = ra == null ? null : ra.target;
        if (ra != null)
        {
            ra.used = true;
        }
        if (rd != null)
        {
            rd.used = true;
        }
        return new Boost(MathUtil.round2(extraA), MathUtil.round2(extraD), target);
    }

    private static Request open(final Request r)
    {
        return r == null || r.used ? null : r;
    }

    private static double extra(final WorldState state, final Content content, final War w, final Nation n, final Request r, final long day)
    {
        if (r == null)
        {
            return 0;
        }
        double extra = 0;
        final List<String> side = side(w, n.id);
        for (final String id : r.accepted)
        {
            final Nation o = state.nation(id);
            if (o != null && !o.ended() && side.contains(id))
            {
                extra += (1 - Wars.ALLY_SHARE) * Wars.strength(state, content, o) * Alliances.warFactor(state, n.id, o.id, day);
            }
        }
        return extra;
    }

    /** The siege target: the requested town while it is still {@code d}'s, standing and free; else {@code fallback}. */
    public static Settlement target(final WorldState state, final War w, final Nation d, final Boost b, final Settlement fallback)
    {
        if (b == null || b.target() == null)
        {
            return fallback;
        }
        final Settlement s = state.settlements.get(b.target());
        return s != null && d.id.equals(s.nation) && s.state != SettlementState.RUIN && !Wars.occupied(state, s.id) ? s : fallback;
    }

    /**
     * Once a day: requests whose war ended or that are older than {@value #REQUEST_DAYS} days are dropped, and an AI
     * attacker or defender with allies on its side, no open request and a chance below one half asks for help against
     * the enemy's weakest town. Returns the number of new requests.
     */
    public static int day(final WorldState state, final Content content, final long day, final int ledgerCap)
    {
        final List<Request> help = state.overhaul.diplomacy.help;
        if (!settings.coordination())
        {
            help.clear();
            return 0;
        }
        help.removeIf(r -> {
            final War w = war(state, r.war);
            return w == null || !w.running() || day - r.day > REQUEST_DAYS;
        });
        int asked = 0;
        for (final War w : Wars.running(state))
        {
            final Nation a = state.nation(w.attacker);
            final Nation d = state.nation(w.defender);
            if (a == null || d == null)
            {
                continue;
            }
            final double sa = Wars.side(state, content, a, w.attackerAllies);
            final double sd = Wars.side(state, content, d, w.defenderAllies);
            final double p = Wars.chance(sa, sd);
            asked += aiAsks(state, w, a, d, p, day, ledgerCap);
            asked += aiAsks(state, w, d, a, 1 - p, day, ledgerCap);
        }
        return asked;
    }

    private static int aiAsks(final WorldState state, final War w, final Nation self, final Nation enemy, final double chance, final long day,
                              final int ledgerCap)
    {
        if (!self.isAi() || self.ended() || chance >= 0.5 || side(w, self.id).isEmpty() || request(state, w, self.id) != null)
        {
            return 0;
        }
        final Settlement t = weakest(state, w, enemy);
        return t != null && ask(state, w, self.id, t.id, day, ledgerCap) == null ? 1 : 0;
    }

    private static War war(final WorldState state, final String id)
    {
        for (final War w : state.wars)
        {
            if (w.id.equals(id))
            {
                return w;
            }
        }
        return null;
    }
}
