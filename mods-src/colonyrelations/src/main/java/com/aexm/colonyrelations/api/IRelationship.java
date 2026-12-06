package com.aexm.colonyrelations.api;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Read-only view of one directed record ({@link #from()}'s view of {@link #to()}).
 * Values are already caught up on drift when returned by {@link IRelationshipManager#get}.
 */
public interface IRelationship
{
    PartyRef from();

    PartyRef to();

    float get(Stat stat);

    Tier tier();

    RomanticState state();

    /** Newest last. At most 12 non-permanent memories plus any permanent ones. */
    List<Memory> memories();

    @Nullable
    StatChange lastChange(Stat stat);

    /** False for a placeholder returned for a pair that has never met (familiarity 0). */
    boolean exists();
}
