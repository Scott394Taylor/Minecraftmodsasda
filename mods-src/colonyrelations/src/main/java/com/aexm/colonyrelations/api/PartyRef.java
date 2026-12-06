package com.aexm.colonyrelations.api;

import java.util.Objects;
import java.util.UUID;

/**
 * One side of a relationship: a citizen of a colony, or a player.
 * {@link #key()} is the stable string used inside a colony's save file ("c:12" or "p:&lt;uuid&gt;").
 */
public final class PartyRef
{
    private final int colonyId;
    private final int citizenId;
    private final UUID player;

    private PartyRef(final int colonyId, final int citizenId, final UUID player)
    {
        this.colonyId = colonyId;
        this.citizenId = citizenId;
        this.player = player;
    }

    public static PartyRef citizen(final int colonyId, final int citizenId)
    {
        return new PartyRef(colonyId, citizenId, null);
    }

    public static PartyRef player(final UUID player)
    {
        return new PartyRef(-1, -1, Objects.requireNonNull(player));
    }

    /** Parses a {@link #key()} back; colonyId is supplied by the caller because keys are per colony. */
    public static PartyRef fromKey(final int colonyId, final String key)
    {
        if (key.startsWith("p:"))
        {
            return player(UUID.fromString(key.substring(2)));
        }
        if (key.startsWith("c:"))
        {
            return citizen(colonyId, Integer.parseInt(key.substring(2)));
        }
        throw new IllegalArgumentException("Not a party key: " + key);
    }

    public boolean isPlayer()
    {
        return player != null;
    }

    public boolean isCitizen()
    {
        return player == null;
    }

    public int colonyId()
    {
        return colonyId;
    }

    public int citizenId()
    {
        return citizenId;
    }

    public UUID playerId()
    {
        return player;
    }

    public String key()
    {
        return isPlayer() ? "p:" + player : "c:" + citizenId;
    }

    @Override
    public boolean equals(final Object o)
    {
        return o instanceof PartyRef other && other.key().equals(key());
    }

    @Override
    public int hashCode()
    {
        return key().hashCode();
    }

    @Override
    public String toString()
    {
        return key();
    }
}
