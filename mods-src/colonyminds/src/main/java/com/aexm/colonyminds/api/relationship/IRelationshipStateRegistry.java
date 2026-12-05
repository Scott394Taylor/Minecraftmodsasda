package com.aexm.colonyminds.api.relationship;

import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Optional;

/**
 * Registry of relationship states. Built-in states live in the {@code colonyminds} namespace.
 */
public interface IRelationshipStateRegistry
{
    /**
     * Registers a state. Only allowed during {@code FMLCommonSetupEvent}.
     *
     * @throws IllegalStateException    after setup, when the registry is frozen.
     * @throws IllegalArgumentException if the id is taken.
     */
    void register(RelationshipState state);

    Optional<RelationshipState> get(ResourceLocation id);

    /** All states, highest priority first. */
    Collection<RelationshipState> all();
}
