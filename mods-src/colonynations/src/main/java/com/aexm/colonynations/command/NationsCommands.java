package com.aexm.colonynations.command;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.Provisioner;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.Delegation;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.GovernmentDay;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.government.Successions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Removal;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.Strength;
import com.aexm.colonynations.util.MathUtil;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * {@code /colonynations}. {@code talk <token> <action> [option]} is for everyone: it is what the clickable chat menu
 * of a town conversation runs (core/TalkService). Everything else is admin and test tooling (op level 2):
 * <ul>
 *   <li>{@code status}: day, counts, founding progress.</li>
 *   <li>{@code list}: nations; {@code list settlements}: the 15 nearest settlements.</li>
 *   <li>{@code inspect <settlementId>}: tier, population, morale, buildings, stock.</li>
 *   <li>{@code nearest}: the nearest settlement and its state.</li>
 *   <li>{@code found <settlementId>}: found a planned settlement now (site checks still apply).</li>
 *   <li>{@code plan}: plan the regions around you now instead of waiting for the next scan.</li>
 *   <li>{@code advance <days>}: run the simulation forward.</li>
 *   <li>{@code relation <nationA> <nationB>}: opinion, trust and standing.</li>
 *   <li>{@code dissolve <settlementId> [ruins|remove]}: abandon an AI town now (default: config {@code onRemoval}).</li>
 *   <li>{@code reputation <settlementId> [set <opinion>]}: your standing with a town; {@code set} moves it (testing).</li>
 *   <li>{@code diplomacy}: your colony's known nations, standings, treaties and envoys. {@code diplomacy meet <nation>},
 *   {@code diplomacy opinion|trust <nation> <value>} (sets it for testing), {@code diplomacy propose <nation> <treaty>}
 *   (answered at once, with every part of the formula) and {@code diplomacy break <treatyId>}.</li>
 *   <li>{@code event <id> <choice>} (everyone): answers a diplomatic event; its chat card runs it.</li>
 *   <li>{@code events}, {@code events fire <type> <nation>}: every event; start one now with a met AI nation.</li>
 *   <li>{@code ai}, {@code ai decide}: treaties and embargoes between AI nations; every AI nation decides now.</li>
 *   <li>{@code leader <nation>}: a new ruler for an AI nation now. {@code perf [reset]}: Colony Nations' tick and day cost.</li>
 * </ul>
 */
public final class NationsCommands
{
    private NationsCommands()
    {
    }

