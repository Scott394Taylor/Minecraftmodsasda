package com.aexm.colonynations.trade;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.Economy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 4 worked examples (docs/13-phase-4.md): markets, the town purse, caravans, contracts, trade opinion. */
class MarketTest
{
    private static final int CAP = 200;
    private static final Market.Terms CORDIAL = new Market.Terms(Standing.CORDIAL, false, false, false);

    private Content content;
    private WorldState state;
    private Nation player;
    private Nation ai;
    private Settlement village;

    @org.junit.jupiter.api.AfterEach
    void resetEconomy()
    {
        com.aexm.colonynations.economy.EconomySettings.reset();
    }

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        state = new WorldState();
        player = new Nation();
        player.id = "n1";
        player.kind = NationKind.PLAYER;
        player.name = "Hearthold";
        player.ownerUuid = "u1";
        ai = new Nation();
        ai.id = "n2";
        ai.name = "Aldford";
        ai.culture = "valeborn";
        ai.government = "polis";
        state.nations.put(player.id, player);
        state.nations.put(ai.id, ai);
        village = new Settlement();
        village.id = "s3";
        village.nation = ai.id;
        village.name = "Wickwick";
        village.population = 8;
        // 17 building levels and a level 1 warehouse: storage 50 + 10 x 17 + 60 = 280 per resource.
        village.buildings.add(new BuildingRecord("townhall", 2));
        village.buildings.add(new BuildingRecord("residence", 6));
        village.buildings.add(new BuildingRecord("farmer", 8));
        village.buildings.add(new BuildingRecord("warehouse", 1));
        village.setStock(Resource.FOOD, 100);
        village.setStock(Resource.ORE, 3);
        Market.refresh(village, Resource.FOOD);
        Market.refresh(village, Resource.ORE);
        state.settlements.put(village.id, village);
        state.nextId = 10;
    }

    private TradeGoodDef good(final String id)
    {
        return content.tradeGoods.get(id);
    }

    @Test
    void stockRoomAndPricesOfAVillage()
    {
        assertEquals(280, Economy.storageCap(village), 1e-9);
        assertEquals(56, Market.keep(village, Resource.FOOD), 1e-9, "a week of 8 citizens eating 1 food a day");
        assertEquals(44, Market.available(village, Resource.FOOD), "100 - 56");
        assertEquals(180, Market.room(village, Resource.FOOD), "280 - 100");
        assertEquals(3, Market.available(village, Resource.ORE), "nobody eats ore: all of it is for sale");

        final Market.Quote buy = Market.quoteBuy(good("bread"), "bread", village, CORDIAL, 1, 0);
        assertTrue(buy.ok());
        assertEquals(16, buy.items());
        assertEquals(0.25, buy.unitPrice(), 1e-9, "no need, no surplus, Cordial: the base price");
        assertEquals(4, buy.total(), "ceil(0.25 x 16)");
        final Market.Quote sell = Market.quoteSell(good("bread"), "bread", village, CORDIAL, 1, 0);
        assertEquals(0.2, sell.unitPrice(), 1e-9);
        assertEquals(3, sell.total(), "floor(0.2 x 16)");

        final Market.Quote cheap = Market.quoteSell(good("cobblestone"), "cobblestone", village, CORDIAL, 1, 0);
        assertEquals(Market.Refusal.WORTHLESS, cheap.refusal(), "16 cobblestone at 0.02 x 1.1? no: 0.016 x 16 = 0.26, less than one emerald");
        assertEquals(Market.Refusal.NO_STOCK, Market.quoteBuy(good("iron_ingot"), "iron_ingot", village, CORDIAL, 4, 0).refusal(), "only 3 lots of ore");
        assertEquals(Market.Refusal.HOSTILE,
            Market.quoteBuy(good("bread"), "bread", village, new Market.Terms(Standing.HOSTILE, false, false, false), 1, 0).refusal());
        assertEquals(Market.Refusal.EMBARGO,
            Market.quoteSell(good("bread"), "bread", village, new Market.Terms(Standing.ALLIED, true, false, true), 1, 0).refusal());
        assertEquals(Market.Refusal.UNKNOWN_GOOD, Market.quoteBuy(null, "nope", village, CORDIAL, 1, 0).refusal());
    }

    @Test
    void anExchangeRaisesWhatTheSellerGetsOnly()
    {
        // Emerald Economy Phase 4a part 3 (docs/economy/design.md 20.10): the capital Exchange's trade bonus (spec 08).
        final Market.Terms bonus = CORDIAL.withTrade(0.12);
        assertEquals(0.12, bonus.trade(), 1e-9);
        assertEquals(0, CORDIAL.trade(), 1e-9, "none by default");
        assertEquals(0.22, Market.quoteSell(good("bread"), "bread", village, bonus, 1, 0).unitPrice(), 1e-9, "round2(0.2 x 1.12)");
        assertEquals(14, Market.quoteSell(good("bread"), "bread", village, bonus, 4, 0).total(), "floor(0.22 x 64)");
        assertEquals(12, Market.quoteSell(good("bread"), "bread", village, CORDIAL, 4, 0).total(), "floor(0.2 x 64) without it");
        assertEquals(0.25, Market.quoteBuy(good("bread"), "bread", village, bonus, 1, 0).unitPrice(), 1e-9, "buying is unchanged");
        assertEquals(0.25, Market.quoteSell(good("bread"), "bread", village, bonus.withFair(0.9), 1, 0).unitPrice(), 1e-9,
            "with a fair: round2(0.2 x 1.1 x 1.12) = round2(0.2464)");
        assertEquals(0.12, bonus.withFair(0.9).trade(), 1e-9, "the fair keeps the bonus");
        assertEquals(0, CORDIAL.withTrade(Double.NaN).trade(), 1e-9, "NaN counts as no bonus");
    }

    @Test
    void tradingMovesStockPurseAndPrice()
    {
        // Emerald Economy Phase 4b part 2 (D-E34): by default a purse no longer refills by itself.
        assertEquals(32, Market.purse(village, 0), 1e-9);
        assertEquals(32, Market.purse(village, 3), 1e-9, "no refill with economy.money.legacyPurseIncome off");
        // The legacy refill (the pre-06 behaviour, still a config switch): cap 32 + 4 x 8 = 64, +3 a day (1 + 0.25 x 8).
        com.aexm.colonynations.economy.EconomySettings.set(com.aexm.colonynations.economy.EconomySettings.DEFAULT.withPurseRefill(true));
        village.purseDay = 0;
        assertEquals(41, Market.purse(village, 3), 1e-9);
        assertEquals(64, Market.purse(village, 100), 1e-9, "capped");

        final Market.Quote buy = Market.quoteBuy(good("bread"), "bread", village, CORDIAL, 4, 100);
        assertEquals(16, buy.total(), "4 lots x 16 bread x 0.25");
        Market.sold(village, good("bread"), buy, 100);
        assertEquals(96, village.stock(Resource.FOOD), 1e-9);
        assertEquals(80, Market.purse(village, 100), 1e-9, "64 + 16: income stops at the cap, sales do not");

        // Selling 44 lots more would leave the town below its week of food: it needs food now and pays more.
        village.setStock(Resource.FOOD, 28);
        Market.refresh(village, Resource.FOOD);
        assertEquals(0.5, village.need(Resource.FOOD), 1e-9, "(56 - 28) / 56");
        assertEquals(0, Market.available(village, Resource.FOOD));
        final Market.Quote dear = Market.quoteSell(good("bread"), "bread", village, CORDIAL, 1, 100);
        assertEquals(0.26, dear.unitPrice(), 1e-9, "0.25 x (1 + 0.6 x 0.5) = 0.325 -> 0.33 to buy, x 0.8 = 0.26 to sell");
        assertEquals(4, dear.total(), "floor(0.26 x 16) = 4");
        Market.paid(village, dear.total(), 100);
        Market.received(village, Resource.FOOD, dear.units());
        assertEquals(29, village.stock(Resource.FOOD), 1e-9);
        assertEquals(76, Market.purse(village, 100), 1e-9);

        // An empty purse buys nothing.
        village.purse = 2;
        assertEquals(Market.Refusal.NO_PURSE, Market.quoteSell(good("bread"), "bread", village, CORDIAL, 1, 100).refusal());
    }

    @Test
    void tradeMakesFriends()
    {
        final Relation r = state.relationOrCreate(player.id, ai.id);
        Market.recordTrade(r, 16, 0);
        Market.recordTrade(r, 16, 0);
        final double after = Market.recordTrade(r, 16, 0);
        assertEquals(48, r.tradeVolume, 1e-9);
        assertEquals(4.16, after, 1e-9, "3 x ln(1 + 48 / 16) = 3 x ln 4");
        assertEquals(1, r.modifiers.size(), "refreshed, not stacked");
        assertEquals(4.16, Relations.opinion(r, 0) - r.base, 1e-9);
        assertEquals(24, Market.decayedVolume(48, 0, 15), 1e-9, "halves every 15 days");
        assertEquals(12, Market.tradeOpinion(100000), 1e-9, "capped at +12");

        final Reputation rep = new Reputation();
        assertEquals(Market.tradeOpinion(32), Market.recordTrade(rep, 32, 5), 1e-9);
        assertEquals(1, rep.modifiers.size());
    }

    @Test
    void caravansTravelMergeAndCanBeLost()
    {
        // 2500 blocks: 3 whole days, risk 0.05; a roll of 0.04 loses it, 0.06 does not.
        final Caravan lost = Caravans.send(state, Caravan.Kind.BUY, village.id, ai.id, player.id, 7, "minecraft:overworld", "u1", "Scott", 2500, 1000,
            0.02, false, 0.04, 10);
        assertEquals(13, lost.arriveDay);
        assertEquals(0.05, lost.risk, 1e-9);
        assertTrue(lost.lost);
        Caravans.load(lost, "bread", "minecraft:bread", 16, 1);
        assertSame(lost, Caravans.joinable(state, Caravan.Kind.BUY, village.id, player.id, 7, 10), "same route, same day: one caravan");
        Caravans.load(lost, "bread", "minecraft:bread", 64, 4);
        Caravans.load(lost, "wheat", "minecraft:wheat", 16, 1);
        assertEquals(2, lost.cargo.size());
        assertEquals(80, lost.cargo.get(0).count);
        assertEquals(96, lost.items());
        assertNull(Caravans.joinable(state, Caravan.Kind.BUY, village.id, player.id, 7, 11), "tomorrow's purchases need a new caravan");
        assertNull(Caravans.joinable(state, Caravan.Kind.SELL, village.id, player.id, 7, 10));
        assertEquals("cargo:minecraft:bread=80,minecraft:wheat=16", Caravans.cargoArg(lost));

        final Caravan safe = Caravans.send(state, Caravan.Kind.SELL, village.id, ai.id, player.id, 7, "minecraft:overworld", "u1", "Scott", 2500, 1000,
            0.02, true, 0.09, 10);
        assertEquals(0.08, safe.risk, 1e-9, "hostile land: 0.05 x 1.5 = 0.075, rounded");
        assertFalse(safe.lost, "a roll of 0.09 is above the risk");
        final Caravan pay = Caravans.send(state, Caravan.Kind.PAY, village.id, ai.id, player.id, 7, "minecraft:overworld", "u1", "Scott", 2500, 1000,
            0.5, false, 0.0, 10);
        assertEquals(10, pay.arriveDay, "a payment is put into the warehouse the same day");
        assertFalse(pay.lost);
        assertEquals(List.of(pay), Caravans.due(state, 10));
        assertEquals(3, Caravans.due(state, 13).size());
        assertEquals(1, Caravans.days(400, 1000), "at least a day");
        assertEquals(3, Caravans.of(state, player.id).size());
    }

    @Test
    void contractsDeliverBreakAndLapse()
    {
        // No agreement, no contract.
        final Market.Quote q = Market.quoteBuy(good("bread"), "bread", village,
            new Market.Terms(Standing.CORDIAL, true, false, false), 1, 0);
        assertEquals(0.24, q.unitPrice(), 1e-9, "0.25 x 0.95 = 0.2375, rounded");
        assertEquals(4, q.total(), "ceil(0.24 x 16) = ceil(3.84)");
        assertEquals("colonynations.trade.refusal.no_agreement", Contracts.refusal(state, content, player.id, ai.id, q, 0));
        Treaties.sign(state, content, content.treaties.get("trade_agreement"), player.id, ai.id, 0, CAP);
        assertNull(Contracts.refusal(state, content, player.id, ai.id, q, 0));

        final Contract c = Contracts.sign(state, Contract.Kind.BUY, q, "minecraft:bread", player.id, ai.id, village.id, 7, "minecraft:overworld",
            "u1", "Scott", 0, CAP);
        assertEquals(1, c.nextDay, "first delivery the next day");
        assertEquals(4, c.price);
        assertEquals(List.of(c), Contracts.due(state, 1));
        assertEquals(Contracts.Outcome.DELIVERED, Contracts.delivered(state, c, 1, CAP));
        assertEquals(8, c.nextDay);
        assertEquals(Contracts.Outcome.SHORT, Contracts.townShort(state, c, 8, CAP));
        assertEquals(Contracts.Outcome.DELIVERED, Contracts.delivered(state, c, 15, CAP));
        assertEquals(Contracts.Outcome.MISSED, Contracts.playerMissed(state, c, 22, CAP));
        assertEquals(Contracts.Outcome.DELIVERED, Contracts.delivered(state, c, 29, CAP), "a delivery resets the misses");
        final Relation r = state.relation(player.id, ai.id);
        final double trustBefore = r.trust;
        assertEquals(Contracts.Outcome.COMPLETED, Contracts.delivered(state, c, 36, CAP));
        assertTrue(state.contracts.isEmpty());
        assertEquals(trustBefore + 5 * (1 - trustBefore / 100), r.trust, 1e-9, "four deliveries: a kept agreement");

        // Two misses in a row break it.
        final Contract d = Contracts.sign(state, Contract.Kind.SELL, Market.quoteSell(good("bread"), "bread", village, CORDIAL, 1, 40),
            "minecraft:bread", player.id, ai.id, village.id, 7, "minecraft:overworld", "u1", "Scott", 40, CAP);
        final double trust = r.trust;
        Contracts.playerMissed(state, d, 41, CAP);
        assertEquals(Contracts.Outcome.BROKEN, Contracts.playerMissed(state, d, 48, CAP));
        assertEquals(trust - 10, r.trust, 1e-9);
        assertTrue(r.modifiers.stream().anyMatch(m -> m.reason.equals(Contracts.BROKEN_REASON) && m.amount == -10));

        // Two shortfalls end it without blame; four contracts is the limit; the agreement's end ends them all.
        final Contract e = Contracts.sign(state, Contract.Kind.BUY, q, "minecraft:bread", player.id, ai.id, village.id, 7, "minecraft:overworld", "u1",
            "Scott", 50, CAP);
        final double trust2 = r.trust;
        Contracts.townShort(state, e, 51, CAP);
        assertEquals(Contracts.Outcome.ENDED, Contracts.townShort(state, e, 58, CAP));
        assertEquals(trust2, r.trust, 1e-9);
        for (int i = 0; i < Contracts.MAX_PER_NATION; i++)
        {
            Contracts.sign(state, Contract.Kind.BUY, q, "minecraft:bread", player.id, ai.id, village.id, 7, "minecraft:overworld", "u1", "Scott", 52, CAP);
        }
        assertEquals("colonynations.trade.refusal.too_many", Contracts.refusal(state, content, player.id, ai.id, q, 52));
        state.treaties.clear();
        assertEquals(4, Contracts.lapse(state, content, 61, CAP).size());
        assertTrue(state.contracts.isEmpty());
        final List<String> keys = Ledger.read(state, player.id, ai.id, 100).stream().map((LedgerEntry x) -> x.key).toList();
        assertTrue(keys.containsAll(List.of("colonynations.ledger.contract_signed", "colonynations.ledger.contract_done",
            "colonynations.ledger.contract_missed", "colonynations.ledger.contract_broken", "colonynations.ledger.contract_short",
            "colonynations.ledger.contract_ended", "colonynations.ledger.contract_lapsed")), keys.toString());
    }

    @Test
    void caravansContractsAndPursesAreSaved()
    {
        Market.purse(village, 4);
        final Caravan c = Caravans.send(state, Caravan.Kind.BUY, village.id, ai.id, player.id, 7, "minecraft:overworld", "u1", "Scott", 1000, 1000,
            0.02, false, 0.9, 4);
        Caravans.load(c, "bread", "minecraft:bread", 16, 1);
        Treaties.sign(state, content, content.treaties.get("trade_agreement"), player.id, ai.id, 0, CAP);
        Contracts.sign(state, Contract.Kind.SELL, Market.quoteSell(good("bread"), "bread", village, CORDIAL, 1, 4), "minecraft:bread", player.id,
            ai.id, village.id, 7, "minecraft:overworld", "u1", "Scott", 4, CAP);
        Market.recordTrade(state.relationOrCreate(player.id, ai.id), 20, 4);

        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(1, back.caravans.size());
        assertEquals(Caravan.Kind.BUY, back.caravans.get(0).kind);
        assertEquals(16, back.caravans.get(0).cargo.get(0).count);
        assertEquals(1, back.contracts.size());
        assertEquals(Contract.Kind.SELL, back.contracts.get(0).kind);
        assertEquals(32, back.settlement(village.id).purse, 1e-9);
        assertEquals(4, back.settlement(village.id).purseDay);
        assertEquals(20, back.relation(player.id, ai.id).tradeVolume, 1e-9);

        // A save from Phase 3 has none of these fields.
        final WorldState old = WorldStateJson.read("{\"schema\":1,\"day\":3,\"settlements\":{\"s1\":{\"id\":\"s1\",\"name\":\"Old\"}},"
            + "\"relations\":{\"n1|n2\":{\"a\":\"n1\",\"b\":\"n2\"}}}", w -> { });
        assertNotNull(old.caravans);
        assertNotNull(old.contracts);
        assertEquals(-1, old.settlement("s1").purse, 1e-9);
        assertEquals(-1, old.relation("n1", "n2").tradeDay);
    }
}
