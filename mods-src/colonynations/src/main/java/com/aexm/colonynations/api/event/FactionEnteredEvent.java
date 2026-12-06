package com.aexm.colonynations.api.event;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Territory (spec 03 Public API, "Faction entered (for toasts and other mods)"): a player crossed a border. Posted on
 * the server when the holder of the player's chunk changes, checked twice a second; {@code from} is the faction whose
 * land they left (null = nobody's land) and {@code to} the faction they entered (null = they left territory). It
 * fires for every faction, met or not; the client's "You are entering" toast only names factions the player has met.
 */
public class FactionEnteredEvent extends NationsEvent
{
    private final ServerPlayer player;
    private final String dimension;
    private final int chunkX;
    private final int chunkZ;
    private final String from;
    private final String to;

    public FactionEnteredEvent(final ServerPlayer player, final String dimension, final int chunkX, final int chunkZ, @Nullable final String from,
                               @Nullable final String to)
    {
        this.player = player;
        this.dimension = dimension;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.from = from;
        this.to = to;
    }

    public ServerPlayer player()
    {
        return player;
    }

    public String dimension()
    {
        return dimension;
    }

    public int chunkX()
    {
        return chunkX;
    }

    public int chunkZ()
    {
        return chunkZ;
    }

    @Nullable
    public String from()
    {
        return from;
    }

    @Nullable
    public String to()
    {
        return to;
    }
}
