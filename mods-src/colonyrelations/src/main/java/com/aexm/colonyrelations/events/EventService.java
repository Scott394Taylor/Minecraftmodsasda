package com.aexm.colonyrelations.events;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.romance.PlayerMarriage;
import com.aexm.colonyrelations.network.EventOpenPayload;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Player-resolved events (spec section 7), server side: an event is fired with its participants, waits in the
 * colony's save for the leader, and runs its default choice when the response window ends. Everything is validated
 * here; the client only shows the window and sends back a choice id.
 */
public final class EventService
{
    private EventService()
    {
    }

    /** Owner, or an officer when officersCanLead is on (spec 6 and 11). */
    public static boolean canLead(final Player player, final IColony colony)
    {
        if (player.getUUID().equals(colony.getPermissions().getOwner()))
        {
            return true;
        }
        return RelationsConfig.OFFICERS_CAN_LEAD.get() && colony.getPermissions().getRank(player).equals(colony.getPermissions().getRankOfficer());
    }

    private static boolean leaderOnline(final IColony colony)
    {
        for (final Player player : colony.getMessagePlayerEntities())
        {
            if (canLead(player, colony))
            {
                return true;
            }
        }
        return false;
    }

    /** The player a personal event belongs to (its "player" role), or null for a colony event. */
    @Nullable
    public static UUID owner(final ColonyBook.Pending pending)
    {
        final EventDef def = EventLoader.get(pending.event());
        final String key = pending.roles().get("player");
        if (def == null || !def.personal() || key == null || !key.startsWith("p:"))
        {
            return null;
        }
        try
        {
            return UUID.fromString(key.substring(2));
        }
        catch (final IllegalArgumentException e)
        {
            return null;
        }
    }

    /** Personal events are answered by their own player only; colony events by the leader. */
    public static boolean canDecide(final Player player, final IColony colony, final ColonyBook.Pending pending)
    {
        final EventDef def = EventLoader.get(pending.event());
        if (def != null && def.personal())
        {
            return player.getUUID().equals(owner(pending));
        }
        return canLead(player, colony);
    }

    private static boolean deciderOnline(final IColony colony, final ColonyBook.Pending pending)
    {
        final UUID owner = owner(pending);
        if (owner == null)
        {
            return leaderOnline(colony);
        }
        return colony.getWorld().getServer() != null && colony.getWorld().getServer().getPlayerList().getPlayer(owner) != null;
    }

    /** Who stands behind "leader" in the effects: the event's own player, or the given leader. */
    @Nullable
    private static UUID leaderFor(final ColonyBook.Pending pending, @Nullable final UUID leader)
    {
        final UUID owner = owner(pending);
        return owner != null ? owner : leader;
    }

    // ---- firing ------------------------------------------------------------------------------------------------------

    /**
     * Queues an event for the leader and tells them in chat.
     *
     * @return the event's number in this colony, or -1 if the definition is missing.
     */
    public static int fire(final RelationsService svc, final String eventId, final Map<String, String> roles, final Map<String, String> data, final long day)
    {
        final EventDef def = EventLoader.get(eventId);
        if (def == null)
        {
            ColonyRelations.LOGGER.warn("[colonyrelations] event {} is not defined in any datapack; nothing fired", eventId);
            return -1;
        }
        final ColonyBook book = svc.book();
        for (final ColonyBook.Pending p : book.pending())
        {
            if (p.event().equals(eventId) && p.roles().equals(roles))
            {
                return p.uid();
            }
        }
        final int uid = (int) book.mark("uid", 0) + 1;
        book.setMark("uid", uid);
        // The window runs from now on the colony clock, also for an event raised while hours are being caught up.
        final ColonyBook.Pending pending = new ColonyBook.Pending(uid, eventId, Map.copyOf(roles), day,
            svc.nowHour() + 24L * def.windowDays(), Map.copyOf(data));
        book.pending().add(pending);
        svc.markDirty();
        alert(svc, pending, def);
        return uid;
    }

    /**
     * Phase 4 exit criterion ("every event triggerable by a debug command"): the roles for an event raised by hand.
     * a and b take roles a and b; c takes the event's third role ({@link EventDef#thirdRole}: "target", "child",
     * "confidant", ...); a personal event belongs to {@code player}. Ids below 1 mean "not given".
     */
    public static Map<String, String> handRoles(final RelationsService svc, final EventDef def, final int a, final int b, final int c,
        @Nullable final UUID player)
    {
        final Map<String, String> roles = new HashMap<>();
        final int colonyId = svc.colony().getID();
        if (a > 0)
        {
            roles.put("a", PartyRef.citizen(colonyId, a).key());
        }
        if (b > 0)
        {
            roles.put("b", PartyRef.citizen(colonyId, b).key());
        }
        if (c > 0)
        {
            roles.put(def.thirdRole(), PartyRef.citizen(colonyId, c).key());
        }
        if (def.personal() && player != null)
        {
            roles.put("player", PartyRef.player(player).key());
        }
        return roles;
    }

