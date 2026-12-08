package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.DecreeDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.decree.DecreeRecord;
import com.aexm.colonynations.overhaul.decree.Decrees;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.WorldSim;
import com.google.gson.Gson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Provincial Decrees part 2 (spec 10 Phase 4 part 2; docs/overhaul/design.md 7.2): the 15 later decrees and the terms they
 * brought: levies and rents, a pledge and its repayment, plunder, resettlement, famine relief, timber and ore, defence by
 * water, price standards, the conquered and water scopes and the largest and smallest targets.
 */
class DecreesPart2Test
{
    private static final String DIM = "minecraft:overworld";
    private static final double EPS = 1e-9;

    @AfterEach
    void reset()
    {
        Decrees.settings = Decrees.Settings.defaults();
        Governors.settings = Governors.Settings.defaults();
        PublicOrder.settings = PublicOrder.Settings.defaults();
        Allegiance.settings = Allegiance.Settings.defaults();
        EconomySettings.set(null);
    }

    private static Content content()
    {
        return TestContent.get();
    }

    private static Nation faction(final WorldState st, final String id, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.culture = content().cultures.keySet().iterator().next();
        n.government = government;
        n.gov = new GovState();
        n.gov.seed = 42;
        n.gov.authority = 0;
        n.gov.influence = 50;
        n.gov.council.put(Council.STEWARD, "Ada");
        n.gov.council.put(Council.MARSHAL, "Bors");
        st.nations.put(id, n);
        return n;
    }

    /** A town at chunk {@code chunkX}, chunk z 4 (SiteTiersTest's strip: chunks 0..15 province p1, 16..39 province p2). */
    private static Settlement town(final WorldState st, final Nation n, final String id, final int chunkX, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = chunkX * 16 + 8;
        s.z = 72;
        s.population = people;
        s.morale = 50;
        s.state = SettlementState.ABSTRACT;
        s.tier = SettlementTier.TOWN;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.purse = 100;
        s.purseDay = 1;
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    /** Faction a: capital da_cap (40 people, region rA) and da_b (20, rB) in province p1, da_c (30, rC) in p2. */
    private static WorldState world(final String government, final RegionStore store)
    {
        final WorldState st = new WorldState();
        st.day = 1;
        final Nation a = faction(st, "a", government);
        a.treasury.put(MoneyLedger.CURRENCY, 100.0);
        town(st, a, "da_cap", 2, 40);
        town(st, a, "da_b", 12, 20);
        town(st, a, "da_c", 20, 30);
        Governors.keys(st, stores(store));
        return st;
    }

    private static WorldState world(final String government)
    {
        return world(government, SiteTiersTest.store());
    }

    private static RegionRules.Stores stores(final RegionStore store)
    {
        return dim -> DIM.equals(dim) ? store : null;
    }

    /** a owns p1 whole, nobody p2. */
    private static final Decrees.Owners P1_A = (dim, province) -> DIM.equals(dim) && "p1".equals(province) ? "a" : null;

    private static String p1(final WorldState st)
    {
        return st.overhaul.orders.get("da_cap").province;
    }

    private static double treasury(final WorldState st)
    {
        return st.nation("a").treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0);
    }

    private static DecreeRecord issue(final WorldState st, final String decree)
    {
        final Decrees.Issued is = Decrees.issue(st, content(), P1_A, st.nation("a"), p1(st), decree, 1);
        assertEquals(Decrees.Verdict.OK, is.verdict(), decree);
        return is.decree();
    }

    @Test
    void theFifteenLaterDecreesAreThereWithTheirGovernmentsAndEveryGovernmentHasTwoOrMore()
    {
        final Content c = content();
        final Map<String, String> later = Map.ofEntries(
            Map.entry("afforestation", "monarchy"), Map.entry("scutage", "monarchy"), Map.entry("ship_levy", "jarldom"),
            Map.entry("reserve_rice", "shogunate"), Map.entry("open_the_storehouses", "sapa_empire"),
            Map.entry("mitma_resettlement", "sapa_empire"), Map.entry("cleruchy", "polis"), Map.entry("athenian_standards", "polis"),
            Map.entry("hosting", "clan_chiefdom"), Map.entry("demand_tribute", "holy_lordship"),
            Map.entry("pledge_an_amt", "ecclesiastical_principality"), Map.entry("lease_the_urbura", "mining_free_town"),
            Map.entry("war_levy_on_estates", "military_order_state"), Map.entry("border_reise", "military_order_state"),
            Map.entry("surgun_resettlement", "sultanate"));
        later.forEach((id, gov) -> {
            final DecreeDef d = c.decrees.get(id);
            assertNotNull(d, id);
            assertEquals(gov, d.government, id);
            assertFalse(d.sources.isEmpty(), id + " cites its sources");
        });
        assertEquals("largest", c.decrees.get("pledge_an_amt").target);
        assertEquals("smallest", c.decrees.get("surgun_resettlement").target);
        assertEquals(10, c.decrees.get("hosting").durationDays);
        assertEquals(10, c.decrees.get("border_reise").durationDays);
        assertEquals(30, c.decrees.get("surgun_resettlement").durationDays);
        for (final String gov : c.governments.keySet())
        {
            assertTrue(c.decrees.values().stream().filter(d -> gov.equals(d.government)).count() >= 2, gov);
        }
    }