    public static void register(final RegisterCommandsEvent event)
    {
        final var root = Commands.literal("colonynations");
        // Player-facing: the clickable chat menu of a town conversation (core/TalkService).
        root.then(Commands.literal("talk").requires(CommandSourceStack::isPlayer)
            .then(Commands.argument("token", IntegerArgumentType.integer())
                .then(Commands.argument("action", StringArgumentType.word()).executes(c -> talk(c, null))
                    .then(Commands.argument("option", StringArgumentType.word()).executes(c -> talk(c, StringArgumentType.getString(c, "option")))))));
        // Player-facing: the clickable choices of a diplomatic event's chat card (core/EventService).
        root.then(Commands.literal("event").requires(CommandSourceStack::isPlayer)
            .then(Commands.argument("id", StringArgumentType.word())
                .then(Commands.argument("choice", StringArgumentType.word()).executes(NationsCommands::eventChoose))));
        // Player-facing: factions (spec 02 section 1.2): your faction, invitations, leaving.
        root.then(Commands.literal("faction").requires(CommandSourceStack::isPlayer).executes(NationsCommands::factionInfo)
            // Single-player audit SP-1: invitations, joining and leaving only while factions.multiplayer is on.
            .then(Commands.literal("invite").requires(s -> NationsConfig.multiplayer()).then(Commands.argument("player", EntityArgument.player())
                .executes(c -> factionDo(c, "invite"))))
            .then(Commands.literal("accept").requires(s -> NationsConfig.multiplayer()).then(Commands.argument("faction", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(NationsService.current()
                    .map(x -> x.factions().invitesFor(c.getSource().getPlayer() == null ? "" : c.getSource().getPlayer().getStringUUID()))
                    .orElse(List.of()), b))
                .executes(c -> factionDo(c, "accept"))))
            .then(Commands.literal("leave").requires(s -> NationsConfig.multiplayer()).executes(c -> factionDo(c, "leave")))
            .then(Commands.literal("stay").requires(s -> NationsConfig.multiplayer()).executes(c -> factionDo(c, "stay"))));
        // Admin and test tooling (op level 2).
        root.then(admin("status").executes(NationsCommands::status));
        root.then(admin("list").executes(NationsCommands::listNations)
            .then(Commands.literal("settlements").executes(NationsCommands::listSettlements)));
        root.then(admin("inspect").then(Commands.argument("settlement", StringArgumentType.word())
            .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(true), b)).executes(NationsCommands::inspect)));
        root.then(admin("nearest").executes(NationsCommands::nearest));
        root.then(admin("found").then(Commands.argument("settlement", StringArgumentType.word())
            .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(true), b)).executes(NationsCommands::found)));
        root.then(admin("plan").executes(NationsCommands::plan));
        root.then(admin("advance").then(Commands.argument("days", IntegerArgumentType.integer(1, 365)).executes(NationsCommands::advance)));
        root.then(admin("relation").then(Commands.argument("a", StringArgumentType.word())
            .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(false), b))
            .then(Commands.argument("b", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(ids(false), b))
                .executes(NationsCommands::relation))));
        root.then(admin("dissolve").then(Commands.argument("settlement", StringArgumentType.word())
            .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(true), b)).executes(c -> dissolve(c, null))
            .then(Commands.argument("mode", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("ruins", "remove"), b))
                .executes(c -> dissolve(c, StringArgumentType.getString(c, "mode"))))));
        root.then(admin("reputation").then(Commands.argument("settlement", StringArgumentType.word())
            .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(true), b)).executes(NationsCommands::reputation)
            .then(Commands.literal("set").then(Commands.argument("opinion", IntegerArgumentType.integer(-100, 100))
                .executes(NationsCommands::setReputation)))));
        // Phase 3 test tooling: see and steer your colony's diplomacy without waiting for envoys.
        root.then(admin("diplomacy").executes(NationsCommands::diplomacy)
            .then(Commands.literal("meet").then(nationArg().executes(c -> diplomacyDo(c, "meet"))))
            .then(Commands.literal("opinion").then(nationArg().then(Commands.argument("value", IntegerArgumentType.integer(-100, 100))
                .executes(c -> diplomacyDo(c, "opinion")))))
            .then(Commands.literal("trust").then(nationArg().then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                .executes(c -> diplomacyDo(c, "trust")))))
            .then(Commands.literal("propose").then(nationArg().then(Commands.argument("treaty", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                    NationsService.current().map(x -> List.copyOf(x.content().treaties.keySet())).orElse(List.of()), b))
                .executes(c -> diplomacyDo(c, "propose")))))
            .then(Commands.literal("break").then(Commands.argument("treatyId", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                    NationsService.current().map(x -> x.state().treaties.stream().map(t -> t.id).toList()).orElse(List.of()), b))
                .executes(c -> diplomacyDo(c, "break")))));
        // Phase 4 test tooling: a town's market, its stock and purse; every caravan and contract.
        root.then(admin("trade").executes(NationsCommands::tradeCaravans)
            .then(Commands.literal("market").then(Commands.argument("settlement", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(true), b)).executes(NationsCommands::tradeMarket)))
            .then(Commands.literal("stock").then(Commands.argument("settlement", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(true), b))
                .then(Commands.argument("resource", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(Resource.values()).map(Resource::id).toList(), b))
                    .then(Commands.argument("amount", IntegerArgumentType.integer(0, 100000)).executes(NationsCommands::tradeStock)))))
            .then(Commands.literal("purse").then(Commands.argument("settlement", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(ids(true), b))
                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 100000)).executes(NationsCommands::tradePurse)))));
        // Phase 5 test tooling: every joint project; count the player's share as delivered, or finish building at the next day.
        root.then(admin("projects").executes(NationsCommands::projects)
            .then(Commands.literal("fund").then(projectArg().executes(c -> projectDo(c, "fund"))))
            .then(Commands.literal("finish").then(projectArg().executes(c -> projectDo(c, "finish")))));
        // Phase 6 test tooling: events, AI-to-AI diplomacy, leader changes and what the mod costs the server.
        root.then(admin("events").executes(NationsCommands::events)
            .then(Commands.literal("fire").then(Commands.argument("type", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                    NationsService.current().map(x -> List.copyOf(x.content().events.keySet())).orElse(List.of()), b))
                .then(nationArg().executes(NationsCommands::eventsFire)))));
        root.then(admin("ai").executes(NationsCommands::ai)
            .then(Commands.literal("decide").executes(NationsCommands::aiDecide)));
        root.then(admin("leader").then(nationArg().executes(NationsCommands::leader)));
        // Factions 02 Phase 5 test tooling: an AI faction's goals, their scores and factors; review them now.
        root.then(admin("goals").then(nationArg().executes(c -> goals(c, false))
            .then(Commands.literal("review").executes(c -> goals(c, true)))));
        // Government spec 01 Phase 2 test tooling: a faction's stats, their targets, policies and succession.
        root.then(admin("government").then(nationArg().executes(NationsCommands::government)
            // Government Phase 6 test tooling: an AI faction rises now (a revolution, or a coup when no other government suits it).
            .then(Commands.literal("revolt").executes(NationsCommands::revolt))
            // Government Phase 6 part 2 test tooling: a government event happens to the faction now, whatever its trigger.
            .then(Commands.literal("event").then(Commands.argument("event", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                    NationsService.current().map(x -> List.copyOf(x.content().govEvents.keySet())).orElse(List.of()), b))
                .executes(NationsCommands::govEvent)))
            // Government Phase 7 test tooling: the faction holds this many captives of another faction (no war needed).
            .then(Commands.literal("captives").then(Commands.argument("from", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                    NationsService.current().map(x -> List.copyOf(x.state().nations.keySet())).orElse(List.of()), b))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, 100)).executes(NationsCommands::govCaptives))))));
        // Government Phase 4 test tooling: running wars, grievances, truces and the war addons found.
        root.then(admin("war").executes(NationsCommands::wars));
        root.then(admin("perf").executes(c -> perf(c, false))
            .then(Commands.literal("reset").executes(c -> perf(c, true))));
        // Factions module 03: territory and borders (admin).
        root.then(TerritoryCommands.node());
        root.then(PowerCommands.node());
        root.then(OutpostCommands.node());
        root.then(EconomyCommands.node());
        root.then(ReligionCommands.node());
        root.then(CapitalCommands.node());
        event.getDispatcher().register(root);
    }

    /** {@code /colonynations war}: every running war with its score, plus grievance and truce counts (Phase 4). */
    private static int wars(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final var state = svc.state();
        final List<com.aexm.colonynations.war.War> running = com.aexm.colonynations.war.Wars.running(state);
        final long truces = state.relations.values().stream().filter(r -> r.truceUntil > state.day).count();
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.war.header", String.valueOf(running.size()),
            String.valueOf(state.grievances.size()), String.valueOf(truces)), false);
        for (final com.aexm.colonynations.war.War w : running)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.war.line", DiplomacyService.name(state.nation(w.attacker)),
                DiplomacyService.name(state.nation(w.defender)), String.valueOf(w.startDay), String.format(java.util.Locale.ROOT, "%+.1f", w.score),
                Component.translatable("colonynations.war_goal." + w.goal), String.valueOf(w.battles + w.sieges), String.valueOf(w.occupied.size() + w.occupiedByDefender.size())),
                false);
        }
        final List<String> addons = svc.wars().addons();
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.war.addons",
            addons.isEmpty() ? Component.translatable("colonynations.war.none") : Component.literal(String.join(", ", addons))), false);
        return running.size();
    }

    /** {@code /colonynations faction}: your faction, your rank, its members (core/FactionService). */
    private static int factionInfo(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null)
        {
            return 0;
        }
        for (final Component line : svc.factions().info(player))
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** {@code /colonynations faction invite|accept|leave|stay}. */
    private static int factionDo(final CommandContext<CommandSourceStack> ctx, final String what) throws CommandSyntaxException
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null)
        {
            return 0;
        }
        final Component reply = switch (what)
        {
            case "invite" -> svc.factions().invite(player, EntityArgument.getPlayer(ctx, "player"));
            case "accept" -> svc.factions().accept(player, StringArgumentType.getString(ctx, "faction"));
            case "leave" -> svc.factions().leave(player);
            default -> svc.factions().stay(player);
        };
        ctx.getSource().sendSuccess(() -> reply, false);
        return 1;
    }

    /** {@code /colonynations event <id> <choice>}: what a choice line of an event's chat card runs. */
    private static int eventChoose(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null)
        {
            return 0;
        }
        svc.events().chooseInChat(player, StringArgumentType.getString(ctx, "id"), StringArgumentType.getString(ctx, "choice"));
        return 1;
    }

    /** {@code /colonynations events}: every open and recent event. */
    private static int events(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        for (final Component line : svc.events().adminList())
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** {@code /colonynations events fire <type> <nation>}: the event now, for your nation with that AI nation. */
    private static int eventsFire(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        final Nation self = svc == null || player == null ? null : myNation(ctx, svc, player);
        if (self == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "nation");
        final Nation ai = svc.state().nation(id);
        if (ai == null || !ai.isAi())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final Component out = svc.events().adminFire(self, StringArgumentType.getString(ctx, "type"), ai);
        ctx.getSource().sendSuccess(() -> out, false);
        return 1;
    }

    /** {@code /colonynations ai}: treaties and embargoes between AI nations. */
    private static int ai(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        for (final Component line : svc.ai().adminList())
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** {@code /colonynations ai decide}: every AI nation takes a decision now; prints what changed. */
    private static int aiDecide(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final var news = svc.ai().decideAll();
        say(ctx, "colonynations.command.ai.decided", news.size());
        for (final var n : news)
        {
            final Component line = svc.ai().newsLine(n);
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    /**
     * {@code /colonynations goals <nation> [review]}: the AI faction's goals, why and when they were chosen, its capital
     * terrain and its five best goal scores with every factor (docs/factions/design.md section 13.3). With
     * {@code review}, the faction reviews its goals now, as at its 30-day review (hysteresis applies).
     */
    private static int goals(final CommandContext<CommandSourceStack> ctx, final boolean review)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        if (!NationsConfig.goals())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.goals.off"));
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "nation");
        final Nation n = svc.state().nation(id);
        if (n == null || !n.isAi() || n.ended())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final List<String> terrain = svc.factions().terrainOf(svc.state().settlement(n.capital));
        if (review)
        {
            final Goals.Change c = svc.factions().reviewGoals(n, svc.state().day, true);
            if (c == null)
            {
                say(ctx, "colonynations.command.goals.unchanged", n.name);
            }
            else
            {
                say(ctx, "colonynations.command.goals.reviewed", n.name, goalName(c.primary()), goalName(c.secondary()));
            }
        }
        say(ctx, "colonynations.command.goals.header", n.name, goalName(n.goal), goalName(n.goal2),
            Component.translatable("colonynations.goal_reason." + (n.goalReason == null ? Goals.FOUNDED : n.goalReason)), n.goalDay,
            terrain.isEmpty() ? "-" : String.join(", ", terrain));
        final List<Goals.Score> scores = Goals.scores(svc.content(), n, terrain);
        for (final Goals.Score sc : scores.subList(0, Math.min(5, scores.size())))
        {
            final String factors = sc.factors().stream().filter(f -> f.value() != 1.0 || "seed".equals(f.kind()))
                .map(f -> f.kind() + ":" + ("seed".equals(f.kind()) ? "J" : f.id()) + " x" + MathUtil.round2(f.value())).collect(Collectors.joining(", "));
            say(ctx, "colonynations.command.goals.score", goalName(sc.goal()), MathUtil.round2(sc.score()), factors);
        }
        return 1;
    }

    private static Component goalName(final String id)
    {
        return Component.translatable(id == null ? "colonynations.goal.none" : "colonynations.goal." + id);
    }

    /**
     * {@code /colonynations government <nation>}: the faction's government stats, the targets they drift to, Popular
     * Support, its policies and slots, its succession rule, heir and last succession (docs/government/design.md
     * sections 11 to 13).
     */
    private static int government(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        if (!NationsConfig.government())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.off"));
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "nation");
        final Nation n = svc.state().nation(id);
        final GovState st = n == null ? null : n.gov;
        final GovernmentDef def = n == null || n.government == null ? null : svc.content().governments.get(n.government);
        if (n == null || n.ended() || st == null || def == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final double support = st.support >= 0 ? st.support
            : n.isAi() ? Successions.aiSupport(svc.state(), n) : svc.governments().playerSupport(n);
        say(ctx, "colonynations.command.government.header", n.name, Component.translatable("colonynations.government." + def.id),
            MathUtil.round2(st.stability), MathUtil.round2(st.legitimacy), MathUtil.round2(st.authority), MathUtil.round2(st.warSupport),
            MathUtil.round2(st.influence));
        say(ctx, "colonynations.command.government.targets", MathUtil.round2(GovStats.target(svc.content(), n, "stability", support)),
            MathUtil.round2(GovStats.target(svc.content(), n, "legitimacy", support)), MathUtil.round2(GovStats.target(svc.content(), n, "authority",
                support)), MathUtil.round2(GovStats.target(svc.content(), n, "warSupport", support)), MathUtil.round2(support));
        final int level = n.isAi() ? GovernmentDay.aiTownHall(svc.state(), n) : Math.max(0, svc.governments().playerTownHall(n));
        say(ctx, "colonynations.command.government.policies", st.policies.size(), Policies.slots(n, level),
            st.policies.isEmpty() ? "-" : String.join(", ", st.policies));
        say(ctx, "colonynations.command.government.succession", Successions.ruleId(svc.content(), n), st.heir == null ? "-" : st.heir,
            st.lastSuccession == null ? "-" : st.lastSuccession);
        if (!n.isAi())
        {
            final String levels = Council.MINISTRIES.stream().map(m -> m + "=" + Delegation.level(st, m)).collect(Collectors.joining(", "));
            final String advice = st.advice.isEmpty() ? "-" : st.advice.stream().map(a -> a.day + " " + a.ministry + " " + a.kind + " " + a.policy)
                .collect(Collectors.joining("; "));
            say(ctx, "colonynations.command.government.delegation", levels, MathUtil.round2(st.reserve), advice);
        }
        if (NationsConfig.governmentDay().ministries())
        {
            final String es = Council.MINISTRIES.stream().map(m -> m + "=" + MathUtil.round2(Ministries.e(st, m))).collect(Collectors.joining(", "));
            say(ctx, "colonynations.command.government.council", es, st.focus == null ? "-" : st.focus, st.focusReason == null ? "-" : st.focusReason,
                MathUtil.round2(st.focusNeed), st.focusDay);
        }
        // Government Phase 6: unrest, a reform or rising under way, cooldown and disorder.
        say(ctx, "colonynations.command.government.reform", st.reformStage == null ? "-" : st.reformStage, st.reformTo == null ? "-" : st.reformTo,
            st.reformEnds, st.lowDays, st.reformCooldown, st.disorderUntil);
        // Government Phase 6 part 2: a pending event, the last one, lasting effects.
        final String mods = st.mods.stream().map(m -> m.key + " " + MathUtil.round2(m.amount) + " to day " + m.until)
            .collect(Collectors.joining(", "));
        say(ctx, "colonynations.command.government.events", st.event == null ? "-" : st.event, st.eventUntil, st.lastEventDay,
            mods.isEmpty() ? "-" : mods);
        // Government Phase 7: captives held, the ratio, its own people held elsewhere, ransom owed to a player.
        say(ctx, "colonynations.command.government.captives_status", com.aexm.colonynations.war.Captives.held(svc.state(), n.id),
            MathUtil.round2(st.captiveRatio), com.aexm.colonynations.war.Captives.heldFrom(svc.state(), n.id), MathUtil.round2(st.ransomDue));
        // Government Phase 7 part 2: the Sultanate's corps, jizya and levy.
        if (st.janissaries >= 0)
        {
            say(ctx, "colonynations.command.government.sultanate_status", st.janissaries, MathUtil.round2(st.janissaryLoyalty),
                MathUtil.round2(st.janissaryArrears), MathUtil.round2(st.jizyaToday), st.lastLevy, st.lastLevyDay, st.janissaryRevolts);
        }
        return 1;
    }

    /** {@code /colonynations government <nation> event <id>}: the event happens now (design section 22). */
    private static int govEvent(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        if (!NationsConfig.government())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.off"));
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "nation");
        final String event = StringArgumentType.getString(ctx, "event");
        final com.aexm.colonynations.data.GovEventDef def = svc.content().govEvents.get(event);
        if (def == null || !def.available)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.event_unknown", event));
            return 0;
        }
        final Nation n = svc.state().nation(id);
        final com.aexm.colonynations.government.GovEvents.Fired f = n == null || n.ended() ? null : svc.governments().forceEvent(n, event);
        if (f == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.event_none", id));
            return 0;
        }
        say(ctx, "colonynations.command.government.event", n.id, f.choice() == null
            ? Component.translatable("colonynations.gov.events.pending", Component.translatable("colonynations.gov_event." + event + ".title"),
                String.valueOf(n.gov.eventUntil))
            : Component.translatable("colonynations.news.gov_event", n.name, Component.translatable("colonynations.gov_event." + event + ".title"),
                Component.translatable("colonynations.gov_event." + event + ".choice." + f.choice())));
        return 1;
    }

    /** {@code /colonynations government <nation> captives <from> <count>}: the faction holds captives of {@code from} (design 23). */
    private static int govCaptives(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        if (!NationsConfig.government() || !NationsConfig.captives())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.captives_off"));
            return 0;
        }
        final Nation n = svc.state().nation(StringArgumentType.getString(ctx, "nation"));
        final Nation from = svc.state().nation(StringArgumentType.getString(ctx, "from"));
        final int count = IntegerArgumentType.getInteger(ctx, "count");
        if (n == null || from == null || n.ended() || from.ended() || n == from)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.captives_bad"));
            return 0;
        }
        com.aexm.colonynations.war.Captives.add(svc.state(), n.id, from.id, null, count, svc.state().day);
        svc.markDirty();
        say(ctx, "colonynations.command.government.captives", n.id, String.valueOf(com.aexm.colonynations.war.Captives.held(svc.state(), n.id)),
            from.id);
        return 1;
    }

    /** {@code /colonynations government <nation> revolt}: the AI faction's rising wins now (design section 21.3). */
    private static int revolt(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        if (!NationsConfig.government())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.off"));
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "nation");
        final Nation n = svc.state().nation(id);
        final List<com.aexm.colonynations.government.Reforms.Change> changes = n == null || n.ended() ? List.of() : svc.governments().forceRevolution(n);
        if (changes.isEmpty())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.government.no_revolution", id));
            return 0;
        }
        for (final com.aexm.colonynations.government.Reforms.Change c : changes)
        {
            say(ctx, "colonynations.command.government.revolution", n.id, Component.translatable("colonynations.news.reform." + c.kind().id(),
                n.name, Component.translatable("colonynations.government." + c.from()),
                c.to() == null ? "-" : Component.translatable("colonynations.government." + c.to())));
        }
        return 1;
    }

    /** {@code /colonynations leader <nation>}: a new ruler for that AI nation now. */
    private static int leader(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "nation");
        final Nation ai = svc.state().nation(id);
        if (ai == null || !ai.isAi())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final var change = svc.ai().forceSuccession(ai);
        say(ctx, "colonynations.command.leader", ai.id, change.oldLeader() == null ? "-" : change.oldLeader(),
            ai.leaderName == null ? "-" : ai.leaderName, change.ended().size());
        return 1;
    }

    /** {@code /colonynations perf [reset]}: what Colony Nations' tick and new day cost since start or the last reset. */
    private static int perf(final CommandContext<CommandSourceStack> ctx, final boolean reset)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final var st = svc.stats();
        say(ctx, "colonynations.command.perf", st.ticks(), MathUtil.round2(st.meanMicros()), MathUtil.round2(st.worstMillis()), st.slowTicks(),
            st.days(), MathUtil.round2(st.meanDayMillis()), MathUtil.round2(st.worstDayMillis()), MathUtil.round2(st.lastDayMillis()));
        if (reset)
        {
            st.reset();
            say(ctx, "colonynations.command.perf_reset");
        }
        return 1;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> projectArg()
    {
        return Commands.argument("project", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
            NationsService.current().map(x -> x.state().projects.stream().map(p -> p.id).toList()).orElse(List.of()), b));
    }

    /** {@code /colonynations projects}: every joint project with its stage, funding and condition. */
    private static int projects(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        for (final Component line : svc.projects().adminList())
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int projectDo(final CommandContext<CommandSourceStack> ctx, final String what)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "project");
        final Component line = what.equals("fund") ? svc.projects().adminFund(id) : svc.projects().adminFinish(id);
        ctx.getSource().sendSuccess(() -> line, false);
        return 1;
    }

    private static Settlement settlementArg(final CommandContext<CommandSourceStack> ctx, final NationsService svc)
    {
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Settlement s = svc.state().settlement(id);
        if (s == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
        }
        return s;
    }

    /** {@code /colonynations trade}: every caravan on the road and every contract. */
    private static int tradeCaravans(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        for (final Component line : svc.trade().adminCaravans())
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** {@code /colonynations trade market <settlement>}: stock, what it sells and buys, its purse and Neutral prices. */
    private static int tradeMarket(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Settlement s = svc == null ? null : settlementArg(ctx, svc);
        if (s == null)
        {
            return 0;
        }
        for (final Component line : svc.trade().adminMarket(s))
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        svc.markDirty();
        return 1;
    }

    private static int tradeStock(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Settlement s = svc == null ? null : settlementArg(ctx, svc);
        final Resource r = Resource.byId(StringArgumentType.getString(ctx, "resource"));
        if (s == null || r == null)
        {
            return 0;
        }
        s.setStock(r, IntegerArgumentType.getInteger(ctx, "amount"));
        com.aexm.colonynations.trade.Market.refresh(s, r);
        svc.markDirty();
        say(ctx, "colonynations.command.trade.stock_set", s.name, r.id(), IntegerArgumentType.getInteger(ctx, "amount"));
        return 1;
    }

    private static int tradePurse(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Settlement s = svc == null ? null : settlementArg(ctx, svc);
        if (s == null)
        {
            return 0;
        }
        // Emerald Economy: the change is a logged admin transfer, so the money supply stays explained
        final long day = svc.state().day;
        final double now = com.aexm.colonynations.trade.Market.purse(s, day);
        final double want = IntegerArgumentType.getInteger(ctx, "amount");
        final com.aexm.colonynations.economy.treasury.Account acc = com.aexm.colonynations.economy.treasury.Account.town(s.id);
        if (want > now)
        {
            com.aexm.colonynations.economy.treasury.MoneyLedger.credit(svc.state(), acc, want - now,
                com.aexm.colonynations.economy.treasury.Category.ADMIN, day, "command");
        }
        else if (want < now)
        {
            com.aexm.colonynations.economy.treasury.MoneyLedger.debit(svc.state(), acc, now - want,
                com.aexm.colonynations.economy.treasury.Category.ADMIN, day, "command");
        }
        svc.markDirty();
        say(ctx, "colonynations.command.trade.purse_set", s.name, IntegerArgumentType.getInteger(ctx, "amount"));
        return 1;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> nationArg()
    {
        return Commands.argument("nation", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
            NationsService.current().map(x -> x.state().nations.values().stream().filter(Nation::isAi).map(n -> n.id).toList()).orElse(List.of()), b));
    }

    /** {@code /colonynations diplomacy}: what your colony's nation knows, its standings, treaties and envoys. */
    private static int diplomacy(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        final Nation self = svc == null || player == null ? null : myNation(ctx, svc, player);
        if (self == null)
        {
            return 0;
        }
        for (final Component line : svc.diplomacy().adminReport(player, self))
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int diplomacyDo(final CommandContext<CommandSourceStack> ctx, final String what)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        final Nation self = svc == null || player == null ? null : myNation(ctx, svc, player);
        if (self == null)
        {
            return 0;
        }
        final Component out;
        if (what.equals("break"))
        {
            out = svc.diplomacy().adminBreak(self, StringArgumentType.getString(ctx, "treatyId"));
        }
        else
        {
            final String id = StringArgumentType.getString(ctx, "nation");
            final Nation ai = svc.state().nation(id);
            if (ai == null || !ai.isAi())
            {
                ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
                return 0;
            }
            out = switch (what)
            {
                case "meet" -> svc.diplomacy().adminMeet(player, self, ai);
                case "opinion" -> svc.diplomacy().adminSet(player, self, ai, (double) IntegerArgumentType.getInteger(ctx, "value"), null);
                case "trust" -> svc.diplomacy().adminSet(player, self, ai, null, (double) IntegerArgumentType.getInteger(ctx, "value"));
                default -> svc.diplomacy().adminPropose(player, self, ai, StringArgumentType.getString(ctx, "treaty"));
            };
        }
        ctx.getSource().sendSuccess(() -> out, false);
        return 1;
    }

    /** The nation of the player's colony, or null (with a message) when they have none. */
    private static Nation myNation(final CommandContext<CommandSourceStack> ctx, final NationsService svc, final ServerPlayer player)
    {
        final List<Nation> mine = Diplomacy.nationsOf(svc.state(), player.getStringUUID());
        if (mine.isEmpty())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.diplomacy.no_nation"));
            return null;
        }
        return mine.get(0);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(final String name)
    {
        return Commands.literal(name).requires(s -> s.hasPermission(2));
    }

    private static int talk(final CommandContext<CommandSourceStack> ctx, final String option)
    {
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.only_player"));
            return 0;
        }
        return NationsService.current().map(svc -> svc.talk().handle(player, IntegerArgumentType.getInteger(ctx, "token"),
            StringArgumentType.getString(ctx, "action"), option)).orElse(0);
    }

    private static int reputation(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Settlement s = svc.state().settlement(id);
        if (s == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final Reputation r = Reputations.find(svc.state(), s.id, player.getStringUUID());
        if (r == null)
        {
            say(ctx, "colonynations.command.reputation_none", s.name, player.getGameProfile().getName());
            return 1;
        }
        final long day = svc.state().day;
        say(ctx, "colonynations.command.reputation", s.name, player.getGameProfile().getName(),
            MathUtil.round2(Reputations.opinion(svc.state(), r, day)), MathUtil.round2(r.trust),
            Component.translatable(Reputations.standing(svc.state(), r, day).translationKey()), r.questsDone, r.questsFailed);
        return 1;
    }

    private static int setReputation(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Settlement s = svc.state().settlement(id);
        if (s == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final long day = svc.state().day;
        final Reputation r = Reputations.get(svc.state(), s, player.getStringUUID(), player.getGameProfile().getName(), day);
        Reputations.setOpinion(svc.state(), r, IntegerArgumentType.getInteger(ctx, "opinion"), day);
        svc.markDirty();
        return reputation(ctx);
    }

    private static List<String> ids(final boolean settlements)
    {
        return NationsService.current().map(s -> List.copyOf(settlements ? s.state().settlements.keySet() : s.state().nations.keySet())).orElse(List.of());
    }

    private static NationsService service(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.disabled"));
            return null;
        }
        return NationsService.of(ctx.getSource().getServer());
    }

    private static void say(final CommandContext<CommandSourceStack> ctx, final String key, final Object... args)
    {
        final Object[] text = new Object[args.length];
        for (int i = 0; i < args.length; i++)
        {
            text[i] = args[i] instanceof Component ? args[i] : String.valueOf(args[i]);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(key, text), false);
    }

    private static Component tier(final Settlement s)
    {
        return Component.translatable("colonynations.tier." + s.tier.id());
    }

    private static Component stateName(final Settlement s)
    {
        return Component.translatable("colonynations.state." + s.state.name().toLowerCase(Locale.ROOT));
    }

    private static int status(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState st = svc.state();
        final Map<SettlementState, Long> byState = st.settlements.values().stream().collect(Collectors.groupingBy(s -> s.state, Collectors.counting()));
        final long blocked = st.settlements.values().stream().filter(s -> s.blockedReason != null).count();
        say(ctx, "colonynations.command.status", st.day, st.nations.size(), st.settlements.size(), byState.getOrDefault(SettlementState.ABSTRACT, 0L),
            byState.getOrDefault(SettlementState.REAL, 0L), byState.getOrDefault(SettlementState.RUIN, 0L), blocked,
            st.plannedRegions.size() + st.rejectedRegions.size(), svc.materializer().describe());
        say(ctx, "colonynations.command.status.construction", svc.construction().describe());
        final Provisioner.Result p = Provisioner.totals();
        say(ctx, "colonynations.command.status.provision", p.kits(), p.toolRequests(), p.plantRequests(), p.fieldsRegistered(), p.fieldsSeeded(),
            p.saplings(), svc.fieldPlots().describe(), p.cures());
        return 1;
    }

    private static int dissolve(final CommandContext<CommandSourceStack> ctx, final String modeName)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Settlement s = svc.state().settlement(id);
        if (s == null || s.playerOwned)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final NationsConfig.Removal mode;
        if (modeName == null)
        {
            mode = NationsConfig.ON_REMOVAL.get();
        }
        else
        {
            try
            {
                mode = NationsConfig.Removal.valueOf(modeName.toUpperCase(Locale.ROOT));
            }
            catch (final IllegalArgumentException e)
            {
                ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", modeName));
                return 0;
            }
        }
        final String outcome = Removal.dissolve(svc, s, mode);
        say(ctx, "colonynations.command.dissolved", s.name, Component.translatable("colonynations.removal." + outcome));
        return 1;
    }

    private static int listNations(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState st = svc.state();
        say(ctx, "colonynations.command.list.header", st.nations.size(), st.settlements.size(), st.day);
        for (final Nation n : st.nations.values())
        {
            say(ctx, "colonynations.command.list.nation", n.name, n.id,
                n.culture == null ? Component.literal("player") : Component.translatable("colonynations.culture." + n.culture),
                n.government == null ? Component.literal("-") : Component.translatable("colonynations.government." + n.government),
                n.settlements.size());
        }
        return st.nations.size();
    }

    private static List<Settlement> byDistance(final WorldState st, final Vec3 from, final String dim)
    {
        return st.settlements.values().stream().filter(s -> dim.equals(s.dimension))
            .sorted(Comparator.comparingDouble(s -> dist(s, from))).toList();
    }

    private static double dist(final Settlement s, final Vec3 from)
    {
        return Math.hypot(s.x - from.x, s.z - from.z);
    }

    private static int listSettlements(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final Vec3 at = ctx.getSource().getPosition();
        final List<Settlement> list = byDistance(svc.state(), at, ctx.getSource().getLevel().dimension().location().toString());
        if (list.isEmpty())
        {
            say(ctx, "colonynations.command.none");
            return 0;
        }
        for (final Settlement s : list.subList(0, Math.min(15, list.size())))
        {
            say(ctx, "colonynations.command.list.settlement", s.name, s.id, tier(s), stateName(s), Math.round(dist(s, at)),
                s.x + " " + s.y + " " + s.z);
        }
        return list.size();
    }

    private static int nearest(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final Vec3 at = ctx.getSource().getPosition();
        final List<Settlement> list = byDistance(svc.state(), at, ctx.getSource().getLevel().dimension().location().toString());
        if (list.isEmpty())
        {
            say(ctx, "colonynations.command.none");
            return 0;
        }
        final Settlement s = list.get(0);
        say(ctx, "colonynations.command.nearest", s.name + " (" + s.id + ")", Math.round(dist(s, at)), stateName(s), s.x + " " + s.y + " " + s.z);
        if (s.blockedReason != null)
        {
            say(ctx, "colonynations.command.blocked", s.blockedReason);
        }
        return 1;
    }

    private static int inspect(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Settlement s = svc.state().settlement(id);
        if (s == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final Nation n = svc.state().nation(s.nation);
        say(ctx, "colonynations.command.inspect.settlement", s.name, n == null ? "-" : n.name, s.x + " " + s.y + " " + s.z, tier(s), s.population,
            Math.round(s.morale), s.buildings.size(), stateName(s));
        for (final BuildingRecord b : s.buildings)
        {
            say(ctx, "colonynations.command.inspect.building", b.type + (b.placed ? "" : " *"), b.level);
        }
        final String stock = s.stock.entrySet().stream().map(e -> e.getKey() + " " + MathUtil.round2(e.getValue())).collect(Collectors.joining(", "));
        say(ctx, "colonynations.command.inspect.stock", stock);
        final int strength = Strength.of(s);
        say(ctx, "colonynations.command.inspect.strength", strength, Component.translatable(Strength.rank(strength).translationKey()),
            MathUtil.round2(Strength.averageLevel(s)), Strength.skillTarget(s));
        final long day = svc.state().day;
        for (final Reputation r : svc.state().reputations.values())
        {
            if (s.id.equals(r.settlement))
            {
                say(ctx, "colonynations.command.inspect.reputation", r.playerName == null ? r.player : r.playerName,
                    Component.translatable(Reputations.standing(svc.state(), r, day).translationKey()),
                    MathUtil.round2(Reputations.opinion(svc.state(), r, day)), MathUtil.round2(r.trust));
            }
        }
        if (s.blockedReason != null)
        {
            say(ctx, "colonynations.command.blocked", s.blockedReason);
        }
        return 1;
    }

    private static int found(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Settlement s = svc.state().settlement(id);
        if (s == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final String result = svc.materializer().forceStart(svc, s, svc.ticks());
        say(ctx, "colonynations.command.found", s.name, result);
        return "started".equals(result) ? 1 : 0;
    }

    private static int plan(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final int before = svc.state().settlements.size();
        svc.watcher().planAroundPlayers(svc);
        say(ctx, "colonynations.command.planned", svc.state().settlements.size() - before);
        return 1;
    }

    private static int advance(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final int days = IntegerArgumentType.getInteger(ctx, "days");
        final long t0 = System.nanoTime();
        svc.advanceDays(days);
        final int n = svc.runAllPending();
        say(ctx, "colonynations.command.advanced", days, (System.nanoTime() - t0) / 1_000_000, n);
        return 1;
    }

    private static int relation(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String a = StringArgumentType.getString(ctx, "a");
        final String b = StringArgumentType.getString(ctx, "b");
        final Relation r = svc.state().relation(a, b);
        if (r == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", a + "/" + b));
            return 0;
        }
        final long day = svc.state().day;
        say(ctx, "colonynations.command.relation", a, b, MathUtil.round2(Relations.opinion(r, day)), MathUtil.round2(r.trust),
            Component.translatable(Relations.standing(r, day).translationKey()));
        return 1;
    }
}
