package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Capitals (spec 08) Phase 1, pure rules (docs/capitals/design.md sections 2 to 5 and 14): the transfer order with every
 * tie step and outposts last, the founding invariant, the shock bands, the selection window, loss causes, the record's
 * save and the growth bonus.
 */
class CapitalsTest
{
    private static final String DIM = "minecraft:overworld";

    @AfterEach
    void reset()
    {
        Capitals.reset();
        Outposts.settings = Outposts.Settings.defaults();
    }

    private static Content content()
    {
        return TestContent.get();
    }

    private static Nation faction(final WorldState st, final String id, final NationKind kind, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = content().cultures.keySet().iterator().next();
        n.government = government;
        n.gov = new GovState();
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final int cx, final int cz, final SettlementTier tier,
                                   final int people, final double connectivity)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = cx * 16 + 8;
        s.z = cz * 16 + 8;
        s.tier = tier;
        s.state = SettlementState.ABSTRACT;
        s.population = people;
        s.connectivity = connectivity;
        s.buildings.add(new BuildingRecord("townhall", 2));
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    private static Settlement outpost(final WorldState st, final Nation n, final String id, final int cx, final int cz)
    {
        final Settlement s = town(st, n, id, cx, cz, SettlementTier.HAMLET, 3, -1);
        s.kind = Outposts.KIND;
        s.role = Outposts.ROLE;
        st.outposts.put(id, new OutpostRecord());
        return s;
    }

    // ------------------------------------------------------------------------------------------------ design 4.3

