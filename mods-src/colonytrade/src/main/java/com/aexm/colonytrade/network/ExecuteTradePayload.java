package com.aexm.colonytrade.network;

import com.aexm.colonytrade.ColonyTrade;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * Client asks to run a trade. Either side may be empty (a one-way shipment), but not both.
 *
 * @param colonyId         the colony whose town hall is open (sends {@code give}, receives {@code receive}).
 * @param dimension        its dimension.
 * @param partnerId        the other colony.
 * @param partnerDimension its dimension.
 * @param give             item sent to the partner (count ignored), or empty.
 * @param giveAmount       how many to send.
 * @param receive          item taken from the partner (count ignored), or empty.
 * @param receiveAmount    how many to take.
 */
public record ExecuteTradePayload(int colonyId, ResourceLocation dimension, int partnerId, ResourceLocation partnerDimension,
                                  ItemStack give, int giveAmount, ItemStack receive, int receiveAmount) implements CustomPacketPayload
{
    public static final Type<ExecuteTradePayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "execute_trade"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExecuteTradePayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.colonyId);
            buf.writeResourceLocation(p.dimension);
            buf.writeVarInt(p.partnerId);
            buf.writeResourceLocation(p.partnerDimension);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.give);
            buf.writeVarInt(p.giveAmount);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.receive);
            buf.writeVarInt(p.receiveAmount);
        },
        buf -> new ExecuteTradePayload(
            buf.readVarInt(),
            buf.readResourceLocation(),
            buf.readVarInt(),
            buf.readResourceLocation(),
            ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
            buf.readVarInt(),
            ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
            buf.readVarInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
