package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Outposts Phase 1b part 2 (docs/outposts/design.md 3.1, 3.4, 3.5 and 5.5): the player's charter checks, the record made
 * before the colony, and the level cap for work orders.
 */
class OutpostCharterTest
{
    private static final String DIM = "minecraft:overworld";
    private static final String SOV = "00000000-0000-0000-0000-000000000001";
    private static final String LORD = "00000000-0000-0000-0000-000000000002";
    private static final String MEMBER = "00000000-0000-0000-0000-000000000003";

    @AfterEach
    void resetSettings()
    {
        Outposts.settings = Outposts.Settings.defaults();
    }

    private static Content content()
    {
        return TestContent.get();
    }

    /** A player faction with a real capital colony at chunk (0, 0). */
    private static Nation playerFaction(final WorldState st)
    {
        final Nation n = new Nation();
        n.id = "p1";
        n.name = "p1";
        n.kind = NationKind.PLAYER;
        n.government = "monarchy";
        n.ownerUuid = SOV;
        n.members.put(SOV, FactionRank.SOVEREIGN);
        n.members.put(LORD, FactionRank.LORD);
        n.members.put(MEMBER, FactionRank.MEMBER);
        st.nations.put(n.id, n);
        final Settlement s = new Settlement();
        s.id = "home";
        s.name = "Home";
        s.nation = n.id;
        s.dimension = DIM;
        s.x = 8;
        s.z = 8;
        s.tier = SettlementTier.VILLAGE;
        s.state = SettlementState.REAL;
        s.colonyId = 1;
        s.playerOwned = true;
        s.ownerUuid = SOV;
        s.buildings.add(new BuildingRecord("townhall", 2));
        st.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        return n;
    }

    private static Outposts.World people(final int people)
    {
        return new Outposts.World()
        {
            @Override
            public int realPeople(final Settlement s)
            {
                return people;
            }
        };
    }

    private static Outposts.Site site(final int cx, final int cz)
    {
        return new Outposts.Site(DIM, cx * 16 + 8, 64, cz * 16 + 8);
    }

    private static List<Outposts.Failure> fails(final WorldState st, final Nation n, final Outposts.World w, final Outposts.Charter ch)
    {
        return Outposts.check(st, content(), n, site(20, 0), Outposts.settings, w, 0, ch).failures();
    }

    @Test
    void emeraldItemsRoundTheCostUp()
    {
        assertEquals(60, Outposts.emeraldItems(60.0));
        assertEquals(61, Outposts.emeraldItems(60.01));
        assertEquals(0, Outposts.emeraldItems(-3));
    }

    @Test
    void theSovereignOrALordFoundsAMemberDoesNot()
    {
        final WorldState st = new WorldState();
        final Nation n = playerFaction(st);
        assertTrue(Outposts.mayCharter(n, SOV));
        assertTrue(Outposts.mayCharter(n, LORD));
        assertFalse(Outposts.mayCharter(n, MEMBER));
        assertFalse(Outposts.mayCharter(n, "00000000-0000-0000-0000-000000000009"));
        // A faction without members (spec 02 off): its owner.
        n.members.clear();
        assertTrue(Outposts.mayCharter(n, SOV));
        assertFalse(Outposts.mayCharter(n, LORD));
        // An AI faction has no charter.
        n.kind = NationKind.AI;
        assertFalse(Outposts.mayCharter(n, SOV));
    }

