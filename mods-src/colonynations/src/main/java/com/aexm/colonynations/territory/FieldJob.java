package com.aexm.colonynations.territory;

import java.util.ArrayList;
import java.util.List;

/**
 * Influence propagation for one faction (spec 03 section 2.3; docs/territory/design.md section 3.2): a multi-source
 * Dijkstra over the chunk grid, run a slice at a time. Pure.
 * <p>
 * Max over sources, not a soft sum: I(c) = max_s S_s x exp(-D_s(c) / lambda). Because one faction has one lambda,
 * max_s S_s exp(-D_s/lambda) = S_max x exp(-min_s (D_s + lambda ln(S_max / S_s)) / lambda), so one Dijkstra whose
 * sources start at distance d0_s = lambda x ln(S_max / S_s) gives the exact maximum. A soft sum would need one search
 * per source and lets a cluster of hamlets outweigh a city; the maximum keeps each settlement's own reach.
 * <p>
 * Edges join the 8 neighbours; entering costs step x (c_from + c_to) / 2 with step 1 (side) or sqrt 2 (diagonal).
 * The search stops at D_max = lambda x ln(S_max / I_min) and never leaves the footprint: chunks within
 * min(maxRadius, ceil(lambda x ln(S_s / I_min))) chunks of a source (one plains chunk costs 1), plus two chunks either
 * side of the faction's roads. Unsampled chunks are not entered.
 */
public final class FieldJob
{
    private static final float INF = Float.POSITIVE_INFINITY;
    private static final float SQRT2 = (float) Math.sqrt(2);

    private final Influence.FactionInput faction;
    private final TerrainCache terrain;
    private final TerrainRules rules;
    private final Influence.Params params;
    private final Grid.Bytes foot = new Grid.Bytes();
    private final List<Long> footprint = new ArrayList<>();
    private final Grid.Floats dist = new Grid.Floats(INF);
    private final Grid.Floats costs = new Grid.Floats(-1f);
    private final Grid.Bytes wet = new Grid.Bytes();
    private final FloatHeap heap = new FloatHeap();
    private final InfluenceField out;
    private final double sMax;
    private final double dMax;
    private int missingCursor;
    private int requestCursor;
    private boolean started;
    private boolean done;
    private long pops;

    public FieldJob(final Influence.FactionInput faction, final TerrainCache terrain, final TerrainRules rules, final Influence.Params params)
    {
        this.faction = faction;
        this.terrain = terrain;
        this.rules = rules;
        this.params = params;
        this.out = new InfluenceField(faction.id, faction.signature());
        this.sMax = faction.strongest();
        this.dMax = Influence.maxDistance(sMax, faction.lambda, params.minInfluence());
        for (final Influence.Source s : faction.sources)
        {
            final int r = (int) Math.min(params.maxRadius(), Math.ceil(Influence.maxDistance(s.strength(), faction.lambda, params.minInfluence())));
            mark(s.x(), s.z(), r);
        }
        for (final long road : faction.roads)
        {
            mark(Grid.x(road), Grid.z(road), 2);
        }
    }

    private void mark(final int cx, final int cz, final int r)
    {
        final int r2 = r * r;
        for (int dx = -r; dx <= r; dx++)
        {
            for (int dz = -r; dz <= r; dz++)
            {
                if (dx * dx + dz * dz <= r2 && foot.get(cx + dx, cz + dz) == 0)
                {
                    foot.set(cx + dx, cz + dz, (byte) 1);
                    footprint.add(Grid.key(cx + dx, cz + dz));
                }
            }
        }
    }

    public String faction()
    {
        return faction.id;
    }

    public int footprintSize()
    {
        return footprint.size();
    }

    /** The next footprint chunks that still need a terrain sample (at most {@code max}); empty when all are sampled. */
    public List<Long> missing(final int max)
    {
        return missingFrom(max);
    }

    /**
     * The next footprint chunks that still need a sample and were not handed out yet (at most {@code max}, none in
     * {@code skip}); moves the request cursor past them, so chunks with a worker are not scanned again every slice.
     * Empty when every missing chunk is out (or all are sampled). {@link #rewindRequests} hands the skipped-over ones
     * out again.
     */
    public List<Long> request(final int max, final java.util.Set<Long> skip)
    {
        sampled();
        requestCursor = Math.max(requestCursor, missingCursor);
        final List<Long> need = new ArrayList<>();
        while (requestCursor < footprint.size() && need.size() < max)
        {
            final long k = footprint.get(requestCursor++);
            if (!terrain.sampled(Grid.x(k), Grid.z(k)) && !skip.contains(k))
            {
                need.add(k);
            }
        }
        return need;
    }

