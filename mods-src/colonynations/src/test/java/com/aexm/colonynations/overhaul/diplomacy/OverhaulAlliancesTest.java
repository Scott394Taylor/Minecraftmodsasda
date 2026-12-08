package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 3b (docs/overhaul/design.md 8.12): Military Access and alliance types. Levels by days; an AI's
 * type comes from its goal; a player's choice restarts the level; each type's effect; access from Military Access,
 * Military Alliance and a lord's vassal treaty; reach from a partner's town but never the target's own; a save round
 * trip; everything neutral while off.
 */
class OverhaulAlliancesTest
{
    private static final Content C = TestContent.get();
    private static final double EPS = 1e-9;

    private WorldState state;
    private Nation player;
    private Nation ai;
    private Nation third;

    @BeforeEach
    void setUp()
    {
        Alliances.settings = Alliances.Settings.defaults();
        state = new WorldState();
        player = nation("n1", NationKind.PLAYER, null);
        player.ownerUuid = "u1";
        ai = nation("n2", NationKind.AI, "maritime_commerce");
        third = nation("n3", NationKind.AI, "faith_propagation");
        state.nextId = 10;
    }

    @AfterEach
    void tearDown()
    {
        Alliances.settings = Alliances.Settings.off();
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
    }

    private Nation nation(final String id, final NationKind kind, final String goal)
    {
        final Nation n = new Nation();
        n.id = id;
        n.kind = kind;
        n.name = id;
        n.goal = goal;
        state.nations.put(id, n);
        return n;
    }

    private Treaty treaty(final String type, final String a, final String b, final long signed)
    {
        final Treaty t = new Treaty();
        t.id = "t" + state.treaties.size();
        t.type = type;
        t.a = a;
        t.b = b;
        t.signedDay = signed;
        state.treaties.add(t);
        return t;
    }

