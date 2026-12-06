package com.aexm.colonynations.event;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.EventDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 6 worked examples for diplomatic events (docs/15-phase-6.md, section "Events"). */
class EventsTest
{
    private static final int CAP = 200;
    private static final Events.Rules RULES = new Events.Rules(1.0, m -> false, CAP);

    private Content content;
    private WorldState state;
    private Nation player;
    private Settlement home;
    private Nation ai;
    private Settlement town;
    private FakeWorld world;

    /** A warehouse with counts per resource, a colony with free beds, and research points. */
    static final class FakeWorld implements Events.World
    {
        final Map<String, Integer> warehouse = new HashMap<>();
        int beds = 2;
        int joined;
        int research;
        double morale;
        int moraleDays;
        int sent;

        @Override
        public int available(final GameEvent e, final String resource)
        {
            return warehouse.getOrDefault(resource, 0);
        }

        @Override
        public boolean take(final GameEvent e, final Map<String, Integer> items)
        {
            for (final var i : items.entrySet())
            {
                if (available(e, i.getKey()) < i.getValue())
                {
                    return false;
                }
            }
            items.forEach((k, v) -> warehouse.merge(k, -v, Integer::sum));
            return true;
        }

        @Override
        public int travelDays(final GameEvent e)
        {
            return 2;
        }

        @Override
        public int send(final GameEvent e, final String resource, final int items)
        {
            sent += items;
            return 2;
        }

        @Override
        public void morale(final GameEvent e, final double amount, final int days)
        {
            morale += amount;
            moraleDays = days;
        }

        @Override
        public int freeBeds(final GameEvent e)
        {
            return beds;
        }

        @Override
        public int join(final GameEvent e, final int people)
        {
            joined += people;
            return people;
        }

