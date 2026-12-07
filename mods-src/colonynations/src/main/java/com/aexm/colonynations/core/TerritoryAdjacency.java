package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BorderDisputeEvent;
import com.aexm.colonynations.api.event.HostilityEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.Adjacency;
import com.aexm.colonynations.territory.BorderDay;
import com.aexm.colonynations.territory.BorderEffects;
import com.aexm.colonynations.territory.CapitalPath;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.Traffic;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.util.Rng;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Territory Phase 4 on the server (spec 03 section 4; docs/territory/design.md section 10): keeps each dimension's
 * {@link Adjacency} counts current as the map changes, runs the daily border effects ({@link BorderDay}), finds
 * capital-to-capital cost distances a slice per tick ({@link CapitalPath}), counts crossing traffic ({@link Traffic})
 * and answers the API and the other systems' hooks (trade routes, project value). Config {@code territory.adjacency}.
 */
public final class TerritoryAdjacency
{
    private static final int SEEN_CAP = 4096;

    private final NationsService svc;
    private final Traffic traffic = new Traffic();
    private final Map<String, Double> capitalDistance = new HashMap<>();
    private final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private final Set<String> seenCaravans = new LinkedHashSet<>();
    private Job running;
    private long disputes;
    private long pathsDone;
    private long pathNanos;
    private int errors;

    /** One capital-to-capital search. */
    private record Job(String key, String dim, CapitalPath path)
    {
    }

    /** What the API returns for a pair, oriented as asked: (a, b). */
    public record View(Adjacency.Counts counts, double capitalDistance, int outposts, double crossingsPerDay, double proximity)
    {
    }

    TerritoryAdjacency(final NationsService svc)
    {
        this.svc = svc;
        // spec 03 section 4.1: border projects are worth more between neighbours (project/Projects reads this)
        Projects.borderValue = (a, b) -> enabled() ? BorderEffects.projectBonus(NationsConfig.adjacencyParams(), counts(a, b).border()) : 0;
        // spec 03 section 4.1: contested chunks with a player make the player's border dispute event possible
        com.aexm.colonynations.event.Events.contestedWith = (a, b) -> enabled() && counts(a, b).contested() > 0;
    }

    static boolean enabled()
    {
        return NationsConfig.territory() && (!NationsConfig.loaded() || NationsConfig.ADJACENCY.get());
    }

    // ------------------------------------------------------------------------------------------------ counts

    /** The engine changed these regions of a dimension. */
    void noteChanged(final TerritoryService.Dim d, final Iterable<Long> regions)
    {
        d.adjacency.update(d.engine.map, regions);
    }

    /** Counts between two factions over every dimension, oriented (a, b). */
    public Adjacency.Counts counts(final String a, final String b)
    {
        int border = 0;
        int ac = 0;
        int bc = 0;
        for (final TerritoryService.Dim d : svc.territory().dims().values())
        {
            final Adjacency.Counts c = d.adjacency.between(d.engine.map, a, b);
            border += c.border();
            ac += c.aContested();
            bc += c.bContested();
        }
        return new Adjacency.Counts(border, ac, bc);
    }

    /** Every touching pair over every dimension, keyed by {@link BorderDay#key}, oriented to the key's order. */
    Map<String, Adjacency.Counts> allPairs()
    {
        final Map<String, Adjacency.Counts> out = new LinkedHashMap<>();
        for (final TerritoryService.Dim d : svc.territory().dims().values())
        {
            for (final Map.Entry<String[], Adjacency.Counts> e : d.adjacency.pairs(d.engine.map))
            {
                final String a = e.getKey()[0];
                final String b = e.getKey()[1];
                final String k = BorderDay.key(a, b);
                final Adjacency.Counts c = k.startsWith(a + "|") ? e.getValue() : e.getValue().flip();
                out.merge(k, c, (x, y) -> new Adjacency.Counts(x.border() + y.border(), x.aContested() + y.aContested(),
                    x.bContested() + y.bContested()));
            }
        }
        return out;
    }

