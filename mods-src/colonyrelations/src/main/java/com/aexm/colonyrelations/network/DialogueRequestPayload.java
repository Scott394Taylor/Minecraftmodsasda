package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: open the dialogue window or answer in it. The citizen is named either by the entity the player looks at
 * ({@code entityId} &gt;= 0, from the Talk key) or by colony and citizen id (from the Relationships tab). The server
 * re-checks everything: permission, range, daily actions, the romance rules and RomanceGate.
 *
 * @param response "" to open, a page ("page:romance"), or an answer id ("talk", "flirt", "topic:stars", ...).
 */
public record DialogueRequestPayload(int entityId, int colonyId, ResourceLocation dimension, int citizenId, String response)
    implements CustomPacketPayload
{
    public static final Type<DialogueRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "dialogue_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DialogueRequestPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, DialogueRequestPayload::entityId,
        ByteBufCodecs.VAR_INT, DialogueRequestPayload::colonyId,
        ResourceLocation.STREAM_CODEC, DialogueRequestPayload::dimension,
        ByteBufCodecs.VAR_INT, DialogueRequestPayload::citizenId,
        ByteBufCodecs.stringUtf8(64), DialogueRequestPayload::response,
        DialogueRequestPayload::new);

    /** From the Talk key: the citizen entity under the crosshair. */
    public static DialogueRequestPayload byEntity(final int entityId)
    {
        return new DialogueRequestPayload(entityId, -1, ResourceLocation.withDefaultNamespace("overworld"), -1, "");
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
