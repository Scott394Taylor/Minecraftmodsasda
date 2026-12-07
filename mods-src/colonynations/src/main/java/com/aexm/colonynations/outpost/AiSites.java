package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Outposts Phase 4 (docs/outposts/design.md 11.1, 11.3, 11.4): the faction-level part of AI site selection, read from
 * the save only. Whether an AI faction looks for a site on its council day, its homes, needs and foreign neighbours'
 * rel for {@link SiteSearch}, its seats' effectiveness and the day's roll.
 */
public final class AiSites
{
    /** Treaties that make a neighbour's rel 0 (11.2: "any alliance, defensive pact or vassal tie"). */
    public static final Set<String> TIES = Set.of("alliance", "marriage_alliance", "defensive_pact", "vassal_treaty");

    private AiSites()
    {
    }

    /** Why a faction does not look today ({@link #gate}); null when it does. */
    public enum Skip
    {
        OFF, NOT_AI, ENDED, NO_CAPITAL, LIMIT, FUNDS, NO_HOME;

        public String id()
        {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * 11.1: an AI faction looks when the module is on, it has a capital (3.1 rule 1), it holds fewer outposts than its
     * maximum (rule 5), it has at least fundsFactor x the cost of the nearest possible site (ringMin chunks, rule 8), and
     * one of its simulated settlements can send the settlers (rule 8; the AI path's parent is simulated, D-O30).
     */
    public static Skip gate(final WorldState state, final Content content, final Nation n, final Outposts.Settings set, final long day)
    {
        if (!set.enabled())
        {
            return Skip.OFF;
        }
        if (n == null || !n.isAi())
        {
            return Skip.NOT_AI;
        }
        if (n.ended())
        {
            return Skip.ENDED;
        }
        final Settlement capital = state.settlement(n.capital);
        if (capital == null || capital.state == SettlementState.RUIN || !n.id.equals(capital.nation))
        {
            return Skip.NO_CAPITAL;
        }
        final int held = Outposts.outposts(state, n).size();
        if (held >= Outposts.maxOutposts(set, Outposts.full(state, n).size()))
        {
            return Skip.LIMIT;
        }
        final OutpostRulesDef rules = content.outpostRules();
        if (Treasury.funds(state, n, day) + 1e-9 < rules.sites.fundsFactor * Outposts.cost(rules, rules.sites.ringMin, held))
        {
            return Skip.FUNDS;
        }
        return homes(state, content, n, capital.dimension).isEmpty() ? Skip.NO_HOME : null;
    }

    /** Own standing non-outpost settlements in {@code dimension}: the rings are drawn around them. */
    public static List<SiteSearch.Home> rings(final WorldState state, final Nation n, final String dimension)
    {
        final List<SiteSearch.Home> out = new ArrayList<>();
        for (final Settlement s : Outposts.full(state, n))
        {
            if (s.state != SettlementState.RUIN && dimension != null && dimension.equals(s.dimension))
            {
                out.add(new SiteSearch.Home(s.id, s.x >> 4, s.z >> 4, s.x, s.z));
            }
        }
        return out;
    }

    /** The rings' settlements that can be a parent on the AI path: simulated, not a player's, with settlers to spare. */
    public static List<SiteSearch.Home> homes(final WorldState state, final Content content, final Nation n, final String dimension)
    {
        final OutpostRulesDef rules = content.outpostRules();
        final List<SiteSearch.Home> out = new ArrayList<>();
        for (final SiteSearch.Home h : rings(state, n, dimension))
        {
            final Settlement s = state.settlement(h.id());
            if (s != null && s.state == SettlementState.ABSTRACT && !s.playerOwned && s.population - rules.settlers.total() >= rules.settlers.parentKeeps)
            {
                out.add(h);
            }
        }
        return out;
    }

    /** need_r (11.2): the mean {@code lastNeed} of each resource over the faction's simulated settlements; 0.5 when none. */
    public static Map<String, Double> need(final WorldState state, final Nation n)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final String r : SiteSearch.RESOURCES)
        {
            final Resource res = Resource.byId(r);
            double sum = 0;
            int k = 0;
            for (final Settlement s : Outposts.full(state, n))
            {
                if (s.state == SettlementState.ABSTRACT && res != null)
                {
                    sum += s.need(res);
                    k++;
                }
            }
            out.put(r, k == 0 ? 0.5 : sum / k);
        }
        return out;
    }

    /** rel(F) (11.2) between the faction and a foreign one: war, a tie (treaty) or the standing (none met: Neutral). */
    public static double rel(final WorldState state, final String self, final String other, final long day)
    {
        if (Wars.atWar(state, self, other))
        {
            return SiteScore.rel(null, true, false);
        }
        for (final Treaty t : Treaties.between(state, self, other, day))
        {
            if (TIES.contains(t.type))
            {
                return SiteScore.rel(null, false, true);
            }
        }
        final Relation r = state.relation(self, other);
        return SiteScore.rel(r == null ? null : Relations.standing(r, day), false, false);
    }

    /** The seat's stored effectiveness E (Government Phase 3: 0.5 to 1.5, a vacant seat 0.5); 1 without a government record. */
    public static double effectiveness(final Nation n, final String seat)
    {
        if (n == null || n.gov == null || n.gov.effectiveness == null)
        {
            return 1.0;
        }
        final Double e = n.gov.effectiveness.get(seat);
        return e == null ? 1.0 : e;
    }

    public static double works(final Nation n)
    {
        return effectiveness(n, Council.WORKS);
    }

    public static double marshal(final Nation n)
    {
        return effectiveness(n, Council.MARSHAL);
    }

    /**
     * 11.4: the day's roll, made before the search (the same odds as rolling after it, D-O83): a fixed draw per faction and
     * day, so a replay of the day decides the same.
     */
    public static boolean roll(final OutpostRulesDef.Sites p, final double foundingReach, final String faction, final long day)
    {
        final SplittableRandom r = new SplittableRandom(Rng.mix(day * 0x9E3779B97F4A7C15L ^ (faction == null ? 0 : faction.hashCode()) ^ 0x51735L));
        return r.nextDouble() < SiteScore.chance(p, foundingReach);
    }
}