    /** The pair as the API and the admin command show it; {@code proximity} = how close b is to a (spec 04 input). */
    public View view(final String a, final String b)
    {
        final Adjacency.Counts c = counts(a, b);
        final double dist = capitalDistance.getOrDefault(BorderDay.key(a, b), CapitalPath.INFINITY);
        // Outposts Phase 3b (design 10.2): b's standing outposts within pressureChunks of a chunk a owns.
        final int outposts = com.aexm.colonynations.outpost.Pressure.near(svc.state(), svc.content(), b, a);
        final long day = svc.state().day;
        return new View(c, dist, outposts, traffic.perDay(a, b, day), BorderEffects.proximity(NationsConfig.adjacencyParams(), c, dist, outposts));
    }

    /** Factions that touch {@code faction} (shared border or contested chunks), with the pair's view. */
    public Map<String, View> neighbours(final String faction)
    {
        final Map<String, View> out = new LinkedHashMap<>();
        for (final String k : allPairs().keySet())
        {
            final int bar = k.indexOf('|');
            final String a = k.substring(0, bar);
            final String b = k.substring(bar + 1);
            if (a.equals(faction) || b.equals(faction))
            {
                final String other = a.equals(faction) ? b : a;
                out.put(other, view(faction, other));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ hooks

    /** Caravans between two factions that share a border are safer (spec 03 section 4.1 "trade cheaper"). */
    public Caravans.Route borderRoute(final String a, final String b, final Caravans.Route base)
    {
        if (!enabled() || a == null || b == null || a.equals(b))
        {
            return base;
        }
        final double m = BorderEffects.caravanRisk(NationsConfig.adjacencyParams(), counts(a, b).border());
        return m >= 1 ? base : new Caravans.Route(base.speed(), base.risk() * m, base.distance());
    }

    /** A player stepped from one faction's land straight into another's (from TerritorySync). */
    void crossing(final String from, final String to)
    {
        traffic.record(from, to, svc.state().day);
    }

    // ------------------------------------------------------------------------------------------------ daily and per tick

    /** Once a day: apply the border effects and queue the capital searches. */
    void day(final Map<String, TerritoryService.Dim> dims, final long day)
    {
        if (!enabled())
        {
            return;
        }
        try
        {
            final WorldState state = svc.state();
            final List<BorderDay.Dispute> happened = BorderDay.run(state, svc.content(), day, NationsConfig.adjacencyParams(), allPairs(),
                (kind, actor, target) -> !NeoForge.EVENT_BUS.post(new HostilityEvent(kind, actor, target)).isCanceled(),
                Rng.forKey(svc.server().overworld().getSeed(), day, 0, "colonynations:border"), DiplomacyService.cap());
            for (final BorderDay.Dispute x : happened)
            {
                disputes++;
                NeoForge.EVENT_BUS.post(new BorderDisputeEvent(x.actor(), x.victim(), x.contested()));
            }
            queueCapitalPaths(state, dims);
            svc.markDirty();
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] border adjacency day failed; skipping", e);
            }
        }
    }

    /** Pairs of factions whose capitals lie in one dimension within {@code capitalPairChunks} of each other. */
    private void queueCapitalPaths(final WorldState state, final Map<String, TerritoryService.Dim> dims)
    {
        jobs.clear();
        running = null;
        final int close = NationsConfig.loaded() ? NationsConfig.ADJ_CLOSE_CHUNKS.get() : 80;
        final int maxNodes = NationsConfig.loaded() ? NationsConfig.ADJ_PATH_MAX_NODES.get() : 20000;
        final List<Nation> live = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (!n.ended() && n.capital != null && state.settlement(n.capital) != null)
            {
                live.add(n);
            }
        }
        final Set<String> wanted = new LinkedHashSet<>();
        for (int i = 0; i < live.size(); i++)
        {
            for (int j = i + 1; j < live.size(); j++)
            {
                final Settlement ca = state.settlement(live.get(i).capital);
                final Settlement cb = state.settlement(live.get(j).capital);
                final TerritoryService.Dim d = ca.dimension == null ? null : dims.get(ca.dimension);
                if (d == null || !ca.dimension.equals(cb.dimension))
                {
                    continue;
                }
                final int ax = ca.x >> 4;
                final int az = ca.z >> 4;
                final int bx = cb.x >> 4;
                final int bz = cb.z >> 4;
                if (Math.max(Math.abs(ax - bx), Math.abs(az - bz)) > close)
                {
                    continue;
                }
                final String a = live.get(i).id;
                final String b = live.get(j).id;
                final String key = BorderDay.key(a, b);
                wanted.add(key);
                final TerritoryEngine e = d.engine;
                jobs.add(new Job(key, d.id, new CapitalPath(ax, az, bx, bz, (x, z) -> {
                    final double c1 = e.cost(x, z, a);
                    final double c2 = e.cost(x, z, b);
                    return c1 < 0 || c2 < 0 ? -1 : (c1 + c2) / 2;
                }, (minCost(e, a) + minCost(e, b)) / 2, maxNodes)));
            }
        }
        capitalDistance.keySet().retainAll(wanted);
    }

