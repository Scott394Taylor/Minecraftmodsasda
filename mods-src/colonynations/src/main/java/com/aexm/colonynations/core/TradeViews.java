package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.trade.Contract;
import com.aexm.colonynations.trade.Contracts;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.trade.Prices;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Phase 4 parts of the Town Hall's Nations page (docs/13-phase-4.md "What a player sees"): the trade section of
 * a nation, a town's market ("market:&lt;town&gt;:&lt;lots&gt;"), its contract offers
 * ("contracts:&lt;town&gt;:&lt;lots&gt;"), the trade board ("board") and the cancel confirmation
 * ("confirmcancel:&lt;contract&gt;"). Server side; the client only lays the rows out.
 */
final class TradeViews
{
    private static final int MAX_TOWNS = 8;

    private final NationsService service;
    private final TradeService trade;

    TradeViews(final NationsService service)
    {
        this.service = service;
        this.trade = service.trade();
    }

    private WorldState state()
    {
        return service.state();
    }

    private Settlement home(final Nation self, final IColony colony)
    {
        final Settlement s = colony == null ? null : PlayerNations.find(state(), colony.getDimension().location().toString(), colony.getID());
        return s != null ? s : state().settlement(self.capital);
    }

    private static Component standing(final Standing s)
    {
        return Component.translatable(s.translationKey());
    }

    private static String lotsLabel(final int lots)
    {
        return "x" + lots;
    }

    private static int other(final int lots)
    {
        return lots == Market.LOT_CHOICES[0] ? Market.LOT_CHOICES[1] : Market.LOT_CHOICES[0];
    }

    // ------------------------------------------------------------------------------------------------ nation page

