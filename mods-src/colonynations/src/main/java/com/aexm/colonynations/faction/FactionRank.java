package com.aexm.colonynations.faction;

/**
 * A player's rank in a faction (spec 02 section 1.2). Saved by name.
 * <ul>
 *   <li>{@link #SOVEREIGN}: the faction leader's player (the founder of a player faction).</li>
 *   <li>{@link #LORD}: a member who owns one or more of the faction's settlements.</li>
 *   <li>{@link #MEMBER}: any other member.</li>
 * </ul>
 * Each rank maps onto a MineColonies colony rank in every faction settlement the player does not own
 * ({@link #colonyRank()}), so members can work in each other's settlements without setting permissions by hand.
 */
public enum FactionRank
{
    SOVEREIGN,
    LORD,
    MEMBER;

    /** The MineColonies colony rank written for this faction rank (docs/factions/design.md §2). */
    public ColonyRank colonyRank()
    {
        return this == MEMBER ? ColonyRank.FRIEND : ColonyRank.OFFICER;
    }

    /** The two MineColonies ranks Colony Nations writes (IPermissions#getRankOfficer, #getRankFriend). */
    public enum ColonyRank
    {
        OFFICER,
        FRIEND
    }
}
