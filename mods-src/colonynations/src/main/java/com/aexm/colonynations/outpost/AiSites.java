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
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.territory.TerrainCache;
import com.aexm.colonynations.territory.Influence;
import com.aexm.colonynations.territory.Grid;

import java.util.ArrayList;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.HashMap;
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
        OFF, NOT_AI, ENDED, FORM, NO_CAPITAL, LIMIT, FUNDS, NO_HOME,
        /** Spec 10 (overhaul design 9.1): a minor faction (a Free City) founds no outposts. */
        MINOR;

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
        if (n.minor)
        {
            return Skip.MINOR;
        }
        // Phase 5b (design 12.1, D-O22): a datapack may set a government's form to allowsOutposts false.
        if (!content.outpostForm(n.government).allowsOutposts)
        {
            return Skip.FORM;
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

    /** The rings' settlements that can be a parent on the AI path: simulated, not a player's, with settlers, materials and food to spare. */
    public static List<SiteSearch.Home> homes(final WorldState state, final Content content, final Nation n, final String dimension)
    {
        final OutpostRulesDef rules = content.outpostRules();
        final List<SiteSearch.Home> out = new ArrayList<>();
        for (final SiteSearch.Home h : rings(state, n, dimension))
        {
            final Settlement s = state.settlement(h.id());
            // D-O88: the parent must also hold the materials and food the check asks for (Outposts.check rule MATERIALS),
            // so a faction does not search only to be refused.
            if (s != null && s.state == SettlementState.ABSTRACT && !s.playerOwned && s.population - rules.settlers.total() >= rules.settlers.parentKeeps
                && s.stock(Resource.WOOD) >= rules.materials.wood && s.stock(Resource.STONE) >= rules.materials.stone
                && s.stock(Resource.FOOD) >= Outposts.food(rules))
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

    /** The territory cache as {@link SiteSearch.Terrain}: sampled chunks only. */
    public static SiteSearch.Terrain terrain(final TerritoryEngine e)
    {
        final TerrainCache cache = e.terrain;
        final TerrainRules rules = e.rules();
        return new SiteSearch.Terrain()
        {
            @Override
            public boolean sampled(final int x, final int z)
            {
                return cache.sampled(x, z);
            }

            @Override
            public String rule(final int x, final int z)
            {
                final int r = cache.rule(x, z);
                return r < 0 || r >= rules.ruleCount() ? null : rules.rule(r).id;
            }

            @Override
            public int height(final int x, final int z)
            {
                return cache.height(x, z);
            }

            @Override
            public double slope(final int x, final int z)
            {
                return cache.slope(x, z);
            }

            @Override
            public boolean water(final int x, final int z)
            {
                return cache.sampled(x, z) && rules.water(cache.rule(x, z)) != TerrainRules.WATER_NONE;
            }
        };
    }

    /**
     * The faction's side of the search: homes, roads, needs, foreign territory read every 2 chunks within ringMax +
     * borderChunks of each home (a simplification: distances to it are within about 1 chunk, D-O85), and the cheap filter
     * (3.1 rule 3 against foreign settlements, rule 4 on the hub chunk). All at once; the server builds it in slices with
     * {@link ContextBuilder}.
     */
    public static SiteSearch.Context context(final WorldState state, final Content content, final Nation n, final String dimension, final TerritoryEngine e,
                                             final Outposts.Settings set, final long day)
    {
        final ContextBuilder b = new ContextBuilder(state, content, n, dimension, e, set, day);
        b.step(Long.MAX_VALUE);
        return b.context();
    }

    /**
     * Builds {@link #context} in time slices (R-O57): the foreign-territory scan, about 3,000 owner reads per home, took
     * about 1 ms in one piece. {@link #step} reads one row of the scan at a time and checks the clock after each row.
     */
    public static final class ContextBuilder
    {
        private final WorldState state;
        private final OutpostRulesDef rules;
        private final com.aexm.colonynations.data.OutpostFormDef form;
        private final Nation n;
        private final String dimension;
        private final TerritoryEngine e;
        private final Outposts.Settings set;
        private final long day;
        private final List<SiteSearch.Home> rings;
        private final List<SiteSearch.Home> homes;
        private final Set<Long> roads;
        private final int reach;
        private final Map<String, List<int[]>> owned = new HashMap<>();
        private final Set<Long> seen = new HashSet<>();
        private int ring;
        private int dz;
        private SiteSearch.Context result;

        public ContextBuilder(final WorldState state, final Content content, final Nation n, final String dimension, final TerritoryEngine e,
                              final Outposts.Settings set, final long day)
        {
            this.state = state;
            this.rules = content.outpostRules();
            this.form = content.outpostForm(n.government);
            this.n = n;
            this.dimension = dimension;
            this.e = e;
            this.set = set;
            this.day = day;
            this.rings = rings(state, n, dimension);
            this.homes = homes(state, content, n, dimension);
            final Influence.FactionInput in = e.input(n.id);
            this.roads = in == null ? Set.of() : Set.copyOf(in.roads);
            this.reach = rules.sites.ringMax + (int) Math.ceil(rules.sites.borderChunks);
            this.dz = -reach;
        }

        /** Works until {@code deadline} (System.nanoTime); true when the context is ready. */
        public boolean step(final long deadline)
        {
            while (result == null)
            {
                if (ring >= rings.size())
                {
                    result = finish();
                    break;
                }
                row(rings.get(ring), dz);
                dz += 2;
                if (dz > reach)
                {
                    dz = -reach;
                    ring++;
                }
                if (System.nanoTime() >= deadline)
                {
                    break;
                }
            }
            return result != null;
        }

        public SiteSearch.Context context()
        {
            return result;
        }

        private void row(final SiteSearch.Home h, final int rowDz)
        {
            for (int dx = -reach; dx <= reach; dx += 2)
            {
                final int x = Math.floorDiv(h.chunkX() + dx, 2) * 2;
                final int z = Math.floorDiv(h.chunkZ() + rowDz, 2) * 2;
                if (!seen.add(Grid.key(x, z)))
                {
                    continue;
                }
                final String owner = e.map.ownerAt(x, z);
                if (owner != null && !owner.equals(n.id))
                {
                    owned.computeIfAbsent(owner, k -> new ArrayList<>()).add(new int[] {x, z});
                }
            }
        }

        private SiteSearch.Context finish()
        {
            final List<SiteSearch.Foreign> foreign = new ArrayList<>();
            for (final Map.Entry<String, List<int[]>> en : new TreeMap<>(owned).entrySet())
            {
                final Nation f = state.nation(en.getKey());
                if (f == null || f.ended())
                {
                    continue;
                }
                final int[] xs = new int[en.getValue().size()];
                final int[] zs = new int[xs.length];
                for (int i = 0; i < xs.length; i++)
                {
                    xs[i] = en.getValue().get(i)[0];
                    zs[i] = en.getValue().get(i)[1];
                }
                foreign.add(new SiteSearch.Foreign(f.id, rel(state, n.id, f.id, day), xs, zs));
            }
            final List<int[]> others = new ArrayList<>();
            for (final Settlement s : state.settlements.values())
            {
                if (!n.id.equals(s.nation) && s.state != SettlementState.RUIN && dimension.equals(s.dimension))
                {
                    others.add(new int[] {s.x >> 4, s.z >> 4});
                }
            }
            final double minForeign = set.minForeignChunks();
            final SiteSearch.Filter filter = (x, z) -> {
                for (final int[] o : others)
                {
                    final double ddx = o[0] - x;
                    final double ddz = o[1] - z;
                    if (ddx * ddx + ddz * ddz < minForeign * minForeign)
                    {
                        return false;
                    }
                }
                final String owner = e.map.ownerAt(x, z);
                return owner == null || owner.equals(n.id) || e.map.contested(x, z) || Outposts.mayEnter(state, rules, n.id, owner, day);
            };
            return new SiteSearch.Context(rings, homes, roads, need(state, n), foreign, Math.max(0, set.footprintChunks()), filter,
                form.bonus.link, form.bonus.coastal);
        }
    }

    /** One founding try: the checks and the outpost (null when refused). */
    public record Tried(Outposts.Check check, Settlement outpost)
    {
    }

    /** Founds at a site for a purpose: the server's {@code OutpostService.found}, or {@link Outposts#check} and {@link Outposts#found} in a soak. */
    public interface Founder
    {
        Tried found(Outposts.Site site, String purpose);
    }

    /** What {@link #attempt} did: the outpost and its candidate (both null when none), and the outcome id. */
    public record Attempt(Settlement outpost, SiteSearch.Candidate site, String outcome)
    {
    }

    /**
     * Design 11.4: tries the ranked sites that reach minScore, at most {@code tries} of them, best first, at the chunk centre
     * one block above the cached height (64 when unknown); the first that the founder accepts is founded and a resource
     * outpost remembers its resource. Outcome: founded, no_site, below_threshold or refused_<first failure of the last try>.
     */
    public static Attempt attempt(final WorldState state, final OutpostRulesDef.Sites p, final List<SiteSearch.Candidate> ranked, final String dimension,
                                  final SiteSearch.Terrain terrain, final Founder founder)
    {
        String outcome = ranked.isEmpty() ? "no_site" : "below_threshold";
        int tried = 0;
        for (final SiteSearch.Candidate c : ranked)
        {
            if (c.result().score() < p.minScore || tried >= Math.max(1, p.tries))
            {
                break;
            }
            tried++;
            final int y = terrain != null && terrain.sampled(c.chunkX(), c.chunkZ()) ? terrain.height(c.chunkX(), c.chunkZ()) + 1 : 64;
            final Outposts.Site site = new Outposts.Site(dimension, c.chunkX() * 16 + 8, y, c.chunkZ() * 16 + 8);
            final Tried f = founder.found(site, c.result().purpose());
            if (f.outpost() != null)
            {
                final OutpostRecord rec = state.outposts.get(f.outpost().id);
                if (rec != null && "resource".equals(c.result().purpose()))
                {
                    rec.resource = c.terms().resource();
                }
                return new Attempt(f.outpost(), c, "founded");
            }
            outcome = "refused_" + (f.check() == null || f.check().failures().isEmpty() ? "unknown" : f.check().failures().get(0).id());
        }
        return new Attempt(null, null, outcome);
    }
}
