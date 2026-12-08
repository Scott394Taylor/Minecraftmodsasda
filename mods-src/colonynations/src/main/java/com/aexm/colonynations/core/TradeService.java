package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.trade.Contract;
import com.aexm.colonynations.trade.Contracts;
import com.aexm.colonynations.trade.Market;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Phase 4 trade on the server (spec B4; docs/13-phase-4.md): spot trade at the Town Hall's Nations page (goods
 * travel by caravan to or from the colony's warehouse) and in person (goods change hands at once), contracts, and
 * the caravans' daily arrivals. The rules are pure Java in {@code trade/}; this class moves items.
 */
public final class TradeService
{
    private final NationsService service;
    private final DiplomacyService diplomacy;
    private final SplittableRandom rng = new SplittableRandom(System.nanoTime());

    TradeService(final NationsService service, final DiplomacyService diplomacy)
    {
        this.service = service;
        this.diplomacy = diplomacy;
    }

    public static boolean enabled()
    {
        return DiplomacyService.enabled() && NationsConfig.TRADE.get();
    }

    private static boolean currencyWarned;

    /**
     * The currency item. With the Emerald Economy on (spec 06 "currency is always the emerald", design 3.2, D-E2) it is
     * the emerald; the old keys useTradePostCoins and currencyItem are then ignored, which is logged once. Off: Trade
     * Post's coin when configured and present, else currencyItem, else emerald (as before).
     */
    public static Item currency()
    {
        if (com.aexm.colonynations.economy.EconomySettings.get().enabled())
        {
            if (!currencyWarned && NationsConfig.loaded() && legacyCurrency() != Items.EMERALD)
            {
                currencyWarned = true;
                com.aexm.colonynations.ColonyNations.LOGGER.info("Colony Nations: the Emerald Economy is on, so the currency is the emerald; "
                    + "trade.useTradePostCoins and trade.currencyItem are ignored");
            }
            return Items.EMERALD;
        }
        return legacyCurrency();
    }

    private static Item legacyCurrency()
    {
        if (NationsConfig.loaded() && NationsConfig.USE_TRADE_POST_COINS.get())
        {
            final Item coin = item(NationsConfig.TRADE_POST_COIN.get());
            if (coin != Items.AIR)
            {
                return coin;
            }
        }
        final Item it = NationsConfig.loaded() ? item(NationsConfig.CURRENCY.get()) : Items.AIR;
        return it == Items.AIR ? Items.EMERALD : it;
    }

    static Item item(final String id)
    {
        final ResourceLocation rl = id == null || id.isEmpty() ? null : ResourceLocation.tryParse(id);
        return rl == null || !BuiltInRegistries.ITEM.containsKey(rl) ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
    }

    static Component itemName(final String id)
    {
        final Item it = item(id);
        return it == Items.AIR ? Component.literal(String.valueOf(id)) : new ItemStack(it).getHoverName();
    }

