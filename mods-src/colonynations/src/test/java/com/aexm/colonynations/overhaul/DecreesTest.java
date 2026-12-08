package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.DecreeDef;
import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.border.OverhaulRecord;
import com.aexm.colonynations.overhaul.decree.DecreeRecord;
import com.aexm.colonynations.overhaul.decree.Decrees;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.OrderRecord;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.google.gson.Gson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Provincial Decrees (spec 10 Phase 4 part 1; docs/overhaul/design.md 7 and 7.1): the data (Rule 9), slots, who may issue
 * where, revoking and its cooldown, the reach of a decree's terms (province, target, villages), the hooks 06 and 07 call,
 * the day (upkeep, ends) and the AI's issue on its council day.
 */
class DecreesTest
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
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    private static RegionRules.Stores stores()
    {
        final RegionStore store = SiteTiersTest.store();
        return dim -> DIM.equals(dim) ? store : null;
    }

    /** Faction a (monarchy): capital in rA (p1), towns in rB (p1), rC (p2). */
    private static WorldState world(final String government)
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "a", government);
        town(st, a, "da_cap", 2, 40);
        town(st, a, "da_b", 12, 20);
        town(st, a, "da_c", 20, 30);
        Governors.keys(st, stores());
        return st;
    }

    /** a owns p1 whole, nobody p2. */
    private static final Decrees.Owners P1_A = (dim, province) -> DIM.equals(dim) && "p1".equals(province) ? "a" : null;

    private static String p(final WorldState st, final String settlement)
    {
        return st.overhaul.orders.get(settlement).province;
    }

    @Test
    void theDataHasTheSixSharedDecreesAndEveryDecreeAnUpkeepAndADrawback()
    {
        final Content c = content();
        for (final String id : List.of("tax_collection", "grain_distribution", "keep_the_peace", "muster", "encourage_faith", "public_works"))
        {
            assertTrue(c.decrees.containsKey(id), id);
            assertTrue(c.decrees.get(id).shared(), id + " is shared");
        }
        assertEquals(39, c.decrees.size(), "6 shared and 18 government decrees in part 1, 15 more in part 2");
        for (final DecreeDef d : c.decrees.values())
        {
            assertFalse(d.drawbacks.isEmpty(), d.id + " has a drawback (Rule 9)");
            assertTrue(d.upkeep.emeralds > 0 || d.upkeep.perPeople > 0 || d.upkeep.influence > 0 && d.upkeep.influenceEvery > 0,
                d.id + " has an upkeep (Rule 9)");
            for (final String k : d.terms().keySet())
            {
                String base = k;
                for (final String scope : Decrees.SCOPES)
                {
                    base = base.replace(scope, "");
                }
                assertTrue(Decrees.KEYS.contains(base), d.id + ": " + k);
            }
            if (!d.shared())
            {
                assertTrue(c.governments.containsKey(d.government), d.id);
                assertFalse(d.sources.isEmpty(), d.id + " cites its sources (Rule 1)");
            }
        }
    }

    @Test
    void slotsAreOnePlusAuthorityOverThirtyFour()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "a", "monarchy");
        final int[][] cases = {{0, 1}, {33, 1}, {34, 2}, {52, 2}, {67, 2}, {68, 3}, {70, 3}, {100, 3}};
        for (final int[] c : cases)
        {
            n.gov.authority = c[0];
            assertEquals(c[1], Decrees.slots(n), "Authority " + c[0]);
        }
    }

    @Test
    void aDecreeNeedsTheWholeProvinceAFreeSlotTheGovernmentAndInfluence()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        final String p1 = p(st, "da_cap");
        final String p2 = p(st, "da_c");
        assertNotNull(p1);
        assertEquals(p1, p(st, "da_b"));
        assertEquals(Decrees.Verdict.NOT_WHOLE, Decrees.check(st, content(), P1_A, a, p2, "keep_the_peace", 1));
        assertEquals(Decrees.Verdict.UNKNOWN, Decrees.check(st, content(), P1_A, a, p1, "no_such_decree", 1));
        assertEquals(Decrees.Verdict.WRONG_GOVERNMENT, Decrees.check(st, content(), P1_A, a, p1, "veitsla", 1));
        final Decrees.Issued is = Decrees.issue(st, content(), P1_A, a, p1, "keep_the_peace", 1);
        assertEquals(Decrees.Verdict.OK, is.verdict());
        assertEquals(40, a.gov.influence, EPS, "10 Influence to issue");
        assertEquals(1, is.decree().issued);
        assertEquals(-1, is.decree().until, "runs until revoked");
        assertEquals(Decrees.Verdict.ACTIVE, Decrees.check(st, content(), P1_A, a, p1, "keep_the_peace", 1));
        assertEquals(Decrees.Verdict.NO_SLOT, Decrees.check(st, content(), P1_A, a, p1, "muster", 1), "Authority 0: one slot");
        a.gov.authority = 34;
        assertEquals(Decrees.Verdict.OK, Decrees.check(st, content(), P1_A, a, p1, "muster", 1), "Authority 34: two slots");
        a.gov.influence = 9.99;
        assertEquals(Decrees.Verdict.NO_INFLUENCE, Decrees.check(st, content(), P1_A, a, p1, "muster", 1));
        Decrees.settings = new Decrees.Settings(false, true, 2, 10, 10);
        assertEquals(Decrees.Verdict.OFF, Decrees.check(st, content(), P1_A, a, p1, "muster", 1));
    }

    @Test
    void revokingIsFreeButTheDecreeWaitsTenDaysThere()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        final String p1 = p(st, "da_cap");
        Decrees.issue(st, content(), P1_A, a, p1, "keep_the_peace", 5);
        final double influence = a.gov.influence;
        assertNotNull(Decrees.revoke(st, a, p1, "keep_the_peace", 7));
        assertEquals(influence, a.gov.influence, EPS, "no refund, no cost");
        assertTrue(Decrees.in(st, p1).isEmpty());
        assertEquals(Decrees.Verdict.COOLDOWN, Decrees.check(st, content(), P1_A, a, p1, "keep_the_peace", 16));
        assertEquals(Decrees.Verdict.OK, Decrees.check(st, content(), P1_A, a, p1, "keep_the_peace", 17));
        assertEquals(Decrees.Verdict.OK, Decrees.check(st, content(), P1_A, a, p1, "muster", 8), "only the same decree waits");
        assertNull(Decrees.revoke(st, a, p1, "keep_the_peace", 8), "nothing to revoke");
    }

    @Test
    void termsReachTheProvinceAndTheHooksAreExactlyNeutralWithoutDecrees()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        final Settlement cap = st.settlement("da_cap");
        final Settlement b = st.settlement("da_b");
        final Settlement c = st.settlement("da_c");
        assertEquals(1.0, OverhaulHooks.taxFactor(st, b));
        assertEquals(1.0, OverhaulHooks.priceFactor(st, b, Resource.FOOD));
        assertEquals(0.0, OverhaulHooks.devotion(st, b));
        Decrees.issue(st, content(), P1_A, a, p(st, "da_cap"), "tax_collection", 1);
        assertEquals(1.25, OverhaulHooks.taxFactor(st, cap), EPS);
        assertEquals(1.25, OverhaulHooks.taxFactor(st, b), EPS);
        assertEquals(1.0, OverhaulHooks.taxFactor(st, c), EPS, "another province");
        final OrderRecord rec = st.overhaul.orders.get("da_b");
        assertEquals(-10, PublicOrder.terms(st, content(), b, Allegiance.Inputs.SIMULATED, rec, 1, 1).dec(), EPS, "Dec -10");
        assertEquals(0, PublicOrder.terms(st, content(), c, Allegiance.Inputs.SIMULATED, st.overhaul.orders.get("da_c"), 1, 1).dec(), EPS);
        // Decrees off: every hook back to neutral, the decree still saved.
        Decrees.settings = new Decrees.Settings(false, true, 2, 10, 10);
        Governors.settings = new Governors.Settings(false, true, 2, 1);
        assertEquals(1.0, OverhaulHooks.taxFactor(st, b));
        assertEquals(0.0, OverhaulHooks.devotion(st, b));
        assertEquals(0, PublicOrder.terms(st, content(), b, Allegiance.Inputs.SIMULATED, rec, 1, 1).dec(), EPS);
        assertEquals(1, st.overhaul.decrees.size());
    }

    @Test
    void grainRaisesFoodStockAndItsPriceAndMusterWeighsGuards()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        a.gov.authority = 34;
        final Settlement b = st.settlement("da_b");
        Decrees.issue(st, content(), P1_A, a, p(st, "da_b"), "grain_distribution", 1);
        Decrees.issue(st, content(), P1_A, a, p(st, "da_b"), "muster", 1);
        assertEquals(1.10, OverhaulHooks.priceFactor(st, b, Resource.FOOD), EPS);
        assertEquals(1.0, OverhaulHooks.priceFactor(st, b, Resource.WOOD), EPS);
        b.setStock(Resource.FOOD, 0);
        Decrees.feed(st, b, 4);
        assertEquals(8, b.stock(Resource.FOOD), EPS, "+2 food days of 4 a day");
        b.setStock(Resource.FOOD, 38);
        Decrees.feed(st, b, 4);
        assertEquals(40, b.stock(Resource.FOOD), EPS, "never above 10 food days");
        b.setStock(Resource.FOOD, 50);
        Decrees.feed(st, b, 4);
        assertEquals(50, b.stock(Resource.FOOD), EPS, "a town above 10 days keeps its stock");
        assertEquals(1.5, Decrees.factor(st, b, Decrees.GARRISON), EPS);
        assertEquals(PublicOrder.gar(3.0, 20), PublicOrder.gar(2, 20) * 1.5, EPS);
        assertEquals(0.9, Decrees.factor(st, b, Decrees.GROWTH), EPS, "Muster's drawback");
    }

    @Test
    void scopedTermsReachTheTargetAndTheVillages()
    {
        final WorldState st = world("holy_lordship");
        final Nation a = st.nation("a");
        a.gov.authority = 34;
        final String p1 = p(st, "da_cap");
        final DecreeRecord d = Decrees.issue(st, content(), P1_A, a, p1, "sajal_monuments", 1).decree();
        assertNotNull(d.target, "the province capital is the sajal's seat");
        assertTrue(st.overhaul.orders.get(d.target).provinceSeat);
        final Settlement seat = st.settlement(d.target);
        final Settlement other = st.settlement("da_cap".equals(d.target) ? "da_b" : "da_cap");
        assertEquals(10, Decrees.effect(st, seat, Decrees.ALLEGIANCE), EPS, "+13 at the seat, -3 everywhere: +10");
        assertEquals(-3, Decrees.effect(st, other, Decrees.ALLEGIANCE), EPS);
        assertEquals(-3, Allegiance.terms(st, other, null, Allegiance.Inputs.SIMULATED, st.overhaul.orders.get(other.id), 1).dec(), EPS);
        assertEquals(0, Decrees.effect(st, st.settlement("da_c"), Decrees.ALLEGIANCE), EPS);

        final WorldState su = world("sultanate");
        final Nation s = su.nation("a");
        su.settlement("da_b").tier = SettlementTier.VILLAGE;
        Decrees.issue(su, content(), P1_A, s, p(su, "da_cap"), "derbend_villages", 1);
        assertEquals(0.0, OverhaulHooks.taxFactor(su, su.settlement("da_b")), EPS, "a village pays no tax");
        assertEquals(1.0, OverhaulHooks.taxFactor(su, su.settlement("da_cap")), EPS, "a town pays");
        assertEquals(10, Decrees.effect(su, su.settlement("da_cap"), Decrees.ORDER), EPS, "road security in the whole province");
    }

    @Test
    void theInquestDismissesTheProvinceGovernorAndEndsAfterThirtyDays()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        final String p1 = p(st, "da_cap");
        assertEquals(Governors.Verdict.OK, Governors.appoint(st, a, Governors.PROVINCE + p1, Council.STEWARD, "Ada", "economy", 1));
        final Decrees.Issued is = Decrees.issue(st, content(), P1_A, a, p1, "inquest_of_sheriffs", 3);
        assertNotNull(is.dismissed());
        assertEquals("Ada", is.dismissed().name);
        assertFalse(st.overhaul.governors.containsKey(Governors.PROVINCE + p1));
        assertEquals(33, is.decree().until);
        assertEquals(15, Decrees.effect(st, st.settlement("da_b"), Decrees.ORDER), EPS);
        assertTrue(Decrees.day(st, content(), P1_A, 1, 32).stream().noneMatch(x -> x.end() != null));
        final List<Decrees.News> end = Decrees.day(st, content(), P1_A, 1, 33);
        assertEquals(1, end.size());
        assertEquals(Decrees.End.EXPIRED, end.get(0).end());
        assertEquals(0, Decrees.effect(st, st.settlement("da_b"), Decrees.ORDER), EPS);
    }

    @Test
    void legitimacyActsOnceWhenIssued()
    {
        final WorldState st = world("ecclesiastical_principality");
        final Nation a = st.nation("a");
        a.gov.stability = 60;
        a.gov.legitimacy = 50;
        Decrees.issue(st, content(), P1_A, a, p(st, "da_cap"), "land_tax_with_estates", 1);
        assertEquals(50, a.gov.legitimacy, EPS, "the estates consent while Stability is 50 or more");
        Decrees.revoke(st, a, p(st, "da_cap"), "land_tax_with_estates", 1);
        a.gov.stability = 40;
        st.overhaul.decreeCooldowns.clear();
        Decrees.issue(st, content(), P1_A, a, p(st, "da_cap"), "land_tax_with_estates", 2);
        assertEquals(40, a.gov.legitimacy, EPS, "Legitimacy -10 without their consent");
    }

    @Test
    void theDayEndsLostAndChangedDecreesAndChargesTheUpkeepOnce()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        a.gov.authority = 100;
        a.treasury.put(Treasury.CURRENCY, 100.0);
        EconomyDay.dawn(st, 1);
        final String p1 = p(st, "da_cap");
        Decrees.issue(st, content(), P1_A, a, p1, "keep_the_peace", 1);
        Decrees.issue(st, content(), P1_A, a, p1, "grain_distribution", 1);
        Decrees.issue(st, content(), P1_A, a, p1, "tax_collection", 1);
        final double funds = Treasury.funds(st, a, 2);
        Decrees.settings = new Decrees.Settings(true, false, 2, 10, 10);
        assertTrue(Decrees.day(st, content(), P1_A, 2, 2).isEmpty());
        // keep the peace 2 + grain (40 + 20 people) / 20 = 3
        assertEquals(funds - 5, Treasury.funds(st, a, 2), 1e-6);
        Decrees.day(st, content(), P1_A, 2, 2);
        assertEquals(funds - 5, Treasury.funds(st, a, 2), 1e-6, "once a day");
        // Tax Collection's Influence falls due after 10 days; with none left it lapses.
        a.gov.influence = 0;
        final List<Decrees.News> lapsed = Decrees.day(st, content(), P1_A, 11, 11);
        assertEquals(List.of(Decrees.End.INFLUENCE), lapsed.stream().map(Decrees.News::end).toList());
        // The province no longer whole: the rest end.
        final List<Decrees.News> lost = Decrees.day(st, content(), (d, p) -> null, 12, 12);
        assertEquals(2, lost.size());
        assertTrue(lost.stream().allMatch(x -> x.end() == Decrees.End.LOST));
        assertTrue(st.overhaul.decrees.isEmpty());
        // A government decree ends when the government changes.
        a.gov.influence = 50;
        a.government = "jarldom";
        Decrees.issue(st, content(), P1_A, a, p1, "veitsla", 13);
        a.government = "monarchy";
        assertEquals(Decrees.End.GOVERNMENT, Decrees.day(st, content(), P1_A, 14, 14).get(0).end());
    }

    @Test
    void anAiFactionIssuesOneDecreeOnItsCouncilDayWhereOrderIsLow()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        a.treasury.put(Treasury.CURRENCY, 500.0);
        EconomyDay.dawn(st, 1);
        st.overhaul.orders.get("da_cap").po = -40;
        st.overhaul.orders.get("da_b").po = -40;
        long day = 1;
        while (!Ministries.councilDay(a, day))
        {
            day++;
        }
        assertTrue(Decrees.day(st, content(), P1_A, 1, day + 1).isEmpty(), "only on council days");
        final List<Decrees.News> news = Decrees.day(st, content(), P1_A, 1, day);
        assertEquals(1, news.size());
        final DecreeRecord d = news.get(0).decree();
        assertNull(news.get(0).end());
        assertEquals(p(st, "da_cap"), d.province, "the only province it owns whole");
        assertTrue(d.terms.getOrDefault(Decrees.ORDER, 0.0) > 0, "an order decree where order is low: " + d.decree);
        assertEquals(40, a.gov.influence, EPS);
        a.gov.influence = 15;
        assertTrue(Decrees.day(st, content(), P1_A, 2, day + 10).stream().noneMatch(x -> x.end() == null),
            "keeps Influence for two issues");
    }

    @Test
    void ownersComeFromTheRegionStoresAndTheDailyRunIssues()
    {
        final WorldState st = world("monarchy");
        final RegionStore store = SiteTiersTest.store();
        store.refreshOwnership(List.of(
            new RegionStore.Holding("da_cap", "a", "da_cap", 2, 4, 0, false, true),
            new RegionStore.Holding("da_b", "a", "da_b", 12, 4, 0, false, false),
            new RegionStore.Holding("da_c", "a", "da_c", 20, 4, 0, false, false)));
        final RegionRules.Stores stores = dim -> DIM.equals(dim) ? store : null;
        final Decrees.Owners owners = Decrees.owners(st, stores);
        assertEquals("a", owners.owner(DIM, "p1"));
        assertNull(owners.owner(DIM, "p2"), "rD has no settlement");
        assertTrue(Decrees.whole(owners, p(st, "da_cap"), "a"));
        assertFalse(Decrees.whole(owners, p(st, "da_c"), "a"));

        // OrderDay runs the decree day once per overhaul day.
        final Nation a = st.nation("a");
        st.overhaul.orders.get("da_cap").po = -40;
        st.overhaul.orders.get("da_b").po = -40;
        long day = 1;
        while (!Ministries.councilDay(a, day))
        {
            day++;
        }
        final OrderDay.Result r = OrderDay.run(st, content(), stores, null, Allegiance.Settings.defaults(), 1, day);
        assertEquals(1, r.decrees().size());
        assertEquals(1, st.overhaul.decrees.size());
        assertTrue(OrderDay.run(st, content(), stores, null, Allegiance.Settings.defaults(), 1, day).decrees().isEmpty(), "a day run twice counts once");
    }

    @Test
    void decreesSurviveASaveRoundTrip()
    {
        final WorldState st = world("monarchy");
        final Nation a = st.nation("a");
        Decrees.issue(st, content(), P1_A, a, p(st, "da_cap"), "tax_collection", 4);
        Decrees.revoke(st, a, p(st, "da_cap"), "tax_collection", 5);
        Decrees.issue(st, content(), P1_A, a, p(st, "da_cap"), "keep_the_peace", 5);
        final Gson gson = new Gson();
        final OverhaulRecord back = gson.fromJson(gson.toJson(st.overhaul), OverhaulRecord.class);
        back.repair();
        assertEquals(Set.of(Decrees.key(p(st, "da_cap"), "keep_the_peace")), back.decrees.keySet());
        final DecreeRecord d = back.decrees.values().iterator().next();
        assertEquals("a", d.faction);
        assertEquals(Map.of("order", 20.0, "output", -0.05), d.terms);
        assertEquals(15L, back.decreeCooldowns.get(Decrees.key(p(st, "da_cap"), "tax_collection")));
        // A damaged entry is dropped.
        back.decrees.put("bad", new DecreeRecord());
        back.repair();
        assertEquals(1, back.decrees.size());
    }
}
