package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.AiSites;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.SiteSearch;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.TerritoryEngine;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    /** The longest tick spent founding after a search (R-O61: its own tick, not counted in {@link #worstTickNanos}). */
    private static long worstFoundNanos;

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
        final AiSites.ContextBuilder builder;
        final OutpostRulesDef.Sites params;
        final SiteSearch.Terrain terrain;
        final double works;
        final double marshal;
        /** Null until the builder has finished the context (R-O57: both are sliced). */
        SiteSearch.Job search;
        /** The search is done; the next tick founds (R-O61). */
        boolean searched;
        long nanos;

        Running(final String faction, final String dimension, final long day, final boolean act, final AiSites.ContextBuilder builder,
                final OutpostRulesDef.Sites params, final SiteSearch.Terrain terrain, final double works, final double marshal)
        {
            this.faction = faction;
            this.dimension = dimension;
            this.day = day;
            this.act = act;
            this.builder = builder;
            this.params = params;
            this.terrain = terrain;
            this.works = works;
            this.marshal = marshal;
        }

        /** Works until {@code deadline}: the context first, then the search; true when the search is done. */
        boolean step(final long deadline)
        {
            if (search == null)
            {
                if (!builder.step(deadline))
                {
                    return false;
                }
                search = new SiteSearch.Job(params, terrain, builder.context(), works, marshal);
                if (System.nanoTime() >= deadline)
                {
                    return false;
                }
            }
            return search.step(deadline);
        }
    }

    /** Factions queued by {@link #queueForTest}: searched without the day's roll. */
    private static final java.util.Set<String> FORCED = new java.util.HashSet<>();

    /**
     * GameTests: queues a faction's search as its council day would, but without the day's roll, so the search runs in
     * the server tick's slices; also resets the worst ticks, so {@link #worstTickNanos} and {@link #worstFoundNanos} measure
     * from here.
     */
    public static void queueForTest(final String factionId)
    {
        FORCED.add(factionId);
        QUEUE.addLast(factionId);
        worstTickNanos = 0;
        worstFoundNanos = 0;
    }

    static void clear()
    {
        FORCED.clear();
        QUEUE.clear();
        job = null;
        LAST.clear();
        searches = 0;
        searchNanos = 0;
        worstTickNanos = 0;
        worstFoundNanos = 0;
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

    /**
     * Each tick: works on the current search within the budget, starting the next queued faction when free. A finished
     * search founds on the next tick, a tick of its own (R-O61: design 3.1's check and the founding are one step, not
     * sliced; it was counted in the search's worst tick before and made the in-game test fail on a slow runner).
     */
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
        if (job != null && job.searched)
        {
            final Running done = job;
            job = null;
            try
            {
                finish(svc, done);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] outpost founding after the site search for {} failed: {}", done.faction, e.toString());
            }
            worstFoundNanos = Math.max(worstFoundNanos, System.nanoTime() - start);
            return;
        }
        final long deadline = start + NationsConfig.OUTPOST_SITE_MICROS.get() * 1000L;
        while (job == null && !QUEUE.isEmpty())
        {
            final String id = QUEUE.pollFirst();
            try
            {
                job = start(svc, id, svc.state().day, FORCED.remove(id), true);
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
                if (job.step(deadline))
                {
                    job.searched = true;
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
        final AiSites.ContextBuilder b = new AiSites.ContextBuilder(state, svc.content(), n, capital.dimension, e, Outposts.settings, day);
        return new Running(n.id, capital.dimension, day, act, b, p, AiSites.terrain(e), AiSites.works(n), AiSites.marshal(n));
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
            final TerritoryService.Dim d = svc.territory().dim(r.dimension);
            final SiteSearch.Terrain t = d == null || d.engine == null ? null : AiSites.terrain(d.engine);
            final AiSites.Attempt a = AiSites.attempt(svc.state(), p, ranked, r.dimension, t, (site, purpose) -> {
                final OutpostService.Founded f = OutpostService.found(svc, n, site, purpose);
                return new AiSites.Tried(f.check(), f.outpost());
            });
            outcome = a.outcome();
            if (a.outpost() != null)
            {
                final SiteSearch.Candidate c = a.site();
                founded = a.outpost().id;
                ColonyNations.LOGGER.info("[colonynations] outpost {} founded by {} at chunk {} {}: score {} (R {} L {} B {} D {}), {}{}",
                    a.outpost().name, n.name, c.chunkX(), c.chunkZ(), fmt(c.result().score()), fmt(c.terms().r()), fmt(c.terms().l()),
                    fmt(c.terms().b()), fmt(c.terms().d()), c.result().purpose(), c.terms().resource() == null ? "" : " (" + c.terms().resource() + ")");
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
        r.step(Long.MAX_VALUE);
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

    /** The longest founding tick after a search (R-O61). */
    public static long worstFoundNanos()
    {
        return worstFoundNanos;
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
