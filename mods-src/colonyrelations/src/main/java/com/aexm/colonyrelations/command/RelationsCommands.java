package com.aexm.colonyrelations.command;

import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.MineColoniesHooks;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.Reputation;
import com.aexm.colonyrelations.core.SocialViews;
import com.aexm.colonyrelations.core.SocialScheduler;
import com.aexm.colonyrelations.core.life.LifeEngine;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.romance.Household;
import com.aexm.colonyrelations.core.romance.Journal;
import com.aexm.colonyrelations.events.EventDef;
import com.aexm.colonyrelations.events.EventLoader;
import com.aexm.colonyrelations.events.EventService;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * {@code /colonyrelations}, for the colony the player stands in:
 * <ul>
 *     <li>{@code inspect <citizenId>}: traits, your record with them, and their circle (ACCESS_HUTS).</li>
 *     <li>{@code set <citizenId> <stat> <value>}: test helper, op level 2; sets the citizen's view of you. Romance still
 *     goes through RomanceGate.</li>
 *     <li>{@code event list}: the decisions waiting for the leader, each with a [Resolve] link.</li>
 *     <li>{@code event <id> [colony] [dimension]}: opens a decision; what [Resolve] in chat runs. The colony is named
 *     in the link, so it works from anywhere; typed without it, it means the colony you stand in.</li>
 *     <li>{@code name <citizenId> <name>}: names a newborn after the "Name the child yourself" choice.</li>
 *     <li>{@code debug events on|off}: log every MineColonies event (Phase 0 hook check), op level 2.</li>
 *     <li>{@code debug perf}: average scheduler cost per tick.</li>
 *     <li>{@code debug life}: counts of couples and waiting decisions.</li>
 *     <li>{@code debug hours <n>}: the colony lives n extra hours, a few per second (test helper).</li>
 *     <li>{@code debug fire <event> <a> [b] [c]}: raises any event (test helper, Phase 4 exit criterion). c takes the
 *     event's third role (the one both suitors want, the child...); a personal event belongs to whoever types it.</li>
 *     <li>{@code debug bond <a> <b> <state>}: sets the bond of two citizens; RomanceGate still applies (test helper).</li>
 *     <li>Phase 4: {@code social} (the Social page, also without a town hall window), {@code family <citizen>} (family
 *     tree), {@code reputation}, {@code household [set | surname <name>]} and {@code adopt <child>} (colony owner).</li>
 *     <li>0.7.0: {@code journal} (the Relationship Journal window; its key is retired, D51).</li>
 * </ul>
 */
public final class RelationsCommands
{
    private RelationsCommands()
    {
    }

