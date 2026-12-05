package com.aexm.colonyminds.api.relationship;

import java.util.EnumMap;
import java.util.Map;

/**
 * A change to a pair's values. Mutable so event listeners can adjust it before it is applied.
 */
public final class RelationshipDelta
{
    private final EnumMap<RelationshipDimension, Float> values = new EnumMap<>(RelationshipDimension.class);

    public static RelationshipDelta of(final float familiarity, final float affinity, final float trust, final float rivalry, final float romance)
    {
        return new RelationshipDelta()
            .set(RelationshipDimension.FAMILIARITY, familiarity)
            .set(RelationshipDimension.AFFINITY, affinity)
            .set(RelationshipDimension.TRUST, trust)
            .set(RelationshipDimension.RIVALRY, rivalry)
            .set(RelationshipDimension.ROMANCE, romance);
    }

    public float get(final RelationshipDimension dimension)
    {
        return values.getOrDefault(dimension, 0f);
    }

    public RelationshipDelta set(final RelationshipDimension dimension, final float value)
    {
        values.put(dimension, value);
        return this;
    }

    public RelationshipDelta scale(final RelationshipDimension dimension, final float factor)
    {
        return set(dimension, get(dimension) * factor);
    }

    public boolean isEmpty()
    {
        for (final float v : values.values())
        {
            if (v != 0f)
            {
                return false;
            }
        }
        return true;
    }

    public Map<RelationshipDimension, Float> view()
    {
        return Map.copyOf(values);
    }
}
