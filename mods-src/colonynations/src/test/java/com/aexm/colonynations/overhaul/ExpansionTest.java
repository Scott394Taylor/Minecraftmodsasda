package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.border.MigrationRecord;
import com.aexm.colonynations.overhaul.region.Expansion;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.worldgen.SitePlanner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI expansion into neighbouring regions (design 1.7, D-V164) and the culture-border migration's wait limit (D-V163).
 * The store is {@link RegionRulesTest#store()}: regions A (site chunk 3), B (12), C (24), D (35) in a strip along x,
 * each bordering the next; every site at chunk z 4.
 */
class ExpansionTest
{
    private static final String DIM = "minecraft:overworld";
    private static final Founding.Settings FOUNDING = Founding.Settings.defaults();

    private RegionStore store;

    @BeforeEach
    void setUp()
    {
        store = RegionRulesTest.store();
        RegionRules.stores = d -> DIM.equals(d) ? store : null;
        Expansion.settings = new Expansion.Settings(true, 1, 200);
    }

    @AfterEach
    void reset()
    {
        RegionRules.stores = null;
        Expansion.settings = Expansion.Settings.off();
    }

    /** A new AI faction whose capital stands in the middle of chunk {@code chunkX} (row z 4). */
    private static Nation faction(final WorldState state, final Content c, final int chunkX, final long roll)
    {
        final Settlement cap = Founding.found(state, c, new SitePlanner.Site(chunkX, 0, chunkX * 16 + 8, 72, roll), DIM, 64, Set.of("c:is_plains"),
            new Founding.Settings(0.0, 3000, 4, 0.30, 0.10, 3500));
        assertNotNull(cap);
        return state.nation(cap.nation);
    }

    private List<Expansion.Proposal> proposals(final WorldState state, final Content c, final long day)
    {
        return Expansion.proposals(state, c, RegionRules.stores, day, FOUNDING, k -> false, null);
    }

    @Test
    void aFactionProposesTheNeutralRegionNextToItsOwn()
    {
        final Content c = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, c, 2, 11L);
        final List<Expansion.Proposal> p = proposals(state, c, 5);
        assertEquals(1, p.size());
        assertEquals("rB", p.get(0).region());
        assertEquals(n.id, p.get(0).faction());
        assertEquals(Expansion.key(DIM, "rB", n.id), p.get(0).key());
        assertEquals(n.id, Expansion.factionOf(p.get(0).key()));
        assertEquals(12 * 16 + 8, p.get(0).blockX());
        assertEquals(4 * 16 + 8, p.get(0).blockZ());
    }

    @Test
    void skippedReservedAndHeldRegionsAreNotProposed()
    {
        final Content c = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, c, 2, 11L);
        // planned, rejected or in flight
        assertTrue(Expansion.proposals(state, c, RegionRules.stores, 5, FOUNDING, k -> k.contains("|rB|"), null).isEmpty());
        // kept for a minor faction
        assertTrue(Expansion.proposals(state, c, RegionRules.stores, 5, FOUNDING, k -> false, (s, r) -> "rB".equals(r.id)).isEmpty());
        // held by another faction's town
        final Nation other = faction(state, c, 10, 13L);
        assertNotEquals(n.id, other.id);
        assertTrue(proposals(state, c, 5).stream().noneMatch(p -> p.faction().equals(n.id)));
    }

    @Test
    void aRegionIsProposedToOneFactionAtMost()
    {
        final Content c = TestContent.get();
        final WorldState state = new WorldState();
        final Nation a = faction(state, c, 2, 11L);   // region A: borders B
        final Nation b = faction(state, c, 28, 13L);  // region C: borders B and D
        final List<Expansion.Proposal> p = proposals(state, c, 5);
        assertEquals(2, p.size());
        assertNotEquals(p.get(0).region(), p.get(1).region());
        assertTrue(p.stream().anyMatch(x -> x.faction().equals(a.id)) || p.stream().anyMatch(x -> x.faction().equals(b.id)));
    }

    @Test
    void aFactionAtItsCapOrEndedDoesNotExpand()
    {
        final Content c = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, c, 2, 11L);
        for (int i = 0; i < 10; i++)
        {
            n.settlements.add("ghost" + i);
        }
        assertTrue(proposals(state, c, 5).isEmpty());
        assertFalse(Expansion.expands(c, n, FOUNDING));
        n.settlements.removeIf(id -> id.startsWith("ghost"));
        assertTrue(Expansion.expands(c, n, FOUNDING));
        n.minor = true;
        assertTrue(proposals(state, c, 5).isEmpty());
        n.minor = false;
        Expansion.settings = Expansion.Settings.off();
        assertTrue(proposals(state, c, 5).isEmpty());
    }

    @Test
    void eachFactionIsDueOnceEveryInterval()
    {
        for (final String id : List.of("n1", "n2", "n17", "nabc"))
        {
            int due = 0;
            for (long day = 100; day < 110; day++)
            {
                due += Expansion.due(id, day, 10) ? 1 : 0;
            }
            assertEquals(1, due, id);
        }
        assertTrue(Expansion.due("n1", 7, 1));
    }

    @Test
    void theFoundingStillNeedsANeighbourRegion()
    {
        final Content c = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, c, 2, 11L);
        assertTrue(Expansion.mayStill(state, c, n, DIM, 12 * 16 + 8, 72, FOUNDING));
        // C does not border A
        assertFalse(Expansion.mayStill(state, c, n, DIM, 24 * 16 + 8, 72, FOUNDING));
        // its own region is settled
        assertFalse(Expansion.mayStill(state, c, n, DIM, 3 * 16 + 8, 72, FOUNDING));
        assertFalse(Expansion.mayStill(state, c, null, DIM, 12 * 16 + 8, 72, FOUNDING));
    }

    @Test
    void theExpansionTownJoinsItsFaction()
    {
        final Content c = TestContent.get();
        final WorldState state = new WorldState();
        final Nation n = faction(state, c, 2, 11L);
        final int events = n.history.size();
        final Settlement s = Founding.foundFor(state, c, new SitePlanner.Site(0, 0, 12 * 16 + 8, 72, 99L), DIM, 64, Set.of("c:is_desert"), FOUNDING, n);
        assertNotNull(s);
        assertEquals(n.id, s.nation);
        assertTrue(n.settlements.contains(s.id));
        assertEquals(n.culture, state.nation(s.nation).culture);
        assertEquals(events + 1, n.history.size());
        assertEquals(FactionEvent.EXPANDED, n.history.get(n.history.size() - 1).type);
        assertEquals(1, state.nations.size());
        // its region is now held, so nothing more is proposed there
        assertTrue(proposals(state, c, 5).stream().noneMatch(p -> p.region().equals("rB")));
    }

    @Test
    void theBorderMigrationWaitsAtMostTheConfiguredDays()
    {
        final MigrationRecord rec = new MigrationRecord(DIM, 10);
        assertFalse(rec.waitOver(10, 1));
        assertTrue(rec.waitOver(11, 1));
        assertTrue(rec.waitOver(10, 0));
        assertFalse(rec.waitOver(500, -1));
        rec.startedDay = -1;
        assertFalse(rec.waitOver(500, 1));
    }
}
