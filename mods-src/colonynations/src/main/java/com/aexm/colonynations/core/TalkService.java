package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.EncounterDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.event.Encounters;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.PendingRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.quest.Quest;
import com.aexm.colonynations.quest.Quests;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.Strength;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Talking to an AI town (Scott, 2026-12-05). Right-click any townsperson of an AI settlement (not sneaking) to get a
 * chat menu: who they are, the town's strength, your standing, a line from the townsperson that matches the culture
 * and standing, and clickable options:
 * <ul>
 *   <li>[Talk]: a culture conversation ({@link Encounters}), once per day; Unfriendly or better.</li>
 *   <li>[Ask for work]: a supply quest (Cold or better); [Ask what they demand]: tribute (Unfriendly, Hostile).</li>
 *   <li>[Hand over ...]: deliver the current quest's items from your inventory.</li>
 * </ul>
 * Clicks run {@code /colonynations talk <token> <action> [option]}; the token belongs to this player's open
 * conversation, expires after 5 minutes, and the player must stay within 24 blocks of where it started.
 * Hurting a townsperson (at most once per 5 seconds per town) or killing one lowers the standing.
 */
public final class TalkService
{
    private static final long SESSION_TICKS = 6000;
    private static final double MAX_DISTANCE = 24;
    private static final long CLICK_COOLDOWN = 10;
    private static final long HURT_COOLDOWN = 100;

    private final NationsService service;
    private final SplittableRandom rng = new SplittableRandom(System.nanoTime());
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private final Map<String, Long> lastHurt = new HashMap<>();

    TalkService(final NationsService service)
    {
        this.service = service;
    }

    /**
     * Open conversations by player UUID. Saved with the world (single-player audit SP-4,
     * {@link com.aexm.colonynations.persist.PendingRecord}): a conversation's buttons still work after a reload until it
     * expires in game time.
     */
    private Map<String, PendingRecord.Talk> sessions()
    {
        return service.state().pending.talks;
    }

    private static boolean enabled()
    {
        return NationsConfig.loaded() && NationsConfig.ENABLED.get() && NationsConfig.PLAYER_RELATIONS.get();
    }

    // ---------------------------------------------------------------------------------------------------------
    // Events
    // ---------------------------------------------------------------------------------------------------------

