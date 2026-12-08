package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.MinorFactionDef;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.FreeCities;
import com.aexm.colonynations.overhaul.order.MinorFactions;
import com.aexm.colonynations.overhaul.order.MinorRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 6 part 1 (docs/overhaul/design.md 9.5): the minor faction templates, which regions hold a minor faction's
 * town, the town and faction it founds, and that a minor faction placed at world generation never joins another by itself.
 */
class OverhaulMinorFactionsTest
{
    private static final String DIM = "minecraft:overworld";

    private static Content content()
    {
        return TestContent.get();
    }

    @Test
    void theFiveTemplatesLoadWithTheirGovernments()
    {
        final Content c = content();
        assertEquals(5, MinorFactions.templates(c).size());
        assertEquals(List.of("clan_chiefdom", "holy_lordship", "merchant_republic", "mining_free_town", "polis"),
            MinorFactions.governments(c).stream().sorted().toList());
        final MinorFactionDef polis = MinorFactions.template(c, "polis");
        assertNotNull(polis);
        assertEquals("influence", polis.small.kind);
        assertEquals("influence", polis.large.kind);
        assertTrue(polis.small.amount < polis.large.amount);
        assertNull(MinorFactions.template(c, "monarchy"));
        for (final MinorFactionDef d : MinorFactions.templates(c))
        {
            assertTrue(MinorFactionDef.BONUSES.contains(d.small.kind), d.id);
            assertTrue(MinorFactionDef.BONUSES.contains(d.large.kind), d.id);
            assertFalse(d.tiers.isEmpty(), d.id);
        }
    }

    @Test
    void aboutOneRegionInSixIsChosenAndTheRollIsFixedBySeed()
    {
        int chosen = 0;
        for (int i = 0; i < 6000; i++)
        {
            if (MinorFactions.chosen(12345L, "r" + i, 6))
            {
                chosen++;
            }
            assertEquals(MinorFactions.chosen(12345L, "r" + i, 6), MinorFactions.chosen(12345L, "r" + i, 6));
        }
        // 1000 expected; a binomial with n 6000 and p 1/6 has a standard deviation of about 29.
        assertTrue(chosen > 880 && chosen < 1120, "chosen " + chosen);
        int differ = 0;
        for (int i = 0; i < 200; i++)
        {
            if (MinorFactions.chosen(1L, "r" + i, 6) != MinorFactions.chosen(2L, "r" + i, 6))
            {
                differ++;
            }
        }
        assertTrue(differ > 0, "another seed chooses other regions");
    }

    @Test
    void onlyNeutralNonCapitalSitesInAProvinceAreMinorSites()
    {
        final RegionStore store = SiteTiersTest.store(); // p1 = rA, rB (capital rB); p2 = rC (capital), rD
        assertTrue(MinorFactions.minorSite(store, store.region("rA")));
        assertFalse(MinorFactions.minorSite(store, store.region("rB")), "province capital site");
        assertFalse(MinorFactions.minorSite(store, store.region("rC")), "province capital site");
        assertTrue(MinorFactions.minorSite(store, store.region("rD")));
        store.region("rA").settlement = "s_taken";
        assertFalse(MinorFactions.minorSite(store, store.region("rA")), "settled");
        // candidate() adds the switch and the seed's choice.
        assertFalse(MinorFactions.candidate(seedChoosing("rD"), store, store.region("rD"), MinorFactions.Settings.off()));
        assertTrue(MinorFactions.candidate(seedChoosing("rD"), store, store.region("rD"), MinorFactions.Settings.defaults()));
    }

    /** A seed for which the region is chosen at 1 in 6. */
    private static long seedChoosing(final String region)
    {
        for (long seed = 1; ; seed++)
        {
            if (MinorFactions.chosen(seed, region, MinorFactions.PER_REGIONS))
            {
                return seed;
            }
        }
    }

    @Test
    void drawFollowsTheWeights()
    {
        final Map<String, Integer> count = new HashMap<>();
        final SplittableRandom rng = new SplittableRandom(99);
        for (int i = 0; i < 5000; i++)
        {
            count.merge(MinorFactions.draw(content(), rng).government, 1, Integer::sum);
        }
        // Equal weights (1 each): every template drawn about 1000 times.
        assertEquals(5, count.size(), count.toString());
        for (final int v : count.values())
        {
            assertTrue(v > 850 && v < 1150, count.toString());
        }
    }