    /** Design 4.3's worked example: D (City) wins on tier; then C beats B on connectivity; outpost E only at the end. */
    @Test
    void transferOrderIsTierPopulationConnectivityThenOutposts()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.CITY, 60, 100);
        final Settlement b = town(st, n, "cnb", 10, 0, SettlementTier.TOWN, 30, 62);
        final Settlement c = town(st, n, "cnc", 30, 0, SettlementTier.TOWN, 30, 71);
        final Settlement d = town(st, n, "cnd", 50, 0, SettlementTier.CITY, 12, 40);
        final Settlement e = outpost(st, n, "cne", 1, 0);
        e.tier = SettlementTier.CITY; // ranks above all on tier, but is an outpost
        e.population = 99;
        assertSame(d, Factions.nextCapital(st, n, a), "step 1: City beats Town despite 12 people");
        d.state = SettlementState.RUIN;
        assertSame(c, Factions.nextCapital(st, n, a), "step 3: same tier and population, connectivity 71 > 62");
        c.state = SettlementState.RUIN;
        assertSame(b, Factions.nextCapital(st, n, a));
        b.state = SettlementState.RUIN;
        assertSame(e, Factions.nextCapital(st, n, a), "an outpost only when no full settlement remains");
        e.state = SettlementState.RUIN;
        assertNull(Factions.nextCapital(st, n, a));
    }

    @Test
    void moduleOffKeepsTheOrderFromBeforeSpec08()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.CITY, 60, 100);
        final Settlement b = town(st, n, "cnb", 10, 0, SettlementTier.TOWN, 30, 62);
        final Settlement c = town(st, n, "cnc", 30, 0, SettlementTier.TOWN, 30, 71);
        assertSame(c, Factions.nextCapital(st, n, a), "on: connectivity 71 > 62");
        Capitals.settings = Capitals.Settings.defaults().withEnabled(false);
        assertSame(b, Factions.nextCapital(st, n, a), "off: no connectivity step, the nearer town wins");
    }

    @Test
    void populationDecidesBeforeConnectivityAndUnmeasuredConnectivityRanksLowest()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 40, 100);
        final Settlement b = town(st, n, "cnb", 10, 0, SettlementTier.TOWN, 31, 10);
        final Settlement c = town(st, n, "cnc", 5, 0, SettlementTier.TOWN, 30, 99);
        assertSame(b, Factions.nextCapital(st, n, a), "step 2 before step 3");
        b.population = 30;
        b.connectivity = -1; // never measured
        assertSame(c, Factions.nextCapital(st, n, a));
    }

    /** Step 4 runs only among candidates tied on steps 1-3; the hook's path cost wins over the straight distance. */
    @Test
    void costDistanceDecidesOnlyAmongTiedCandidates()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 40, 100);
        final Settlement near = town(st, n, "cnn", 5, 0, SettlementTier.TOWN, 30, 50);
        final Settlement far = town(st, n, "cnz", 20, 0, SettlementTier.TOWN, 30, 50);
        final Settlement small = town(st, n, "cns", 1, 0, SettlementTier.VILLAGE, 30, 50);
        assertSame(near, Factions.nextCapital(st, n, a), "no hook: straight chunks, nearer wins");
        final AtomicInteger calls = new AtomicInteger();
        // A river between: the near one costs 40, the far one 25 by the path.
        Capitals.costDistance = (from, to) -> {
            calls.incrementAndGet();
            assertSame(a, from);
            return to == near ? 40 : to == far ? 25 : -1;
        };
        assertSame(far, Factions.nextCapital(st, n, a), "the cheaper path wins");
        assertEquals(2, calls.get(), "cost computed only for the two tied Towns, never for the Village " + small.id);
        Capitals.costDistance = (from, to) -> to == near ? Double.POSITIVE_INFINITY : 30;
        // near: no path known -> straight 5 chunks x minCost 1 = 5 < 30
        assertSame(near, Factions.nextCapital(st, n, a), "unknown path falls back to straight chunks x minCost");
        Capitals.costDistance = (from, to) -> 7;
        assertSame(near, Factions.nextCapital(st, n, a), "equal cost: the older settlement, then id");
        far.foundedDay = -1;
        assertSame(far, Factions.nextCapital(st, n, a));
    }

    @Test
    void straightFallbackUsesTheCheapestTerrainCost()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 40, 100);
        final Settlement b = town(st, n, "cnb", 3, 4, SettlementTier.TOWN, 40, 100);
        assertEquals(5.0, Capitals.distance(a, b), 1e-9);
        Capitals.minCost = 0.5;
        assertEquals(2.5, Capitals.distance(a, b), 1e-9);
        b.dimension = "minecraft:the_nether";
        assertEquals(Double.POSITIVE_INFINITY, Capitals.distance(a, b));
        assertEquals(Double.POSITIVE_INFINITY, Capitals.distance(null, b));
    }

    // ------------------------------------------------------------------------------------------------ design 3.1

    /** Design 3.1's worked example: a Town that joins a Village capital (8 people, 11 buildings) starts equal to it. */
    @Test
    void aJoinerNeverStartsAboveItsCapital()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement cap = town(st, n, "cna", 0, 0, SettlementTier.VILLAGE, 0, -1);
        Founding.applyTemplate(cap, content(), SettlementTier.VILLAGE);
        assertEquals(8, cap.population);
        assertEquals(11, cap.buildings.size());
        final Settlement j = new Settlement();
        j.id = "cnj";
        Founding.applyTemplate(j, content(), SettlementTier.TOWN);
        assertEquals(18, j.population);
        assertTrue(Capitals.clampJoiner(j, cap, content()));
        assertEquals(SettlementTier.VILLAGE, j.tier);
        assertEquals(8, j.population);
        assertEquals(11, j.buildings.size());
        assertEquals("townhall", j.buildings.get(0).type);
        final Settlement h = new Settlement();
        h.id = "cnh";
        Founding.applyTemplate(h, content(), SettlementTier.HAMLET);
        assertFalse(Capitals.clampJoiner(h, cap, content()), "a Hamlet joiner stays a Hamlet");
        assertEquals(3, h.population);
        assertEquals(6, h.buildings.size());
        cap.population = 2; // the capital lost people since it was founded
        assertTrue(Capitals.clampJoiner(h, cap, content()));
        assertEquals(2, h.population, "population capped even at the same tier (ties allowed, never above)");
    }

    /**
     * Design 3.1 through {@code Founding.found}: with every roll a Town and every site joining, no joiner starts above its
     * Hamlet capital; with the module off, joiners out-tier it (today's behaviour, GT 10).
     */
    @Test
    void foundingKeepsTheCapitalTheLargestSettlement()
    {
        final Content c = content();
        final Founding.Settings hamlets = new Founding.Settings(0.0, 3000, 8, 0.0, 0.0, 3500);
        final Founding.Settings towns = new Founding.Settings(1.0, 3000, 8, 0.0, 1.0, 3500);
        for (final boolean on : new boolean[] {true, false})
        {
            Capitals.settings = Capitals.Settings.defaults().withEnabled(on);
            int joined = 0;
            int above = 0;
            for (long roll = 1; roll <= 60; roll++)
            {
                final WorldState state = new WorldState();
                final Settlement cap = Founding.found(state, c, new SitePlanner.Site(0, 0, 0, 0, 777L), DIM, 64, Set.of("c:is_plains"), hamlets);
                assertNotNull(cap);
                assertEquals(SettlementTier.HAMLET, cap.tier);
                // 200 blocks: inside the expansion border's default 15 chunks (docs/territory/expansion-border.md)
                final Settlement j = Founding.found(state, c, new SitePlanner.Site(1, 0, 200, 0, roll * 7919L), DIM, 64, Set.of("c:is_plains"), towns);
                if (j == null || !j.nation.equals(cap.nation))
                {
                    continue;
                }
                joined++;
                if (j.tier.ordinal() > cap.tier.ordinal() || j.population > cap.population || j.buildings.size() > cap.buildings.size())
                {
                    above++;
                }
            }
            assertTrue(joined >= 5, "some sites joined: " + joined);
            if (on)
            {
                assertEquals(0, above, "no joiner above its capital");
            }
            else
            {
                assertEquals(joined, above, "module off: every Town joiner out-tiers the Hamlet capital");
            }
        }
    }

    @Test
    void aTierWithoutATemplateTakesTheNearestLowerOne()
    {
        final Settlement s = new Settlement();
        s.id = "cnx";
        Founding.applyTemplate(s, content(), SettlementTier.CITY);
        assertEquals(SettlementTier.CITY, s.tier);
        assertEquals(18, s.population, "the town template, not the hamlet one");
        assertEquals(21, s.buildings.size());
    }

    // ------------------------------------------------------------------------------------------------ design 4.2, 4.4

    /** Design 4.4's worked example: Sapa Empire (severe) L70 S60 -> 40, 40; Jarldom (low) -> 62.5, 55. */
    @Test
    void theShockFollowsTheGovernmentsBand()
    {
        assertEquals("severe", Capitals.band(content(), faction(new WorldState(), "x", NationKind.AI, "sapa_empire")));
        assertEquals("low", Capitals.band(content(), faction(new WorldState(), "x", NationKind.AI, "jarldom")));
        assertEquals("high", Capitals.band(content(), faction(new WorldState(), "x", NationKind.AI, "sultanate")));
        assertEquals("normal", Capitals.band(content(), faction(new WorldState(), "x", NationKind.AI, null)));
        for (final String[] gov : new String[][] {{"sapa_empire", "40.0", "40.0"}, {"jarldom", "62.5", "55.0"}, {"monarchy", "47.5", "45.0"}})
        {
            final WorldState st = new WorldState();
            final Nation n = faction(st, "cnf", NationKind.AI, gov[0]);
            n.gov.legitimacy = 70;
            n.gov.stability = 60;
            final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
            final Settlement b = town(st, n, "cnb", 5, 0, SettlementTier.VILLAGE, 10, 50);
            a.state = SettlementState.RUIN;
            final List<Factions.Change> ch = Factions.checkCapitals(st, 10);
            assertEquals(1, ch.size());
            final Capitals.Transfer t = Capitals.transferred(st, content(), n, "cna", "cnb", 10, Capitals.settings);
            assertEquals(Capitals.ABANDONED, t.cause());
            assertEquals(Double.parseDouble(gov[1]), n.gov.legitimacy, 1e-9, gov[0]);
            assertEquals(Double.parseDouble(gov[2]), n.gov.stability, 1e-9, gov[0]);
            assertFalse(t.succession(), "a ruin: the leader moves");
            assertEquals(b.id, n.capital);
            final CapitalRecord r = st.capitals.get(n.id);
            assertEquals("cnb", r.settlement);
            assertEquals(10, r.designatedDay);
            assertEquals(Capitals.ABANDONED, r.history.get(r.history.size() - 2).cause);
            assertEquals(Capitals.TRANSFERRED, r.last().cause);
            assertEquals(130, r.discountUntil, "rebuild discount 120 days");
            assertEquals(3, r.discountLeft);
        }
    }

    @Test
    void aMergerIsNotACapture()
    {
        final WorldState st = new WorldState();
        final Nation small = faction(st, "cns", NationKind.AI, "monarchy");
        final Nation big = faction(st, "cnl", NationKind.AI, "monarchy");
        final Settlement a = town(st, small, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
        small.capital = a.id;
        assertFalse(Capitals.wasMerged(Capitals.ensure(st, small, 5)));
        assertTrue(Capitals.merged(st, small, big, 7), "spec 10 confederation notes the merger");
        a.nation = big.id; // its settlements move to the larger faction
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "cnl"), Capitals.lossOf(st, small, "cna"), "read alone it looks captured");
        final CapitalRecord r = Capitals.record(st, small.id);
        assertTrue(Capitals.wasMerged(r), "so ending the faction skips the loss");
        assertEquals("cnl", r.last().by);
        assertFalse(Capitals.isLoss(Capitals.MERGED), "a merger shocks nobody");
        assertTrue(Capitals.CAUSES.contains(Capitals.MERGED));
        assertFalse(Capitals.merged(st, faction(st, "cnx", NationKind.AI, "monarchy"), big, 7), "no record, nothing noted");
    }

    @Test
    void aRestoredFactionLosesNothing()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnr", NationKind.AI, "monarchy");
        final Nation captor = faction(st, "cnc", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
        final Settlement b = town(st, n, "cnb", 5, 0, SettlementTier.VILLAGE, 10, 50);
        n.capital = a.id;
        final CapitalRecord r = Capitals.ensure(st, n, 1);
        r.takenCapital = a.id;
        r.takenWar = "w1";
        a.nation = captor.id; // the capital was taken and the faction ended
        b.nation = captor.id;
        // Spec 10 Liberate: town b is freed and the faction restored there
        b.nation = n.id;
        n.capital = b.id;
        assertTrue(Capitals.restored(st, n, b.id, "cnl", 9));
        assertEquals(b.id, r.settlement);
        assertNull(r.takenCapital, "the old war's capture is closed");
        final int entries = r.history.size();
        final Capitals.Transfer t = Capitals.transferred(st, content(), n, a.id, b.id, 9, Capitals.settings);
        assertEquals(Capitals.RESTORED, t.cause());
        assertEquals("cnl", t.by());
        assertEquals(0, t.legitimacy());
        assertFalse(t.succession());
        assertFalse(Capitals.isLoss(Capitals.RESTORED));
        assertEquals(entries, r.history.size(), "the CAPITAL_CHANGED that follows adds no entry");
        final Capitals.Transfer later = Capitals.transferred(st, content(), n, a.id, b.id, 10, Capitals.settings);
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "cnc").cause(), later.cause(), "only the same day counts as the restoration");
        assertTrue(Capitals.CAUSES.contains(Capitals.RESTORED));
    }

    @Test
    void aRazedCapitalWasDestroyedByTheRazer()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnz", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
        a.state = SettlementState.RUIN;
        assertEquals(new Capitals.Loss(Capitals.ABANDONED, ""), Capitals.lossOf(st, n, "cna"), "a plain ruin was abandoned");
        st.overhaul.razedBy.put("cna", "cne");
        assertEquals(new Capitals.Loss(Capitals.DESTROYED, "cne"), Capitals.lossOf(st, n, "cna"), "spec 10 Raze: destroyed by the razer");
    }

    @Test
    void lossCausesAndTheCapturedLeader()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Nation other = faction(st, "cno", NationKind.AI, "polis");
        final Nation player = faction(st, "cnp", NationKind.PLAYER, null);
        player.members.put("u1", FactionRank.SOVEREIGN);
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
        town(st, n, "cnb", 5, 0, SettlementTier.VILLAGE, 10, 50);
        assertEquals(Capitals.TRANSFERRED, Capitals.lossOf(st, n, "cna").cause(), "still held: not a loss");
        a.nation = other.id;
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "cno"), Capitals.lossOf(st, n, "cna"));
        final Capitals.Transfer t = Capitals.transferred(st, content(), n, "cna", "cnb", 3, Capitals.settings);
        assertTrue(t.succession(), "an AI capital captured: the leader is taken, succession runs");
        assertEquals("cno", st.capitals.get(n.id).history.get(st.capitals.get(n.id).history.size() - 2).by);
        a.nation = player.id;
        a.ownerUuid = "u1";
        assertEquals(Capitals.LEFT, Capitals.lossOf(st, n, "cna").cause(), "its owner took it into their own faction");
        a.ownerUuid = "u2";
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "cnp"), Capitals.lossOf(st, n, "cna"), "owner not in the holder");
        player.members.put("u2", FactionRank.MEMBER);
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "cnp"), Capitals.lossOf(st, n, "cna"),
            "single player (factions.multiplayer off): a member of another player's faction cannot exist, so no LEFT");
        com.aexm.colonynations.faction.Factions.multiplayer = true;
        try
        {
            assertEquals(Capitals.LEFT, Capitals.lossOf(st, n, "cna").cause(), "its owner joined that faction as a member");
        }
        finally
        {
            com.aexm.colonynations.faction.Factions.multiplayer = false;
        }
        player.members.put("u2", FactionRank.SOVEREIGN);
        assertEquals(Capitals.LEFT, Capitals.lossOf(st, n, "cna").cause(), "grouping one player's factions: LEFT with the flag off too");
        a.state = SettlementState.RUIN;
        assertEquals(Capitals.ABANDONED, Capitals.lossOf(st, n, "cna").cause());
        st.settlements.remove("cna");
        assertEquals(Capitals.DESTROYED, Capitals.lossOf(st, n, "cna").cause());
        Capitals.settings = Capitals.Settings.defaults().withEnabled(false);
        n.gov.legitimacy = 50;
        final Capitals.Transfer off = Capitals.transferred(st, content(), n, "cna", "cnb", 4, Capitals.settings);
        assertEquals(0, off.legitimacy());
        assertEquals(50, n.gov.legitimacy, "module off: no shock");
        assertFalse(off.succession());
    }

    /** Phase 2 (design 15.3): a capital an enemy holds in a running war passes to a free town; nothing else moves. */
    @Test
    void aCapitalAnEnemyHoldsPassesToAFreeTownOnly()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Nation enemy = faction(st, "cne", NationKind.AI, "polis");
        town(st, enemy, "cnx", 90, 0, SettlementTier.TOWN, 20, 100);
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.CITY, 60, 100);
        final Settlement b = town(st, n, "cnb", 10, 0, SettlementTier.TOWN, 30, 62);
        final Settlement c = town(st, n, "cnc", 30, 0, SettlementTier.VILLAGE, 10, 40);
        final com.aexm.colonynations.war.War w = new com.aexm.colonynations.war.War();
        w.id = "w1";
        w.attacker = enemy.id;
        w.defender = n.id;
        w.startDay = 1;
        st.wars.add(w);
        w.occupied.add(b.id);
        assertSame(c, Factions.nextCapital(st, n, a), "a free Village before an occupied Town");
        assertTrue(Factions.checkCapitals(st, 2).isEmpty(), "the capital itself is free: it stays");
        w.occupied.add(a.id);
        assertEquals("cne", Capitals.occupier(st, a));
        final List<Factions.Change> ch = Factions.checkCapitals(st, 3);
        assertEquals(1, ch.size());
        assertEquals(c.id, n.capital, "the only free town");
        assertEquals(n.id, a.nation, "occupation moves no settlement");
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "cne"), Capitals.lossOf(st, n, "cna"));
        w.occupied.add(c.id);
        assertTrue(Factions.checkCapitals(st, 4).isEmpty(), "every town occupied: the capital stays where it is");
        w.occupied.remove(b.id);
        Factions.checkCapitals(st, 5);
        assertEquals(b.id, n.capital, "a liberated town takes it");
        w.endDay = 6;
        assertNull(Capitals.occupier(st, c), "after the peace nobody holds it");
        assertTrue(Factions.checkCapitals(st, 6).isEmpty(), "freed by the peace, not in the war: the capital does not return (Q-C6)");
        assertNull(st.capitals.get(n.id).takenCapital, "the war is over: the taken capital is forgotten");
        assertEquals(b.id, n.capital);
        w.endDay = -1;
        Capitals.settings = Capitals.Settings.defaults().withEnabled(false);
        n.capital = a.id;
        assertTrue(Factions.checkCapitals(st, 7).isEmpty(), "module off: an occupied capital stays, as before spec 08");
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "cne"), Capitals.lossOf(st, n, "cna"), "the cause is still read for the record");
    }

    /** Q-C6 (Scott, 2026-12-08; design 4.2, D-C81): a capital an enemy took is the capital again once freed in that war. */
    @Test
    void aCapitalFreedInTheSameWarIsTheCapitalAgain()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Nation enemy = faction(st, "cne", NationKind.AI, "polis");
        town(st, enemy, "cnx", 90, 0, SettlementTier.TOWN, 20, 100);
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.CITY, 60, 100);
        final Settlement b = town(st, n, "cnb", 10, 0, SettlementTier.TOWN, 30, 62);
        final Settlement c = town(st, n, "cnc", 30, 0, SettlementTier.VILLAGE, 10, 40);
        final com.aexm.colonynations.war.War w = new com.aexm.colonynations.war.War();
        w.id = "w1";
        w.attacker = enemy.id;
        w.defender = n.id;
        w.startDay = 1;
        st.wars.add(w);
        assertTrue(Capitals.settings.liberationReturns(), "Scott's answer is the default");
        w.occupied.add(a.id);
        Factions.checkCapitals(st, 2);
        assertEquals(b.id, n.capital);
        final CapitalRecord r = st.capitals.get(n.id);
        assertEquals(a.id, r.takenCapital);
        assertEquals("w1", r.takenWar);
        final Capitals.Transfer lost = Capitals.transferred(st, content(), n, a.id, b.id, 2, Capitals.settings);
        assertEquals(Capitals.CAPTURED, lost.cause());
        assertEquals(a.id, r.takenCapital, "the loss itself keeps it");
        // the new capital is taken too: the first capital of the war is still the one that comes back
        w.occupied.add(b.id);
        Factions.checkCapitals(st, 3);
        assertEquals(c.id, n.capital);
        assertEquals(a.id, r.takenCapital, "a later capital taken in the same war does not replace it");
        assertNull(Capitals.liberatedCapital(st, n), "still held");
        w.occupied.remove(a.id);
        final List<Factions.Change> back = Factions.checkCapitals(st, 4);
        assertEquals(1, back.size());
        assertEquals(new Factions.Change(Factions.Type.CAPITAL_CHANGED, n.id, a.id, c.id), back.get(0));
        assertEquals(a.id, n.capital, "freed in the same war: the capital again");
        n.gov.legitimacy = 50;
        final Capitals.Transfer t = Capitals.transferred(st, content(), n, c.id, a.id, 4, Capitals.settings);
        assertEquals(Capitals.LIBERATED, t.cause());
        assertFalse(t.succession());
        assertEquals(0, t.legitimacy());
        assertEquals(50, n.gov.legitimacy, "no shock for getting it back");
        assertEquals(Capitals.LIBERATED, r.history.get(r.history.size() - 1).cause);
        assertNull(r.takenCapital);
        assertTrue(Factions.checkCapitals(st, 5).isEmpty(), "it stays");

        // the rule off: status stays where it moved
        Capitals.settings = Capitals.Settings.defaults().withLiberationReturns(false);
        w.occupied.add(a.id);
        Factions.checkCapitals(st, 6);
        assertEquals(c.id, n.capital, "b is still held, so the free Village");
        w.occupied.remove(a.id);
        assertTrue(Factions.checkCapitals(st, 7).isEmpty(), "liberationReturns false: no return");
        assertEquals(c.id, n.capital);

        // on again: a capital ceded or given up cannot come back, and is forgotten
        Capitals.settings = Capitals.Settings.defaults();
        r.takenCapital = a.id;
        r.takenWar = "w1";
        w.occupied.add(a.id);
        a.nation = enemy.id;
        assertNull(Capitals.liberatedCapital(st, n), "another faction's now");
        assertNull(r.takenCapital);
        a.nation = n.id;
        r.takenCapital = a.id;
        r.takenWar = "w2";
        w.occupied.remove(a.id);
        assertNull(Capitals.liberatedCapital(st, n), "a war that is not in the save");
        assertNull(r.takenCapital);
        Capitals.settings = Capitals.Settings.defaults().withEnabled(false);
        r.takenCapital = a.id;
        r.takenWar = "w1";
        assertNull(Capitals.liberatedCapital(st, n), "module off");
    }

    // ------------------------------------------------------------------------------------------------ design 3.2

    @Test
    void theSelectionWindowAllowsOneChangeThenTheCapitalIsFixed()
    {
        final WorldState st = new WorldState();
        st.day = 100;
        final Nation n = faction(st, "cnp", NationKind.PLAYER, null);
        n.members.put("u1", FactionRank.SOVEREIGN);
        n.members.put("u2", FactionRank.MEMBER);
        final Settlement p1 = town(st, n, "cn1", 0, 0, SettlementTier.HAMLET, 5, -1);
        final Settlement p2 = town(st, n, "cn2", 10, 0, SettlementTier.HAMLET, 5, -1);
        final Settlement p3 = town(st, n, "cn3", 20, 0, SettlementTier.HAMLET, 5, -1);
        final Settlement p4 = outpost(st, n, "cn4", 2, 0);
        for (final Settlement s : List.of(p1, p2, p4))
        {
            s.ownerUuid = "u1";
        }
        p3.ownerUuid = "u2";
        final CapitalRecord r = Capitals.ensure(st, n, 100);
        assertTrue(r.open());
        assertEquals(1, r.changesLeft);
        final Capitals.Settings set = Capitals.settings;
        assertEquals(Capitals.Select.NOT_SOVEREIGN, Capitals.select(st, n, "u2", p3, 101, set));
        assertEquals(Capitals.Select.NOT_OWN, Capitals.select(st, n, "u1", p3, 101, set), "another member's settlement");
        assertEquals(Capitals.Select.OUTPOST, Capitals.select(st, n, "u1", p4, 101, set));
        assertEquals(Capitals.Select.ALREADY_CAPITAL, Capitals.select(st, n, "u1", p1, 101, set));
        assertEquals(Capitals.Select.UNKNOWN_SETTLEMENT, Capitals.select(st, n, "u1", null, 101, set));
        assertEquals("cn1", n.capital, "refusals change nothing");
        assertEquals(Capitals.Select.OK, Capitals.select(st, n, "u1", p2, 101, set));
        assertEquals("cn2", n.capital);
        assertFalse(r.open());
        assertEquals(0, r.changesLeft);
        assertEquals(Capitals.SELECTED, r.last().cause);
        assertEquals(Capitals.Select.CLOSED, Capitals.select(st, n, "u1", p1, 102, set), "a second change is refused");
        assertEquals(Capitals.Select.CLOSED, Capitals.confirm(st, n, "u1", 102, set));

        // A second faction: confirmed by its Sovereign; a third: the window closes after selectionDays.
        final Nation m = faction(st, "cnq", NationKind.PLAYER, null);
        m.members.put("u3", FactionRank.SOVEREIGN);
        final Settlement q1 = town(st, m, "cn5", 40, 0, SettlementTier.HAMLET, 5, -1);
        final Settlement q2 = town(st, m, "cn6", 50, 0, SettlementTier.HAMLET, 5, -1);
        q1.ownerUuid = "u3";
        q2.ownerUuid = "u3";
        Capitals.ensure(st, m, 100);
        assertEquals(Capitals.Select.OK, Capitals.confirm(st, m, "u3", 101, set));
        assertEquals(Capitals.Select.CLOSED, Capitals.select(st, m, "u3", q2, 101, set));
        final Nation k = faction(st, "cnk", NationKind.PLAYER, null);
        k.members.put("u4", FactionRank.SOVEREIGN);
        final Settlement k1 = town(st, k, "cn7", 60, 0, SettlementTier.HAMLET, 5, -1);
        final Settlement k2 = town(st, k, "cn8", 70, 0, SettlementTier.HAMLET, 5, -1);
        k1.ownerUuid = "u4";
        k2.ownerUuid = "u4";
        final CapitalRecord kr = Capitals.ensure(st, k, 100);
        Capitals.refresh(st, 129, set);
        assertTrue(kr.open(), "29 days: still open");
        Capitals.refresh(st, 130, set);
        assertFalse(kr.open(), "30 days: closed");
        assertEquals(Capitals.Select.CLOSED, Capitals.select(st, k, "u4", k2, 130, set));
        final Nation ai = faction(st, "cna", NationKind.AI, "monarchy");
        town(st, ai, "cn9", 80, 0, SettlementTier.HAMLET, 5, -1);
        assertFalse(Capitals.ensure(st, ai, 100).open(), "AI capitals are always confirmed");
        assertEquals(Capitals.Select.AI_FACTION, Capitals.select(st, ai, "u1", null, 100, set));
        assertEquals(Capitals.Select.DISABLED, Capitals.select(st, n, "u1", p1, 100, set.withEnabled(false)));
    }

    @Test
    void anAdminSetsAnyStandingSettlement()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
        final Settlement b = town(st, n, "cnb", 5, 0, SettlementTier.HAMLET, 3, 50);
        assertFalse(Capitals.set(st, n, a, 1), "already the capital");
        assertTrue(Capitals.set(st, n, b, 1));
        assertEquals("cnb", n.capital);
        assertEquals(Capitals.ADMIN, st.capitals.get(n.id).last().cause);
        b.state = SettlementState.RUIN;
        assertFalse(Capitals.set(st, n, b, 2));
    }

    // ------------------------------------------------------------------------------------------------ design 2, 5

    @Test
    void recordsAreRebuiltFollowTheNationAndSurviveASaveAndLoad()
    {
        final WorldState st = new WorldState();
        st.day = 5;
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        n.foundedDay = 2;
        town(st, n, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
        town(st, n, "cnb", 5, 0, SettlementTier.HAMLET, 3, 50);
        Capitals.Refresh r = Capitals.refresh(st, 5, Capitals.settings);
        assertEquals(List.of("cnf"), r.created());
        final CapitalRecord rec = st.capitals.get("cnf");
        assertEquals("cna", rec.settlement);
        assertEquals(2, rec.designatedDay);
        assertEquals(Capitals.FOUNDED, rec.last().cause);
        n.capital = "cnb"; // changed by code that did not report it
        r = Capitals.refresh(st, 6, Capitals.settings);
        assertEquals(List.of("cnf"), r.mismatched());
        assertEquals("cnb", rec.settlement);
        assertEquals(Capitals.TRANSFERRED, rec.last().cause);
        final List<String> warnings = new ArrayList<>();
        final WorldState back = WorldStateJson.read(WorldStateJson.write(st), warnings::add);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(WorldStateJson.write(st), WorldStateJson.write(back));
        assertEquals(2, back.capitals.get("cnf").history.size());
        // An older save (no "capitals") loads with an empty map; a broken record is repaired.
        final com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(WorldStateJson.write(st)).getAsJsonObject();
        json.remove("capitals");
        assertTrue(WorldStateJson.read(json.toString(), warnings::add).capitals.isEmpty());
        final CapitalRecord bad = new CapitalRecord();
        bad.selection = "maybe";
        bad.history = null;
        bad.changesLeft = -3;
        bad.repair();
        assertEquals(Capitals.CONFIRMED, bad.selection);
        assertNotNull(bad.history);
        assertEquals(0, bad.changesLeft);
        st.nations.remove("cnf");
        Capitals.refresh(st, 7, Capitals.settings);
        assertFalse(st.capitals.containsKey("cnf"), "records of factions gone from the save are dropped");
    }

    @Test
    void theCapitalGrowsFaster()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "cnf", NationKind.AI, "monarchy");
        final Settlement a = town(st, n, "cna", 0, 0, SettlementTier.TOWN, 20, 100);
        final Settlement b = town(st, n, "cnb", 5, 0, SettlementTier.TOWN, 20, 100);
        assertEquals(1.25, Capitals.growthFactor(n, a, Capitals.settings));
        assertEquals(1.0, Capitals.growthFactor(n, b, Capitals.settings));
        assertEquals(1.0, Capitals.growthFactor(n, a, Capitals.settings.withEnabled(false)));
        final Settlement o = outpost(st, n, "cno", 1, 0);
        n.capital = o.id;
        assertEquals(1.0, Capitals.growthFactor(n, o, Capitals.settings), "an outpost capital stays an outpost (R-C24)");
        n.capital = a.id;
        // Design 5.1's worked example: a capital that would grow by 0.4 people today grows by 0.5.
        assertEquals(0.5, 0.4 * Capitals.growthFactor(n, a, Capitals.settings), 1e-12);
    }

    @Test
    void playerSettlementsTakeTheTierTheirColonyHas()
    {
        final Settlement s = new Settlement();
        s.id = "cnp";
        s.tier = SettlementTier.HAMLET;
        s.population = 26;
        for (int i = 0; i < 12; i++)
        {
            s.buildings.add(new BuildingRecord(i == 0 ? "townhall" : "residence", i == 0 ? 3 : 1));
        }
        assertEquals(SettlementTier.TOWN, Capitals.playerTier(s));
        final Settlement t = new Settlement();
        t.id = "cnq";
        t.tier = SettlementTier.HAMLET;
        t.population = 24;
        t.buildings.addAll(s.buildings);
        assertEquals(SettlementTier.VILLAGE, Capitals.playerTier(t), "below the Town minimum of 25");
    }
}
