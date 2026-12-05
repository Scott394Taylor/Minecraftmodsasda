package com.aexm.colonyminds.api.relationship;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/**
 * Read and change relationships between citizens of the same colony. Server thread only.
 * <p>
 * Every write fires {@link com.aexm.colonyminds.api.event.RelationshipChangedEvent} first (cancellable) and,
 * if the state changes, {@link com.aexm.colonyminds.api.event.RelationshipStateChangedEvent} afterwards.
 */
public interface IRelationshipApi
{
    /** Values for a pair, {@link RelationshipValues#ZERO} if they never interacted. */
    RelationshipValues getValues(ICitizenData a, ICitizenData b);

    /** Current state id of a pair ({@code colonyminds:stranger} by default). */
    ResourceLocation getState(ICitizenData a, ICitizenData b);

    /** All stored relationships of a citizen, keyed by the other citizen's id. */
    Map<Integer, RelationshipValues> getRelationships(ICitizenData citizen);

    /**
     * Changes a pair's values. Romance is dropped when {@link #romanceAllowed} fails.
     *
     * @param cause short id for logs and listeners, for example {@code colonyminds:shared_meal}.
     * @return the values after the change (unchanged if a listener cancelled it).
     */
    RelationshipValues applyDelta(ICitizenData a, ICitizenData b, RelationshipDelta delta, ResourceLocation cause);

    /** Family ties from MineColonies' data. */
    List<FamilyLink> familyLinks(ICitizenData citizen);

    /** {@link AgeRule#romanceAllowed} applied to MineColonies' {@code isChild()} and {@code isRelatedTo()} (both directions). */
    default boolean romanceAllowed(final ICitizenData a, final ICitizenData b)
    {
        return AgeRule.romanceAllowed(a.isChild(), b.isChild(), a.isRelatedTo(b) || b.isRelatedTo(a));
    }
}