    static Component currencyName()
    {
        return new ItemStack(currency()).getHoverName();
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

    private static int cap()
    {
        return NationsConfig.LEDGER_SIZE.get();
    }

    // ------------------------------------------------------------------------------------------------ terms and goods

    /** Price terms between a player nation and an AI nation (the standing shown on the nation page). */
    public Market.Terms terms(final Nation self, final Nation ai, final long day)
    {
        final Diplomacy.View v = Diplomacy.view(state(), self, ai, day);
        final Relation r = state().relation(self.id, ai.id);
        // Government Phase 5: no trade with a faction one is at war with (it counts as an embargo).
        // Government Phase 7 part 3c (design section 27): nor with a Shogunate's closed ports without a trade agreement.
        final boolean agreement = Treaties.covers(state(), content(), self.id, ai.id, Contracts.TREATY, day);
        return new Market.Terms(v.standing(), agreement, thirdParty(self, ai, day),
            r != null && r.embargo || com.aexm.colonynations.war.Wars.atWar(state(), self.id, ai.id)
                || com.aexm.colonynations.government.Institutions.portsClosed(content(), ai, agreement),
            Projects.fair(state(), content(), self.id, ai.id, day)
                * com.aexm.colonynations.overhaul.diplomacy.Alliances.tradeFactor(state(), self.id, ai.id, day)
                // spec 10 Phase 6 part 3 (overhaul design 9.7): envoys lower a minor faction's prices
                * com.aexm.colonynations.overhaul.order.MinorEnvoys.tradeFactor(state(), content(), self.id, ai.id)).withTrade(tradeBonus(self))
            .withOwn(com.aexm.colonynations.overhaul.order.MinorEnvoys.ownResource(state(), content(), self.id, ai.id));
    }

    /**
     * Emerald Economy Phase 4a part 3 (docs/economy/design.md 20.10): the trade income bonus of a player faction's capital
     * Exchange (spec 08, {@code GovState.capital} "trade", 0.04 x L x s) on what it sells; 0 with the economy off.
     */
    static double tradeBonus(final Nation self)
    {
        return com.aexm.colonynations.economy.EconomySettings.get().enabled() && self != null && !self.isAi()
            ? com.aexm.colonynations.economy.tax.Taxes.capital(self, com.aexm.colonynations.economy.tax.Taxes.CAPITAL_TRADE) : 0;
    }

    /** Price terms in person: what this town thinks of the player, with the treaties and embargoes of the player's nations. */
    public Market.Terms personTerms(final ServerPlayer player, final Settlement town, final long day)
    {
        final WorldState state = state();
        final Reputation rep = Reputations.get(state, town, player.getStringUUID(), player.getGameProfile().getName(), day);
        final Standing standing = Reputations.standing(state, rep, day);
        final Nation ai = state.nation(town.nation);
        boolean agreement = false;
        boolean embargo = false;
        boolean third = false;
        double fair = 1;
        String own = null;
        if (ai != null)
        {
            for (final Nation mine : Diplomacy.nationsOf(state, player.getStringUUID()))
            {
                agreement |= Treaties.covers(state, content(), mine.id, ai.id, Contracts.TREATY, day);
                final Relation r = state.relation(mine.id, ai.id);
                embargo |= r != null && r.embargo || com.aexm.colonynations.war.Wars.atWar(state, mine.id, ai.id);
                third |= thirdParty(mine, ai, day);
                // spec 10 Phase 5 part 3b: an economic alliance lowers prices by 5 % a level (overhaul design 8.12)
                fair = Math.min(fair, Projects.fair(state, content(), mine.id, ai.id, day)
                    * com.aexm.colonynations.overhaul.diplomacy.Alliances.tradeFactor(state, mine.id, ai.id, day)
                    // spec 10 Phase 6 part 3 (overhaul design 9.7): envoys lower a minor faction's prices
                    * com.aexm.colonynations.overhaul.order.MinorEnvoys.tradeFactor(state, content(), mine.id, ai.id));
                if (own == null)
                {
                    own = com.aexm.colonynations.overhaul.order.MinorEnvoys.ownResource(state, content(), mine.id, ai.id);
                }
            }
        }
        // Government Phase 7 part 3c: a Shogunate's closed ports open only to a holder of a trade agreement.
        embargo |= com.aexm.colonynations.government.Institutions.portsClosed(content(), ai, agreement);
        double bonus = 0;
        for (final Nation mine : Diplomacy.nationsOf(state, player.getStringUUID()))
        {
            bonus = Math.max(bonus, tradeBonus(mine));
        }
        return new Market.Terms(standing, agreement, third, embargo, fair).withTrade(bonus).withOwn(own);
    }

    /**
     * Emerald Economy Phase 4a part 3 (docs/economy/design.md 7.3, 20.10; spec 06 open decision "Can players sell to AI
     * markets directly? Default: yes at Friendly standing or better"): why this player may not trade in person at the
     * town's market, or null. With the economy on, a town whose government lets no citizen trade with foreigners
     * ({@code foreignCitizenTrade} false: Sapa Empire, Shogunate) trades only state to state, and selling needs Friendly.
     */
    public String personRefusal(final ServerPlayer player, final Settlement town, final boolean buy, final Market.Terms terms)
    {
        if (!com.aexm.colonynations.economy.EconomySettings.get().enabled())
        {
            return null;
        }
        final Nation ai = state().nation(town.nation);
        if (ai != null && !town.playerOwned)
        {
            for (final Nation mine : Diplomacy.nationsOf(state(), player.getStringUUID()))
            {
                if (!com.aexm.colonynations.economy.mode.ExchangeModes.citizensTrade(content(), ai, mine))
                {
                    return "colonynations.trade.refusal.state_only";
                }
            }
        }
        return !buy && !terms.standing().atLeast(Standing.FRIENDLY) ? "colonynations.trade.refusal.sell_friendly" : null;
    }

    /** Spec B4: dealing with a rival's partner costs 15 % more (the buyer has a treaty with a nation this one embargoes). */
    boolean thirdParty(final Nation self, final Nation ai, final long day)
    {
        for (final Relation r : state().relations.values())
        {
            if (!r.embargo || !(r.a.equals(ai.id) || r.b.equals(ai.id)))
            {
                continue;
            }
            final String target = r.other(ai.id);
            if (!target.equals(self.id) && !Treaties.between(state(), self.id, target, day).isEmpty())
            {
                return true;
            }
        }
        return false;
    }

    /** Trade goods in a stable order: by resource, then price. */
    public List<String> goods()
    {
        final List<String> ids = new ArrayList<>(content().tradeGoods.keySet());
        ids.removeIf(id -> item(content().tradeGoods.get(id).item) == Items.AIR || Resource.byId(content().tradeGoods.get(id).resource) == null);
        ids.sort(Comparator.comparingInt((String id) -> Resource.byId(content().tradeGoods.get(id).resource).ordinal())
            .thenComparingDouble(id -> content().tradeGoods.get(id).basePrice).thenComparing(id -> id));
        return ids;
    }

    /** A town of an AI nation the player knows (met), with a market (not a ruin, people living there); else null. */
    Settlement marketTown(final String id, final String uuid, final Nation self)
    {
        final Settlement t = state().settlement(id);
        if (t == null || t.playerOwned || t.state == SettlementState.RUIN || t.population <= 0)
        {
            return null;
        }
        final Nation ai = state().nation(t.nation);
        if (ai == null || !ai.isAi() || Diplomacy.insight(ai, diplomacy.insightHolder(uuid, self, ai)) < Diplomacy.MET)
        {
            return null;
        }
        return t;
    }

    boolean hostileLand(final Nation self, final Nation ai)
    {
        return !Diplomacy.view(state(), self, ai, day()).standing().atLeast(Standing.COLD);
    }

    public int caravanDays(final Settlement home, final Settlement town)
    {
        return Caravans.days(DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), routeOf(home, town));
    }

    double caravanRisk(final Settlement home, final Settlement town, final boolean hostile)
    {
        return Caravans.risk(DiplomacyService.distance(home, town), NationsConfig.CARAVAN_RISK_PER_1000.get(), routeOf(home, town), hostile);
    }

    /**
     * Phase 5: what finished joint projects (trade road, bridge) do to caravans between two nations; territory Phase 4:
     * a shared border makes them safer (spec 03 section 4.1 "adjacency makes trade cheaper").
     */
    Caravans.Route route(final Nation self, final Nation ai)
    {
        return self == null || ai == null ? Caravans.Route.PLAIN
            : service.territory().borderRoute(self.id, ai.id, Projects.route(state(), content(), self.id, ai.id));
    }

    Caravans.Route routeOf(final Settlement home, final Settlement town)
    {
        return home == null || town == null || home.nation == null || town.nation == null ? Caravans.Route.PLAIN
            : service.territory().borderRoute(home.nation, town.nation, Projects.route(state(), content(), home.nation, town.nation));
    }

    // ------------------------------------------------------------------------------------------------ colonies

    ServerLevel level(final String dimension)
    {
        final ResourceLocation rl = ResourceLocation.tryParse(dimension == null ? "" : dimension);
        return rl == null ? null : service.server().getLevel(ResourceKey.create(Registries.DIMENSION, rl));
    }

    static IColony colony(final int colonyId, final String dimension)
    {
        final ResourceLocation rl = ResourceLocation.tryParse(dimension == null ? "" : dimension);
        return rl == null ? null : IColonyManager.getInstance().getColonyByDimension(colonyId, ResourceKey.create(Registries.DIMENSION, rl));
    }

    public WarehouseStore warehouse(final IColony colony)
    {
        return colony == null ? null : WarehouseStore.of(colony, level(colony.getDimension().location().toString()));
    }

    /** The player-owned settlement record of a colony (where its caravans come and go), else the nation's capital. */
    Settlement home(final Nation self, final int colonyId, final String dimension)
    {
        final Settlement s = PlayerNations.find(state(), dimension, colonyId);
        return s != null ? s : state().settlement(self.capital);
    }

    // ------------------------------------------------------------------------------------------------ Town Hall actions

    public static boolean isAction(final String action)
    {
        return action.startsWith("buy:") || action.startsWith("sell:") || action.startsWith("contract:") || action.startsWith("cancel:")
            || action.startsWith("barter:");
    }

