package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.ColonyFreight;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: a button in the Dispatch tab. {@code action} is one of {@link #MODE_DISPATCH}, {@link #MODE_VANILLA},
 * {@link #SEAT} (citizenId), {@link #CLEAR_SEAT}, {@link #ROLE} (citizenId, value = role key), and the Phase 6 task, rule and zone actions below.
 * The server validates everything again; the client never changes state itself.
 */
public record DispatchActionPayload(int colonyId, ResourceLocation dimension, BlockPos warehouse, String action, int citizenId,
                                    String value) implements CustomPacketPayload
{
    public static final String MODE_DISPATCH = "mode_dispatch";
    public static final String MODE_VANILLA = "mode_vanilla";
    public static final String SEAT = "seat";
    public static final String CLEAR_SEAT = "clear_seat";
    public static final String ROLE = "role";
    // Phase 6 (value = task id): pin/unpin, cancel the hut's request, move to the next courier.
    public static final String PIN = "pin";
    public static final String CANCEL = "cancel";
    public static final String REASSIGN = "reassign";
    // Phase 6 (value = rule key, see DispatchViewPayload.RuleLine): first/second button, remove; add a rule for the held item.
    public static final String RULE_B1 = "rule_b1";
    public static final String RULE_B2 = "rule_b2";
    public static final String RULE_REMOVE = "rule_remove";
    public static final String RULE_ADD_HELD = "rule_add_held";
    // Phase 6 (citizenId unused, value = rack position as a number): clear a rack's zone.
    public static final String ZONE_CLEAR = "zone_clear";

    public static final Type<DispatchActionPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "dispatch_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DispatchActionPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, DispatchActionPayload::colonyId,
        ResourceLocation.STREAM_CODEC, DispatchActionPayload::dimension,
        BlockPos.STREAM_CODEC, DispatchActionPayload::warehouse,
        ByteBufCodecs.stringUtf8(32), DispatchActionPayload::action,
        ByteBufCodecs.VAR_INT, DispatchActionPayload::citizenId,
        ByteBufCodecs.stringUtf8(DispatchViewPayload.MAX_KEY), DispatchActionPayload::value,
        DispatchActionPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