    public static void onInteract(final PlayerInteractEvent.EntityInteract event)
    {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND || !enabled())
        {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isShiftKeyDown()
            || !(event.getTarget() instanceof AbstractEntityCitizen citizen))
        {
            return;
        }
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return;
        }
        final Settlement s = svc.talk().settlementOf(citizen);
        if (s == null)
        {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        svc.talk().open(player, s, citizen);
    }

    public static void onDamage(final LivingDamageEvent.Post event)
    {
        if (event.getEntity().level().isClientSide() || !enabled() || event.getNewDamage() <= 0)
        {
            return;
        }
        if (event.getEntity() instanceof AbstractEntityCitizen citizen && event.getSource().getEntity() instanceof ServerPlayer player)
        {
            NationsService.current().ifPresent(svc -> svc.talk().offense(player, citizen, false));
        }
    }

    public static void onDeath(final LivingDeathEvent event)
    {
        if (event.getEntity().level().isClientSide() || !enabled())
        {
            return;
        }
        if (event.getEntity() instanceof AbstractEntityCitizen citizen && event.getSource().getEntity() instanceof ServerPlayer player)
        {
            NationsService.current().ifPresent(svc -> svc.talk().offense(player, citizen, true));
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Lookups
    // ---------------------------------------------------------------------------------------------------------

    /** The AI settlement a citizen belongs to, or null (player colonies and unknown colonies). */
    Settlement settlementOf(final Entity citizenEntity)
    {
        if (!(citizenEntity instanceof AbstractEntityCitizen citizen))
        {
            return null;
        }
        final int colonyId = citizen.getCitizenColonyHandler().getColonyId();
        if (colonyId <= 0)
        {
            return null;
        }
        final String dim = citizen.level().dimension().location().toString();
        for (final Settlement s : service.state().settlements.values())
        {
            if (s.colonyId == colonyId && dim.equals(s.dimension) && !s.playerOwned && s.state == SettlementState.REAL)
            {
                return s;
            }
        }
        return null;
    }

    private long gameTime()
    {
        return service.server().overworld().getGameTime();
    }

    private String cultureId(final Settlement s)
    {
        final Nation n = service.state().nation(s.nation);
        if (n != null && n.culture != null && service.content().cultures.containsKey(n.culture))
        {
            return n.culture;
        }
        return service.content().cultures.keySet().stream().findFirst().orElse("valeborn");
    }

    private static String currency()
    {
        return BuiltInRegistries.ITEM.getKey(TradeService.currency()).toString();
    }

    private static Item item(final String id)
    {
        final ResourceLocation rl = ResourceLocation.tryParse(id == null ? "" : id);
        return rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
    }

    private static int maxStack(final String id)
    {
        final Item it = item(id);
        return it == Items.AIR ? 64 : new ItemStack(it).getMaxStackSize();
    }

    private static Component itemName(final String id)
    {
        final Item it = item(id);
        return it == Items.AIR ? Component.literal(String.valueOf(id)) : new ItemStack(it).getHoverName();
    }

    // ---------------------------------------------------------------------------------------------------------
    // Conversation
    // ---------------------------------------------------------------------------------------------------------

    private void open(final ServerPlayer player, final Settlement s, final AbstractEntityCitizen citizen)
    {
        final long now = gameTime();
        final Long last = lastClick.put(player.getUUID(), now);
        if (last != null && now - last < CLICK_COOLDOWN && sessions().containsKey(player.getStringUUID()))
        {
            return;
        }
        final WorldState state = service.state();
        final long day = state.day;
        final Reputation r = Reputations.get(state, s, player.getStringUUID(), player.getGameProfile().getName(), day);
        expireQuest(player, s, r, day);
        final BlockPos at = citizen.blockPosition();
        final PendingRecord.Talk session = new PendingRecord.Talk(rng.nextInt(1, Integer.MAX_VALUE), s.id, at.getX(), at.getY(), at.getZ(), now + SESSION_TICKS);
        sessions().put(player.getStringUUID(), session);
        service.markDirty();

        final String culture = cultureId(s);
        final Nation nation = state.nation(s.nation);
        final Standing standing = Reputations.standing(state, r, day);
        final int strength = Strength.of(s);

        player.sendSystemMessage(Component.translatable("colonynations.talk.title", s.name).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        player.sendSystemMessage(Component.translatable("colonynations.talk.about",
            Component.translatable("colonynations.culture." + culture),
            Component.translatable("colonynations.tier." + s.tier.id()),
            nation == null ? "-" : nation.name,
            Component.translatable(Strength.rank(strength).translationKey()),
            String.valueOf(strength), String.valueOf(s.population),
            String.format(Locale.ROOT, "%.1f", Strength.averageLevel(s))).withStyle(ChatFormatting.GRAY));
        player.sendSystemMessage(standingLine(state, r, standing, day));

        final ICitizenData data = citizen.getCitizenData();
        final Component speaker = data != null ? Component.literal(data.getName()) : Component.translatable("colonynations.talk.townsfolk");
        final int line = 1 + rng.nextInt(20);
        player.sendSystemMessage(Component.translatable("colonynations.talk.says", speaker,
            Component.translatable("colonynations.dialogue." + culture + "." + standing.id() + "." + line, s.name)));
        if (standing == Standing.HOSTILE)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.hostile", s.name).withStyle(ChatFormatting.RED));
        }
        if (r.quest != null)
        {
            player.sendSystemMessage(activeQuest(s, r.quest, day));
        }
        player.sendSystemMessage(menu(session, r, standing, canNegotiate(player, standing)));
    }

    private Component standingLine(final WorldState state, final Reputation r, final Standing standing, final long day)
    {
        return Component.translatable("colonynations.talk.standing",
            Component.translatable(standing.translationKey()).withStyle(color(standing)),
            String.valueOf(Math.round(Reputations.opinion(state, r, day))), String.valueOf(Math.round(r.trust)));
    }

    private static ChatFormatting color(final Standing s)
    {
        return switch (s)
        {
            case HOSTILE -> ChatFormatting.DARK_RED;
            case UNFRIENDLY -> ChatFormatting.RED;
            case COLD -> ChatFormatting.GOLD;
            case NEUTRAL -> ChatFormatting.WHITE;
            case CORDIAL -> ChatFormatting.AQUA;
            case FRIENDLY -> ChatFormatting.GREEN;
            case ALLIED -> ChatFormatting.DARK_GREEN;
        };
    }

    private static Component activeQuest(final Settlement s, final Quest q, final long day)
    {
        return Component.translatable("colonynations.quest.active", itemName(q.item), String.valueOf(q.amount), s.name,
            String.valueOf(Math.max(0, q.dueDay - day))).withStyle(ChatFormatting.YELLOW);
    }

    private static MutableComponent button(final PendingRecord.Talk session, final String action, final String arg, final Component label,
                                           final String hoverKey, final ChatFormatting colour)
    {
        final String command = "/colonynations talk " + session.token + " " + action + (arg == null ? "" : " " + arg);
        return label.copy().withStyle(style -> style.withColor(colour)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable(hoverKey))));
    }

    /** True when this player leads a nation (has a colony) and may speak for it here (Phase 3 in-person diplomacy). */
    private boolean canNegotiate(final ServerPlayer player, final Standing standing)
    {
        return DiplomacyService.enabled() && standing.atLeast(Standing.UNFRIENDLY)
            && !Diplomacy.nationsOf(service.state(), player.getStringUUID()).isEmpty();
    }

    private static Component menu(final PendingRecord.Talk session, final Reputation r, final Standing standing, final boolean diplomacy)
    {
        return menu(session, r, standing, diplomacy, TradeService.enabled() && standing.atLeast(Standing.UNFRIENDLY));
    }

    private static Component menu(final PendingRecord.Talk session, final Reputation r, final Standing standing, final boolean diplomacy, final boolean trade)
    {
        final List<Component> parts = new ArrayList<>();
        if (standing.atLeast(Standing.UNFRIENDLY))
        {
            parts.add(button(session, "talk", null, Component.translatable("colonynations.talk.option.talk"), "colonynations.talk.hover.talk",
                ChatFormatting.AQUA));
        }
        if (r.quest != null)
        {
            parts.add(button(session, "deliver", null,
                Component.translatable("colonynations.talk.option.deliver", itemName(r.quest.item), String.valueOf(r.quest.amount)),
                "colonynations.talk.hover.deliver", ChatFormatting.GREEN));
        }
        else if (standing.level() >= -1)
        {
            parts.add(button(session, "work", null, Component.translatable("colonynations.talk.option.work"), "colonynations.talk.hover.work",
                ChatFormatting.YELLOW));
        }
        else
        {
            parts.add(button(session, "work", null, Component.translatable("colonynations.talk.option.demand"), "colonynations.talk.hover.demand",
                ChatFormatting.YELLOW));
        }
        if (diplomacy)
        {
            parts.add(button(session, "diplomacy", null, Component.translatable("colonynations.talk.option.diplomacy"),
                "colonynations.talk.hover.diplomacy", ChatFormatting.LIGHT_PURPLE));
        }
        if (trade)
        {
            parts.add(button(session, "trade", null, Component.translatable("colonynations.talk.option.trade"), "colonynations.talk.hover.trade",
                ChatFormatting.GOLD));
        }
        parts.add(button(session, "leave", null, Component.translatable("colonynations.talk.option.leave"), "colonynations.talk.option.leave",
            ChatFormatting.GRAY));
        final MutableComponent row = Component.empty();
        for (int i = 0; i < parts.size(); i++)
        {
            if (i > 0)
            {
                row.append("  ");
            }
            row.append(parts.get(i));
        }
        return row;
    }

    /** Handles a click. Returns 1 if the action ran. */
    public int handle(final ServerPlayer player, final int token, final String action, final String arg)
    {
        if (!enabled())
        {
            return 0;
        }
        final PendingRecord.Talk session = sessions().get(player.getStringUUID());
        final WorldState state = service.state();
        final Settlement s = session == null ? null : state.settlement(session.settlement);
        if (session == null || session.token != token || gameTime() > session.expires || s == null || s.state != SettlementState.REAL)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.expired").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        if (player.distanceToSqr(session.x + 0.5, session.y, session.z + 0.5) > MAX_DISTANCE * MAX_DISTANCE)
        {
            sessions().remove(player.getStringUUID());
            player.sendSystemMessage(Component.translatable("colonynations.talk.too_far").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        final long day = state.day;
        final Reputation r = Reputations.get(state, s, player.getStringUUID(), player.getGameProfile().getName(), day);
        expireQuest(player, s, r, day);
        final Standing before = Reputations.standing(state, r, day);
        switch (action)
        {
            case "talk" -> talk(player, session, s, r, before, day);
            case "answer" -> answer(player, session, s, r, arg, day);
            case "work" -> work(player, session, s, r, before, day);
            case "accept" -> accept(player, session, r);
            case "decline" -> {
                session.offer = null;
                r.lastQuestDay = day;
                player.sendSystemMessage(Component.translatable("colonynations.talk.leave").withStyle(ChatFormatting.GRAY));
            }
            case "deliver" -> deliver(player, s, r, day);
            case "diplomacy" -> diplomacyMenu(player, session, s, before);
            case "dact" -> diplomacyAct(player, session, s, before, arg);
            case "trade" -> tradeMenu(player, session, s, before);
            case "tbuy", "tsell" -> tradeAct(player, session, s, before, action.equals("tbuy"), arg);
            case "leave" -> {
                sessions().remove(player.getStringUUID());
                player.sendSystemMessage(Component.translatable("colonynations.talk.bye." + cultureId(s)).withStyle(ChatFormatting.GRAY));
            }
            default -> {
                return 0;
            }
        }
        service.markDirty();
        announceChange(player, s, r, before, day);
        return 1;
    }

    private void announceChange(final ServerPlayer player, final Settlement s, final Reputation r, final Standing before, final long day)
    {
        final Standing after = Reputations.standing(service.state(), r, day);
        if (after != before)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.standing_changed", s.name,
                Component.translatable(after.translationKey()).withStyle(color(after))).withStyle(ChatFormatting.BOLD));
        }
    }

    private void talk(final ServerPlayer player, final PendingRecord.Talk session, final Settlement s, final Reputation r, final Standing standing,
                      final long day)
    {
        if (!standing.atLeast(Standing.UNFRIENDLY))
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.hostile", s.name).withStyle(ChatFormatting.RED));
            return;
        }
        final EncounterDef e = Encounters.canTalk(r, day) ? Encounters.pick(service.content(), r, standing, rng) : null;
        if (e == null)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.busy").withStyle(ChatFormatting.GRAY));
            return;
        }
        session.encounter = e.id;
        player.sendSystemMessage(Component.translatable("colonynations.encounter." + e.id + "." + cultureId(s) + ".text", s.name)
            .withStyle(ChatFormatting.ITALIC));
        for (final EncounterDef.Option o : e.options)
        {
            player.sendSystemMessage(Component.literal("  ").append(button(session, "answer", o.id,
                Component.literal("> ").append(Component.translatable("colonynations.encounter." + e.id + ".option." + o.id)),
                "colonynations.talk.hover.answer", ChatFormatting.AQUA)));
        }
    }

    private void answer(final ServerPlayer player, final PendingRecord.Talk session, final Settlement s, final Reputation r, final String arg, final long day)
    {
        final Content content = service.content();
        final EncounterDef e = session.encounter == null ? null : content.encounters.get(session.encounter);
        final EncounterDef.Option option = e == null || arg == null ? null
            : e.options.stream().filter(o -> arg.equals(o.id)).findFirst().orElse(null);
        if (option == null || !Encounters.canTalk(r, day))
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.expired").withStyle(ChatFormatting.GRAY));
            return;
        }
        session.encounter = null;
        final String culture = cultureId(s);
        final CultureDef def = content.cultures.get(culture);
        final Encounters.Outcome outcome = Encounters.answer(r, def, e, option, day);
        final String reaction = outcome.reaction().name().toLowerCase(Locale.ROOT);
        final ChatFormatting colour = switch (outcome.reaction())
        {
            case GOOD -> ChatFormatting.GREEN;
            case NEUTRAL -> ChatFormatting.GRAY;
            case BAD -> ChatFormatting.RED;
        };
        final String delta = outcome.delta() > 0 ? "+" + outcome.delta() : String.valueOf(outcome.delta());
        player.sendSystemMessage(Component.translatable("colonynations.talk.reaction",
            Component.translatable("colonynations.reaction." + culture + "." + reaction + "." + (1 + rng.nextInt(3))), delta).withStyle(colour));
        final String virtue = Encounters.lesson(def, option, outcome.reaction());
        if (virtue != null)
        {
            player.sendSystemMessage(Component.translatable(
                outcome.reaction() == Encounters.Reaction.GOOD ? "colonynations.talk.lesson.likes" : "colonynations.talk.lesson.dislikes",
                Component.translatable("colonynations.culture." + culture + ".people"),
                Component.translatable("colonynations.virtue." + virtue)).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
    }

    private void work(final ServerPlayer player, final PendingRecord.Talk session, final Settlement s, final Reputation r, final Standing standing,
                      final long day)
    {
        if (r.quest != null)
        {
            player.sendSystemMessage(activeQuest(s, r.quest, day));
            return;
        }
        final Quest q = Quests.canOffer(r, day)
            ? Quests.offer(service.content(), s, standing, day, rng, currency(), TalkService::maxStack) : null;
        if (q == null)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.no_work").withStyle(ChatFormatting.GRAY));
            return;
        }
        session.offer = q;
        final String days = String.valueOf(q.dueDay - day);
        if (q.kind == Quest.Kind.TRIBUTE)
        {
            player.sendSystemMessage(Component.translatable("colonynations.quest.tribute", s.name, itemName(q.item), String.valueOf(q.amount), days)
                .withStyle(ChatFormatting.YELLOW));
        }
        else
        {
            player.sendSystemMessage(Component.translatable("colonynations.quest.supply", s.name, itemName(q.item), String.valueOf(q.amount), days,
                itemName(currency()), String.valueOf(q.reward)).withStyle(ChatFormatting.YELLOW));
        }
        player.sendSystemMessage(Component.empty()
            .append(button(session, "accept", null, Component.translatable("colonynations.talk.option.accept"), "colonynations.talk.option.accept",
                ChatFormatting.GREEN))
            .append("  ")
            .append(button(session, "decline", null, Component.translatable("colonynations.talk.option.decline"), "colonynations.talk.option.decline",
                ChatFormatting.GRAY)));
    }

    private static MutableComponent button(final PendingRecord.Talk session, final String action, final String arg, final Component label,
                                           final Component hover, final ChatFormatting colour)
    {
        final String command = "/colonynations talk " + session.token + " " + action + (arg == null ? "" : " " + arg);
        return label.copy().withStyle(style -> style.withColor(colour)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
    }

    /**
     * In-person diplomacy (spec B1, "Visit: speak to the settlement leader in person"): the nation answers at once,
     * no envoy needed. Breaking a treaty is only done from the Town Hall.
     */
    private void diplomacyMenu(final ServerPlayer player, final PendingRecord.Talk session, final Settlement s, final Standing standing)
    {
        final WorldState state = service.state();
        final Nation ai = state.nation(s.nation);
        final List<Nation> mine = Diplomacy.nationsOf(state, player.getStringUUID());
        if (ai == null || mine.isEmpty() || !canNegotiate(player, standing))
        {
            player.sendSystemMessage(Component.translatable("colonynations.diplomacy.no_nation").withStyle(ChatFormatting.GRAY));
            return;
        }
        final Nation self = mine.get(0);
        service.diplomacy().meetPlayer(player, player.getStringUUID(), ai, Diplomacy.MET);
        final Diplomacy.View v = Diplomacy.view(state, self, ai, state.day);
        player.sendSystemMessage(Component.translatable("colonynations.talk.diplomacy.header", DiplomacyService.name(ai), DiplomacyService.name(self),
            Component.translatable(v.standing().translationKey()).withStyle(color(v.standing())), DiplomacyService.fmt(v.opinion()),
            DiplomacyService.fmt(v.trust())).withStyle(ChatFormatting.LIGHT_PURPLE));
        final List<DiplomacyService.Option> options = service.diplomacy().inPersonOptions(player, self, ai);
        final MutableComponent row = Component.empty();
        int n = 0;
        for (final DiplomacyService.Option o : options)
        {
            if (n > 0)
            {
                row.append("  ");
            }
            final ChatFormatting colour = o.action().startsWith("gift") ? ChatFormatting.GREEN
                : o.action().startsWith("renew") ? ChatFormatting.AQUA : ChatFormatting.LIGHT_PURPLE;
            row.append(button(session, "dact", o.action().replace(':', '.'), o.label(), o.hover(), colour));
            n++;
        }
        if (n == 0)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.diplomacy.none").withStyle(ChatFormatting.GRAY));
        }
        else
        {
            player.sendSystemMessage(row);
        }
    }

    private void diplomacyAct(final ServerPlayer player, final PendingRecord.Talk session, final Settlement s, final Standing standing, final String arg)
    {
        final List<Nation> mine = Diplomacy.nationsOf(service.state(), player.getStringUUID());
        if (arg == null || mine.isEmpty() || !canNegotiate(player, standing) || arg.startsWith("break"))
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.expired").withStyle(ChatFormatting.GRAY));
            return;
        }
        final Nation self = mine.get(0);
        player.sendSystemMessage(service.diplomacy().act(player, self, service.state().settlement(self.capital), arg.replace('.', ':'), true));
    }

    /**
     * In-person trade (Phase 4, spec B4 "Spot trade: buy/sell at a settlement's market"): goods and money change
     * hands at once with the player's inventory. Prices follow what this town thinks of the player.
     */
    private void tradeMenu(final ServerPlayer player, final PendingRecord.Talk session, final Settlement s, final Standing standing)
    {
        if (!TradeService.enabled() || !standing.atLeast(Standing.UNFRIENDLY))
        {
            player.sendSystemMessage(Component.translatable("colonynations.trade.refusal.hostile").withStyle(ChatFormatting.GRAY));
            return;
        }
        final long day = service.state().day;
        final com.aexm.colonynations.trade.Market.Terms terms = service.trade().personTerms(player, s, day);
        player.sendSystemMessage(Component.translatable("colonynations.talk.trade.header", s.name,
            Component.translatable(terms.standing().translationKey()).withStyle(color(terms.standing())),
            DiplomacyService.fmt(com.aexm.colonynations.trade.Market.purse(s, day)), TradeService.currencyName()).withStyle(ChatFormatting.GOLD));
        if (terms.embargo())
        {
            player.sendSystemMessage(Component.translatable("colonynations.trade.refusal.embargo").withStyle(ChatFormatting.RED));
            return;
        }
        // Emerald Economy Phase 4a part 3 (design 7.3, D-E3): state trade only, and selling at Friendly or better.
        final String closed = service.trade().personRefusal(player, s, true, terms);
        if (closed != null)
        {
            player.sendSystemMessage(Component.translatable(closed).withStyle(ChatFormatting.GRAY));
            return;
        }
        final String noSale = service.trade().personRefusal(player, s, false, terms);
        if (noSale != null)
        {
            player.sendSystemMessage(Component.translatable(noSale).withStyle(ChatFormatting.GRAY));
        }
        final List<TradeService.PersonRow> rows = service.trade().personMarket(player, s);
        if (rows.isEmpty())
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.trade.nothing").withStyle(ChatFormatting.GRAY));
        }
        for (final TradeService.PersonRow row : rows)
        {
            final MutableComponent line = Component.translatable("colonynations.talk.trade.good", String.valueOf(row.items()), row.name())
                .withStyle(ChatFormatting.WHITE);
            if (row.buy().ok())
            {
                line.append("  ").append(Component.translatable("colonynations.talk.trade.buy_for", String.valueOf(row.buy().total()))
                    .withStyle(ChatFormatting.GRAY));
                for (final int lots : com.aexm.colonynations.trade.Market.LOT_CHOICES)
                {
                    line.append(" ").append(button(session, "tbuy", row.good() + "." + lots, Component.literal("[x" + lots + "]"),
                        Component.translatable("colonynations.talk.trade.hover_buy", String.valueOf(row.items() * lots), row.name(),
                            String.valueOf(row.buy().total() * lots), TradeService.currencyName()), ChatFormatting.GREEN));
                }
            }
            if (row.sell().ok() && row.carried() >= row.sell().items())
            {
                line.append("  ").append(Component.translatable("colonynations.talk.trade.sell_for", String.valueOf(row.sell().total()))
                    .withStyle(ChatFormatting.GRAY));
                for (final int lots : com.aexm.colonynations.trade.Market.LOT_CHOICES)
                {
                    if (row.carried() >= row.sell().items() * lots)
                    {
                        line.append(" ").append(button(session, "tsell", row.good() + "." + lots, Component.literal("[x" + lots + "]"),
                            Component.translatable("colonynations.talk.trade.hover_sell", String.valueOf(row.items() * lots), row.name(),
                                String.valueOf(row.sell().total() * lots), TradeService.currencyName()), ChatFormatting.AQUA));
                    }
                }
            }
            player.sendSystemMessage(line);
        }
        player.sendSystemMessage(Component.translatable("colonynations.talk.trade.note").withStyle(ChatFormatting.DARK_GRAY));
    }

    private void tradeAct(final ServerPlayer player, final PendingRecord.Talk session, final Settlement s, final Standing standing, final boolean buy,
                          final String arg)
    {
        final int dot = arg == null ? -1 : arg.lastIndexOf('.');
        if (dot <= 0 || !standing.atLeast(Standing.UNFRIENDLY))
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.expired").withStyle(ChatFormatting.GRAY));
            return;
        }
        int lots;
        try
        {
            lots = Integer.parseInt(arg.substring(dot + 1));
        }
        catch (final NumberFormatException e)
        {
            lots = -1;
        }
        player.sendSystemMessage(service.trade().personTrade(player, s, buy, arg.substring(0, dot), lots));
        tradeMenu(player, session, s, Reputations.standing(service.state(),
            Reputations.get(service.state(), s, player.getStringUUID(), player.getGameProfile().getName(), service.state().day), service.state().day));
    }

    private void accept(final ServerPlayer player, final PendingRecord.Talk session, final Reputation r)
    {
        if (session.offer == null || r.quest != null)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.expired").withStyle(ChatFormatting.GRAY));
            return;
        }
        r.quest = session.offer;
        session.offer = null;
        player.sendSystemMessage(Component.translatable("colonynations.quest.accepted", itemName(r.quest.item), String.valueOf(r.quest.amount))
            .withStyle(ChatFormatting.YELLOW));
        final Standing standing = Reputations.standing(service.state(), r, service.state().day);
        player.sendSystemMessage(menu(session, r, standing, canNegotiate(player, standing)));
    }

    private void deliver(final ServerPlayer player, final Settlement s, final Reputation r, final long day)
    {
        final Quest q = r.quest;
        if (q == null)
        {
            player.sendSystemMessage(Component.translatable("colonynations.talk.no_work").withStyle(ChatFormatting.GRAY));
            return;
        }
        final Item wanted = item(q.item);
        final int have = wanted == Items.AIR ? 0 : player.getInventory().countItem(wanted);
        if (have < q.amount)
        {
            player.sendSystemMessage(Component.translatable("colonynations.quest.missing", itemName(q.item), String.valueOf(q.amount),
                String.valueOf(have)).withStyle(ChatFormatting.RED));
            return;
        }
        player.getInventory().clearOrCountMatchingItems(stack -> stack.is(wanted), q.amount, player.inventoryMenu.getCraftSlots());
        player.inventoryMenu.broadcastChanges();
        final Quest.Kind kind = q.kind;
        final int reward = q.reward;
        Quests.complete(r, s, day);
        final Nation questNation = service.state().nation(s.nation);
        if (questNation != null && Diplomacy.learn(questNation, player.getStringUUID(), Diplomacy.DEALT))
        {
            service.markDirty();
        }
        // Emerald Economy (docs/economy/design.md 3.3): emeralds handed over reach the town's purse; a supply reward is
        // paid from the purse, and what the purse lacks is logged as town income that leaves at once.
        final com.aexm.colonynations.persist.WorldState st = service.state();
        final com.aexm.colonynations.economy.treasury.Account purse = com.aexm.colonynations.economy.treasury.Account.town(s.id);
        final com.aexm.colonynations.economy.treasury.Category quest = com.aexm.colonynations.economy.treasury.Category.QUEST;
        if (kind == Quest.Kind.TRIBUTE && wanted == item(currency()))
        {
            com.aexm.colonynations.economy.treasury.MoneyLedger.credit(st, purse, q.amount, quest, day, "tribute");
            service.markDirty();
        }
        else if (kind == Quest.Kind.TRIBUTE)
        {
            // Emerald Economy Phase 2a part 2 (design 3.3): a tribute in goods (only with the economy off, or a legacy
            // currency item) reaches the town's stock when it is a trade good.
            for (final com.aexm.colonynations.data.TradeGoodDef g : service.content().tradeGoods.values())
            {
                final com.aexm.colonynations.settlement.Resource res = com.aexm.colonynations.settlement.Resource.byId(g.resource);
                if (res != null && g.item != null && item(g.item) == wanted)
                {
                    com.aexm.colonynations.trade.Market.received(s, res, (double) q.amount / Math.max(1, g.perUnit));
                    service.markDirty();
                    break;
                }
            }
        }
        else if (kind != Quest.Kind.TRIBUTE && reward > 0)
        {
            final double paid = com.aexm.colonynations.economy.treasury.MoneyLedger.transferUpTo(st, purse,
                com.aexm.colonynations.economy.treasury.Account.WORLD, reward, quest, day, null);
            com.aexm.colonynations.economy.treasury.MoneyLedger.passThrough(st, reward - paid,
                com.aexm.colonynations.economy.treasury.Category.TOWN_INCOME, quest, day, s.id);
            service.markDirty();
        }
        if (kind == Quest.Kind.TRIBUTE)
        {
            player.sendSystemMessage(Component.translatable("colonynations.quest.tribute_paid", s.name).withStyle(ChatFormatting.GREEN));
            return;
        }
        final Item pay = item(currency());
        int left = reward;
        while (left > 0 && pay != Items.AIR)
        {
            final ItemStack stack = new ItemStack(pay, Math.min(left, new ItemStack(pay).getMaxStackSize()));
            left -= stack.getCount();
            ItemHandlerHelper.giveItemToPlayer(player, stack);
        }
        player.sendSystemMessage(Component.translatable("colonynations.quest.done", s.name, itemName(currency()), String.valueOf(reward))
            .withStyle(ChatFormatting.GREEN));
    }

    private void expireQuest(final ServerPlayer player, final Settlement s, final Reputation r, final long day)
    {
        if (Quests.expire(r, day) && player != null)
        {
            player.sendSystemMessage(Component.translatable("colonynations.quest.failed", s.name).withStyle(ChatFormatting.RED));
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Daily upkeep and offenses
    // ---------------------------------------------------------------------------------------------------------

    /** Called once per new day: prunes modifiers, drifts trust and fails overdue quests (telling online players). */
    void onNewDay(final long day)
    {
        final WorldState state = service.state();
        for (final Reputation r : state.reputations.values())
        {
            Reputations.daily(r, day);
            final Settlement s = state.settlement(r.settlement);
            ServerPlayer online = null;
            try
            {
                online = service.server().getPlayerList().getPlayer(UUID.fromString(r.player));
            }
            catch (final IllegalArgumentException ignored)
            {
                // not a UUID (tests or hand-edited data)
            }
            if (s != null)
            {
                expireQuest(online, s, r, day);
            }
            else
            {
                Quests.expire(r, day);
            }
        }
        final long now = gameTime();
        sessions().values().removeIf(x -> now > x.expires);
    }

    private void offense(final ServerPlayer player, final AbstractEntityCitizen citizen, final boolean killed)
    {
        final Settlement s = settlementOf(citizen);
        if (s == null)
        {
            return;
        }
        final WorldState state = service.state();
        final long day = state.day;
        final Reputation r = Reputations.get(state, s, player.getStringUUID(), player.getGameProfile().getName(), day);
        final Standing before = Reputations.standing(state, r, day);
        if (killed)
        {
            Reputations.killed(r, day);
        }
        else
        {
            final String key = Reputations.key(s.id, player.getStringUUID());
            final long now = gameTime();
            final Long last = lastHurt.get(key);
            if (last != null && now - last < HURT_COOLDOWN)
            {
                return;
            }
            lastHurt.put(key, now);
            Reputations.attacked(r, day);
        }
        service.markDirty();
        announceChange(player, s, r, before, day);
    }
}
