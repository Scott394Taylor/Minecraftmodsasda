package com.aexm.colonynations.territory;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Scott's expansion border (docs/territory/expansion-border.md): the worked example and each reading. */
class ExpansionBorderTest
{
    private static final String DIM = "minecraft:overworld";

    @AfterEach
    void reset()
    {
        ExpansionBorder.settings = ExpansionBorder.Settings.defaults();
        Outposts.settings = Outposts.Settings.defaults();
    }

    private static Content content()
    {
        return TestContent.get();
    }

    /** An AI faction without a government (neutral drive: strength 1, reach 1), Stability 50 (no government record). */
    private static Nation faction(final WorldState st, final String id, final String culture)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = culture;
        st.nations.put(id, n);
        return n;
    }

    private static Settlement holding(final WorldState st, final Nation n, final String id, final int x, final int z, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = x;
        s.z = z;
        s.tier = SettlementTier.HAMLET;
        s.state = SettlementState.ABSTRACT;
        s.population = people;
        s.buildings.add(new BuildingRecord("townhall", 1));
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    @Test
    void theWorkedExample()
    {
        ExpansionBorder.settings = ExpansionBorder.Settings.defaults().withMaxChunks(0); // the x5 rule alone
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", "valeborn");
        final Settlement cap = holding(st, n, "cap1", 0, 0, 10);
        // S = 1 (hamlet) x 1.5 (capital) x (1 + 0.5 x 10/100) x 1 (drive) x (0.75 + 0.5 x 50/100) = 1.575
        // Dmax = 8 x ln(1.575 / 0.25) = 14.7244 chunks; x 5 x 16 = 1177.95 blocks; an outpost x 2 = 2355.90 blocks.
        final double r = TerritoryInputs.borderRadius(content(), n, cap, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults());
        assertEquals(8 * Math.log(1.575 / 0.25), r, 1e-9);
        assertEquals(14.7244, r, 1e-4);
        final ExpansionBorder.Settings set = ExpansionBorder.settings;
        assertEquals(1177.95, ExpansionBorder.limitBlocks(content(), n, cap, ExpansionBorder.Kind.SETTLEMENT, set), 0.01);
        assertEquals(2355.90, ExpansionBorder.limitBlocks(content(), n, cap, ExpansionBorder.Kind.OUTPOST, set), 0.01);

        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 1170, 0, ExpansionBorder.Kind.SETTLEMENT));
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 1190, 0, ExpansionBorder.Kind.SETTLEMENT));
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 1190, 0, ExpansionBorder.Kind.OUTPOST), "an outpost may go twice as far");
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 0, 2360, ExpansionBorder.Kind.OUTPOST));
        final ExpansionBorder.Zone miss = ExpansionBorder.zone(st, content(), n, DIM, 1190, 0, ExpansionBorder.Kind.SETTLEMENT);
        assertSame(cap, miss.holding());
        assertEquals(1190, miss.distanceBlocks(), 1e-9);
        assertFalse(miss.inside());
    }

    @Test
    void theBorderGrowsWithEachNewSettlementAndOutpost()
    {
        ExpansionBorder.settings = ExpansionBorder.Settings.defaults().withMaxChunks(0); // the x5 rule alone
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", "valeborn");
        holding(st, n, "cap1", 0, 0, 10);
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 2000, 0, ExpansionBorder.Kind.SETTLEMENT));
        // A second settlement 1,100 blocks east: S = 1.05 (no capital bonus), Dmax = 8 ln 4.2 = 11.48 chunks, x 80 = 918.5.
        holding(st, n, "s2", 1100, 0, 10);
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 2000, 0, ExpansionBorder.Kind.SETTLEMENT), "900 from the new one");
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 2030, 0, ExpansionBorder.Kind.SETTLEMENT), "930 > 918.5");
        // A town that moves (the founding-sites rescreen) is measured against the faction's other holdings only.
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 1300, 0, ExpansionBorder.Kind.SETTLEMENT, "s2"), "1,300 > 1,177.95 from the capital");
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 1300, 0, ExpansionBorder.Kind.SETTLEMENT, "cap1"), "200 from s2");
        // An outpost 900 further: S = 0.8 x drive, Dmax = 8 ln 3.2 = 9.305 chunks, x 80 = 744.4; it widens the border too.
        final Settlement o = holding(st, n, "o1", 2000, 0, 3);
        o.kind = Outposts.KIND;
        final double r = TerritoryInputs.borderRadius(content(), n, o, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults());
        assertEquals(8 * Math.log(3.2), r, 1e-9);
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 2740, 0, ExpansionBorder.Kind.SETTLEMENT));
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 2750, 0, ExpansionBorder.Kind.SETTLEMENT));
        // A grown town reaches farther: population 100 gives S = 1.5 x 1.5 = 2.25 at the capital.
        st.settlements.get("cap1").population = 100;
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 0, 1400, ExpansionBorder.Kind.SETTLEMENT), "8 ln 9 x 80 = 1406.2");
    }

    @Test
    void otherDimensionsRuinsAndTheSwitch()
    {
        ExpansionBorder.settings = ExpansionBorder.Settings.defaults().withMaxChunks(0); // the x5 rule alone
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", "valeborn");
        holding(st, n, "cap1", 0, 0, 10);
        assertTrue(ExpansionBorder.allows(st, content(), n, "minecraft:the_nether", 9000, 0, ExpansionBorder.Kind.SETTLEMENT),
            "no holding in that dimension: the first settlement there is free");
        assertNull(ExpansionBorder.zone(st, content(), n, "minecraft:the_nether", 9000, 0, ExpansionBorder.Kind.SETTLEMENT));
        final Settlement far = holding(st, n, "s2", 5000, 0, 10);
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 5500, 0, ExpansionBorder.Kind.SETTLEMENT));
        far.state = SettlementState.RUIN;
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 5500, 0, ExpansionBorder.Kind.SETTLEMENT), "a ruin draws no border");
        ExpansionBorder.settings = ExpansionBorder.settings.withEnabled(false);
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 5500, 0, ExpansionBorder.Kind.SETTLEMENT), "off: no limit");
    }

    /**
     * Scott 05:40Z: "Reduce the settlement range to within 15 chunks ... so outpost stay further than settlement". The
     * default caps the expansion border at 15 chunks (240 blocks), so the outpost border is 30 chunks (480 blocks).
     */
    @Test
    void theDefaultCapsSettlementsAtFifteenChunksAndOutpostsAtThirty()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", "valeborn");
        final Settlement cap = holding(st, n, "cap1", 0, 0, 10);
        final ExpansionBorder.Settings set = ExpansionBorder.settings;
        assertEquals(15.0, set.maxChunks());
        assertFalse(set.replacesOutpostDistance(), "spec 05's 30-chunk outpost limit stays");
        assertEquals(240.0, ExpansionBorder.limitBlocks(content(), n, cap, ExpansionBorder.Kind.SETTLEMENT, set), 1e-9);
        assertEquals(480.0, ExpansionBorder.limitBlocks(content(), n, cap, ExpansionBorder.Kind.OUTPOST, set), 1e-9);
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 240, 0, ExpansionBorder.Kind.SETTLEMENT));
        assertFalse(ExpansionBorder.allows(st, content(), n, DIM, 241, 0, ExpansionBorder.Kind.SETTLEMENT));
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 0, 470, ExpansionBorder.Kind.OUTPOST));
        // Each new holding adds its own 15-chunk circle: a town 200 blocks east lets the next one go to 440.
        holding(st, n, "s2", 200, 0, 10);
        assertTrue(ExpansionBorder.allows(st, content(), n, DIM, 440, 0, ExpansionBorder.Kind.SETTLEMENT));
        // A holding whose x5 radius is below the cap keeps its own: x5 of a 1-chunk radius is 5 chunks.
        final Settlement weak = holding(st, n, "o1", -1000, 0, 0);
        weak.kind = Outposts.KIND;
        final double r = TerritoryInputs.borderRadius(content(), n, weak, Influence.Params.defaults(), TerritoryInputs.DriveParams.defaults());
        assertEquals(Math.min(15, 5 * r) * 16, ExpansionBorder.limitBlocks(content(), n, weak, ExpansionBorder.Kind.SETTLEMENT, set), 1e-9);
    }

    /** AI founding: a world-gen site joins its culture's faction only inside that faction's expansion border. */
    @Test
    void aNewTownJoinsOnlyInsideTheBorder()
    {
        final Content c = content();
        final Founding.Settings settings = new Founding.Settings(1.0, 30000, 4, 0.30, 0.10, 3500);
        for (final int x : new int[] {230, 260})
        {
            final WorldState state = new WorldState();
            for (final String culture : c.cultures.keySet())
            {
                holding(state, faction(state, "n_" + culture, culture), "cap_" + culture, 0, 0, 10);
            }
            final Settlement s = Founding.found(state, c, new SitePlanner.Site(0, 0, x, 0, 4242L), DIM, 64, Set.of("c:is_plains"), settings);
            assertNotNull(s);
            if (x == 230)
            {
                assertTrue(s.nation.startsWith("n_"), "230 blocks is inside 15 chunks (240): joins its culture's faction");
            }
            else
            {
                assertFalse(s.nation.startsWith("n_"), "260 blocks is outside 240 (joinDistance 30,000 no longer counts): a new faction");
            }
        }
    }

    /** Outposts: the outpost border (2 x) refuses with BORDER; spec 05's 30 chunks (maxDistanceChunks) still apply by default. */
    @Test
    void anOutpostOutsideTheOutpostBorderIsRefused()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", "valeborn");
        n.government = "monarchy";
        n.treasury.put(Treasury.CURRENCY, 5000.0);
        final Settlement cap = holding(st, n, "cap1", 8, 8, 30);
        cap.setStock(Resource.FOOD, 500);
        cap.setStock(Resource.WOOD, 100);
        cap.setStock(Resource.STONE, 100);
        final Outposts.World open = new Outposts.World() { };
        // Default: 20 chunks is inside both; 40 chunks is past the 30-chunk limit and the 30-chunk outpost border.
        final Outposts.Check near = Outposts.check(st, content(), n, site(20), Outposts.settings, open, 0);
        assertFalse(near.failures().contains(Outposts.Failure.TOO_FAR), near.failures().toString());
        assertFalse(near.failures().contains(Outposts.Failure.BORDER), near.failures().toString());
        final Outposts.Check far = Outposts.check(st, content(), n, site(40), Outposts.settings, open, 0);
        assertTrue(far.failures().containsAll(java.util.List.of(Outposts.Failure.TOO_FAR, Outposts.Failure.BORDER)), far.failures().toString());
        // A smaller cap (10 chunks, outposts 20): 25 chunks is within the 30-chunk limit but outside the outpost border.
        ExpansionBorder.settings = ExpansionBorder.settings.withMaxChunks(10);
        final Outposts.Check border = Outposts.check(st, content(), n, site(25), Outposts.settings, open, 0);
        assertTrue(border.failures().contains(Outposts.Failure.BORDER), border.failures().toString());
        assertFalse(border.failures().contains(Outposts.Failure.TOO_FAR), border.failures().toString());
        // Uncapped and replacing the limit: 40 chunks is inside the outpost border and no longer too far.
        ExpansionBorder.settings = ExpansionBorder.Settings.defaults().withMaxChunks(0).withReplacesOutpostDistance(true);
        final Outposts.Check wide = Outposts.check(st, content(), n, site(40), Outposts.settings, open, 0);
        assertFalse(wide.failures().contains(Outposts.Failure.TOO_FAR), wide.failures().toString());
        assertFalse(wide.failures().contains(Outposts.Failure.BORDER), wide.failures().toString());
    }

    private static Outposts.Site site(final int chunksEast)
    {
        return new Outposts.Site(DIM, chunksEast * 16 + 8, 64, 8);
    }
}