    @Test
    void aLevyMovesMoneyFromEachTownsPurseAndARentComesFromOutside()
    {
        final WorldState st = world("monarchy");
        issue(st, "scutage");
        final double before = treasury(st);
        Decrees.settings = new Decrees.Settings(true, false, 2, 10, 10);
        Decrees.day(st, content(), P1_A, 1, 2);
        // 0.5 an emerald per 10 people: 40 -> 2, 20 -> 1; da_c is in another province.
        assertEquals(98, st.settlement("da_cap").purse, 1e-6);
        assertEquals(99, st.settlement("da_b").purse, 1e-6);
        assertEquals(100, st.settlement("da_c").purse, 1e-6);
        assertEquals(before + 3, treasury(st), 1e-6);
        Decrees.day(st, content(), P1_A, 1, 2);
        assertEquals(before + 3, treasury(st), 1e-6, "once a day");

        // A purse pays what it holds.
        st.settlement("da_b").purse = 0.4;
        Decrees.day(st, content(), P1_A, 2, 3);
        assertEquals(0, st.settlement("da_b").purse, 1e-6);
        assertEquals(before + 3 + 2 + 0.4, treasury(st), 1e-6);

        final WorldState mine = world("mining_free_town");
        issue(mine, "lease_the_urbura");
        final double m = treasury(mine);
        Decrees.settings = new Decrees.Settings(true, false, 2, 10, 10);
        Decrees.day(mine, content(), P1_A, 1, 2);
        assertEquals(m + 2, treasury(mine), 1e-6, "2 emeralds of rent a day");
        assertEquals(100, mine.settlement("da_cap").purse, 1e-6, "the rent comes from outside");
    }

    @Test
    void aPledgeIsPaidOnIssueAndBackOnRevokeOrLapseButNotWhenTheLandIsLost()
    {
        final WorldState st = world("ecclesiastical_principality");
        final double before = treasury(st);
        final DecreeRecord d = issue(st, "pledge_an_amt");
        assertEquals("da_b", d.target, "the largest town that is not the faction capital");
        assertEquals(20, d.lump, EPS, "10 an emerald per 10 people of da_b");
        assertEquals(before + 20, treasury(st), 1e-6);
        assertEquals(0, OverhaulHooks.taxFactor(st, st.settlement("da_b")), EPS, "the pledged town's tax goes to the holder");
        assertEquals(1, OverhaulHooks.taxFactor(st, st.settlement("da_cap")), EPS);
        Decrees.revoke(st, st.nation("a"), p1(st), "pledge_an_amt", 2);
        assertEquals(before, treasury(st), 1e-6, "redeemed");

        // Lapsed for want of Influence: redeemed too.
        st.overhaul.decreeCooldowns.clear();
        final DecreeRecord again = issue(st, "pledge_an_amt");
        assertEquals(before + 20, treasury(st), 1e-6);
        st.nation("a").gov.influence = 0;
        final List<Decrees.News> lapsed = Decrees.day(st, content(), P1_A, 40, again.influenceDue);
        assertEquals(Decrees.End.INFLUENCE, lapsed.get(0).end());
        assertEquals(before, treasury(st), 1e-6);

        // The province lost: the holder keeps the money.
        st.nation("a").gov.influence = 50;
        issue(st, "pledge_an_amt");
        final List<Decrees.News> lost = Decrees.day(st, content(), (dim, p) -> null, 41, 41);
        assertEquals(Decrees.End.LOST, lost.get(0).end());
        assertEquals(before + 20, treasury(st), 1e-6);
    }

    @Test
    void plunderPaysOnceByThePeopleOfTheProvince()
    {
        final WorldState st = world("military_order_state");
        st.nation("a").gov.legitimacy = 50;
        final double before = treasury(st);
        final DecreeRecord d = issue(st, "border_reise");
        // 2 emeralds per 10 people of da_cap (40) and da_b (20)
        assertEquals(before + 12, treasury(st), 1e-6);
        assertEquals(53, st.nation("a").gov.legitimacy, EPS);
        assertEquals(11, d.until, "ten days");
        assertEquals(0.5, Decrees.factor(st, st.settlement("da_b"), Decrees.GARRISON), EPS);
        Decrees.settings = new Decrees.Settings(true, false, 2, 10, 10);
        Decrees.day(st, content(), P1_A, 2, 2);
        assertEquals(before + 12 - 1, treasury(st), 1e-6, "once, then only the upkeep");
    }

