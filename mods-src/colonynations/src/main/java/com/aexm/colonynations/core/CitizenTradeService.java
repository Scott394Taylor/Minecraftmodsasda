package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.TradeCompletedEvent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.citizen.CitizenTrade;
import com.aexm.colonynations.economy.citizen.CitizenTrade.Need;
import com.aexm.colonynations.economy.citizen.CitizenTrade.Offer;
import com.aexm.colonynations.economy.market.MarketHut;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.markethut.BuildingMarket;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.citizen.happiness.ExpirationBasedHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.StaticHappinessSupplier;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emerald Economy Phase 3b (docs/economy/design.md 10.2 to 10.4): citizen trade in real colonies, the game side of
 * {@link CitizenTrade}. For each real colony with an open Market hut, during the day: the day's wages from the
 * settlement's payroll (once a day), then batches of {@code CitizenTrade.PER_BATCH} adult citizens buying from the Market's racks
 * (the bought item leaves the rack) and sharing within families. A Market of level L runs L batches a minute
 * ({@code MarketHut.served(L)} = 8 L citizens a minute), each settlement at its own phase, so one tick carries at most
 * one batch per colony (design 10.2, 18.3: 8 citizens a tick). Once a minute the happiness modifier
 * {@link #HAPPINESS_ID} carries each citizen's purchasing power (factor 1 + 0.5 h). Never loads a chunk: a rack is
 * read only where its chunk is loaded. The cost of each batch is measured ({@link #costLine}).
 */
public final class CitizenTradeService
{
    public static final String HAPPINESS_ID = "colonynations_economy";
    public static final int HAPPINESS_WEIGHT = 2;
    /** design 10.2: the polling minute (and the happiness pass). */
    public static final int BATCH_TICKS = CitizenTrade.BATCH_TICKS;
    private static final int OFFSET = 37;
    /** D-E24: a fully paid worker earns one basket a day (PP 1 at today's prices). */
    public static final double WAGE_LEVEL = 1.0;
    /** The payroll deposit button's step, in emerald items. */
    public static final int DEPOSIT = 10;

    public static final TagKey<Item> CLOTHING = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "clothing"));
    public static final TagKey<Item> LUXURY = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "luxury"));

    /** Per settlement id: where the next batch starts among its adults (memory only). */
    private static final Map<String, Integer> cursor = new HashMap<>();
    /** GameTest: run a batch on the next tick for these settlement ids, whatever the time of day. */
    public static volatile Set<String> testNow;
    /** Measured cost (memory only): batches run, the last and the worst batch in nanoseconds, the worst tick. */
    private static long batches;
    private static long lastNanos;
    private static long maxNanos;
    private static long maxTickNanos;

    private CitizenTradeService()
    {
    }

    static void clear()
    {
        cursor.clear();
        testNow = null;
        batches = 0;
        lastNanos = 0;
        maxNanos = 0;
        maxTickNanos = 0;
    }

    /** For {@code /colonynations economy citizens}: batches, last, worst batch and worst tick in microseconds. */
    public static long[] cost()
    {
        return new long[] {batches, lastNanos / 1000, maxNanos / 1000, maxTickNanos / 1000};
    }

    /** Called each server tick by {@code NationsService}. */
    static void tick(final NationsService svc, final long ticks)
    {
        if (!EconomySettings.get().enabled())
        {
            return;
        }
        final Set<String> forced = testNow;
        testNow = null;
        final WorldState state = svc.state();
        // Cheap filter first, no allocation on most ticks: a settlement can only be due on its own slot tick.
        List<Settlement> due = null;
        for (final Settlement s : state.settlements.values())
        {
            if ((forced != null && forced.contains(s.id)) || CitizenTrade.slot(s.id, ticks))
            {
                if (due == null)
                {
                    due = new ArrayList<>();
                }
                due.add(s);
            }
        }
        final boolean minute = ticks % BATCH_TICKS == OFFSET || forced != null;
        if (due == null)
        {
            if (minute)
            {
                applyHappiness(svc);
            }
            return;
        }
        final long t0 = System.nanoTime();
        boolean ran = false;
        for (final Settlement s : due)
        {
            try
            {
                ran |= run(svc, s, forced != null && forced.contains(s.id), ticks);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("Colony Nations economy: citizen trade in {} failed", s.name, e);
            }
        }
        if (ran)
        {
            maxTickNanos = Math.max(maxTickNanos, System.nanoTime() - t0);
        }
        if (minute)
        {
            applyHappiness(svc);
        }
    }

    /** The colony's best built Market, or null. */
    static BuildingMarket market(final IColony colony)
    {
        BuildingMarket best = null;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b instanceof BuildingMarket m && m.getBuildingLevel() > 0 && (best == null || m.getBuildingLevel() > best.getBuildingLevel()))
            {
                best = m;
            }
        }
        return best;
    }

    /** Why a settlement's citizens do not trade, or null when they do. */
    static String closed(final WorldState state, final Content content, final Settlement s)
    {
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        return MarketHut.closedReason(content, n);
    }

    /** One batch for a settlement if it is due (or forced); true when a batch ran. */
    private static boolean run(final NationsService svc, final Settlement s, final boolean force, final long ticks)
    {
        final IColony colony = RealColonies.colony(s);
        if (colony == null || (!force && !colony.isDay()))
        {
            return false;
        }
        final WorldState state = svc.state();
        final Content content = svc.content();
        final BuildingMarket market = market(colony);
        if (market == null || closed(state, content, s) != null || (!force && !CitizenTrade.due(s.id, market.getBuildingLevel(), ticks)))
        {
            return false;
        }
        final long t0 = System.nanoTime();
        final long day = state.day;
        final Valuation table = Valuation.current();
        final EconomyRecord rec = MoneyLedger.record(state);
        final List<ICitizenData> adults = new ArrayList<>();
        final Set<String> present = new HashSet<>();
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            present.add(c.getUUID().toString());
            if (!c.isChild())
            {
                adults.add(c);
            }
        }
        CitizenTrade.forget(state, s, present, day);
        // The day's wages, once (design 10.2): an AI town funds its payroll from its purse first.
        if (rec.paydays.getOrDefault(s.id, -1L) < day)
        {
            rec.paydays.put(s.id, day);
            final List<String> workers = adults.stream().filter(c -> c.getJob() != null).map(c -> c.getUUID().toString()).toList();
            if (!s.playerOwned)
            {
                MoneyLedger.transferUpTo(state, Account.town(s.id), Account.payroll(s.id),
                    WAGE_LEVEL * CitizenTrade.basket(s, table) * workers.size(), Category.WAGES, day, null);
            }
            CitizenTrade.payday(state, s, workers, WAGE_LEVEL, table, day);
        }
        // One batch: the stalls as offers, then the next served(level) adults in turn.
        final Level level = colony.getWorld();
        final Map<Offer, int[]> slots = new IdentityHashMap<>();
        final Map<Offer, IItemHandlerModifiable> racks = new IdentityHashMap<>();
        final List<Offer> offers = new ArrayList<>();
        for (final BlockPos pos : market.getContainers())
        {
            if (!level.isLoaded(pos))
            {
                continue;
            }
            final BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof AbstractTileEntityRack rack))
            {
                continue;
            }
            final IItemHandlerModifiable inv = rack.getInventory();
            for (int i = 0; i < inv.getSlots(); i++)
            {
                final ItemStack st = inv.getStackInSlot(i);
                final Need need = need(st);
                if (need == null)
                {
                    continue;
                }
                final String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
                final double value = table.knows(id) ? table.item(id) : table.referencePrice(need.resource);
                final Offer o = new Offer(id, need, CitizenTrade.price(s, need, value), st.getCount());
                offers.add(o);
                slots.put(o, new int[] {i, st.getCount()});
                racks.put(o, inv);
            }
        }
        final int served = Math.min(adults.size(), CitizenTrade.PER_BATCH);
        final int start = adults.isEmpty() ? 0 : Math.floorMod(cursor.getOrDefault(s.id, 0), adults.size());
        final List<String> shoppers = new ArrayList<>();
        for (int k = 0; k < served; k++)
        {
            shoppers.add(adults.get((start + k) % adults.size()).getUUID().toString());
        }
        cursor.put(s.id, start + served);
        final Account seller = s.playerOwned ? Account.payroll(s.id) : Account.town(s.id);
        final List<CitizenTrade.Purchase> bought = CitizenTrade.batch(state, s, shoppers, offers, seller, table, day);
        for (final Offer o : offers)
        {
            final int[] slot = slots.get(o);
            final int sold = slot[1] - o.count;
            if (sold > 0)
            {
                racks.get(o).extractItem(slot[0], sold, false);
            }
        }
        // Sharing within families (design 10.4): partner and relatives, ordinary trait (Colony Relations friends: R-E27).
        final List<CitizenTrade.Link> links = new ArrayList<>();
        for (final ICitizenData r : adults)
        {
            for (final ICitizenData g : adults)
            {
                if (g != r && (g.isRelatedTo(r) || g.getPartner() == r))
                {
                    links.add(new CitizenTrade.Link(g.getUUID().toString(), r.getUUID().toString(), 1.0));
                }
            }
        }
        final PriceRulesDef rules = rules(state, content, s);
        final List<CitizenTrade.Gift> gifts = CitizenTrade.share(state, s, links, rules, table, day);
        if (!bought.isEmpty() || !gifts.isEmpty())
        {
            market.markDirty();
            svc.markDirty();
        }
        final long spent = System.nanoTime() - t0;
        batches++;
        lastNanos = spent;
        maxNanos = Math.max(maxNanos, spent);
        if (!bought.isEmpty())
        {
            final Nation n = s.nation == null ? null : state.nation(s.nation);
            final boolean barter = n != null && ExchangeModes.coinShare(state, content, s, day) < 0.5;
            for (final CitizenTrade.Purchase p : bought)
            {
                NeoForge.EVENT_BUS.post(new TradeCompletedEvent(seller.key(), Account.household(s.id, p.citizen()).key(), p.item(), p.price(), p.price(), barter));
            }
        }
        return true;
    }

    static PriceRulesDef rules(final WorldState state, final Content content, final Settlement s)
    {
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        return PriceFormula.rules(content, n == null ? null : ExchangeModes.of(content, n));
    }

    /** What need an item meets at a stall (D-E24): luxury tag, clothing tag, a digging tool or shears, food; else none. */
    public static Need need(final ItemStack st)
    {
        if (st.isEmpty() || st.is(Items.EMERALD))
        {
            return null;
        }
        if (st.is(LUXURY))
        {
            return Need.LUXURY;
        }
        if (st.is(CLOTHING))
        {
            return Need.CLOTHING;
        }
        if (st.getItem() instanceof DiggerItem || st.getItem() instanceof ShearsItem)
        {
            return Need.TOOLS;
        }
        if (st.has(DataComponents.FOOD))
        {
            return Need.FOOD;
        }
        return null;
    }

    /** Puts each citizen's purchasing-power factor on it in every real colony with a Market; neutral where none applies. */
    static void applyHappiness(final NationsService svc)
    {
        final WorldState state = svc.state();
        final EconomyRecord rec = MoneyLedger.record(state);
        for (final Settlement s : state.settlements.values())
        {
            final IColony colony = RealColonies.colony(s);
            if (colony == null)
            {
                continue;
            }
            final boolean trades = market(colony) != null && closed(state, svc.content(), s) == null;
            final PriceRulesDef rules = rules(state, svc.content(), s);
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                final CitizenTrade.State st = trades ? rec.citizens.get(CitizenTrade.key(s.id, c.getUUID().toString())) : null;
                setHappiness(c, CitizenTrade.happiness(st, rules));
            }
        }
    }

    static void setHappiness(final ICitizenData c, final double factor)
    {
        final IHappinessModifier m = c.getCitizenHappinessHandler().getModifier(HAPPINESS_ID);
        if (m == null && factor == 1.0)
        {
            return;
        }
        if (m != null && Math.abs(m.getFactor(c) - factor) < 1e-6)
        {
            return;
        }
        c.getCitizenHappinessHandler().addModifier(new ExpirationBasedHappinessModifier(HAPPINESS_ID, HAPPINESS_WEIGHT,
            new StaticHappinessSupplier(factor), 1));
        c.markDirty(20);
    }

    /** The factor a citizen carries now, or 1.0 (GameTests). */
    public static double factorOf(final ICitizenData c)
    {
        final IHappinessModifier m = c.getCitizenHappinessHandler().getModifier(HAPPINESS_ID);
        return m == null ? 1.0 : m.getFactor(c);
    }

    /** GameTest: one batch now for a settlement (and the happiness pass). */
    public static void runNow(final NationsService svc, final Settlement s)
    {
        run(svc, s, true, 0L);
        applyHappiness(svc);
    }

    /**
     * The Markets page's "Pay wages" button (design 10.2 "payroll deposit"): up to {@link #DEPOSIT} emerald items from
     * the player's inventory into a town's payroll; money that enters the abstract economy from the world.
     */
    static Component deposit(final NationsService svc, final ServerPlayer player, final Nation self, final String settlementId)
    {
        final WorldState state = svc.state();
        final Settlement s = state.settlement(settlementId);
        if (player == null || self == null || s == null || !self.id.equals(s.nation) || !s.playerOwned)
        {
            return Component.translatable("colonynations.market.payroll.refused").withStyle(ChatFormatting.RED);
        }
        final int n = Math.min(DEPOSIT, player.getInventory().countItem(Items.EMERALD));
        if (n <= 0 || !TradeService.take(player, Items.EMERALD, n))
        {
            return Component.translatable("colonynations.market.payroll.none").withStyle(ChatFormatting.RED);
        }
        MoneyLedger.credit(state, Account.payroll(s.id), n, Category.WAGES, state.day, "player_in");
        svc.markDirty();
        return Component.translatable("colonynations.market.payroll.paid", String.valueOf(n), s.name).withStyle(ChatFormatting.GREEN);
    }
}
