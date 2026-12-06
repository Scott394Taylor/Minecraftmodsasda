package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SplittableRandom;

import static com.aexm.colonynations.war.PlayerWarsTest.player;
import static com.aexm.colonynations.war.WarsTest.DAY;
import static com.aexm.colonynations.war.WarsTest.faction;
import static com.aexm.colonynations.war.WarsTest.world;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government Phase 5 part 2 (design section 20): sieges of contested joint projects and capturing AI towns. */
class SiegesTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings S = Wars.Settings.defaults().withPlayers(true, false, false);
    private static final Diplomacy.Hostility ALLOW = (k, x, y) -> true;

    private static War war(final WorldState state, final Nation a, final Nation d)
    {
        final Wars.Declaration dec = Wars.declare(state, C, a, d, null, "tribute", DAY, S, ALLOW);
        assertNull(dec.refused());
        return dec.war();
    }

    /** A finished Temple or Monument (morale 8 for the AI town, prestige 5 for the player) half-way between them. */
    private static JointProject monument(final WorldState state, final Nation player, final Nation ai, final String id)
    {
        final JointProject p = new JointProject();
        p.id = id;
        p.type = "monument";
        p.a = player.id;
        p.b = ai.id;
        p.stage = JointProject.Stage.COMPLETE;
        p.town = ai.capital;
        p.siteDimension = "minecraft:overworld";
        p.siteX = 1200;
        p.completeDay = DAY - 20;
        state.projects.add(p);
        return p;
    }

    /** A seed whose first roll is below {@code p} ({@code below}) or at or above it. */
    private static int seed(final double p, final boolean below)
    {
        for (int i = 0; i < 1000; i++)
        {
            if (new SplittableRandom(i).nextDouble() < p == below)
            {
                return i;
            }
        }
        throw new AssertionError("no seed");
    }

    @Test
    void aContestedProjectServesOnlyTheSideThatHoldsIt()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = player(state, "p", 2000, 7);
        final JointProject m = monument(state, p, a, "jp1");
        final JointProject funding = monument(state, p, a, "jp2");
        funding.stage = JointProject.Stage.FUNDING;
        assertEquals(5, Projects.prestige(state, C, p.id), 1e-9);
        assertEquals(8, Projects.townBonus(state, C, a.capital, "morale"), 1e-9);
        assertFalse(Sieges.contested(state, m), "no war, no contest");
        final War w = war(state, a, p);
        assertTrue(Sieges.contested(state, m));
        assertFalse(Sieges.contested(state, funding), "a project not built yet is no objective");
        assertEquals(List.of(m), Sieges.objectives(state, w));
        // At first nobody holds it: neither side has its benefits.
        assertNull(m.heldBy);
        assertEquals(0, Projects.prestige(state, C, p.id), 1e-9);
        assertEquals(0, Projects.townBonus(state, C, a.capital, "morale"), 1e-9);
        m.heldBy = p.id;
        assertEquals(5, Projects.prestige(state, C, p.id), 1e-9);
        assertEquals(0, Projects.townBonus(state, C, a.capital, "morale"), 1e-9);
        assertFalse(Projects.serves(state, m, null), "what lies between the two sides pauses whoever holds it");
        m.heldBy = a.id;
        assertEquals(0, Projects.prestige(state, C, p.id), 1e-9);
        assertEquals(8, Projects.townBonus(state, C, a.capital, "morale"), 1e-9);
        // Peace: back to joint use.
        Wars.makePeace(state, C, w, Wars.WHITE_PEACE, null, DAY + 3, S);
        assertNull(m.heldBy);
        assertEquals(5, Projects.prestige(state, C, p.id), 1e-9);
        assertEquals(8, Projects.townBonus(state, C, a.capital, "morale"), 1e-9);
    }

    @Test
    void theSideAheadBesiegesAnObjectiveBetweenRaids()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = player(state, "p", 2000, 7);
        final JointProject m = monument(state, p, a, "jp1");
        final War w = war(state, a, p);
        assertEquals(Wars.Kind.RAID, Wars.engage(state, C, w, a, p, DAY + 5, new SplittableRandom(3), Wars.ABSTRACT_RAIDS).kind());
        final double before = w.score;
        // The AI's side 15 against the player's 3 (PlayerWarsTest): it is ahead and besieges. Nobody holds the monument,
        // so only half the player's side defends it: P = 15 / (15 + 0.5 x 3) = 0.909.
        final double sa = Wars.side(state, C, a, w.attackerAllies);
        final double sp = Wars.side(state, C, p, w.defenderAllies);
        final double ps = Wars.chance(sa, Wars.REINFORCE_SHARE * sp);
        assertEquals(15 / 16.5, ps, 1e-9);
        final int win = seed(ps, true);
        final Wars.News n = Wars.engage(state, C, w, a, p, DAY + 10, new SplittableRandom(win), Wars.ABSTRACT_RAIDS);
        assertEquals(Wars.Kind.OBJECTIVE_TAKEN, n.kind());
        assertEquals("jp1", n.detail());
        assertEquals(a.id, n.a());
        assertEquals(a.id, m.heldBy);
        assertEquals(1, w.sieges);
        assertEquals(before + Wars.SIEGE_WON, w.score, 1e-9);
        // Raid, then: the AI holds every objective, so a field battle.
        assertEquals(Wars.Kind.RAID, Wars.engage(state, C, w, a, p, DAY + 15, new SplittableRandom(6), Wars.ABSTRACT_RAIDS).kind());
        final Wars.Kind next = Wars.engage(state, C, w, a, p, DAY + 20, new SplittableRandom(7), Wars.ABSTRACT_RAIDS).kind();
        assertTrue(next == Wars.Kind.BATTLE || next == Wars.Kind.LIBERATED, next.name());
        assertEquals(1, w.sieges);
    }

    @Test
    void aFailedSiegeCostsTheBesiegerAndAHolderDefendsWithItsNearestTown()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = player(state, "p", 2000, 7);
        final JointProject m = monument(state, p, a, "jp1");
        final War w = war(state, a, p);
        m.heldBy = p.id;
        // The player's colony: power 4 x factor 0.75 = 3. held = 1.25 x 3 + 0.5 x max(0, 3 - 3) = 3.75.
        assertEquals(3.0, Sieges.local(state, C, m), 1e-9);
        final double ps = Wars.chance(Wars.side(state, C, a, w.attackerAllies), Wars.SIEGE_DEFENCE * 3.0);
        assertEquals(0.8, ps, 1e-9);
        w.raids = 1;
        final int lose = seed(ps, false);
        final Wars.News n = Wars.engage(state, C, w, a, p, DAY + 5, new SplittableRandom(lose), Wars.ABSTRACT_RAIDS);
        assertEquals(Wars.Kind.OBJECTIVE_HELD, n.kind());
        assertEquals(p.id, m.heldBy);
        assertEquals(Wars.SIEGE_LOST, w.score, 1e-9);
        assertTrue(w.casualtiesAttacker >= 1, "the beaten besiegers' largest town loses people");
        assertEquals(3, state.settlement(p.capital).population, "a player's colony never loses people");
    }

    @Test
    void aPlayerAheadBesiegesToo()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 1, 0);
        final Nation p = player(state, "p", 2000, 7);
        final Settlement big = state.settlement(p.capital);
        big.population = 40;
        big.defense = 20;
        final JointProject m = monument(state, p, a, "jp1");
        m.heldBy = a.id;
        final War w = war(state, a, p);
        w.raids = 1;
        final double sa = Wars.side(state, C, a, w.attackerAllies);
        final double sp = Wars.side(state, C, p, w.defenderAllies);
        assertTrue(sp > sa, "the player's side is ahead");
        final Wars.News n = Wars.engage(state, C, w, a, p, DAY + 5, new SplittableRandom(1), Wars.ABSTRACT_RAIDS);
        assertEquals(p.id, n.a(), "the player's side besieges");
        assertTrue(n.kind() == Wars.Kind.OBJECTIVE_TAKEN || n.kind() == Wars.Kind.OBJECTIVE_HELD);
        assertEquals(n.kind() == Wars.Kind.OBJECTIVE_TAKEN ? -Wars.SIEGE_WON : -Wars.SIEGE_LOST, w.score, 1e-9,
            "the war score is kept from the attacker's side");
    }

    @Test
    void holdingObjectivesScoresEveryDay()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = player(state, "p", 2000, 7);
        final JointProject m = monument(state, p, a, "jp1");
        final War w = war(state, a, p);
        m.heldBy = a.id;
        Wars.day(state, C, DAY + 1, S, new SplittableRandom(1), ALLOW);
        assertEquals(Wars.OCCUPATION_PER_DAY, w.score, 1e-9);
        m.heldBy = p.id;
        Wars.day(state, C, DAY + 3, S, new SplittableRandom(1), ALLOW);
        assertEquals(0, w.score, 1e-9);
    }

    @Test
    void theCaptureClock()
    {
        Sieges.Clock c = Sieges.step(0, 1, 0, 1, 300);
        assertEquals(Sieges.Status.RUNNING, c.status());
        assertEquals(1, c.seconds(), 1e-9);
        c = Sieges.step(120, 2, 1, 1, 300);
        assertEquals(Sieges.Status.CONTESTED, c.status(), "a guard in the area stops the clock");
        assertEquals(120, c.seconds(), 1e-9);
        c = Sieges.step(299.5, 1, 0, 1, 300);
        assertEquals(Sieges.Status.CAPTURED, c.status());
        assertEquals(300, c.seconds(), 1e-9);
        c = Sieges.step(250, 0, 0, 1, 300);
        assertEquals(Sieges.Status.FAILED, c.status(), "nobody holds the area: the attempt is over");
        assertEquals(0, c.seconds(), 1e-9);
        assertEquals(Sieges.Status.FAILED, Sieges.step(250, 0, 3, 1, 300).status());
    }

    @Test
    void capturingATownOccupiesItForThePlayersSide()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 3, 0);
        final Nation p = player(state, "p", 2000, 7);
        final Settlement town = state.settlement(a.settlements.get(1));
        final Settlement capital = state.settlement(a.capital);
        assertEquals(Sieges.PLAYERS_OFF, Sieges.capturable(state, p, town, Wars.Settings.defaults()));
        assertEquals(Sieges.NOT_AT_WAR, Sieges.capturable(state, p, town, S));
        final War w = war(state, a, p);
        assertEquals(Sieges.NOT_REAL, Sieges.capturable(state, p, town, S), "nobody can stand in a town that is not built");
        assertEquals(Sieges.INVALID, Sieges.capturable(state, a, state.settlement(p.capital), S));
        town.state = SettlementState.REAL;
        capital.state = SettlementState.REAL;
        assertNull(Sieges.capturable(state, p, town, S));
        final double strength = Wars.strength(state, C, a);
        final Wars.News n = Sieges.captured(state, w, p, a, town, DAY + 2);
        assertEquals(Wars.Kind.CAPTURED, n.kind());
        assertEquals(p.id, n.a());
        assertEquals(List.of(town.id), w.occupiedByDefender, "the player defends, so the town goes on the defender's list");
        assertTrue(w.occupied.isEmpty());
        assertEquals(-Wars.SIEGE_WON, w.score, 1e-9);
        assertEquals(1, w.sieges);
        assertTrue(Wars.occupied(state, town.id));
        assertEquals(Sieges.OCCUPIED, Sieges.capturable(state, p, town, S));
        assertEquals(strength * 2 / 3, Wars.strength(state, C, a), 1e-9, "an occupied town adds nothing to its faction's strength");
        Sieges.captured(state, w, p, a, capital, DAY + 2);
        assertEquals(-Wars.SIEGE_WON - Wars.CAPITAL_WON, w.score, 1e-9, "the capital is worth 25");
        // Every day held: 0.5 for the player's side each.
        Wars.day(state, C, DAY + 3, S, new SplittableRandom(1), ALLOW);
        assertEquals(-Wars.SIEGE_WON - Wars.CAPITAL_WON - 2 * Wars.OCCUPATION_PER_DAY, w.score, 1e-9);
        // A field battle the AI (attacker) wins frees one.
        w.raids = 1;
        w.sieges = 0;
        final double pa = Wars.chance(Wars.side(state, C, a, w.attackerAllies), Wars.side(state, C, p, w.defenderAllies));
        final double score = w.score;
        final Wars.News lib = Wars.engage(state, C, w, a, p, DAY + 5, new SplittableRandom(seed(pa, true)), Wars.ABSTRACT_RAIDS);
        assertEquals(Wars.Kind.LIBERATED, lib.kind());
        assertEquals(capital.id, lib.detail());
        assertEquals(p.id, lib.a());
        assertEquals(a.id, lib.b());
        assertEquals(List.of(town.id), w.occupiedByDefender);
        assertEquals(score + Wars.BATTLE_BASE + Wars.BATTLE_MARGIN * pa + Wars.LIBERATED, w.score, 1e-9);
        // Peace gives the rest back.
        Wars.makePeace(state, C, w, Wars.WHITE_PEACE, null, DAY + 6, S);
        assertTrue(w.occupiedByDefender.isEmpty());
        assertFalse(Wars.occupied(state, town.id));
    }

    @Test
    void aPlayerWhoAttackedHoldsOnTheAttackersList()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = player(state, "p", 2000, 7);
        final War w = war(state, p, a);
        final Settlement town = state.settlement(a.settlements.get(1));
        town.state = SettlementState.REAL;
        assertNull(Sieges.capturable(state, p, town, S));
        Sieges.captured(state, w, p, a, town, DAY + 1);
        assertEquals(List.of(town.id), w.occupied);
        assertEquals(Wars.SIEGE_WON, w.score, 1e-9);
    }

    @Test
    void savedAndLoaded()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = player(state, "p", 2000, 7);
        final JointProject m = monument(state, p, a, "jp1");
        final War w = war(state, a, p);
        m.heldBy = a.id;
        w.occupiedByDefender.add(a.settlements.get(1));
        state.settlement(a.capital).hostileTo.add("someone");
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), x -> { });
        assertEquals(a.id, back.projects.get(0).heldBy);
        assertEquals(List.of(a.settlements.get(1)), back.wars.get(0).occupiedByDefender);
        assertTrue(back.settlement(a.capital).hostileTo.contains("someone"));
        final WorldState old = WorldStateJson.read(WorldStateJson.write(state).replace("\"occupiedByDefender\"", "\"unknownList\"")
            .replace("\"hostileTo\"", "\"unknownSet\""), x -> { });
        assertNotNull(old.wars.get(0).occupiedByDefender, "saves from before part 2 load with empty lists");
        assertNotNull(old.settlement(a.capital).hostileTo);
    }
}