    /** The roles in {@link EventDef#needs} that {@code roles} lacks. */
    public static List<String> missingRoles(final EventDef def, final Map<String, String> roles)
    {
        final List<String> out = new ArrayList<>();
        for (final String role : def.needs())
        {
            if (!roles.containsKey(role))
            {
                out.add(role);
            }
        }
        return out;
    }

    /**
     * Raises an event by hand (the debug command and the in-game tests). The third name in the texts ({x}) is c's name,
     * else b's, else a's.
     *
     * @return the event's number; -1 if it is not defined; -2 if a role it needs is missing or a citizen is not here.
     */
    public static int fireByHand(final RelationsService svc, final String eventId, final int a, final int b, final int c, @Nullable final UUID player)
    {
        final EventDef def = EventLoader.get(eventId);
        if (def == null)
        {
            return -1;
        }
        for (final int id : new int[] {a, b, c})
        {
            if (id > 0 && svc.citizen(id) == null)
            {
                return -2;
            }
        }
        final Map<String, String> roles = handRoles(svc, def, a, b, c, player);
        if (a <= 0 || !missingRoles(def, roles).isEmpty())
        {
            return -2;
        }
        final int named = c > 0 ? c : b > 0 ? b : a;
        return fire(svc, eventId, roles, Map.of("name", svc.citizen(named).getName()), svc.today());
    }

    public static Object[] names(final RelationsService svc, final ColonyBook.Pending pending)
    {
        final Map<String, PartyRef> roles = Effects.roles(svc.colony().getID(), pending.roles());
        return new Object[] {
            roles.containsKey("a") ? LifePaths.name(svc, roles.get("a")) : "?",
            roles.containsKey("b") ? LifePaths.name(svc, roles.get("b")) : "?",
            pending.data().getOrDefault("name", "?")};
    }

    public static Component timeLeft(final RelationsService svc, final ColonyBook.Pending pending)
    {
        final long hours = pending.deadlineHour() - svc.nowHour();
        if (hours >= 48)
        {
            return Component.translatable("colonyrelations.event.time_days", hours / 24);
        }
        return Component.translatable("colonyrelations.event.time_hours", Math.max(1, hours));
    }

