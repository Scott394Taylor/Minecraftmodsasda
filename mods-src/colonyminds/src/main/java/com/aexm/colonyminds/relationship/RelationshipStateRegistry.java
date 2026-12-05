package com.aexm.colonyminds.relationship;

import com.aexm.colonyminds.api.relationship.IRelationshipStateRegistry;
import com.aexm.colonyminds.api.relationship.RelationshipState;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Holds built-in and registered states; frozen after common setup.
 */
public final class RelationshipStateRegistry implements IRelationshipStateRegistry
{
    private final Map<ResourceLocation, RelationshipState> states = new LinkedHashMap<>();
    private List<RelationshipState> byPriority = List.of();
    private boolean frozen;

    public RelationshipStateRegistry()
    {
        BuiltinStates.ALL.forEach(this::register);
    }

    @Override
    public synchronized void register(final RelationshipState state)
    {
        if (frozen)
        {
            throw new IllegalStateException("Relationship states can only be registered during common setup: " + state.id());
        }
        if (states.putIfAbsent(state.id(), state) != null)
        {
            throw new IllegalArgumentException("Duplicate relationship state " + state.id());
        }
        final List<RelationshipState> sorted = new ArrayList<>(states.values());
        sorted.sort(Comparator.comparingInt(RelationshipState::priority).reversed());
        byPriority = List.copyOf(sorted);
    }

    public void freeze()
    {
        frozen = true;
    }

    @Override
    public Optional<RelationshipState> get(final ResourceLocation id)
    {
        return Optional.ofNullable(states.get(id));
    }

    @Override
    public Collection<RelationshipState> all()
    {
        return byPriority;
    }
}
