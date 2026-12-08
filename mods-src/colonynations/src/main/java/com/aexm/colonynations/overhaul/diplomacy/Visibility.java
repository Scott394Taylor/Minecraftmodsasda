package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.perception.Intel;
import com.aexm.colonynations.power.perception.Perception;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Visibility between two factions (spec 10 section 6.1; docs/overhaul/design.md 8.1 and 8.9), Phase 5 part 2. Pure.
 * <pre>
 *   0 None        never met (no relation)
 *   1 Contact     met
 *   2 Delegation  a delegation exchanged (paid by the side that asks; an AI side accepts at opinion &gt;= -20)
 *   3 Embassy     an embassy exchanged (a delegation first; each side's capital has an Envoy Hall, 08)
 *   4 Shared      an alliance, defensive pact or vassal treaty in force (04's {@link Perception#ALLIED})
 * </pre>
 * The level sets 04's intelligence band ({@link #intel}: 0 and 1 the band of {@link Intel#NONE}, 2 {@link Intel#ENVOYS},
 * 3 {@link Intel#TRADE}, 4 {@link Intel#ALLIANCE}; 04's treaties and spies can still raise it), what the leader page
 * shows, and whether a leader's hidden agenda is known ({@link Agendas#knows}). Exchanges are mutual, so the level is
 * the same both ways. A denouncement or a war expels delegations and embassies both ways; an embassy whose side lost
 * its Envoy Hall closes. With the rule off ({@link Settings#off()}) nothing here changes 04's perception and the
 * daily run keeps the saved exchanges as they are.
 */
public final class Visibility
{
    /**
     * Server config {@code overhaul.diplomacy}: visibility levels, leader agendas, what a delegation and an embassy cost
     * the side that asks (emeralds), the daily chance an ally passes on a known hidden agenda, and whether AI factions
     * exchange delegations and embassies among themselves.
     */
    public record Settings(boolean visibility, boolean agendas, double delegationCost, double embassyCost, double gossipChance,
                           boolean aiExchanges)
    {
        public static Settings off()
        {
            return new Settings(false, false, 5, 15, 0.05, true);
        }

        public static Settings defaults()
        {
            return new Settings(true, true, 5, 15, 0.05, true);
        }

        public boolean any()
        {
            return visibility || agendas;
        }
    }

    public static volatile Settings settings = Settings.off();

    public static final int NONE = 0;
    public static final int CONTACT = 1;
    public static final int DELEGATION = 2;
    public static final int EMBASSY = 3;
    public static final int SHARED = 4;
    /** An AI faction accepts a delegation at this opinion or better (design 8.1). */
    public static final double AI_ACCEPTS_DELEGATION = -20;
    /** An AI faction accepts an embassy at this opinion or better (design 8.9). */
    public static final double AI_ACCEPTS_EMBASSY = 0;
    /** An AI faction sends a delegation to a faction it thinks this well of (design 8.9). */
    public static final double AI_SENDS_DELEGATION = 0;
    /** An AI faction offers an embassy to a faction it thinks this well of (design 8.9). */
    public static final double AI_SENDS_EMBASSY = 10;

    public enum Kind
    {
        DELEGATION,
        EMBASSY;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Verdict
    {
        OK,
        /** Visibility levels are switched off. */
        OFF,
        INVALID,
        UNMET,
        AT_WAR,
        /** A denouncement between the two runs (either way). */
        DENOUNCED,
        ALREADY,
        /** An embassy needs a delegation first. */
        NO_DELEGATION,
        /** An embassy needs an Envoy Hall in each side's capital. */
        NO_HALL,
        /** The AI side does not think well enough of the asker. */
        REFUSED,
        /** The AI asker cannot pay. */
        POOR;

        public String key()
        {
            return "colonynations.overhaul.visibility." + name().toLowerCase(Locale.ROOT);
        }
    }

    private Visibility()
    {
    }

    /** The visibility level between {@code from} and {@code to} (the same both ways). */
    public static int level(final WorldState state, final String from, final String to, final long day)
    {
        if (from == null || to == null)
        {
            return NONE;
        }
        if (from.equals(to))
        {
            return SHARED;
        }
        if (state.relation(from, to) == null)
        {
            return NONE;
        }
        if (Perception.allied(Treaties.between(state, from, to, day)))
        {
            return SHARED;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final String key = Relation.key(from, to);
        if (rec.embassies.containsKey(key))
        {
            return EMBASSY;
        }
        return rec.delegations.containsKey(key) ? DELEGATION : CONTACT;
    }

    /** True when {@code viewer} sees what needs {@code need}: always while visibility is off. */
    public static boolean shows(final WorldState state, final String viewer, final String target, final long day, final int need)
    {
        return !settings.visibility() || level(state, viewer, target, day) >= need;
    }

    /** 04's intelligence for a visibility level (design 8.1, D-V11). */
    public static Intel intel(final int level)
    {
        return switch (level)
        {
            case DELEGATION -> Intel.ENVOYS;
            case EMBASSY -> Intel.TRADE;
            case SHARED -> Intel.ALLIANCE;
            default -> Intel.NONE;
        };
    }

    /**
     * 04's intelligence of {@code observer} about {@code target}: with visibility on, the level's band in place of 04's
     * "met = envoys", then 04's treaty intelligence and spies on top ({@link Perception#level(com.aexm.colonynations.data.ThreatDef,
     * Intel, java.util.List, boolean)}); off, 04's own rule.
     */
    public static Intel intelFor(final WorldState state, final com.aexm.colonynations.data.ThreatDef def, final String observer, final String target,
                                 final long day, final java.util.List<com.aexm.colonynations.diplomacy.Treaty> between, final boolean spy)
    {
        if (!settings.visibility())
        {
            return Perception.level(def, state.relation(observer, target) != null, between, spy);
        }
        return Perception.level(def, intel(level(state, observer, target, day)), between, spy);
    }

    /** The level's lang key (the leader page and the command). */
    public static String levelKey(final int level)
    {
        return "colonynations.overhaul.visibility.level." + Math.max(NONE, Math.min(SHARED, level));
    }

    /** The faction's capital has an Envoy Hall (the server's daily count, {@link DiplomacyRecord#envoyHalls}). */
    public static boolean hall(final WorldState state, final String id)
    {
        return id != null && state.overhaul.diplomacy.envoyHalls.contains(id);
    }

    /** Whether {@code from} may ask {@code to} for an exchange of {@code kind} today (before the answer and the cost). */
    public static Verdict check(final WorldState state, final Kind kind, final String from, final String to, final long day)
    {
        if (!settings.visibility())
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
        if (Denouncements.running(state, from, to, day) != null || Denouncements.running(state, to, from, day) != null)
        {
            return Verdict.DENOUNCED;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final String key = Relation.key(from, to);
        if (kind == Kind.DELEGATION)
        {
            return rec.delegations.containsKey(key) || rec.embassies.containsKey(key) ? Verdict.ALREADY : Verdict.OK;
        }
        if (rec.embassies.containsKey(key))
        {
            return Verdict.ALREADY;
        }
        if (!rec.delegations.containsKey(key))
        {
            return Verdict.NO_DELEGATION;
        }
        return hall(state, from) && hall(state, to) ? Verdict.OK : Verdict.NO_HALL;
    }

    /** What an exchange of {@code kind} costs the side that asks (emeralds). */
    public static double cost(final Kind kind)
    {
        final Settings s = settings;
        return Math.max(0, kind == Kind.DELEGATION ? s.delegationCost() : s.embassyCost());
    }

    /**
     * {@code from} asks {@code to} for an exchange of {@code kind}: {@link #check}, then an AI side answers (a delegation
     * at opinion &gt;= {@value #AI_ACCEPTS_DELEGATION}, an embassy at &gt;= {@value #AI_ACCEPTS_EMBASSY}; a player's
     * faction asked by another player's is taken as willing, single player), then the asker pays {@link #cost}: an AI
     * faction from its treasury (refused when it cannot), a player's faction as a due on its Treasury page while the
     * Emerald Economy runs (06 design 2.5). An embassy also tells each side the other leader's hidden agenda, which it
     * keeps while that leader rules (even after the embassy closes). Logged in the world's diplomatic log.
     */
    public static Verdict exchange(final WorldState state, final Content content, final Kind kind, final String from, final String to,
                                   final long day, final int ledgerCap)
    {
        final Verdict v = check(state, kind, from, to, day);
        if (v != Verdict.OK)
        {
            return v;
        }
        final Nation asker = state.nation(from);
        final Nation other = state.nation(to);
        if (other.isAi() && opinion(state, from, to, day) < (kind == Kind.DELEGATION ? AI_ACCEPTS_DELEGATION : AI_ACCEPTS_EMBASSY))
        {
            return Verdict.REFUSED;
        }
        final double cost = cost(kind);
        if (cost > 0)
        {
            if (asker.isAi())
            {
                if (Treasury.funds(state, asker, day) + 1e-9 < cost)
                {
                    return Verdict.POOR;
                }
                Treasury.spend(state, asker, cost, day, Category.GIFT);
            }
            else if (EconomySettings.get().enabled())
            {
                Treasury.upkeep(state, asker, cost, day, Category.GIFT);
            }
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        (kind == Kind.DELEGATION ? rec.delegations : rec.embassies).put(Relation.key(from, to), day);
        if (kind == Kind.EMBASSY && settings.agendas())
        {
            // an embassy learns the other leader's hidden agenda at once, and keeps it while that leader rules
            Agendas.remember(rec, asker, other);
            Agendas.remember(rec, other, asker);
        }
        state.log(new LedgerEntry(day, from, to, "colonynations.overhaul.log." + kind.id(), List.of(Ledger.nation(from), Ledger.nation(to))),
            ledgerCap);
        return Verdict.OK;
    }

    /** Delegations and embassies between the two are sent home (a denouncement, a war). True if any were. */
    public static boolean expel(final WorldState state, final String a, final String b)
    {
        if (a == null || b == null)
        {
            return false;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final String key = Relation.key(a, b);
        final boolean d = rec.delegations.remove(key) != null;
        final boolean e = rec.embassies.remove(key) != null;
        return d || e;
    }

    /** What the daily run did. */
    public record Day(int expelled, int closed, int gossip, List<String> exchanged)
    {
    }

    /**
     * The day's visibility run (from {@link DiplomacyDay}): exchanges with a faction gone or at war are expelled,
     * embassies whose side has no Envoy Hall now close (back to a delegation), hidden agendas known at an embassy are
     * remembered and passed to allies (gossip, {@code gossipChance} a day per ally and agenda), and AI factions on their
     * review day ask for one exchange.
     */
    public static Day day(final WorldState state, final Content content, final long overhaulDay, final long cnDay, final int ledgerCap)
    {
        final Settings s = settings;
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        if (!s.visibility())
        {
            return new Day(0, 0, 0, List.of());
        }
        int expelled = 0;
        for (final Map<String, Long> m : List.of(rec.delegations, rec.embassies))
        {
            for (final Iterator<Map.Entry<String, Long>> it = m.entrySet().iterator(); it.hasNext(); )
            {
                final String[] p = it.next().getKey().split("\\|", 2);
                if (p.length < 2 || Grievances.alive(state, p[0]) == null || Grievances.alive(state, p[1]) == null || Wars.atWar(state, p[0], p[1]))
                {
                    it.remove();
                    expelled++;
                }
            }
        }
        int closed = 0;
        for (final Iterator<Map.Entry<String, Long>> it = rec.embassies.entrySet().iterator(); it.hasNext(); )
        {
            final String[] p = it.next().getKey().split("\\|", 2);
            if (!hall(state, p[0]) || !hall(state, p[1]))
            {
                it.remove();
                closed++;
            }
        }
        final int gossip = s.agendas() ? Agendas.gossip(state, content, overhaulDay, cnDay, s.gossipChance()) : 0;
        final List<String> exchanged = new ArrayList<>();
        if (s.aiExchanges())
        {
            for (final Nation n : List.copyOf(state.nations.values()))
            {
                if (n.isAi() && !n.ended() && Math.floorMod(n.id.hashCode() + 3, DiplomacyDay.AI_REVIEW_DAYS)
                    == Math.floorMod(overhaulDay, DiplomacyDay.AI_REVIEW_DAYS))
                {
                    final String done = aiExchange(state, content, n, cnDay, ledgerCap);
                    if (done != null)
                    {
                        exchanged.add(done);
                    }
                }
            }
        }
        return new Day(expelled, closed, gossip, exchanged);
    }

    /**
     * An AI faction's one exchange on its review day (design 8.9): an embassy with the AI faction it thinks best of
     * among those it holds a delegation with (opinion &gt;= {@value #AI_SENDS_EMBASSY}), else a delegation with the
     * AI faction it thinks best of among those it has met (opinion &gt;= {@value #AI_SENDS_DELEGATION}). A player's
     * faction is never asked: the player asks on the leader page. Returns "from&gt;to:kind" or null.
     */
    public static String aiExchange(final WorldState state, final Content content, final Nation n, final long day, final int ledgerCap)
    {
        for (final Kind kind : List.of(Kind.EMBASSY, Kind.DELEGATION))
        {
            Nation best = null;
            double bestOpinion = Double.NEGATIVE_INFINITY;
            for (final Relation r : state.relations.values())
            {
                if (!r.a.equals(n.id) && !r.b.equals(n.id))
                {
                    continue;
                }
                final Nation o = state.nation(r.other(n.id));
                if (o == null || o.ended() || !o.isAi() || check(state, kind, n.id, o.id, day) != Verdict.OK)
                {
                    continue;
                }
                final double op = Relations.opinion(r, day);
                if (op >= (kind == Kind.DELEGATION ? AI_SENDS_DELEGATION : AI_SENDS_EMBASSY)
                    && (op > bestOpinion || op == bestOpinion && best != null && o.id.compareTo(best.id) < 0))
                {
                    best = o;
                    bestOpinion = op;
                }
            }
            if (best != null && exchange(state, content, kind, n.id, best.id, day, ledgerCap) == Verdict.OK)
            {
                return n.id + ">" + best.id + ":" + kind.id();
            }
        }
        return null;
    }

    private static double opinion(final WorldState state, final String a, final String b, final long day)
    {
        final Relation r = state.relation(a, b);
        return r == null ? 0 : Relations.opinion(r, day);
    }
}
