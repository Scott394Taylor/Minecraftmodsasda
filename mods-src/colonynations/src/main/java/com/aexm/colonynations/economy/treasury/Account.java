package com.aexm.colonynations.economy.treasury;

/**
 * Where emeralds sit (docs/economy/design.md section 2.1). {@code FACTION} is a faction's treasury
 * ({@code Nation.treasury["currency"]}), {@code TOWN} a settlement's purse ({@code Settlement.purse}), {@code WORLD}
 * the outside: money that comes from it was created (mined, paid in by a player), money that goes to it was destroyed
 * (upkeep, paid out to a player as items). Phase 3b (design 10.2): {@code HOUSEHOLD} is one citizen's purse in a real
 * colony, id {@code <settlementId>|<citizen>} ({@code EconomyRecord.households}); {@code PAYROLL} a settlement's wage
 * fund for its citizens ({@code EconomyRecord.payroll}).
 */
public record Account(Kind kind, String id)
{
    public enum Kind
    {
        FACTION,
        TOWN,
        WORLD,
        HOUSEHOLD,
        PAYROLL
    }

    public static final Account WORLD = new Account(Kind.WORLD, "");

    public static Account faction(final String id)
    {
        return new Account(Kind.FACTION, id);
    }

    public static Account town(final String id)
    {
        return new Account(Kind.TOWN, id);
    }

    public static Account household(final String settlementId, final String citizen)
    {
        return new Account(Kind.HOUSEHOLD, settlementId + "|" + citizen);
    }

    public static Account payroll(final String settlementId)
    {
        return new Account(Kind.PAYROLL, settlementId);
    }

    /** The settlement a town purse, household or payroll belongs to; null for a faction or the world. */
    public String settlementId()
    {
        return switch (kind)
        {
            case TOWN, PAYROLL -> id;
            case HOUSEHOLD -> id.substring(0, Math.max(0, id.indexOf('|')));
            case FACTION, WORLD -> null;
        };
    }

    public boolean world()
    {
        return kind == Kind.WORLD;
    }

    /** Short key for the log: {@code f:<id>}, {@code t:<id>} or {@code w}. */
    public String key()
    {
        return switch (kind)
        {
            case FACTION -> "f:" + id;
            case TOWN -> "t:" + id;
            case WORLD -> "w";
            case HOUSEHOLD -> "h:" + id;
            case PAYROLL -> "p:" + id;
        };
    }

    /** The account a {@link #key()} names; null if malformed. */
    public static Account parse(final String key)
    {
        if (key == null)
        {
            return null;
        }
        if (key.equals("w"))
        {
            return WORLD;
        }
        if (key.length() > 2 && key.charAt(1) == ':')
        {
            return switch (key.charAt(0))
            {
                case 'f' -> faction(key.substring(2));
                case 't' -> town(key.substring(2));
                case 'h' -> key.indexOf('|') > 2 ? new Account(Kind.HOUSEHOLD, key.substring(2)) : null;
                case 'p' -> payroll(key.substring(2));
                default -> null;
            };
        }
        return null;
    }
}
