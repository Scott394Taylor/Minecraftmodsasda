package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.aexm.colonynations.war.WarsTest.DAY;
import static com.aexm.colonynations.war.WarsTest.faction;
import static com.aexm.colonynations.war.WarsTest.world;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Capitals (spec 08) Phase 2 part 1 (docs/capitals/design.md 15.3): the shared peace term {@code cede_settlement} with the
 * war goal {@code capture_capital}, and what never changes hands.
 */
class CessionTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings S = Wars.Settings.defaults();

    private final List<Cession.Result> heard = new ArrayList<>();
    private final Cession.Listener listener = (state, r) -> heard.add(r);

    @AfterEach
    void reset()
    {
        Cession.LISTENERS.remove(listener);
        Cession.reset();
        Capitals.reset();
    }

    /** {@code a} (two hamlets) at war with {@code d} (three) for its capital, on a claim. */
    private static War captureWar(final WorldState state, final Nation a, final Nation d)
    {
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        final War w = Wars.declare(state, C, a, d, "claim", Cession.CAPTURE_CAPITAL, DAY, S, (k, x, y) -> true).war();
        assertNotNull(w, "a claim justifies the capture of a capital that could change hands");
        return w;
    }

    @Test
    void theCapitalTheWinnerCapturedIsCededAtPeace()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 3, 2000);
        Cession.LISTENERS.add(listener);
        final War w = captureWar(state, a, d);
        // The siege takes d0, the capital: it passes to the nearest free town and the record says who took it.
        w.occupied.add("d0");
        final List<Factions.Change> moved = Factions.checkCapitals(state, DAY + 1);
        assertEquals(1, moved.size());
        assertEquals("d1", d.capital, "the free town nearest the old capital");
        assertEquals(new Capitals.Loss(Capitals.CAPTURED, "a"), Capitals.lossOf(state, d, "d0"));
        Capitals.transferred(state, C, d, "d0", "d1", DAY + 1, Capitals.settings);
        // 70 reaches the goal's 60; acceptance = 70 + 0.5 x 0 + 0.5 x (50 - 60) - cost 40 = 25.
        w.score = 70;
        assertEquals(Cession.TERM, Wars.feasible(state, C, w, a, d));
        final Wars.News peace = Wars.talks(state, C, w, a, d, DAY + 7, S);
        assertNotNull(peace);
        assertEquals(Cession.TERM, peace.detail());
        final Settlement d0 = state.settlement("d0");
        assertEquals("a", d0.nation, "the captured capital, not the new one, changes hands");
        assertTrue(a.settlements.contains("d0"));
        assertFalse(d.settlements.contains("d0"));
        assertEquals("d1", d.capital);
        assertEquals("a0", a.capital, "the winner keeps its own capital");
        assertTrue(w.occupied.isEmpty());
        assertEquals(List.of(new Cession.Result("d0", "d", "a", Cession.CAPTURE_CAPITAL, DAY + 7)), heard);
        final List<Factions.Change> posted = Cession.drain();
        assertTrue(posted.stream().anyMatch(c -> c.type() == Factions.Type.SETTLEMENT_LEFT && c.faction().equals("d") && c.other().equals("d0")));
        assertTrue(posted.stream().anyMatch(c -> c.type() == Factions.Type.SETTLEMENT_JOINED && c.faction().equals("a") && c.other().equals("d0")));
        assertTrue(Cession.drain().isEmpty(), "drained once");
    }

    @Test
    void withoutACaptureTheCurrentCapitalIsCededAndTheNextTakesOver()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 3, 2000);
        final War w = captureWar(state, a, d);
        w.score = 70;
        final Wars.News peace = Wars.talks(state, C, w, a, d, DAY + 7, S);
        assertEquals(Cession.TERM, peace.detail());
        assertEquals("a", state.settlement("d0").nation);
        assertEquals("d1", d.capital, "the loser's capital passes on at once");
        assertTrue(Cession.drain().stream().anyMatch(c -> c.type() == Factions.Type.CAPITAL_CHANGED && c.faction().equals("d")));
    }

    @Test
    void theLastSettlementPlayersAndMaterializedColoniesNeverChangeHands()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation one = faction(state, "o", 1, 2000);
        Wars.addGrievance(state, C, a.id, one.id, "claim", DAY);
        assertEquals("goal", Wars.check(state, C, a, one, "claim", Cession.CAPTURE_CAPITAL, DAY, S, (k, x, y) -> true),
            "a faction's last settlement is never ceded, so its capital is no war goal");
        assertTrue(Wars.best(state, C, a, one, DAY) == null || !Cession.CAPTURE_CAPITAL.equals(Wars.best(state, C, a, one, DAY).goal()));
        // A war already under way (its other towns lost since): the term falls back to humiliation.
        final War w = new War();
        w.id = "w9";
        w.attacker = a.id;
        w.defender = one.id;
        w.goal = Cession.CAPTURE_CAPITAL;
        w.casusBelli = "claim";
        w.startDay = DAY;
        w.score = 70;
        state.wars.add(w);
        assertEquals(Wars.HUMILIATION, Wars.feasible(state, C, w, a, one));
        final Wars.News peace = Wars.talks(state, C, w, a, one, DAY + 7, S);
        assertEquals(Wars.HUMILIATION, peace.detail());
        assertEquals("o", state.settlement("o0").nation);

        final Nation d = faction(state, "d", 3, 4000);
        state.settlement("d0").state = SettlementState.REAL;
        assertNull(Cession.target(state, Cession.CAPTURE_CAPITAL, DAY, a, d), "a real colony's owner is its faction's FakePlayer (R-C42)");
        state.settlement("d0").state = SettlementState.MATERIALIZING;
        assertNull(Cession.target(state, Cession.CAPTURE_CAPITAL, DAY, a, d));
        state.settlement("d0").state = SettlementState.ABSTRACT;
        assertSame(state.settlement("d0"), Cession.target(state, Cession.CAPTURE_CAPITAL, DAY, a, d));
        d.kind = NationKind.PLAYER;
        assertNull(Cession.target(state, Cession.CAPTURE_CAPITAL, DAY, a, d), "a player faction never cedes (D-C6)");
        d.kind = NationKind.AI;
        a.kind = NationKind.PLAYER;
        assertNull(Cession.target(state, Cession.CAPTURE_CAPITAL, DAY, a, d), "nor gains a settlement");
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        assertEquals("goal", Wars.check(state, C, a, d, "claim", Cession.CAPTURE_CAPITAL, DAY, S.withPlayers(true, false, false), (k, x, y) -> true),
            "with wars against players on, a player still cannot fight for a capital");
        a.kind = NationKind.AI;
        assertNull(Wars.check(state, C, a, d, "claim", Cession.CAPTURE_CAPITAL, DAY, S, (k, x, y) -> true), "between AI factions it may");
        assertNull(Cession.target(state, "tribute", DAY, a, d), "only the capture of a capital cedes for now");
    }

    @Test
    void anOutpostIsCededOnlyWhenOutpostsAllowsItAndKeepsItsRole()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation d = faction(state, "d", 2, 2000);
        final Settlement d0 = state.settlement("d0");
        d0.kind = Outposts.KIND;
        d0.role = Outposts.ROLE;
        state.outposts.put("d0", new OutpostRecord());
        assertNull(Cession.target(state, Cession.CAPTURE_CAPITAL, DAY, a, d), "until Outposts Phase 5a, no outpost changes hands");
        Cession.outpostRule = (st, outpost, winner, loser) -> true;
        final Cession.Result r = Cession.atUltimatum(state, Cession.CAPTURE_CAPITAL, a, d, DAY);
        assertNotNull(r);
        assertEquals("a", d0.nation);
        assertEquals(Outposts.ROLE, d0.role, "only the faction changes (R-O34)");
        assertEquals(Outposts.KIND, d0.kind);
    }

    @Test
    void anUltimatumHandsOverTheCapitalOrIsAHumiliation()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 3, 0);
        final Nation d = faction(state, "d", 2, 2000);
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        final Wars.Plan p = Wars.plan(state, C, a, d, "claim", Cession.CAPTURE_CAPITAL, DAY);
        final Wars.News yes = Wars.ultimatum(state, C, a, d, p, DAY, S);
        assertEquals(Cession.TERM, yes.detail());
        assertEquals("a", state.settlement("d0").nation);
        assertEquals("d1", d.capital);
        final Nation o = faction(state, "o", 1, 4000);
        Wars.addGrievance(state, C, a.id, o.id, "claim", DAY);
        final Wars.News no = Wars.ultimatum(state, C, a, o, Wars.plan(state, C, a, o, "claim", Cession.CAPTURE_CAPITAL, DAY), DAY, S);
        assertEquals(Wars.HUMILIATION, no.detail(), "nothing can change hands");
        assertEquals("o", state.settlement("o0").nation);
    }

    @Test
    void theAiChoosesTheCaptureOnlyWhereItCanHappen()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 3, 0);
        final Nation d = faction(state, "d", 2, 2000);
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        assertEquals(Cession.CAPTURE_CAPITAL, Wars.best(state, C, a, d, DAY).goal(), "value 80 on a claim");
        state.settlement("d1").state = SettlementState.RUIN;
        final Wars.Plan p = Wars.best(state, C, a, d, DAY);
        assertTrue(p == null || !Cession.CAPTURE_CAPITAL.equals(p.goal()), "its last standing settlement: not a goal");
    }

    @Test
    void aCapitalMayAlsoBeFoughtForAsAWarOfConquest()
    {
        // D-C28 (Scott, 2026-12-07): no casus belli needed, at the usual price of a war without one.
        final WorldState state = world();
        final Nation a = faction(state, "a", 3, 0);
        final Nation d = faction(state, "d", 2, 2000);
        assertTrue(Wars.goalsFor(C, null).contains(Cession.CAPTURE_CAPITAL));
        assertNull(Wars.check(state, C, a, d, null, Cession.CAPTURE_CAPITAL, DAY, S, (k, x, y) -> true), "between AI factions, without a grievance");
        final Wars.Plan conquest = Wars.plan(state, C, a, d, null, Cession.CAPTURE_CAPITAL, DAY);
        assertEquals(Wars.NO_CB_JUSTIFICATION, conquest.justification());
        assertEquals(Wars.NO_CB_PENALTY, conquest.penalties());
        final Wars.Plan best = Wars.best(state, C, a, d, DAY);
        assertEquals(Cession.CAPTURE_CAPITAL, best.goal(), "value 80 outweighs tribute (40) and humiliation (30)");
        assertNull(best.casusBelli());
        Wars.addGrievance(state, C, a.id, d.id, "claim", DAY);
        assertTrue(Wars.plan(state, C, a, d, "claim", Cession.CAPTURE_CAPITAL, DAY).score() > conquest.score(), "a claim justifies it better");
        assertEquals("claim", Wars.best(state, C, a, d, DAY).casusBelli());

        final Nation one = faction(state, "o", 1, 4000);
        assertEquals("goal", Wars.check(state, C, a, one, null, Cession.CAPTURE_CAPITAL, DAY, S, (k, x, y) -> true), "never a last settlement");
        one.kind = NationKind.PLAYER;
        assertEquals("goal", Wars.check(state, C, a, one, null, Cession.CAPTURE_CAPITAL, DAY, S.withPlayers(true, false, false), (k, x, y) -> true),
            "never a player's faction (D-C6)");
        assertTrue(Wars.declarable(state, C, a, one, DAY, S.withPlayers(true, false, false), 6).stream()
            .noneMatch(x -> Cession.CAPTURE_CAPITAL.equals(x.goal())));
    }
}
