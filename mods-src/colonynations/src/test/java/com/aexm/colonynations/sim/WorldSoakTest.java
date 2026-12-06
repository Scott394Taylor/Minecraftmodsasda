package com.aexm.colonynations.sim;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.EventDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 6 soak and balance run (docs/15-phase-6.md, "Balance and soak"): the planned world of {@link SoakTest}
 * (30+ settlements) plus one player nation in the middle, 100 days of economy, AI-to-AI diplomacy, leader changes
 * and events (answered at random among the choices the player can pay). Prints what the political map did and the
 * cost per day; asserts the budget and the event rate.
 */
class WorldSoakTest
{
    private static final int CAP = 200;

    /** A rich player colony: every give can be paid, refugees always find beds. */
    static final class RichWorld implements Events.World
    {
        @Override
        public int available(final GameEvent e, final String resource)
        {
            return 100_000;
        }

        @Override
        public boolean take(final GameEvent e, final Map<String, Integer> items)
        {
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
            return 2;
        }

        @Override
        public void morale(final GameEvent e, final double amount, final int days)
        {
        }

        @Override
        public int freeBeds(final GameEvent e)
        {
            return 5;
        }

        @Override
        public int join(final GameEvent e, final int people)
        {
            return people;
        }

        @Override
        public void research(final GameEvent e, final int points)
        {
        }
    }

    @Test
    void hundredDaysOfPoliticsStayWithinBudgetAndRate()
    {
        final Content content = TestContent.get();
        final WorldState state = SoakTest.plan(12345L, 4);
        assertTrue(state.settlements.size() >= 30, "30+ settlements");

        final Nation player = new Nation();
        player.id = state.newId("n");
        player.kind = NationKind.PLAYER;
        player.ownerUuid = "u1";
        final Settlement home = new Settlement();
        home.id = state.newId("s");
        home.nation = player.id;
        home.playerOwned = true;
        home.colonyId = 1;
        state.settlements.put(home.id, home);
        player.settlements.add(home.id);
        player.capital = home.id;
        state.nations.put(player.id, player);
        int met = 0;
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            final Settlement cap = state.settlement(n.capital);
            if (n.isAi() && cap != null && Math.hypot(cap.x, cap.z) <= 4000)
            {
                Diplomacy.meet(state, content, player, n, 0);
                Diplomacy.learn(n, "u1", Diplomacy.MET);
                met++;
            }
        }

        final AiDiplomacy.Settings settings = new AiDiplomacy.Settings(1.0, Integer.getInteger("cn.mult", 5), true, CAP, m -> false);
        final Events.Rules rules = new Events.Rules(1.0, m -> false, CAP);
        final RichWorld world = new RichWorld();
        final SplittableRandom rng = new SplittableRandom(2026);
        final Map<AiDiplomacy.Kind, Integer> news = new EnumMap<>(AiDiplomacy.Kind.class);
        final Map<String, Integer> signedByType = new TreeMap<>();
        final Map<String, Integer> eventsByType = new TreeMap<>();
        int successions = 0;
        int events = 0;
        long worst = 0;
        long total = 0;
        long worstPolitics = 0;
        for (long day = 1; day <= 100; day++)
        {
            state.day = day;
            final long t0 = System.nanoTime();
            for (final Settlement s : state.settlements.values())
            {
                if (!s.playerOwned)
                {
                    WorldSim.catchUp(state, content, s, 30);
                }
            }
            final long t1 = System.nanoTime();
            for (final Relation r : state.relations.values())
            {
                Relations.prune(r, day);
                Relations.dailyDrift(r);
            }
            for (final var c : Treaties.expire(state, content, day, CAP))
            {
                news.merge(AiDiplomacy.news(c).kind(), 1, Integer::sum);
            }
            for (final AiDiplomacy.News n : AiDiplomacy.day(state, content, day, settings, rng, (k, a, b) -> true))
            {
                news.merge(n.kind(), 1, Integer::sum);
                if (n.kind() == AiDiplomacy.Kind.SIGNED)
                {
                    signedByType.merge(n.treaty(), 1, Integer::sum);
                }
            }
            for (final Succession.Change c : Succession.day(state, content, day, rng, settings))
            {
                successions++;
                if (Diplomacy.insight(c.nation(), "u1") >= Diplomacy.MET)
                {
                    Events.leaderChanged(state, content, c.nation(), player, home, day, CAP);
                }
            }
            for (final GameEvent e : Events.due(state, day))
            {
                Events.answer(state, content, e, content.events.get(e.type).defaultChoice, true, world, rules, day);
            }
            final GameEvent e = Events.roll(state, content, player, home, day, 1.0, 2, rng, CAP);
            if (e != null)
            {
                events++;
                eventsByType.merge(e.type, 1, Integer::sum);
                final EventDef def = content.events.get(e.type);
                final EventDef.Choice c = def.choices.get(rng.nextInt(def.choices.size()));
                assertTrue(Events.answer(state, content, e, c.id, false, world, rules, day).ok(), e.type + "/" + c.id);
            }
            final long t2 = System.nanoTime();
            if (t2 - t1 > 3_000_000L)
            {
                System.out.printf("[world] day %d politics %.3f ms%n", day, (t2 - t1) / 1e6);
            }
            worst = Math.max(worst, t2 - t0);
            worstPolitics = Math.max(worstPolitics, t2 - t1);
            total += t2 - t0;
        }

        final Map<Standing, Integer> standings = new EnumMap<>(Standing.class);
        int aiPairs = 0;
        int embargoes = 0;
        for (final Relation r : state.relations.values())
        {
            if (AiDiplomacy.bothAi(state, r))
            {
                aiPairs++;
                standings.merge(Relations.standing(r, 100), 1, Integer::sum);
                embargoes += r.embargo ? 1 : 0;
            }
        }
        final Map<String, Integer> running = new TreeMap<>();
        for (final Treaty t : state.treaties)
        {
            running.merge(t.type, 1, Integer::sum);
        }
        System.out.printf("[world] settlements=%d nations=%d aiPairs=%d met=%d%n", state.settlements.size(), state.nations.size(), aiPairs, met);
        System.out.printf("[world] news=%s%n", news);
        System.out.printf("[world] signed=%s running=%s embargoes=%d%n", signedByType, running, embargoes);
        System.out.printf("[world] standings(AI pairs, day 100)=%s successions=%d%n", standings, successions);
        System.out.printf("[world] events=%d (expected %.1f) byType=%s%n", events, 100 * Events.dailyChance(1.0), eventsByType);
        System.out.printf("[world] 100 days: total %.2f ms, worst day %.3f ms (politics alone %.3f ms), save %d KB%n",
            total / 1e6, worst / 1e6, worstPolitics / 1e6, WorldStateJson.write(state).length() / 1024);

        assertTrue(worst < 50_000_000L, "a whole world day, unsliced, costs less than one 50 ms tick");
        assertTrue(news.getOrDefault(AiDiplomacy.Kind.SIGNED, 0) > 0, "AI nations sign treaties");
        assertEquals(100 * Events.dailyChance(1.0), events, 4 * Math.sqrt(100 / 7.0), "events at the configured rate");
    }
}