    /** Lets {@link #request} hand out again every chunk still missing (a slice ended mid-batch, or the worker stopped). */
    public void rewindRequests()
    {
        requestCursor = missingCursor;
    }

    private List<Long> missingFrom(final int max)
    {
        sampled();
        final List<Long> need = new ArrayList<>();
        for (int j = missingCursor; j < footprint.size() && need.size() < max; j++)
        {
            final long k = footprint.get(j);
            if (!terrain.sampled(Grid.x(k), Grid.z(k)))
            {
                need.add(k);
            }
        }
        return need;
    }

    /** True once every footprint chunk is sampled. */
    public boolean sampled()
    {
        while (missingCursor < footprint.size())
        {
            final long k = footprint.get(missingCursor);
            if (!terrain.sampled(Grid.x(k), Grid.z(k)))
            {
                return false;
            }
            missingCursor++;
        }
        return true;
    }

    private float cost(final int x, final int z)
    {
        float c = costs.get(x, z);
        if (c < 0)
        {
            c = (float) rules.cost(terrain.rule(x, z), terrain.slope(x, z), faction.naval, faction.roads.contains(Grid.key(x, z)));
            costs.set(x, z, c);
        }
        return c;
    }

    private boolean water(final int x, final int z)
    {
        return rules.water(terrain.rule(x, z)) != TerrainRules.WATER_NONE;
    }

    /** Runs the search until done or until {@code deadline} (System.nanoTime) passes. Returns true when done. */
    public boolean run(final long deadline)
    {
        if (done)
        {
            return true;
        }
        if (!started)
        {
            started = true;
            for (final Influence.Source s : faction.sources)
            {
                if (!terrain.sampled(s.x(), s.z()))
                {
                    continue;
                }
                final float d0 = (float) (faction.lambda * Math.log(sMax / Math.max(1e-9, s.strength())));
                if (d0 < dist.get(s.x(), s.z()))
                {
                    dist.set(s.x(), s.z(), d0);
                    wet.set(s.x(), s.z(), (byte) (water(s.x(), s.z()) ? 1 : 0));
                    heap.push(d0, Grid.key(s.x(), s.z()));
                }
            }
        }
        while (!heap.isEmpty())
        {
            if ((++pops & 31) == 0 && System.nanoTime() > deadline)
            {
                return false;
            }
            final float d = heap.peekKey();
            final long k = heap.peekValue();
            heap.pop();
            final int x = Grid.x(k);
            final int z = Grid.z(k);
            if (d > dist.get(x, z))
            {
                continue;
            }
            if (d > dMax)
            {
                break;
            }
            final float inf = (float) (sMax * Math.exp(-d / faction.lambda));
            if (out.influence.get(x, z) == 0f)
            {
                out.chunks++;
            }
            out.influence.set(x, z, inf);
            if (wet.get(x, z) != 0)
            {
                out.wet.set(x, z, (byte) 1);
            }
            final float here = cost(x, z);
            for (int dx = -1; dx <= 1; dx++)
            {
                for (int dz = -1; dz <= 1; dz++)
                {
                    if (dx == 0 && dz == 0)
                    {
                        continue;
                    }
                    final int nx = x + dx;
                    final int nz = z + dz;
                    if (foot.get(nx, nz) == 0 || !terrain.sampled(nx, nz))
                    {
                        continue;
                    }
                    final float step = (dx != 0 && dz != 0) ? SQRT2 : 1f;
                    final float nd = d + step * (here + cost(nx, nz)) * 0.5f;
                    if (nd < dist.get(nx, nz) && nd <= dMax)
                    {
                        dist.set(nx, nz, nd);
                        wet.set(nx, nz, (byte) ((wet.get(x, z) != 0 || water(nx, nz)) ? 1 : 0));
                        heap.push(nd, Grid.key(nx, nz));
                    }
                }
            }
        }
        done = true;
        return true;
    }

    public boolean done()
    {
        return done;
    }

    public InfluenceField result()
    {
        return out;
    }
}
