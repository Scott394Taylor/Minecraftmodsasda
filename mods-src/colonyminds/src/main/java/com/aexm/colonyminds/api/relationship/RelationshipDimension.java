package com.aexm.colonyminds.api.relationship;

/**
 * The numeric values every pair has, with their ranges.
 */
public enum RelationshipDimension
{
    FAMILIARITY(0, 100),
    AFFINITY(-100, 100),
    TRUST(0, 100),
    RIVALRY(0, 100),
    /** Always 0 unless {@link AgeRule#romanceAllowed(boolean, boolean, boolean)} holds for the pair. Enforced by the data layer. */
    ROMANCE(0, 100);

    private final float min;
    private final float max;

    RelationshipDimension(final float min, final float max)
    {
        this.min = min;
        this.max = max;
    }

    public float min()
    {
        return min;
    }

    public float max()
    {
        return max;
    }

    public float clamp(final float value)
    {
        return Math.max(min, Math.min(max, value));
    }
}
