package com.aexm.colonynations.territory;

/**
 * Capital proximity (spec 03 section 4 "cost distance between their capitals"; docs/territory/design.md section 10.2):
 * the cheapest path between two capitals' chunks over the same terrain costs that shape influence. A step to one of the
 * 8 neighbours costs {@code step x (c(here) + c(next)) / 2} (step 1 or the square root of 2), the same rule as
 * {@link FieldJob}; {@code c} is the mean of the two factions' own costs for the chunk (each with its own naval
 * capacity and roads), so the distance is the same in both directions. Only sampled chunks are crossed: the territory
 * engine never loads a chunk to find a path (spec 03 hard constraint), and a capital pair whose corridor was never
 * sampled has no distance (infinity). A* with the octile distance times the cheapest chunk cost as the estimate, which
 * never overestimates, so the result equals Dijkstra's. Resumable: {@link #run} stops at a deadline and continues on
 * the next call. Pure.
 */
public final class CapitalPath
{
    public static final double INFINITY = Double.POSITIVE_INFINITY;
    private static final float SQRT2 = (float) Math.sqrt(2);

    /** The cost of one chunk for one side; negative = cannot enter. */
    public interface Costs
    {
        double cost(int x, int z);
    }

    private final int fromX;
    private final int fromZ;
    private final int toX;
    private final int toZ;
    private final Costs costs;
    private final double minCost;
    private final int maxNodes;
    private static final float NONE = Float.NaN;
    private final LongFloatMap best = new LongFloatMap(1024);
    private final LongFloatMap chunkCost = new LongFloatMap(1024);
    private final FloatHeap open = new FloatHeap();
    private boolean started;
    private boolean done;
    private double result = INFINITY;
    private int expanded;

    /**
     * @param costs    cost of a chunk (the service passes the mean of both factions' costs; negative = unsampled)
     * @param minCost  a lower bound of any chunk's cost ({@link TerrainRules#minCost})
     * @param maxNodes most chunks expanded before giving up (infinity)
     */
    public CapitalPath(final int fromX, final int fromZ, final int toX, final int toZ, final Costs costs, final double minCost, final int maxNodes)
    {
        this.fromX = fromX;
        this.fromZ = fromZ;
        this.toX = toX;
        this.toZ = toZ;
        this.costs = costs;
        this.minCost = Math.max(1e-3, minCost);
        this.maxNodes = Math.max(1, maxNodes);
    }

    private float estimate(final int x, final int z)
    {
        final int dx = Math.abs(x - toX);
        final int dz = Math.abs(z - toZ);
        final int diag = Math.min(dx, dz);
        return (float) (((dx + dz - 2 * diag) + SQRT2 * diag) * minCost);
    }

    private float cost(final int x, final int z)
    {
        final long k = Grid.key(x, z);
        float c = chunkCost.get(k, NONE);
        if (Float.isNaN(c))
        {
            c = (float) costs.cost(x, z);
            chunkCost.put(k, c);
        }
        return c;
    }

    /** Searches until done or until {@code deadline} (System.nanoTime) passes. Returns true when done. */
    public boolean run(final long deadline)
    {
        if (done)
        {
            return true;
        }
        if (!started)
        {
            started = true;
            if (cost(fromX, fromZ) < 0 || cost(toX, toZ) < 0)
            {
                done = true;
                return true;
            }
            best.put(Grid.key(fromX, fromZ), 0f);
            open.push(estimate(fromX, fromZ), Grid.key(fromX, fromZ));
        }
        int pops = 0;
        while (!open.isEmpty())
        {
            if ((++pops & 31) == 0 && System.nanoTime() > deadline)
            {
                return false;
            }
            final long k = open.peekValue();
            final float f = open.peekKey();
            open.pop();
            final int x = Grid.x(k);
            final int z = Grid.z(k);
            final float g = best.get(k, Float.POSITIVE_INFINITY);
            if (f > g + estimate(x, z) + 1e-3f)
            {
                continue; // a stale entry
            }
            if (x == toX && z == toZ)
            {
                result = g;
                done = true;
                return true;
            }
            if (++expanded > maxNodes)
            {
                done = true;
                return true;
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
                    final float c = cost(nx, nz);
                    if (c < 0)
                    {
                        continue;
                    }
                    final float step = (dx != 0 && dz != 0) ? SQRT2 : 1f;
                    final float ng = g + step * (here + c) * 0.5f;
                    final long nk = Grid.key(nx, nz);
                    if (ng < best.get(nk, Float.POSITIVE_INFINITY))
                    {
                        best.put(nk, ng);
                        open.push(ng + estimate(nx, nz), nk);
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

    /** The cost distance, or {@link #INFINITY} when no path was found (unsampled corridor, or more than maxNodes). */
    public double result()
    {
        return result;
    }

    public int expanded()
    {
        return expanded;
    }
}
