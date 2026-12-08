package com.aexm.colonynations.overhaul.region;

import com.aexm.colonynations.territory.TerrainRules;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Region and province generation of spec 10 section 1.1 (docs/overhaul/design.md section 1.1). Everything is a
 * function of the world seed and the parcel estimates in fixed windows, so the answer for a cell never depends on which
 * cells were generated before it or in what order (spec: "deterministic from the world seed"):
 * <ul>
 *   <li>a cell's site depends on the 5 x 5 parcel windows of its candidates;</li>
 *   <li>a site's cost field (Dijkstra) depends on the parcels within {@code windowParcels} of it, plus one parcel for
 *       slopes, plus two for island sites' suitability;</li>
 *   <li>a parcel's region is the site with the lowest cost distance among the sites whose windows hold it;</li>
 *   <li>a province depends on which site cells have a site within three province cells (D-V19).</li>
 * </ul>
 * Not thread safe; the server runs one generator per dimension on the region worker thread. Pure: terrain comes from a
 * {@link Sampler}, which on the server reads only the generator's plan and never loads a chunk.
 */
public final class RegionGenerator
{
    /** Estimates one parcel at its centre block; returns a {@link ParcelSample}. Throws on failure. */
    @FunctionalInterface
    public interface Sampler
    {
        long sample(int parcelX, int parcelZ);
    }

    /** A cell's region site; {@link #NONE} for a cell without one. */
    public record Site(int cellX, int cellZ, int parcelX, int parcelZ, int chunkX, int chunkZ, double suit, long hash)
    {
    }

    public static final Site NONE = new Site(0, 0, 0, 0, 0, 0, 0, 0);
    private static final float INF = Float.POSITIVE_INFINITY;
    private static final double SQRT2 = Math.sqrt(2);
    private static final int FIELDS_KEPT = 48;

    private final RegionParams p;
    private final TerrainRules rules;
    private final BiomeProfiles profiles;
    private final RegionNames names;
    private final long seed;
    private final Sampler sampler;
    private final ParcelCache cache;
    private final Map<Long, Site> sites = new HashMap<>();
    private final Map<Long, Boolean> exists = new HashMap<>();
    private final Map<Long, Field> fields = new LinkedHashMap<>(64, 0.75f, true);
    private long samples;
    private long sampleNanos;

    public RegionGenerator(final RegionParams params, final TerrainRules rules, final BiomeProfiles profiles, final RegionNames names,
                           final long seed, final Sampler sampler)
    {
        this.p = params.normalized();
        this.rules = rules;
        this.profiles = profiles;
        this.names = names;
        this.seed = seed;
        this.sampler = sampler;
        this.cache = new ParcelCache(400_000);
    }

    public RegionParams params()
    {
        return p;
    }

    /** Parcel estimates made so far and their time (nanoseconds). */
    public long samples()
    {
        return samples;
    }

    public long sampleNanos()
    {
        return sampleNanos;
    }