    /** The clickable [Resolve] of the chat alert. It names the colony, so it works from anywhere. */
    private static Component resolveLink(final RelationsService svc, final ColonyBook.Pending pending)
    {
        final String command = "/colonyrelations event " + pending.uid() + " " + svc.colony().getID() + " " + svc.colony().getDimension().location();
        return Component.translatable("colonyrelations.event.resolve").withStyle(style -> style.withColor(ChatFormatting.GREEN).withBold(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("colonyrelations.event.resolve.hover"))));
    }

    private static MutableComponent alertLine(final RelationsService svc, final ColonyBook.Pending pending, final EventDef def)
    {
        return Component.translatable("colonyrelations.event.alert",
                Component.translatable(def.title(), names(svc, pending)).withStyle(ChatFormatting.GOLD), timeLeft(svc, pending))
            .append(" ").append(resolveLink(svc, pending));
    }

    private static void alert(final RelationsService svc, final ColonyBook.Pending pending, final EventDef def)
    {
        final MutableComponent line = alertLine(svc, pending, def);
        final UUID owner = owner(pending);
        if (owner != null)
        {
            final ServerPlayer player = svc.colony().getWorld().getServer() == null ? null : svc.colony().getWorld().getServer().getPlayerList().getPlayer(owner);
            if (player != null)
            {
                player.sendSystemMessage(line);
            }
            return;
        }
        for (final Player player : svc.colony().getMessagePlayerEntities())
        {
            if (canLead(player, svc.colony()))
            {
                player.sendSystemMessage(line);
            }
        }
    }

    /**
     * Lists the colony's waiting decisions to a player, each with its [Resolve] link.
     *
     * @return how many were listed.
     */
    public static int list(final ServerPlayer player, final IColony colony)
    {
        final RelationsService svc = RelationsService.of(colony);
        int shown = 0;
        for (final ColonyBook.Pending pending : svc.book().pending())
        {
            final EventDef def = EventLoader.get(pending.event());
            if (def != null && canDecide(player, colony, pending))
            {
                player.sendSystemMessage(Component.translatable("colonyrelations.event.list", pending.uid(),
                    Component.translatable(def.title(), names(svc, pending)).withStyle(ChatFormatting.GOLD), timeLeft(svc, pending))
                    .append(" ").append(resolveLink(svc, pending)));
                shown++;
            }
        }
        return shown;
    }

    /** A player just logged in: repeat the alerts of every decision still waiting for them (as leader, or personal). */
    public static void remind(final ServerPlayer player)
    {
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            if (colony.getWorld() == null || colony.getWorld().isClientSide())
            {
                continue;
            }
            final RelationsService svc = RelationsService.of(colony);
            for (final ColonyBook.Pending pending : svc.book().pending())
            {
                final EventDef def = EventLoader.get(pending.event());
                if (def != null && canDecide(player, colony, pending))
                {
                    player.sendSystemMessage(alertLine(svc, pending, def));
                }
            }
        }
    }

    /** Pushes waiting deadlines back while nobody who may answer them is online: that time does not count (spec 11). */
    private static void extendWhileAway(final RelationsService svc, final long hours)
    {
        final List<ColonyBook.Pending> pending = svc.book().pending();
        boolean changed = false;
        for (int i = 0; i < pending.size(); i++)
        {
            if (!deciderOnline(svc.colony(), pending.get(i)))
            {
                pending.set(i, pending.get(i).extendedBy(hours));
                changed = true;
            }
        }
        if (changed)
        {
            svc.markDirty();
        }
    }

    // ---- answering ---------------------------------------------------------------------------------------------------

    @Nullable
    private static ColonyBook.Pending find(final RelationsService svc, final int uid)
    {
        for (final ColonyBook.Pending p : svc.book().pending())
        {
            if (p.uid() == uid)
            {
                return p;
            }
        }
        return null;
    }

    private static Effects.Context context(final RelationsService svc, final ColonyBook.Pending pending, @Nullable final UUID leader, final long day)
    {
        return new Effects.Context(svc, pending.event(), Effects.roles(svc.colony().getID(), pending.roles()), leaderFor(pending, leader), day,
            pending.data());
    }

    /** Sends the event window to a player who may decide it. */
    public static boolean open(final ServerPlayer player, final IColony colony, final int uid)
    {
        final RelationsService svc = RelationsService.of(colony);
        final ColonyBook.Pending pending = find(svc, uid);
        final EventDef def = pending == null ? null : EventLoader.get(pending.event());
        if (def == null)
        {
            player.displayClientMessage(Component.translatable("colonyrelations.event.gone").withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (!canDecide(player, colony, pending))
        {
            player.displayClientMessage(Component.translatable("colonyrelations.event.not_leader").withStyle(ChatFormatting.RED), false);
            return false;
        }
        final long day = svc.today();
        final Object[] names = names(svc, pending);
        final Effects.Context ctx = context(svc, pending, player.getUUID(), day);
        final boolean hints = RelationsConfig.EVENT_PREVIEW.get() != RelationsConfig.Preview.HIDDEN;
        final List<EventOpenPayload.ChoiceLine> choices = new ArrayList<>();
        for (final EventDef.Choice c : def.choices())
        {
            final Component locked = Effects.asDecider(player, () -> Effects.unmet(ctx, c.requires()));
            choices.add(new EventOpenPayload.ChoiceLine(c.id(), Component.translatable(c.label(), names),
                hints ? Component.translatable(c.hint(), names) : Component.empty(),
                locked == null, locked == null ? Component.empty() : locked));
        }
        final Component timer = Component.translatable("colonyrelations.event.timer", timeLeft(svc, pending),
            Component.translatable(def.defaultChoice().label(), names));
        final List<Integer> portraits = new ArrayList<>();
        for (final String role : new String[] {"a", "b"})
        {
            final PartyRef party = ctx.roles().get(role);
            if (party != null && party.isCitizen() && svc.citizen(party.citizenId()) != null)
            {
                portraits.add(party.citizenId());
            }
        }
        PacketDistributor.sendToPlayer(player, new EventOpenPayload(colony.getID(), colony.getDimension().location(), uid,
            Component.translatable(def.title(), names), Component.translatable(def.text(), names), timer, portraits, choices));
        return true;
    }

    /** A player picked a choice in the window. */
    public static void choose(final ServerPlayer player, final int colonyId, final ResourceLocation dimension, final int uid, final String choiceId)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(colonyId, ResourceKey.create(Registries.DIMENSION, dimension));
        if (colony == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        final RelationsService svc = RelationsService.of(colony);
        final ColonyBook.Pending pending = find(svc, uid);
        final EventDef def = pending == null ? null : EventLoader.get(pending.event());
        final EventDef.Choice choice = def == null ? null : def.choice(choiceId);
        if (choice == null)
        {
            player.displayClientMessage(Component.translatable("colonyrelations.event.gone").withStyle(ChatFormatting.RED), false);
            return;
        }
        if (!canDecide(player, colony, pending))
        {
            player.displayClientMessage(Component.translatable("colonyrelations.event.not_leader").withStyle(ChatFormatting.RED), false);
            return;
        }
        final Effects.Context ctx = context(svc, pending, player.getUUID(), svc.today());
        final Component locked = Effects.asDecider(player, () -> Effects.unmet(ctx, choice.requires()));
        if (locked != null)
        {
            player.displayClientMessage(Component.translatable("colonyrelations.event.locked", locked).withStyle(ChatFormatting.RED), false);
            return;
        }
        final Object[] names = names(svc, pending);
        svc.book().pending().remove(pending);
        svc.markDirty();
        Effects.asDecider(player, () -> {
            Effects.apply(ctx, choice.effects());
            return null;
        });
        player.sendSystemMessage(Component.translatable("colonyrelations.event.chosen",
            Component.translatable(def.title()).withStyle(ChatFormatting.GOLD), Component.translatable(choice.label(), names)));
    }

    // ---- time --------------------------------------------------------------------------------------------------------

    /**
     * Each hour of the colony clock: answer overdue events with their default, and run what was scheduled.
     *
     * @param hour      the colony-clock hour being lived.
     * @param timeOfDay its time of day, 0-23.
     */
    public static void hourly(final RelationsService svc, final long hour, final int timeOfDay)
    {
        final IColony colony = svc.colony();
        final long day = Math.floorDiv(hour, 24L);
        final int clockHour = timeOfDay;
        if (!RelationsConfig.IGNORE_WHEN_OFFLINE.get())
        {
            // Spec 11: with ignoreWhenOffline off, the windows pause while no permitted player is online.
            extendWhileAway(svc, 1);
        }
        for (final ColonyBook.Pending pending : new ArrayList<>(svc.book().pending()))
        {
            if (hour < pending.deadlineHour())
            {
                continue;
            }
            svc.book().pending().remove(pending);
            svc.markDirty();
            final EventDef def = EventLoader.get(pending.event());
            if (def == null)
            {
                continue;
            }
            final EventDef.Choice choice = def.defaultChoice();
            final Object[] names = names(svc, pending);
            Effects.apply(context(svc, pending, colony.getPermissions().getOwner(), day), choice.effects());
            final Component line = Component.translatable("colonyrelations.event.defaulted", Component.translatable(def.title(), names),
                Component.translatable(choice.label(), names)).withStyle(ChatFormatting.GRAY);
            final UUID owner = owner(pending);
            if (owner != null)
            {
                final ServerPlayer player = colony.getWorld().getServer() == null ? null : colony.getWorld().getServer().getPlayerList().getPlayer(owner);
                if (player != null)
                {
                    player.sendSystemMessage(line);
                }
                continue;
            }
            for (final Player player : colony.getMessagePlayerEntities())
            {
                if (canLead(player, colony))
                {
                    player.sendSystemMessage(line);
                }
            }
        }

        for (final ColonyBook.Scheduled item : new ArrayList<>(svc.book().scheduled()))
        {
            final boolean wedding = item.kind().equals("wedding") || item.kind().equals(PlayerMarriage.WEDDING);
            if (day < item.dueDay() || (wedding && clockHour < RelationsConfig.WEDDING_HOUR.get() && day == item.dueDay()))
            {
                continue;
            }
            svc.book().scheduled().remove(item);
            svc.markDirty();
            final Map<String, PartyRef> roles = Effects.roles(colony.getID(), item.roles());
            final String eventId = item.data().getOrDefault("event", ColonyRelations.MOD_ID + ":scheduled");
            UUID leader = colony.getPermissions().getOwner();
            try
            {
                leader = item.data().containsKey("leader") ? UUID.fromString(item.data().get("leader")) : leader;
            }
            catch (final IllegalArgumentException ignored)
            {
                // Keep the owner.
            }
            final Effects.Context ctx = new Effects.Context(svc, eventId, roles, leader, day, item.data());
            switch (item.kind())
            {
                case "event" -> fire(svc, eventId, item.roles(), new HashMap<>(), day);
                case "effects" -> Effects.apply(ctx, Effects.parseList(item.data().getOrDefault("effects", "[]")));
                case "wedding" -> LifePaths.wedding(svc, ctx, Effects.parseList(item.data().getOrDefault("effects", "[]")));
                case PlayerMarriage.WEDDING -> PlayerMarriage.wedding(svc, item.roles(), day);
                case "promise" -> Effects.checkPromise(ctx, item);
                default -> ColonyRelations.LOGGER.warn("[colonyrelations] dropping scheduled item of unknown kind {}", item.kind());
            }
        }
    }
}
