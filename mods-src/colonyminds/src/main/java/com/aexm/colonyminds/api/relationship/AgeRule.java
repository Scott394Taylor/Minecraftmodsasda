package com.aexm.colonyminds.api.relationship;

/**
 * The non-negotiable age rule: romance values and romantic states exist only between two adult citizens who
 * are not related. Children may only have family links and platonic relationships.
 * <p>
 * This class is the single gate. The relationship graph calls it on every write and on every load, so it is
 * enforced in the data layer, not by content. It is pure Java; {@link IRelationshipApi#romanceAllowed} adapts
 * MineColonies' {@code ICitizenData#isChild()} and {@code isRelatedTo()} to it.
 */
public final class AgeRule
{
    private AgeRule()
    {
    }

    public static boolean romanceAllowed(final boolean aIsChild, final boolean bIsChild, final boolean related)
    {
        return !aIsChild && !bIsChild && !related;
    }

    /** Rivalry is allowed among adults and among children, never between a child and an adult. */
    public static boolean rivalryAllowed(final boolean aIsChild, final boolean bIsChild)
    {
        return aIsChild == bIsChild;
    }
}
