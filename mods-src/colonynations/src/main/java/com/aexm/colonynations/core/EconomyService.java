package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.BankruptcyEvent;
import com.aexm.colonynations.api.event.TreasuryChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.IColony;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.Map;

/**
 * The Emerald Economy on the server (Factions module 06; docs/economy/design.md): pushes the config to the pure rules
 * each tick, runs the dawn step first in each new day, and posts {@link TreasuryChangedEvent} and
 * {@link BankruptcyEvent} for what the ledger recorded.
 */
public final class EconomyService
{
    private EconomyService()
    {
    }

    /** Ticks between counts of the player factions' physical treasuries (design 2.5). */
    public static final int COUNT_TICKS = 100;

    private static volatile TreasuryStorage storage = new WarehouseTreasury();

    /** Where player factions' emeralds live (spec 08's Treasury hut may replace the Warehouse default). */
    public static TreasuryStorage treasuryStorage()
    {
        return storage;
    }

    public static void setTreasuryStorage(final TreasuryStorage s)
    {
        storage = s == null ? new WarehouseTreasury() : s;
    }

    /** Each {@link #COUNT_TICKS} ticks: counts every player faction's treasury where its chunks are already loaded. */
    static void tick(final NationsService svc, final long ticks)
    {
        if (ticks % COUNT_TICKS == 0)
        {
            countNow(svc);
        }
        // Phase 4b part 1 (design 5.1, 20.11): emerald country read once, towns' richness sampled a slice a tick.
        EmeraldCountryService.tick(svc);
    }

    /**
     * Counts each player faction's emeralds in its capital colony's storage, only where every chunk is already loaded
     * (a count never loads one, Rule 5). A faction whose storage is not loaded keeps its last count. Returns how many
     * factions were counted.
     */
    public static int countNow(final NationsService svc)
    {
        final WorldState state = svc.state();
        final EconomyRecord rec = MoneyLedger.record(state);
        int counted = 0;
        for (final Nation n : state.nations.values())
        {
            if (n.isAi() || n.ended())
            {
                continue;
            }
            final Settlement cap = state.settlement(n.capital);
            final IColony colony = cap == null ? null : RealColonies.colony(cap);
            final ServerLevel level = cap == null ? null : svc.trade().level(cap.dimension);
            if (colony == null || level == null)
            {
                continue;
            }
            final int c = storage.count(level, colony);
            if (c >= 0)
            {
                final EconomyRecord.PlayerCount old = rec.counts.get(n.id);
                if (old == null || old.emeralds != c || old.day != state.day)
                {
                    svc.markDirty();
                }
                rec.counts.put(n.id, new EconomyRecord.PlayerCount(c, state.day, level.getGameTime()));
                counted++;
            }
        }
        rec.counts.keySet().removeIf(id -> state.nation(id) == null);
        return counted;
    }