    void nationSection(final List<Row> rows, final ServerPlayer player, final Nation self, final Nation ai, final IColony colony)
    {
        if (!TradeService.enabled())
        {
            return;
        }
        final long day = state().day;
        rows.add(Row.line(Component.translatable("colonynations.gui.trade_header"), NationsViewPayload.HEADER));
        final Market.Terms terms = trade.terms(self, ai, day);
        if (terms.embargo() || terms.standing() == Standing.HOSTILE)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.trade_closed",
                Component.translatable(terms.embargo() ? Market.Refusal.EMBARGO.key : Market.Refusal.HOSTILE.key)), NationsViewPayload.WARN));
            return;
        }
        final Settlement home = home(self, colony);
        final boolean hostile = trade.hostileLand(self, ai);
        final List<Settlement> towns = new ArrayList<>();
        for (final String id : ai.settlements)
        {
            final Settlement t = trade.marketTown(id, player.getStringUUID(), self);
            if (t != null)
            {
                towns.add(t);
            }
        }
        towns.sort(Comparator.comparingDouble(t -> DiplomacyService.distance(home, t)));
        if (towns.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.trade_no_towns")));
        }
        for (final Settlement t : towns.subList(0, Math.min(MAX_TOWNS, towns.size())))
        {
            rows.add(new Row(Component.translatable("colonynations.gui.trade_town", t.name, Component.translatable("colonynations.tier." + t.tier.id()),
                String.valueOf(trade.caravanDays(home, t)), TradeService.percent(trade.caravanRisk(home, t, hostile))), "market:" + t.id + ":1",
                Component.translatable("colonynations.gui.market"), NationsViewPayload.PLAIN));
        }
        rows.add(Row.line(Component.translatable(Contracts.allowed(state(), service.content(), self.id, ai.id, day)
            ? "colonynations.gui.trade_contracts_open" : "colonynations.gui.trade_contracts_need")));
    }

    // ------------------------------------------------------------------------------------------------ market

    void market(final List<Row> rows, final ServerPlayer player, final Nation self, final IColony colony, final Settlement town, final int lots)
    {
        final WorldState state = state();
        final long day = state.day;
        final Nation ai = state.nation(town.nation);
        final Settlement home = home(self, colony);
        final Market.Terms terms = trade.terms(self, ai, day);
        final WarehouseStore store = trade.warehouse(colony);
        final Component money = TradeService.currencyName();

        rows.add(Row.line(Component.translatable(terms.tradeAgreement() ? "colonynations.gui.market_terms_agreement" : "colonynations.gui.market_terms",
            standing(terms.standing()), multiplier(terms))));
        rows.add(Row.line(Component.translatable("colonynations.gui.market_route", String.valueOf(trade.caravanDays(home, town)),
            TradeService.percent(trade.caravanRisk(home, town, trade.hostileLand(self, ai))))));
        rows.add(Row.line(Component.translatable("colonynations.gui.market_purse", DiplomacyService.fmt(Market.purse(town, day)), money)));
        if (terms.fair() < 1 - 1e-9)
        {
            final long pct = Math.round((1 - terms.fair()) * 100);
            rows.add(Row.line(Component.translatable("colonynations.gui.market_fair_today", String.valueOf(pct), String.valueOf(pct)),
                NationsViewPayload.GOOD));
        }
        else
        {
            final long next = com.aexm.colonynations.project.Projects.nextFair(state, service.content(), self.id, ai.id, day);
            if (next > 0)
            {
                rows.add(Row.line(Component.translatable("colonynations.gui.market_fair_next", String.valueOf(next))));
            }
        }
        if (terms.embargo() || terms.standing() == Standing.HOSTILE)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.trade_closed",
                Component.translatable(terms.embargo() ? Market.Refusal.EMBARGO.key : Market.Refusal.HOSTILE.key)), NationsViewPayload.WARN));
            back(rows, ai);
            return;
        }
        if (store == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_no_warehouse"), NationsViewPayload.WARN));
        }
        else
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_money", String.valueOf(player.getInventory().countItem(TradeService.currency())),
                String.valueOf(store.count(new ItemStack(TradeService.currency()))), money)));
        }
        rows.add(new Row(Component.translatable("colonynations.gui.market_lots", String.valueOf(lots)), "market:" + town.id + ":" + other(lots),
            Component.literal(lotsLabel(other(lots))), NationsViewPayload.PLAIN));

        rows.add(Row.line(Component.translatable("colonynations.gui.market_buy_header"), NationsViewPayload.HEADER));
        int shown = 0;
        for (final String id : trade.goods())
        {
            final TradeGoodDef g = service.content().tradeGoods.get(id);
            final Market.Quote q = Market.quoteBuy(g, id, town, terms, lots, day);
            if (q.ok() && store != null)
            {
                rows.add(Row.button(Component.translatable("colonynations.gui.market_buy_line", String.valueOf(q.items()), TradeService.itemName(g.item),
                    String.valueOf(q.total()), money, String.valueOf(Market.available(town, Resource.byId(g.resource)))),
                    "buy:" + town.id + ":" + id + ":" + lots, Component.translatable("colonynations.gui.buy")));
                shown++;
            }
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_nothing")));
        }

        rows.add(Row.line(Component.translatable("colonynations.gui.market_sell_header"), NationsViewPayload.HEADER));
        shown = 0;
        if (store != null)
        {
            for (final String id : trade.goods())
            {
                final TradeGoodDef g = service.content().tradeGoods.get(id);
                final int have = store.count(new ItemStack(TradeService.item(g.item)));
                final Market.Quote q = Market.quoteSell(g, id, town, terms, lots, day);
                if (have < q.items())
                {
                    continue;
                }
                rows.add(q.ok()
                    ? Row.button(Component.translatable("colonynations.gui.market_sell_line", String.valueOf(q.items()), TradeService.itemName(g.item),
                        String.valueOf(q.total()), money, String.valueOf(have)), "sell:" + town.id + ":" + id + ":" + lots,
                        Component.translatable("colonynations.gui.sell"))
                    : Row.line(Component.translatable("colonynations.gui.market_sell_refused", String.valueOf(q.items()), TradeService.itemName(g.item),
                        Component.translatable(q.refusal().key))));
                shown++;
            }
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_sell_nothing")));
        }
        barterSection(rows, self, ai, town, store, lots);
        if (Contracts.allowed(state, service.content(), self.id, ai.id, day))
        {
            rows.add(Row.button(Component.translatable("colonynations.gui.market_contracts"), "contracts:" + town.id + ":" + lots,
                Component.translatable("colonynations.gui.open")));
        }
        else
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.trade_contracts_need")));
        }
        rows.add(Row.button(Component.translatable("colonynations.gui.board_open"), "board", Component.translatable("colonynations.gui.open")));
        back(rows, ai);
    }

    /**
     * Emerald Economy Phase 2a part 2 (docs/economy/design.md 3.4, 8.2): when both factions' exchange modes barter, one
     * swap per good the town spares, for the good the player keeps most of beyond what the swap takes.
     */
    private void barterSection(final List<Row> rows, final Nation self, final Nation ai, final Settlement town, final WarehouseStore store,
                               final int lots)
    {
        if (!trade.barters(self, ai))
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.market_barter_header"), NationsViewPayload.HEADER));
        if (store == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_no_warehouse"), NationsViewPayload.WARN));
            return;
        }
        final com.aexm.colonynations.data.Content content = service.content();
        final List<com.aexm.colonynations.economy.barter.BarterOffers.Offer> offers = com.aexm.colonynations.economy.barter.BarterOffers.offers(content,
            com.aexm.colonynations.economy.barter.Valuation.of(content), com.aexm.colonynations.economy.barter.Barter.rules(content), town,
            trade.warehouseGoods(store), lots, trade.goods());
        if (offers.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_barter_nothing")));
            return;
        }
        for (final com.aexm.colonynations.economy.barter.BarterOffers.Offer o : offers)
        {
            rows.add(Row.button(Component.translatable("colonynations.gui.market_barter_line", String.valueOf(o.wantItems()), TradeService.itemName(o.wantItem()),
                String.valueOf(o.giveItems()), TradeService.itemName(o.giveItem())), "barter:" + town.id + ":" + o.want() + ":" + o.give() + ":" + lots,
                Component.translatable("colonynations.gui.barter")));
        }
    }

    /** "x1.10 (Neutral)" style multiplier text of the standing and agreement. */
    private static String multiplier(final Market.Terms terms)
    {
        double m = Prices.relationMultiplier(terms.standing());
        if (Double.isNaN(m))
        {
            return "-";
        }
        if (terms.tradeAgreement())
        {
            m *= 0.95;
        }
        if (terms.thirdParty())
        {
            m *= 1.15;
        }
        return String.format(java.util.Locale.ROOT, "%.2f", m);
    }

    private static void back(final List<Row> rows, final Nation ai)
    {
        if (ai != null)
        {
            rows.add(Row.button(Component.translatable("colonynations.gui.back_nation", DiplomacyService.name(ai)), "nation:" + ai.id,
                Component.translatable("colonynations.gui.back")));
        }
    }

    // ------------------------------------------------------------------------------------------------ contracts

    void contracts(final List<Row> rows, final ServerPlayer player, final Nation self, final IColony colony, final Settlement town, final int lots)
    {
        final WorldState state = state();
        final long day = state.day;
        final Nation ai = state.nation(town.nation);
        final Component money = TradeService.currencyName();
        rows.add(Row.line(Component.translatable("colonynations.gui.contracts_terms", String.valueOf(Contracts.DELIVERIES),
            String.valueOf(Contracts.INTERVAL_DAYS), String.valueOf(Contracts.MISSES_TO_BREAK), DiplomacyService.signed(Contracts.BREAK_TRUST),
            DiplomacyService.signed(Contracts.BREAK_OPINION))));
        if (!Contracts.allowed(state, service.content(), self.id, ai.id, day))
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.trade_contracts_need"), NationsViewPayload.WARN));
            back(rows, ai);
            return;
        }
        if (trade.warehouse(colony) == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_no_warehouse"), NationsViewPayload.WARN));
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.contracts_count", String.valueOf(Contracts.count(state, self.id, ai.id)),
            String.valueOf(Contracts.MAX_PER_NATION))));
        rows.add(new Row(Component.translatable("colonynations.gui.market_lots", String.valueOf(lots)), "contracts:" + town.id + ":" + other(lots),
            Component.literal(lotsLabel(other(lots))), NationsViewPayload.PLAIN));
        final Market.Terms terms = trade.terms(self, ai, day);
        final boolean room = Contracts.count(state, self.id, ai.id) < Contracts.MAX_PER_NATION;

        rows.add(Row.line(Component.translatable("colonynations.gui.contracts_buy_header", town.name), NationsViewPayload.HEADER));
        int shown = 0;
        for (final String id : trade.goods())
        {
            final TradeGoodDef g = service.content().tradeGoods.get(id);
            final Market.Quote q = Market.quoteBuy(g, id, town, terms, lots, day);
            if (q.ok())
            {
                final Component text = Component.translatable("colonynations.gui.contracts_buy_line", String.valueOf(q.items()), TradeService.itemName(g.item),
                    String.valueOf(q.total()), money, String.valueOf(Contracts.INTERVAL_DAYS));
                rows.add(room ? Row.button(text, "contract:" + town.id + ":buy:" + id + ":" + lots, Component.translatable("colonynations.gui.sign"))
                    : Row.line(text));
                shown++;
            }
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.market_nothing")));
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.contracts_sell_header", town.name), NationsViewPayload.HEADER));
        shown = 0;
        for (final String id : trade.goods())
        {
            final TradeGoodDef g = service.content().tradeGoods.get(id);
            final Market.Quote q = Market.quoteSell(g, id, town, terms, lots, day);
            if (q.ok())
            {
                final Component text = Component.translatable("colonynations.gui.contracts_sell_line", String.valueOf(q.items()), TradeService.itemName(g.item),
                    String.valueOf(q.total()), money, String.valueOf(Contracts.INTERVAL_DAYS));
                rows.add(room ? Row.button(text, "contract:" + town.id + ":sell:" + id + ":" + lots, Component.translatable("colonynations.gui.sign"))
                    : Row.line(text));
                shown++;
            }
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.contracts_sell_nothing")));
        }
        for (final Contract c : Contracts.of(state, self.id))
        {
            if (c.town.equals(town.id))
            {
                rows.add(contractRow(c, day));
            }
        }
        rows.add(Row.button(Component.translatable("colonynations.gui.market_back", town.name), "market:" + town.id + ":" + lots,
            Component.translatable("colonynations.gui.back")));
    }

    private Row contractRow(final Contract c, final long day)
    {
        final Component text = Component.translatable(c.kind == Contract.Kind.BUY ? "colonynations.gui.board_contract_buy" : "colonynations.gui.board_contract_sell",
            String.valueOf(c.items), TradeService.itemName(c.item), trade.townName(c.town), String.valueOf(c.price), TradeService.currencyName(),
            String.valueOf(c.done), String.valueOf(c.deliveries), String.valueOf(Math.max(0, c.nextDay - day)));
        return new Row(text, "confirmcancel:" + c.id, Component.translatable("colonynations.gui.cancel"),
            c.misses > 0 ? NationsViewPayload.WARN : NationsViewPayload.GOOD);
    }

    // ------------------------------------------------------------------------------------------------ board

    void board(final List<Row> rows, final Nation self)
    {
        final WorldState state = state();
        final long day = state.day;
        rows.add(Row.line(Component.translatable("colonynations.gui.board_caravans"), NationsViewPayload.HEADER));
        int shown = 0;
        for (final Caravan c : Caravans.of(state, self.id))
        {
            if (c.kind == Caravan.Kind.PAY)
            {
                continue;
            }
            final Component line;
            if (c.waitingSince >= 0)
            {
                line = Component.translatable("colonynations.gui.board_waiting", TradeService.cargo(c), trade.townName(c.town),
                    String.valueOf(Math.max(0, Caravans.WAIT_DAYS - (day - c.waitingSince))));
            }
            else
            {
                line = Component.translatable(c.kind == Caravan.Kind.BUY ? "colonynations.gui.board_incoming"
                        : c.kind == Caravan.Kind.FUND ? "colonynations.gui.board_fund" : "colonynations.gui.board_outgoing",
                    TradeService.cargo(c), trade.townName(c.town), String.valueOf(Math.max(0, c.arriveDay - day)), TradeService.percent(c.risk));
            }
            rows.add(Row.line(line, c.waitingSince >= 0 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            shown++;
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.board_no_caravans")));
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.board_contracts"), NationsViewPayload.HEADER));
        final List<Contract> contracts = Contracts.of(state, self.id);
        if (contracts.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.board_no_contracts")));
        }
        for (final Contract c : contracts)
        {
            rows.add(contractRow(c, day));
        }
    }

    void confirmCancel(final List<Row> rows, final Contract c)
    {
        rows.add(Row.line(Component.translatable("colonynations.gui.confirm_cancel", Component.translatable("colonynations.trade.contract_name",
            String.valueOf(c.items), TradeService.itemName(c.item), trade.townName(c.town)), DiplomacyService.signed(Contracts.BREAK_TRUST),
            DiplomacyService.signed(Contracts.BREAK_OPINION), String.valueOf(Contracts.BREAK_DAYS)), NationsViewPayload.WARN));
        rows.add(Row.button(Component.translatable("colonynations.gui.cancel_question"), "cancel:" + c.id,
            Component.translatable("colonynations.gui.cancel_it")));
        rows.add(Row.button(Component.translatable("colonynations.gui.keep_contract"), "board", Component.translatable("colonynations.gui.keep")));
    }

    static int lots(final String[] parts, final int index)
    {
        if (parts.length <= index)
        {
            return 1;
        }
        try
        {
            final int l = Integer.parseInt(parts[index]);
            return Market.validLots(l) ? l : 1;
        }
        catch (final NumberFormatException e)
        {
            return 1;
        }
    }

    static boolean enabled()
    {
        return TradeService.enabled() && NationsConfig.loaded();
    }
}
