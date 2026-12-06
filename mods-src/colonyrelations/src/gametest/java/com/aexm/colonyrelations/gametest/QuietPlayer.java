package com.aexm.colonyrelations.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * A server player that is never added to the world or the player list and drops every packet sent to it.
 * <p>
 * MineColonies only ticks a colony while a real (non-fake) player is a close subscriber or, with more than 40 loaded
 * colony chunks, an "important" player (Colony#updateState, ColonyPackageManager#addImportantColonyPlayer, which
 * refuses NeoForge FakePlayers). A headless test server has no players, so the harness registers one of these as the
 * colony's important player. Packets are dropped because it has no client that negotiated MineColonies' payloads.
 */
final class QuietPlayer
{
    private QuietPlayer()
    {
    }

    static ServerPlayer create(final ServerLevel level, final String name)
    {
        final GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("colonyrelations-test:" + name).getBytes(StandardCharsets.UTF_8)), name);
        final CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        final ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        final Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player, cookie)
        {
            @Override
            public void send(final Packet<?> packet)
            {
            }

            @Override
            public void send(final Packet<?> packet, @Nullable final PacketSendListener listener)
            {
            }
        };
        return player;
    }
}