    /** Each dawn, after the ledger's dawn step: emeralds paid to player factions leave as a PAY caravan to the capital. */
    static void deliver(final NationsService svc, final long day)
    {
        final WorldState state = svc.state();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (n.isAi() || n.ended() || n.ownerUuid == null)
            {
                continue;
            }
            final Settlement cap = state.settlement(n.capital);
            if (cap == null || cap.colonyId < 0 || state.economy == null || state.economy.payouts.getOrDefault(n.id, 0.0) < 1)
            {
                continue;
            }
            final int items = Dues.takePayout(state, n.id);
            final com.aexm.colonynations.trade.Caravan c = com.aexm.colonynations.trade.Caravans.send(state,
                com.aexm.colonynations.trade.Caravan.Kind.PAY, cap.id, n.id, n.id, cap.colonyId, cap.dimension, n.ownerUuid,
                svc.diplomacy().playerName(n.ownerUuid), 0, NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), 0, false, 1, day);
            com.aexm.colonynations.trade.Caravans.load(c, "currency",
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.EMERALD).toString(), items, 0);
            svc.diplomacy().tell(n.ownerUuid, Component.translatable("colonynations.economy.payout_sent", String.valueOf(items), cap.name)
                .withStyle(ChatFormatting.GREEN));
            svc.markDirty();
        }
    }

    /**
     * The player pays a due (design 2.5): whole emeralds from their inventory first, then from the faction's treasury
     * storage (this may load its chunks: it is a player action). Pays what is there, up to the due. Returns the status.
     */
    public static Component payDue(final NationsService svc, final ServerPlayer player, final Nation self, final String dueId)
    {
        final WorldState state = svc.state();
        final Due d = Dues.find(state, dueId);
        if (player == null || self == null || d == null || !d.faction.equals(self.id))
        {
            return Component.translatable("colonynations.economy.due.gone").withStyle(ChatFormatting.RED);
        }
        final int want = Dues.payable(d);
        final int carried = player.getInventory().countItem(Items.EMERALD);
        final int fromInventory = Math.min(carried, want);
        if (fromInventory > 0)
        {
            TradeService.take(player, Items.EMERALD, fromInventory);
        }
        int paid = fromInventory;
        if (paid < want)
        {
            final Settlement cap = state.settlement(self.capital);
            final IColony colony = cap == null ? null : RealColonies.colony(cap);
            final ServerLevel level = cap == null ? null : svc.trade().level(cap.dimension);
            if (colony != null && level != null)
            {
                paid += storage.take(level, colony, want - paid);
            }
        }
        if (paid <= 0)
        {
            return Component.translatable("colonynations.economy.due.none", String.valueOf(want)).withStyle(ChatFormatting.RED);
        }
        final String category = d.category;
        Dues.settle(state, d, paid, state.day);
        svc.markDirty();
        countNow(svc);
        return Component.translatable("colonynations.economy.due.paid", String.valueOf(paid), String.valueOf(want),
            Component.translatable("colonynations.economy.category." + category)).withStyle(paid < want ? ChatFormatting.GOLD : ChatFormatting.GREEN);
    }

    /** Phase 4a part 2 (design 6, 20.9): the Coin Mint's raw ore, the item tag {@code colonynations:mint_ore}. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> MINT_ORE = net.minecraft.tags.TagKey.create(
        net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "mint_ore"));

    /** Why the faction cannot mint, or null when it can (design 6: a player faction whose government strikes coin). */
    public static String mintRefusal(final com.aexm.colonynations.data.Content content, final Nation self)
    {
        if (!EconomySettings.get().enabled() || !com.aexm.colonynations.economy.tax.Taxes.active)
        {
            return "off";
        }
        return self == null || self.isAi() || !com.aexm.colonynations.economy.mode.ExchangeModes.of(content, self).mint ? "no_mint" : null;
    }

    /** Today's mint cap of a faction: price rules, the {@code mint} institution and the Treasury and Mint (spec 08). */
    public static double mintCap(final com.aexm.colonynations.data.Content content, final Nation self)
    {
        final com.aexm.colonynations.data.PriceRulesDef rules = com.aexm.colonynations.economy.market.PriceFormula.rules(content,
            com.aexm.colonynations.economy.mode.ExchangeModes.of(content, self));
        return com.aexm.colonynations.economy.tax.Taxes.mintCap(rules,
            com.aexm.colonynations.government.Institutions.has(content, self, com.aexm.colonynations.economy.tax.Taxes.MINT),
            com.aexm.colonynations.economy.tax.Taxes.capital(self, com.aexm.colonynations.economy.tax.Taxes.CAPITAL_MINT_CAP));
    }

    /**
     * The player's Coin Mint (design 6, 20.9): raw ore from the player's inventory becomes emeralds, booked to the faction
     * (MINTED) and delivered to its treasury as items at dawn (design 2.5), up to today's cap. Returns the status.
     */
    public static Component mint(final NationsService svc, final ServerPlayer player, final Nation self)
    {
        final WorldState state = svc.state();
        final String why = mintRefusal(svc.content(), self);
        if (player == null || why != null)
        {
            return Component.translatable("colonynations.economy.mint." + (why == null ? "no_mint" : why)).withStyle(ChatFormatting.RED);
        }
        final EconomyRecord rec = MoneyLedger.record(state);
        final long day = state.day;
        final double cap = mintCap(svc.content(), self);
        final double left = com.aexm.colonynations.economy.mint.CoinMint.left(rec, self.id, cap, day);
        if (left <= 0)
        {
            return Component.translatable("colonynations.economy.mint.full", fmt2(cap)).withStyle(ChatFormatting.GOLD);
        }
        final Map<String, Integer> carried = new java.util.LinkedHashMap<>();
        final Map<String, net.minecraft.world.item.Item> byId = new java.util.HashMap<>();
        final net.minecraft.world.entity.player.Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++)
        {
            final net.minecraft.world.item.ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(MINT_ORE))
            {
                final String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
                carried.merge(id, st.getCount(), Integer::sum);
                byId.put(id, st.getItem());
            }
        }
        final com.aexm.colonynations.data.PriceRulesDef rules = com.aexm.colonynations.economy.market.PriceFormula.rules(svc.content(),
            com.aexm.colonynations.economy.mode.ExchangeModes.of(svc.content(), self));
        final List<com.aexm.colonynations.economy.mint.CoinMint.Lot> lots = com.aexm.colonynations.economy.mint.CoinMint.lots(rules,
            com.aexm.colonynations.economy.barter.Valuation.current(), List.copyOf(carried.entrySet()));
        if (lots.isEmpty())
        {
            return Component.translatable("colonynations.economy.mint.no_ore").withStyle(ChatFormatting.GRAY);
        }
        final com.aexm.colonynations.economy.mint.CoinMint.Plan plan = com.aexm.colonynations.economy.mint.CoinMint.plan(lots, left);
        if (plan.items() <= 0 || plan.minted() <= 0)
        {
            // what is left of today's cap is worth less than one item: no ore is used up for nothing
            return Component.translatable("colonynations.economy.mint.full", fmt2(cap)).withStyle(ChatFormatting.GOLD);
        }
        int used = 0;
        double minted = 0;
        for (int i = 0; i < lots.size(); i++)
        {
            final int n = plan.take()[i];
            if (n > 0 && TradeService.take(player, byId.get(lots.get(i).item()), n))
            {
                used += n;
                minted += n * lots.get(i).perItem();
            }
        }
        minted = com.aexm.colonynations.util.MathUtil.round2(minted);
        if (used <= 0 || minted <= 0 || MoneyLedger.credit(state, com.aexm.colonynations.economy.treasury.Account.faction(self.id), minted,
            com.aexm.colonynations.economy.treasury.Category.MINTED, day, "coin mint") != MoneyLedger.Result.OK)
        {
            return Component.translatable("colonynations.economy.mint.no_ore").withStyle(ChatFormatting.GRAY);
        }
        com.aexm.colonynations.economy.mint.CoinMint.record(rec, self.id, minted, day);
        svc.markDirty();
        return Component.translatable("colonynations.economy.mint.done", fmt2(minted), String.valueOf(used)).withStyle(ChatFormatting.GREEN);
    }

    private static String fmt2(final double v)
    {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    /** Each tick, before anything moves money: the config's settings for the pure rules. */
    static void applySettings()
    {
        EconomySettings.set(NationsConfig.economySettings());
    }

    /** First thing each dawn (design 2.7 and 4.3). */
    static void onNewDay(final NationsService svc)
    {
        final WorldState state = svc.state();
        final EconomyDay.Result r = EconomyDay.dawn(state, state.day);
        // Phase 2a (design 7.4): reforms start a change of exchange mode.
        for (final String f : com.aexm.colonynations.economy.mode.ExchangeModes.dawn(state, svc.content(), state.day))
        {
            ColonyNations.LOGGER.info("Colony Nations economy: faction {} changes its exchange mode from day {}", f, state.day);
        }
        // Phase 2b (design 9.1, 9.2): each town's prices, history and spikes.
        for (final com.aexm.colonynations.economy.market.MarketDay.Spike sp
            : com.aexm.colonynations.economy.market.MarketDay.dawn(state, svc.content(), state.day))
        {
            NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.PriceSpikeEvent(sp.settlement(), sp.resource(), sp.mean(), sp.price()));
        }
        // Phase 4b part 1 (design 5.2, 20.11): AI towns mine emeralds into their purses before taxes take their share.
        EmeraldCountryService.applySettings();
        com.aexm.colonynations.economy.geo.EmeraldCountry.dawn(state, svc.content(), state.day);
        // Phase 4a part 1 (design 11.1, 11.2, 6): coin taxes, coin wages and the simulated Mint, at today's prices.
        // Part 2 (design 20.9): player colonies' taxes, unless War 'N Taxes taxes them (D-E7).
        com.aexm.colonynations.economy.tax.Taxes.playerTaxes = !warNTaxes();
        com.aexm.colonynations.economy.tax.Taxes.dawn(state, svc.content(), state.day);
        // Phase 4b part 5 (design 11.1, 12, 20.15): taxes in kind and labour into the capital's storehouse, the ration
        // issue of rations and redistribution governments, and their towns' adequacy (after MarketDay's morale term).
        com.aexm.colonynations.economy.tax.Storehouse.active = !NationsConfig.loaded() || NationsConfig.ECONOMY_STOREHOUSE.get();
        com.aexm.colonynations.economy.tax.Storehouse.dawn(state, svc.content(), state.day);
        // Phase 4b part 3 (design 5.3, 20.13): emerald-poor factions for today's AI choices, R_near measured again.
        EmeraldCountryService.politicsDawn(svc);
        deliver(svc, state.day);
        for (final String f : r.writtenOff())
        {
            ColonyNations.LOGGER.info("Colony Nations economy: arrears of faction {} written off on day {}", f, state.day);
        }
        svc.markDirty();
    }

    /** Whether War 'N Taxes is installed (it taxes player colonies itself, design 19, D-E7). */
    public static boolean warNTaxes()
    {
        return net.neoforged.fml.ModList.get() != null && net.neoforged.fml.ModList.get().isLoaded(com.aexm.colonynations.war.WarAddons.WAR_N_TAXES);
    }

    /** Each tick, after the day's work: one TreasuryChangedEvent per faction whose funds moved, and new bankruptcies. */
    static void postEvents(final NationsService svc)
    {
        final WorldState state = svc.state();
        final EconomyRecord rec = state.economy;
        if (rec == null || (rec.changed.isEmpty() && rec.notices.isEmpty()))
        {
            return;
        }
        final long day = state.day;
        final List<Map.Entry<String, double[]>> changed = List.copyOf(rec.changed.entrySet());
        rec.changed.clear();
        for (final Map.Entry<String, double[]> e : changed)
        {
            final Nation n = state.nation(e.getKey());
            if (n != null && Math.abs(e.getValue()[0]) > 1e-9)
            {
                NeoForge.EVENT_BUS.post(new TreasuryChangedEvent(n.id, Math.round(e.getValue()[0] * 100.0) / 100.0, Treasury.funds(state, n, day)));
            }
        }
        final List<Bankruptcy.Notice> notices = List.copyOf(rec.notices);
        rec.notices.clear();
        for (final Bankruptcy.Notice b : notices)
        {
            ColonyNations.LOGGER.info("Colony Nations economy: faction {} is bankrupt on day {} (short {}, owes {})", b.faction(), b.day(),
                b.shortfall(), b.arrears());
            NeoForge.EVENT_BUS.post(new BankruptcyEvent(b.faction(), b.shortfall(), b.arrears()));
        }
        svc.markDirty();
    }

    /** For /colonynations and the API: the record, created if missing. */
    static EconomyRecord record(final NationsService svc)
    {
        return MoneyLedger.record(svc.state());
    }
}
