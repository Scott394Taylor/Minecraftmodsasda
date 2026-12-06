package com.aexm.colonynations.faction;

import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FactionsTest
{
    private static final String DIM = "minecraft:overworld";

    @Test
    void aPlayersColoniesFormOneFactionWithThemAsSovereign()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch);
        final Settlement b = PlayerNations.register(st, DIM, 2, "Pinecrest", 900, 70, 0, "p1", true, ch);
        final Nation f = st.nation(a.nation);
        assertEquals(a.nation, b.nation);
        assertEquals(FactionRank.SOVEREIGN, f.members.get("p1"));
        assertEquals(a.id, f.capital, "the first colony is the capital (spec 08 section 1.1 default)");
        assertEquals("p1", b.ownerUuid);
        assertEquals(Factions.Type.FOUNDED, ch.get(0).type());
        assertEquals(Factions.Type.SETTLEMENT_JOINED, ch.get(ch.size() - 1).type());
        assertSame(f, Factions.factionOf(st, "p1"));
        assertTrue(f.color >= 0);
    }

    @Test
    void aMembersNewColonyJoinsTheirFactionAndMakesThemALord()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch);
        final Nation f = st.nation(a.nation);
        assertEquals(Factions.Outcome.OK, Factions.invite(st, f, "p1", "p2", 0));
        assertEquals(Factions.Outcome.OK, Factions.accept(st, f, "p2", 1, 7, ch));
        assertEquals(FactionRank.MEMBER, f.members.get("p2"));
        final Settlement c = PlayerNations.register(st, DIM, 3, "Ashford", 2000, 64, 0, "p2", true, ch);
        assertEquals(f.id, c.nation);
        assertEquals(FactionRank.LORD, f.members.get("p2"));
    }

    @Test
    void invitationsNeedARankAndExpire()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Nation f = st.nation(PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch).nation);
        assertEquals(Factions.Outcome.NOT_A_MEMBER, Factions.invite(st, f, "stranger", "p2", 0));
        assertEquals(Factions.Outcome.OK, Factions.invite(st, f, "p1", "p2", 0));
        assertEquals(Factions.Outcome.INVITE_EXPIRED, Factions.accept(st, f, "p2", 8, 7, ch));
        assertEquals(Factions.Outcome.NO_INVITE, Factions.accept(st, f, "p2", 8, 7, ch));
        Factions.invite(st, f, "p1", "p2", 8);
        Factions.accept(st, f, "p2", 8, 7, ch);
        assertEquals(Factions.Outcome.NOT_ALLOWED, Factions.invite(st, f, "p2", "p3", 9), "a Member cannot invite");
    }

    @Test
    void aSoloSovereignBringsTheirSettlementsAndTheirOldFactionEnds()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch);
        final Settlement b = PlayerNations.register(st, DIM, 2, "Fenwick", 3000, 64, 0, "p2", true, ch);
        final Nation f = st.nation(a.nation);
        final Nation old = st.nation(b.nation);
        Factions.invite(st, f, "p1", "p2", 5);
        ch.clear();
        assertEquals(Factions.Outcome.OK, Factions.accept(st, f, "p2", 5, 7, ch));
        assertEquals(f.id, b.nation);
        assertTrue(old.ended());
        assertEquals(5, old.endedDay);
        assertEquals(FactionRank.LORD, f.members.get("p2"));
        assertTrue(ch.stream().anyMatch(c -> c.type() == Factions.Type.ENDED && c.faction().equals(old.id)));
        assertTrue(ch.stream().anyMatch(c -> c.type() == Factions.Type.MEMBER_JOINED && "p2".equals(c.who())));
    }

    @Test
    void aMemberOfALargerFactionMustLeaveFirst()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Nation f = st.nation(PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch).nation);
        final Nation g = st.nation(PlayerNations.register(st, DIM, 2, "Fenwick", 3000, 64, 0, "p3", true, ch).nation);
        Factions.invite(st, g, "p3", "p2", 0);
        Factions.accept(st, g, "p2", 0, 7, ch);
        Factions.invite(st, f, "p1", "p2", 1);
        assertEquals(Factions.Outcome.IN_OTHER_FACTION, Factions.accept(st, f, "p2", 1, 7, ch));
    }

    @Test
    void leavingTakesYourSettlementsAfterTheCooldownAndCostsStability()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch);
        final Nation f = st.nation(a.nation);
        f.gov = new GovState();
        f.gov.stability = 50;
        Factions.invite(st, f, "p1", "p2", 0);
        Factions.accept(st, f, "p2", 0, 7, ch);
        final Settlement c = PlayerNations.register(st, DIM, 3, "Ashford", 2000, 64, 0, "p2", true, ch);
        assertEquals(Factions.Outcome.SOVEREIGN_MUST_STAY, Factions.requestLeave(st, "p1", 1));
        assertEquals(Factions.Outcome.OK, Factions.requestLeave(st, "p2", 1));
        assertEquals(Factions.Outcome.ALREADY_LEAVING, Factions.requestLeave(st, "p2", 2));
        assertTrue(Factions.dailyLeaves(st, 3, 3, 5).isEmpty(), "2 days is inside the 3-day cooldown");
        final List<Factions.Change> out = Factions.dailyLeaves(st, 4, 3, 5);
        assertFalse(f.members.containsKey("p2"));
        assertEquals(45, f.gov.stability, 1e-9);
        final Nation mine = Factions.factionOf(st, "p2");
        assertNotNull(mine);
        assertNotEquals(f.id, mine.id);
        assertEquals(mine.id, c.nation);
        assertEquals(c.id, mine.capital);
        assertEquals(FactionRank.SOVEREIGN, mine.members.get("p2"));
        assertFalse(f.settlements.contains(c.id));
        assertTrue(out.stream().anyMatch(x -> x.type() == Factions.Type.MEMBER_LEFT));
        assertTrue(out.stream().anyMatch(x -> x.type() == Factions.Type.FOUNDED && x.faction().equals(mine.id)));
    }

    @Test
    void aSoleMemberCannotLeaveAndACancelledLeaveStays()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Nation f = st.nation(PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch).nation);
        assertEquals(Factions.Outcome.SOLE_MEMBER, Factions.requestLeave(st, "p1", 0));
        Factions.invite(st, f, "p1", "p2", 0);
        Factions.accept(st, f, "p2", 0, 7, ch);
        Factions.requestLeave(st, "p2", 0);
        assertEquals(Factions.Outcome.OK, Factions.cancelLeave(st, "p2"));
        assertTrue(Factions.dailyLeaves(st, 10, 3, 5).isEmpty());
        assertTrue(f.members.containsKey("p2"));
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final SettlementTier tier, final int pop, final int x)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.tier = tier;
        s.population = pop;
        s.x = x;
        s.state = SettlementState.ABSTRACT;
        st.settlements.put(id, s);
        n.settlements.add(id);
        return s;
    }

    private static Nation aiFaction(final WorldState st)
    {
        final Nation n = new Nation();
        n.id = "n1";
        n.kind = NationKind.AI;
        n.name = "Test";
        st.nations.put(n.id, n);
        return n;
    }

    @Test
    void theCapitalPassesByTierThenPopulationThenDistance()
    {
        final WorldState st = new WorldState();
        final Nation n = aiFaction(st);
        final Settlement cap = town(st, n, "cap", SettlementTier.CITY, 60, 0);
        town(st, n, "far", SettlementTier.TOWN, 30, 5000);
        town(st, n, "near", SettlementTier.TOWN, 30, 100);
        town(st, n, "big", SettlementTier.VILLAGE, 99, 10);
        n.capital = cap.id;
        assertTrue(Factions.checkCapitals(st, 1).isEmpty(), "a held capital stays");
        cap.state = SettlementState.RUIN;
        final List<Factions.Change> ch = Factions.checkCapitals(st, 2);
        assertEquals("near", n.capital, "same tier and population: the one nearer the old capital");
        assertEquals(Factions.Type.CAPITAL_CHANGED, ch.get(0).type());
        assertEquals("cap", ch.get(0).who());
        st.settlement("near").state = SettlementState.RUIN;
        Factions.checkCapitals(st, 3);
        assertEquals("far", n.capital, "a Town before a bigger Village");
    }

    @Test
    void aFactionWithNoSettlementLeftEnds()
    {
        final WorldState st = new WorldState();
        final Nation n = aiFaction(st);
        final Settlement cap = town(st, n, "cap", SettlementTier.HAMLET, 5, 0);
        n.capital = cap.id;
        cap.state = SettlementState.RUIN;
        final List<Factions.Change> ch = Factions.checkCapitals(st, 9);
        assertTrue(n.ended());
        assertEquals("cap", n.capital, "the last capital stays on record");
        assertEquals(Factions.Type.ENDED, ch.get(0).type());
        assertTrue(Factions.checkCapitals(st, 10).isEmpty(), "an ended faction is left alone");

        final WorldState st2 = new WorldState();
        final Settlement p = PlayerNations.register(st2, DIM, 1, "Oakvale", 0, 64, 0, "p1", true);
        PlayerNations.colonyDeleted(st2, DIM, 1);
        Factions.checkCapitals(st2, 1);
        assertTrue(st2.nation(p.nation).ended(), "spec 08 section 1.3: no settlements left, the faction is destroyed");
        assertNull(Factions.factionOf(st2, "p1"));
    }

    @Test
    void aDeletedCapitalColonyPassesTheCapitalByTheSpecOrder()
    {
        final WorldState st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Settlement cap = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch);
        final Settlement far = PlayerNations.register(st, DIM, 2, "Farmoor", 5000, 64, 0, "p1", true, ch);
        final Settlement near = PlayerNations.register(st, DIM, 3, "Nearby", 800, 64, 0, "p1", true, ch);
        final Nation f = st.nation(cap.nation);
        ch.clear();
        ch.addAll(PlayerNations.colonyDeleted(st, DIM, 1, true));
        assertNull(st.settlement(cap.id));
        assertEquals(near.id, f.capital, "same tier and population: the one nearest the old capital (800 vs 5000 blocks)");
        assertTrue(ch.stream().anyMatch(c -> c.type() == Factions.Type.CAPITAL_CHANGED && near.id.equals(c.other()) && cap.id.equals(c.who())));
        assertTrue(ch.stream().anyMatch(c -> c.type() == Factions.Type.SETTLEMENT_LEFT && cap.id.equals(c.other())));
        assertEquals(FactionEvent.CAPITAL, f.history.get(f.history.size() - 1).type);
        assertTrue(Factions.checkCapitals(st, 0).isEmpty(), "the capital is already settled");

        PlayerNations.colonyDeleted(st, DIM, 2, true);
        assertNull(st.settlement(far.id));
        assertEquals(near.id, f.capital, "losing a non-capital settlement keeps the capital");
        final List<Factions.Change> last = PlayerNations.colonyDeleted(st, DIM, 3, true);
        assertTrue(f.ended());
        assertEquals(Factions.Type.ENDED, last.get(last.size() - 1).type());
        assertNull(Factions.factionOf(st, "p1"));
    }

    @Test
    void withoutFactionRulesADeletedColonyKeepsTheOldBehaviour()
    {
        final WorldState st = new WorldState();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true);
        final Settlement b = PlayerNations.register(st, DIM, 2, "Pinecrest", 900, 70, 0, "p1", true);
        final Nation f = st.nation(a.nation);
        assertTrue(PlayerNations.colonyDeleted(st, DIM, 1, false).isEmpty());
        assertEquals(b.id, f.capital);
        PlayerNations.colonyDeleted(st, DIM, 2, false);
        assertNull(f.capital);
        assertFalse(f.ended(), "the old rule kept a nation without settlements");
    }

    @Test
    void olderSavesAreGroupedPerSovereign()
    {
        final WorldState st = new WorldState();
        final Settlement a = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", false);
        final Settlement b = PlayerNations.register(st, DIM, 2, "Pinecrest", 900, 70, 0, "p1", false);
        st.nation(b.nation).foundedDay = 3;
        final String second = b.nation;
        final List<Factions.Change> ch = Factions.groupPlayerFactions(st, 4);
        assertEquals(a.nation, b.nation);
        assertTrue(st.nation(second).ended());
        assertEquals(2, st.nation(a.nation).settlements.size());
        assertFalse(ch.isEmpty());
        assertTrue(Factions.groupPlayerFactions(st, 5).isEmpty(), "idempotent");
    }

    @Test
    void defaultsAreFilledForOldNations()
    {
        final WorldState st = new WorldState();
        final Nation n = new Nation();
        n.id = "n7";
        n.kind = NationKind.PLAYER;
        n.name = "Oakvale";
        n.ownerUuid = "p1";
        n.members = null;
        n.history = null;
        st.nations.put(n.id, n);
        final Settlement s = town(st, n, "s1", SettlementTier.HAMLET, 4, 0);
        s.playerOwned = true;
        s.grantedRanks = null;
        Factions.ensureDefaults(st);
        assertEquals(FactionRank.SOVEREIGN, n.members.get("p1"));
        assertEquals("p1", s.ownerUuid);
        assertNotNull(s.grantedRanks);
        assertEquals(1, n.history.size());
        assertEquals(Factions.colorFor("n7"), n.color);
    }

    @Test
    void colourFormulaMatchesHsb()
    {
        assertEquals(0xFF0000, Factions.hsbToRgb(0f, 1f, 1f));
        assertEquals(0x00FF00, Factions.hsbToRgb(1f / 3f, 1f, 1f));
        assertEquals(0x0000FF, Factions.hsbToRgb(2f / 3f, 1f, 1f));
        assertEquals(0x808080, Factions.hsbToRgb(0.5f, 0f, 0.5f));
        assertEquals(Factions.colorFor("n12"), Factions.colorFor("n12"));
        assertNotEquals(Factions.colorFor("n12"), Factions.colorFor("n13"));
    }

    /** Spec 03 open decision: a new faction's colour keeps 30 degrees of hue from factions within 2000 blocks. */
    @Test
    void colourAvoidsNearbyFactions()
    {
        final WorldState st = new WorldState();
        final Nation near = new Nation();
        near.id = "near";
        st.nations.put(near.id, near);
        near.capital = town(st, near, "a", SettlementTier.TOWN, 10, 0).id;
        final Nation b = new Nation();
        b.id = "b";
        st.nations.put(b.id, b);
        b.capital = town(st, b, "bt", SettlementTier.HAMLET, 4, 300).id;
        // The neighbour already wears exactly b's natural colour.
        near.color = Factions.colorFor("b");
        final int picked = Factions.colorAvoiding(st, b);
        assertNotEquals(Factions.colorFor("b"), picked);
        final double d = Math.abs(Factions.hueOf(picked) - Factions.hueOf(near.color));
        assertTrue(Math.min(d, 1 - d) >= Factions.MIN_HUE_GAP - 1e-9, "hue gap " + d);
        // Far away (5000 blocks), the natural colour stays.
        st.settlement("a").x = 5000;
        assertEquals(Factions.colorFor("b"), Factions.colorAvoiding(st, b));
        // ensureDefaults uses it for a faction without a colour.
        st.settlement("a").x = 0;
        b.color = -1;
        Factions.ensureDefaults(st);
        assertNotEquals(Factions.colorFor("b"), b.color);
    }
}
