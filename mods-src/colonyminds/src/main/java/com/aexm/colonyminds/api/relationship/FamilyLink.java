package com.aexm.colonyminds.api.relationship;

/**
 * Family ties read live from MineColonies' citizen data (never stored by Colony Minds).
 * <p>
 * MineColonies stores parents by name only ({@code ICitizenData#getParents}), so {@link #otherCitizenId} is -1
 * for parents that cannot be matched to a living citizen of the same colony.
 *
 * @param kind           the tie, seen from the citizen asked about.
 * @param otherCitizenId the relative's citizen id, or -1.
 * @param otherName      the relative's name.
 */
public record FamilyLink(Kind kind, int otherCitizenId, String otherName)
{
    public enum Kind
    {
        PARENT,
        CHILD,
        SIBLING,
        /** MineColonies' own partner field. Colony Minds shows it as the {@code spouse} state. */
        MINECOLONIES_PARTNER
    }
}
