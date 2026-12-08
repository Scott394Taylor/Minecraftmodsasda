package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovEventDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.war.Captives;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government Phase 7 part 2 (design section 24): the worked examples of the jizya, the levy, the corps and the fifth. */
class SultanateTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 100;
    private static final AiDiplomacy.Settings AI = new AiDiplomacy.Settings(1.0, 3, false, 200, m -> false);

    /**
     * These worked examples are the government module's own (design section 24): the jizya comes into the treasury as
     * before the Emerald Economy. With the economy on, each town's purse pays it instead (Phase 4b part 2,
     * {@code TaxesTest#theJizyaAndTheMeticsTaxAreTownLines}).
     */
    @org.junit.jupiter.api.BeforeEach
    void economyOff()
    {
        com.aexm.colonynations.economy.EconomySettings.set(new com.aexm.colonynations.economy.EconomySettings(false, 2000, 10, 60, 5, 5, true));
    }

    @AfterEach
    void switchesBack()
    {
        com.aexm.colonynations.economy.EconomySettings.reset();
        Sultanate.active = true;
        Sultanate.protectedShare = Sultanate.DEFAULT_PROTECTED_SHARE;
        Captives.active = true;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int population)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = population;
        s.purse = 0;
        s.purseDay = DAY + 1000;
        s.buildings.add(new BuildingRecord("townhall", 1));
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        return s;
    }

    /** An AI faction of {@code government} whose capital has {@code population} people and an empty purse. */
    private static Nation faction(final WorldState state, final String id, final String government, final int population)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "sunreach";
        n.government = government;
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "arid", C.nameLists.get(c.names), 5L, 0, true);
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.stability = 50;
        n.gov.legitimacy = 50;
        n.gov.authority = 50;
        town(state, n, id + "0", population);
        n.capital = n.settlements.get(0);
        state.nations.put(id, n);
        return n;
    }

    private static WorldState world()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        return state;
    }

    @Test
    void onlyTheSultanateHasTheInstitutions()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 80);
        final Nation m = faction(state, "m", "monarchy", 80);
        for (final String inst : List.of(Sultanate.JIZYA, Sultanate.DEVSHIRME, Sultanate.JANISSARIES, Sultanate.RULERS_FIFTH))
        {
            assertTrue(Sultanate.has(C, s, inst), inst);
            assertFalse(Sultanate.has(C, m, inst), inst);
        }
        for (final var e : C.governments.entrySet())
        {
            final boolean jizya = e.getValue().institutions.stream().anyMatch(i -> Sultanate.JIZYA.equals(i.id));
            assertEquals("sultanate".equals(e.getKey()), jizya, "spec 01 1.5: the jizya applies only to the Sultanate: " + e.getKey());
        }
        assertTrue(Sultanate.applies(C, s));
        assertFalse(Sultanate.applies(C, m));
        s.kind = NationKind.PLAYER;
        assertFalse(Sultanate.applies(C, s), "part 2 acts on AI factions only");
        assertTrue(Sultanate.day(state, C, s, DAY).isEmpty());
        assertEquals(-1, s.gov.janissaries);
    }

    @Test
    void jizyaFollowsTheFormula()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 40);
        town(state, s, "s1", 40);
        // payers = 80 people x 0.3 protected x 0.25 = 6; jizya = 6 x 0.15 = 0.9 emeralds a day.
        assertEquals(6, Sultanate.payers(state.settlement("s0")) + Sultanate.payers(state.settlement("s1")), 1e-9);
        assertEquals(0.9, Sultanate.jizya(state, C, s), 1e-9);
        final Settlement real = town(state, s, "s2", 50);
        real.state = SettlementState.REAL;
        assertEquals(0.9, Sultanate.jizya(state, C, s), 1e-9, "a real colony's citizens have no faith yet: no jizya");
        // An answer that enforces an increase: +50% for its days.
        s.gov.mods.add(new GovEvents.Mod(Sultanate.JIZYA, 0.5, DAY + 30, "test"));
        assertEquals(1.35, Sultanate.jizya(state, C, s), 1e-9);
        s.gov.mods.clear();
        Sultanate.protectedShare = 0;
        assertEquals(0, Sultanate.jizya(state, C, s), 1e-9, "no protected people, no jizya");
        Sultanate.protectedShare = Sultanate.DEFAULT_PROTECTED_SHARE;
        assertEquals(0, Sultanate.jizya(state, C, faction(state, "m", "monarchy", 80)), 1e-9);
    }

    @Test
    void theCorpsIsFoundedPaidAndRevolts()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 80);
        // First day: corps = max(2, round(0.05 x 80)) = 4, Loyalty 70. Jizya 80 x 0.3 x 0.25 x 0.15 = 0.9; pay 4 x 0.2 = 0.8.
        Sultanate.day(state, C, s, DAY);
        assertEquals(4, s.gov.janissaries);
        assertEquals(0.9, s.gov.jizyaToday, 1e-9);
        assertEquals(0.1, s.treasury.get("currency"), 1e-9, "the jizya pays the corps; 0.1 left");
        assertEquals(71, s.gov.janissaryLoyalty, 1e-9, "paid in full: +1");
        assertEquals(0, s.gov.janissaryArrears, 1e-9);
        // Without protected people and with no money, the corps goes unpaid: -3 a day.
        Sultanate.protectedShare = 0;
        s.treasury.put("currency", 0.0);
        Sultanate.day(state, C, s, DAY + 1);
        assertEquals(68, s.gov.janissaryLoyalty, 1e-9);
        assertEquals(0.8, s.gov.janissaryArrears, 1e-9);
        // Half paid: +1 x 0.5 - 3 x 0.5 = -1.
        s.treasury.put("currency", 0.4);
        Sultanate.day(state, C, s, DAY + 2);
        assertEquals(67, s.gov.janissaryLoyalty, 1e-9);
        assertEquals(1.2, s.gov.janissaryArrears, 1e-9);
        // Still below 25 after the day's pay: a revolt for pay (S4). Stability -10, Authority -5, Legitimacy -5; the
        // arrears are paid as far as funds go.
        s.gov.janissaryLoyalty = 23.5;
        s.treasury.put("currency", 1.0);
        final List<Sultanate.News> out = Sultanate.day(state, C, s, DAY + 3);
        assertEquals(1, out.size());
        assertEquals(Sultanate.Kind.REVOLT, out.get(0).kind());
        assertEquals(0.2, out.get(0).emeralds(), 1e-9, "today's 0.8 first (Loyalty 24.5), then 0.2 of the arrears 1.2");
        assertEquals(40, s.gov.stability, 1e-9);
        assertEquals(45, s.gov.authority, 1e-9);
        assertEquals(45, s.gov.legitimacy, 1e-9);
        assertEquals(50, s.gov.janissaryLoyalty, 1e-9);
        assertEquals(0, s.gov.janissaryArrears, 1e-9);
        assertEquals(1, s.gov.janissaryRevolts);
        assertTrue(s.history.stream().anyMatch(e -> FactionEvent.SULTANATE.equals(e.type) && "revolt".equals(e.a)));
    }

    @Test
    void anAccessionDonativeIsDue()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 80);
        Sultanate.day(state, C, s, DAY);
        assertEquals(4, s.gov.janissaries);
        // A new ruler: 5 emeralds a Janissary = 20. With 10 in the treasury, half is unpaid: Loyalty -30 x 0.5 = -15.
        s.leaderSince = DAY + 1;
        s.treasury.put("currency", 10.0);
        Sultanate.protectedShare = 0;
        final List<Sultanate.News> out = Sultanate.day(state, C, s, DAY + 1);
        assertEquals(Sultanate.Kind.DONATIVE_SHORT, out.get(0).kind());
        assertEquals(10, out.get(0).emeralds(), 1e-9);
        // 71 - 15 = 56, then the day's pay goes unpaid: -3.
        assertEquals(53, s.gov.janissaryLoyalty, 1e-9);
        assertTrue(Sultanate.day(state, C, s, DAY + 2).stream().noneMatch(n -> n.kind() == Sultanate.Kind.DONATIVE_SHORT), "once per ruler");
        s.leaderSince = DAY + 3;
        s.treasury.put("currency", 50.0);
        assertEquals(Sultanate.Kind.DONATIVE, Sultanate.day(state, C, s, DAY + 3).get(0).kind());
    }

    @Test
    void theLevyTakesFromTownsThatAreNotMajorCities()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 40);
        final Settlement t1 = town(state, s, "s1", 200);
        final Settlement t2 = town(state, s, "s2", 200);
        s.gov.janissaries = 4;
        final double morale = t1.morale;
        // The capital is exempt (S3: the major cities). 400 x 0.3 x 0.05 = 6: five to the corps, every fifth to the palace.
        final long levy = Sultanate.nextLevyDay(s, DAY);
        assertTrue(Sultanate.levyDay(s, levy));
        assertEquals(Sultanate.LEVY_DAYS, Sultanate.nextLevyDay(s, levy) - levy);
        final Sultanate.News n = Sultanate.levy(state, C, s, levy);
        assertNotNull(n);
        assertEquals(6, n.count());
        assertEquals(9, s.gov.janissaries);
        assertEquals(51, s.gov.authority, 1e-9, "one palace recruit: Authority +1");
        assertEquals(48, s.gov.stability, 1e-9);
        assertEquals(194, t1.population, "the town with the most protected people first (ties by id)");
        assertEquals(200, t2.population);
        assertEquals(40, state.settlement("s0").population, "the capital is exempt");
        assertEquals(morale - 5, t1.morale, 1e-9);
        assertEquals(levy, s.gov.lastLevyDay);
        // A City-tier town is exempt too: only t1's 194 x 0.3 x 0.05 = 2.91 -> 2, 0.91 carried.
        t2.tier = SettlementTier.CITY;
        assertEquals(2, Sultanate.levy(state, C, s, levy + Sultanate.LEVY_DAYS).count());
        assertEquals(0.91, s.gov.levyCarry, 1e-9);
        // An answer that skips the levy: none is made, and the skip is used up.
        s.gov.mods.add(new GovEvents.Mod("levy", -1, levy + 200, "test"));
        assertTrue(Sultanate.skipped(s.gov));
        assertNull(Sultanate.levy(state, C, s, levy + 2 * Sultanate.LEVY_DAYS));
        assertFalse(Sultanate.skipped(s.gov));
    }

    @Test
    void janissariesRetireIntoTheLargestTown()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 40);
        s.gov.janissaries = 100;
        // 100 x 0.005 = 0.5 a day: the first retires on the second day.
        Sultanate.retire(state, s);
        assertEquals(100, s.gov.janissaries);
        Sultanate.retire(state, s);
        assertEquals(99, s.gov.janissaries);
        assertEquals(41, state.settlement("s0").population);
    }

    @Test
    void theRulersFifthJoinsTheCorps()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 40);
        final Nation m = faction(state, "m", "monarchy", 40);
        s.gov.janissaries = 4;
        final War w = new War();
        w.id = "w1";
        w.attacker = s.id;
        w.defender = m.id;
        w.startDay = DAY - 10;
        state.wars.add(w);
        // 10 lost at lead 0: 5 taken; a fifth (1) joins the corps, 4 are held.
        assertEquals(5, Captives.take(state, C, w, s, m, 10, DAY));
        assertEquals(4, Captives.held(state, s.id, m.id));
        assertEquals(5, s.gov.janissaries);
        // 2 lost: 1 taken; its fifth (0.2) is carried.
        assertEquals(1, Captives.take(state, C, w, s, m, 2, DAY));
        assertEquals(5, Captives.held(state, s.id, m.id));
        assertEquals(0.2, s.gov.fifthCarry, 1e-9);
        // The Monarchy keeps all it takes.
        w.attacker = m.id;
        w.defender = s.id;
        assertEquals(5, Captives.take(state, C, w, m, s, 10, DAY));
        assertEquals(5, Captives.held(state, m.id, s.id));
    }

    @Test
    void theCorpsFightsInWars()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 40);
        final double without = Wars.strength(state, C, s);
        s.gov.janissaries = 4;
        s.gov.janissaryLoyalty = 70;
        // 4 x 3 x (0.5 + 70 / 200) = 10.2, times the faction factor.
        assertEquals(10.2, Sultanate.power(s), 1e-9);
        assertEquals(10.2 * Wars.factor(C, s), Wars.strength(state, C, s) - without, 1e-9);
    }

    @Test
    void eventsTriggerAndActOnTheInstitutions()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 40);
        town(state, s, "s1", 200);
        final GovEventDef dispute = C.govEvents.get("jizya_dispute");
        final GovEventDef resistance = C.govEvents.get("devshirme_resistance");
        assertFalse(GovEvents.triggered(state, C, s, dispute), "no jizya collected yet");
        Sultanate.day(state, C, s, DAY);
        assertTrue(GovEvents.triggered(state, C, s, dispute));
        // The resistance can come only while a levy is due within 10 days.
        final long levy = Sultanate.nextLevyDay(s, DAY);
        state.day = levy - Sultanate.LEVY_NOTICE_DAYS - 1;
        assertFalse(GovEvents.triggered(state, C, s, resistance));
        state.day = levy - Sultanate.LEVY_NOTICE_DAYS;
        assertTrue(GovEvents.triggered(state, C, s, resistance));
        // Skipping the levy (answered as a player would, so the choice is fixed): the levy day passes without one.
        answer(state, s, "devshirme_resistance", "skip_levy");
        assertTrue(Sultanate.skipped(s.gov));
        assertFalse(GovEvents.triggered(state, C, s, resistance), "nothing left to resist");
        final int before = state.settlement("s1").population;
        Sultanate.day(state, C, s, levy);
        assertEquals(before, state.settlement("s1").population);
        assertFalse(Sultanate.skipped(s.gov));
        // Enforcing the jizya increase: +25% for 60 days.
        state.day = levy;
        answer(state, s, "jizya_dispute", "enforce_increase");
        assertEquals(0.25, GovEvents.effect(s.gov, Sultanate.JIZYA), 1e-9);
        // The AI keeps the old rate at Stability 50: confirm 4 x 1 - 2 x 0.5 = 3 beats enforce 2 - 6 x 1 x 1.5 + 0.25 x 60 x 0.2 = -4.
        assertTrue(GovEvents.utility(s.gov, dispute.choice("confirm_exemptions")) > GovEvents.utility(s.gov, dispute.choice("enforce_increase")));
    }

    /** Brings the event and gives a fixed answer (the faction stands in as a player for the answer, then is AI again). */
    private static void answer(final WorldState state, final Nation n, final String event, final String choice)
    {
        final GovEvents.Settings on = new GovEvents.Settings(true, GovEvents.DEFAULT_CHANCE, AI);
        n.kind = NationKind.PLAYER;
        assertNotNull(GovEvents.force(state, C, n, event, state.day, on));
        assertEquals(GovEvents.Answer.CHOSEN, GovEvents.answer(state, C, n, choice, state.day, on));
        n.kind = NationKind.AI;
    }

    @Test
    void switchedOffNothingHappens()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 80);
        Sultanate.active = false;
        assertTrue(Sultanate.day(state, C, s, DAY).isEmpty());
        assertEquals(-1, s.gov.janissaries);
        assertNull(s.treasury.get("currency"));
        assertEquals(0, Sultanate.fifth(C, s, 10));
    }

    @Test
    void saveRoundTrip()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 80);
        Sultanate.day(state, C, s, DAY);
        s.gov.fifthCarry = 0.4;
        s.gov.levyCarry = 0.7;
        s.gov.lastLevyDay = 60;
        s.gov.lastLevy = 3;
        s.gov.janissaryArrears = 1.5;
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), msg -> { });
        final GovState g = back.nation("s").gov;
        assertEquals(4, g.janissaries);
        assertEquals(71, g.janissaryLoyalty, 1e-9);
        assertEquals(0.4, g.fifthCarry, 1e-9);
        assertEquals(0.7, g.levyCarry, 1e-9);
        assertEquals(60, g.lastLevyDay);
        assertEquals(3, g.lastLevy);
        assertEquals(1.5, g.janissaryArrears, 1e-9);
        assertEquals(s.leaderSince, g.donativeFor);
        // A faction saved before Phase 7 part 2 has no corps yet.
        assertEquals(-1, new GovState().janissaries);
        assertEquals(new ArrayList<>(), new ArrayList<>(back.captives));
    }
}
