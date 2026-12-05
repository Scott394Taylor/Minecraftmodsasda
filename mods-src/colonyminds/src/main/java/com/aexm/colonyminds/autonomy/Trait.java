package com.aexm.colonyminds.autonomy;

/**
 * Personality traits. Pairs are mutually exclusive: a citizen never gets both sides of one.
 */
public enum Trait
{
    AMBITIOUS("drive"),
    LAZY("drive"),
    CAUTIOUS("risk"),
    BOLD("risk"),
    SOCIABLE("social"),
    RESERVED("social"),
    DILIGENT("work"),
    EASYGOING("work"),
    CURIOUS(null),
    IRRITABLE(null);

    /** Traits with the same non-null group exclude each other. */
    private final String exclusionGroup;

    Trait(final String exclusionGroup)
    {
        this.exclusionGroup = exclusionGroup;
    }

    public boolean excludes(final Trait other)
    {
        return other != this && exclusionGroup != null && exclusionGroup.equals(other.exclusionGroup);
    }

    public String translationKey()
    {
        return "colonyminds.trait." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
