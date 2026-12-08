package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.EventDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.event.ColonyMood;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.util.Rng;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.managers.interfaces.ICitizenManager;
import com.minecolonies.api.colony.permissions.Rank;
import com.minecolonies.api.entity.citizen.happiness.ExpirationBasedHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.StaticHappinessSupplier;
import com.minecolonies.api.research.IGlobalResearchBranch;
import com.minecolonies.api.research.IGlobalResearchTree;
import com.minecolonies.api.research.ILocalResearch;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Diplomatic events in the world (Phase 6, docs/15-phase-6.md): the daily roll for every player nation whose owner
 * is online (any player in the world while factions.multiplayer is off: single-player audit SP-2), the chat card with clickable choices, answers from chat or the Town Hall's Nations tab, defaults when
 * nobody answers, and what the choices do to the colony (warehouse, caravans, citizens, happiness, research).
 * The rules are in {@link Events}.
 * <p>
 * Happiness: MineColonies' happiness handler drops modifier ids it does not know when a citizen is loaded
 * ({@code CitizenHappinessHandler#read} only accepts its own {@code VALID_HAPPINESS_MODIFIERS}), so the effect
 * is kept in {@link WorldState#moods} and put back on the citizens every minute as an
 * {@link ExpirationBasedHappinessModifier} with a {@link StaticHappinessSupplier}, the same pair MineColonies' own
 * quest rewards use ({@code HappinessRewardTemplate}). Factor = 1 + morale/10, clamped 0..2, weight 1.
 */
public final class EventService
{
    public static final String HAPPINESS_ID = "colonynations_diplomacy";
    static final double HAPPINESS_WEIGHT = 1.0;
    private static final long MINUTE = 1200;

    private final NationsService service;
    private final DiplomacyService diplomacy;
    private final TradeService trade;
    private final ProjectService projects;
    /** Colonies that carry a non-neutral happiness modifier from us (in memory; rebuilt from moods after a restart). */
    private final Set<String> moodApplied = new HashSet<>();
    /** GameTests only: players kept out of the server's player list (they have no client) that still count as online. */
    private final Map<String, ServerPlayer> testPlayers = new HashMap<>();
    private int errors;

    EventService(final NationsService service, final DiplomacyService diplomacy, final TradeService trade, final ProjectService projects)
    {
        this.service = service;
        this.diplomacy = diplomacy;
        this.trade = trade;
        this.projects = projects;
    }

    public static boolean enabled()
    {
        return DiplomacyService.enabled() && NationsConfig.EVENTS.get();
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    private long day()
    {
        return state().day;
    }

    static Events.Rules rules()
    {
        return new Events.Rules(DiplomacyService.aggressiveness(), DiplomacyService::modLoaded, DiplomacyService.cap());
    }

    // ------------------------------------------------------------------------------------------------ daily

    void onNewDay(final long day)
    {
        if (!enabled())
        {
            return;
        }
        final WorldState state = state();
        for (final GameEvent e : List.copyOf(state.events))
        {
            if (e.open() && Events.stale(state, content(), e, day))
            {
                Events.cancel(e, day);
                diplomacy.tell(e.player, Component.translatable("colonynations.event.cancelled", title(e)).withStyle(ChatFormatting.GRAY));
            }
        }
        for (final GameEvent e : Events.due(state, day))
        {
            try
            {
                applyDefault(e, day);
            }
            catch (final RuntimeException ex)
            {
                Events.cancel(e, day);
                ColonyNations.LOGGER.error("[colonynations] event {} default failed", e.id, ex);
            }
        }
        roll(day);
        Events.prune(state);
        service.markDirty();
    }

    private void roll(final long day)
    {
        final long seed = service.server().overworld().getSeed();
        for (final Nation n : List.copyOf(state().nations.values()))
        {
            if (n.isAi() || n.ended() || n.ownerUuid == null || !present(n.ownerUuid))
            {
                continue;
            }
            final Settlement home = home(n);
            if (home == null)
            {
                continue;
            }
            final SplittableRandom rng = Rng.forKey(seed, day, n.id.hashCode(), "colonynations:event");
            final GameEvent e = Events.roll(state(), content(), n, home, day, NationsConfig.EVENT_FREQUENCY.get(),
                NationsConfig.MAX_OPEN_EVENTS.get(), rng, DiplomacyService.cap());
            if (e != null)
            {
                deliver(e);
            }
        }
    }

    /** The player colony an event of this nation is about: its capital when it is a real colony, else any of its colonies. */
    Settlement home(final Nation n)
    {
        final Settlement cap = state().settlement(n.capital);
        if (cap != null && cap.playerOwned && cap.colonyId >= 0)
        {
            return cap;
        }
        for (final String id : n.settlements)
        {
            final Settlement s = state().settlement(id);
            if (s != null && s.playerOwned && s.colonyId >= 0)
            {
                return s;
            }
        }
        return null;
    }

    /** Starts an event now (command and leader changes); tells the owner. */
    public GameEvent fire(final GameEvent e)
    {
        if (e != null)
        {
            deliver(e);
            service.markDirty();
        }
        return e;
    }

    private void applyDefault(final GameEvent e, final long day)
    {
        final EventDef def = content().events.get(e.type);
        if (def == null)
        {
            Events.cancel(e, day);
            return;
        }
        final Events.Result r = Events.answer(state(), content(), e, def.defaultChoice, true, new EventWorld(null), rules(), day);
        if (!r.ok())
        {
            Events.cancel(e, day);
            return;
        }
        for (final Treaties.Change c : r.changes())
        {
            diplomacy.announce(c);
        }
        diplomacy.syncEffects();
        final MutableComponent msg = Component.translatable("colonynations.event.defaulted", title(e), DiplomacyService.name(state().nation(e.nation)),
            Component.translatable(Events.choiceKey(e.type, def.defaultChoice), names(e))).withStyle(ChatFormatting.YELLOW);
        diplomacy.tell(e.player, msg);
        tellLines(e.player, r.lines());
    }

    // ------------------------------------------------------------------------------------------------ answering

    public static boolean isAction(final String action)
    {
        return action.startsWith("evchoose:");
    }

    String pageAfter(final String action)
    {
        final String[] p = action.split(":");
        return p.length > 1 ? "event:" + p[1] : "events";
    }

    /** A Nations-page button: "evchoose:&lt;event&gt;:&lt;choice&gt;". */
    Component act(final ServerPlayer player, final String action)
    {
        final String[] p = action.split(":");
        if (p.length < 3)
        {
            return error("colonynations.event.not_open");
        }
        return choose(player, p[1], p[2]);
    }

    /** The player picks a choice on the Nations page. Everything is checked in {@link #answer}. */
    public Component choose(final ServerPlayer player, final String eventId, final String choiceId)
    {
        return answer(player, eventId, choiceId, null);
    }

    /** The player picks a choice from the chat card ({@code /colonynations event <id> <choice>}): the answer, then what it did. */
    public void chooseInChat(final ServerPlayer player, final String eventId, final String choiceId)
    {
        final List<Events.Line> lines = new ArrayList<>();
        player.sendSystemMessage(answer(player, eventId, choiceId, lines));
        for (final Events.Line l : lines)
        {
            player.sendSystemMessage(Component.literal("  ").append(line(l)));
        }
    }

    private Component answer(final ServerPlayer player, final String eventId, final String choiceId, final List<Events.Line> outcome)
    {
        if (!enabled())
        {
            return error("colonynations.gui.disabled");
        }
        final GameEvent e = Events.find(state(), eventId);
        if (e == null || !e.open())
        {
            return error("colonynations.event.not_open");
        }
        if (!mayAnswer(player, e))
        {
            return error("colonynations.gui.no_rank");
        }
        final long day = day();
        if (Events.stale(state(), content(), e, day))
        {
            Events.cancel(e, day);
            return error("colonynations.event.cancelled", title(e));
        }
        final Events.Result r = Events.answer(state(), content(), e, choiceId, false, new EventWorld(player), rules(), day);
        if (!r.ok())
        {
            if (!r.shortfall().isEmpty())
            {
                final Events.Shortfall s = r.shortfall().get(0);
                return error("colonynations.event.short", resName(s.resource()), String.valueOf(s.need()), String.valueOf(s.have()));
            }
            return error("colonynations.event.not_open");
        }
        for (final Treaties.Change c : r.changes())
        {
            diplomacy.announce(c);
        }
        diplomacy.syncEffects();
        service.markDirty();
        if (outcome != null)
        {
            outcome.addAll(r.lines());
        }
        return Component.translatable("colonynations.event.answered", title(e), Component.translatable(Events.choiceKey(e.type, choiceId), names(e)))
            .withStyle(ChatFormatting.GREEN);
    }

    /** The nation's owner, or a manager (officer or owner rank) of the event's colony. */
    boolean mayAnswer(final ServerPlayer player, final GameEvent e)
    {
        if (player.getStringUUID().equals(e.player))
        {
            return true;
        }
        final IColony colony = TradeService.colony(e.colonyId, e.dimension);
        final Rank rank = colony == null ? null : colony.getPermissions().getRank(player);
        return rank != null && rank.isColonyManager();
    }

    // ------------------------------------------------------------------------------------------------ commands

    /** {@code /colonynations events}: open events first, then the latest closed ones. */
    public List<Component> adminList()
    {
        final List<Component> out = new ArrayList<>();
        final long day = day();
        for (final GameEvent e : state().events)
        {
            if (e.open())
            {
                out.add(adminLine(e, day));
            }
        }
        for (final GameEvent e : state().events)
        {
            if (!e.open())
            {
                out.add(adminLine(e, day));
            }
        }
        if (out.isEmpty())
        {
            out.add(Component.translatable("colonynations.command.events.none"));
        }
        return out;
    }

    private Component adminLine(final GameEvent e, final long day)
    {
        final Nation them = state().nation(e.nation);
        final Nation us = state().nation(e.playerNation);
        return Component.translatable("colonynations.command.events.line", e.id, e.type, them == null ? Component.literal(e.nation)
                : DiplomacyService.name(them), us == null ? Component.literal(String.valueOf(e.playerNation)) : DiplomacyService.name(us),
            e.state.name().toLowerCase(java.util.Locale.ROOT), String.valueOf(e.startDay),
            e.open() ? String.valueOf(e.dueDay - day) : String.valueOf(e.closedDay), e.choice == null ? "-" : e.choice);
    }

    /**
     * {@code /colonynations events fire <type> <nation>}: starts the event now for the executing player's nation with
     * an AI nation, ignoring the daily roll, the repeat wait and the open-event limit (see {@link Events#forced}).
     */
    public Component adminFire(final Nation self, final String type, final Nation ai)
    {
        if (!enabled())
        {
            return error("colonynations.gui.disabled");
        }
        final EventDef def = content().events.get(type);
        if (def == null)
        {
            return error("colonynations.command.unknown", type);
        }
        if (Events.openWith(state(), self.id, ai.id) != null)
        {
            return error("colonynations.command.events.busy", DiplomacyService.name(ai));
        }
        if (self.ownerUuid == null || Diplomacy.insight(ai, self.ownerUuid) < Diplomacy.MET || state().relation(self.id, ai.id) == null)
        {
            return error("colonynations.command.events.not_met", DiplomacyService.name(ai));
        }
        final Settlement home = home(self);
        final long day = day();
        final Events.Candidate c = Events.forced(state(), content(), def, self, ai, home, day);
        if (c == null)
        {
            return error("colonynations.command.events.cannot", type, DiplomacyService.name(ai));
        }
        final GameEvent e = fire(Events.fire(state(), c, self, home, day, DiplomacyService.cap()));
        return Component.translatable("colonynations.command.events.fired", e.id, title(e), DiplomacyService.name(ai));
    }

    // ------------------------------------------------------------------------------------------------ chat card

    /** The event card in chat: title, text, days to answer, one clickable line per choice with its preview on hover. */
    void deliver(final GameEvent e)
    {
        final ServerPlayer p = online(e.player);
        if (p == null)
        {
            return;
        }
        final EventDef def = content().events.get(e.type);
        if (def == null)
        {
            return;
        }
        p.sendSystemMessage(Component.translatable("colonynations.event.card_title", title(e), DiplomacyService.name(state().nation(e.nation)))
            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        p.sendSystemMessage(Component.translatable("colonynations.event." + e.type + ".text", names(e)));
        p.sendSystemMessage(Component.translatable("colonynations.event.card_days", String.valueOf(Math.max(0, e.dueDay - day())),
            Component.translatable(Events.choiceKey(e.type, def.defaultChoice), names(e))).withStyle(ChatFormatting.GRAY));
        final EventWorld world = new EventWorld(p);
        int i = 1;
        for (final EventDef.Choice c : def.choices)
        {
            final List<Events.Shortfall> lack = Events.shortfall(state(), content(), e, c, world);
            final MutableComponent hover = Component.empty();
            boolean first = true;
            for (final Events.Line l : Events.preview(state(), content(), e, c, world, rules(), day()))
            {
                hover.append(first ? Component.empty() : Component.literal("\n")).append(line(l));
                first = false;
            }
            for (final Events.Shortfall s : lack)
            {
                hover.append(Component.literal("\n")).append(Component.translatable("colonynations.event.short", resName(s.resource()),
                    String.valueOf(s.need()), String.valueOf(s.have())).withStyle(ChatFormatting.RED));
            }
            final String command = "/colonynations event " + e.id + " " + c.id;
            final MutableComponent label = Component.literal(" [" + i + "] ").append(Component.translatable(Events.choiceKey(e.type, c.id), names(e)));
            p.sendSystemMessage(label.withStyle(style -> style.withColor(lack.isEmpty() ? ChatFormatting.AQUA : ChatFormatting.DARK_GRAY)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover))));
            i++;
        }
        p.sendSystemMessage(Component.translatable("colonynations.event.card_hint").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    void tellLines(final String uuid, final List<Events.Line> lines)
    {
        for (final Events.Line l : lines)
        {
            diplomacy.tell(uuid, Component.literal("  ").append(line(l)));
        }
    }

    /** One preview or outcome line, coloured by its tone. */
    Component line(final Events.Line l)
    {
        final NationsViews v = new NationsViews(service, diplomacy);
        final Object[] args = new Object[l.args().size()];
        for (int i = 0; i < args.length; i++)
        {
            args[i] = v.arg(l.args().get(i));
        }
        return Component.translatable(l.key(), args).withStyle(l.tone() > 0 ? ChatFormatting.GREEN : l.tone() < 0 ? ChatFormatting.RED : ChatFormatting.GRAY);
    }

    Component title(final GameEvent e)
    {
        return Component.translatable(Events.titleKey(e.type));
    }

    /** The two names an event's texts use: %1$s their nation, %2$s the third nation. */
    Object[] names(final GameEvent e)
    {
        final Nation third = state().nation(e.third);
        return new Object[] {DiplomacyService.name(state().nation(e.nation)), third == null ? Component.literal("?") : DiplomacyService.name(third)};
    }

    static Component resName(final String resource)
    {
        return Events.CURRENCY.equals(resource) ? TradeService.currencyName() : Component.translatable("colonynations.resource." + resource);
    }

    private static Component error(final String key, final Object... args)
    {
        return Component.translatable(key, args).withStyle(ChatFormatting.RED);
    }

    /** GameTests only: events roll for this player's nation and use it as the answering player, as if it were online. */
    public void treatAsOnline(final ServerPlayer player)
    {
        testPlayers.put(player.getStringUUID(), player);
    }

    /**
     * Events roll for a nation while its owner is in the world. Single-player audit SP-2: unless factions.multiplayer is
     * on, the world only runs while its one player is in it, so any real player in the world counts (a world with no
     * player, such as the GameTest server, gets none unless a test marks one online).
     */
    private boolean present(final String uuid)
    {
        if (online(uuid) != null)
        {
            return true;
        }
        return !com.aexm.colonynations.faction.Factions.multiplayer && service.server() != null
            && !service.server().getPlayerList().getPlayers().isEmpty();
    }

    ServerPlayer online(final String uuid)
    {
        if (uuid == null)
        {
            return null;
        }
        final ServerPlayer test = testPlayers.get(uuid);
        if (test != null)
        {
            return test;
        }
        try
        {
            return service.server().getPlayerList().getPlayer(UUID.fromString(uuid));
        }
        catch (final IllegalArgumentException ex)
        {
            return null;
        }
    }

    // ------------------------------------------------------------------------------------------------ tick

    void tick(final long ticks)
    {
        if (ticks % MINUTE != 7 || !enabled())
        {
            return;
        }
        try
        {
            applyMoods();
            applyResearch();
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] event effects failed", e);
            }
        }
    }

    /** Puts the combined happiness of a colony's running moods on every citizen (and back to neutral when they end). */
    void applyMoods()
    {
        final long day = day();
        state().moods.removeIf(m -> m.untilDay <= day);
        final Map<String, Double> sums = new LinkedHashMap<>();
        final Map<String, Long> until = new HashMap<>();
        for (final ColonyMood m : state().moods)
        {
            final String key = m.dimension + "|" + m.colonyId;
            sums.merge(key, m.amount, Double::sum);
            until.merge(key, m.untilDay, Math::max);
        }
        final Set<String> keys = new HashSet<>(moodApplied);
        keys.addAll(sums.keySet());
        for (final String key : keys)
        {
            final int bar = key.lastIndexOf('|');
            final IColony colony = TradeService.colony(Integer.parseInt(key.substring(bar + 1)), key.substring(0, bar));
            if (colony == null)
            {
                moodApplied.remove(key);
                continue;
            }
            final double factor = sums.containsKey(key) ? MathUtil.clamp(1 + sums.get(key) / 10.0, 0, 2) : 1.0;
            final int days = sums.containsKey(key) ? (int) Math.max(1, until.get(key) - day) : 1;
            setHappiness(colony.getCitizenManager(), factor, days);
            if (factor == 1.0)
            {
                moodApplied.remove(key);
            }
            else
            {
                moodApplied.add(key);
            }
        }
    }

    static void setHappiness(final ICitizenManager citizens, final double factor, final int days)
    {
        for (final ICitizenData c : citizens.getCitizens())
        {
            final IHappinessModifier m = c.getCitizenHappinessHandler().getModifier(HAPPINESS_ID);
            if (m == null && factor == 1.0)
            {
                continue;
            }
            final double current = m == null ? 1.0 : m.getFactor(c);
            if (m != null && Math.abs(current - factor) < 1e-6)
            {
                continue;
            }
            c.getCitizenHappinessHandler().addModifier(new ExpirationBasedHappinessModifier(HAPPINESS_ID, HAPPINESS_WEIGHT,
                new StaticHappinessSupplier(factor), factor == 1.0 ? 1 : days));
            c.markDirty(20);
        }
    }

    /**
     * Research points won by events go to the colony's research in progress (the one with the most left first),
     * never past its last step so MineColonies finishes it itself; the rest waits for the next research.
     */
    void applyResearch()
    {
        for (final var entry : List.copyOf(state().researchBank.entrySet()))
        {
            if (entry.getValue() <= 0)
            {
                state().researchBank.remove(entry.getKey());
                continue;
            }
            final int bar = entry.getKey().lastIndexOf('|');
            final IColony colony = TradeService.colony(Integer.parseInt(entry.getKey().substring(bar + 1)), entry.getKey().substring(0, bar));
            if (colony == null)
            {
                continue;
            }
            int left = entry.getValue();
            boolean dirty = false;
            for (final ILocalResearch r : colony.getResearchManager().getResearchTree().getResearchInProgress())
            {
                if (left <= 0)
                {
                    break;
                }
                final IGlobalResearchBranch branch = IGlobalResearchTree.getInstance().getBranchData(r.getBranch());
                if (branch == null)
                {
                    continue;
                }
                final int last = branch.getBaseTime(r.getDepth()) - 1;
                final int add = Math.min(left, Math.max(0, last - r.getProgress()));
                if (add > 0)
                {
                    r.setProgress(r.getProgress() + add);
                    left -= add;
                    dirty = true;
                }
            }
            if (dirty)
            {
                colony.getResearchManager().markDirty();
                service.markDirty();
            }
            state().researchBank.put(entry.getKey(), left);
        }
    }

    // ------------------------------------------------------------------------------------------------ the world

    /** {@link Events.World} on a real colony; {@code player} pays currency from their inventory first (null: warehouse only). */
    final class EventWorld implements Events.World
    {
        private final ServerPlayer player;

        EventWorld(final ServerPlayer player)
        {
            this.player = player;
        }

        private IColony colony(final GameEvent e)
        {
            return TradeService.colony(e.colonyId, e.dimension);
        }

        @Override
        public int available(final GameEvent e, final String resource)
        {
            final IColony colony = colony(e);
            final WarehouseStore store = colony == null ? null : trade.warehouse(colony);
            if (Events.CURRENCY.equals(resource))
            {
                final ItemStack money = new ItemStack(TradeService.currency());
                return (player == null ? 0 : player.getInventory().countItem(TradeService.currency())) + (store == null ? 0 : store.count(money));
            }
            return store == null ? 0 : (int) Math.floor(projects.warehouseUnits(store, resource) * Events.ITEMS_PER_UNIT + 1e-6);
        }

        @Override
        public boolean take(final GameEvent e, final Map<String, Integer> items)
        {
            final IColony colony = colony(e);
            final WarehouseStore store = colony == null ? null : trade.warehouse(colony);
            final Map<String, Map<String, Integer>> picks = new LinkedHashMap<>();
            int currency = 0;
            for (final var i : items.entrySet())
            {
                if (Events.CURRENCY.equals(i.getKey()))
                {
                    currency += i.getValue();
                    continue;
                }
                if (store == null)
                {
                    return false;
                }
                final Map<String, Integer> pick = projects.pick(store, i.getKey(), i.getValue() / Events.ITEMS_PER_UNIT, true);
                if (pick == null)
                {
                    return false;
                }
                picks.put(i.getKey(), pick);
            }
            if (currency > 0 && available(e, Events.CURRENCY) < currency)
            {
                return false;
            }
            for (final Map<String, Integer> pick : picks.values())
            {
                projects.extract(store, pick);
            }
            if (currency > 0)
            {
                if (player != null)
                {
                    return TradeService.pay(player, store, currency);
                }
                store.extract(new ItemStack(TradeService.currency()), currency);
            }
            return true;
        }

        private Settlement homeOf(final GameEvent e)
        {
            final Nation us = state().nation(e.playerNation);
            return us == null ? null : trade.home(us, e.colonyId, e.dimension);
        }

        @Override
        public int travelDays(final GameEvent e)
        {
            final Settlement home = homeOf(e);
            final Settlement town = state().settlement(e.town);
            return home == null || town == null ? 1 : Math.max(1, trade.caravanDays(home, town));
        }

        @Override
        public int send(final GameEvent e, final String resource, final int items)
        {
            final Settlement home = homeOf(e);
            final Settlement town = state().settlement(e.town);
            if (town == null || home == null || items <= 0)
            {
                return -1;
            }
            final String name = player == null ? diplomacy.playerName(e.player) : player.getGameProfile().getName();
            final long day = day();
            if (Events.CURRENCY.equals(resource))
            {
                final Caravan c = Caravans.send(state(), Caravan.Kind.PAY, town.id, e.nation, e.playerNation, e.colonyId, e.dimension, e.player, name,
                    0, NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), 0, false, 1, day);
                Caravans.load(c, "currency", BuiltInRegistries.ITEM.getKey(TradeService.currency()).toString(), items, 0);
                return 1;
            }
            final List<String> goods = projects.goodsOf(resource);
            if (goods.isEmpty())
            {
                return -1;
            }
            final TradeGoodDef good = content().tradeGoods.get(goods.get(0));
            final double units = items / Events.ITEMS_PER_UNIT;
            final Caravan c = Caravans.send(state(), Caravan.Kind.BUY, town.id, e.nation, e.playerNation, e.colonyId, e.dimension, e.player, name,
                DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), 0, trade.routeOf(home, town), false, 1, day);
            Caravans.load(c, goods.get(0), good.item, Projects.itemsFor(good, units), units);
            return (int) Math.max(1, c.arriveDay - day);
        }

        @Override
        public void morale(final GameEvent e, final double amount, final int days)
        {
            if (!NationsConfig.EVENT_COLONY_HAPPINESS.get() || amount == 0)
            {
                return;
            }
            state().moods.add(new ColonyMood(e.dimension, e.colonyId, amount, day() + Math.max(1, days), e.id));
            applyMoods();
        }

        @Override
        public int freeBeds(final GameEvent e)
        {
            final IColony colony = colony(e);
            if (colony == null || !NationsConfig.EVENT_REFUGEES.get())
            {
                return 0;
            }
            final ICitizenManager citizens = colony.getCitizenManager();
            return Math.max(0, citizens.getMaxCitizens() - citizens.getCurrentCitizenCount());
        }

        @Override
        public int join(final GameEvent e, final int people)
        {
            final IColony colony = colony(e);
            if (colony == null || !colony.getServerBuildingManager().hasTownHall())
            {
                return 0;
            }
            final BlockPos hall = colony.getServerBuildingManager().getTownHall().getPosition();
            int joined = 0;
            for (int i = 0; i < people; i++)
            {
                final ICitizenData added = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, colony.getWorld(),
                    new ArrayList<>(List.of(hall)), true);
                if (added == null)
                {
                    break;
                }
                joined++;
            }
            return joined;
        }

        @Override
        public void research(final GameEvent e, final int points)
        {
            if (points > 0)
            {
                state().researchBank.merge(e.dimension + "|" + e.colonyId, points, Integer::sum);
                applyResearch();
            }
        }
    }
}
