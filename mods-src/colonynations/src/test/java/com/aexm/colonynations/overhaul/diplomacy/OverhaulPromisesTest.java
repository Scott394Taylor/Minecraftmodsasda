package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.Pressure;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 10 Phase 5 part 2b (docs/overhaul/design.md 8.6 and 8.10): promises. An AI answers at once (opinion, fear,
 * grudge), a player's faction within 5 days (silence refuses), refusals and broken promises give grievances, a broken
 * promise gives 01's casus belli and costs Reliability, a kept one gives Reliability; the three kinds' breaches; AI
 * factions keep their promises; war lapses them; AI requests on the review day; a save round trip; nothing while off.
 */
class OverhaulPromisesTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 100;

    @BeforeEach
    void on()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.defaults();
        Promises.settings = Promises.Settings.defaults();
        Pressure.clear();
    }

    @AfterEach
    void off()
    {
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
        Promises.settings = Promises.Settings.off();
        Pressure.clear();
    }

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    private static Nation faction(final WorldState state, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.gov = new GovState();
        state.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int x, final long founded)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = 10;
        s.x = x;
        s.z = 0;
        s.foundedDay = founded;
        state.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    private static Settlement outpost(final WorldState state, final Nation n, final String id, final int x, final long founded)
    {
        final Settlement o = town(state, n, id, x, founded);
        o.kind = Outposts.KIND;
        return o;
    }

    private static Relation meet(final WorldState state, final String x, final String y, final double opinion)
    {
        final Relation r = state.relationOrCreate(x, y);
        r.base = opinion;
        r.trust = 50;
        return r;
    }

    /** a (AI, town at x 0) and b (kind given, town at x 3000, far from a's border); they have met. */
    private static WorldState pair(final NationKind b, final double opinion)
    {
        final WorldState state = world();
        town(state, faction(state, "a", NationKind.AI), "a0", 0, 0);
        town(state, faction(state, "b", b), "b0", 3000, 0);
        meet(state, "a", "b", opinion);
        return state;
    }

    private static Promise only(final WorldState state)
    {
        assertEquals(1, state.overhaul.diplomacy.promises.size());
        return state.overhaul.diplomacy.promises.get(0);
    }

    @Test
    void anAiAnswersAtOnceByOpinionFearAndGrudge()
    {
        final WorldState liked = pair(NationKind.AI, 30);
        assertEquals(Promises.Verdict.OK, Promises.ask(liked, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50), "opinion 25 or more");
        final Promise p = only(liked);
        assertTrue(p.running());
        assertEquals(DAY + 60, p.until, "promiseDays");
        assertEquals(List.of("b0"), p.had, "the promiser's settlements on the day");
        assertEquals(Promises.Verdict.ALREADY, Promises.check(liked, Promises.Kind.BORDER, "a", "b", null, DAY + 40));

        final WorldState cold = pair(NationKind.AI, 0);
        assertEquals(Promises.Verdict.REFUSED, Promises.ask(cold, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50));
        assertTrue(Grievances.value(cold, "a", "b") > 0, "refusing creates a grievance");
        assertEquals(Promises.Verdict.COOLDOWN, Promises.check(cold, Promises.Kind.MISSIONARIES, "a", "b", null, DAY + 29),
            "one request per pair in 30 days");
        assertEquals(Promises.Verdict.OK, Promises.check(cold, Promises.Kind.MISSIONARIES, "a", "b", null, DAY + 30));
        assertEquals(Promises.Verdict.OK, Promises.check(cold, Promises.Kind.BORDER, "b", "a", null, DAY), "the other way is its own pair");

        final WorldState feared = pair(NationKind.AI, 0);
        feared.power.put("a", power(60));
        feared.power.put("b", power(45));
        assertTrue(Promises.accepts(feared, Promises.Kind.BORDER, "a", "b", DAY), "the asker 15 above: fear");
        assertFalse(Promises.accepts(feared, Promises.Kind.OUTPOST, "a", "b", DAY), "an outpost needs 20 above");
        Grievances.add(feared, C, "b", "a", Grievances.DENOUNCE, false, DAY);
        Grievances.add(feared, C, "b", "a", Grievances.WAR, false, DAY);
        assertTrue(Grievances.value(feared, "b", "a") >= Promises.AI_GRUDGE);
        assertFalse(Promises.accepts(feared, Promises.Kind.BORDER, "a", "b", DAY), "never with a grudge of 40 or more");

        assertEquals(Promises.Verdict.INVALID, Promises.check(world(), Promises.Kind.BORDER, "a", "b", null, DAY), "no factions");
        final WorldState unmet = world();
        faction(unmet, "a", NationKind.AI);
        faction(unmet, "b", NationKind.AI);
        assertEquals(Promises.Verdict.UNMET, Promises.check(unmet, Promises.Kind.BORDER, "a", "b", null, DAY));
    }

    @Test
    void aPlayersFactionAnswersWithinFiveDaysAndSilenceRefuses()
    {
        final WorldState state = pair(NationKind.PLAYER, 0);
        assertEquals(Promises.Verdict.PENDING, Promises.ask(state, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50));
        assertEquals(1, state.overhaul.diplomacy.requests.size());
        assertEquals(Promises.NewsKind.ASKED, state.overhaul.diplomacy.drainPromiseNews().get(0).kind());
        assertEquals(Promises.Verdict.ALREADY, Promises.check(state, Promises.Kind.MISSIONARIES, "a", "b", null, DAY));
        assertEquals(Promises.Verdict.NO_REQUEST, Promises.answer(state, C, "a", "b", true, DAY, 50), "b asked a nothing");
        assertEquals(Promises.Verdict.OK, Promises.answer(state, C, "b", "a", true, DAY + 2, 50));
        assertTrue(state.overhaul.diplomacy.requests.isEmpty());
        assertEquals(DAY + 2 + 60, only(state).until);

        final WorldState silent = pair(NationKind.PLAYER, 0);
        Promises.ask(silent, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50);
        Promises.day(silent, C, 1, DAY + 5, 50);
        assertEquals(1, silent.overhaul.diplomacy.requests.size(), "still the fifth day");
        final Promises.Day d = Promises.day(silent, C, 2, DAY + 6, 50);
        assertEquals(1, d.refused());
        assertTrue(silent.overhaul.diplomacy.requests.isEmpty());
        assertTrue(Grievances.value(silent, "a", "b") > 0, "silence is a refusal");

        final WorldState no = pair(NationKind.PLAYER, 0);
        Promises.ask(no, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50);
        assertEquals(Promises.Verdict.REFUSED, Promises.answer(no, C, "b", "a", false, DAY, 50));
        assertTrue(no.overhaul.diplomacy.promises.isEmpty());
        assertTrue(Grievances.value(no, "a", "b") > 0);
    }

    @Test
    void aBorderPromiseBreaksOnANewSettlementNearAndIsKeptAtItsEnd()
    {
        final WorldState state = pair(NationKind.PLAYER, 0);
        Promises.ask(state, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50);
        Promises.answer(state, C, "b", "a", true, DAY, 50);
        assertTrue(Promises.forbids(state, "b", "minecraft:overworld", 400, 0), "within 32 chunks of a's border: AI founding skips it");
        assertFalse(Promises.forbids(state, "b", "minecraft:overworld", 2000, 0));
        assertFalse(Promises.forbids(state, "c", "minecraft:overworld", 400, 0), "only the promiser");
        assertFalse(Promises.forbids(state, "b", "minecraft:the_nether", 400, 0));

        final double before = Reliability.of(state, "b");
        town(state, state.nation("b"), "b1", 2000, DAY + 3);
        assertEquals(0, Promises.day(state, C, 1, DAY + 3, 50).broken(), "founded far away");
        town(state, state.nation("b"), "b2", 400, DAY + 4);
        final Promises.Day d = Promises.day(state, C, 2, DAY + 4, 50);
        assertEquals(1, d.broken());
        final Promise p = only(state);
        assertEquals(Promise.BROKEN, p.state);
        assertEquals(DAY + 4, p.ended);
        assertEquals(before - Reliability.BROKEN_PROMISE, Reliability.of(state, "b"), 1e-9);
        assertTrue(Grievances.value(state, "a", "b") > 0);
        assertEquals(1, Wars.grievances(state, "a", "b", DAY + 4).stream().filter(g -> Promises.CASUS_BELLI.equals(g.casusBelli)).count(),
            "01's casus belli broken_promise");
        assertEquals(1, state.overhaul.diplomacy.drainBroken().size(), "the API event");
        assertFalse(Promises.forbids(state, "b", "minecraft:overworld", 400, 0), "ended");
        Promises.day(state, C, 3, DAY + 4 + 31, 50);
        assertTrue(state.overhaul.diplomacy.promises.isEmpty(), "forgotten after 30 days");

        final WorldState kept = pair(NationKind.AI, 30);
        town(kept, kept.nation("b"), "b1", 400, DAY - 10);
        Promises.ask(kept, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50);
        final double r = Reliability.of(kept, "b");
        assertEquals(0, Promises.day(kept, C, 1, DAY + 59, 50).kept(), "an old settlement near the border is no breach");
        assertEquals(1, Promises.day(kept, C, 2, DAY + 60, 50).kept());
        assertEquals(Promise.KEPT, only(kept).state);
        assertEquals(r + Reliability.KEPT, Reliability.of(kept, "b"), 1e-9);
    }

    @Test
    void missionsAreRecalledWithheldAndANewOneBreaksThePromise()
    {
        final WorldState state = pair(NationKind.PLAYER, 0);
        final ReligionRecord.Mission old = mission(state, "b", "a0", DAY - 5);
        assertTrue(Promises.missions(state, "b", "a", DAY));
        Promises.ask(state, C, Promises.Kind.MISSIONARIES, "a", "b", null, DAY, 50);
        Promises.answer(state, C, "b", "a", true, DAY + 1, 50);
        assertEquals(DAY + 1, old.end, "recalled at once");
        assertTrue(Promises.withholds(state, "b", "a"), "AI missions skip a's towns");
        assertFalse(Promises.withholds(state, "a", "b"));
        assertEquals(0, Promises.day(state, C, 1, DAY + 2, 50).broken());
        mission(state, "b", "a0", DAY + 3);
        assertEquals(1, Promises.day(state, C, 2, DAY + 3, 50).broken());
    }

    @Test
    void anOutpostIsGivenUpOrThePromiseBreaksOnItsDay()
    {
        final WorldState ai = pair(NationKind.AI, 50);
        final Settlement o = outpost(ai, ai.nation("b"), "bo", 450, DAY - 50);
        assertEquals("bo", Promises.nearestOutpost(ai, "a", ai.nation("b")).id);
        assertEquals(Promises.Verdict.NO_OUTPOST, Promises.check(ai, Promises.Kind.OUTPOST, "a", "b", "b0", DAY), "not an outpost");
        assertEquals(Promises.Verdict.OK, Promises.ask(ai, C, Promises.Kind.OUTPOST, "a", "b", "bo", DAY, 50), "opinion 40 or more");
        assertEquals(SettlementState.RUIN, o.state, "an AI abandons it at once");
        assertEquals(1, Promises.day(ai, C, 1, DAY + 1, 50).kept());
        assertNull(Promises.nearestOutpost(ai, "a", ai.nation("b")));

        final WorldState player = pair(NationKind.PLAYER, 0);
        final Settlement po = outpost(player, player.nation("b"), "bo", 450, DAY - 50);
        Promises.ask(player, C, Promises.Kind.OUTPOST, "a", "b", "bo", DAY, 50);
        Promises.answer(player, C, "b", "a", true, DAY, 50);
        assertEquals(SettlementState.ABSTRACT, po.state, "a player gives it up by hand");
        assertEquals(DAY + 20, only(player).until);
        assertEquals(0, Promises.day(player, C, 1, DAY + 19, 50).broken());
        assertEquals(1, Promises.day(player, C, 2, DAY + 20, 50).broken(), "still standing on its day");
    }

    @Test
    void warLapsesPromisesAndRequests()
    {
        final WorldState state = pair(NationKind.PLAYER, 0);
        Promises.ask(state, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50);
        Promises.answer(state, C, "b", "a", true, DAY, 50);
        state.overhaul.diplomacy.asked.clear();
        Promises.ask(state, C, Promises.Kind.MISSIONARIES, "a", "b", null, DAY, 50);
        final War w = new War();
        w.id = "w1";
        w.attacker = "a";
        w.defender = "b";
        w.startDay = DAY + 1;
        state.wars.add(w);
        assertEquals(Promises.Verdict.AT_WAR, Promises.check(state, Promises.Kind.BORDER, "b", "a", null, DAY + 1));
        final Promises.Day d = Promises.day(state, C, 1, DAY + 1, 50);
        assertEquals(1, d.lapsed());
        assertEquals(0, d.refused(), "a request is dropped, not refused");
        assertEquals(Promise.LAPSED, only(state).state);
        assertTrue(state.overhaul.diplomacy.requests.isEmpty());
    }

    @Test
    void anAiAsksOnItsReviewDay()
    {
        final WorldState state = pair(NationKind.PLAYER, 0);
        outpost(state, state.nation("b"), "bo", 450, DAY - 50);
        final long review = Math.floorMod("a".hashCode() + 7, DiplomacyDay.AI_REVIEW_DAYS);
        assertEquals(0, Promises.day(state, C, review + 1, DAY, 50).asked(), "not a's review day");
        final Promises.Day d = Promises.day(state, C, review, DAY, 50);
        assertEquals(1, d.asked());
        final Promise q = state.overhaul.diplomacy.requests.get(0);
        assertEquals(Promises.Kind.OUTPOST, q.kindOf(), "an outpost near its border first");
        assertEquals("bo", q.target);
        assertEquals(0, Promises.day(state, C, review + DiplomacyDay.AI_REVIEW_DAYS, DAY + 1, 50).asked(), "a request waits");

        final WorldState quiet = pair(NationKind.PLAYER, 0);
        Promises.settings = new Promises.Settings(true, 60, false);
        outpost(quiet, quiet.nation("b"), "bo", 450, DAY - 50);
        assertEquals(0, Promises.day(quiet, C, review, DAY, 50).asked(), "aiPromises off");
    }

    @Test
    void promisesSurviveASave()
    {
        final WorldState state = pair(NationKind.PLAYER, 0);
        Promises.ask(state, C, Promises.Kind.BORDER, "a", "b", null, DAY, 50);
        Promises.answer(state, C, "b", "a", true, DAY, 50);
        Promises.ask(state, C, Promises.Kind.BORDER, "b", "a", null, DAY, 50);
        state.nation("a").kind = NationKind.PLAYER;
        state.overhaul.diplomacy.requests.add(new Promise(Promises.Kind.MISSIONARIES, "b", "a", null, DAY, DAY + 5, Promise.ASKED));
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        back.overhaul.diplomacy.repair();
        final Promise p = back.overhaul.diplomacy.promises.get(0);
        assertEquals("border", p.kind);
        assertEquals(List.of("b0"), p.had);
        assertTrue(p.running());
        assertEquals(1, back.overhaul.diplomacy.requests.size());
        assertEquals(Long.valueOf(DAY), back.overhaul.diplomacy.asked.get("a>b"));
        assertTrue(Promises.forbids(back, "b", "minecraft:overworld", 400, 0));
    }

    @Test
    void offChangesNothing()
    {
        Promises.settings = Promises.Settings.off();
        final WorldState state = pair(NationKind.AI, 50);
        outpost(state, state.nation("b"), "bo", 450, DAY - 50);
        assertEquals(Promises.Verdict.OFF, Promises.ask(state, C, Promises.Kind.OUTPOST, "a", "b", "bo", DAY, 50));
        assertEquals(Promises.Day.NONE, Promises.day(state, C, 0, DAY, 50));
        for (int i = 0; i < DiplomacyDay.AI_REVIEW_DAYS; i++)
        {
            assertEquals(Promises.Day.NONE, Promises.day(state, C, i, DAY + i, 50));
        }
        assertTrue(state.overhaul.diplomacy.promises.isEmpty());
        assertTrue(state.overhaul.diplomacy.requests.isEmpty());
        state.overhaul.diplomacy.promises.add(new Promise(Promises.Kind.BORDER, "a", "b", null, DAY, DAY + 60, Promise.RUNNING));
        assertFalse(Promises.forbids(state, "b", "minecraft:overworld", 400, 0));
        state.overhaul.diplomacy.promises.add(new Promise(Promises.Kind.MISSIONARIES, "a", "b", null, DAY, DAY + 60, Promise.RUNNING));
        assertFalse(Promises.withholds(state, "b", "a"));
    }

    private static PowerRecord power(final double bop)
    {
        final PowerRecord p = new PowerRecord();
        p.day = DAY;
        p.bop = bop;
        return p;
    }

    private static ReligionRecord.Mission mission(final WorldState state, final String faction, final String target, final long start)
    {
        final ReligionRecord.Mission m = new ReligionRecord.Mission();
        m.id = "m" + state.religion.missions.size();
        m.faction = faction;
        m.from = faction + "0";
        m.target = target;
        m.start = start;
        m.end = start + 30;
        state.religion.missions.add(m);
        return m;
    }
}
