package com.aexm.colonyminds.data;

import com.aexm.colonyminds.api.relationship.RelationshipValues;
import com.aexm.colonyminds.pathing.HazardMap;
import com.aexm.colonyminds.relationship.RelationshipGraph;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything Colony Minds stores for one colony.
 */
public final class ColonyData
{
    public final Map<Integer, CitizenMind> minds = new HashMap<>();
    public RelationshipGraph relationships = new RelationshipGraph();
    public HazardMap hazards = new HazardMap();
    public ColonySettings settings = ColonySettings.DEFAULT;
    public final List<PendingRequest> pending = new ArrayList<>();
    /** Citizen ids seen by the scan; a new id that is a child with parents is a birth. */
    public final Set<Integer> knownCitizens = new HashSet<>();
    public boolean wasRaided;
    public int nextRequestId = 1;
    /** Day indices ({@link com.aexm.colonyminds.core.GameDays}) of autonomous upgrades, for the 7-day budget. */
    public final List<Long> autoUpgradeDays = new ArrayList<>();

    private record SavedEdge(long key, List<Float> values, String state, long last)
    {
        static final Codec<SavedEdge> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("k").forGetter(SavedEdge::key),
            Codec.FLOAT.listOf().fieldOf("v").forGetter(SavedEdge::values),
            Codec.STRING.fieldOf("s").forGetter(SavedEdge::state),
            Codec.LONG.fieldOf("t").forGetter(SavedEdge::last)
        ).apply(i, SavedEdge::new));
    }

    private static final Codec<RelationshipGraph> GRAPH_CODEC = SavedEdge.CODEC.listOf().xmap(list -> {
        final RelationshipGraph g = new RelationshipGraph();
        for (final SavedEdge s : list)
        {
            final RelationshipGraph.Edge e = new RelationshipGraph.Edge();
            final List<Float> v = s.values();
            e.values = new RelationshipValues(at(v, 0), at(v, 1), at(v, 2), at(v, 3), at(v, 4));
            e.state = ResourceLocation.parse(s.state());
            e.lastInteraction = s.last();
            g.raw().put(s.key(), e);
        }
        return g;
    }, g -> {
        final List<SavedEdge> out = new ArrayList<>();
        g.raw().forEach((k, e) -> out.add(new SavedEdge(k,
            List.of(e.values.familiarity(), e.values.affinity(), e.values.trust(), e.values.rivalry(), e.values.romance()),
            e.state.toString(), e.lastInteraction)));
        return out;
    });

    private static float at(final List<Float> v, final int i)
    {
        return i < v.size() ? v.get(i) : 0f;
    }

    public static final Codec<ColonyData> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.unboundedMap(Codec.STRING, CitizenMind.CODEC).fieldOf("minds").forGetter(d -> {
            final Map<String, CitizenMind> m = new HashMap<>();
            d.minds.forEach((id, mind) -> m.put(Integer.toString(id), mind));
            return m;
        }),
        GRAPH_CODEC.fieldOf("relationships").forGetter(d -> d.relationships),
        HazardMap.CODEC.fieldOf("hazards").forGetter(d -> d.hazards),
        ColonySettings.CODEC.optionalFieldOf("settings", ColonySettings.DEFAULT).forGetter(d -> d.settings),
        PendingRequest.CODEC.listOf().fieldOf("pending").forGetter(d -> d.pending),
        Codec.INT.listOf().fieldOf("known").forGetter(d -> new ArrayList<>(d.knownCitizens)),
        Codec.BOOL.fieldOf("raided").forGetter(d -> d.wasRaided),
        Codec.INT.fieldOf("next_request").forGetter(d -> d.nextRequestId),
        // Schema 2: day indices under a new key. The old "auto_upgrades" held game ticks; it is ignored on load
        // (worst case one extra autonomous upgrade in the first week after updating).
        Codec.LONG.listOf().optionalFieldOf("auto_upgrade_days", List.of()).forGetter(d -> d.autoUpgradeDays)
    ).apply(i, (minds, graph, hazards, settings, pending, known, raided, next, auto) -> {
        final ColonyData d = new ColonyData();
        minds.forEach((id, mind) -> d.minds.put(Integer.parseInt(id), mind));
        d.relationships = graph;
        d.hazards = hazards;
        d.settings = settings;
        d.pending.addAll(pending);
        d.knownCitizens.addAll(known);
        d.wasRaided = raided;
        d.nextRequestId = next;
        d.autoUpgradeDays.addAll(auto);
        return d;
    }));
}