    @Test
    void resettlementMovesPeopleToTheSmallestSimulatedTownOnce()
    {
        final WorldState st = world("sultanate");
        final DecreeRecord d = issue(st, "surgun_resettlement");
        assertEquals("da_b", d.target, "the smallest");
        assertEquals(36, st.settlement("da_cap").population, "a tenth of 40 left");
        assertEquals(24, st.settlement("da_b").population);
        assertEquals(30, st.settlement("da_c").population, "another province");
        assertEquals(31, d.until);
        assertEquals(0, OverhaulHooks.taxFactor(st, st.settlement("da_b")), EPS, "the newcomers pay no tax there");
        assertEquals(-1, Decrees.effect(st, st.settlement("da_cap"), Decrees.HAPPINESS), EPS);
        Decrees.settings = new Decrees.Settings(true, false, 2, 10, 10);
        Decrees.day(st, content(), P1_A, 2, 2);
        assertEquals(36, st.settlement("da_cap").population, "once");

        // A real colony is neither moved nor a target, and a town keeps one person.
        final WorldState real = world("sultanate");
        real.settlement("da_b").state = SettlementState.REAL;
        real.settlement("da_cap").population = 1;
        final DecreeRecord r = issue(real, "surgun_resettlement");
        assertEquals("da_cap", r.target, "the only simulated town");
        assertEquals(20, real.settlement("da_b").population);
        assertEquals(1, real.settlement("da_cap").population);
    }

    @Test
    void famineReliefComesFromAReserveOrFromTheCapital()
    {
        final WorldState st = world("shogunate");
        issue(st, "reserve_rice");
        final Settlement b = st.settlement("da_b");
        b.setStock(Resource.FOOD, 0);
        Decrees.feed(st, b, 4);
        assertEquals(12, b.stock(Resource.FOOD), EPS, "3 days of need");
        Decrees.feed(st, b, 4);
        assertEquals(12, b.stock(Resource.FOOD), EPS, "no famine above one day's need");
        assertEquals(1.2, OverhaulHooks.priceFactor(st, b, Resource.FOOD), EPS);
        assertEquals(1.0, OverhaulHooks.priceFactor(st, b, Resource.WOOD), EPS);

        final WorldState sapa = world("sapa_empire");
        issue(sapa, "open_the_storehouses");
        final Settlement cap = sapa.settlement("da_cap");
        final Settlement sb = sapa.settlement("da_b");
        cap.setStock(Resource.FOOD, 10);
        sb.setStock(Resource.FOOD, 1);
        Decrees.feed(sapa, sb, 4);
        assertEquals(11, sb.stock(Resource.FOOD), EPS, "all the capital holds, up to 12");
        assertEquals(0, cap.stock(Resource.FOOD), EPS);
        Decrees.feed(sapa, cap, 4);
        assertEquals(0, cap.stock(Resource.FOOD), EPS, "the capital does not feed itself");
    }

    @Test
    void priceStandardsReachEveryResourceAndCombineWithFoodPrice()
    {
        final WorldState st = world("polis");
        st.nation("a").gov.authority = 34;
        issue(st, "athenian_standards");
        final Settlement b = st.settlement("da_b");
        for (final Resource r : Resource.values())
        {
            assertEquals(0.95, OverhaulHooks.priceFactor(st, b, r), EPS, r.name());
        }
        issue(st, "grain_distribution");
        assertEquals(0.95 * 1.1, OverhaulHooks.priceFactor(st, b, Resource.FOOD), EPS);
        assertEquals(1.0, OverhaulHooks.priceFactor(st, st.settlement("da_c"), Resource.WOOD), EPS, "another province");
    }

