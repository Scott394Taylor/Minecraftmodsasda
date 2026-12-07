package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 2b part 2 (docs/religion/design.md section 16): the service window and who attends, eligibility, the
 * happiness factor with relief, a real colony's customs today, a player's faction keeping customs (D-R32 ended, D-R35)
 * and the Pharaonic temple exemption.
 */
class ServicesTest
{
    private static final Content C = TestContent.get();
    private static final Religion.Settings ON = Religion.Settings.defaults();

    @AfterEach
    void reset()
    {
        Religion.reset();
    }

    private static Nation faction(final WorldState state, final String id, final String government, final int population)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.policies.clear();
        final Settlement s = new Settlement();
        s.id = "c_" + id;
        s.nation = n.id;
        s.name = s.id;
        s.population = population;
        s.buildings.add(new BuildingRecord("townhall", 1));
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        state.nations.put(id, n);
        return n;
    }

    private static ReligionRecord.Faith faith(final String tradition, final boolean captive)
    {
        final ReligionRecord.Faith f = new ReligionRecord.Faith();
        f.tradition = tradition;
        f.devotion = 50;
        f.captive = captive;
        return f;
    }

    @Test
    void theWindowFollowsTheCalendar()
    {
        // Day 30 at D = 70 (m = 1.2): the holy days, 10 hours, pause 0.4 x 1.2 = 48% (no Mass that day).
        assertEquals(new Services.Window(1000, 11000, 0.48), Services.window(C, "latin_christianity", 70, 30, ON, null));
        // Day 7: Mass, 1 hour, 0.25 x 1.2 = 30%.
        assertEquals(new Services.Window(1000, 2000, 0.3), Services.window(C, "latin_christianity", 70, 7, ON, null));
        // Day 0: Mass and a holy day: the longer window and the larger share.
        assertEquals(new Services.Window(1000, 11000, 0.48), Services.window(C, "latin_christianity", 70, 0, ON, null));
        assertEquals(Services.Window.NONE, Services.window(C, "latin_christianity", 70, 1, ON, null), "no service on day 1");
        assertEquals(Services.Window.NONE, Services.window(C, "latin_christianity", 70, 30, ON.withCustoms(false), null));
        assertEquals(Services.Window.NONE, Services.window(C, "utraquism", 70, 30, ON, null), "no customs of its own");
        // A festival with a money cost paid in half: half the share (Greek festivals, treasury -3).
        final Services.Window greek = firstGreekFestival(50);
        assertTrue(greek.share() > 0);
        final long day = greekDay();
        assertEquals(greek.share() / 2, Services.window(C, "greek", 50, day, ON, Map.of("greek_festivals", 0.5)).share(), 1e-4);

        final Services.Window w = new Services.Window(1000, 2000, 0.3);
        assertFalse(w.open(999));
        assertTrue(w.open(1000));
        assertTrue(w.open(1999));
        assertFalse(w.open(2000));
        assertTrue(w.open(24000L * 5 + 1500), "every day of the world clock");
        assertFalse(Services.Window.NONE.open(1500));
    }

    private static long greekDay()
    {
        for (long d = 0; d < Religion.Settings.DEFAULT_YEAR_DAYS; d++)
        {
            if (Customs.active(C.customs.get("greek_festivals"), d, Religion.Settings.DEFAULT_YEAR_DAYS))
            {
                return d;
            }
        }
        throw new AssertionError("no Greek festival in the year");
    }

    private static Services.Window firstGreekFestival(final double devotion)
    {
        return Services.window(C, "greek", devotion, greekDay(), ON, null);
    }

    @Test
    void theSameCitizenAttendsAllDayAndTheShareHolds()
    {
        int in = 0;
        for (int i = 0; i < 10_000; i++)
        {
            final String uuid = "00000000-0000-0000-0000-" + String.format("%012d", i);
            final boolean a = Services.attends(uuid, 30, 0.48);
            assertEquals(a, Services.attends(uuid, 30, 0.48), "stable");
            if (a)
            {
                in++;
            }
        }
        assertEquals(0.48, in / 10_000.0, 0.02, "share of 10,000 citizens");
        assertFalse(Services.attends("a", 30, 0));
        assertTrue(Services.attends("a", 30, 1.0));
    }

    @Test
    void onlyAdultAdherentsWhoseWorkCanPauseAttend()
    {
        final ReligionRecord.Faith latin = faith("latin_christianity", false);
        assertTrue(Services.eligible(latin, "latin_christianity", false, null, false, true), "an unemployed adult");
        assertTrue(Services.eligible(latin, "latin_christianity", false, "minecolonies:farmer", false, true));
        assertFalse(Services.eligible(faith("utraquism", false), "latin_christianity", false, null, false, true), "another faith");
        assertFalse(Services.eligible(faith("latin_christianity", true), "latin_christianity", false, null, false, true), "a captive");
        assertFalse(Services.eligible(latin, "latin_christianity", true, null, false, true), "a child");
        assertFalse(Services.eligible(latin, "latin_christianity", false, "minecolonies:knight", true, true), "a guard");
        assertFalse(Services.eligible(latin, "latin_christianity", false, "minecolonies:farmer", false, false), "work that cannot pause");
        assertFalse(Services.eligible(latin, "latin_christianity", false, "minecolonies:builder", false, true), "a builder");
        assertFalse(Services.eligible(latin, "latin_christianity", false, "minecolonies:deliveryman", false, true), "a courier");
        assertFalse(Services.eligible(latin, "latin_christianity", false, "colonynations:clergy", false, true), "the clergy hold it");
        assertFalse(Services.eligible(null, "latin_christianity", false, null, false, true), "not counted yet");
        assertFalse(Services.eligible(latin, null, false, null, false, true), "no state religion");
    }

    @Test
    void theHappinessFactorAndRelief()
    {
        // The worked example's day 30 at D = 70: happiness +0.18 -> factor 1 + 4 x 0.18 = 1.72; relief 2.4 -> +0.6, capped at 2.
        final Services.Today feast = new Services.Today("latin_christianity", new Services.Window(1000, 11000, 0.48), 0.18, 2.4);
        assertEquals(1.72, Services.factor(feast, false), 1e-9);
        assertEquals(2.0, Services.factor(feast, true), 1e-9);
        final Services.Today quiet = new Services.Today("latin_christianity", Services.Window.NONE, 0, 1.2);
        assertEquals(1.0, Services.factor(quiet, false), 1e-9, "neutral: MineColonies skips it");
        assertEquals(1.3, Services.factor(quiet, true), 1e-9);
        // Lent at D = 50: happiness -0.05 -> 0.8.
        assertEquals(0.8, Services.factor(new Services.Today("latin_christianity", Services.Window.NONE, -0.05, 0), false), 1e-9);
        assertEquals(1.0, Services.factor(Services.Today.NONE, true), 1e-9);
        // Relief from below 4 (the almonry's morale 40) and until 5.
        assertTrue(Services.low(3.9, false));
        assertFalse(Services.low(4.5, false));
        assertTrue(Services.low(4.5, true));
        assertFalse(Services.low(5.0, true));
    }

    @Test
    void aRealColonyReadsTodaysCustomsAndAPlayersFactionKeepsThemToo()
    {
        final WorldState state = new WorldState();
        state.day = 30;
        final Nation m = faction(state, "m", "monarchy", 40);
        ReligionDay.run(state, C, ON, Map.of(), state.day);
        final Settlement s = state.settlement("c_m");
        assertEquals(Services.Today.NONE, Services.today(state, C, ON, s), "a simulated town has no services");
        s.state = SettlementState.REAL;
        final Services.Today t = Services.today(state, C, ON, s);
        final double d = state.religion.town(s.id).devotion.get("latin_christianity");
        final Map<String, Double> fx = Customs.today(C, "latin_christianity", d, 30, ON, state.religion.state("m").paid);
        assertEquals("latin_christianity", t.religion());
        assertEquals(fx.get("happiness"), t.happiness(), 1e-4);
        assertEquals(fx.get("relief"), t.relief(), 1e-4);
        assertEquals(Services.window(C, "latin_christianity", d, 30, ON, state.religion.state("m").paid), t.window());
        assertTrue(t.any());
        // The pious trait's festivalMorale adds to festival happiness.
        m.gov.traits.add("pious");
        final double bonus = Customs.festivalBonus(C, m);
        assertTrue(bonus > 0, "pious has festivalMorale");
        assertEquals(fx.get("happiness") + fx.get(Customs.FESTIVAL_HAPPINESS) * bonus, Services.today(state, C, ON, s).happiness(), 1e-4);
        m.gov.traits.clear();
        assertEquals(Services.Today.NONE, Services.today(state, C, ON.withCustoms(false), s));

        // D-R32 ended: a player's faction keeps its customs (its colonies walk to services); purse customs are unpaid (D-R35).
        final Nation p = faction(state, "p", "monarchy", 10);
        p.kind = NationKind.PLAYER;
        state.settlement("c_p").playerOwned = true;
        state.settlement("c_p").state = SettlementState.REAL;
        ReligionDay.run(state, C, ON, Map.of(), state.day + 60);
        final ReligionRecord.State st = state.religion.state("p");
        assertEquals("latin_christianity", st.religion);
        assertTrue(st.customs.containsKey("legitimacy"), "holy days' Legitimacy stands: " + st.customs);
        assertEquals(0.0, st.paid.get("alms"), 1e-9, "alms have no purse to go to");
        assertEquals(0.0, st.paid.get("tithe"), 1e-9);
        assertEquals(0, st.customs.getOrDefault("relief", 0.0), 1e-9, "so no relief: " + st.customs);
        assertTrue(p.gov.religion.containsKey(ReligionDay.LEGITIMACY));
        assertEquals(Customs.TownMods.NONE, Customs.townMods(state, C, p, state.settlement("c_p"), state.day + 60), "no simulated town");
        final Services.Today pt = Services.today(state, C, ON, state.settlement("c_p"));
        assertTrue(pt.window().share() > 0, "day 90 is a holy day: " + pt);
    }

    @Test
    void theTempleExemptionKeepsTheClergyOutOfTheLevy()
    {
        final WorldState state = new WorldState();
        final Nation ph = faction(state, "ph", "pharaonic_throne", 20);
        final Settlement s = state.settlement("c_ph");
        assertTrue(Institutions.has(C, ph, Temples.EXEMPTION), "temple_exemption is a mechanic now");
        assertEquals(1, Temples.levyFactor(C, ph, s), 1e-9, "no temple, no clergy");
        s.buildings.add(new BuildingRecord(Temples.TYPE, 5));
        // A level-5 temple has 3 clergy: 1 - 3/20.
        assertEquals(0.85, Temples.levyFactor(C, ph, s), 1e-9);
        assertEquals(0.85, Institutions.power(C, ph, s), 1e-9);
        final double strength = Wars.strength(state, C, ph);
        Religion.settings = ON.withEnabled(false);
        assertEquals(1, Temples.levyFactor(C, ph, s), 1e-9, "Religion off");
        assertEquals(strength / 0.85, Wars.strength(state, C, ph), 1e-6);
        Religion.reset();
        final Nation mo = faction(state, "mo", "monarchy", 20);
        state.settlement("c_mo").buildings.add(new BuildingRecord(Temples.TYPE, 5));
        assertEquals(1, Temples.levyFactor(C, mo, state.settlement("c_mo")), 1e-9, "only the Pharaonic Throne has it");
    }
}
