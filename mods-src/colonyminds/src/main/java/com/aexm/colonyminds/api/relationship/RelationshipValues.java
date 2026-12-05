package com.aexm.colonyminds.api.relationship;

import java.util.EnumMap;
import java.util.Map;

/**
 * Immutable snapshot of a pair's values. Pure Java (no Minecraft types) so it can be unit tested.
 *
 * @param familiarity 0..100
 * @param affinity    -100..100
 * @param trust       0..100
 * @param rivalry     0..100
 * @param romance     0..100, always 0 when the age rule fails
 */
public record RelationshipValues(float familiarity, float affinity, float trust, float rivalry, float romance)
{
    public static final RelationshipValues ZERO = new RelationshipValues(0, 0, 0, 0, 0);

    public RelationshipValues
    {
        familiarity = RelationshipDimension.FAMILIARITY.clamp(familiarity);
        affinity = RelationshipDimension.AFFINITY.clamp(affinity);
        trust = RelationshipDimension.TRUST.clamp(trust);
        rivalry = RelationshipDimension.RIVALRY.clamp(rivalry);
        romance = RelationshipDimension.ROMANCE.clamp(romance);
    }

    public float get(final RelationshipDimension dimension)
    {
        return switch (dimension)
        {
            case FAMILIARITY -> familiarity;
            case AFFINITY -> affinity;
            case TRUST -> trust;
            case RIVALRY -> rivalry;
            case ROMANCE -> romance;
        };
    }

    /**
     * Applies a delta. Romance is forced to 0 when {@code romanceAllowed} is false: this is the data-layer
     * enforcement of the age rule, so no caller can bypass it.
     */
    public RelationshipValues plus(final RelationshipDelta delta, final boolean romanceAllowed)
    {
        return new RelationshipValues(
            familiarity + delta.get(RelationshipDimension.FAMILIARITY),
            affinity + delta.get(RelationshipDimension.AFFINITY),
            trust + delta.get(RelationshipDimension.TRUST),
            rivalry + delta.get(RelationshipDimension.RIVALRY),
            romanceAllowed ? romance + delta.get(RelationshipDimension.ROMANCE) : 0f);
    }

    public RelationshipValues withoutRomance()
    {
        return romance == 0f ? this : new RelationshipValues(familiarity, affinity, trust, rivalry, 0f);
    }

    public Map<RelationshipDimension, Float> asMap()
    {
        final Map<RelationshipDimension, Float> map = new EnumMap<>(RelationshipDimension.class);
        for (final RelationshipDimension d : RelationshipDimension.values())
        {
            map.put(d, get(d));
        }
        return map;
    }
}
