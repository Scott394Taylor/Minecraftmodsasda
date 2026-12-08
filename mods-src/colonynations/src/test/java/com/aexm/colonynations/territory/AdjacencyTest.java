package com.aexm.colonynations.territory;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Factions module 03 Phase 4: border adjacency, capital distance and the border effects (docs/territory/design.md section 10). */
class AdjacencyTest
{
    private static final Content C = TestContent.get();
    private static final BorderEffects.Params P = BorderEffects.Params.defaults();
    private static final long DAY = 100;

    // ------------------------------------------------------------------------------------------------ map helpers

    private static void own(final TerritoryMap m, final int x0, final int z0, final int x1, final int z1, final String f)
    {
        final short i = (short) m.index(f);
        for (int x = x0; x <= x1; x++)
        {
            for (int z = z0; z <= z1; z++)
            {
                m.owner.set(x, z, i);
            }
        }
    }

    private static void contest(final TerritoryMap m, final int x, final int z, final String runner)
    {
        m.flags.set(x, z, TerritoryMap.CONTESTED);
        m.runnerUp.set(x, z, (short) m.index(runner));
    }

    /** All pairs as "a|b" (a first in the map's order) to counts, for comparing two Adjacency objects. */
    private static Map<String, Adjacency.Counts> snapshot(final Adjacency adj, final TerritoryMap m)
    {
        final Map<String, Adjacency.Counts> out = new HashMap<>();
        for (final Map.Entry<String[], Adjacency.Counts> e : adj.pairs(m))
        {
            out.put(e.getKey()[0] + "|" + e.getKey()[1], e.getValue());
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ counts

    @Test
    void bordersAndContestedChunksAreCountedAcrossRegionBoundaries()
    {
        // A 4x4 at x 28..31, z 28..31; B east of it across the region line x = 32; C south of it across z = 32.
        final TerritoryMap m = new TerritoryMap();
        own(m, 28, 28, 31, 31, "a");
        own(m, 32, 28, 35, 31, "b");
        own(m, 28, 32, 31, 35, "c");
        contest(m, 31, 28, "b"); // a chunk of a that b contests
        contest(m, 32, 29, "a"); // two chunks of b that a contests
        contest(m, 32, 30, "a");
        final Adjacency adj = new Adjacency();
        adj.rebuild(m);

        assertEquals(new Adjacency.Counts(4, 1, 2), adj.between(m, "a", "b"), "4 edges on x = 31|32; a has 1 contested by b, b has 2 by a");
        assertEquals(new Adjacency.Counts(4, 2, 1), adj.between(m, "b", "a"), "the same pair asked the other way round");
        assertEquals(3, adj.between(m, "a", "b").contested());
        assertEquals(new Adjacency.Counts(4, 0, 0), adj.between(m, "a", "c"), "4 edges on z = 31|32");
        assertEquals(Adjacency.Counts.NONE, adj.between(m, "b", "c"), "b and c only meet at a corner, which is not an edge");
        assertEquals(Adjacency.Counts.NONE, adj.between(m, "a", "a"));
        assertEquals(Adjacency.Counts.NONE, adj.between(m, "a", "nobody"));
        assertEquals(2, adj.pairs(m).size());
    }

    @Test
    void emeraldChunksOnTheBorderAreCountedOnceTheTestKnowsThem()
    {
        // Emerald Economy Phase 4b part 4: a (x 28..31) meets b (x 32..35) across the region line in 4 edges (z 28..31).
        // b's column x = 32 is emerald country; a's column x = 31 is known except z = 31, which the test learns later.
        final TerritoryMap m = new TerritoryMap();
        own(m, 28, 28, 31, 31, "a");
        own(m, 32, 28, 35, 31, "b");
        final Map<Long, Integer> known = new HashMap<>();
        for (int z = 28; z <= 31; z++)
        {
            known.put(Grid.key(32, z), 1);
            if (z < 31)
            {
                known.put(Grid.key(31, z), z == 28 ? 1 : 0);
            }
        }
        final Adjacency adj = new Adjacency();
        adj.rebuild(m);
        assertEquals(new Adjacency.Counts(4, 0, 0, 0), adj.between(m, "a", "b"), "without a test nothing is emerald");
        assertEquals(0, adj.unknownEmerald());

        adj.emerald((x, z) -> known.getOrDefault(Grid.key(x, z), -1));
        adj.rebuild(m);
        assertEquals(new Adjacency.Counts(4, 0, 0, 5), adj.between(m, "a", "b"), "4 sides of b and 1 of a; (31, 31) not known yet");
        assertEquals(1, adj.unknownEmerald(), "only the border chunk the test does not know is queued");
        final List<Long> todo = adj.drainUnknownEmerald(10);
        assertEquals(List.of(Grid.key(31, 31)), todo);
        assertEquals(0, adj.unknownEmerald());

        known.put(Grid.key(31, 31), 1);
        adj.update(m, List.of(Grid.regionKey(31, 31)));
        assertEquals(new Adjacency.Counts(4, 0, 0, 6), adj.between(m, "a", "b"), "counted again once known");
        assertEquals(new Adjacency.Counts(4, 0, 0, 6), adj.between(m, "b", "a"), "the emerald count has no side");
        assertEquals(0.75, BorderEffects.emeraldShare(adj.between(m, "a", "b")), 1e-12, "6 of the 8 chunk sides");

        // a full count with the same test agrees with the count kept region by region
        final Adjacency fresh = new Adjacency();
        fresh.emerald((x, z) -> known.getOrDefault(Grid.key(x, z), -1));
        fresh.rebuild(m);
        assertEquals(snapshot(fresh, m), snapshot(adj, m));

        adj.emerald(null);
        adj.rebuild(m);
        assertEquals(new Adjacency.Counts(4, 0, 0), adj.between(m, "a", "b"), "test removed: the territory's own counts only");
    }

    @Test
    void anEmeraldBorderAddsAQuarterOfItsShareToBorderPressure()
    {
        final Adjacency.Counts plain = new Adjacency.Counts(32, 0, 0);
        final Adjacency.Counts rich = new Adjacency.Counts(32, 0, 0, 32);
        assertEquals(0.25, BorderEffects.pressure(P, rich), 1e-12, "weight 0 (no economy): Territory's pressure, 0.5 x 32/64");
        try
        {
            BorderEffects.emeraldWeight = 0.25;
            assertEquals(0.25, BorderEffects.pressure(P, plain), 1e-12, "no emerald chunk on the border: unchanged");
            assertEquals(0.5, BorderEffects.emeraldShare(rich), 1e-12, "32 of 64 chunk sides");
            assertEquals(0.375, BorderEffects.pressure(P, rich), 1e-12, "0.25 + 0.25 x 0.5");
            assertEquals(-7.5, BorderEffects.target(P, rich, false), 1e-12, "-20 x 0.375");
            assertEquals(1.0, BorderEffects.pressure(P, new Adjacency.Counts(64, 0, 16, 128)), 1e-12, "never above 1");
            assertEquals(0, BorderEffects.emeraldShare(Adjacency.Counts.NONE), 1e-12);
        }
        finally
        {
            BorderEffects.emeraldWeight = 0;
        }
    }

    @Test
    void aContestedFlagWithoutAnotherRunnerUpIsNotCounted()
    {
        final TerritoryMap m = new TerritoryMap();
        own(m, 0, 0, 0, 0, "a");
        own(m, 5, 0, 5, 0, "b");
        m.flags.set(0, 0, TerritoryMap.CONTESTED); // no runner-up
        m.flags.set(5, 0, TerritoryMap.CONTESTED);
        m.runnerUp.set(5, 0, (short) m.index("b")); // runner-up = the owner itself
        final Adjacency adj = new Adjacency();
        adj.rebuild(m);
        assertEquals(Adjacency.Counts.NONE, adj.between(m, "a", "b"));
        assertTrue(adj.pairs(m).isEmpty());
    }

    @Test
    void updatingChangedRegionsGivesTheSameCountsAsCountingEverything()
    {
        final String[] fs = {"a", "b", "c", "d"};
        final Random rnd = new Random(42);
        final TerritoryMap m = new TerritoryMap();
        for (final String f : fs)
        {
            m.index(f);
        }
        final Adjacency incremental = new Adjacency();
        incremental.rebuild(m);
        // 3 x 3 regions around the origin, including negative coordinates
        for (int round = 0; round < 40; round++)
        {
            final Set<Long> changed = new LinkedHashSet<>();
            for (int k = 0; k < 60; k++)
            {
                final int x = rnd.nextInt(96) - 32;
                final int z = rnd.nextInt(96) - 32;
                final int owner = rnd.nextInt(fs.length + 1); // 0 = nobody
                m.owner.set(x, z, (short) owner);
                if (owner > 0 && rnd.nextInt(3) == 0)
                {
                    m.flags.set(x, z, TerritoryMap.CONTESTED);
                    m.runnerUp.set(x, z, (short) (1 + rnd.nextInt(fs.length)));
                }
                else
                {
                    m.flags.set(x, z, (byte) 0);
                    m.runnerUp.set(x, z, (short) 0);
                }
                changed.add(Grid.regionKey(x, z));
            }
            incremental.update(m, changed);
            final Adjacency full = new Adjacency();
            full.rebuild(m);
            assertEquals(snapshot(full, m), snapshot(incremental, m), "round " + round);
        }
        assertFalse(incremental.pairs(m).isEmpty());
    }

    @Test
    void onlyTheChangedRegionAndItsWestAndNorthNeighboursAreCountedAgain()
    {
        final TerritoryMap m = new TerritoryMap();
        own(m, 0, 0, 200, 200, "a"); // 7 x 7 regions
        final Adjacency adj = new Adjacency();
        adj.rebuild(m);
        final long before = adj.recounts();
        m.owner.set(100, 100, (short) m.index("b"));
        adj.update(m, List.of(Grid.regionKey(100, 100)));
        assertEquals(3, adj.recounts() - before);
        assertEquals(new Adjacency.Counts(4, 0, 0), adj.between(m, "a", "b"), "one chunk of b inside a: 4 edges");
    }

    // ------------------------------------------------------------------------------------------------ capital distance

    private static CapitalPath path(final int toX, final int toZ, final CapitalPath.Costs costs, final int maxNodes)
    {
        final CapitalPath p = new CapitalPath(0, 0, toX, toZ, costs, 1, maxNodes);
        assertTrue(p.run(Long.MAX_VALUE));
        return p;
    }

    /** Cost 1 inside |x|, |z| &lt;= 60, unsampled outside. */
    private static double flat(final int x, final int z)
    {
        return Math.abs(x) > 60 || Math.abs(z) > 60 ? -1 : 1;
    }

    @Test
    void capitalDistanceOnFlatLandIsTheOctileDistance()
    {
        assertEquals(10, path(10, 0, AdjacencyTest::flat, 20000).result(), 1e-3);
        assertEquals(10 * Math.sqrt(2), path(10, 10, AdjacencyTest::flat, 20000).result(), 1e-3);
        assertEquals(0, path(0, 0, AdjacencyTest::flat, 20000).result(), 1e-9);
    }

    @Test
    void capitalDistanceGoesAroundARidgeOrPaysToCrossIt()
    {
        // a ridge of cost 10 on x = 5: crossing it costs (1 + 10)/2 in and out = 11, plus 8 steps of 1 = 19
        final CapitalPath.Costs ridge = (x, z) -> flat(x, z) < 0 ? -1 : x == 5 ? 10 : 1;
        assertEquals(19, path(10, 0, ridge, 20000).result(), 1e-3);
        // a gap at z = 3: two legs of 3 diagonal + 2 straight steps, 2 x (3 sqrt 2 + 2) = 12.485
        final CapitalPath.Costs gap = (x, z) -> flat(x, z) < 0 ? -1 : x == 5 && z != 3 ? 10 : 1;
        assertEquals(2 * (3 * Math.sqrt(2) + 2), path(10, 0, gap, 20000).result(), 1e-3);
    }

    @Test
    void unsampledLandHasNoCapitalDistance()
    {
        final CapitalPath.Costs wall = (x, z) -> flat(x, z) < 0 || x == 5 ? -1 : 1;
        assertEquals(CapitalPath.INFINITY, path(10, 0, wall, 20000).result(), "no sampled chunk crosses x = 5");
        assertEquals(CapitalPath.INFINITY, path(70, 0, AdjacencyTest::flat, 20000).result(), "the other capital was never sampled");
        assertEquals(CapitalPath.INFINITY, path(50, 0, AdjacencyTest::flat, 5).result(), "gives up after maxNodes");
    }

    @Test
    void capitalSearchResumesAfterItsDeadline()
    {
        final CapitalPath once = path(40, 7, AdjacencyTest::flat, 20000);
        final CapitalPath sliced = new CapitalPath(0, 0, 40, 7, AdjacencyTest::flat, 1, 20000);
        int slices = 0;
        while (!sliced.run(System.nanoTime() - 1))
        {
            slices++;
        }
        assertTrue(slices > 0, "a past deadline stops the search every 32 pops");
        assertEquals(once.result(), sliced.result(), 1e-9);
        assertEquals(40 - 7 + 7 * Math.sqrt(2), once.result(), 1e-3);
    }

    // ------------------------------------------------------------------------------------------------ effects

    @Test
    void theWorkedExampleOfDesignSection10()
    {
        // L = 40 chunk edges, C = 6 contested chunks (2 + 4), capitals 30 cost apart, no outposts
        final Adjacency.Counts c = new Adjacency.Counts(40, 2, 4);
        assertEquals(0.625, BorderEffects.borderShare(P, 40), 1e-12, "40 / 64");
        assertEquals(0.375, BorderEffects.contestedShare(P, 6), 1e-12, "6 / 16");
        assertEquals(0.5, BorderEffects.pressure(P, c), 1e-12, "0.5 x 0.625 + 0.5 x 0.375");
        assertEquals(-0.25, BorderEffects.drift(P, c, false), 1e-12, "0.5 x 0.5, negative");
        assertEquals(0.25, BorderEffects.drift(P, c, true), 1e-12, "positive under Open Borders or an Alliance");
        assertEquals(-10, BorderEffects.target(P, c, false), 1e-12, "-20 x 0.5");
        double b = 0;
        for (int d = 0; d < 40; d++)
        {
            b = BorderEffects.nextModifier(P, b, c, false);
        }
        assertEquals(-10, b, 1e-9, "40 days of -0.25 reach the target");
        b = BorderEffects.nextModifier(P, b, c, false);
        assertEquals(-10, b, 1e-9, "and it stays there");
        assertEquals(-20, BorderEffects.target(P, new Adjacency.Counts(64, 0, 16), false), 1e-12, "full pressure: the cap");
        // Open Borders signed: target +10; the modifier first fades to 0 by 0.5 a day (20 days), then drifts up
        double f = b;
        for (int d = 0; d < 20; d++)
        {
            f = BorderEffects.nextModifier(P, f, c, true);
        }
        assertEquals(0, f, 1e-9);
        assertEquals(0.25, BorderEffects.nextModifier(P, f, c, true), 1e-12);
        // the border shrinks to L = 8, C = 0: target -20 x 0.5 x 8/64 = -1.25; the modifier shrinks to it by 0.5 a day
        assertEquals(-9.5, BorderEffects.nextModifier(P, b, new Adjacency.Counts(8, 0, 0), false), 1e-12);
        for (int d = 0; d < 19; d++)
        {
            b = BorderEffects.nextModifier(P, b, Adjacency.Counts.NONE, false);
        }
        assertEquals(-0.5, b, 1e-9, "without a border it fades 0.5 a day");
        assertEquals(0, BorderEffects.nextModifier(P, b, Adjacency.Counts.NONE, false), 1e-12);
        assertEquals(0.012, BorderEffects.disputeChance(P, 6), 1e-12, "6 x 0.002");
        assertEquals(0.025, BorderEffects.disputeChance(P, 40), 1e-12, "capped at 0.025");
        // proximity = (0.35 x 0.625 + 0.25 x 0.375 + 0.30 x exp(-30/40) + 0.10 x 0) / 1.0
        assertEquals(0.3125 + 0.30 * Math.exp(-0.75), BorderEffects.proximity(P, c, 30, 0), 1e-12);
        assertEquals(0.4542, BorderEffects.proximity(P, c, 30, 0), 5e-5);
        assertEquals(0.3125, BorderEffects.proximity(P, c, CapitalPath.INFINITY, 0), 1e-12, "no capital distance: that term is 0");
        assertEquals(0.84375, BorderEffects.caravanRisk(P, 40), 1e-12, "1 - 0.25 x 0.625");
        assertEquals(2.5, BorderEffects.projectBonus(P, 40), 1e-12, "4 x 0.625");
        assertEquals(1.0, BorderEffects.caravanRisk(P, 0), 1e-12);
    }

    // ------------------------------------------------------------------------------------------------ the daily run

    private static Nation faction(final WorldState state, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.personalities = new ArrayList<>();
        final Settlement s = new Settlement();
        s.id = id + "0";
        s.nation = id;
        s.name = s.id;
        s.population = 3;
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        state.nations.put(id, n);
        return n;
    }

    private static WorldState world(final NationKind bKind)
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        faction(state, "a", NationKind.AI);
        faction(state, "b", bKind);
        state.relationOrCreate("a", "b");
        return state;
    }

    private static final BorderEffects.Params NO_DISPUTES = new BorderEffects.Params(64, 16, 0.5, 20, 0, 0, 0.35, 0.25, 0.30, 0.10, 40, 4, 0.25, 4);
    private static final BorderEffects.Params ALWAYS = new BorderEffects.Params(64, 16, 0.5, 20, 1, 1, 0.35, 0.25, 0.30, 0.10, 40, 4, 0.25, 4);

    private static List<BorderDay.Dispute> run(final WorldState state, final BorderEffects.Params p, final Adjacency.Counts c, final long day)
    {
        return run(state, p, c, day, null);
    }

    private static List<BorderDay.Dispute> run(final WorldState state, final BorderEffects.Params p, final Adjacency.Counts c, final long day,
                                               final com.aexm.colonynations.diplomacy.Diplomacy.Hostility h)
    {
        final Map<String, Adjacency.Counts> counts = c == null ? Map.of() : Map.of(BorderDay.key("a", "b"), c);
        return BorderDay.run(state, C, day, p, counts, h, new SplittableRandom(7), 200);
    }

    @Test
    void neighboursDriftApartUnlessTreatiesBindThem()
    {
        final WorldState state = world(NationKind.AI);
        final Relation r = state.relation("a", "b");
        final Adjacency.Counts c = new Adjacency.Counts(40, 2, 4);
        assertTrue(run(state, NO_DISPUTES, c, DAY).isEmpty());
        assertEquals(-0.25, BorderDay.current(r), 1e-12);
        run(state, NO_DISPUTES, c, DAY + 1);
        assertEquals(-0.5, BorderDay.current(r), 1e-12, "one modifier that moves, not a new one each day");
        assertEquals(1, r.modifiers.stream().filter(m -> BorderDay.BORDER_REASON.equals(m.reason)).count());

        Treaties.sign(state, C, C.treaties.get("open_borders"), "a", "b", DAY + 2, 50);
        run(state, NO_DISPUTES, c, DAY + 2);
        assertEquals(0, BorderDay.current(r), 1e-12, "Open Borders: back to 0 first (0.5 a day) ...");
        assertTrue(r.modifiers.stream().noneMatch(m -> BorderDay.BORDER_REASON.equals(m.reason)), "a modifier at 0 is removed");
        run(state, NO_DISPUTES, c, DAY + 3);
        assertEquals(0.25, BorderDay.current(r), 1e-12, "... then the drift is positive");

        // the border goes away: the modifier fades 0.5 a day and is removed at 0
        run(state, NO_DISPUTES, null, DAY + 4);
        assertEquals(0, BorderDay.current(r), 1e-12);
        assertTrue(r.modifiers.stream().noneMatch(m -> BorderDay.BORDER_REASON.equals(m.reason)));
    }

    @Test
    void bordersNeverCreateARelation()
    {
        final WorldState state = world(NationKind.AI);
        state.relations.clear();
        assertTrue(run(state, ALWAYS, new Adjacency.Counts(40, 2, 4), DAY).isEmpty());
        assertNull(state.relation("a", "b"), "factions that have not met are left alone");
    }

    @Test
    void contestedChunksCauseBorderDisputesWithACasusBelli()
    {
        final WorldState state = world(NationKind.AI);
        // b has 4 chunks contested by a, a only 2 by b: a is the one pressing
        final List<BorderDay.Dispute> out = run(state, ALWAYS, new Adjacency.Counts(40, 2, 4), DAY);
        assertEquals(List.of(new BorderDay.Dispute("a", "b", 6)), out);
        final Relation r = state.relation("a", "b");
        final OpinionModifier skirmish = r.modifiers.stream()
            .filter(m -> (AiDiplomacy.INCIDENT_REASON + BorderDay.DISPUTE_INCIDENT).equals(m.reason)).findFirst().orElseThrow();
        assertEquals(BorderDay.DISPUTE_OPINION, skirmish.amount, 1e-12);
        assertEquals(DAY + AiDiplomacy.INCIDENT_DAYS, skirmish.expiresDay);
        assertTrue(Wars.hasCasusBelli(state, "b", "a", "border_dispute", DAY), "the victim may answer it with a war");
        assertFalse(Wars.hasCasusBelli(state, "a", "b", "border_dispute", DAY));
        final LedgerEntry e = state.ledgers.get("a").get(state.ledgers.get("a").size() - 1);
        assertEquals("colonynations.ledger.border_dispute", e.key);
        assertEquals("6", e.args.get(2));
        // the incident stacks at most twice, as AiDiplomacy's
        run(state, ALWAYS, new Adjacency.Counts(40, 2, 4), DAY + 1);
        run(state, ALWAYS, new Adjacency.Counts(40, 2, 4), DAY + 2);
        assertEquals(AiDiplomacy.INCIDENT_STACK,
            r.modifiers.stream().filter(m -> (AiDiplomacy.INCIDENT_REASON + BorderDay.DISPUTE_INCIDENT).equals(m.reason)).count());
    }

    @Test
    void noBorderDisputeBetweenAlliesWithAPlayerOrWhenAnotherModCancelsIt()
    {
        final Adjacency.Counts c = new Adjacency.Counts(40, 2, 4);
        final WorldState allies = world(NationKind.AI);
        Treaties.sign(allies, C, C.treaties.get("alliance"), "a", "b", DAY, 50);
        assertTrue(run(allies, ALWAYS, c, DAY).isEmpty());
        assertEquals(0.25, BorderDay.current(allies.relation("a", "b")), 1e-12, "allies drift closer");

        final WorldState withPlayer = world(NationKind.PLAYER);
        assertTrue(run(withPlayer, ALWAYS, c, DAY).isEmpty(), "a player's border dispute is the player event, not an AI incident");
        assertEquals(-0.25, BorderDay.current(withPlayer.relation("a", "b")), 1e-12, "the drift still applies");

        final WorldState cancelled = world(NationKind.AI);
        assertTrue(run(cancelled, ALWAYS, c, DAY, (kind, actor, target) -> !"border_dispute".equals(kind)).isEmpty());
        assertTrue(cancelled.grievances.isEmpty());
    }

    @Test
    void anEndedFactionsBorderFades()
    {
        final WorldState state = world(NationKind.AI);
        run(state, NO_DISPUTES, new Adjacency.Counts(64, 0, 16), DAY);
        assertEquals(-0.5, BorderDay.current(state.relation("a", "b")), 1e-12, "full pressure: -0.5 a day");
        state.nation("b").endedDay = DAY;
        run(state, ALWAYS, new Adjacency.Counts(64, 0, 16), DAY + 1);
        assertEquals(0, BorderDay.current(state.relation("a", "b")), 1e-12);
        assertTrue(state.grievances.isEmpty());
    }

    // ------------------------------------------------------------------------------------------------ traffic

    @Test
    void crossingTrafficIsAMeanOverTheLastSevenDays()
    {
        final Traffic t = new Traffic();
        t.record("a", "b", 10);
        t.record("a", "b", 10);
        t.record("a", "b", 10);
        t.record("a", "b", 11);
        t.record("b", "a", 12);
        t.record("b", "a", 12);
        t.record("a", "a", 12); // not a crossing
        assertEquals(6 / 7.0, t.perDay("a", "b", 13), 1e-12, "(3 + 1 + 2) / 7");
        assertEquals(4 / 7.0, t.perDay("b", "a", 12), 1e-12, "today is left out");
        assertEquals(3 / 7.0, t.perDay("a", "b", 18), 1e-12, "days 11..17");
        t.record("a", "b", 17); // the ring slot of day 10
        assertEquals(4 / 7.0, t.perDay("a", "b", 18), 1e-12, "days 11..17: 1 + 2 + 1");
        assertEquals(0, t.perDay("a", "b", 30), 1e-12);
        assertEquals(0, t.perDay("a", "c", 13), 1e-12);
    }
}
