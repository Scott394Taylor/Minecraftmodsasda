package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** C2S: the player pressed the Journal key. */
public record JournalRequestPayload() implements CustomPacketPayload
{
    public static final Type<JournalRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "journal_request"));
    public static final JournalRequestPayload INSTANCE = new JournalRequestPayload();
    public static final StreamCodec<ByteBuf, JournalRequestPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
