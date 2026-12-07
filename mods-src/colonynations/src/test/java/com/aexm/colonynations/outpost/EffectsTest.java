package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.threat.Threat;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.territory.Adjacency;
import com.aexm.colonynations.territory.BorderEffects;
import com.aexm.colonynations.territory.Influence;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Outposts Phase 3b (docs/outposts/design.md 10.1 to 10.3): influence, threat pressure and staging. */
class EffectsTest
{
    private static final String DIM = "minecraft:overworld";
    private static final Content C = TestContent.get();

    @AfterEach
    void reset()
    {
        Outposts.settings = Outposts.Settings.defaults();
        Pressure.clear();
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static Nation faction(final WorldState st, final String id)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.culture = C.cultures.keySet().iterator().next();
        n.government = "monarchy";
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final int cx, final int cz)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = cx * 16 + 8;
        s.z = cz * 16 + 8;
        s.tier = SettlementTier.VILLAGE;
        s.state = SettlementState.ABSTRACT;
        s.population = 20;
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
        final Settlement s = town(st, n, id, cx, cz);
        s.kind = Outposts.KIND;
        s.role = Outposts.ROLE;
        s.tier = SettlementTier.HAMLET;
        s.population = 3;
        final OutpostRecord r = new OutpostRecord();
        r.parent = n.capital;
        st.outposts.put(id, r);
        return s;
    }

    // ------------------------------------------------------------------------------------------------ 10.1 influence

    /** Design 10.1: a Military Order outpost (drive strength 1.25, reach 1.25): S 1.0, lambda 10, Dmax 13.9. */
    @Test
    void influenceWorkedExample()
    {
        final WorldState st = new WorldState();
        final Nation b = faction(st, "b");
        final Settlement village = town(st, b, "v", 0, 0);
        village.population = 40;
        final Settlement o = outpost(st, b, "o", 20, 0);
        final Influence.Params p = Influence.Params.defaults();

        final double s = TerritoryInputs.outpostStrength(C, o, 1.25);
        assertEquals(1.0, s, 1e-12);
        final double lambda = Influence.lambda(p, 1.25);
        assertEquals(10.0, lambda, 1e-12);
        assertEquals(13.86, Influence.maxDistance(s, lambda, p.minInfluence()), 0.01);

        // The village of 40 at Stability 50 keeps the tier formula: 1.5 x 1.2 x 1.25 x 1.0 = 2.25, Dmax 22.0.
        assertEquals(-1, TerritoryInputs.outpostStrength(C, village, 1.25), 1e-12);
        final double sv = Influence.strength(p, village.tier.ordinal(), false, 40, 1.25, 50);
        assertEquals(2.25, sv, 1e-12);
        assertEquals(21.97, Influence.maxDistance(sv, lambda, p.minInfluence()), 0.01);

        // Module off: the outpost is an ordinary source again.
        Outposts.settings = Outposts.Settings.defaults().withEnabled(false);
        assertEquals(-1, TerritoryInputs.outpostStrength(C, o, 1.25), 1e-12);
    }

    /**
     * Phase 3c part 2 (design 13): the Outpost page's influence line is design 10.1's Dmax for the faction's own drive. A
     * Military Order outpost with no goal modifier: S = 0.8 x 1.25 = 1.0, lambda 10, Dmax 13.86 cost units.
     */
    @Test
    void outpostPageReach()
    {
        final WorldState st = new WorldState();
        final Nation b = faction(st, "b");
        b.government = "military_order_state";
        final Settlement village = town(st, b, "v", 0, 0);
        final Settlement o = outpost(st, b, "o", 20, 0);
        final Influence.Params p = Influence.Params.defaults();
        assertEquals(13.86, TerritoryInputs.outpostReach(C, b, o, p, TerritoryInputs.DriveParams.none()), 0.01);
        assertEquals(-1, TerritoryInputs.outpostReach(C, b, village, p, TerritoryInputs.DriveParams.none()), 1e-12, "not an outpost");
        assertEquals(-1, TerritoryInputs.outpostReach(C, null, o, p, TerritoryInputs.DriveParams.none()), 1e-12, "no faction");
        Outposts.settings = Outposts.Settings.defaults().withEnabled(false);
        assertEquals(-1, TerritoryInputs.outpostReach(C, b, o, p, TerritoryInputs.DriveParams.none()), 1e-12, "module off");
    }

    // ------------------------------------------------------------------------------------------------ 10.2 threat

    /** Design 10.2 table: power 0.5, intent 0.2, mobilized 50, a = 0.5, c = 0.25, capital distance 40 chunks. */
    @Test
    void threatWorkedExample()
    {
        final ThreatDef d = C.threat();
        final BorderEffects.Params p = BorderEffects.Params.defaults();
        final Adjacency.Counts counts = new Adjacency.Counts(32, 4, 0); // 32 / 64 = 0.5, 4 / 16 = 0.25
        final int[] near = {0, 2, 4};
        final double[] offense = {0.450, 0.500, 0.550};
        final double[] proximity = {0.3479, 0.3979, 0.4479};
        final double[] threat = {0.3770, 0.3995, 0.4220};
        for (int i = 0; i < near.length; i++)
        {
            final double off = Threat.offense(d, 50, near[i]);
            final double prox = BorderEffects.proximity(p, counts, 40, near[i]);
            assertEquals(offense[i], off, 1e-9, "offense with " + near[i]);
            assertEquals(proximity[i], prox, 1e-4, "proximity with " + near[i]);
            assertEquals(threat[i], Threat.score(d, new Threat.Terms(0.5, prox, off, 0.2)), 1e-4, "threat with " + near[i]);
        }
        // Four outposts raise the threat by 0.045, short of the "significant" 0.45 on their own.
        assertEquals(0.045, Threat.score(d, new Threat.Terms(0.5, BorderEffects.proximity(p, counts, 40, 4), Threat.offense(d, 50, 4), 0.2))
            - Threat.score(d, new Threat.Terms(0.5, BorderEffects.proximity(p, counts, 40, 0), Threat.offense(d, 50, 0), 0.2)), 1e-9);
    }

    /** With territory: B's outposts count when a chunk A owns lies within 16 chunks (Euclidean); B's own chunks never. */
    @Test
    void pressureCountsOwnedChunksWithinTheRadius()
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "a");
        final Nation b = faction(st, "b");
        town(st, a, "a1", 40, 0);
        town(st, b, "b1", -40, 0);
        outpost(st, b, "near", 5, 0);   // A owns x >= 20: 15 chunks away
        outpost(st, b, "far", 3, 0);    // 17 chunks away
        outpost(st, b, "diag", 8, 9);   // nearest owned chunk (20, 9): 12 chunks
        final Pressure.Owners owners = (dim, x, z) -> !DIM.equals(dim) ? null : x >= 20 ? "a" : x <= -20 ? "b" : null;

        final Map<String, Map<String, Integer>> t = Pressure.compute(st, C, owners, 16);
        assertEquals(Map.of("b", Map.of("a", 2)), t);

        Pressure.owners = owners;
        st.day = 3;
        assertEquals(2, Pressure.near(st, C, "b", "a"));
        assertEquals(0, Pressure.near(st, C, "a", "b"), "A has no outposts");
        assertEquals(0, Pressure.near(st, C, "b", "b"));

        // A fourth outpost the same day: the table is rebuilt because the outpost count changed.
        outpost(st, b, "fourth", 10, -5);
        assertEquals(3, Pressure.near(st, C, "b", "a"));

        // A ruin presses on no one.
        st.settlements.get("near").state = SettlementState.RUIN;
        Pressure.invalidate();
        assertEquals(2, Pressure.near(st, C, "b", "a"));

        Outposts.settings = Outposts.Settings.defaults().withEnabled(false);
        assertEquals(0, Pressure.near(st, C, "b", "a"), "module off");
    }

    /** Territory off: within effects.fallbackChunks (30) chunks of one of A's settlements, same dimension. */
    @Test
    void pressureFallsBackToSettlementDistance()
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "a");
        final Nation b = faction(st, "b");
        town(st, a, "a1", 0, 0);
        town(st, b, "b1", 100, 0);
        outpost(st, b, "in", 29, 0);
        outpost(st, b, "out", 31, 0);
        final Settlement nether = outpost(st, b, "nether", 2, 0);
        nether.dimension = "minecraft:the_nether";

        assertEquals(30, C.outpostRules().effects.fallbackChunks, 1e-12);
        assertEquals(Map.of("b", Map.of("a", 1)), Pressure.compute(st, C, null, 16));
        assertEquals(1, Pressure.near(st, C, "b", "a"));
    }

    // ------------------------------------------------------------------------------------------------ 10.3 staging

    /** Design 10.3: an outpost within 30 chunks of a defender settlement shortens the engagement interval 5 to 4. */
    @Test
    void stagingShortensTheInterval()
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "a");
        final Nation d = faction(st, "d");
        town(st, a, "a1", 300, 0);
        town(st, d, "d1", 0, 0);
        final War w = new War();
        w.attacker = "a";
        w.defender = "d";

        assertFalse(Staging.staged(st, C, w));
        assertEquals(5, Staging.interval(st, C, w, 5));

        final Settlement o = outpost(st, a, "o", 35, 0);
        assertFalse(Staging.staged(st, C, w), "35 chunks is beyond 30");
        o.x = 25 * 16 + 8;
        assertTrue(Staging.staged(st, C, w));
        assertEquals(4, Staging.interval(st, C, w, 5));
        assertEquals(1, Staging.interval(st, C, w, 1), "never below one day");

        o.state = SettlementState.RUIN;
        assertEquals(5, Staging.interval(st, C, w, 5), "a ruin stages nothing");
        o.state = SettlementState.ABSTRACT;
        Outposts.settings = Outposts.Settings.defaults().withEnabled(false);
        assertEquals(5, Staging.interval(st, C, w, 5), "module off");
    }

    /** Design 10.3: the war review's reach runs from the nearest of the capital and the attacker's outposts. */
    @Test
    void reachRunsFromTheNearestOutpost()
    {
        final WorldState st = new WorldState();
        final Nation a = faction(st, "a");
        final Nation d = faction(st, "d");
        final Settlement home = town(st, a, "a1", 300, 0);
        final Settlement there = town(st, d, "d1", 0, 0);
        assertEquals(4800, Staging.reach(st, a, home, there), 1e-9, "300 chunks = 4,800 blocks, beyond warDistance 4,000");

        final Settlement o = outpost(st, a, "o", 40, 0);
        assertEquals(640, Staging.reach(st, a, home, there), 1e-9);
        o.dimension = "minecraft:the_nether";
        assertEquals(4800, Staging.reach(st, a, home, there), 1e-9, "an outpost in another dimension does not count");
        o.dimension = DIM;
        Outposts.settings = Outposts.Settings.defaults().withEnabled(false);
        assertEquals(4800, Staging.reach(st, a, home, there), 1e-9, "module off");
    }
}