    @Test
    void foundPlansAMinorFactionsTownThatNeighboursKnow()
    {
        final Content c = content();
        final WorldState st = new WorldState();
        // An AI faction 300 blocks away (within relationRadius) and one 5000 away.
        final Settlement nearCap = Founding.found(st, c, new SitePlanner.Site(0, 0, 300, 0, 11L), DIM, 64, Set.of("c:is_plains"),
            Founding.Settings.defaults());
        final Settlement farCap = Founding.found(st, c, new SitePlanner.Site(5, 0, 5000, 0, 13L), DIM, 64, Set.of("c:is_plains"),
            Founding.Settings.defaults());
        assertNotNull(nearCap);
        assertNotNull(farCap);
        final int before = st.nations.size();

        final Settlement s = MinorFactions.found(st, c, new SitePlanner.Site(0, 0, 0, 0, 4242L), DIM, 70, Set.of("c:is_plains"),
            Founding.Settings.defaults().relationRadius(), 9);
        assertNotNull(s);
        assertEquals(before + 1, st.nations.size());
        final Nation n = st.nation(s.nation);
        assertTrue(n.minor);
        assertTrue(n.isAi());
        assertEquals(NationKind.AI, n.kind);
        assertEquals(s.id, n.capital);
        assertEquals(List.of(s.id), new ArrayList<>(n.settlements));
        assertEquals(SettlementState.ABSTRACT, s.state);
        assertTrue(s.tier == SettlementTier.HAMLET || s.tier == SettlementTier.VILLAGE, s.tier.id());
        assertTrue(MinorFactions.governments(c).contains(n.government), n.government);
        assertNotNull(n.gov);
        assertNotNull(s.plannedStyle);
        assertEquals(70, s.y);
        final Nation near = st.nation(nearCap.nation);
        final Nation far = st.nation(farCap.nation);
        assertTrue(n.knownBy.contains(near.id) && near.knownBy.contains(n.id));
        assertFalse(n.knownBy.contains(far.id));
        final MinorRecord rec = st.overhaul.minors.get(n.id);
        assertNotNull(rec);
        assertEquals(MinorRecord.WORLD, rec.origin);
        assertEquals(s.id, rec.settlement);
        assertEquals(9, rec.formedDay);
        assertNull(rec.fromNation);

        // Same site and roll in a fresh world: the same government and tier (seeded).
        final WorldState st2 = new WorldState();
        final Settlement s2 = MinorFactions.found(st2, c, new SitePlanner.Site(0, 0, 0, 0, 4242L), DIM, 70, Set.of("c:is_plains"),
            Founding.Settings.defaults().relationRadius(), 9);
        assertEquals(s.tier, s2.tier);
        assertEquals(n.government, st2.nation(s2.nation).government);
    }

    @Test
    void aWorldMinorNeverJoinsByPressure()
    {
        final WorldState st = new WorldState();
        final Settlement s = MinorFactions.found(st, content(), new SitePlanner.Site(0, 0, 0, 0, 4242L), DIM, 70, Set.of("c:is_plains"), 512, 0);
        assertNotNull(s);
        final MinorRecord rec = st.overhaul.minors.get(s.nation);
        final Allegiance.Settings set = Allegiance.Settings.defaults();
        for (long d = 1; d <= set.joinDays() + 5; d++)
        {
            assertEquals(FreeCities.Join.WAITING, FreeCities.joinDay(st, rec, set, d, d, new ArrayList<>()));
        }
        assertEquals(s.nation, rec.nation);
        assertNull(rec.joinCandidate);
        assertEquals(0, rec.joinDays);
    }

    @Test
    void theSiteIsTheMiddleOfTheSiteChunk()
    {
        final RegionStore store = SiteTiersTest.store();
        final SitePlanner.Site site = MinorFactions.site(7L, store.region("rD"));
        assertEquals(store.region("rD").siteX * 16 + 8, site.x());
        assertEquals(store.region("rD").siteZ * 16 + 8, site.z());
        assertEquals(MinorFactions.roll(7L, "rD"), site.roll());
    }
}