    public static void register(final RegisterCommandsEvent event)
    {
        final var root = Commands.literal("colonyrelations");
        root.then(Commands.literal("inspect").then(Commands.argument("citizen", IntegerArgumentType.integer(1))
            .executes(RelationsCommands::inspect)));
        root.then(Commands.literal("set").requires(s -> s.hasPermission(2))
            .then(Commands.argument("citizen", IntegerArgumentType.integer(1))
                .then(Commands.argument("stat", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Stat.values()).map(Stat::id), b))
                    .then(Commands.argument("value", FloatArgumentType.floatArg(-100, 100)).executes(RelationsCommands::set)))));
        root.then(Commands.literal("event")
            .then(Commands.literal("list").executes(RelationsCommands::eventList))
            .then(Commands.argument("id", IntegerArgumentType.integer(1))
                .executes(c -> eventOpen(c, false))
                .then(Commands.argument("colony", IntegerArgumentType.integer(1))
                    .then(Commands.argument("dimension", ResourceLocationArgument.id()).executes(c -> eventOpen(c, true))))));
        root.then(Commands.literal("name").then(Commands.argument("citizen", IntegerArgumentType.integer(1))
            .then(Commands.argument("name", StringArgumentType.greedyString()).executes(RelationsCommands::name))));
        root.then(Commands.literal("debug").requires(s -> s.hasPermission(2))
            .then(Commands.literal("events")
                .then(Commands.literal("on").executes(c -> events(c, true)))
                .then(Commands.literal("off").executes(c -> events(c, false))))
            .then(Commands.literal("perf").executes(RelationsCommands::perf))
            .then(Commands.literal("life").executes(RelationsCommands::life))
            .then(Commands.literal("hours").then(Commands.argument("hours", IntegerArgumentType.integer(1, 24 * 60)).executes(RelationsCommands::hours)))
            .then(Commands.literal("fire").then(Commands.argument("event", ResourceLocationArgument.id())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(EventLoader.all().keySet(), b))
                .then(Commands.argument("a", IntegerArgumentType.integer(1))
                    .executes(c -> fire(c, 1))
                    .then(Commands.argument("b", IntegerArgumentType.integer(1))
                        .executes(c -> fire(c, 2))
                        .then(Commands.argument("c", IntegerArgumentType.integer(1)).executes(c -> fire(c, 3)))))))
            .then(Commands.literal("bond").then(Commands.argument("a", IntegerArgumentType.integer(1))
                .then(Commands.argument("b", IntegerArgumentType.integer(1))
                    .then(Commands.argument("state", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(RomanticState.values()).map(RomanticState::id), b))
                        .executes(RelationsCommands::bond))))));
        // Phase 4: the Social page, the family tree, the household and the Reputation profile.
        root.then(Commands.literal("social").executes(RelationsCommands::social));
        root.then(Commands.literal("family").then(Commands.argument("citizen", IntegerArgumentType.integer(1)).executes(RelationsCommands::family)));
        root.then(Commands.literal("reputation").executes(RelationsCommands::reputation));
        root.then(Commands.literal("household")
            .executes(RelationsCommands::householdStatus)
            .then(Commands.literal("set").executes(RelationsCommands::householdSet))
            .then(Commands.literal("surname").then(Commands.argument("name", StringArgumentType.word()).executes(RelationsCommands::householdSurname))));
        // 0.7.0: the Journal window, now that its key is retired (the Journal is the Realm Ledger's People cover, D51).
        root.then(Commands.literal("journal").executes(RelationsCommands::journal));
        root.then(Commands.literal("adopt").then(Commands.argument("child", IntegerArgumentType.integer(1)).executes(RelationsCommands::adopt)));
        event.getDispatcher().register(root);
    }

    private static int inspect(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        final ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(IntegerArgumentType.getInteger(ctx, "citizen"));
        if (citizen == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_citizen"));
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final PartyRef c = PartyRef.citizen(colony.getID(), citizen.getId());
        final StringBuilder traits = new StringBuilder();
        for (final Trait t : svc.traits(citizen.getId()))
        {
            traits.append(t.id()).append(' ');
        }
        ctx.getSource().sendSuccess(() -> Component.literal(citizen.getName() + " (#" + citizen.getId() + ", child=" + citizen.isChild()
            + ") traits: " + traits.toString().trim()), false);
        ctx.getSource().sendSuccess(() -> Component.literal("  → you: " + line(svc.get(c, PartyRef.player(player.getUUID())))), false);
        for (final IRelationship r : svc.recordsOf(c))
        {
            if (r.to().isCitizen())
            {
                final ICitizenData other = svc.citizen(r.to().citizenId());
                final String name = other == null ? "#" + r.to().citizenId() : other.getName();
                ctx.getSource().sendSuccess(() -> Component.literal("  → " + name + ": " + line(r)), false);
            }
        }
        return 1;
    }

    private static String line(final IRelationship r)
    {
        final StringBuilder sb = new StringBuilder(r.tier().id());
        if (r.state() != null && r.state().romantic())
        {
            sb.append('/').append(r.state().id());
        }
        for (final Stat s : Stat.values())
        {
            final float v = r.get(s);
            if (v != 0f)
            {
                sb.append(' ').append(s.id()).append('=').append(String.format(Locale.ROOT, "%.1f", v));
            }
        }
        return sb.toString();
    }

    private static int set(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        final ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(IntegerArgumentType.getInteger(ctx, "citizen"));
        final Stat stat = Stat.byId(StringArgumentType.getString(ctx, "stat"));
        if (citizen == null || stat == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_citizen"));
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final PartyRef c = PartyRef.citizen(colony.getID(), citizen.getId());
        final PartyRef p = PartyRef.player(player.getUUID());
        final float target = stat.clamp(FloatArgumentType.getFloat(ctx, "value"));
        // Applied as a raw difference through modify(), so listeners and RomanceGate still run (diminishing returns
        // make the result approximate; repeat the command to converge).
        final float current = svc.get(c, p).get(stat);
        final float applied = svc.modify(c, p, stat, target - current, Reason.of("colonyrelations:command"));
        ctx.getSource().sendSuccess(() -> Component.literal(citizen.getName() + " " + stat.id() + ": " + String.format(Locale.ROOT, "%.1f → %.1f", current, current + applied)), true);
        return 1;
    }

    private static int events(final CommandContext<CommandSourceStack> ctx, final boolean on)
    {
        MineColoniesHooks.setLogging(on);
        ctx.getSource().sendSuccess(() -> Component.literal("Colony event logging " + (on ? "on" : "off") + " ("
            + MineColoniesHooks.subscribedCount() + " MineColonies event types subscribed). See logs/latest.log, prefix [colonyrelations/events]."), true);
        return 1;
    }

    private static int perf(final CommandContext<CommandSourceStack> ctx)
    {
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Social scheduler: %.4f ms per tick on average (target < 0.5).",
            SocialScheduler.averageMsPerTick())), false);
        return 1;
    }

    // ---- Phase 2: decisions, naming and test helpers ----------------------------------------------------------------

    private static int eventList(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final int shown = EventService.list(player, colony);
        if (shown == 0)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.event.none"), false);
        }
        return shown;
    }

    private static int eventOpen(final CommandContext<CommandSourceStack> ctx, final boolean named) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony;
        if (named)
        {
            colony = IColonyManager.getInstance().getColonyByDimension(IntegerArgumentType.getInteger(ctx, "colony"),
                ResourceKey.create(Registries.DIMENSION, ResourceLocationArgument.getId(ctx, "dimension")));
            if (colony == null || colony.getWorld() == null || colony.getWorld().isClientSide())
            {
                ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_event"));
                return 0;
            }
        }
        else
        {
            colony = colonyHere(ctx, player);
            if (colony == null)
            {
                return 0;
            }
        }
        // EventService checks that the event is still open and that this player may decide it.
        return EventService.open(player, colony, IntegerArgumentType.getInteger(ctx, "id")) ? 1 : 0;
    }

    private static int name(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final ICitizenData citizen = colony.getCitizenManager().getCivilian(IntegerArgumentType.getInteger(ctx, "citizen"));
        final RelationsService svc = RelationsService.of(colony);
        final String open = citizen == null ? "" : LifeEngine.single("naming", citizen.getId());
        if (citizen == null || !EventService.canLead(player, colony) || svc.book().mark(open, -1) < 0)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.name_closed"));
            return 0;
        }
        final String name = StringArgumentType.getString(ctx, "name").strip();
        if (name.isEmpty() || name.length() > 40 || name.chars().anyMatch(Character::isISOControl))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.name_bad"));
            return 0;
        }
        final String before = citizen.getName();
        // The same two steps a vanilla name tag takes on a citizen (EntityCitizen#setCustomName, 1.1.1420).
        citizen.setName(name);
        citizen.getEntity().ifPresent(entity -> entity.setCustomName(Component.literal(name)));
        svc.book().clearMark(open);
        svc.markDirty();
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.command.named", before, name), false);
        return 1;
    }

    private static int life(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final Map<RomanticState, Integer> couples = new HashMap<>();
        final Set<String> counted = new HashSet<>();
        for (final ICitizenData citizen : colony.getCitizenManager().getCitizens())
        {
            for (final IRelationship r : svc.recordsOf(PartyRef.citizen(colony.getID(), citizen.getId())))
            {
                if (r.to().isCitizen() && r.state() != null && r.state().exclusive()
                    && counted.add(LifeEngine.pair("couple", citizen.getId(), r.to().citizenId())))
                {
                    couples.merge(r.state(), 1, Integer::sum);
                }
            }
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.command.life",
            couples.getOrDefault(RomanticState.COURTING, 0), couples.getOrDefault(RomanticState.ENGAGED, 0),
            couples.getOrDefault(RomanticState.MARRIED, 0), couples.getOrDefault(RomanticState.SEPARATED, 0),
            svc.book().pending().size()), false);
        return 1;
    }

    private static int hours(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final int hours = IntegerArgumentType.getInteger(ctx, "hours");
        LifePaths.skip(RelationsService.of(colony), hours);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.command.hours", hours, (hours + LifePaths.HOURS_PER_PASS - 1) / LifePaths.HOURS_PER_PASS), true);
        return hours;
    }

    private static int fire(final CommandContext<CommandSourceStack> ctx, final int count) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final ResourceLocation event = ResourceLocationArgument.getId(ctx, "event");
        final EventDef def = EventLoader.get(event.toString());
        if (def == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.not_fired", event.toString()));
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final int a = IntegerArgumentType.getInteger(ctx, "a");
        final int b = count >= 2 ? IntegerArgumentType.getInteger(ctx, "b") : -1;
        final int c = count >= 3 ? IntegerArgumentType.getInteger(ctx, "c") : -1;
        for (final int id : new int[] {a, b, c})
        {
            if (id > 0 && svc.citizen(id) == null)
            {
                ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_citizen"));
                return 0;
            }
        }
        final List<String> missing = EventService.missingRoles(def, EventService.handRoles(svc, def, a, b, c, player.getUUID()));
        if (!missing.isEmpty())
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.fired_need", event.toString(), String.join(", ", missing)));
            return 0;
        }
        final int uid = EventService.fireByHand(svc, event.toString(), a, b, c, player.getUUID());
        if (uid < 0)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.not_fired", event.toString()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.command.fired", event.toString(), uid), true);
        return 1;
    }

    // ---- Phase 4 -------------------------------------------------------------------------------------------------------

    private static int journal(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        Journal.send(ctx.getSource().getPlayerOrException());
        return 1;
    }

    private static int social(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        SocialViews.sendSocial(player, RelationsService.of(colony), true);
        return 1;
    }

    private static int family(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final int id = IntegerArgumentType.getInteger(ctx, "citizen");
        if (svc.citizen(id) == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_citizen"));
            return 0;
        }
        SocialViews.sendFamily(player, svc, "c:" + id);
        return 1;
    }

    private static int reputation(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final Map<Reputation.Profile, Integer> points = Reputation.points(player.getUUID());
        final Reputation.Profile top = Reputation.top(points);
        ctx.getSource().sendSuccess(() -> top == null ? Component.translatable("colonyrelations.reputation.none")
            : Component.translatable("colonyrelations.reputation.top", Component.translatable(top.translationKey())), false);
        for (final Reputation.Profile profile : Reputation.Profile.values())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.reputation.line", Component.translatable(profile.translationKey()),
                points.getOrDefault(profile, 0)), false);
        }
        return 1;
    }

    @Nullable
    private static IColony ownColonyHere(final CommandContext<CommandSourceStack> ctx, final ServerPlayer player)
    {
        final IColony colony = colonyHere(ctx, player);
        if (colony != null && !player.getUUID().equals(colony.getPermissions().getOwner()))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.household.not_owner"));
            return null;
        }
        return colony;
    }

    private static int householdStatus(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final String surname = svc.book().note(Household.surnameKey(player.getUUID()));
        // The leader's children (born to the household or adopted) carry the leader's name as a parent (Family).
        final String me = player.getGameProfile().getName();
        final long kids = svc.colony().getCitizenManager().getCitizens().stream()
            .filter(c -> c.getParents() != null && (me.equals(c.getParents().getA()) || me.equals(c.getParents().getB()))).count();
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.household.status", Household.describe(svc, player.getUUID()),
            surname == null ? Component.translatable("colonyrelations.household.surname_none") : Component.literal(surname), kids), false);
        return 1;
    }

    private static int householdSet(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = ownColonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final IBuilding building = colony.getServerBuildingManager().getBuilding(player.blockPosition(), IBuilding.class);
        final IBuilding here = building != null ? building : buildingAround(colony, player);
        final RelationsService svc = RelationsService.of(colony);
        if (here == null || !Household.set(svc, player.getUUID(), here))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.household.not_residence"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.household.set", Household.describe(svc, player.getUUID())), true);
        return 1;
    }

    /** The colony building whose footprint holds the player (MineColonies' own lookup is by hut block position). */
    @Nullable
    private static IBuilding buildingAround(final IColony colony, final ServerPlayer player)
    {
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.isInBuilding(player.blockPosition()))
            {
                return b;
            }
        }
        return null;
    }

    private static int householdSurname(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = ownColonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final String name = StringArgumentType.getString(ctx, "name").strip();
        if (name.isEmpty() || name.length() > 24)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.name_bad"));
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        svc.book().setNote(Household.surnameKey(player.getUUID()), name);
        svc.markDirty();
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.household.surname", name), true);
        return 1;
    }

    private static int adopt(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = ownColonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        return SocialViews.adopt(player, RelationsService.of(colony), IntegerArgumentType.getInteger(ctx, "child")) ? 1 : 0;
    }

    private static int bond(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        if (colony == null)
        {
            return 0;
        }
        final ICitizenData a = colony.getCitizenManager().getCivilian(IntegerArgumentType.getInteger(ctx, "a"));
        final ICitizenData b = colony.getCitizenManager().getCivilian(IntegerArgumentType.getInteger(ctx, "b"));
        final RomanticState state = RomanticState.byId(StringArgumentType.getString(ctx, "state"));
        if (a == null || b == null || a.getId() == b.getId())
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_citizen"));
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        // Through the same path as the game, so RomanceGate has the last word here too.
        if (!LifePaths.setState(svc, a.getId(), b.getId(), state, svc.today()))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.bond_refused"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyrelations.command.bond", a.getName(), b.getName(),
            Component.translatable(state.translationKey())), true);
        return 1;
    }

    private static IColony colonyHere(final CommandContext<CommandSourceStack> ctx, final ServerPlayer player)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        if (colony == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_colony"));
            return null;
        }
        if (!colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_permission"));
            return null;
        }
        return colony;
    }
}