    /** The page to show after a trade action. */
    String pageAfter(final String action, final int lots)
    {
        final String[] p = action.split(":");
        return switch (p[0])
        {
            case "buy", "sell", "barter" -> p.length > 1 ? "market:" + p[1] + ":" + lots : "board";
            case "contract" -> p.length > 1 ? "contracts:" + p[1] + ":" + lots : "board";
            default -> "board";
        };
    }

    static int lotsOf(final String action)
    {
        final String[] p = action.split(":");
        final int lots = parse(p[p.length - 1]);
        return Market.validLots(lots) ? lots : 1;
    }

    /**
     * A trade action from the Town Hall of {@code colony} (checked by the caller: the player is its owner or an
     * officer, the colony is the nation's). Actions: buy:&lt;town&gt;:&lt;good&gt;:&lt;lots&gt;,
     * sell:&lt;town&gt;:&lt;good&gt;:&lt;lots&gt;, contract:&lt;town&gt;:&lt;buy|sell&gt;:&lt;good&gt;:&lt;lots&gt;,
     * cancel:&lt;contract&gt;. Returns the status line.
     */
    public Component act(final ServerPlayer player, final Nation self, final IColony colony, final String action)
    {
        if (!enabled())
        {
            return error("colonynations.trade.disabled");
        }
        final String[] p = action.split(":");
        final String uuid = player.getStringUUID();
        final long day = day();
        final String dimension = colony.getDimension().location().toString();
        final Settlement home = home(self, colony.getID(), dimension);
        switch (p[0])
        {
            case "buy", "sell" -> {
                final Settlement town = p.length > 3 ? marketTown(p[1], uuid, self) : null;
                final TradeGoodDef good = p.length > 3 ? content().tradeGoods.get(p[2]) : null;
                final int lots = p.length > 3 ? parse(p[3]) : -1;
                if (town == null || good == null || !Market.validLots(lots) || item(good.item) == Items.AIR)
                {
                    return error("colonynations.trade.unknown");
                }
                final Nation ai = state().nation(town.nation);
                final WarehouseStore store = warehouse(colony);
                if (store == null)
                {
                    return error("colonynations.trade.no_warehouse");
                }
                final Market.Terms terms = terms(self, ai, day);
                return p[0].equals("buy") ? buyRemote(player, self, ai, home, town, colony, store, good, p[2], lots, terms)
                    : sellRemote(player, self, ai, home, town, colony, store, good, p[2], lots, terms);
            }
            case "barter" -> {
                // Emerald Economy Phase 2a part 2 (docs/economy/design.md 3.4, 8.2): barter:<town>:<want>:<give>:<lots>
                final Settlement town = p.length > 4 ? marketTown(p[1], uuid, self) : null;
                final int lots = p.length > 4 ? parse(p[4]) : -1;
                if (town == null || !Market.validLots(lots))
                {
                    return error("colonynations.trade.unknown");
                }
                final WarehouseStore store = warehouse(colony);
                if (store == null)
                {
                    return error("colonynations.trade.no_warehouse");
                }
                return barter(player, self, state().nation(town.nation), home, town, colony, store, p[2], p[3], lots);
            }
            case "contract" -> {
                final Settlement town = p.length > 4 ? marketTown(p[1], uuid, self) : null;
                final Contract.Kind kind = p.length > 4 ? (p[2].equals("buy") ? Contract.Kind.BUY : p[2].equals("sell") ? Contract.Kind.SELL : null) : null;
                final TradeGoodDef good = p.length > 4 ? content().tradeGoods.get(p[3]) : null;
                final int lots = p.length > 4 ? parse(p[4]) : -1;
                if (town == null || kind == null || good == null || !Market.validLots(lots) || item(good.item) == Items.AIR)
                {
                    return error("colonynations.trade.unknown");
                }
                if (warehouse(colony) == null)
                {
                    return error("colonynations.trade.no_warehouse");
                }
                final Nation ai = state().nation(town.nation);
                final Market.Terms terms = terms(self, ai, day);
                final Market.Quote q = kind == Contract.Kind.BUY ? Market.quoteBuy(good, p[3], town, terms, lots, day)
                    : Market.quoteSell(good, p[3], town, terms, lots, day);
                final String refusal = Contracts.refusal(state(), content(), self.id, ai.id, q, day);
                if (refusal != null)
                {
                    return error(refusal);
                }
                final Contract c = Contracts.sign(state(), kind, q, good.item, self.id, ai.id, town.id, colony.getID(), dimension, uuid,
                    player.getGameProfile().getName(), day, cap());
                Diplomacy.learn(ai, uuid, Diplomacy.DEALT);
                service.markDirty();
                return Component.translatable(kind == Contract.Kind.BUY ? "colonynations.trade.contract_buy" : "colonynations.trade.contract_sell",
                    String.valueOf(c.items), itemName(c.item), town.name, String.valueOf(c.price), currencyName(), String.valueOf(c.intervalDays),
                    String.valueOf(c.deliveries)).withStyle(ChatFormatting.GREEN);
            }
            case "cancel" -> {
                final Contract c = p.length > 1 ? Contracts.find(state(), p[1]) : null;
                if (c == null || !c.playerNation.equals(self.id))
                {
                    return error("colonynations.trade.contract_gone");
                }
                Contracts.cancel(state(), c, day, cap());
                service.markDirty();
                return Component.translatable("colonynations.trade.contract_cancelled", String.valueOf(c.items), itemName(c.item), townName(c.town),
                    DiplomacyService.signed(Contracts.BREAK_TRUST), DiplomacyService.signed(Contracts.BREAK_OPINION)).withStyle(ChatFormatting.RED);
            }
            default -> {
                return error("colonynations.trade.unknown");
            }
        }
    }