    @Test
    void theCharterChecksRankSettlersHubItemAndEmeraldItems()
    {
        final WorldState st = new WorldState();
        final Nation n = playerFaction(st);
        // Design 3.4: cost distance 20 (straight line), no outposts yet: 40 + 1.0 x 20 = 60 emerald items.
        final Outposts.Charter ok = new Outposts.Charter(SOV, 60, true);
        final Outposts.Check c = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, people(8), 0, ok);
        assertTrue(c.ok(), c.failures().toString());
        assertEquals(60.0, c.cost(), 1e-9);
        assertEquals("home", c.parent().id);
        // Without a charter a player faction is still sent to the Government bookmark.
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, people(8), 0).failures().contains(Outposts.Failure.PLAYER_FACTION));

        assertEquals(List.of(Outposts.Failure.RANK), fails(st, n, people(8), new Outposts.Charter(MEMBER, 60, true)));
        assertEquals(List.of(Outposts.Failure.SETTLERS), fails(st, n, people(7), ok), "3 leave, 5 must stay");
        assertEquals(List.of(Outposts.Failure.SETTLERS), fails(st, n, people(-1), ok), "the parent's colony cannot be read");
        assertEquals(List.of(Outposts.Failure.HUB_ITEM), fails(st, n, people(8), new Outposts.Charter(LORD, 60, false)));
        assertEquals(List.of(Outposts.Failure.FUNDS), fails(st, n, people(8), new Outposts.Charter(LORD, 59, true)));
        final Settlement home = st.settlement("home");
        home.state = SettlementState.ABSTRACT;
        assertEquals(List.of(Outposts.Failure.PARENT_SIMULATED), fails(st, n, people(8), ok));
    }

    @Test
    void theRecordComesFirstAndCanBeTakenBack()
    {
        final WorldState st = new WorldState();
        final Nation n = playerFaction(st);
        final Outposts.Charter ch = new Outposts.Charter(LORD, 64, true);
        final Outposts.Check c = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, people(10), 3, ch);
        assertTrue(c.ok(), c.failures().toString());
        final Settlement o = Outposts.foundReal(st, content(), n, c, site(20, 0), ch, 3);
        assertNotNull(o);
        assertTrue(Outposts.isOutpost(o));
        assertEquals(SettlementState.REAL, o.state);
        assertTrue(o.playerOwned);
        assertEquals(LORD, o.ownerUuid);
        assertEquals(0, o.levelOf("townhall"), "the player's builder builds level 1");
        assertEquals("Home Outpost", o.name, "a player faction has no culture: named after its parent");
        assertEquals(-1, o.colonyId, "the server sets it once the colony exists");
        final OutpostRecord r = st.outposts.get(o.id);
        assertEquals("home", r.parent);
        assertEquals("player", r.purpose);
        assertEquals(60.0, r.paid, 1e-9);
        assertEquals(1, Outposts.outposts(st, n).size());
        assertTrue(n.history.isEmpty(), "the history line is written once the colony exists");

        Outposts.unfound(st, n, o);
        assertNull(st.settlement(o.id));
        assertNull(st.outposts.get(o.id));
        assertFalse(n.settlements.contains(o.id));
        assertEquals(0, Outposts.outposts(st, n).size());
        // A failed check founds nothing.
        final Outposts.Check bad = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, people(10), 3, new Outposts.Charter(MEMBER, 64, true));
        assertNull(Outposts.foundReal(st, content(), n, bad, site(20, 0), ch, 3));
    }

    @Test
    void workOrdersPastTheLevelCapAreRefused()
    {
        final Outposts.Settings set = Outposts.Settings.defaults();
        // Design 5.5: the hub to hubMaxLevel (3).
        assertFalse(HutCap.levelRefused(content(), "monarchy", "townhall", 1, set));
        assertFalse(HutCap.levelRefused(content(), "monarchy", "townhall", 3, set));
        assertTrue(HutCap.levelRefused(content(), "monarchy", "townhall", 4, set));
        // Design 5.4: a listed building to its maxLevel (guardtower 3).
        assertFalse(HutCap.levelRefused(content(), "monarchy", "guardtower", 3, set));
        assertTrue(HutCap.levelRefused(content(), "monarchy", "guardtower", 4, set));
        // Not on the list (taken down anyway), helpers and unknown types: left alone.
        assertFalse(HutCap.levelRefused(content(), "monarchy", "tavern", 5, set));
        assertFalse(HutCap.levelRefused(content(), "monarchy", "postbox", 2, set));
        assertFalse(HutCap.levelRefused(content(), "monarchy", null, 9, set));
    }
}
