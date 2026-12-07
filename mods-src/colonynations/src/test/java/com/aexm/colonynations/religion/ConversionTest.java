package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Sultanate;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 3 (docs/religion/design.md sections 7 and 17): the conversion formula with design 7.1's worked examples 1
 * and 2, the policy factors of 6.3, contact inside a simulated town with stochastic rounding, a real citizen's spouse and
 * coworkers (D-R37), the pull across borders, migrants carrying their religion (7.4), the switches, the save, and the
 * daily cost for 60 factions.
 */
class ConversionTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 300;
    private static final Religion.Settings ON = Religion.Settings.defaults().withCustoms(false);
    private static final Spread.Settings SPREAD = Spread.Settings.defaults();

    @AfterEach
    void reset()
    {
        Religion.reset();
        Sultanate.protectedShare = Sultanate.DEFAULT_PROTECTED_SHARE;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int population, final int x, final int z)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = population;
        s.dimension = "minecraft:overworld";
        s.x = x;
        s.z = z;
        s.buildings.add(new BuildingRecord("townhall", 1));
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        if (n.capital == null)
        {
            n.capital = s.id;
        }
        return s;
    }

    private static Nation faction(final WorldState state, final String id, final String government)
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
    void workedExamplesOneAndTwo()
    {
        // Example 1: a Venetian town (Latin, toleration) of 30 Latin at d = 60 and 10 Norse at d = 40.
        final Map<String, Double> share = Map.of("latin_christianity", 0.75, "norse", 0.25);
        final Map<String, Double> norse = Spread.chances(C, SPREAD, "norse", 40, share, null, "latin_christianity", Religion.TOLERATION);
        assertEquals(0.0045, norse.get("latin_christianity"), 1e-12, "0.01 x 0.75 x 0.6 x 1 x 1 x 1");
        assertEquals(0.045, 10 * norse.get("latin_christianity"), 1e-12, "about one convert every 22 days");
        final Map<String, Double> latin = Spread.chances(C, SPREAD, "latin_christianity", 60, share, null, "latin_christianity", Religion.TOLERATION);
        assertEquals(0.0002, latin.get("norse"), 1e-12, "0.01 x (0.25 x 0.2) x 0.4");
        assertEquals(0.006, 30 * latin.get("norse"), 1e-12, "about one in 170 days");

        // Example 2: a friar's mission (K_m = 0.5, Phase 4) in a Jarldom town of 30 Norse at d = 50: home 0.5, toleration 1.
        assertEquals(0.5, Spread.home(C, "norse", "norse"));
        assertEquals(1.0, Spread.home(C, "latin_christianity", "latin_christianity"), "a universalizing tradition has no home factor");
        assertEquals(1.0, Spread.home(C, "norse", "latin_christianity"), "Norse away from a Norse state");
        final double p = Spread.p(0.01, 1 - Math.pow(0.5, 1), 50, Spread.compatibility(C, "norse", "latin_christianity"), Spread.home(C, "norse", "norse"),
            Spread.policy(Religion.TOLERATION, "norse", "latin_christianity", "norse"));
        assertEquals(0.00125, p, 1e-12);
        assertEquals(0.0375, 30 * p, 1e-12, "about 1.1 converts in a 30-day mission");

        // C: Latin and Utraquist convert 1.5 times as easily (design 7.1, data).
        assertEquals(1.5, Spread.compatibility(C, "utraquism", "latin_christianity"));
        assertEquals(1.0, Spread.compatibility(C, "norse", "islam"));
        assertEquals(1.0, Spread.p(100, 1, 0, 1, 1, 1), "at most 1");
        assertEquals(0.0, Spread.p(0.01, 1, 100, 1, 1, 1), "full devotion never converts");
    }

    @Test
    void policiesFollowDesignSixThree()
    {
        final String s = "latin_christianity";
        assertEquals(1.0, Spread.policy(Religion.TOLERATION, "norse", s, s));
        assertEquals(1.0, Spread.policy(Religion.TOLERATION, s, "norse", s));
        assertEquals(1.0, Spread.policy(Religion.PROTECTED_MINORITY_TAX, "other", "islam", "islam"));
        assertEquals(0.5, Spread.policy(Religion.PROTECTED_MINORITY_TAX, "islam", "latin_christianity", "islam"));
        assertEquals(2.0, Spread.policy(Religion.CONVERSION_PRESSURE, "utraquism", s, s));
        assertEquals(0.5, Spread.policy(Religion.CONVERSION_PRESSURE, s, "utraquism", s));
        assertEquals(2.0, Spread.policy(Religion.CONQUEST_CONVERSION, "norse", s, s), "4.0 within 100 days of taking a town: Phase 4");
        assertEquals(0.25, Spread.policy(Religion.CONQUEST_CONVERSION, s, "norse", s));
        assertEquals(3.0, Spread.policy(Religion.REGISTRATION_BAN, "latin_christianity", "shinbutsu", "shinbutsu"), "the banned tradition only");
        assertEquals(1.0, Spread.policy(Religion.REGISTRATION_BAN, "islam", "shinbutsu", "shinbutsu"));
        assertEquals(0.0, Spread.policy(Religion.REGISTRATION_BAN, "shinbutsu", "utraquism", "shinbutsu"), "nobody joins the banned tradition");
        assertEquals(1.0, Spread.policy(Religion.INCORPORATION, "norse", "inca", "inca"), "1.5 in conquered towns: Phase 4");
        // Nobody converts to "other" (the Sultanate's religions the game does not model), but its people may convert.
        final Map<String, Double> ch = Spread.chances(C, SPREAD, "islam", 0, Map.of("islam", 0.7, Religion.OTHER, 0.3), null, "islam",
            Religion.PROTECTED_MINORITY_TAX);
        assertTrue(ch.isEmpty(), "no target for a Muslim: " + ch);
        final Map<String, Double> other = Spread.chances(C, SPREAD, Religion.OTHER, 50, Map.of("islam", 0.7, Religion.OTHER, 0.3), null, "islam",
            Religion.PROTECTED_MINORITY_TAX);
        assertEquals(0.01 * 0.7 * 0.5, other.get("islam"), 1e-12);
    }

    @Test
    void aSimulatedTownConvertsAtTheExpectedRate()
    {
        int toLatin = 0;
        int toNorse = 0;
        for (long d = 0; d < 2000; d++)
        {
            final ReligionRecord.Town t = new ReligionRecord.Town();
            t.counts = new LinkedHashMap<>(Map.of("latin_christianity", 30, "norse", 10));
            t.devotion = new LinkedHashMap<>(Map.of("latin_christianity", 60.0, "norse", 40.0));
            final Spread.Moves m = Spread.simulated(C, SPREAD, "venice", t, null, "latin_christianity", Religion.TOLERATION, d);
            toLatin += m.moves().getOrDefault("norse", Map.of()).getOrDefault("latin_christianity", 0);
            toNorse += m.moves().getOrDefault("latin_christianity", Map.of()).getOrDefault("norse", 0);
            assertEquals(40, Composition.total(t.counts), "nobody is lost");
            final int k = m.moves().getOrDefault("norse", Map.of()).getOrDefault("latin_christianity", 0);
            final int j = m.moves().getOrDefault("latin_christianity", Map.of()).getOrDefault("norse", 0);
            if (k > 0)
            {
                assertEquals(com.aexm.colonynations.util.MathUtil.round2(((30 - j) * 60.0 + k * Spread.CONVERT_DEVOTION) / (30 - j + k)),
                    t.devotion.get("latin_christianity"), 1e-9, "converts join at 30: " + t.devotion);
            }
        }
        // Expected 0.045 and 0.006 a day: 90 and 12 over 2,000 days.
        assertTrue(toLatin >= 60 && toLatin <= 120, "Norse to Latin over 2,000 days: " + toLatin);
        assertTrue(toNorse <= 30, "Latin to Norse over 2,000 days: " + toNorse);
    }

    @Test
    void aRealCitizenWeighsSpouseAndCoworkers()
    {
        final Map<String, Double> town = Map.of("latin_christianity", 0.75, "norse", 0.25);
        final Map<String, Double> alone = Spread.personalShare(town, null, List.of());
        assertEquals(0.75, alone.get("latin_christianity"), 1e-12);
        final Map<String, Double> married = Spread.personalShare(town, "norse", List.of("latin_christianity", "latin_christianity"));
        assertEquals((0.75 + 2) / 6, married.get("latin_christianity"), 1e-12, "town 1, spouse 3, two coworkers 1 each");
        assertEquals((0.25 + 3) / 6, married.get("norse"), 1e-12);

        // On the daily run with base 1: a Norse citizen at devotion 0 among Latin people converts; a Latin one at 100 never.
        final WorldState state = world();
        final Nation m = faction(state, "m", "monarchy");
        town(state, m, "rm", 0, 0, 0);
        final List<ReligionDay.Citizen> list = new ArrayList<>();
        for (int i = 0; i < 5; i++)
        {
            list.add(new ReligionDay.Citizen("u" + i, "N" + i, false, "", "", false, null, null, i < 3 ? "0, 64, 0" : null));
        }
        list.add(new ReligionDay.Citizen("kid", "Kid", true, "", "", false, null));
        ReligionDay.run(state, C, ON, Map.of("rm", list), DAY);
        for (int i = 0; i < 5; i++)
        {
            state.religion.faiths.get("u" + i).devotion = 100;
        }
        state.religion.faiths.get("u0").tradition = "norse";
        state.religion.faiths.get("u0").devotion = 0;
        state.religion.faiths.get("kid").tradition = "norse";
        state.religion.faiths.get("kid").devotion = 0;
        Spread.settings = SPREAD.withBase(2.0);
        final ReligionDay.Result r = ReligionDay.run(state, C, ON, Map.of("rm", list), DAY + 1);
        assertEquals(1, r.converts());
        assertEquals("latin_christianity", state.religion.faiths.get("u0").tradition, "K = (4/6 + 2 coworkers) / 3, base 2: p = 1");
        assertEquals(Devotion.step(Spread.CONVERT_DEVOTION, Devotion.target(0, 0, 0, 0), 0.05), state.religion.faiths.get("u0").devotion, 1e-9,
            "starts at 30, then the day's step towards 20 (no temple)");
        assertEquals(DAY + 1, state.religion.faiths.get("u0").sinceDay);
        assertEquals("norse", state.religion.faiths.get("kid").tradition, "children follow their parents at birth, they do not roll");
        assertEquals(Map.of("norse>latin_christianity", 1), state.religion.town("rm").converts);

        // A citizen whose faith was given today does not roll; spread off converts nobody.
        Spread.settings = SPREAD.withBase(2.0).withEnabled(false);
        state.religion.faiths.get("u1").tradition = "norse";
        state.religion.faiths.get("u1").devotion = 0;
        assertEquals(0, ReligionDay.run(state, C, ON, Map.of("rm", list), DAY + 2).converts());
        assertEquals("norse", state.religion.faiths.get("u1").tradition);
        assertTrue(state.religion.town("rm").converts.isEmpty());
    }

    @Test
    void neighboursPullAcrossTheBorder()
    {
        final WorldState state = world();
        final Nation m = faction(state, "m", "monarchy");
        town(state, m, "m0", 20, 0, 0);
        final Nation j = faction(state, "j", "jarldom");
        town(state, j, "j0", 20, 300, 0);
        town(state, j, "j1", 20, 2000, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        assertEquals(1.0, state.religion.state("m").share);

        final Map<String, Map<String, Double>> pull = Spread.borderPull(state, C, SPREAD, null);
        final double latin = 0.5 * 1.0 * 1.0 * Math.exp(-1);
        assertEquals(latin, pull.get("j0").get("latin_christianity"), 1e-12, "0.5 x u 1 x sigma 1 x e^(-300/300)");
        assertEquals(0.5 * 0.2 * Math.exp(-1), pull.get("m0").get("norse"), 1e-12, "Norse pulls weakly (u = 0.2)");
        assertNull(pull.get("j1"), "2,000 blocks away and no shared border");
        assertFalse(pull.get("m0").containsKey("latin_christianity"), "a faction never pulls its own towns");
        final Map<String, Map<String, Double>> bordered = Spread.borderPull(state, C, SPREAD, (a, b) -> true);
        assertEquals(0.5 * Math.exp(-2000.0 / 300), bordered.get("j1").get("latin_christianity"), 1e-12, "a shared border: any distance");

        // A Norse town at home under the pull: p = 0.01 x 0.184 x (1 - 0.5) x 1 x H 0.5 x P_from 1.
        final Map<String, Double> ch = Spread.chances(C, SPREAD, "norse", 50, Map.of("norse", 1.0), pull.get("j0"), "norse", Religion.TOLERATION);
        assertEquals(0.01 * latin * 0.5 * 0.5, ch.get("latin_christianity"), 1e-12);

        // Over 400 days the Jarldom's border town takes some Latin converts; the far town none.
        for (long d = DAY + 1; d < DAY + 400; d++)
        {
            ReligionDay.run(state, C, ON, Map.of(), d);
        }
        final int converts = state.religion.town("j0").counts.getOrDefault("latin_christianity", 0);
        assertTrue(converts >= 1 && converts <= 14, "Latin converts in the border town: " + state.religion.town("j0").counts);
        assertEquals(Map.of("norse", 20), state.religion.town("j1").counts);
        assertTrue(state.religion.state("j").share < 1.0);
    }

    @Test
    void migrantsCarryTheirReligion()
    {
        final WorldState state = world();
        final Nation m = faction(state, "m", "mining_free_town");
        final Settlement a = town(state, m, "a", 20, 0, 0);
        final Settlement b = town(state, m, "b", 10, 100, 0);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        final Map<String, Integer> before = new LinkedHashMap<>(state.religion.town("a").counts);
        assertEquals(2, before.size(), "Catholic and Utraquist: " + before);
        int utraquists = 0;
        for (long d = 0; d < 200; d++)
        {
            final ReligionRecord.Town ta = state.religion.town("a");
            final ReligionRecord.Town tb = state.religion.town("b");
            ta.counts = new LinkedHashMap<>(before);
            ta.people = 20;
            tb.counts = new LinkedHashMap<>(Map.of("latin_christianity", 10));
            tb.devotion = new LinkedHashMap<>(Map.of("latin_christianity", 50.0));
            tb.people = 10;
            final String t = Spread.migrated(state, a, b, d);
            assertNotNull(t);
            assertEquals(19, Composition.total(ta.counts));
            assertEquals(11, Composition.total(tb.counts));
            if ("utraquism".equals(t))
            {
                utraquists++;
            }
        }
        final double share = before.get("utraquism") / 20.0;
        assertTrue(Math.abs(utraquists / 200.0 - share) < 0.1, "Utraquist migrants " + utraquists + " of 200, share " + share);

        // On the daily run the next day the destination keeps the migrant's religion (scale is the identity).
        state.religion.town("a").counts = new LinkedHashMap<>(Map.of("utraquism", 20));
        state.religion.town("b").counts = new LinkedHashMap<>(Map.of("latin_christianity", 10));
        a.population--;
        b.population++;
        assertEquals("utraquism", Spread.migrated(state, a, b, DAY));
        Spread.settings = SPREAD.withEnabled(false);
        ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        assertEquals(Map.of("latin_christianity", 10, "utraquism", 1), state.religion.town("b").counts);
        assertNull(Spread.migrated(state, a, b, DAY + 1), "spread off: nobody carries anything");
    }

    @Test
    void aNewTownConvertsNobodyOnItsFirstDayAndTheRecordSaves()
    {
        final WorldState state = world();
        final Nation m = faction(state, "m", "mining_free_town");
        town(state, m, "a", 40, 0, 0);
        Spread.settings = SPREAD.withBase(1.0);
        final ReligionDay.Result first = ReligionDay.run(state, C, ON, Map.of(), DAY);
        assertEquals(0, first.converts());
        final ReligionDay.Result second = ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        assertTrue(second.converts() > 0, "base 1 moves people between Catholic and Utraquist: " + state.religion.town("a").converts);
        assertEquals(40, Composition.total(state.religion.town("a").counts));
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(state.religion.town("a").converts, back.religion.town("a").converts);
        back.religion.town("a").converts = null;
        back.religion.repair();
        assertNotNull(back.religion.town("a").converts);
    }

    @Test
    void sixtyFactionsCostLittleADay()
    {
        final String[] govs = {"monarchy", "jarldom", "sultanate", "polis", "shogunate", "pharaonic_throne", "mining_free_town", "sapa_empire",
            "holy_lordship", "merchant_republic"};
        final WorldState state = world();
        for (int i = 0; i < 60; i++)
        {
            final Nation n = faction(state, "f" + i, govs[i % govs.length]);
            for (int k = 0; k < 3; k++)
            {
                town(state, n, "f" + i + "_" + k, 30 + k * 10, (i % 10) * 400 + k * 120, (i / 10) * 400);
            }
        }
        // Warm up (JIT) for 60 days, then measure 30 days with spread and 30 without.
        for (int d = -60; d <= 0; d++)
        {
            ReligionDay.run(state, C, ON, Map.of(), DAY + d);
        }
        final int days = 30;
        long on = 0;
        long worst = 0;
        int converts = 0;
        for (int d = 1; d <= days; d++)
        {
            final long t0 = System.nanoTime();
            final ReligionDay.Result r = ReligionDay.run(state, C, ON, Map.of(), DAY + d);
            final long t = System.nanoTime() - t0;
            on += t;
            worst = Math.max(worst, t);
            converts += r.converts();
        }
        Spread.settings = SPREAD.withEnabled(false);
        long off = 0;
        for (int d = days + 1; d <= 2 * days; d++)
        {
            final long t0 = System.nanoTime();
            ReligionDay.run(state, C, ON, Map.of(), DAY + d);
            off += System.nanoTime() - t0;
        }
        long pullNs = 0;
        for (int d = 0; d < days; d++)
        {
            final long t0 = System.nanoTime();
            Spread.borderPull(state, C, SPREAD, null);
            pullNs += System.nanoTime() - t0;
        }
        System.out.println(String.format(Locale.ROOT, "[perf] border pull alone: %.3f ms", pullNs / 1e6 / days));
        final double onMs = on / 1e6 / days;
        final double offMs = off / 1e6 / days;
        System.out.println(String.format(Locale.ROOT, "[perf] religion day, 60 factions, 180 towns: %.3f ms with spread, %.3f ms without, worst %.3f ms, %d converts in %d days",
            onMs, offMs, worst / 1e6, converts, days));
        // Design budget 2 ms (sandbox 2026-12-07: 1.07 to 1.35 ms, read from the line above). CI runners vary up to about
        // 2.5x, so the hard limit is 10 ms, a wide margin like the other perf tests (PowerSourcesTest 25 ms for 1.6 ms).
        assertTrue(onMs - offMs < 10.0, "spread costs " + (onMs - offMs) + " ms a day (budget 2 ms, limit 10 ms)");
    }
}
