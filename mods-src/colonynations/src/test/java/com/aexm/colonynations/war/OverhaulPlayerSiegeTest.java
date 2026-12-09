package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.economy.treasury.FactionBook;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.capture.CaptureChoice;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.overhaul.siege.SiegeCamps;
import com.aexm.colonynations.overhaul.siege.SiegeRecord;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static com.aexm.colonynations.war.WarsTest.DAY;
import static com.aexm.colonynations.war.WarsTest.faction;
import static com.aexm.colonynations.war.WarsTest.world;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 7 part 3 (docs/overhaul/design.md 11.4 and 12.4): an AI faction's siege camp around a player's colony
 * ends in the surrender term, and a player's capture waits for its choice in the Ledger.
 */
class OverhaulPlayerSiegeTest
{
    private static final Content C = TestContent.get();
    private static final Wars.Settings S = Wars.Settings.defaults().withPlayers(true, false, false);
    private static final Diplomacy.Hostility ALLOW = (k, x, y) -> true;

    @AfterEach
    void reset()
    {
        SiegeCamps.settings = SiegeCamps.Settings.off();
        Captures.settings = Captures.Settings.off();
        Captures.drain();
        Captures.drainReal();
    }

    private static War war(final WorldState state, final Nation a, final Nation d)
    {
        final Wars.Declaration dec = Wars.declare(state, C, a, d, null, "tribute", DAY, S, ALLOW);
        assertNull(dec.refused());
        return dec.war();
    }

    @Test
    void anAiAheadCampsAroundThePlayersColonyAndItPaysTheSurrenderTerm()
    {
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = PlayerWarsTest.player(state, "p", 2000, 7);
        final Settlement colony = state.settlement(p.capital);
        // The player's books: 300 emeralds in over the last 30 days = 10 a day, a 30-day income of 300.
        MoneyLedger.record(state).baselineDay = DAY - 40;
        final FactionBook.DayRow row = new FactionBook.DayRow();
        row.day = DAY - 1;
        row.in.put("tax", 300.0);
        MoneyLedger.record(state).book(p.id).days.add(row);
        final War w = war(state, a, p);
        // The first engagement is the AI's raid (none camps yet); the second, with the AI ahead, starts the camp.
        final Wars.News raid = Wars.engage(state, C, w, a, p, DAY + 1, new SplittableRandom(3));
        assertEquals(Wars.Kind.RAID, raid.kind());
        assertNull(SiegeCamps.get(state, colony.id), "a raid starts no camp");
        final Wars.News second = Wars.engage(state, C, w, a, p, DAY + 2, new SplittableRandom(3));
        assertEquals(Wars.Kind.BATTLE, second.kind(), "no assault on a player's colony: a field battle");
        final SiegeRecord r = SiegeCamps.get(state, colony.id);
        assertNotNull(r);
        assertEquals(a.id, r.besieger);
        assertEquals(p.id, r.defender);
        // D-V156: a player's colony counts 10 food days; no guards: T = 2 + 5 + 0 = 7.
        assertEquals(7.0, r.base, 1e-9);
        assertEquals(List.of(r), SiegeCamps.involving(state, p.id));
        // Save round trip keeps the camp and its alert flag.
        r.told = true;
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        assertTrue(back.overhaul.sieges.get(colony.id).told);
        // Days pass (Wars.day runs the camp and the war's engagements); the colony gives in once the days reach 7.
        final List<Wars.News> news = new ArrayList<>();
        Wars.News surrendered = null;
        for (long day = DAY + 3; day <= DAY + 12 && surrendered == null; day++)
        {
            for (final Wars.News n : Wars.day(state, C, day, S, new SplittableRandom(day), ALLOW))
            {
                news.add(n);
                if (n.kind() == Wars.Kind.SURRENDERED)
                {
                    surrendered = n;
                }
            }
        }
        assertNotNull(surrendered, "no surrender: " + news);
        assertEquals(a.id, surrendered.a());
        assertEquals(p.id, surrendered.b());
        // 20% of the 30-day income of 300: 60 emeralds owed (a due the player pays, Economy design 2.5).
        assertEquals(colony.id + "|60.0", surrendered.detail());
        assertEquals(60.0, Dues.total(state, p.id), 1e-9);
        assertEquals(p.id, colony.nation, "the colony stays the player's");
        assertTrue(w.heldBy(a.id).contains(colony.id), "counted as held by the AI until the peace");
        assertTrue(Wars.occupied(state, colony.id));
        assertNull(SiegeCamps.get(state, colony.id), "the camp is gone");
        assertTrue(w.log.stream().anyMatch(l -> l.contains("siege_surrender_term " + colony.id)), w.log.toString());
        // An occupied colony is not besieged again in this war.
        assertNull(SiegeCamps.besiegeColony(state, w, a, colony, DAY + 13));
    }

