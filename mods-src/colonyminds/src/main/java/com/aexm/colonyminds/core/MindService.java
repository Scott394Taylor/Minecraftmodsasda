package com.aexm.colonyminds.core;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.api.relationship.RelationshipKey;
import com.aexm.colonyminds.api.relationship.RelationshipValues;
import com.aexm.colonyminds.autonomy.ApprovalService;
import com.aexm.colonyminds.autonomy.Need;
import com.aexm.colonyminds.autonomy.Trait;
import com.aexm.colonyminds.data.CitizenMind;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.data.PendingRequest;
import com.aexm.colonyminds.network.DecideRequestPayload;
import com.aexm.colonyminds.network.MindSnapshotPayload;
import com.aexm.colonyminds.relationship.RelationshipGraph;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the Mind tab's content on the server (explainability, docs B5) and handles approvals from it.
 */
public final class MindService
{
    private static final int MAX_RELATIONSHIPS_SHOWN = 12;

    private MindService()
    {
    }

    public static void sendSnapshot(final ServerPlayer player, final int colonyId, final ResourceLocation dimension, final int citizenId)
    {
        final IColony colony = colony(colonyId, dimension);
        if (colony == null || !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            return;
        }
        final ICitizenData citizen = colony.getCitizenManager().getCivilian(citizenId);
        final ColonyData data = ColonyMindsState.colonyData(colony);
        if (citizen == null || data == null)
        {
            return;
        }
        final CitizenMind mind = data.minds.get(citizenId);
        PacketDistributor.sendToPlayer(player, build(colony, citizen, mind, data,
            colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS)));
    }

    public static void decide(final ServerPlayer player, final DecideRequestPayload payload)
    {
        final IColony colony = colony(payload.colonyId(), payload.dimension());
        if (colony == null)
        {
            return;
        }
        final boolean done = ApprovalService.decide(player, colony, payload.requestId(), payload.approve());
        player.displayClientMessage(Component.translatable(done
            ? (payload.approve() ? "colonyminds.gui.request.approved" : "colonyminds.gui.request.denied")
            : "colonyminds.gui.request.failed"), true);
        sendSnapshot(player, payload.colonyId(), payload.dimension(), payload.citizenId());
    }

    @Nullable
    private static IColony colony(final int colonyId, final ResourceLocation dimension)
    {
        return IColonyManager.getInstance().getColonyByDimension(colonyId, ResourceKey.create(Registries.DIMENSION, dimension));
    }

    private static MindSnapshotPayload build(final IColony colony, final ICitizenData citizen, @Nullable final CitizenMind mind,
        final ColonyData data, final boolean canDecide)
    {
        final List<Component> traits = new ArrayList<>();
        final List<Component> needs = new ArrayList<>();
        final List<Component> decisions = new ArrayList<>();
        final List<Component> lines = new ArrayList<>();
        if (mind != null)
        {
            for (final Map.Entry<Trait, Float> t : mind.traits.entrySet())
            {
                traits.add(Component.translatable("colonyminds.gui.trait_line", Component.translatable(t.getKey().translationKey()),
                    Math.round(t.getValue() * 100)));
            }
            if (mind.goal != CitizenMind.Goal.NONE)
            {
                traits.add(Component.translatable("colonyminds.gui.goal_line",
                    Component.translatable("colonyminds.goal." + mind.goal.name().toLowerCase(Locale.ROOT))));
            }
            for (final Need need : Need.values())
            {
                needs.add(Component.translatable("colonyminds.gui.need_line",
                    Component.translatable("colonyminds.need." + need.name().toLowerCase(Locale.ROOT)),
                    Math.round(mind.needs.getOrDefault(need, 0f) * 100)));
            }
            final long now = colony.getWorld().getGameTime();
            final Iterator<CitizenMind.DecisionRecord> it = mind.decisions.descendingIterator();
            while (it.hasNext())
            {
                final CitizenMind.DecisionRecord r = it.next();
                decisions.add(Component.translatable("colonyminds.gui.decision_line",
                    Math.max(0, (now - r.gameTime()) / 1200),
                    Component.translatable("colonyminds.decision." + r.type() + "." + r.outcome()),
                    Component.translatable(r.reasonKey(), r.reasonArgs().toArray()),
                    String.format(Locale.ROOT, "%.2f", r.score())));
            }
            final Iterator<Component> log = mind.recentLog.descendingIterator();
            while (log.hasNext())
            {
                lines.add(log.next());
            }
        }

        final List<Component> relationships = new ArrayList<>();
        final List<Map.Entry<Integer, RelationshipGraph.Edge>> edges = new ArrayList<>();
        for (final Map.Entry<Long, RelationshipGraph.Edge> e : data.relationships.raw().entrySet())
        {
            final RelationshipKey key = RelationshipKey.unpack(e.getKey());
            if (key.involves(citizen.getId()))
            {
                edges.add(Map.entry(key.other(citizen.getId()), e.getValue()));
            }
        }
        edges.sort(Comparator.comparingDouble((Map.Entry<Integer, RelationshipGraph.Edge> e) -> strength(e.getValue().values)).reversed());
        for (final Map.Entry<Integer, RelationshipGraph.Edge> e : edges.subList(0, Math.min(MAX_RELATIONSHIPS_SHOWN, edges.size())))
        {
            final ICitizenData other = colony.getCitizenManager().getCivilian(e.getKey());
            if (other == null)
            {
                continue;
            }
            final RelationshipValues v = e.getValue().values;
            final Component state = ColonyMinds.stateRegistry().get(e.getValue().state)
                .map(s -> (Component) Component.translatable(s.translationKey()))
                .orElse(Component.literal(e.getValue().state.toString()));
            relationships.add(Component.translatable("colonyminds.gui.relationship_line", other.getName(), state,
                Math.round(v.familiarity()), Math.round(v.affinity()), Math.round(v.trust()), Math.round(v.rivalry())));
        }

        final List<Integer> pendingIds = new ArrayList<>();
        final List<Component> pendingText = new ArrayList<>();
        for (final PendingRequest p : data.pending)
        {
            if (p.citizenId() == citizen.getId())
            {
                pendingIds.add(p.id());
                pendingText.add(Component.translatable("colonyminds.request." + p.kind(), Component.translatable(p.reasonKey(), p.reasonArgs().toArray())));
            }
        }

        return new MindSnapshotPayload(citizen.getId(), traits, needs, decisions, relationships, lines, pendingIds, pendingText, canDecide);
    }

    /** Sort key: how much this relationship matters, regardless of sign. Romance deliberately not shown in values. */
    private static double strength(final RelationshipValues v)
    {
        return v.familiarity() + Math.abs(v.affinity()) + v.trust() + v.rivalry();
    }
}