    public static long cellKey(final int x, final int z)
    {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** The text that changes when anything that shapes the regions changes. */
    public String signature()
    {
        return p.signature() + "|" + rules.signature() + "|" + profiles.signature() + "|" + names.signature();
    }

    /**
     * Uses a site already saved for a cell instead of choosing one (the store's sites win after a datapack or config
     * change, so cells generated later still meet the regions generated before it).
     */
    public void pinSite(final int cellX, final int cellZ, final int chunkX, final int chunkZ, final double suit, final long hash)
    {
        sites.put(cellKey(cellX, cellZ), new Site(cellX, cellZ, Math.floorDiv(chunkX, p.parcelChunks()), Math.floorDiv(chunkZ, p.parcelChunks()),
            chunkX, chunkZ, suit, hash));
    }

    /** A cell saved without a site keeps having none (the counterpart of {@link #pinSite}). */
    public void pinNone(final int cellX, final int cellZ)
    {
        sites.put(cellKey(cellX, cellZ), NONE);
    }

    long sample(final int px, final int pz)
    {
        final long key = ParcelCache.key(px, pz);
        long s = cache.get(key);
        if (s == ParcelSample.MISSING)
        {
            final long t0 = System.nanoTime();
            s = sampler.sample(px, pz);
            sampleNanos += System.nanoTime() - t0;
            samples++;
            cache.put(key, s);
        }
        return s;
    }

    private boolean ocean(final long s)
    {
        return rules.water(ParcelSample.rule(s)) == TerrainRules.WATER_OCEAN;
    }

    private boolean wet(final long s)
    {
        return ParcelSample.depth(s) > 0 || rules.water(ParcelSample.rule(s)) != TerrainRules.WATER_NONE;
    }

    // ------------------------------------------------------------------------------------------------ step 1: sites

    /** Design 1.1: flat = 1 - min(1, roughness / roughnessFull). */
    public static double flat(final RegionParams p, final double roughness)
    {
        return 1 - Math.min(1, roughness / p.roughnessFull());
    }

    /** Design 1.1: resources = min(1, sum of the window's mean resource values / 3). */
    public static double resources(final double sum)
    {
        return Math.min(1, sum / 3.0);
    }

    /** Design 1.1: suit = wFlat x flat + wWater x water + wBiome x biome + wResources x resources. */
    public static double suit(final RegionParams p, final double flat, final double water, final double biome, final double resources)
    {
        return p.wFlat() * flat + p.wWater() * water + p.wBiome() * biome + p.wResources() * resources;
    }

    /** Suitability of a parcel as a site (design 1.1 step 1); 0 on water or rougher than {@code levelledRoughness}. */
    public double score(final int px, final int pz)
    {
        final long own = sample(px, pz);
        if (wet(own))
        {
            return 0;
        }
        final int r = RegionParams.SCORE_RADIUS;
        double sum = 0;
        double sumSq = 0;
        int n = 0;
        boolean fresh = false;
        boolean coast = false;
        double res = 0;
        for (int dz = -r; dz <= r; dz++)
        {
            for (int dx = -r; dx <= r; dx++)
            {
                final long s = sample(px + dx, pz + dz);
                final int h = ParcelSample.surface(s);
                sum += h;
                sumSq += (double) h * h;
                n++;
                final int water = rules.water(ParcelSample.rule(s));
                final boolean isWet = ParcelSample.depth(s) > 0 || water != TerrainRules.WATER_NONE;
                if (dx != 0 || dz != 0)
                {
                    if (water == TerrainRules.WATER_RIVER || (ParcelSample.depth(s) > 0 && water != TerrainRules.WATER_OCEAN))
                    {
                        fresh = true;
                    }
                    if (water == TerrainRules.WATER_OCEAN)
                    {
                        coast = true;
                    }
                }
                res += resourceSum(s, isWet);
            }
        }
        final double mean = sum / n;
        final double roughness = Math.sqrt(Math.max(0, sumSq / n - mean * mean));
        if (roughness > p.levelledRoughness())
        {
            return 0;
        }
        final double water = fresh ? 1.0 : coast ? 0.5 : 0.0;
        final double biome = profiles.get(ParcelSample.profile(own)).habitability();
        return suit(p, flat(p, roughness), water, biome, resources(res / n));
    }

    /** Farmland + timber + stone + ore (dry parcels), fish (wet parcels) and emerald of one parcel. */
    private double resourceSum(final long s, final boolean isWet)
    {
        final BiomeProfiles.Profile prof = profiles.get(ParcelSample.profile(s));
        final double land = isWet ? 0 : prof.farmland() + prof.timber() + prof.stone() + prof.ore();
        return land + (isWet ? prof.fish() : 0) + (ParcelSample.emerald(s) ? 1 : 0);
    }

    private void addResources(final long s, final double[] sums)
    {
        final boolean isWet = wet(s);
        final BiomeProfiles.Profile prof = profiles.get(ParcelSample.profile(s));
        if (!isWet)
        {
            sums[0] += prof.farmland();
            sums[1] += prof.timber();
            sums[2] += prof.stone();
            sums[3] += prof.ore();
        }
        else
        {
            sums[4] += prof.fish();
        }
        if (ParcelSample.emerald(s))
        {
            sums[5] += 1;
        }
    }

    private long candidateHash(final int cx, final int cz, final int k)
    {
        return Rng.hash(seed, cellKey(cx, cz), k, "cn_region_site");
    }

    /** Candidate k of a cell, in chunks: {x, z}. */
    private int[] candidate(final int cx, final int cz, final long h)
    {
        final int span = Math.max(1, p.cellChunks() - 2 * p.cellMargin());
        final int ox = p.cellMargin() + (int) Long.remainderUnsigned(h, span);
        final int oz = p.cellMargin() + (int) Long.remainderUnsigned(Rng.mix(h), span);
        return new int[] {cx * p.cellChunks() + ox, cz * p.cellChunks() + oz};
    }

    /** The cell's site, or {@link #NONE} (design 1.1 step 1). */
    public Site site(final int cx, final int cz)
    {
        final long key = cellKey(cx, cz);
        final Site known = sites.get(key);
        if (known != null)
        {
            return known;
        }
        Site best = NONE;
        for (int k = 0; k < p.siteCandidates(); k++)
        {
            final long h = candidateHash(cx, cz, k);
            final int[] c = candidate(cx, cz, h);
            final int px = Math.floorDiv(c[0], p.parcelChunks());
            final int pz = Math.floorDiv(c[1], p.parcelChunks());
            final double s = score(px, pz);
            if (s <= 0)
            {
                continue;
            }
            if (best == NONE || s > best.suit() || (s == best.suit() && h < best.hash()))
            {
                best = new Site(cx, cz, px, pz, c[0], c[1], s, h);
            }
        }
        sites.put(key, best);
        exists.put(key, best != NONE);
        return best;
    }

    /** Whether the cell has a site, stopping at the first candidate that scores above 0 (provinces need only this). */
    public boolean hasSite(final int cx, final int cz)
    {
        final long key = cellKey(cx, cz);
        final Site known = sites.get(key);
        if (known != null)
        {
            return known != NONE;
        }
        final Boolean e = exists.get(key);
        if (e != null)
        {
            return e;
        }
        boolean any = false;
        for (int k = 0; k < p.siteCandidates() && !any; k++)
        {
            final int[] c = candidate(cx, cz, candidateHash(cx, cz, k));
            any = score(Math.floorDiv(c[0], p.parcelChunks()), Math.floorDiv(c[1], p.parcelChunks())) > 0;
        }
        exists.put(key, any);
        return any;
    }

    // ------------------------------------------------------------------------------------------- step 2: cost fields

    /** One site's cost distances over its window, the "reached across water" flag and its islands. */
    public final class Field
    {
        final Site site;
        final int ox;
        final int oz;
        final int n;
        final float[] dist;
        final boolean[] overseas;
        final byte[] island;
        final List<Site> islands = new ArrayList<>();

        Field(final Site site)
        {
            this.site = site;
            final int w = p.windowParcels();
            this.n = 2 * w + 1;
            this.ox = site.parcelX() - w;
            this.oz = site.parcelZ() - w;
            this.dist = new float[n * n];
            this.overseas = new boolean[n * n];
            this.island = new byte[n * n];
            grow();
            findIslands();
        }

        public boolean holds(final int px, final int pz)
        {
            return px >= ox && pz >= oz && px < ox + n && pz < oz + n;
        }

        /** Cost distance from the site, or +infinity. */
        public float dist(final int px, final int pz)
        {
            return holds(px, pz) ? dist[(pz - oz) * n + (px - ox)] : INF;
        }

        int islandAt(final int px, final int pz)
        {
            return holds(px, pz) ? island[(pz - oz) * n + (px - ox)] : 0;
        }

        private void grow()
        {
            final int size = n * n;
            final float[] cost = new float[size];
            final boolean[] sea = new boolean[size];
            final double block = p.parcelChunks() * 16.0;
            for (int z = 0; z < n; z++)
            {
                for (int x = 0; x < n; x++)
                {
                    final int px = ox + x;
                    final int pz = oz + z;
                    final long s = sample(px, pz);
                    final int h = ParcelSample.surface(s);
                    int worst = 0;
                    worst = Math.max(worst, Math.abs(ParcelSample.surface(sample(px + 1, pz)) - h));
                    worst = Math.max(worst, Math.abs(ParcelSample.surface(sample(px - 1, pz)) - h));
                    worst = Math.max(worst, Math.abs(ParcelSample.surface(sample(px, pz + 1)) - h));
                    worst = Math.max(worst, Math.abs(ParcelSample.surface(sample(px, pz - 1)) - h));
                    cost[z * n + x] = (float) (rules.cost(ParcelSample.rule(s), worst / block, false, false) * p.parcelChunks());
                    sea[z * n + x] = ocean(s);
                }
            }
            Arrays.fill(dist, INF);
            final boolean[] done = new boolean[size];
            final LongHeap heap = new LongHeap(size);
            final int start = (site.parcelZ() - oz) * n + (site.parcelX() - ox);
            dist[start] = 0;
            heap.push(entry(0, start));
            while (!heap.isEmpty())
            {
                final long e = heap.pop();
                final int u = (int) e;
                if (done[u])
                {
                    continue;
                }
                done[u] = true;
                final int ux = u % n;
                final int uz = u / n;
                final float du = dist[u];
                for (int dz = -1; dz <= 1; dz++)
                {
                    for (int dx = -1; dx <= 1; dx++)
                    {
                        if (dx == 0 && dz == 0)
                        {
                            continue;
                        }
                        final int vx = ux + dx;
                        final int vz = uz + dz;
                        if (vx < 0 || vz < 0 || vx >= n || vz >= n)
                        {
                            continue;
                        }
                        final int v = vz * n + vx;
                        if (done[v])
                        {
                            continue;
                        }
                        final float nd = du + (float) (dx != 0 && dz != 0 ? cost[v] * SQRT2 : cost[v]);
                        final boolean over = overseas[u] || sea[v];
                        if (nd < dist[v])
                        {
                            dist[v] = nd;
                            overseas[v] = over;
                            heap.push(entry(nd, v));
                        }
                        else if (nd == dist[v] && overseas[v] && !over)
                        {
                            overseas[v] = false;
                        }
                    }
                }
            }
        }

        /** Design 1.1: land reached only across the sea, in groups of at least {@code islandMinParcels}, is an island. */
        private void findIslands()
        {
            final int size = n * n;
            final boolean[] seen = new boolean[size];
            final int[] queue = new int[size];
            for (int i = 0; i < size && islands.size() < 120; i++)
            {
                if (seen[i] || !candidate(i))
                {
                    continue;
                }
                int head = 0;
                int tail = 0;
                queue[tail++] = i;
                seen[i] = true;
                while (head < tail)
                {
                    final int u = queue[head++];
                    final int ux = u % n;
                    final int uz = u / n;
                    final int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (final int[] st : steps)
                    {
                        final int vx = ux + st[0];
                        final int vz = uz + st[1];
                        if (vx < 0 || vz < 0 || vx >= n || vz >= n)
                        {
                            continue;
                        }
                        final int v = vz * n + vx;
                        if (!seen[v] && candidate(v))
                        {
                            seen[v] = true;
                            queue[tail++] = v;
                        }
                    }
                }
                if (tail < p.islandMinParcels())
                {
                    continue;
                }
                final byte index = (byte) (islands.size() + 1);
                Site best = null;
                int first = Integer.MAX_VALUE;
                for (int q = 0; q < tail; q++)
                {
                    final int c = queue[q];
                    island[c] = index;
                    first = Math.min(first, c);
                }
                for (int q = 0; q < tail; q++)
                {
                    final int c = queue[q];
                    final int px = ox + c % n;
                    final int pz = oz + c / n;
                    final double s = score(px, pz);
                    final long h = Rng.hash(seed, px, pz, "cn_island_site");
                    if (s > 0 && (best == null || s > best.suit() || (s == best.suit() && h < best.hash())))
                    {
                        best = islandSite(px, pz, s, h);
                    }
                }
                if (best == null)
                {
                    final int px = ox + first % n;
                    final int pz = oz + first / n;
                    best = islandSite(px, pz, 0, Rng.hash(seed, px, pz, "cn_island_site"));
                }
                islands.add(best);
            }
        }

        private Site islandSite(final int px, final int pz, final double s, final long h)
        {
            final int half = p.parcelChunks() / 2;
            return new Site(site.cellX(), site.cellZ(), px, pz, px * p.parcelChunks() + half, pz * p.parcelChunks() + half, s, h);
        }

        private boolean candidate(final int i)
        {
            if (!overseas[i] || dist[i] == INF)
            {
                return false;
            }
            return !ocean(sample(ox + i % n, oz + i / n));
        }
    }

    private static long entry(final float d, final int index)
    {
        return ((long) Float.floatToIntBits(d) << 32) | index;
    }

    /** The cost field of a site (kept for the last {@value #FIELDS_KEPT} sites). */
    public Field field(final Site s)
    {
        final long key = cellKey(s.cellX(), s.cellZ());
        Field f = fields.get(key);
        if (f == null || f.site.parcelX() != s.parcelX() || f.site.parcelZ() != s.parcelZ())
        {
            f = new Field(s);
            fields.put(key, f);
            if (fields.size() > FIELDS_KEPT)
            {
                final var it = fields.entrySet().iterator();
                it.next();
                it.remove();
            }
        }
        return f;
    }

    // ------------------------------------------------------------------------------------------- the cell's regions

    public static String regionId(final int cellX, final int cellZ)
    {
        return "r" + cellX + "." + cellZ;
    }

    public static String islandId(final int cellX, final int cellZ, final int k)
    {
        return regionId(cellX, cellZ) + ".i" + k;
    }

    private static String provinceOfIsland(final String regionId)
    {
        return "p" + regionId.substring(1);
    }

    /** Generates one site cell: the region of each parcel, and the regions' records and provinces. */
    public CellResult cell(final int cx, final int cz)
    {
        final int reach = p.cellReach();
        final int cp = p.cellParcels();
        final int bx = cx * cp;
        final int bz = cz * cp;
        final int w = p.windowParcels();
        final List<Field> near = new ArrayList<>();
        for (int dz = -reach; dz <= reach; dz++)
        {
            for (int dx = -reach; dx <= reach; dx++)
            {
                final Site s = site(cx + dx, cz + dz);
                if (s == NONE)
                {
                    continue;
                }
                if (s.parcelX() + w < bx || s.parcelX() - w >= bx + cp || s.parcelZ() + w < bz || s.parcelZ() - w >= bz + cp)
                {
                    continue;
                }
                near.add(field(s));
            }
        }
        final int[] out = new int[cp * cp];
        final Map<String, Integer> index = new LinkedHashMap<>();
        final List<PartBuilder> builders = new ArrayList<>();
        for (int lz = 0; lz < cp; lz++)
        {
            for (int lx = 0; lx < cp; lx++)
            {
                final int px = bx + lx;
                final int pz = bz + lz;
                final long s = sample(px, pz);
                out[lz * cp + lx] = -1;
                if (ocean(s) && !nearLand(px, pz))
                {
                    continue;
                }
                Field best = null;
                float bestD = INF;
                for (final Field f : near)
                {
                    final float d = f.dist(px, pz);
                    if (d == INF)
                    {
                        continue;
                    }
                    if (best == null || d < bestD || (d == bestD && f.site.hash() < best.site.hash()))
                    {
                        best = f;
                        bestD = d;
                    }
                }
                if (best == null)
                {
                    continue;
                }
                final int k = best.islandAt(px, pz);
                final Site owner = k > 0 ? best.islands.get(k - 1) : best.site;
                final String id = k > 0 ? islandId(best.site.cellX(), best.site.cellZ(), k) : regionId(best.site.cellX(), best.site.cellZ());
                Integer at = index.get(id);
                if (at == null)
                {
                    at = builders.size();
                    index.put(id, at);
                    builders.add(new PartBuilder(id, owner, k > 0));
                }
                out[lz * cp + lx] = at;
                final PartBuilder b = builders.get(at);
                b.count++;
                addResources(s, b.sums);
            }
        }
        final List<CellResult.RegionPart> parts = new ArrayList<>();
        final Map<String, CellResult.ProvincePart> provinces = new LinkedHashMap<>();
        for (final PartBuilder b : builders)
        {
            final CellResult.ProvincePart prov;
            if (b.island)
            {
                final String pid = provinceOfIsland(b.id);
                prov = new CellResult.ProvincePart(pid, names.province(seed, pid), List.of(b.id), b.id, true);
            }
            else
            {
                prov = province(Math.floorDiv(b.site.cellX(), 2), Math.floorDiv(b.site.cellZ(), 2));
            }
            provinces.putIfAbsent(prov.id(), prov);
            final int climate = ParcelSample.climate(sample(b.site.parcelX(), b.site.parcelZ()));
            parts.add(new CellResult.RegionPart(b.id, names.region(seed, b.id), prov.id(), b.island, b.site.chunkX(), b.site.chunkZ(),
                b.site.suit(), b.site.hash(), climate, b.count, b.sums));
        }
        return new CellResult(cx, cz, out, List.copyOf(parts), List.copyOf(provinces.values()));
    }

    private boolean nearLand(final int px, final int pz)
    {
        final int r = p.coastParcels();
        for (int dz = -r; dz <= r; dz++)
        {
            for (int dx = -r; dx <= r; dx++)
            {
                if (!ocean(sample(px + dx, pz + dz)))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static final class PartBuilder
    {
        final String id;
        final Site site;
        final boolean island;
        int count;
        final double[] sums = new double[CellResult.RESOURCES.length];

        PartBuilder(final String id, final Site site, final boolean island)
        {
            this.id = id;
            this.site = site;
            this.island = island;
        }
    }

    // ------------------------------------------------------------------------------------------- step 3: provinces

    private static final int[][] NEIGHBOURS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    /** Site cells with a site in a province cell (2 x 2 site cells). */
    int count(final int px, final int pz)
    {
        int c = 0;
        for (int dz = 0; dz < 2; dz++)
        {
            for (int dx = 0; dx < 2; dx++)
            {
                if (hasSite(2 * px + dx, 2 * pz + dz))
                {
                    c++;
                }
            }
        }
        return c;
    }

    /**
     * Where a province cell with exactly one site merges (D-V19): the edge neighbour with 2 or 3 sites and the fewest,
     * ties to the lower x, then z; null when none.
     */
    int[] choice(final int px, final int pz)
    {
        if (count(px, pz) != 1)
        {
            return null;
        }
        int[] best = null;
        int bestCount = Integer.MAX_VALUE;
        for (final int[] d : NEIGHBOURS)
        {
            final int nx = px + d[0];
            final int nz = pz + d[1];
            final int c = count(nx, nz);
            if (c < 2 || c > 3)
            {
                continue;
            }
            if (c < bestCount || (c == bestCount && (nx < best[0] || (nx == best[0] && nz < best[1]))))
            {
                best = new int[] {nx, nz};
                bestCount = c;
            }
        }
        return best;
    }

    /** The single-site province cells that join a province cell, in x then z order, at most 4 - its own count. */
    List<int[]> joiners(final int px, final int pz)
    {
        final int own = count(px, pz);
        final List<int[]> want = new ArrayList<>();
        if (own < 2)
        {
            return want;
        }
        for (final int[] d : NEIGHBOURS)
        {
            final int nx = px + d[0];
            final int nz = pz + d[1];
            final int[] c = choice(nx, nz);
            if (c != null && c[0] == px && c[1] == pz)
            {
                want.add(new int[] {nx, nz});
            }
        }
        want.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        return want.size() > 4 - own ? new ArrayList<>(want.subList(0, Math.max(0, 4 - own))) : want;
    }

    public static String provinceId(final int px, final int pz)
    {
        return "p" + px + "." + pz;
    }

    /** The province that the regions of the sites in province cell (px, pz) belong to (design 1.1 step 3, D-V19). */
    public CellResult.ProvincePart province(final int px, final int pz)
    {
        final int[] target = choice(px, pz);
        if (target != null)
        {
            for (final int[] j : joiners(target[0], target[1]))
            {
                if (j[0] == px && j[1] == pz)
                {
                    return province(target[0], target[1]);
                }
            }
        }
        final List<int[]> members = new ArrayList<>();
        members.add(new int[] {px, pz});
        members.addAll(joiners(px, pz));
        final List<Site> list = new ArrayList<>();
        for (final int[] m : members)
        {
            for (int dz = 0; dz < 2; dz++)
            {
                for (int dx = 0; dx < 2; dx++)
                {
                    final Site s = site(2 * m[0] + dx, 2 * m[1] + dz);
                    if (s != NONE)
                    {
                        list.add(s);
                    }
                }
            }
        }
        list.sort((a, b) -> a.cellX() != b.cellX() ? Integer.compare(a.cellX(), b.cellX()) : Integer.compare(a.cellZ(), b.cellZ()));
        Site capital = null;
        final List<String> regions = new ArrayList<>();
        for (final Site s : list)
        {
            regions.add(regionId(s.cellX(), s.cellZ()));
            if (capital == null || s.suit() > capital.suit() || (s.suit() == capital.suit() && s.hash() < capital.hash()))
            {
                capital = s;
            }
        }
        final String id = provinceId(px, pz);
        return new CellResult.ProvincePart(id, names.province(seed, id), List.copyOf(regions),
            capital == null ? null : regionId(capital.cellX(), capital.cellZ()), false);
    }

    /** A binary min-heap of longs (cost bits in the high half, parcel index in the low half). */
    private static final class LongHeap
    {
        private long[] a;
        private int size;

        LongHeap(final int capacity)
        {
            a = new long[Math.max(16, capacity)];
        }

        boolean isEmpty()
        {
            return size == 0;
        }

        void push(final long v)
        {
            if (size == a.length)
            {
                a = Arrays.copyOf(a, a.length * 2);
            }
            int i = size++;
            a[i] = v;
            while (i > 0)
            {
                final int parent = (i - 1) >>> 1;
                if (a[parent] <= a[i])
                {
                    break;
                }
                final long t = a[parent];
                a[parent] = a[i];
                a[i] = t;
                i = parent;
            }
        }

        long pop()
        {
            final long top = a[0];
            a[0] = a[--size];
            int i = 0;
            while (true)
            {
                final int l = 2 * i + 1;
                final int r = l + 1;
                int m = i;
                if (l < size && a[l] < a[m])
                {
                    m = l;
                }
                if (r < size && a[r] < a[m])
                {
                    m = r;
                }
                if (m == i)
                {
                    break;
                }
                final long t = a[m];
                a[m] = a[i];
                a[i] = t;
                i = m;
            }
            return top;
        }
    }
}