        @Override
        public void research(final GameEvent e, final int points)
        {
            research += points;
        }
    }

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        state = new WorldState();
        state.nextId = 100;
        player = nation("n1", null, null);
        player.kind = NationKind.PLAYER;
        player.ownerUuid = "u1";
        home = town("s1", player, 0, 0);
        home.playerOwned = true;
        home.colonyId = 7;
        ai = nation("n2", "valeborn", "monarchy");
        town = town("s2", ai, 1500, 0);
        town.population = 10;
        Diplomacy.meet(state, content, player, ai, 0);
        Diplomacy.learn(ai, "u1", Diplomacy.MET);
        world = new FakeWorld();
    }

    private Nation nation(final String id, final String culture, final String gov)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = culture;
        n.government = gov;
        state.nations.put(id, n);
        return n;
    }

    private Settlement town(final String id, final Nation n, final int x, final int z)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.x = x;
        s.z = z;
        s.population = 6;
        state.settlements.put(id, s);
        n.settlements.add(id);
        n.capital = n.capital == null ? id : n.capital;
        return s;
    }

    private GameEvent fire(final String type, final String third, final String project, final String treaty)
    {
        final EventDef def = content.events.get(type);
        return Events.fire(state, new Events.Candidate(def, ai, town, third, project, treaty, def.weight), player, home, 0, CAP);
    }

    private double opinion(final Nation x, final long day)
    {
        return Relations.opinion(state.relation(player.id, x.id), day);
    }

    @Test
    void ratesFollowTheConfiguredFrequency()
    {
        // Three met nations; every event is answered the day it comes (default choice), so the open limit never binds.
        nation("n3", "sunreach", "polis");
        town("s3", state.nation("n3"), -1200, 300).population = 12;
        nation("n4", "valeborn", "ecclesiastical_principality");
        town("s4", state.nation("n4"), 600, -1800).population = 9;
        for (final String id : List.of("n3", "n4"))
        {
            Diplomacy.meet(state, content, player, state.nation(id), 0);
            Diplomacy.learn(state.nation(id), "u1", Diplomacy.MET);
        }
        for (final double frequency : new double[] {1.0, 2.0})
        {
            state.events.clear();
            state.relations.values().forEach(r -> r.events.clear());
            final SplittableRandom rng = new SplittableRandom(42);
            int fired = 0;
            for (long day = 1; day <= 700; day++)
            {
                final GameEvent e = Events.roll(state, content, player, home, day, frequency, 2, rng, CAP);
                if (e != null)
                {
                    fired++;
                    assertTrue(Events.answer(state, content, e, content.events.get(e.type).defaultChoice, true, world, RULES, day).ok());
                }
            }
            final double expected = 700 * Events.dailyChance(frequency);
            System.out.printf("[events] frequency %.1f: %d events in 700 days (expected %.0f)%n", frequency, fired, expected);
            assertEquals(expected, fired, 4 * Math.sqrt(expected), "within four standard deviations of the configured rate");
        }
    }

    @Test
    void dailyChanceIsFrequencyOverSevenCappedAtNinetyPercent()
    {
        assertEquals(1 / 7.0, Events.dailyChance(1), 1e-12);
        assertEquals(0.9, Events.dailyChance(10), 1e-12);
        assertEquals(0, Events.dailyChance(0), 1e-12);
    }

    @Test
    void generousAidTakesGoodsAndRaisesOpinionAndTrust()
    {
        world.warehouse.put("food", 100);
        world.warehouse.put("wood", 40);
        final double before = town.stock(Resource.FOOD);
        final GameEvent e = fire("aid_request", null, null, null);
        assertEquals(3, e.dueDay, "responseDays 3");
        final Events.Result r = Events.answer(state, content, e, "send_generous", false, world, RULES, 0);
        assertTrue(r.ok());
        assertEquals(36, world.warehouse.get("food"), "64 food taken");
        assertEquals(8, world.warehouse.get("wood"), "32 wood taken");
        assertEquals(before + 4, town.stock(Resource.FOOD), 1e-9, "64 items = 4 units reach their town");
        assertEquals(25, opinion(ai, 0) - state.relation(player.id, ai.id).base, 1e-9, "+25 opinion");
        assertEquals(12.5, opinion(ai, 20) - state.relation(player.id, ai.id).base, 1e-9, "fading to half after 20 of 40 days");
        assertEquals(58, state.relation(player.id, ai.id).trust, 1e-9, "trust 50 + 8");
        assertEquals(GameEvent.State.ANSWERED, e.state);
        assertFalse(e.outcome.isEmpty());
    }

    @Test
    void aChoiceTheWarehouseCannotPayIsRefusedAndChangesNothing()
    {
        world.warehouse.put("food", 10);
        final GameEvent e = fire("aid_request", null, null, null);
        final Events.Result r = Events.answer(state, content, e, "send_generous", false, world, RULES, 0);
        assertFalse(r.ok());
        assertEquals(new Events.Shortfall("food", 64, 10), r.shortfall().get(0));
        assertEquals(10, world.warehouse.get("food"));
        assertTrue(e.open());
        assertEquals(0, opinion(ai, 0) - state.relation(player.id, ai.id).base, 1e-9);
    }

    @Test
    void unansweredEventsTakeTheirDefaultOnTheDueDay()
    {
        final GameEvent e = fire("aid_request", null, null, null);
        assertTrue(Events.due(state, 2).isEmpty());
        assertEquals(List.of(e), Events.due(state, 3));
        assertTrue(Events.answer(state, content, e, "decline", true, world, RULES, 3).ok());
        assertEquals(GameEvent.State.DEFAULTED, e.state);
        assertEquals(-10, opinion(ai, 3) - state.relation(player.id, ai.id).base, 1e-9, "refused aid -10");
    }

    @Test
    void takingSidesMovesBothNations()
    {
        final Nation third = nation("n3", "sunreach", "polis");
        town("s3", third, -2000, 0);
        Diplomacy.learn(third, "u1", Diplomacy.HEARD);
        final GameEvent e = fire("take_sides", third.id, null, null);
        assertTrue(Events.answer(state, content, e, "side_them", false, world, RULES, 0).ok());
        assertEquals(15, opinion(ai, 0) - state.relation(player.id, ai.id).base, 1e-9);
        assertEquals(-20, opinion(third, 0) - state.relation(player.id, third.id).base, 1e-9);
    }

    @Test
    void theRivalIsTheNationTheyAreUnfriendlyWith()
    {
        final Nation third = nation("n3", "sunreach", "polis");
        town("s3", third, -2000, 0);
        final Relation r = state.relationOrCreate(ai.id, third.id);
        r.base = -30;
        assertNull(Events.rival(state, ai, "u1", 0), "the player has not heard of them");
        Diplomacy.learn(third, "u1", Diplomacy.HEARD);
        assertEquals(third, Events.rival(state, ai, "u1", 0));
        r.base = -20;
        assertNull(Events.rival(state, ai, "u1", 0), "Cold is not enough");
    }

    @Test
    void lookingTheOtherWayCostsReputationWithWitnesses()
    {
        final Nation witness = nation("n3", "valeborn", "polis");
        town("s3", witness, 3000, 0);
        Diplomacy.meet(state, content, player, witness, 0);
        state.relationOrCreate(witness.id, ai.id);
        final GameEvent e = fire("smuggling", null, null, null);
        assertTrue(Events.answer(state, content, e, "quiet", false, world, RULES, 0).ok());
        assertEquals(47, state.relation(player.id, ai.id).trust, 1e-9, "trust -3");
        assertEquals(-2, opinion(witness, 0) - state.relation(player.id, witness.id).base, 1e-9, "reputation -2 with a nation that knows both");
    }

    @Test
    void anEventEmbargoHoldsForItsDaysEvenWhenRelationsAreFine()
    {
        final GameEvent e = fire("smuggling", null, null, null);
        assertTrue(Events.answer(state, content, e, "embargo", false, world, RULES, 0).ok());
        final Relation r = state.relation(player.id, ai.id);
        assertTrue(r.embargo);
        assertEquals(10, r.embargoUntil);
        Diplomacy.daily(state, content, 5, (k, a, b) -> true, CAP);
        assertTrue(r.embargo, "day 5: still on");
        r.modifiers.clear();
        Diplomacy.daily(state, content, 10, (k, a, b) -> true, CAP);
        assertFalse(r.embargo, "day 10 at Neutral: lifted");
    }

    @Test
    void acceptingRenewalTermsRenewsTheTreaty()
    {
        world.warehouse.put("currency", 10);
        final Treaty t = Treaties.sign(state, content, content.treaties.get("open_borders"), player.id, ai.id, 0, CAP);
        assertEquals(60, t.expiresDay);
        final GameEvent e = fire("treaty_renewal", null, null, t.id);
        assertTrue(Events.answer(state, content, e, "accept_terms", false, world, RULES, 52).ok());
        assertEquals(120, t.expiresDay, "60 + 60 days");
        assertEquals(4, world.warehouse.get("currency"));
    }

    @Test
    void insistingOnOldTermsOnlyRenewsWhenTheyWouldSignAgain()
    {
        final Treaty t = Treaties.sign(state, content, content.treaties.get("open_borders"), player.id, ai.id, 0, CAP);
        state.relation(player.id, ai.id).trust = 0;
        final GameEvent e = fire("treaty_renewal", null, null, t.id);
        final List<Events.Line> preview = Events.preview(state, content, e, Events.choice(content.events.get("treaty_renewal"), "renew_as_is"),
            world, RULES, 52);
        assertTrue(preview.stream().anyMatch(l -> l.key().endsWith("treaty_renew_unlikely")), preview.toString());
        assertTrue(Events.answer(state, content, e, "renew_as_is", false, world, RULES, 52).ok());
        assertEquals(60, t.expiresDay, "not renewed");
    }

    @Test
    void projectOverrunCostsTheSharedFifthOfItsCost()
    {
        final JointProject p = new JointProject();
        p.id = "p1";
        p.type = "trade_road";
        p.a = player.id;
        p.b = ai.id;
        p.shareA = 0.5;
        p.stage = JointProject.Stage.BUILDING;
        p.buildStartDay = 0;
        state.projects.add(p);
        final GameEvent e = fire("project_overrun", null, "p1", null);
        // trade road costs stone 120 and wood 40 units: 20% x 50% = 12 stone and 4 wood units = 192 and 64 items.
        assertEquals(Map.of("stone", 192, "wood", 64), Events.gives(state, content, e, Events.choice(content.events.get("project_overrun"), "pay_share")));
        assertEquals(Map.of("stone", 384, "wood", 128), Events.gives(state, content, e, Events.choice(content.events.get("project_overrun"), "pay_all")));
        assertTrue(Events.answer(state, content, e, "pause", false, world, RULES, 1).ok());
        assertEquals(10, p.buildStartDay, "pushed back 10 days");
        final GameEvent stale = fire("project_overrun", null, "p1", null);
        state.projects.clear();
        assertTrue(Events.stale(state, content, stale, 2), "no project, nothing to answer");
    }

    @Test
    void refugeesJoinUpToTheFreeBedsAndLeaveTheirTown()
    {
        world.warehouse.put("food", 40);
        world.beds = 2;
        final GameEvent e = fire("refugees", null, null, null);
        assertTrue(Events.answer(state, content, e, "welcome", false, world, RULES, 0).ok());
        assertEquals(2, world.joined, "3 asked, 2 beds");
        assertEquals(8, town.population, "10 - 2");
        assertEquals(-3, world.morale, 1e-9);
        assertEquals(7, world.moraleDays);
    }

    @Test
    void leaderChangeDefaultReviewsTreatiesOneTierStricter()
    {
        final Treaty t = Treaties.sign(state, content, content.treaties.get("trade_agreement"), player.id, ai.id, 0, CAP);
        // The treaty itself is worth +12; with base -10 the opinion is 2 (Neutral) and a trade agreement needs Cordial.
        state.relation(player.id, ai.id).base = -10;
        final GameEvent e = Events.leaderChanged(state, content, ai, player, home, 5, CAP);
        assertNotNull(e);
        assertEquals("leader_change", e.type);
        assertTrue(Events.answer(state, content, e, "wait", true, world, RULES, 9).ok());
        assertFalse(state.treaties.contains(t), "Neutral is below the Cordial a trade agreement needs");
    }

    @Test
    void theFireCommandIgnoresTriggerConditionsButNeedsWhatTheEventIsAbout()
    {
        final EventDef smuggling = content.events.get("smuggling");
        assertNull(Events.fits(state, content, smuggling, player, ai, home, town, Diplomacy.view(state, player, ai, 0), 0), "no trade agreement");
        final Events.Candidate c = Events.forced(state, content, smuggling, player, ai, home, 0);
        assertEquals(town, c.town());
        assertNull(Events.forced(state, content, content.events.get("project_overrun"), player, ai, home, 0), "no project being built");
        assertNull(Events.forced(state, content, content.events.get("treaty_renewal"), player, ai, home, 0), "no treaty");
        assertNull(Events.forced(state, content, content.events.get("take_sides"), player, ai, home, 0), "no other nation known");
        final Nation third = nation("n3", "sunreach", "polis");
        town("s3", third, -2000, 0);
        Diplomacy.learn(third, "u1", Diplomacy.HEARD);
        assertEquals("n3", Events.forced(state, content, content.events.get("take_sides"), player, ai, home, 0).third());
        assertEquals(Events.LEADER_CHANGE, Events.forced(state, content, content.events.get("leader_change"), player, ai, home, 0).def().id);
    }

    @Test
    void eventsSurviveASaveRoundTrip()
    {
        final GameEvent e = fire("festival_invitation", null, null, null);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), s -> fail(s));
        assertEquals(1, back.events.size());
        assertEquals(e.id, back.events.get(0).id);
        assertEquals("festival_invitation", back.relation(player.id, ai.id).events.keySet().iterator().next());
    }
}
