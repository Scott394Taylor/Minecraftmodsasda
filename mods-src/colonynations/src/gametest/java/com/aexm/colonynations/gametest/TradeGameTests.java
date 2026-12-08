package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.EconomyService;
import com.aexm.colonynations.core.WarehouseTreasury;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.war.Wars;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.TradeService;
import com.aexm.colonynations.core.WarehouseStore;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.trade.Contract;
import com.aexm.colonynations.trade.Contracts;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.trade.Prices;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Phase 4 in-game test (docs/13-phase-4.md, "Tests"): trade between a player colony with a real MineColonies
 * warehouse and an AI town. A village is founded at (9000, 9000) by the founding pipeline (it has a warehouse) and
 * handed to a {@link QuietPlayer}, so it becomes a player colony; an abstract AI village 2000 blocks east is the
 * market. Then, in one server tick, with days passed one at a time by {@code NationsService#advanceDays(1)}:
 * <ol>
 *   <li><b>Market</b>: the nation page links the town's market; the market offers bread at the price B4 gives,
 *       recomputed here from the town's stock (need, surplus, standing).</li>
 *   <li><b>Buying</b>: emeralds leave the inventory, the town's stock falls, two purchases share one caravan, and the
 *       caravan reaches the warehouse after the days computed from the distance (about 2000 blocks at 1000 a day), not before.</li>
 *   <li><b>Selling</b>: bread leaves the warehouse at once, the emeralds are paid, and the town's caravan delivers.</li>
 *   <li><b>Loss</b>: a lost caravan delivers nothing and is in the ledger.</li>
 *   <li><b>In person</b>: buying at the town gives the goods at once and makes the town like the player more.</li>
 *   <li><b>Contracts</b>: refused without a Trade Agreement; with one, a supply contract is paid from the warehouse
 *       and delivered by caravan, a sales contract takes the goods and pays into the warehouse; cancelling costs
 *       trust 10; two missed payments break a contract; breaking the agreement ends the rest.</li>
 *   <li><b>Embargo</b>: at opinion -100 the market closes.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] trade} in the log tell what happened. Not covered: the client
 * window (no client on the test server) and how the warehouse's couriers use the delivered goods.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TradeGameTests
{
    private static final int HX = 9000;
    private static final int HZ = 9000;
    private static final int MX = 11000;
    private static final int MZ = 9000;

    private TradeGameTests()
    {
    }

    private enum Stage
    {
        FOUND_HOME,
        WAIT_HOME,
        TRADE,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.FOUND_HOME;
        long stageStart;
        String failure;
        Settlement homeTown;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] trade: {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            release();
            NationsGameTests.undrive(this);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        @Override
        public void run()
        {
            try
            {
                step();
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] trade step {} threw", stage, e);
                fail(e instanceof IllegalStateException ? e.getMessage() : e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case FOUND_HOME -> {
                    final GameRules rules = level.getGameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
                    forceLoad(HX, HZ, 9);
                    final Content content = svc.content();
                    final int y = TerrainProbe.baseHeight(level, HX, HZ);
                    homeTown = Founding.found(svc.state(), content, new SitePlanner.Site(HX >> 10, HZ >> 10, HX, HZ, 41L),
                        level.dimension().location().toString(), y, TerrainProbe.biomeTags(level, HX, y, HZ), NationsConfig.foundingSettings());
                    check(homeTown != null, "no culture fits the test biome");
                    Founding.applyTemplate(homeTown, content, SettlementTier.VILLAGE);
                    check(homeTown.count("warehouse") > 0, "the village template has no warehouse");
                    // Pin the style: settlement ids come from WorldState's shared counter (envoys, treaties, events use it too), so an
                    // earlier test that takes an id changes this one, and with it the culture's pack rotation (Materializer.packs).
                    // Run 47656201067 rolled Colonial that way and placed only the town hall (issue #35).
                    homeTown.stylePack = "Caledonia"; // all 11 village buildings, the warehouse included
                    svc.markDirty();
                    final String r = svc.materializer().forceStart(svc, homeTown, svc.ticks());
                    note("home village = " + homeTown.name + " (" + homeTown.id + "), forceStart: " + r);
                    check("started".equals(r), "founding did not start: " + r);
                    stage = Stage.WAIT_HOME;
                    stageStart = level.getGameTime();
                }
                case WAIT_HOME -> {
                    if (homeTown.state != SettlementState.REAL)
                    {
                        check(level.getGameTime() - stageStart <= 20000, "home village not founded after 20000 ticks, state " + homeTown.state
                            + ", blocked " + homeTown.blockedReason);
                        return;
                    }
                    stage = Stage.TRADE;
                }
                case TRADE -> {
                    trade(svc);
                    stage = Stage.DONE;
                    release();
                    NationsGameTests.undrive(this);
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        // ------------------------------------------------------------------------------------------------ the scenario

        private void trade(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final DiplomacyService dip = svc.diplomacy();
            final TradeService trade = svc.trade();
            final ResourceLocation dim = level.dimension().location();

            // The founded village becomes a player colony: new owner, and Colony Nations forgets its AI record.
            final IColony home = RealColonies.colony(homeTown);
            check(home != null, "the village has no colony");
            final ServerPlayer player = QuietPlayer.create(level, "CNTrader");
            final String uuid = player.getStringUUID();
            home.getPermissions().setOwner(player);
            final Nation oldNation = state.nation(homeTown.nation);
            state.settlements.remove(homeTown.id);
            if (oldNation != null)
            {
                oldNation.settlements.remove(homeTown.id);
                if (oldNation.settlements.isEmpty())
                {
                    state.nations.remove(oldNation.id);
                }
            }
            NationsViewPayload view = dip.view(player, home.getID(), dim, "open");
            check(view != null && Diplomacy.nationsOf(state, uuid).size() == 1, "the handed-over village did not become a player nation");
            final Nation self = Diplomacy.nationsOf(state, uuid).get(0);
            final WarehouseStore store = trade.warehouse(home);
            check(store != null, "the village's warehouse was not found (no warehouse building or no rack)");
            note("colony " + home.getID() + " (" + home.getName() + ") is player nation " + self.id + "; warehouses "
                + home.getServerBuildingManager().getWareHouses().size() + ", racks " + home.getServerBuildingManager().getWareHouses().get(0)
                .getContainers().size());

            // The market: an abstract village 2000 blocks east with known stock and purse.
            final int my = TerrainProbe.baseHeight(level, MX, MZ);
            final Settlement town = Founding.found(state, content, new SitePlanner.Site(MX >> 10, MZ >> 10, MX, MZ, 77L), dim.toString(), my,
                TerrainProbe.biomeTags(level, MX, my, MZ), NationsConfig.foundingSettings());
            check(town != null, "no culture fits the market's biome");
            Founding.applyTemplate(town, content, SettlementTier.VILLAGE);
            town.setStock(Resource.FOOD, 200);
            town.setStock(Resource.ORE, 40);
            town.setStock(Resource.GOODS, 60);
            for (final Resource r : Resource.values())
            {
                Market.refresh(town, r);
            }
            town.purse = 200;
            town.purseDay = state.day;
            final Nation ai = state.nation(town.nation);
            // The founded village's centre is one of several candidates near (9000, 9000), so the distance is about 2000.
            final Settlement homeRecord = PlayerNations.find(state, dim.toString(), home.getID());
            final double distance = DiplomacyService.distance(homeRecord, town);
            final int days = Caravans.days(distance, NationsConfig.CARAVAN_BLOCKS_PER_DAY.get());
            check(days >= 2, "the market is only " + Math.round(distance) + " blocks from the colony");
            note("route: " + Math.round(distance) + " blocks, " + days + " days on the road");
            dip.meetPlayer(player, uuid, ai, Diplomacy.MET);
            dip.adminSet(player, self, ai, 20.0, 50.0);
            view = dip.view(player, home.getID(), dim, "nation:" + ai.id);
            check(actions(view.right()).contains("market:" + town.id + ":1"), "the nation page has no market link: " + actions(view.right()));

            // 1. Market prices.
            view = dip.view(player, home.getID(), dim, "market:" + town.id + ":1");
            check(actions(view.right()).contains("buy:" + town.id + ":bread:1"), "the market does not sell bread: " + actions(view.right()));
            final TradeGoodDef bread = content.tradeGoods.get("bread");
            final Market.Terms terms = trade.terms(self, ai, state.day);
            final double need = town.need(Resource.FOOD);
            final double use = town.population * 1.0;
            final double surplusShare = Math.min(1, town.surplus(Resource.FOOD) / (14 * use + 1));
            final double market = MathUtil.clamp(1 + bread.elasticity * need - bread.elasticity * surplusShare, 0.5, 2.0);
            final double unit = MathUtil.round2(bread.basePrice * market * Prices.relationMultiplier(terms.standing()));
            final int breadTotal = (int) Math.ceil(unit * 16 - 1e-9);
            final Market.Quote q = Market.quoteBuy(bread, "bread", town, terms, 1, state.day);
            check(q.total() == breadTotal, "bread costs " + q.total() + ", B4 gives " + breadTotal + " (unit " + unit + ")");
            note("market of " + town.name + " (" + town.id + "): standing " + terms.standing() + ", food need " + need + ", surplus share "
                + MathUtil.round2(surplusShare) + ", 16 bread = " + breadTotal + " emeralds (B4: " + bread.basePrice + " x " + MathUtil.round2(market)
                + " x " + Prices.relationMultiplier(terms.standing()) + " = " + unit + " each)");

            // 2. Buying: two purchases, one caravan, arrives after the computed days.
            player.getInventory().add(new ItemStack(Items.EMERALD, 64));
            final int emeralds0 = player.getInventory().countItem(Items.EMERALD);
            final double food0 = town.stock(Resource.FOOD);
            final double purse0 = Market.purse(town, state.day);
            final int wheatTotal = Market.quoteBuy(content.tradeGoods.get("wheat"), "wheat", town, terms, 4, state.day).total();
            view = dip.view(player, home.getID(), dim, "buy:" + town.id + ":bread:1");
            note("buy bread: " + view.status().getString());
            view = dip.view(player, home.getID(), dim, "buy:" + town.id + ":wheat:4");
            check(player.getInventory().countItem(Items.EMERALD) == emeralds0 - breadTotal - wheatTotal, "paid "
                + (emeralds0 - player.getInventory().countItem(Items.EMERALD)) + ", expected " + (breadTotal + wheatTotal));
            check(Math.abs(town.stock(Resource.FOOD) - (food0 - 5)) < 1e-6, "the town's food went from " + food0 + " to " + town.stock(Resource.FOOD));
            check(Math.abs(Market.purse(town, state.day) - (purse0 + breadTotal + wheatTotal)) < 1e-6, "the purse did not take the price");
            final List<Caravan> mine = caravans(state, self);
            check(mine.size() == 1 && mine.get(0).kind == Caravan.Kind.BUY && mine.get(0).cargo.size() == 2,
                "expected one caravan with bread and wheat, got " + mine.size());
            final Caravan c = mine.get(0);
            check(c.arriveDay == state.day + days, "the caravan arrives on day " + c.arriveDay + ", expected " + (state.day + days));
            c.lost = false;
            final ItemStack breadStack = new ItemStack(Items.BREAD);
            final ItemStack wheatStack = new ItemStack(Items.WHEAT);
            final ItemStack emeraldStack = new ItemStack(Items.EMERALD);
            final int bread0 = store.count(breadStack);
            final int wheat0 = store.count(wheatStack);
            advance(svc, days - 1);
            check(trade.warehouse(home).count(breadStack) == bread0, "the bread arrived a day early");
            svc.advanceDays(1);
            check(trade.warehouse(home).count(breadStack) == bread0 + 16 && trade.warehouse(home).count(wheatStack) == wheat0 + 64,
                "after " + days + " days the warehouse has " + trade.warehouse(home).count(breadStack) + " bread and " + trade.warehouse(home).count(wheatStack)
                    + " wheat");
            check(caravans(state, self).isEmpty(), "the caravan is still on the road");
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.caravan_arrived"), "the arrival is not in the ledger");
            note("bought 16 bread + 64 wheat for " + (breadTotal + wheatTotal) + " emeralds; one caravan, " + Math.round(distance) + " blocks, arrived on day " + days + " with "
                + Math.round(c.risk * 100) + "% risk");

            // 3. Selling from the warehouse.
            final Market.Quote sq = Market.quoteSell(bread, "bread", town, trade.terms(self, ai, state.day), 1, state.day);
            final int beforeSell = player.getInventory().countItem(Items.EMERALD);
            view = dip.view(player, home.getID(), dim, "sell:" + town.id + ":bread:1");
            check(trade.warehouse(home).count(breadStack) == bread0, "the sold bread is still in the warehouse");
            check(player.getInventory().countItem(Items.EMERALD) == beforeSell + sq.total(), "the sale paid "
                + (player.getInventory().countItem(Items.EMERALD) - beforeSell) + ", expected " + sq.total());
            final Caravan sold = caravans(state, self).get(0);
            check(sold.kind == Caravan.Kind.SELL, "no caravan carries the sold bread");
            sold.lost = false;
            advance(svc, days);
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.caravan_delivered") && caravans(state, self).isEmpty(),
                "the sold bread was not delivered to the town");
            note("sold 16 bread for " + sq.total() + " (" + view.status().getString() + ")");

            // 4. A lost caravan.
            dip.view(player, home.getID(), dim, "buy:" + town.id + ":cod:1");
            final Caravan lost = caravans(state, self).get(0);
            lost.lost = true;
            final int cod0 = trade.warehouse(home).count(new ItemStack(Items.COD));
            advance(svc, days);
            check(trade.warehouse(home).count(new ItemStack(Items.COD)) == cod0, "a lost caravan delivered");
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.caravan_lost"), "the loss is not in the ledger");
            note("a lost caravan delivered nothing");

            // 5. In person: goods at once, and the town likes it.
            final int inv0 = player.getInventory().countItem(Items.BREAD);
            final String said = trade.personTrade(player, town, true, "bread", 1).getString();
            check(player.getInventory().countItem(Items.BREAD) == inv0 + 16, "buying in person did not give the bread: " + said);
            final Reputation rep = Reputations.get(state, town, uuid, "CNTrader", state.day);
            check(rep.modifiers.stream().anyMatch(m -> Market.TRADE_REASON.equals(m.reason) && m.amount > 0), "trading in person changed no opinion");
            note("in person: " + said);
            // 5b. Emerald Economy Phase 4a part 3 (docs/economy/design.md 7.3, 20.10; D-E3): selling in person needs Friendly or
            //     better; a town whose government lets no citizen trade with foreigners trades only state to state.
            final Market.Terms pt = trade.personTerms(player, town, state.day);
            final String sellWhy = trade.personRefusal(player, town, false, pt);
            check((sellWhy == null) == pt.standing().atLeast(com.aexm.colonynations.diplomacy.Standing.FRIENDLY),
                "selling in person at " + pt.standing() + " gives " + sellWhy);
            check(trade.personRefusal(player, town, true, pt) == null, "buying in person is refused at " + pt.standing());
            final String townGov = ai.government;
            try
            {
                ai.government = "sapa_empire";
                check("colonynations.trade.refusal.state_only".equals(trade.personRefusal(player, town, true, pt)),
                    "a Sapa Empire town trades with a foreigner in person");
                check(trade.personMarket(player, town).isEmpty(), "a Sapa Empire town's market lists goods in person");
            }
            finally
            {
                ai.government = townGov;
            }
            note("in person at " + pt.standing() + ": selling " + (sellWhy == null ? "allowed" : "refused (" + sellWhy + ")")
                + "; a Sapa Empire town refuses in-person trade");

            // 6. Contracts.
            view = dip.view(player, home.getID(), dim, "contract:" + town.id + ":buy:bread:1");
            check(Contracts.of(state, self.id).isEmpty(), "a contract was signed without a Trade Agreement: " + view.status().getString());
            final Treaty agreement = Treaties.sign(state, content, content.treaties.get("trade_agreement"), self.id, ai.id, state.day,
                NationsConfig.LEDGER_SIZE.get());
            view = dip.view(player, home.getID(), dim, "contracts:" + town.id + ":1");
            check(actions(view.right()).contains("contract:" + town.id + ":buy:bread:1"), "no supply contract offered: " + actions(view.right()));
            final int price = Market.quoteBuy(bread, "bread", town, trade.terms(self, ai, state.day), 1, state.day).total();
            dip.view(player, home.getID(), dim, "contract:" + town.id + ":buy:bread:1");
            check(Contracts.of(state, self.id).size() == 1 && Contracts.of(state, self.id).get(0).price == price, "the supply contract is wrong");
            final Contract supply = Contracts.of(state, self.id).get(0);
            store.insert(new ItemStack(Items.EMERALD, 64));
            final int money0 = trade.warehouse(home).count(emeraldStack);
            final int breadBefore = trade.warehouse(home).count(breadStack);
            svc.advanceDays(1);
            check(trade.warehouse(home).count(emeraldStack) == money0 - price, "the first delivery took " + (money0
                - trade.warehouse(home).count(emeraldStack)) + " from the warehouse, expected " + price);
            check(supply.done == 1 && caravans(state, self).size() == 1, "no caravan for the first delivery");
            caravans(state, self).get(0).lost = false;
            advance(svc, days);
            check(trade.warehouse(home).count(breadStack) == breadBefore + 16, "the contract's bread did not arrive");
            note("supply contract: " + price + " emeralds from the warehouse, 16 bread delivered " + days + " days later");

            final int sellPrice = Market.quoteSell(bread, "bread", town, trade.terms(self, ai, state.day), 1, state.day).total();
            dip.view(player, home.getID(), dim, "contract:" + town.id + ":sell:bread:1");
            final Contract sales = Contracts.of(state, self.id).stream().filter(k -> k.kind == Contract.Kind.SELL).findFirst().orElse(null);
            check(sales != null && sales.price == sellPrice, "the sales contract is wrong");
            final int money1 = trade.warehouse(home).count(emeraldStack);
            final int bread1 = trade.warehouse(home).count(breadStack);
            svc.advanceDays(1);
            check(trade.warehouse(home).count(breadStack) == bread1 - 16, "the sales contract did not take the bread");
            check(trade.warehouse(home).count(emeraldStack) == money1 + sellPrice, "the sales contract paid " + (trade.warehouse(home).count(emeraldStack)
                - money1) + ", expected " + sellPrice);
            note("sales contract: 16 bread left the warehouse, " + sellPrice + " emeralds paid into it the same day");

            // Cancel the sales contract through the page (confirm first): trust -10.
            final Relation rel = state.relation(self.id, ai.id);
            final double trust0 = rel.trust;
            view = dip.view(player, home.getID(), dim, "confirmcancel:" + sales.id);
            check(actions(view.right()).contains("cancel:" + sales.id), "no cancel button on the confirmation page");
            dip.view(player, home.getID(), dim, "cancel:" + sales.id);
            check(Contracts.find(state, sales.id) == null && Math.abs(rel.trust - (trust0 - 10)) < 1e-6, "cancelling did not cost 10 trust: "
                + trust0 + " -> " + rel.trust);

            // Two missed payments break the supply contract.
            final List<ItemStack> all = trade.warehouse(home).extract(emeraldStack, 100000);
            // Trust below 50 drifts back +0.1 a day (Relations.TRUST_DRIFT), so the cost is read on the day it breaks.
            final double trust1 = rel.trust;
            double trustBeforeBreak = rel.trust;
            for (int i = 0; i < 14 && Contracts.find(state, supply.id) != null; i++)
            {
                trustBeforeBreak = rel.trust;
                svc.advanceDays(1);
            }
            check(Contracts.find(state, supply.id) == null && ledgerKeys(state, self, ai).contains("colonynations.ledger.contract_broken"),
                "two missed payments did not break the supply contract");
            check(Math.abs((trustBeforeBreak - rel.trust) - 10) < 0.5, "breaking by missed payments cost " + (trustBeforeBreak - rel.trust)
                + " trust on the day it broke");
            store.insert(new ItemStack(Items.EMERALD, Math.max(1, WarehouseStore.total(all))));
            note("cancelled (trust " + trust0 + " -> " + trust1 + ") and broken by two missed payments (trust -> " + rel.trust + ")");

            // The agreement's end ends the contracts.
            dip.view(player, home.getID(), dim, "contract:" + town.id + ":buy:wheat:1");
            check(!Contracts.of(state, self.id).isEmpty(), "no contract to lapse");
            dip.view(player, home.getID(), dim, "break:" + agreement.id);
            svc.advanceDays(1);
            check(Contracts.of(state, self.id).isEmpty() && ledgerKeys(state, self, ai).contains("colonynations.ledger.contract_lapsed"),
                "breaking the Trade Agreement did not end the contract");

            // The page through its codec.
            view = dip.view(player, home.getID(), dim, "market:" + town.id + ":4");
            final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            NationsViewPayload.CODEC.encode(buf, view);
            final int bytes = buf.readableBytes();
            final NationsViewPayload back = NationsViewPayload.CODEC.decode(buf);
            check(actions(back.right()).equals(actions(view.right())), "the market page changed in transit");
            note("market page x4: " + view.right().size() + " rows, " + bytes + " bytes; board: "
                + dip.view(player, home.getID(), dim, "board").right().size() + " rows");

            // 6b. Emerald Economy Phase 2a part 2 (docs/economy/design.md 3.4, 8.2): barter between two barter modes.
            barter(svc, state, content, player, self, ai, home, town, dim);

            // 6c. Emerald Economy Phase 2b part 2 (docs/economy/design.md 13): a Market hut from each of the three packs
            // registers, takes a Merchant, shows on the Markets page; a Sapa Empire's Markets stay closed.
            markets(svc, state, content, player, self, home);

            // 7. Embargo.
            dip.adminSet(player, self, ai, -100.0, 0.0);
            svc.advanceDays(1);
            // Phase 2b part 1 (docs/economy/design.md 9.1, 9.2): the dawn priced the town and the market reads that price.
            check(town.priceFactor.size() == Resource.values().length && state.economy.priceHistory.containsKey(town.id),
                "the dawn did not price " + town.id + ": " + town.priceFactor);
            check(com.aexm.colonynations.trade.Prices.marketMultiplier(town, Resource.FOOD, 0.6) == town.priceFactor.get("food"),
                "the market does not read the dawn's food price");
            check(state.relation(self.id, ai.id).embargo, "no embargo at opinion -100");
            view = dip.view(player, home.getID(), dim, "market:" + town.id + ":1");
            check(actions(view.right()).stream().noneMatch(a -> a.startsWith("buy:")), "the market still sells under embargo");
            final String refused = dip.view(player, home.getID(), dim, "buy:" + town.id + ":bread:1").status().getString();
            check(trade.personTrade(player, town, true, "bread", 1).getString().equals(refused), "in person trade is not refused the same way");
            note("embargo: " + refused);

            // 8. Emerald Economy Phase 1b (docs/economy/design.md 2.5): the player's emeralds are items in the warehouse.
            economy(svc, state, content, player, self, ai, home);
        }

        private void economy(final NationsService svc, final WorldState state, final Content content, final ServerPlayer player, final Nation self,
                             final Nation ai, final IColony home)
        {
            final ItemStack emerald = new ItemStack(Items.EMERALD);
            final WarehouseStore store = svc.trade().warehouse(home);
            store.insert(new ItemStack(Items.EMERALD, 30));
            // a. The count reads the warehouse while it is loaded and never loads a chunk.
            check(EconomyService.countNow(svc) >= 1, "no player faction was counted");
            final int racks0 = store.count(emerald);
            final EconomyRecord.PlayerCount counted = state.economy.counts.get(self.id);
            check(counted != null && counted.emeralds == racks0, "counted " + (counted == null ? "nothing" : counted.emeralds) + ", the racks hold " + racks0);
            final BlockPos far = new BlockPos(HX + 1_000_000, 64, HZ + 1_000_000);
            check(!level.hasChunk(far.getX() >> 4, far.getZ() >> 4), "the far chunk is already loaded");
            check(WarehouseTreasury.countAt(level, java.util.Set.of(far)) == -1, "a rack in an unloaded chunk was counted");
            check(!level.hasChunk(far.getX() >> 4, far.getZ() >> 4), "counting loaded a chunk");
            // b. Losing a war's tribute term: the player owes a fifth of the emeralds counted, and nothing leaves on its own.
            final double share = content.peaceTerms.get("tribute").effect("treasuryShare");
            final double wealth = Treasury.wealth(state, self, state.day);
            Wars.applyTerm(state, content, "tribute", ai, self, state.day, NationsConfig.LEDGER_SIZE.get());
            final Due due = Dues.of(state, self.id).stream().filter(d -> d.creditor.equals("f:" + ai.id) && d.category.equals("reparations"))
                .findFirst().orElse(null);
            check(due != null && Math.abs(due.amount - Math.round(wealth * share * 100) / 100.0) < 0.011, "the tribute due is " + (due == null ? "missing"
                : due.amount) + ", expected a fifth of " + wealth);
            final int inv0 = player.getInventory().countItem(Items.EMERALD);
            advance(svc, 3);
            check(store.count(emerald) == racks0 && player.getInventory().countItem(Items.EMERALD) == inv0,
                "emeralds left the player without an action: racks " + racks0 + " -> " + store.count(emerald));
            // c. The player pays it from the Treasury page: inventory first, then the warehouse; the winner is credited.
            final double aiMoney = ai.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
            final int payable = Dues.payable(due);
            final double owed = due.amount;
            final NationsViewPayload page = svc.governments().view(player, home, self, "gov:treasury_pay:" + due.id);
            final int taken = inv0 + racks0 - player.getInventory().countItem(Items.EMERALD) - store.count(emerald);
            check(taken == payable, "paying took " + taken + " emeralds for a due of " + payable + ": " + page.status().getString());
            check(Math.abs(ai.treasury.getOrDefault(Treasury.CURRENCY, 0.0) - aiMoney - Math.min(payable, owed)) < 0.011, "the winner got "
                + (ai.treasury.getOrDefault(Treasury.CURRENCY, 0.0) - aiMoney) + " of " + Math.min(payable, owed));
            check(Dues.find(state, due.id) == null || Dues.find(state, due.id).amount < 1, "the due is still open: " + due.amount);
            note("economy: counted " + racks0 + " emeralds; tribute due " + payable + " paid from the page (" + page.status().getString() + ")");
            // d. Money paid to the player's faction arrives as exactly that many emerald items, once.
            final int racks1 = store.count(emerald);
            MoneyLedger.credit(state, Account.faction(self.id), 7, Category.ADMIN, state.day, "test");
            check(self.treasury.getOrDefault(Treasury.CURRENCY, 0.0) < 0.01, "a player's faction kept abstract emeralds");
            for (int i = 0; i < 10 && (state.economy.payouts.getOrDefault(self.id, 0.0) >= 1
                || caravans(state, self).stream().anyMatch(c -> c.kind == Caravan.Kind.PAY)); i++)
            {
                svc.advanceDays(1);
            }
            check(store.count(emerald) == racks1 + 7, "7 emeralds paid, the warehouse went from " + racks1 + " to " + store.count(emerald));
            advance(svc, 2);
            check(store.count(emerald) == racks1 + 7, "a delivery arrived twice: " + store.count(emerald));
            note("economy: 7 emeralds paid to the faction arrived once in the warehouse");
            // e. Phase 4a part 2 (design 6, 20.9): a minting government's Coin Mint strikes raw ore from the inventory up
            //    to the day's cap, from the Treasury page; the emeralds are owed to the faction until the dawn delivery.
            mint(svc, state, content, player, self, home);
        }

        private void mint(final NationsService svc, final WorldState state, final Content content, final ServerPlayer player, final Nation self,
                          final IColony home)
        {
            final String gov = self.government;
            try
            {
                self.government = "monarchy";
                check(EconomyService.mintRefusal(content, self) == null, "a Monarchy cannot mint: " + EconomyService.mintRefusal(content, self));
                check(player.getInventory().add(new ItemStack(Items.RAW_IRON, 20)), "the raw iron did not fit");
                check(player.getInventory().add(new ItemStack(Items.RAW_COPPER, 10)), "the raw copper did not fit");
                final double owed0 = state.economy.payouts.getOrDefault(self.id, 0.0);
                final double cap = EconomyService.mintCap(content, self);
                final NationsViewPayload page = svc.governments().view(player, home, self, "gov:" + com.aexm.colonynations.core.EconomyPages.MINT);
                final int iron = player.getInventory().countItem(Items.RAW_IRON);
                final int copper = player.getInventory().countItem(Items.RAW_COPPER);
                final double struck = com.aexm.colonynations.economy.mint.CoinMint.struck(state.economy, self.id, state.day);
                final double owed = state.economy.payouts.getOrDefault(self.id, 0.0) - owed0;
                check(iron < 20 && struck > 0 && struck <= cap + 1e-9, "minted " + struck + " of cap " + cap + ", raw iron left " + iron + ": "
                    + page.status().getString());
                check(Math.abs(owed - struck) < 0.011, "the faction is owed " + owed + " for " + struck + " struck");
                check(page.right().stream().anyMatch(r -> r.action() != null && r.action().equals("gov:" + com.aexm.colonynations.core.EconomyPages.MINT)),
                    "the Treasury page has no Mint button");
                check(struck > cap - 0.23, "the mint stopped at " + struck + " of " + cap + " with raw iron left");
                final NationsViewPayload again = svc.governments().view(player, home, self, "gov:" + com.aexm.colonynations.core.EconomyPages.MINT);
                check(Math.abs(com.aexm.colonynations.economy.mint.CoinMint.struck(state.economy, self.id, state.day) - struck) < 1e-9
                    && player.getInventory().countItem(Items.RAW_IRON) == iron && player.getInventory().countItem(Items.RAW_COPPER) == copper,
                    "a second press passed the cap: " + again.status().getString());
                self.government = "sapa_empire";
                check("no_mint".equals(EconomyService.mintRefusal(content, self)), "the Sapa Empire may mint");
                note("Coin Mint: struck " + struck + " of " + cap + " (raw iron " + (20 - iron) + ", raw copper " + (10 - copper) + "): "
                    + page.status().getString() + "; again: " + again.status().getString());
            }
            finally
            {
                self.government = gov;
                for (int i = 0; i < player.getInventory().getContainerSize(); i++)
                {
                    final ItemStack st = player.getInventory().getItem(i);
                    if (st.is(Items.RAW_IRON) || st.is(Items.RAW_COPPER))
                    {
                        player.getInventory().setItem(i, ItemStack.EMPTY);
                    }
                }
            }
        }

        /**
         * Spec 06 GameTest "Barter valuation is symmetric": the player's faction and the town's both barter, so the market
         * offers swaps valued by the shared table; a swap takes the player's goods from the warehouse at once and the
         * town's from its stock, moves no emeralds, and the town's goods arrive by caravan. The valuation gives the same
         * verdict whichever side offers. The governments are set for the swap only and put back before any day passes.
         */
        private void markets(final NationsService svc, final WorldState state, final Content content, final ServerPlayer player,
                             final Nation self, final IColony home)
        {
            final com.aexm.colonynations.settlement.Settlement probe = new com.aexm.colonynations.settlement.Settlement();
            probe.colonyId = home.getID();
            probe.dimension = level.dimension().location().toString();
            check(com.aexm.colonynations.core.MarketPages.marketLevel(probe) == 0, "a Market before any was placed");
            final var block = com.aexm.colonynations.markethut.MarketBuildings.MARKET_BLOCK.get();
            int i = 0;
            for (final Map.Entry<String, String> pack : com.aexm.colonynations.economy.market.MarketHut.PACK_NAMES.entrySet())
            {
                final int x = home.getCenter().getX() + 24 + 8 * i++;
                final int z = home.getCenter().getZ() + 24;
                final BlockPos pos = new BlockPos(x, com.aexm.colonynations.worldgen.TerrainProbe.baseHeight(level, x, z), z);
                final net.minecraft.world.level.block.state.BlockState bs = block.defaultBlockState();
                level.setBlock(pos, bs, 3);
                block.onBlockPlacedByBuildTool(level, pos, bs, player, new ItemStack(block), com.ldtteam.structurize.api.RotationMirror.NONE,
                    pack.getValue(), com.aexm.colonynations.economy.market.MarketHut.path(1));
                final com.minecolonies.api.colony.buildings.IBuilding b = home.getServerBuildingManager().getBuilding(pos);
                check(b instanceof com.aexm.colonynations.markethut.BuildingMarket, "the " + pack.getKey() + " Market registered as " + b);
                check(pack.getValue().equals(b.getStructurePack()), "Market pack " + b.getStructurePack());
                b.setBuildingLevel(1);
                final com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule work =
                    b.getModule(com.aexm.colonynations.markethut.MarketModules.MERCHANT_WORK);
                check(work != null && work.getModuleMax() == 1, "Merchant slots at level 1: " + (work == null ? null : work.getModuleMax()));
                final com.minecolonies.api.colony.ICitizenData c = home.getCitizenManager()
                    .spawnOrCreateCivilian((com.minecolonies.api.colony.ICitizenData) null, level, new ArrayList<>(List.of(pos.above())), true);
                check(c != null && work.assignCitizen(c), "the " + pack.getKey() + " Market did not hire");
                check(c.getJob() instanceof com.aexm.colonynations.markethut.JobMerchant, "the citizen's job is " + c.getJob());
                check(com.aexm.colonynations.core.MarketPages.marketLevel(probe) == 1, "the Markets page does not see the level-1 Market");
                if (i == 1)
                {
                    citizenTrade(svc, state, self, home, b, c, pos);
                }
                c.getEntity().ifPresent(e -> e.remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
                home.getCitizenManager().removeCivilian(c);
                b.destroy();
                level.removeBlock(pos, false);
                note("Market from " + pack.getValue() + " registered at level 1 and hired a Merchant");
            }
            check(com.aexm.colonynations.core.MarketPages.marketLevel(probe) == 0, "a Market is left after the stage");
            final java.util.List<com.aexm.colonynations.network.NationsViewPayload.Row> rows = new ArrayList<>();
            com.aexm.colonynations.core.MarketPages.page(rows, state, content, self);
            check(!rows.isEmpty(), "the Markets page is empty");
            final String gov = self.government;
            try
            {
                self.government = "sapa_empire";
                check("colonynations.market.closed.institution".equals(com.aexm.colonynations.economy.market.MarketHut.closedReason(content, self)),
                    "a Sapa Empire's Markets are open: " + com.aexm.colonynations.economy.market.MarketHut.closedReason(content, self));
                self.government = "monarchy";
                check(com.aexm.colonynations.economy.market.MarketHut.closedReason(content, self) == null, "a Monarchy's Markets are closed");
            }
            finally
            {
                self.government = gov;
            }
            note("Markets page " + rows.size() + " rows; the Sapa Empire never runs an internal market; PASSED");
        }

        /**
         * Emerald Economy Phase 3b (design 10.2, 10.3): a citizen with wages buys clothing from the Market's rack, which
         * loses the item; a citizen with no income is priced out and its happiness factor falls to 0.5; money is conserved.
         */
        private void citizenTrade(final NationsService svc, final WorldState state, final Nation self, final IColony home,
                                  final com.minecolonies.api.colony.buildings.IBuilding market, final com.minecolonies.api.colony.ICitizenData worker,
                                  final BlockPos pos)
        {
            final String dim = level.dimension().location().toString();
            com.aexm.colonynations.settlement.Settlement s = state.settlements.values().stream()
                .filter(x -> x.colonyId == home.getID() && dim.equals(x.dimension)).findFirst().orElse(null);
            final boolean temp = s == null;
            if (temp)
            {
                s = new com.aexm.colonynations.settlement.Settlement();
                s.id = "cnt_market_town";
                s.name = "Market Town";
                s.nation = self.id;
                s.playerOwned = true;
                s.colonyId = home.getID();
                s.dimension = dim;
                state.settlements.put(s.id, s);
            }
            final BlockPos rackPos = pos.offset(0, 0, 4);
            level.setBlock(rackPos, com.minecolonies.api.blocks.ModBlocks.blockRack.defaultBlockState(), 3);
            market.addContainerPosition(rackPos);
            final com.minecolonies.api.colony.ICitizenData idle = home.getCitizenManager()
                .spawnOrCreateCivilian((com.minecolonies.api.colony.ICitizenData) null, level, new ArrayList<>(List.of(pos.above())), true);
            final long d0 = state.day;
            final com.aexm.colonynations.economy.EconomyRecord rec = com.aexm.colonynations.economy.treasury.MoneyLedger.record(state);
            final String gov = self.government;
            try
            {
                self.government = "monarchy";
                check(level.getBlockEntity(rackPos) instanceof com.minecolonies.api.tileentities.AbstractTileEntityRack, "no rack at " + rackPos);
                final net.neoforged.neoforge.items.IItemHandlerModifiable inv =
                    ((com.minecolonies.api.tileentities.AbstractTileEntityRack) level.getBlockEntity(rackPos)).getInventory();
                inv.insertItem(0, new ItemStack(Items.LEATHER_CHESTPLATE), false);
                inv.insertItem(1, new ItemStack(Items.LEATHER_BOOTS), false);
                check(com.aexm.colonynations.core.CitizenTradeService.need(new ItemStack(Items.LEATHER_BOOTS))
                    == com.aexm.colonynations.economy.citizen.CitizenTrade.Need.CLOTHING, "leather boots are not clothing (tag colonynations:clothing)");
                check(com.aexm.colonynations.core.CitizenTradeService.need(new ItemStack(Items.COOKIE))
                    == com.aexm.colonynations.economy.citizen.CitizenTrade.Need.LUXURY, "a cookie is not luxury (tag colonynations:luxury)");
                final double drift0 = com.aexm.colonynations.economy.treasury.MoneySupply.drift(state);
                com.aexm.colonynations.economy.treasury.MoneyLedger.credit(state,
                    com.aexm.colonynations.economy.treasury.Account.payroll(s.id), 10, com.aexm.colonynations.economy.treasury.Category.WAGES, d0, "test");
                com.aexm.colonynations.core.CitizenTradeService.runNow(svc, s);
                state.day = d0 + 1;
                com.aexm.colonynations.economy.treasury.MoneyLedger.credit(state, com.aexm.colonynations.economy.treasury.Account.household(s.id,
                    worker.getUUID().toString()), 5, com.aexm.colonynations.economy.treasury.Category.WAGES, d0 + 1, "test");
                com.aexm.colonynations.core.CitizenTradeService.runNow(svc, s);
                final int left = inv.getStackInSlot(0).getCount() + inv.getStackInSlot(1).getCount();
                check(left == 1, "the worker bought " + (2 - left) + " clothing items, expected 1");
                final var ws = rec.citizens.get(s.id + "|" + worker.getUUID());
                final var is = rec.citizens.get(s.id + "|" + idle.getUUID());
                check(ws != null && Math.abs(ws.pp - 1) < 0.05, "the worker's purchasing power is " + (ws == null ? null : ws.pp));
                check(is != null && is.pp == 0, "the idle citizen's purchasing power is " + (is == null ? null : is.pp));
                final double fw = com.aexm.colonynations.core.CitizenTradeService.factorOf(worker);
                final double fi = com.aexm.colonynations.core.CitizenTradeService.factorOf(idle);
                check(Math.abs(fw - 1) < 0.05 && Math.abs(fi - 0.5) < 1e-6, "happiness factors worker " + fw + ", idle " + fi);
                check(Math.abs(com.aexm.colonynations.economy.treasury.MoneySupply.drift(state) - drift0) < 1e-6, "money drift moved from " + drift0
                    + " to " + com.aexm.colonynations.economy.treasury.MoneySupply.drift(state));
                note("Citizen trade: the worker (PP " + ws.pp + ", factor " + fw + ") bought clothing from the stall; the idle citizen is priced out"
                    + " (factor " + fi + "); money conserved");
                // design 18.3: a batch (at most 8 citizens) stays within 2 ms on the reference runner; one warm batch measured.
                com.aexm.colonynations.core.CitizenTradeService.runNow(svc, s);
                final long[] cost = com.aexm.colonynations.core.CitizenTradeService.cost();
                final double speed = RunnerSpeed.micros();
                final double limit = 2_000 * RunnerSpeed.factor(speed);
                note(String.format(java.util.Locale.ROOT, "Citizen trade cost: %d batches, last %d us, worst %d us (limit %.0f us; %s)", cost[0], cost[1],
                    cost[2], limit, RunnerSpeed.describe(speed)));
                check(cost[1] < limit, "a warm citizen batch took " + cost[1] + " us, over " + limit + " us");
            }
            finally
            {
                self.government = gov;
                state.day = d0;
                idle.getEntity().ifPresent(e -> e.remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
                home.getCitizenManager().removeCivilian(idle);
                com.aexm.colonynations.economy.citizen.CitizenTrade.forget(state, s, java.util.Set.of(), d0);
                final var payroll = com.aexm.colonynations.economy.treasury.Account.payroll(s.id);
                com.aexm.colonynations.economy.treasury.MoneyLedger.transferUpTo(state, payroll, com.aexm.colonynations.economy.treasury.Account.WORLD,
                    com.aexm.colonynations.economy.treasury.MoneyLedger.balance(state, payroll, d0), com.aexm.colonynations.economy.treasury.Category.OTHER,
                    d0, "test");
                rec.paydays.remove(s.id);
                level.removeBlock(rackPos, false);
                if (temp)
                {
                    state.settlements.remove(s.id);
                }
            }
        }

        private void barter(final NationsService svc, final WorldState state, final Content content, final ServerPlayer player, final Nation self,
                            final Nation ai, final IColony home, final Settlement town, final ResourceLocation dim)
        {
            final DiplomacyService dip = svc.diplomacy();
            final WarehouseStore store = svc.trade().warehouse(home);
            final String selfGov = self.government;
            final String aiGov = ai.government;
            self.government = "jarldom";
            ai.government = "clan_chiefdom";
            final Caravan in;
            final com.aexm.colonynations.economy.barter.BarterOffers.Offer offer;
            final int iron0;
            try
            {
                town.setStock(Resource.ORE, Math.max(town.stock(Resource.ORE), 60));
                Market.refresh(town, Resource.ORE);
                // Room for the cod (9 food units).
                town.setStock(Resource.FOOD, Math.min(town.stock(Resource.FOOD), Math.max(0, com.aexm.colonynations.sim.Economy.storageCap(town) - 20)));
                Market.refresh(town, Resource.FOOD);
                store.insert(new ItemStack(Items.COD, 64));
                store.insert(new ItemStack(Items.COD, 64));
                store.insert(new ItemStack(Items.COD, 64));
                NationsViewPayload view = dip.view(player, home.getID(), dim, "market:" + town.id + ":1");
                check(actions(view.right()).stream().anyMatch(a -> a.startsWith("barter:" + town.id + ":")), "the market offers no barter: "
                    + actions(view.right()));
                final com.aexm.colonynations.economy.barter.Valuation table = com.aexm.colonynations.economy.barter.Valuation.of(content);
                offer = com.aexm.colonynations.economy.barter.BarterOffers.offer(content, table,
                    com.aexm.colonynations.economy.barter.Barter.rules(content), town, svc.trade().warehouseGoods(store), 1, "iron_ingot", "cod");
                check(offer != null && offer.giveItems() == 144 && offer.wantItems() == 16, "the iron for cod swap is " + offer);
                final int cod0 = store.count(new ItemStack(Items.COD));
                iron0 = store.count(new ItemStack(Items.IRON_INGOT));
                final double ore0 = town.stock(Resource.ORE);
                final double purse0 = town.purse;
                final int emeralds0 = store.count(new ItemStack(Items.EMERALD));
                final List<Caravan> before = List.copyOf(caravans(state, self));
                final String said = dip.view(player, home.getID(), dim, "barter:" + town.id + ":iron_ingot:cod:1").status().getString();
                check(store.count(new ItemStack(Items.COD)) == cod0 - 144, "the swap took " + (cod0 - store.count(new ItemStack(Items.COD)))
                    + " cod: " + said);
                check(Math.abs(town.stock(Resource.ORE) - (ore0 - 1)) < 1e-6, "the town's ore went from " + ore0 + " to " + town.stock(Resource.ORE));
                check(town.purse == purse0 && store.count(new ItemStack(Items.EMERALD)) == emeralds0, "emeralds moved in a barter");
                final List<Caravan> fresh = caravans(state, self).stream().filter(c -> !before.contains(c)
                    || c.cargo.stream().anyMatch(k -> "iron_ingot".equals(k.good) || "cod".equals(k.good))).toList();
                in = fresh.stream().filter(c -> c.kind == Caravan.Kind.BUY && c.cargo.stream().anyMatch(k -> "iron_ingot".equals(k.good) && k.count >= 16))
                    .findFirst().orElse(null);
                check(in != null, "no caravan brings the iron");
                check(fresh.stream().anyMatch(c -> c.kind == Caravan.Kind.SELL && c.cargo.stream().anyMatch(k -> "cod".equals(k.good) && k.count >= 144)),
                    "no caravan takes the cod");
                // Symmetry: the same bundles judged from either side give the same verdict and gap.
                final java.util.Map<String, Integer> cod = java.util.Map.of("minecraft:cod", 144);
                final java.util.Map<String, Integer> iron = java.util.Map.of("minecraft:iron_ingot", 16);
                final var ab = com.aexm.colonynations.economy.barter.Barter.judge(table, com.aexm.colonynations.economy.barter.Barter.rules(content),
                    cod, iron, false);
                final var ba = com.aexm.colonynations.economy.barter.Barter.judge(table, com.aexm.colonynations.economy.barter.Barter.rules(content),
                    iron, cod, false);
                check(ab.fair() && ba.fair() && Math.abs(ab.gap() - ba.gap()) < 1e-9, "the valuation is not symmetric: " + ab + " / " + ba);
                note("barter: " + said);
            }
            finally
            {
                self.government = selfGov;
                ai.government = aiGov;
            }
            in.lost = false;
            for (int i = 0; i < 12 && state.caravans.contains(in); i++)
            {
                in.lost = false;
                svc.advanceDays(1);
            }
            check(store.count(new ItemStack(Items.IRON_INGOT)) >= iron0 + 16, "the iron did not arrive: " + store.count(new ItemStack(Items.IRON_INGOT)));
            note("barter: 16 iron ingots arrived for 144 cod; no emeralds moved");
        }

        private static List<Caravan> caravans(final WorldState state, final Nation self)
        {
            return state.caravans.stream().filter(c -> c.playerNation.equals(self.id)).toList();
        }

        private static void advance(final NationsService svc, final int days)
        {
            for (int i = 0; i < days; i++)
            {
                svc.advanceDays(1);
            }
        }

        private static List<String> actions(final List<NationsViewPayload.Row> rows)
        {
            return rows.stream().map(NationsViewPayload.Row::action).filter(a -> !a.isEmpty()).toList();
        }

        private static List<String> ledgerKeys(final WorldState state, final Nation self, final Nation ai)
        {
            return Ledger.read(state, self.id, ai.id, 100).stream().map(e -> e.key).toList();
        }

        private void forceLoad(final int x, final int z, final int radius)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }

        void release()
        {
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
        }
    }

    /** Phase 4 exit criteria: buy and sell with prices from B4; a caravan arrives after the computed days. */
    @GameTest(template = "empty", timeoutTicks = 100000, batch = "colonynations_phase4")
    public static void tradeLifecycle(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(100000);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