    private Settlement town(final String id, final String nation, final int x, final int z)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = nation;
        s.state = SettlementState.REAL;
        s.x = x;
        s.z = z;
        state.settlements.put(id, s);
        return s;
    }

    @Test
    void levelsFollowDays()
    {
        assertEquals(1, Alliances.level(0));
        assertEquals(1, Alliances.level(29));
        assertEquals(2, Alliances.level(30));
        assertEquals(2, Alliances.level(89));
        assertEquals(3, Alliances.level(90));
        assertEquals(30, Alliances.daysToNext(0));
        assertEquals(1, Alliances.daysToNext(29));
        assertEquals(60, Alliances.daysToNext(30));
        assertEquals(-1, Alliances.daysToNext(90));
    }

    @Test
    void aiTypeFromGoal()
    {
        assertEquals(Alliances.Type.ECONOMIC, Alliances.aiType(ai));
        assertEquals(Alliances.Type.RELIGIOUS, Alliances.aiType(third));
        ai.goal = "civic_prestige";
        assertEquals(Alliances.Type.RESEARCH, Alliances.aiType(ai));
        ai.goal = "military_dominance";
        assertEquals(Alliances.Type.MILITARY, Alliances.aiType(ai));
        assertEquals(Alliances.Type.MILITARY, Alliances.aiType(null));
    }

    @Test
    void dayMakesTheAiTypeAndTradeFollowsLevel()
    {
        final Treaty t = treaty("alliance", "n1", "n2", 10);
        Alliances.day(state, 12);
        final Alliances.Bond bond = state.overhaul.diplomacy.bonds.get(Relation.key("n1", "n2"));
        assertNotNull(bond);
        assertEquals(Alliances.Type.ECONOMIC, bond.type());
        assertEquals(10, bond.since);
        assertEquals(0.95, Alliances.tradeFactor(state, "n1", "n2", 12), EPS);
        assertEquals(0.90, Alliances.tradeFactor(state, "n2", "n1", 50), EPS);
        assertEquals(0.85, Alliances.tradeFactor(state, "n1", "n2", 100), EPS);
        assertEquals(1.0, Alliances.tradeFactor(state, "n1", "n3", 100), EPS);
        assertEquals(1.0, Alliances.knowledgeFactor(state, "n1", 100), EPS);

        // the alliance ends: its bond goes and the price is back
        t.expiresDay = 60;
        assertEquals(1.0, Alliances.tradeFactor(state, "n1", "n2", 61), EPS);
        Alliances.day(state, 61);
        assertTrue(state.overhaul.diplomacy.bonds.isEmpty());
    }

    @Test
    void choosingRestartsTheLevel()
    {
        treaty("alliance", "n1", "n2", 0);
        Alliances.day(state, 0);
        assertEquals("colonynations.overhaul.alliance.same", Alliances.choose(state, "n1", "n2", Alliances.Type.ECONOMIC, 40));
        assertNull(Alliances.choose(state, "n1", "n2", Alliances.Type.RESEARCH, 40));
        assertEquals(1, Alliances.level(state, "n1", "n2", Alliances.Type.RESEARCH, 40));
        assertEquals(0, Alliances.level(state, "n1", "n2", Alliances.Type.ECONOMIC, 40));
        assertEquals(1.1, Alliances.knowledgeFactor(state, "n1", 40), EPS);
        assertEquals(1.1, Alliances.knowledgeFactor(state, "n2", 40), EPS);
        assertEquals(1.2, Alliances.knowledgeFactor(state, "n1", 70), EPS);
        // the day keeps a chosen type
        Alliances.day(state, 71);
        assertEquals(Alliances.Type.RESEARCH, state.overhaul.diplomacy.bonds.get(Relation.key("n1", "n2")).type());
        // no alliance with n3
        assertEquals("colonynations.overhaul.alliance.none", Alliances.choose(state, "n1", "n3", Alliances.Type.MILITARY, 40));
    }

    @Test
    void religiousAndMilitaryEffects()
    {
        treaty("alliance", "n1", "n3", 0);
        Alliances.day(state, 0);
        assertEquals(2.0, Alliances.devotion(state, "n1", 0), EPS);
        assertEquals(6.0, Alliances.devotion(state, "n3", 95), EPS);
        assertEquals(0.0, Alliances.devotion(state, "n2", 95), EPS);
        assertNull(Alliances.choose(state, "n3", "n1", Alliances.Type.MILITARY, 0));
        assertEquals(1.15, Alliances.warFactor(state, "n1", "n3", 90), EPS);
        assertEquals(1.0, Alliances.warFactor(state, "n1", "n2", 90), EPS);
    }

    @Test
    void accessFromTreatiesAndVassalLord()
    {
        assertFalse(Alliances.grantsAccess(state, "n1", "n2", 0));
        treaty("military_access", "n1", "n2", 0);
        assertTrue(Alliances.grantsAccess(state, "n1", "n2", 0));
        assertTrue(Alliances.grantsAccess(state, "n2", "n1", 0));
        final Treaty v = treaty("vassal_treaty", "n2", "n3", 0);
        v.lord = "n2";
        assertTrue(Alliances.grantsAccess(state, "n2", "n3", 0));
        assertFalse(Alliances.grantsAccess(state, "n3", "n2", 0));
        treaty("alliance", "n1", "n3", 0);
        assertTrue(Alliances.grantsAccess(state, "n3", "n1", 0));
        assertFalse(Alliances.grantsAccess(state, "n1", "n1", 0));
        Alliances.settings = new Alliances.Settings(false, true);
        assertFalse(Alliances.grantsAccess(state, "n1", "n2", 0));
    }

    @Test
    void reachMeasuresFromAPartnerTownNotTheTarget()
    {
        treaty("military_access", "n1", "n2", 0);
        final Settlement target = town("t_target", "n3", 1000, 0);
        town("t_partner", "n2", 700, 0);
        town("t_ruin", "n2", 990, 0).state = SettlementState.RUIN;
        assertEquals(300.0, Alliances.accessReach(state, player, target), EPS);
        // a target the partner owns does not count its own towns
        final Settlement own = town("t_own", "n2", 1010, 0);
        assertEquals(Double.POSITIVE_INFINITY, Alliances.accessReach(state, player, own));
        // another dimension does not count
        target.dimension = "minecraft:the_nether";
        assertEquals(Double.POSITIVE_INFINITY, Alliances.accessReach(state, player, target));
    }

    @Test
    void saveRoundTripKeepsTheBond()
    {
        treaty("alliance", "n1", "n2", 5);
        Alliances.day(state, 5);
        Alliances.choose(state, "n1", "n2", Alliances.Type.MILITARY, 8);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        final Alliances.Bond bond = back.overhaul.diplomacy.bonds.get(Relation.key("n1", "n2"));
        assertNotNull(bond);
        assertEquals(Alliances.Type.MILITARY, bond.type());
        assertEquals(8, bond.since);
        assertEquals(2, Alliances.level(back, "n1", "n2", Alliances.Type.MILITARY, 38));
    }

    @Test
    void offIsNeutral()
    {
        treaty("alliance", "n1", "n2", 0);
        treaty("military_access", "n1", "n3", 0);
        Alliances.day(state, 0);
        Alliances.settings = Alliances.Settings.off();
        Alliances.day(state, 100);
        assertEquals(1.0, Alliances.tradeFactor(state, "n1", "n2", 100), EPS);
        assertEquals(1.0, Alliances.knowledgeFactor(state, "n1", 100), EPS);
        assertEquals(0.0, Alliances.devotion(state, "n1", 100), EPS);
        assertEquals(1.0, Alliances.warFactor(state, "n1", "n2", 100), EPS);
        assertFalse(Alliances.grantsAccess(state, "n1", "n3", 100));
        assertEquals("colonynations.overhaul.alliance.off", Alliances.choose(state, "n1", "n2", Alliances.Type.RESEARCH, 100));
        assertFalse(DiplomacyRules.offers("military_access"));
        Alliances.settings = Alliances.Settings.defaults();
        assertTrue(DiplomacyRules.offers("military_access"));
        assertNotNull(C.treaties.get("military_access"));
        assertEquals("military_access", C.treaties.get("military_access").system);
    }
}