    private Component buyRemote(final ServerPlayer player, final Nation self, final Nation ai, final Settlement home, final Settlement town,
                                final IColony colony, final WarehouseStore store, final TradeGoodDef good, final String goodId, final int lots,
                                final Market.Terms terms)
    {
        final long day = day();
        final Market.Quote q = Market.quoteBuy(good, goodId, town, terms, lots, day);
        if (!q.ok())
        {
            return error(q.refusal().key);
        }
        if (!pay(player, store, q.total()))
        {
            return error("colonynations.trade.cannot_pay", String.valueOf(q.total()), currencyName());
        }
        Market.sold(state(), town, good, q, day);
        final String dimension = colony.getDimension().location().toString();
        Caravan c = Caravans.joinable(state(), Caravan.Kind.BUY, town.id, self.id, colony.getID(), day);
        if (c == null)
        {
            c = Caravans.send(state(), Caravan.Kind.BUY, town.id, ai.id, self.id, colony.getID(), dimension, player.getStringUUID(),
                player.getGameProfile().getName(), DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(),
                NationsConfig.CARAVAN_RISK_PER_1000.get(), route(self, ai), hostileLand(self, ai), rng.nextDouble(), day);
        }
        Caravans.load(c, goodId, good.item, q.items(), q.units());
        c.value += q.total();
        state().log(new LedgerEntry(day, self.id, ai.id, "colonynations.ledger.trade_bought", List.of(String.valueOf(q.items()), Ledger.item(good.item),
            Ledger.town(town.id), String.valueOf(q.total()), String.valueOf(c.arriveDay - day))), cap());
        Market.recordTrade(state().relationOrCreate(self.id, ai.id), q.total(), day);
        Diplomacy.learn(ai, player.getStringUUID(), Diplomacy.DEALT);
        service.markDirty();
        return Component.translatable("colonynations.trade.bought", String.valueOf(q.items()), itemName(good.item), String.valueOf(q.total()),
            currencyName(), town.name, String.valueOf(c.arriveDay - day), percent(c.risk)).withStyle(ChatFormatting.GREEN);
    }

    /** Trade good id -> items of it in the player's warehouse (for the barter offers). */
    public Map<String, Integer> warehouseGoods(final WarehouseStore store)
    {
        final Map<String, Integer> have = new java.util.LinkedHashMap<>();
        for (final String id : goods())
        {
            final int n = store.count(new ItemStack(item(content().tradeGoods.get(id).item)));
            if (n > 0)
            {
                have.put(id, n);
            }
        }
        return have;
    }

    /** Whether the player's faction and the town's can barter (design 3.4: both modes barter or mixed). */
    boolean barters(final Nation self, final Nation ai)
    {
        return com.aexm.colonynations.economy.EconomySettings.get().enabled() && self != null && ai != null
            && com.aexm.colonynations.economy.barter.Barter.allowed(com.aexm.colonynations.economy.mode.ExchangeModes.of(content(), self),
                com.aexm.colonynations.economy.mode.ExchangeModes.of(content(), ai));
    }

    /**
     * Emerald Economy Phase 2a part 2: goods for goods at a town's market, valued by the shared table (design 8.2). The
     * player's goods leave the warehouse now and travel to the town; the town's leave its stock now and travel to the
     * colony, each by the usual caravan. No emeralds move. The same terms as a sale close it (embargo, Hostile).
     */
    private Component barter(final ServerPlayer player, final Nation self, final Nation ai, final Settlement home, final Settlement town,
                             final IColony colony, final WarehouseStore store, final String want, final String give, final int lots)
    {
        final long day = day();
        if (!barters(self, ai))
        {
            return error("colonynations.trade.barter_refused");
        }
        final Market.Terms terms = terms(self, ai, day);
        if (terms.embargo() || terms.standing() == com.aexm.colonynations.diplomacy.Standing.HOSTILE)
        {
            return error(terms.embargo() ? Market.Refusal.EMBARGO.key : Market.Refusal.HOSTILE.key);
        }
        final com.aexm.colonynations.economy.barter.Valuation table = com.aexm.colonynations.economy.barter.Valuation.of(content());
        final com.aexm.colonynations.economy.barter.BarterOffers.Offer o = com.aexm.colonynations.economy.barter.BarterOffers.offer(content(), table,
            com.aexm.colonynations.economy.barter.Barter.rules(content()), town, warehouseGoods(store), lots, want, give);
        if (o == null)
        {
            return error("colonynations.trade.barter_gone");
        }
        final ItemStack template = new ItemStack(item(o.giveItem()));
        final List<ItemStack> taken = store.extract(template, o.giveItems());
        if (WarehouseStore.total(taken) < o.giveItems())
        {
            for (final ItemStack s : taken)
            {
                store.insert(s);
            }
            return error("colonynations.trade.not_in_warehouse", String.valueOf(o.giveItems()), itemName(o.giveItem()),
                String.valueOf(WarehouseStore.total(taken)));
        }
        com.aexm.colonynations.economy.barter.BarterOffers.townGives(town, o, content());
        final String dimension = colony.getDimension().location().toString();
        Caravan in = Caravans.joinable(state(), Caravan.Kind.BUY, town.id, self.id, colony.getID(), day);
        if (in == null)
        {
            in = Caravans.send(state(), Caravan.Kind.BUY, town.id, ai.id, self.id, colony.getID(), dimension, player.getStringUUID(),
                player.getGameProfile().getName(), DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(),
                NationsConfig.CARAVAN_RISK_PER_1000.get(), route(self, ai), hostileLand(self, ai), rng.nextDouble(), day);
        }
        Caravans.load(in, o.want(), o.wantItem(), o.wantItems(), o.wantUnits());
        Caravan out = Caravans.joinable(state(), Caravan.Kind.SELL, town.id, self.id, colony.getID(), day);
        if (out == null)
        {
            out = Caravans.send(state(), Caravan.Kind.SELL, town.id, ai.id, self.id, colony.getID(), dimension, player.getStringUUID(),
                player.getGameProfile().getName(), DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(),
                NationsConfig.CARAVAN_RISK_PER_1000.get(), route(self, ai), hostileLand(self, ai), rng.nextDouble(), day);
        }
        Caravans.load(out, o.give(), o.giveItem(), o.giveItems(), o.giveUnits());
        state().log(new LedgerEntry(day, self.id, ai.id, "colonynations.ledger.trade_bartered", List.of(String.valueOf(o.giveItems()),
            Ledger.item(o.giveItem()), String.valueOf(o.wantItems()), Ledger.item(o.wantItem()), Ledger.town(town.id))), cap());
        Market.recordTrade(state().relationOrCreate(self.id, ai.id), o.wantValue(), day);
        Diplomacy.learn(ai, player.getStringUUID(), Diplomacy.DEALT);
        service.markDirty();
        return Component.translatable("colonynations.trade.bartered", String.valueOf(o.giveItems()), itemName(o.giveItem()),
            String.valueOf(o.wantItems()), itemName(o.wantItem()), town.name, String.valueOf(in.arriveDay - day)).withStyle(ChatFormatting.GREEN);
    }