    @Test
    void conqueredAndWaterTermsReachOnlyTheirTowns()
    {
        final WorldState st = world("sapa_empire");
        st.overhaul.orders.get("da_b").captured = 5;
        issue(st, "mitma_resettlement");
        assertEquals(10, Decrees.effect(st, st.settlement("da_b"), Decrees.ALLEGIANCE), EPS);
        assertEquals(-1, Decrees.effect(st, st.settlement("da_b"), Decrees.HAPPINESS), EPS);
        assertEquals(0, Decrees.effect(st, st.settlement("da_cap"), Decrees.ALLEGIANCE), EPS, "never captured");

        final RegionStore store = SiteTiersTest.store();
        final WorldState dry = world("jarldom", store);
        assertFalse(dry.overhaul.orders.get("da_b").water);
        final int fish = List.of(com.aexm.colonynations.overhaul.region.CellResult.RESOURCES).indexOf("fish");
        store.regionAt(12, 4).sums[fish] = 1;
        Governors.keys(dry, stores(store));
        assertTrue(dry.overhaul.orders.get("da_b").water, "rB has a wet parcel");
        assertFalse(dry.overhaul.orders.get("da_cap").water);
        assertTrue(Governors.water(store, dry.settlement("da_b")));
        assertFalse(Governors.water(null, dry.settlement("da_b")));
        issue(dry, "ship_levy");
        assertEquals(0.25, Decrees.effect(dry, dry.settlement("da_b"), Decrees.DEFENCE), EPS);
        assertEquals(0, Decrees.effect(dry, dry.settlement("da_cap"), Decrees.DEFENCE), EPS);
        store.regionAt(12, 4).sums[fish] = 0;
        store.regionAt(2, 4).island = true;
        Governors.keys(dry, stores(store));
        assertEquals(0.25, Decrees.effect(dry, dry.settlement("da_cap"), Decrees.DEFENCE), EPS, "an island");
    }

    @Test
    void timberAndOreTermsChangeTheSimulatedDaysOutput()
    {
        final double plain = woodAfterADay("monarchy", null, Resource.WOOD);
        final double forest = woodAfterADay("monarchy", "afforestation", Resource.WOOD);
        assertTrue(forest > plain + 0.1, "Afforestation: " + plain + " -> " + forest);
        assertTrue(forest <= plain + 0.2 * 6 * 1.5 + 1e-6, "at most a fifth more of 6 wood a day: " + plain + " -> " + forest);
        final double ore = woodAfterADay("mining_free_town", null, Resource.ORE);
        final double leased = woodAfterADay("mining_free_town", "lease_the_urbura", Resource.ORE);
        assertTrue(leased < ore - 0.1, "Lease the Urbura: " + ore + " -> " + leased);
    }

    /** {@code r}'s stock of da_b (lumberjack and miner level 2, 50 of each to start) after one simulated day. */
    private static double woodAfterADay(final String government, final String decree, final Resource r)
    {
        final WorldState st = world(government);
        if (decree != null)
        {
            issue(st, decree);
        }
        final Settlement b = st.settlement("da_b");
        b.buildings.add(new BuildingRecord("lumberjack", 2));
        b.buildings.add(new BuildingRecord("miner", 2));
        b.setStock(Resource.WOOD, 50);
        b.setStock(Resource.ORE, 50);
        b.setStock(Resource.FOOD, 200);
        b.lastSimDay = 0;
        st.day = 1;
        WorldSim.catchUp(st, content(), b, 30);
        return b.stock(r);
    }

    @Test
    void everyGovernmentsAiScoresItsDecreesAndIssuesAtMostOne()
    {
        for (final String gov : new TreeSet<>(content().governments.keySet()))
        {
            final WorldState st = world(gov);
            final Nation a = st.nation("a");
            a.gov.authority = 100;
            st.overhaul.orders.get("da_cap").po = -40;
            st.overhaul.orders.get("da_b").po = -40;
            long day = 1;
            while (!Ministries.councilDay(a, day))
            {
                day++;
            }
            final List<Decrees.News> news = Decrees.day(st, content(), P1_A, 1, day);
            assertTrue(news.size() <= 1, gov);
            for (final DecreeRecord d : st.overhaul.decrees.values())
            {
                final DecreeDef def = content().decrees.get(d.decree);
                assertTrue(def.shared() || gov.equals(def.government), gov + " issued " + d.decree);
            }
        }
    }

    @Test
    void theLumpSurvivesASaveRoundTrip()
    {
        final WorldState st = world("ecclesiastical_principality");
        issue(st, "pledge_an_amt");
        final Gson gson = new Gson();
        final com.aexm.colonynations.overhaul.border.OverhaulRecord back =
            gson.fromJson(gson.toJson(st.overhaul), com.aexm.colonynations.overhaul.border.OverhaulRecord.class);
        back.repair();
        assertEquals(Set.of(Decrees.key(p1(st), "pledge_an_amt")), back.decrees.keySet());
        assertEquals(20, back.decrees.values().iterator().next().lump, EPS);
        back.decrees.values().iterator().next().lump = Double.NaN;
        back.repair();
        assertEquals(0, back.decrees.values().iterator().next().lump, EPS, "a damaged sum is dropped");
    }
}