    @Test
    void campsAroundPlayersColoniesCanBeSwitchedOff()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = PlayerWarsTest.player(state, "p", 2000, 7);
        final War w = war(state, a, p);
        final Settlement colony = state.settlement(p.capital);
        SiegeCamps.settings = new SiegeCamps.Settings(true, 3, false, 0.2);
        assertNull(SiegeCamps.besiegeColony(state, w, a, colony, DAY + 1));
        SiegeCamps.settings = SiegeCamps.Settings.off();
        assertNull(SiegeCamps.besiegeColony(state, w, a, colony, DAY + 1));
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        assertNull(SiegeCamps.besiegeColony(state, w, p, state.settlement(a.capital), DAY + 1), "only an AI camps, only around a player's colony");
        assertNotNull(SiegeCamps.besiegeColony(state, w, a, colony, DAY + 1));
        // A raid keeps the camp standing; without engagements it lapses after the interval plus 3 days.
        SiegeCamps.engaged(state, w, a, colony.id, DAY + 4);
        assertEquals(DAY + 4, SiegeCamps.get(state, colony.id).lastEngaged);
    }

    @Test
    void aPlayersOutpostIsNeverCampedItFollowsTheOutpostRules()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = PlayerWarsTest.player(state, "p", 2000, 7);
        final War w = war(state, a, p);
        // An outpost of the player's, nearer the AI's capital than the player's colony.
        final Settlement outpost = new Settlement();
        outpost.id = "p_outpost";
        outpost.nation = p.id;
        outpost.name = "Outpost";
        outpost.dimension = state.settlement(p.capital).dimension;
        outpost.x = 500;
        outpost.z = state.settlement(p.capital).z;
        outpost.state = com.aexm.colonynations.settlement.SettlementState.REAL;
        outpost.colonyId = 8;
        outpost.kind = com.aexm.colonynations.outpost.Outposts.KIND;
        state.settlements.put(outpost.id, outpost);
        p.settlements.add(outpost.id);
        SiegeCamps.settings = SiegeCamps.Settings.defaults();
        assertNull(SiegeCamps.besiegeColony(state, w, a, outpost, DAY + 1), "an outpost is not camped");
        assertEquals(p.capital, Wars.campTarget(state, p, a).id, "the camp goes to the colony, not the nearer outpost");
    }

    @Test
    void aPlayersCaptureWaitsForItsChoice()
    {
        Captures.settings = Captures.Settings.defaults();
        final WorldState state = world();
        final Nation a = faction(state, "a", 3, 0);
        final Nation p = PlayerWarsTest.player(state, "p", 2000, 7);
        final War w = war(state, p, a);
        final Settlement t = state.settlement(a.settlements.get(1));
        t.purse = 100;
        t.setStock(Resource.FOOD, 50);
        Sieges.captured(state, w, p, a, t, DAY + 1);
        final CaptureChoice c = Captures.offer(state, w, p, a, t, DAY + 1);
        assertNotNull(c);
        assertEquals(DAY + 4, c.until, "decideDays 3");
        assertEquals(List.of(c), Captures.waiting(state, p.id));
        assertNull(Captures.offer(state, w, a, p, state.settlement(p.capital), DAY + 1), "an AI captor chooses at once");
        // What is open: Occupy, Loot, Raze (an AI town); not Sack (no raiding goal), Liberate, Subjugate (a has 3 towns).
        assertNull(Captures.refusal(state, C, c, C.captureOptions.get("occupy")));
        assertNull(Captures.refusal(state, C, c, C.captureOptions.get("loot")));
        assertNull(Captures.refusal(state, C, c, C.captureOptions.get("raze")));
        assertEquals("sack", Captures.refusal(state, C, c, C.captureOptions.get("sack")));
        assertEquals("liberate", Captures.refusal(state, C, c, C.captureOptions.get("liberate")));
        assertEquals("subjugate", Captures.refusal(state, C, c, C.captureOptions.get("subjugate")));
        assertEquals("sack", Captures.decide(state, C, t.id, "sack", DAY + 2).refused(), "a closed choice is refused and waits");
        assertEquals(1, Captures.waiting(state, p.id).size());
        // Loot: 30% of the purse to the player's faction, 30% of the goods; the town stays occupied.
        final Captures.Decision d = Captures.decide(state, C, t.id, "loot", DAY + 2);
        assertNull(d.refused());
        assertEquals(30.0, d.result().emeralds(), 1e-9);
        assertEquals(15.0, d.result().goods().get(Resource.FOOD), 1e-9);
        assertTrue(w.heldBy(p.id).contains(t.id));
        assertTrue(Captures.waiting(state, p.id).isEmpty());
        assertTrue(w.log.stream().anyMatch(l -> l.contains("capture_loot " + t.id)), w.log.toString());
        assertEquals("gone", Captures.decide(state, C, t.id, "occupy", DAY + 2).refused());

        // A second town not decided on in time is Occupy (Wars.day's expire).
        final Settlement u = state.settlement(a.settlements.get(2));
        Sieges.captured(state, w, p, a, u, DAY + 3);
        Captures.offer(state, w, p, a, u, DAY + 3);
        assertTrue(Captures.expire(state, C, DAY + 6).isEmpty(), "still within its days");
        assertEquals(List.of(u.id), Captures.expire(state, C, DAY + 7));
        assertTrue(state.overhaul.choices.isEmpty());
        assertTrue(w.log.stream().anyMatch(l -> l.contains("capture_occupy " + u.id)), w.log.toString());

        // Save round trip keeps a waiting choice; the peace drops it.
        final Settlement v = state.settlement(a.capital);
        Sieges.captured(state, w, p, a, v, DAY + 8);
        Captures.offer(state, w, p, a, v, DAY + 8);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        assertEquals(p.id, back.overhaul.choices.get(v.id).captor);
        Wars.makePeace(state, C, w, Wars.WHITE_PEACE, null, DAY + 9, S);
        assertFalse(w.running());
        assertTrue(Captures.waiting(state, p.id).isEmpty());
        Captures.expire(state, C, DAY + 10);
        assertTrue(state.overhaul.choices.isEmpty(), "a stale choice is dropped");
    }

    @Test
    void offWhenCaptureChoicesAreOff()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = PlayerWarsTest.player(state, "p", 2000, 7);
        final War w = war(state, p, a);
        final Settlement t = state.settlement(a.settlements.get(1));
        Sieges.captured(state, w, p, a, t, DAY + 1);
        assertNull(Captures.offer(state, w, p, a, t, DAY + 1));
        assertTrue(state.overhaul.choices.isEmpty());
    }
}
