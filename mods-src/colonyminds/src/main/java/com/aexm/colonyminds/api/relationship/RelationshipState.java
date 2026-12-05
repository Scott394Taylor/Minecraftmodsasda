package com.aexm.colonyminds.api.relationship;

import net.minecraft.resources.ResourceLocation;

/**
 * A named relationship state, such as friend or rival.
 * <p>
 * States with {@link #romantic()} true are only ever entered when {@link AgeRule#romanceAllowed} holds; the
 * relationship graph checks this itself, so a registered state cannot bypass the age rule.
 */
public interface RelationshipState
{
    ResourceLocation id();

    /** Higher wins when several states match. Built-ins use 0 (stranger) to 100 (spouse). */
    int priority();

    /** Romantic states exist only between two unrelated adult citizens. */
    boolean romantic();

    /** Whether a pair not currently in this state should enter it. */
    boolean shouldEnter(RelationshipValues values);

    /** Whether a pair currently in this state should leave it (hysteresis: usually a lower bar than entering). */
    boolean shouldLeave(RelationshipValues values);

    /** Translation key for UI. */
    default String translationKey()
    {
        return "colonyminds.relationship.state." + id().getNamespace() + "." + id().getPath();
    }
}
