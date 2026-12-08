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
        // Phase 4a part 1 (design 11.1, 11.2, 6): coin taxes, coin wages and the simulated Mint, at today's prices.
        com.aexm.colonynations.economy.tax.Taxes.dawn(state, svc.content(), state.day);
        deliver(svc, state.day);
        for (final String f : r.writtenOff())
        {
            ColonyNations.LOGGER.info("Colony Nations economy: arrears of faction {} written off on day {}", f, state.day);
        }
        svc.markDirty();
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
