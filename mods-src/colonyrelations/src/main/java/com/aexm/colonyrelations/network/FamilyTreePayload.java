package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * S2C (Phase 4): the family tree window (spec 10): three generations around one person. Parents above, spouse
 * beside, brothers and sisters to the side, children below. Built by the server (core/SocialViews).
 */
public record FamilyTreePayload(int colonyId, ResourceLocation dimension, Node centre, List<Node> parents, List<Node> spouse,
                                List<Node> siblings, List<Node> children) implements CustomPacketPayload
{
    public static final Type<FamilyTreePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "family_tree"));

    /** Node kinds: shown in colour, greyed out, or as the leader. */
    public static final int LIVING = 0;
    public static final int DIED = 1;
    public static final int LEFT = 2;
    public static final int UNKNOWN = 3;
    public static final int PLAYER = 4;

    /**
     * @param ref  what clicking the node centres on ("c:<id>", "d:<id>:<day>"), or empty when it cannot be centred on.
     * @param line the second line: job, "died on day 12", "the colony's leader"...
     */
    public record Node(String ref, Component name, Component line, int kind)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, Node> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(48), Node::ref,
            ComponentSerialization.STREAM_CODEC, Node::name,
            ComponentSerialization.STREAM_CODEC, Node::line,
            ByteBufCodecs.VAR_INT, Node::kind,
            Node::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Node>> NODES = Node.CODEC.apply(ByteBufCodecs.list(64));

    public static final StreamCodec<RegistryFriendlyByteBuf, FamilyTreePayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.colonyId);
            ResourceLocation.STREAM_CODEC.encode(buf, p.dimension);
            Node.CODEC.encode(buf, p.centre);
            NODES.encode(buf, p.parents);
            NODES.encode(buf, p.spouse);
            NODES.encode(buf, p.siblings);
            NODES.encode(buf, p.children);
        },
        buf -> new FamilyTreePayload(buf.readVarInt(), ResourceLocation.STREAM_CODEC.decode(buf), Node.CODEC.decode(buf), NODES.decode(buf),
            NODES.decode(buf), NODES.decode(buf), NODES.decode(buf)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
