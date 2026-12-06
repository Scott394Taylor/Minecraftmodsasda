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
    private boolean evaluate;
    private final List<OwnershipJob.Change> changes = new ArrayList<>();
    private final List<Long> contested = new ArrayList<>();
    private final java.util.Set<Long> adjacencyRegions = new java.util.LinkedHashSet<>();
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
        ownershipJob = null;
        dirty.clear();
        dirty.addAll(inputs.keySet());
        evaluate = true;
    }

    public boolean idle()
    {
        return fieldJob == null && ownershipJob == null && dirty.isEmpty() && !evaluate;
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
                        for (final long k : fieldJob.missing(16))
                        {
                            sampledTotal++;
                            if (!sampler.sample(Grid.x(k), Grid.z(k), terrain))
                            {
                                // Never stall on a chunk the sampler cannot read: classify it as the fallback with the
                                // height of the nearest sampled side, so it adds no false slope.
                                terrain.put(Grid.x(k), Grid.z(k), rules.classify(java.util.Set.of(), 0, 0), neighbourHeight(Grid.x(k), Grid.z(k)), false);
                            }
                            if (System.nanoTime() > deadline)
                            {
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
                        fieldRuns++;
                        evaluate = true;
                    }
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
