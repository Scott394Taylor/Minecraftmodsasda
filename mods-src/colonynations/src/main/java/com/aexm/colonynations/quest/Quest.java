package com.aexm.colonynations.quest;

/** A request a settlement made of a player (plain data, saved as JSON inside the player's reputation record). */
public final class Quest
{
    public enum Kind
    {
        /** Bring materials the town is short of; paid in currency. */
        SUPPLY,
        /** Hostile or Unfriendly towns only: pay currency to mend relations. */
        TRIBUTE
    }

    public Kind kind = Kind.SUPPLY;
    /** Item id, e.g. minecraft:bread. */
    public String item;
    public int amount;
    /** Abstract resource the delivery adds to the town's stock (null for tribute). */
    public String resource;
    /** Items in one abstract unit of {@link #resource}. */
    public int perUnit = 16;
    /** Currency paid on delivery. */
    public int reward;
    public double opinion;
    public long issuedDay;
    public long dueDay;
}