    /** The least cost of any chunk for a faction: a road's only if it has roads (CapitalPath's estimate). */
    private static double minCost(final TerritoryEngine e, final String faction)
    {
        final com.aexm.colonynations.territory.Influence.FactionInput in = e.input(faction);
        return e.rules().minCost(in == null || !in.roads.isEmpty());
    }

    /** Runs queued capital searches within the per-tick time ({@code pathMicrosPerTick}). */
    void step()
    {
        if (!enabled() || running == null && jobs.isEmpty())
        {
            return;
        }
        final long start = System.nanoTime();
        final long deadline = start + (NationsConfig.loaded() ? NationsConfig.ADJ_PATH_MICROS.get() : 100) * 1000L;
        try
        {
            while (System.nanoTime() < deadline)
            {
                if (running == null)
                {
                    running = jobs.poll();
                    if (running == null)
                    {
                        break;
                    }
                }
                if (!running.path.run(deadline))
                {
                    break;
                }
                capitalDistance.put(running.key, running.path.result());
                pathsDone++;
                running = null;
            }
        }
        catch (final RuntimeException e)
        {
            running = null;
            if (errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] capital distance search failed; skipping it", e);
            }
        }
        pathNanos += System.nanoTime() - start;
    }

    /** Queues the capital searches and runs them all now (GameTests). */
    public void capitalDistancesNow()
    {
        queueCapitalPaths(svc.state(), svc.territory().dims());
        finishPaths();
    }

    /** Runs every queued capital search now (GameTests). */
    public void finishPaths()
    {
        final long start = System.nanoTime();
        while (running != null || !jobs.isEmpty())
        {
            if (running == null)
            {
                running = jobs.poll();
            }
            running.path.run(Long.MAX_VALUE);
            capitalDistance.put(running.key, running.path.result());
            pathsDone++;
            running = null;
        }
        pathNanos += System.nanoTime() - start;
    }

    /** New caravans since the last look count as crossings between their two factions (every 200 ticks). */
    void scanCaravans(final WorldState state)
    {
        for (final Caravan c : state.caravans)
        {
            if (c.id != null && seenCaravans.add(c.id))
            {
                traffic.record(c.nation, c.playerNation, c.sentDay);
            }
        }
        if (seenCaravans.size() > SEEN_CAP)
        {
            final Iterator<String> it = seenCaravans.iterator();
            while (seenCaravans.size() > SEEN_CAP && it.hasNext())
            {
                it.next();
                it.remove();
            }
        }
    }

    /** {disputes, capital searches done, microseconds spent on them} since start. */
    public long[] stats()
    {
        return new long[] {disputes, pathsDone, pathNanos / 1000};
    }
}
