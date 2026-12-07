package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.AiSites;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.SiteSearch;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.territory.Grid;
import com.aexm.colonynations.territory.Influence;
import com.aexm.colonynations.territory.TerrainCache;
import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.territory.TerritoryEngine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Outposts Phase 4 (docs/outposts/design.md 11): AI factions look for outpost sites on their council day. At dawn each AI
 * faction whose council sits today is queued; one search runs at a time inside {@code outposts.siteSearchMicros} a tick
 * ({@link SiteSearch.Job}) over the territory module's sampled terrain (never loading or generating a chunk), then the
 * best sites, best first, get design 3.1's full check through {@link OutpostService#found}. Needs the territory module:
 * without its terrain cache an AI faction finds no site (D-O87).
 */
public final class OutpostSites
{
    private static final ArrayDeque<String> QUEUE = new ArrayDeque<>();
    private static Running job;
    /** The last search's report per faction, for the admin command and the GameTest. */
    private static final Map<String, Report> LAST = new LinkedHashMap<>();
    private static long searches;
    private static long searchNanos;
    private static long worstTickNanos;

    private OutpostSites()
    {
    }

    /** One finished search: what it scanned, its best candidates (at most 5) and what was founded (null for nothing). */
    public record Report(String faction, long day, int points, int scored, List<SiteSearch.Candidate> best, String founded, long nanos,
                         String outcome)
    {
    }

    private static final class Running
    {
        final String faction;
        final String dimension;
        final long day;
        final boolean act;
        final SiteSearch.Job search;
        long nanos;

        Running(final String faction, final String dimension, final long day, final boolean act, final SiteSearch.Job search)
        {
            this.faction = faction;
            this.dimension = dimension;
            this.day = day;
            this.act = act;
            this.search = search;
        }
    }

    static void clear()
    {
        QUEUE.clear();
        job = null;
        LAST.clear();
        searches = 0;
        searchNanos = 0;
        worstTickNanos = 0;
    }

    static boolean enabled()
    {
        return NationsConfig.loaded() && NationsConfig.OUTPOST_AI_FOUNDING.get() && NationsConfig.territory() && Outposts.settings.enabled();
    }

    /** At dawn: queue every AI faction whose council sits today (11.1). */
    static void onNewDay(final NationsService svc)
    {
        if (!enabled())
        {
            return;
        }
        final long day = svc.state().day;
        for (final Nation n : svc.state().nations.values())
        {
            if (n.isAi() && !n.ended() && Ministries.councilDay(n, day) && !QUEUE.contains(n.id) && (job == null || !job.faction.equals(n.id)))
            {
                QUEUE.addLast(n.id);
            }
        }
    }