    private Component sellRemote(final ServerPlayer player, final Nation self, final Nation ai, final Settlement home, final Settlement town,
                                 final IColony colony, final WarehouseStore store, final TradeGoodDef good, final String goodId, final int lots,
                                 final Market.Terms terms)
    {
        final long day = day();
        final Market.Quote q = Market.quoteSell(good, goodId, town, terms, lots, day);
        if (!q.ok())
        {
            return error(q.refusal().key);
        }
        final ItemStack template = new ItemStack(item(good.item));
        final int have = store.count(template);
        if (have < q.items())
        {
            return error("colonynations.trade.not_in_warehouse", String.valueOf(q.items()), itemName(good.item), String.valueOf(have));
        }
        final List<ItemStack> taken = store.extract(template, q.items());
        if (WarehouseStore.total(taken) < q.items())
        {
            for (final ItemStack s : taken)
            {
                store.insert(s);
            }
            return error("colonynations.trade.not_in_warehouse", String.valueOf(q.items()), itemName(good.item), String.valueOf(WarehouseStore.total(taken)));
        }
        Market.paid(state(), town, q.total(), day);
        give(player, currency(), q.total());
        final String dimension = colony.getDimension().location().toString();
        Caravan c = Caravans.joinable(state(), Caravan.Kind.SELL, town.id, self.id, colony.getID(), day);
        if (c == null)
        {
            c = Caravans.send(state(), Caravan.Kind.SELL, town.id, ai.id, self.id, colony.getID(), dimension, player.getStringUUID(),
                player.getGameProfile().getName(), DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(),
                NationsConfig.CARAVAN_RISK_PER_1000.get(), route(self, ai), hostileLand(self, ai), rng.nextDouble(), day);
        }
        Caravans.load(c, goodId, good.item, q.items(), q.units());
        c.value += q.total();
        state().log(new LedgerEntry(day, self.id, ai.id, "colonynations.ledger.trade_sold", List.of(String.valueOf(q.items()), Ledger.item(good.item),
            Ledger.town(town.id), String.valueOf(q.total()))), cap());
        Market.recordTrade(state().relationOrCreate(self.id, ai.id), q.total(), day);
        Diplomacy.learn(ai, player.getStringUUID(), Diplomacy.DEALT);
        service.markDirty();
        return Component.translatable("colonynations.trade.sold", String.valueOf(q.items()), itemName(good.item), String.valueOf(q.total()),
            currencyName(), town.name).withStyle(ChatFormatting.GREEN);
    }

    // ------------------------------------------------------------------------------------------------ in person

    /** In person the goods change hands at once, from and to the player's inventory (no caravan). */
    public Component personTrade(final ServerPlayer player, final Settlement town, final boolean buy, final String goodId, final int lots)
    {
        if (!enabled())
        {
            return error("colonynations.trade.disabled");
        }
        final TradeGoodDef good = content().tradeGoods.get(goodId);
        if (good == null || !Market.validLots(lots) || item(good.item) == Items.AIR)
        {
            return error("colonynations.trade.unknown");
        }
        final long day = day();
        final Market.Terms terms = personTerms(player, town, day);
        final String refusal = personRefusal(player, town, buy, terms);
        if (refusal != null)
        {
            return error(refusal);
        }
        final Item goods = item(good.item);
        final Item money = currency();
        final Market.Quote q = buy ? Market.quoteBuy(good, goodId, town, terms, lots, day) : Market.quoteSell(good, goodId, town, terms, lots, day);
        if (!q.ok())
        {
            return error(q.refusal().key);
        }
        if (buy)
        {
            if (!take(player, money, q.total()))
            {
                return error("colonynations.trade.cannot_pay_here", String.valueOf(q.total()), currencyName());
            }
            Market.sold(state(), town, good, q, day);
            give(player, goods, q.items());
        }
        else
        {
            if (!take(player, goods, q.items()))
            {
                return error("colonynations.trade.not_carried", String.valueOf(q.items()), itemName(good.item));
            }
            Market.paid(state(), town, q.total(), day);
            Market.received(town, Resource.byId(good.resource), q.units());
            give(player, money, q.total());
        }
        final Reputation rep = Reputations.get(state(), town, player.getStringUUID(), player.getGameProfile().getName(), day);
        Market.recordTrade(rep, q.total(), day);
        service.markDirty();
        return Component.translatable(buy ? "colonynations.trade.bought_here" : "colonynations.trade.sold_here", String.valueOf(q.items()),
            itemName(good.item), String.valueOf(q.total()), currencyName()).withStyle(ChatFormatting.GREEN);
    }

    /** One line of the in-person market: a good with its prices for one lot and what is possible. */
    public record PersonRow(String good, Component name, int items, Market.Quote buy, Market.Quote sell, int carried)
    {
    }

