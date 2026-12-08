package com.aexm.colonyrelations.integration;

import org.jetbrains.annotations.Nullable;

/**
 * The entity part of Colony Relations' Realm Ledger links (people/social/&lt;colony&gt;, people/family/&lt;colony&gt;~&lt;ref&gt;).
 * A Ledger entity is at most 64 characters and has no '/' or '|' (Colony Nations {@code ledger/book/LinkId}), so a
 * colony is written as {@code <id>@<dimension>}, with the three vanilla dimensions shortened to o, n and e and any '/'
 * of a modded dimension's path written as '!'. '@', '~' and '!' never occur in a dimension id. A family reference is
 * the family tree's own ("c:&lt;citizen&gt;" or "d:&lt;citizen&gt;:&lt;day&gt;"). Pure, unit tested.
 */
public final class LedgerLinks
{
    public static final int MAX_ENTITY = 64;

    private LedgerLinks()
    {
    }

    /** A colony as a Ledger entity, or null when it would not fit. */
    @Nullable
    public static String colony(final int colonyId, final String dimension)
    {
        final String dim = switch (dimension)
        {
            case "minecraft:overworld" -> "o";
            case "minecraft:the_nether" -> "n";
            case "minecraft:the_end" -> "e";
            default -> dimension.replace('/', '!');
        };
        final String out = colonyId + "@" + dim;
        return out.length() > MAX_ENTITY || out.indexOf('|') >= 0 ? null : out;
    }

    /** A person in a colony's family tree, or null when it would not fit. */
    @Nullable
    public static String person(final int colonyId, final String dimension, final String ref)
    {
        final String colony = colony(colonyId, dimension);
        if (colony == null || ref == null || ref.isEmpty() || ref.indexOf('/') >= 0 || ref.indexOf('|') >= 0 || ref.indexOf('~') >= 0)
        {
            return null;
        }
        final String out = colony + "~" + ref;
        return out.length() > MAX_ENTITY ? null : out;
    }

    /** A colony read back: its id and dimension, or null when the text is not one. */
    @Nullable
    public static ColonyKey parseColony(final String entity)
    {
        if (entity == null)
        {
            return null;
        }
        final int at = entity.indexOf('@');
        if (at <= 0 || at == entity.length() - 1)
        {
            return null;
        }
        final int id;
        try
        {
            id = Integer.parseInt(entity.substring(0, at));
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
        final String dim = switch (entity.substring(at + 1))
        {
            case "o" -> "minecraft:overworld";
            case "n" -> "minecraft:the_nether";
            case "e" -> "minecraft:the_end";
            default -> entity.substring(at + 1).replace('!', '/');
        };
        return id > 0 && dim.indexOf(':') > 0 ? new ColonyKey(id, dim) : null;
    }

    /** A person read back: the colony and the family-tree reference, or null. */
    @Nullable
    public static PersonKey parsePerson(final String entity)
    {
        if (entity == null)
        {
            return null;
        }
        final int tilde = entity.indexOf('~');
        if (tilde <= 0 || tilde == entity.length() - 1)
        {
            return null;
        }
        final ColonyKey colony = parseColony(entity.substring(0, tilde));
        return colony == null ? null : new PersonKey(colony, entity.substring(tilde + 1));
    }

    public record ColonyKey(int colonyId, String dimension)
    {
    }

    public record PersonKey(ColonyKey colony, String ref)
    {
    }
}