    /** Each tick: works on the current search within the budget, starting the next queued faction when free. */
    static void tick(final NationsService svc)
    {
        if (job == null && QUEUE.isEmpty())
        {
            return;
        }
        if (!enabled())
        {
            QUEUE.clear();
            job = null;
            return;
        }
        final long start = System.nanoTime();
        final long deadline = start + NationsConfig.OUTPOST_SITE_MICROS.get() * 1000L;
        while (job == null && !QUEUE.isEmpty())
        {
            final String id = QUEUE.pollFirst();
            try
            {
                job = start(svc, id, svc.state().day, false, true);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] outpost site search for {} could not start: {}", id, e.toString());
                job = null;
            }
        }
        if (job != null)
        {
            try
            {
                if (job.search.step(deadline))
                {
                    job.nanos += System.nanoTime() - start;
                    finish(svc, job);
                    job = null;
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] outpost site search for {} failed: {}", job.faction, e.toString());
                job = null;
            }
        }
        final long spent = System.nanoTime() - start;
        if (job != null)
        {
            job.nanos += spent;
        }
        worstTickNanos = Math.max(worstTickNanos, spent);
    }

    /**
     * Starts a search for one faction ({@code roll}: the day's 11.4 roll first; the admin command skips it). Null when the
     * faction does not look today, the roll fails or its capital's dimension has no territory engine.
     */
    static Running start(final NationsService svc, final String factionId, final long day, final boolean force, final boolean act)
    {
        final WorldState state = svc.state();
        final Nation n = state.nation(factionId);
        final AiSites.Skip skip = AiSites.gate(state, svc.content(), n, Outposts.settings, day);
        if (skip != null)
        {
            remember(new Report(factionId, day, 0, 0, List.of(), null, 0, "skip_" + skip.id()));
            return null;
        }
        final OutpostRulesDef.Sites p = svc.content().outpostRules().sites;
        if (!force && !AiSites.roll(p, Founding.foundingReach(svc.content(), n, NationsConfig.foundingSettings()), n.id, day))
        {
            remember(new Report(factionId, day, 0, 0, List.of(), null, 0, "roll"));
            return null;
        }
        final Settlement capital = state.settlement(n.capital);
        final TerritoryService.Dim d = svc.territory().dim(capital.dimension);
        final TerritoryEngine e = d == null ? null : d.engine;
        if (e == null)
        {
            remember(new Report(factionId, day, 0, 0, List.of(), null, 0, "no_territory"));
            return null;
        }
        final SiteSearch.Context c = context(svc, n, capital.dimension, e, day);
        return new Running(n.id, capital.dimension, day, act, new SiteSearch.Job(p, terrain(e), c, AiSites.works(n), AiSites.marshal(n)));
    }

    /** The territory cache as {@link SiteSearch.Terrain}: sampled chunks only. */
    static SiteSearch.Terrain terrain(final TerritoryEngine e)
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
     * (3.1 rule 3 against foreign settlements, rule 4 on the hub chunk).
     */
    static SiteSearch.Context context(final NationsService svc, final Nation n, final String dimension, final TerritoryEngine e, final long day)
    {
        final WorldState state = svc.state();
        final OutpostRulesDef rules = svc.content().outpostRules();
        final OutpostRulesDef.Sites p = rules.sites;
        final List<SiteSearch.Home> rings = AiSites.rings(state, n, dimension);
        final List<SiteSearch.Home> homes = AiSites.homes(state, svc.content(), n, dimension);
        final Influence.FactionInput in = e.input(n.id);
        final Set<Long> roads = in == null ? Set.of() : Set.copyOf(in.roads);
        final int reach = p.ringMax + (int) Math.ceil(p.borderChunks);
        final Map<String, List<int[]>> owned = new HashMap<>();
        final Set<Long> seen = new HashSet<>();
        for (final SiteSearch.Home h : rings)
        {
            for (int dz = -reach; dz <= reach; dz += 2)
            {
                for (int dx = -reach; dx <= reach; dx += 2)
                {
                    final int x = Math.floorDiv(h.chunkX() + dx, 2) * 2;
                    final int z = Math.floorDiv(h.chunkZ() + dz, 2) * 2;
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
        }
        final List<SiteSearch.Foreign> foreign = new ArrayList<>();
        for (final Map.Entry<String, List<int[]>> en : new java.util.TreeMap<>(owned).entrySet())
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
            foreign.add(new SiteSearch.Foreign(f.id, AiSites.rel(state, n.id, f.id, day), xs, zs));
        }
        final List<int[]> others = new ArrayList<>();
        for (final Settlement s : state.settlements.values())
        {
            if (!n.id.equals(s.nation) && s.state != SettlementState.RUIN && dimension.equals(s.dimension))
            {
                others.add(new int[] {s.x >> 4, s.z >> 4});
            }
        }
        final double minForeign = Outposts.settings.minForeignChunks();
        final SiteSearch.Filter filter = (x, z) -> {
            for (final int[] o : others)
            {
                final double dx = o[0] - x;
                final double dz = o[1] - z;
                if (dx * dx + dz * dz < minForeign * minForeign)
                {
                    return false;
                }
            }
            final String owner = e.map.ownerAt(x, z);
            return owner == null || owner.equals(n.id) || e.map.contested(x, z) || Outposts.mayEnter(state, rules, n.id, owner, day);
        };
        return new SiteSearch.Context(rings, homes, roads, AiSites.need(state, n), foreign, Math.max(0, Outposts.settings.footprintChunks()), filter);
    }

    /** 11.4: the best site that reaches minScore and passes design 3.1, at most {@code tries} of them, is founded. */
    private static void finish(final NationsService svc, final Running r)
    {
        final OutpostRulesDef.Sites p = svc.content().outpostRules().sites;
        final List<SiteSearch.Candidate> ranked = r.search.ranked();
        final Nation n = svc.state().nation(r.faction);
        String founded = null;
        String outcome = ranked.isEmpty() ? "no_site" : "below_threshold";
        if (r.act && n != null && !n.ended())
        {
            int tried = 0;
            for (final SiteSearch.Candidate c : ranked)
            {
                if (c.result().score() < p.minScore || tried >= Math.max(1, p.tries))
                {
                    break;
                }
                tried++;
                final TerritoryService.Dim d = svc.territory().dim(r.dimension);
                final int y = d != null && d.engine != null && d.engine.terrain.sampled(c.chunkX(), c.chunkZ()) ? d.engine.terrain.height(c.chunkX(), c.chunkZ()) + 1 : 64;
                final Outposts.Site site = new Outposts.Site(r.dimension, c.chunkX() * 16 + 8, y, c.chunkZ() * 16 + 8);
                final OutpostService.Founded f = OutpostService.found(svc, n, site, c.result().purpose());
                if (f.outpost() != null)
                {
                    final OutpostRecord rec = svc.state().outposts.get(f.outpost().id);
                    if (rec != null && "resource".equals(c.result().purpose()))
                    {
                        rec.resource = c.terms().resource();
                    }
                    founded = f.outpost().id;
                    outcome = "founded";
                    ColonyNations.LOGGER.info("[colonynations] outpost {} founded by {} at chunk {} {}: score {} (R {} L {} B {} D {}), {}{}",
                        f.outpost().name, n.name, c.chunkX(), c.chunkZ(), fmt(c.result().score()), fmt(c.terms().r()), fmt(c.terms().l()),
                        fmt(c.terms().b()), fmt(c.terms().d()), c.result().purpose(), c.terms().resource() == null ? "" : " (" + c.terms().resource() + ")");
                    break;
                }
                outcome = "refused_" + (f.check().failures().isEmpty() ? "unknown" : f.check().failures().get(0).id());
            }
        }
        searches++;
        searchNanos += r.nanos;
        remember(new Report(r.faction, r.day, r.search.points(), r.search.scored(), List.copyOf(ranked.subList(0, Math.min(5, ranked.size()))),
            founded, r.nanos, outcome));
    }

    private static void remember(final Report r)
    {
        LAST.remove(r.faction());
        LAST.put(r.faction(), r);
        while (LAST.size() > 64)
        {
            LAST.remove(LAST.keySet().iterator().next());
        }
    }

    /**
     * Admin command and GameTests: the whole search for one faction now, on this tick (no roll); {@code act} founds the best
     * site that passes. Returns the report, or null when the faction does not look (see {@link #last}).
     */
    public static Report searchNow(final NationsService svc, final String factionId, final boolean act)
    {
        OutpostService.applySettings(svc);
        final long start = System.nanoTime();
        final Running r = start(svc, factionId, svc.state().day, true, act);
        if (r == null)
        {
            return null;
        }
        r.search.step(Long.MAX_VALUE);
        r.nanos = System.nanoTime() - start;
        finish(svc, r);
        return LAST.get(factionId);
    }

    public static Report last(final String factionId)
    {
        return LAST.get(factionId);
    }

    /** Searches finished, their total time and the longest tick spent searching (design 11.6). */
    public static long searches()
    {
        return searches;
    }

    public static long searchNanos()
    {
        return searchNanos;
    }

    public static long worstTickNanos()
    {
        return worstTickNanos;
    }

    public static boolean busy()
    {
        return job != null || !QUEUE.isEmpty();
    }

    private static String fmt(final double v)
    {
        return String.format(java.util.Locale.ROOT, "%.3f", v);
    }
}