    public List<PersonRow> personMarket(final ServerPlayer player, final Settlement town)
    {
        final long day = day();
        final Market.Terms terms = personTerms(player, town, day);
        final List<PersonRow> out = new ArrayList<>();
        if (personRefusal(player, town, true, terms) != null)
        {
            return out;
        }
        final boolean maySell = personRefusal(player, town, false, terms) == null;
        for (final String id : goods())
        {
            final TradeGoodDef good = content().tradeGoods.get(id);
            final Market.Quote b = Market.quoteBuy(good, id, town, terms, 1, day);
            final Market.Quote q = Market.quoteSell(good, id, town, terms, 1, day);
            final Market.Quote s = maySell ? q : new Market.Quote(q.good(), false, q.lots(), q.items(), q.units(), q.unitPrice(), q.total(),
                Market.Refusal.NOT_FRIENDLY);
            final int carried = player.getInventory().countItem(item(good.item));
            if (b.ok() || (s.ok() && carried >= s.items()))
            {
                out.add(new PersonRow(id, itemName(good.item), b.items(), b, s, carried));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ daily

    void onNewDay(final long day)
    {
        if (!enabled())
        {
            return;
        }
        for (final Contract c : Contracts.lapse(state(), content(), day, cap()))
        {
            diplomacy.tell(c.player, Component.translatable("colonynations.trade.contract_lapsed", String.valueOf(c.items), itemName(c.item),
                townName(c.town)).withStyle(ChatFormatting.YELLOW));
        }
        for (final Contract c : Contracts.due(state(), day))
        {
            try
            {
                deliver(c, day);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] contract {} could not be delivered", c.id, e);
            }
        }
        for (final Caravan c : Caravans.due(state(), day))
        {
            try
            {
                arrive(c, day);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] caravan {} could not be handled", c.id, e);
            }
        }
        service.markDirty();
    }

    /** One contract delivery (docs/13 "Contracts"). */
    void deliver(final Contract c, final long day)
    {
        final WorldState state = state();
        final Settlement town = state.settlement(c.town);
        final Nation ai = state.nation(c.nation);
        final Nation self = state.nation(c.playerNation);
        final TradeGoodDef good = content().tradeGoods.get(c.good);
        final Resource r = good == null ? null : Resource.byId(good.resource);
        if (town == null || ai == null || self == null || r == null || town.state == SettlementState.RUIN)
        {
            report(c, Contracts.townShort(state, c, day, cap()));
            return;
        }
        final IColony colony = colony(c.colonyId, c.dimension);
        final WarehouseStore store = warehouse(colony);
        final Settlement home = home(self, c.colonyId, c.dimension);
        final ItemStack money = new ItemStack(currency());
        final ItemStack goods = new ItemStack(item(c.item));
        if (c.kind == Contract.Kind.BUY)
        {
            if (Market.available(town, r) < c.lots)
            {
                report(c, Contracts.townShort(state, c, day, cap()));
                return;
            }
            if (store == null || store.count(money) < c.price)
            {
                report(c, Contracts.playerMissed(state, c, day, cap()));
                return;
            }
            store.extract(money, c.price);
            Market.sold(state(), town, good, new Market.Quote(c.good, true, c.lots, c.items, c.lots, c.price / (double) c.items, c.price, Market.Refusal.NONE), day);
            final Caravan cv = Caravans.send(state, Caravan.Kind.BUY, town.id, ai.id, self.id, c.colonyId, c.dimension, c.player, c.playerName,
                DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), NationsConfig.CARAVAN_RISK_PER_1000.get(),
                route(self, ai), hostileLand(self, ai), rng.nextDouble(), day);
            cv.contract = c.id;
            cv.value = c.price;
            Caravans.load(cv, c.good, c.item, c.items, c.lots);
            Market.recordTrade(state.relationOrCreate(self.id, ai.id), c.price, day);
            report(c, Contracts.delivered(state, c, day, cap()), cv);
        }
        else
        {
            if (Market.room(town, r) < c.lots || Market.purse(town, day) < c.price)
            {
                report(c, Contracts.townShort(state, c, day, cap()));
                return;
            }
            if (store == null || store.count(goods) < c.items)
            {
                report(c, Contracts.playerMissed(state, c, day, cap()));
                return;
            }
            final List<ItemStack> taken = store.extract(goods, c.items);
            if (WarehouseStore.total(taken) < c.items)
            {
                taken.forEach(store::insert);
                report(c, Contracts.playerMissed(state, c, day, cap()));
                return;
            }
            Market.paid(state(), town, c.price, day);
            final Caravan out = Caravans.send(state, Caravan.Kind.SELL, town.id, ai.id, self.id, c.colonyId, c.dimension, c.player, c.playerName,
                DiplomacyService.distance(home, town), NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), NationsConfig.CARAVAN_RISK_PER_1000.get(),
                route(self, ai), hostileLand(self, ai), rng.nextDouble(), day);
            out.contract = c.id;
            out.value = c.price;
            Caravans.load(out, c.good, c.item, c.items, c.lots);
            final Caravan pay = Caravans.send(state, Caravan.Kind.PAY, town.id, ai.id, self.id, c.colonyId, c.dimension, c.player, c.playerName,
                0, NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), 0, false, 1, day);
            pay.contract = c.id;
            pay.value = c.price;
            Caravans.load(pay, "currency", BuiltInRegistries.ITEM.getKey(currency()).toString(), c.price, 0);
            Market.recordTrade(state.relationOrCreate(self.id, ai.id), c.price, day);
            report(c, Contracts.delivered(state, c, day, cap()), out);
        }
    }

    private void report(final Contract c, final Contracts.Outcome o)
    {
        report(c, o, null);
    }

    private void report(final Contract c, final Contracts.Outcome o, final Caravan caravan)
    {
        final Component what = Component.translatable("colonynations.trade.contract_name", String.valueOf(c.items), itemName(c.item), townName(c.town));
        final Component line = switch (o)
        {
            case DELIVERED -> c.kind == Contract.Kind.BUY
                ? Component.translatable("colonynations.trade.delivery_buy", what, String.valueOf(c.price), currencyName(),
                    String.valueOf(caravan == null ? 0 : caravan.arriveDay - state().day)).withStyle(ChatFormatting.GREEN)
                : Component.translatable("colonynations.trade.delivery_sell", what, String.valueOf(c.price), currencyName()).withStyle(ChatFormatting.GREEN);
            case COMPLETED -> Component.translatable("colonynations.trade.contract_completed", what).withStyle(ChatFormatting.GREEN);
            case MISSED -> Component.translatable(c.kind == Contract.Kind.BUY ? "colonynations.trade.missed_buy" : "colonynations.trade.missed_sell", what,
                String.valueOf(c.price), currencyName()).withStyle(ChatFormatting.RED);
            case BROKEN -> Component.translatable("colonynations.trade.contract_broken", what, DiplomacyService.signed(Contracts.BREAK_TRUST))
                .withStyle(ChatFormatting.RED);
            case SHORT -> Component.translatable("colonynations.trade.town_short", what).withStyle(ChatFormatting.YELLOW);
            case ENDED -> Component.translatable("colonynations.trade.town_ended", what).withStyle(ChatFormatting.YELLOW);
        };
        diplomacy.tell(c.player, line);
    }

    /**
     * Emerald Economy (docs/economy/design.md 3.3): an intercepted caravan's load goes to the interceptor instead of
     * vanishing. Emeralds reach an AI interceptor's treasury (logged as plunder from the world, since they were items);
     * goods reach its capital's stores. A player interceptor gets nothing here yet (deliveries come with Phase 1b).
     */
    private void plunder(final WorldState state, final Caravan c, final long day)
    {
        final Nation taker = state.nation(c.interceptedBy);
        if (taker == null)
        {
            return;
        }
        if (!taker.isAi())
        {
            plunderToPlayer(state, c, taker, day);
            return;
        }
        final Settlement capital = state.settlement(taker.capital);
        final Item money = currency();
        for (final Caravan.Cargo k : c.cargo)
        {
            if (k.item != null && item(k.item) == money)
            {
                com.aexm.colonynations.economy.treasury.MoneyLedger.credit(state,
                    com.aexm.colonynations.economy.treasury.Account.faction(taker.id), k.count,
                    com.aexm.colonynations.economy.treasury.Category.PLUNDER, day, c.town);
                continue;
            }
            final TradeGoodDef good = k.good == null ? null : content().tradeGoods.get(k.good);
            final Resource r = good == null ? null : Resource.byId(good.resource);
            if (r != null && capital != null && !capital.playerOwned)
            {
                Market.received(capital, r, k.units);
            }
        }
    }

    /**
     * Emerald Economy Phase 2a part 2 (docs/economy/design.md 3.3, intercepted caravans): a player's faction that
     * intercepted a caravan gets its cargo. Emeralds become a payout (delivered at dawn); goods go to its capital colony
     * by a PAY caravan, like ransom. Nothing is delivered without a capital colony and an owner.
     */
    private void plunderToPlayer(final WorldState state, final Caravan c, final Nation taker, final long day)
    {
        final Settlement cap = state.settlement(taker.capital);
        final Item money = currency();
        Caravan pay = null;
        for (final Caravan.Cargo k : c.cargo)
        {
            if (k.item == null || k.count <= 0)
            {
                continue;
            }
            if (item(k.item) == money)
            {
                com.aexm.colonynations.economy.treasury.MoneyLedger.credit(state,
                    com.aexm.colonynations.economy.treasury.Account.faction(taker.id), k.count,
                    com.aexm.colonynations.economy.treasury.Category.PLUNDER, day, c.town);
                continue;
            }
            if (cap == null || cap.colonyId < 0 || taker.ownerUuid == null || item(k.item) == Items.AIR)
            {
                continue;
            }
            if (pay == null)
            {
                pay = Caravans.send(state, Caravan.Kind.PAY, cap.id, taker.id, taker.id, cap.colonyId, cap.dimension, taker.ownerUuid,
                    diplomacy.playerName(taker.ownerUuid), 0, NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), 0, false, 1, day);
            }
            Caravans.load(pay, k.good, k.item, k.count, 0);
        }
        if (pay != null)
        {
            diplomacy.tell(taker.ownerUuid, Component.translatable("colonynations.trade.plunder_sent", cargo(pay), cap.name)
                .withStyle(ChatFormatting.GREEN));
        }
    }

    /** A caravan's arrival day has come (or it is waiting at a full warehouse). */
    void arrive(final Caravan c, final long day)
    {
        final WorldState state = state();
        final String load = Caravans.cargoArg(c);
        if (c.lost)
        {
            state.caravans.remove(c);
            Caravans.log(state, c, day, "colonynations.ledger.caravan_lost", List.of(load, Ledger.town(c.town)), cap());
            if (c.kind == Caravan.Kind.BUY)
            {
                diplomacy.tell(c.player, Component.translatable("colonynations.trade.caravan_lost", cargo(c), townName(c.town)).withStyle(ChatFormatting.RED));
            }
            else if (c.kind == Caravan.Kind.FUND)
            {
                diplomacy.tell(c.player, Component.translatable("colonynations.project.delivery_lost", cargo(c), townName(c.town))
                    .withStyle(ChatFormatting.RED));
            }
            if (c.interceptedBy != null)
            {
                plunder(state, c, day);
            }
            if (c.interceptedBy != null)
            {
                // Government Phase 5 (design 19.4): the enemy took it.
                diplomacy.tell(c.player, Component.translatable("colonynations.trade.caravan_intercepted", DiplomacyService.name(state.nation(c.interceptedBy)))
                    .withStyle(ChatFormatting.RED));
            }
            return;
        }
        if (c.kind == Caravan.Kind.FUND && service.projects().arrived(c, day))
        {
            return;
        }
        if (c.kind == Caravan.Kind.SELL)
        {
            final Settlement town = state.settlement(c.town);
            if (town != null && town.state != SettlementState.RUIN)
            {
                for (final Caravan.Cargo k : c.cargo)
                {
                    final TradeGoodDef good = content().tradeGoods.get(k.good);
                    final Resource r = good == null ? null : Resource.byId(good.resource);
                    if (r != null)
                    {
                        Market.received(town, r, k.units);
                    }
                }
            }
            state.caravans.remove(c);
            Caravans.log(state, c, day, "colonynations.ledger.caravan_delivered", List.of(load, Ledger.town(c.town)), cap());
            return;
        }
        // BUY and PAY: unload into the colony's warehouse.
        final IColony colony = colony(c.colonyId, c.dimension);
        if (colony == null)
        {
            state.caravans.remove(c);
            Caravans.log(state, c, day, "colonynations.ledger.caravan_no_colony", List.of(load, Ledger.town(c.town)), cap());
            diplomacy.tell(c.player, Component.translatable("colonynations.trade.caravan_no_colony", cargo(c)).withStyle(ChatFormatting.RED));
            return;
        }
        final WarehouseStore store = warehouse(colony);
        final List<ItemStack> arrived = new ArrayList<>();
        for (final Caravan.Cargo k : c.cargo)
        {
            final Item it = item(k.item);
            if (it == Items.AIR)
            {
                k.count = 0;
                continue;
            }
            final int max = new ItemStack(it).getMaxStackSize();
            while (k.count > 0 && store != null)
            {
                final int n = Math.min(k.count, max);
                final ItemStack rest = store.insert(new ItemStack(it, n));
                final int stored = n - rest.getCount();
                if (stored > 0)
                {
                    arrived.add(new ItemStack(it, stored));
                    k.count -= stored;
                }
                if (!rest.isEmpty())
                {
                    break;
                }
            }
        }
        WarehouseStore.announceArrival(colony, arrived);
        if (c.empty())
        {
            state.caravans.remove(c);
            if (c.kind == Caravan.Kind.BUY)
            {
                Caravans.log(state, c, day, "colonynations.ledger.caravan_arrived", List.of(load, Ledger.town(c.town)), cap());
                diplomacy.tell(c.player, Component.translatable("colonynations.trade.caravan_arrived", Component.literal(colony.getName()),
                    cargoText(load), townName(c.town)).withStyle(ChatFormatting.GREEN));
            }
            return;
        }
        if (c.waitingSince < 0)
        {
            c.waitingSince = day;
            diplomacy.tell(c.player, Component.translatable(store == null ? "colonynations.trade.caravan_no_warehouse" : "colonynations.trade.caravan_waiting",
                Component.literal(colony.getName()), cargo(c), String.valueOf(Caravans.WAIT_DAYS)).withStyle(ChatFormatting.YELLOW));
        }
        if (day - c.waitingSince >= Caravans.WAIT_DAYS)
        {
            unloadAtTownHall(c, colony);
            state.caravans.remove(c);
            Caravans.log(state, c, day, "colonynations.ledger.caravan_unloaded", List.of(load, Ledger.town(c.town)), cap());
            diplomacy.tell(c.player, Component.translatable("colonynations.trade.caravan_unloaded", Component.literal(colony.getName()))
                .withStyle(ChatFormatting.YELLOW));
        }
    }

    /** After {@link Caravans#WAIT_DAYS} at a full warehouse the rest is left on the ground at the Town Hall. */
    private void unloadAtTownHall(final Caravan c, final IColony colony)
    {
        final ServerLevel level = level(c.dimension);
        final BlockPos at = colony.getCenter();
        if (level == null || at == null)
        {
            return;
        }
        level.getChunkAt(at);
        for (final Caravan.Cargo k : c.cargo)
        {
            final Item it = item(k.item);
            int left = k.count;
            while (left > 0 && it != Items.AIR)
            {
                final int n = Math.min(left, new ItemStack(it).getMaxStackSize());
                Containers.dropItemStack(level, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, new ItemStack(it, n));
                left -= n;
            }
            k.count = 0;
        }
    }

    // ------------------------------------------------------------------------------------------------ text

    String townName(final String settlementId)
    {
        final Settlement s = state().settlement(settlementId);
        return s == null ? "?" : s.name;
    }

    /** "16 Bread, 64 Wheat" from a caravan's current cargo. */
    static Component cargo(final Caravan c)
    {
        return cargoText(Caravans.cargoArg(c));
    }

    /** "16 Bread, 64 Wheat" from a ledger cargo argument ("cargo:minecraft:bread=16,minecraft:wheat=64"). */
    static Component cargoText(final String arg)
    {
        final String body = arg.startsWith(Ledger.CARGO) ? arg.substring(Ledger.CARGO.length()) : arg;
        final MutableComponent out = Component.empty();
        int n = 0;
        for (final String part : body.split(","))
        {
            final int eq = part.lastIndexOf('=');
            if (eq <= 0)
            {
                continue;
            }
            out.append(n++ == 0 ? Component.empty() : Component.literal(", "))
                .append(Component.translatable("colonynations.trade.count_item", part.substring(eq + 1), itemName(part.substring(0, eq))));
        }
        return out;
    }

    static String percent(final double risk)
    {
        return String.valueOf(Math.round(risk * 100));
    }

    // ------------------------------------------------------------------------------------------------ items

    /** Takes {@code total} currency from the player's inventory first and the rest from the colony's warehouse. */
    static boolean pay(final ServerPlayer player, final WarehouseStore store, final int total)
    {
        final Item money = currency();
        final int carried = player.getInventory().countItem(money);
        final int fromInventory = Math.min(carried, total);
        final int rest = total - fromInventory;
        final ItemStack template = new ItemStack(money);
        if (rest > 0 && (store == null || store.count(template) < rest))
        {
            return false;
        }
        if (fromInventory > 0)
        {
            take(player, money, fromInventory);
        }
        if (rest > 0)
        {
            store.extract(template, rest);
        }
        return true;
    }

    static boolean take(final ServerPlayer player, final Item item, final int amount)
    {
        if (player.getInventory().countItem(item) < amount)
        {
            return false;
        }
        player.getInventory().clearOrCountMatchingItems(stack -> stack.is(item), amount, player.inventoryMenu.getCraftSlots());
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    /** Gives items to the player; what does not fit is dropped at their feet. */
    static void give(final ServerPlayer player, final Item item, final int amount)
    {
        int left = amount;
        final int max = new ItemStack(item).getMaxStackSize();
        while (left > 0)
        {
            final int n = Math.min(left, max);
            final ItemStack stack = new ItemStack(item, n);
            player.getInventory().add(stack);
            if (!stack.isEmpty())
            {
                player.drop(stack, false);
            }
            left -= n;
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static int parse(final String s)
    {
        try
        {
            return Integer.parseInt(s);
        }
        catch (final NumberFormatException e)
        {
            return -1;
        }
    }

    private static Component error(final String key, final Object... args)
    {
        return Component.translatable(key, args).withStyle(ChatFormatting.RED);
    }

    // ------------------------------------------------------------------------------------------------ admin

    /** {@code /colonynations trade market <settlement>}: stock, room, purse and Neutral prices of one town. */
    public List<Component> adminMarket(final Settlement town)
    {
        final List<Component> out = new ArrayList<>();
        final long day = day();
        out.add(Component.translatable("colonynations.command.trade.market", town.name, town.id, String.valueOf(town.population),
            DiplomacyService.fmt(Market.purse(town, day)), DiplomacyService.fmt(Market.purseCap(town))).withStyle(ChatFormatting.GOLD));
        for (final Resource r : Resource.values())
        {
            out.add(Component.translatable("colonynations.command.trade.resource", Component.translatable("colonynations.resource." + r.id()),
                DiplomacyService.fmt(town.stock(r)), DiplomacyService.fmt(Market.keep(town, r)), String.valueOf(Market.available(town, r)),
                String.valueOf(Market.room(town, r)), DiplomacyService.fmt(town.need(r)), DiplomacyService.fmt(town.surplus(r))));
        }
        final Market.Terms neutral = new Market.Terms(Standing.NEUTRAL, false, false, false);
        for (final String id : goods())
        {
            final TradeGoodDef g = content().tradeGoods.get(id);
            final Market.Quote b = Market.quoteBuy(g, id, town, neutral, 1, day);
            final Market.Quote s = Market.quoteSell(g, id, town, neutral, 1, day);
            out.add(Component.translatable("colonynations.command.trade.good", String.valueOf(b.items()), itemName(g.item),
                String.format(java.util.Locale.ROOT, "%.2f", b.unitPrice()), String.valueOf(b.total()), String.valueOf(s.total()),
                Component.translatable(b.refusal().key), Component.translatable(s.refusal().key)));
        }
        return out;
    }

    /** {@code /colonynations trade caravans}: every caravan and contract. */
    public List<Component> adminCaravans()
    {
        final List<Component> out = new ArrayList<>();
        final long day = day();
        for (final Caravan c : state().caravans)
        {
            out.add(Component.translatable("colonynations.command.trade.caravan", c.id, c.kind.name(), cargo(c), townName(c.town),
                String.valueOf(c.colonyId), String.valueOf(c.arriveDay - day), percent(c.risk), String.valueOf(c.lost),
                String.valueOf(c.waitingSince)));
        }
        for (final Contract k : state().contracts)
        {
            out.add(Component.translatable("colonynations.command.trade.contract", k.id, k.kind.name(), String.valueOf(k.items), itemName(k.item),
                townName(k.town), String.valueOf(k.price), String.valueOf(k.done), String.valueOf(k.deliveries), String.valueOf(k.nextDay - day),
                String.valueOf(k.misses), String.valueOf(k.shortfalls)));
        }
        if (out.isEmpty())
        {
            out.add(Component.translatable("colonynations.command.trade.none"));
        }
        return out;
    }

    /** Used by the GameTest and the admin command: a level for a dimension id string, or null. */
    public Level levelOf(final String dimension)
    {
        return level(dimension);
    }
}
