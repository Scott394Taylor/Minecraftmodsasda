package com.aexm.colonynations.territory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The territory of one dimension, recomputed incrementally a slice at a time (spec 03 sections 2.6 and "Performance";
 * docs/territory/design.md section 5). Pure: the caller supplies the factions' inputs and a {@link Sampler} for
 * terrain, and calls {@link #step} with a time budget every tick.
 * <p>
 * Each faction's influence field depends only on its own sources, roads and the terrain, so a change to one faction
 * (a settlement founded, upgraded or lost, a road built or cut, its strength crossing a 0.05 band) recomputes that
 * faction's field only. Owners are then re-evaluated over the regions any field touches. Evaluations also run when
 * asked (once a day), which is what counts the hysteresis evaluations.
 */
public final class TerritoryEngine
{
    /** Samples one chunk's terrain without loading it; returns false if it could not (the chunk is then skipped). */
    public interface Sampler
    {
        boolean sample(int chunkX, int chunkZ, TerrainCache cache);

        /**
         * Hands a chunk to a worker thread instead of sampling it now (design section 11.8). Returns true when the
         * worker took it: its sample then reaches the cache later, through the caller, and the engine waits for it
         * instead of sampling it on this thread. Every deferred chunk must end up sampled, or {@link #fallback}-ed, or
         * be released with {@link TerritoryEngine#forgetDeferred}. Default: no worker, sample at once.
         */
        default boolean defer(final int chunkX, final int chunkZ)
        {
            return false;
        }
    }

    /**
     * Who holds each chunk, decided outside the influence model (spec 10's culture borders, docs/overhaul/design.md
     * section 2). While one is set, an evaluation writes its owners into {@link #map} ({@link OwnerWriteJob}) instead of
     * running {@link OwnershipJob}; the influence fields are still computed, so the terrain around settlements keeps being
     * sampled for 03's other users. Null: 03's own model, as before.
     */
    public interface OwnerSource
    {
        /** Regions (32 x 32 chunks, {@link Grid#regionKey}) that hold a chunk with an owner. */
        java.util.Collection<Long> regionKeys();

        /** The faction holding the chunk, or null. */
        String ownerAt(int chunkX, int chunkZ);
    }

    private final TerrainRules rules;
    private Influence.Params params;
    public final TerrainCache terrain = new TerrainCache();
    public final TerritoryMap map = new TerritoryMap();
    /** MineColonies colony id claiming each chunk, as last seen in a loaded chunk (0 = none). */
    public final Grid.Ints claims = new Grid.Ints();
    private final Map<String, Influence.FactionInput> inputs = new LinkedHashMap<>();
    private final Map<String, InfluenceField> fields = new LinkedHashMap<>();
    private final ArrayDeque<String> dirty = new ArrayDeque<>();
    private FieldJob fieldJob;
    private OwnershipJob ownershipJob;
    /** Spec 10: the outside owner source, and its write in progress (both null under 03's own model). */
    private OwnerSource ownerSource;
    private OwnerWriteJob writeJob;
    private boolean evaluate;
    private final List<OwnershipJob.Change> changes = new ArrayList<>();
    private final List<Long> contested = new ArrayList<>();
    private final java.util.Set<Long> adjacencyRegions = new java.util.LinkedHashSet<>();
    /** Chunks handed to the sampler's worker and not sampled yet when they were last looked at (cleared per field). */
    private final java.util.Set<Long> deferred = new java.util.HashSet<>();
    private long deferredTotal;
    private long waits;
    private long sampledTotal;
    private long sampleNanos;
    private long workNanos;
    private int evaluations;
    private int fieldRuns;

    public TerritoryEngine(final TerrainRules rules, final Influence.Params params)
    {
        this.rules = rules;
        this.params = params;
        this.terrain.signature = rules.signature();
    }

    public TerrainRules rules()
    {
        return rules;
    }

    public Influence.Params params()
    {
        return params;
    }

    public void setParams(final Influence.Params params)
    {
        this.params = params;
    }

    /**
     * Gives the current inputs of every faction in this dimension. Factions whose signature changed (or that are new)
     * are queued for a new field; factions that are gone lose their field. Returns the number queued.
     */
    public int setInputs(final List<Influence.FactionInput> all)
    {
        int queued = 0;
        final Map<String, Influence.FactionInput> next = new LinkedHashMap<>();
        for (final Influence.FactionInput f : all)
        {
            if (f.sources.isEmpty())
            {
                continue;
            }
            next.put(f.id, f);
            final InfluenceField old = fields.get(f.id);
            if ((old == null || !old.signature.equals(f.signature())) && !dirty.contains(f.id)
                && (fieldJob == null || !fieldJob.faction().equals(f.id)))
            {
                dirty.add(f.id);
                queued++;
            }
        }
        for (final String gone : new ArrayList<>(fields.keySet()))
        {
            if (!next.containsKey(gone))
            {
                fields.remove(gone);
                evaluate = true;
            }
        }
        dirty.removeIf(id -> !next.containsKey(id));
        inputs.clear();
        inputs.putAll(next);
        return queued;
    }

    /** Asks for an owner evaluation (daily, or after terrain was refined). */
    public void requestEvaluation()
    {
        evaluate = true;
    }

    /**
     * Spec 10 (docs/overhaul/design.md section 2): owners come from {@code source} from the next evaluation on, or from
     * the influence fields again when it is null. Any evaluation in progress is dropped and a new one requested.
     */
    public void setOwnerSource(final OwnerSource source)
    {
        if (source == ownerSource)
        {
            return;
        }
        ownerSource = source;
        ownershipJob = null;
        writeJob = null;
        evaluate = true;
    }

    public OwnerSource ownerSource()
    {
        return ownerSource;
    }

    /** Marks a faction's field stale (for example after real terrain replaced estimates in its footprint). */
    public void markDirty(final String faction)
    {
        if (inputs.containsKey(faction) && !dirty.contains(faction))
        {
            dirty.add(faction);
        }
    }

    /** Admin "full recompute": drops every field and evaluates again from scratch (hysteresis state is kept). */
    public void recomputeAll()
    {
        fields.clear();
        fieldJob = null;
        deferred.clear();
        ownershipJob = null;
        writeJob = null;
        dirty.clear();
        dirty.addAll(inputs.keySet());
        evaluate = true;
    }

    public boolean idle()
    {
        return fieldJob == null && ownershipJob == null && writeJob == null && dirty.isEmpty() && !evaluate;
    }

    /**
     * Does work until {@code budgetNanos} has been spent: sampling the next field's footprint, running its search,
     * then the owner evaluation. Returns true when there is nothing left to do.
     */
    public boolean step(final long budgetNanos, final Sampler sampler)
    {
        final long start = System.nanoTime();
        final long deadline = start + budgetNanos;
        try
        {
            while (System.nanoTime() < deadline)
            {
                if (writeJob != null)
                {
                    if (writeJob.run(deadline))
                    {
                        changes.addAll(writeJob.changes());
                        adjacencyRegions.addAll(writeJob.adjacencyRegions());
                        writeJob = null;
                        evaluations++;
                    }
                    continue;
                }
                if (ownershipJob != null)
                {
                    if (ownershipJob.run(deadline))
                    {
                        changes.addAll(ownershipJob.changes());
                        contested.addAll(ownershipJob.newlyContested());
                        adjacencyRegions.addAll(ownershipJob.adjacencyRegions());
                        ownershipJob = null;
                        evaluations++;
                    }
                    continue;
                }
                if (fieldJob == null && !dirty.isEmpty())
                {
                    final Influence.FactionInput f = inputs.get(dirty.poll());
                    if (f != null)
                    {
                        fieldJob = new FieldJob(f, terrain, rules, params);
                    }
                    continue;
                }
                if (fieldJob != null)
                {
                    if (!fieldJob.sampled())
                    {
                        final long s0 = System.nanoTime();
                        final List<Long> need = fieldJob.request(16, deferred);
                        if (need.isEmpty())
                        {
                            // Everything still missing is with the sampler's worker: nothing to do until it answers.
                            waits++;
                            sampleNanos += System.nanoTime() - s0;
                            return false;
                        }
                        for (int i = 0; i < need.size(); i++)
                        {
                            final long k = need.get(i);
                            final int x = Grid.x(k);
                            final int z = Grid.z(k);
                            if (sampler.defer(x, z))
                            {
                                deferred.add(k);
                                deferredTotal++;
                                continue;
                            }
                            sampledTotal++;
                            if (!sampler.sample(x, z, terrain))
                            {
                                fallback(x, z);
                            }
                            if (System.nanoTime() > deadline && i + 1 < need.size())
                            {
                                fieldJob.rewindRequests(); // the rest of this batch was not handled
                                break;
                            }
                        }
                        sampleNanos += System.nanoTime() - s0;
                        continue;
                    }
                    if (fieldJob.run(deadline))
                    {
                        fields.put(fieldJob.faction(), fieldJob.result());
                        fieldJob = null;
                        deferred.clear();
                        fieldRuns++;
                        evaluate = true;
                    }
                    continue;
                }
                if (evaluate && ownerSource != null)
                {
                    evaluate = false;
                    writeJob = new OwnerWriteJob(map, ownerSource);
                    continue;
                }
                if (evaluate)
                {
                    evaluate = false;
                    ownershipJob = new OwnershipJob(map, terrain, rules, params, new ArrayList<>(fields.values()), forced());
                    continue;
                }
                return true;
            }
            return idle();
        }
        finally
        {
            workNanos += System.nanoTime() - start;
        }
    }

    /**
     * Never stall on a chunk the sampler cannot read: classifies it as the fallback with the height of the nearest
     * sampled side, so it adds no false slope. Also for a deferred chunk whose worker failed.
     */
    public void fallback(final int x, final int z)
    {
        terrain.put(x, z, rules.classify(java.util.Set.of(), 0, 0), neighbourHeight(x, z), false);
    }

    /** Releases every deferred chunk (the worker stopped): the engine samples whatever is still missing itself. */
    public void forgetDeferred()
    {
        deferred.clear();
        if (fieldJob != null)
        {
            fieldJob.rewindRequests();
        }
    }

    /** Chunks waiting for the worker right now. */
    public int deferredCount()
    {
        int n = 0;
        for (final long k : deferred)
        {
            if (!terrain.sampled(Grid.x(k), Grid.z(k)))
            {
                n++;
            }
        }
        return n;
    }

    /** Chunks ever handed to the worker, and slices that found nothing to do but wait for it. */
    public long deferredTotal()
    {
        return deferredTotal;
    }

    public long waits()
    {
        return waits;
    }

    private int neighbourHeight(final int x, final int z)
    {
        if (terrain.sampled(x + 1, z)) return terrain.height(x + 1, z);
        if (terrain.sampled(x - 1, z)) return terrain.height(x - 1, z);
        if (terrain.sampled(x, z + 1)) return terrain.height(x, z + 1);
        if (terrain.sampled(x, z - 1)) return terrain.height(x, z - 1);
        return 64;
    }

    /** Settlement centres and colony claims, as the faction index each chunk must belong to. */
    private Grid.Shorts forced()
    {
        final Grid.Shorts out = new Grid.Shorts();
        final Map<Integer, Integer> colonyOwner = new java.util.HashMap<>();
        for (final Influence.FactionInput f : inputs.values())
        {
            final int idx = map.index(f.id);
            for (final int colony : f.colonies)
            {
                colonyOwner.putIfAbsent(colony, idx);
            }
        }
        for (final long rk : claims.regionKeys())
        {
            final int[] cells = claims.region(rk);
            for (int i = 0; i < cells.length; i++)
            {
                final Integer idx = cells[i] == 0 ? null : colonyOwner.get(cells[i]);
                if (idx != null)
                {
                    out.set(Grid.cellX(Grid.x(rk), i), Grid.cellZ(Grid.z(rk), i), idx.shortValue());
                }
            }
        }
        for (final Influence.FactionInput f : inputs.values())
        {
            final int idx = map.index(f.id);
            for (final Influence.Source s : f.sources)
            {
                if (out.get(s.x(), s.z()) == 0)
                {
                    out.set(s.x(), s.z(), (short) idx);
                }
            }
        }
        return out;
    }

    /** Changes since the last call (chunk, old and new faction index). */
    public List<OwnershipJob.Change> drainChanges()
    {
        final List<OwnershipJob.Change> out = new ArrayList<>(changes);
        changes.clear();
        return out;
    }

    /** Regions whose border adjacency inputs (owner, contested flag, contested runner-up) changed since the last call. */
    public List<Long> drainAdjacencyRegions()
    {
        final List<Long> out = new ArrayList<>(adjacencyRegions);
        adjacencyRegions.clear();
        return out;
    }

    /** Chunks that became contested since the last call. */
    public List<Long> drainContested()
    {
        final List<Long> out = new ArrayList<>(contested);
        contested.clear();
        return out;
    }

    public InfluenceField field(final String faction)
    {
        return fields.get(faction);
    }

    public Map<String, InfluenceField> fields()
    {
        return fields;
    }

    public Influence.FactionInput input(final String faction)
    {
        return inputs.get(faction);
    }

    /** Terrain cost of a chunk for a faction (for commands and tooltips); -1 if unsampled. */
    public double cost(final int x, final int z, final String faction)
    {
        final int rule = terrain.rule(x, z);
        if (rule < 0)
        {
            return -1;
        }
        final Influence.FactionInput f = inputs.get(faction);
        return rules.cost(rule, terrain.slope(x, z), f != null && f.naval, f != null && f.roads.contains(Grid.key(x, z)));
    }

    public long sampledTotal()
    {
        return sampledTotal;
    }

    public long sampleNanos()
    {
        return sampleNanos;
    }

    public long workNanos()
    {
        return workNanos;
    }

    public int evaluations()
    {
        return evaluations;
    }

    public int fieldRuns()
    {
        return fieldRuns;
    }

    public int queued()
    {
        return dirty.size() + (fieldJob == null ? 0 : 1);
    }
}
