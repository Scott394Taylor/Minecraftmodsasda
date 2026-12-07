package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Sultanate;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 1 (docs/religion/design.md sections 2.2 and 3): the worked examples of 3.2 and 3.3, the first run's
 * composition (3.4), the state religion following a government, real citizens (children, captives, forgetting), the
 * Stability term in {@code GovStats.target}, the Sultanate reading the real composition, the module switched off, and the
 * save record.
 */
class ReligionTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 200;
    /** Phase 1's rules alone: customs (Phase 2b) are off here and tested in {@link CustomsTest}. */
    private static final Religion.Settings ON = Religion.Settings.defaults().withCustoms(false);

    @AfterEach
    void reset()
    {
        Religion.reset();
        Sultanate.protectedShare = Sultanate.DEFAULT_PROTECTED_SHARE;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int population)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = population;
        s.buildings.add(new BuildingRecord("townhall", 1));
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        return s;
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
        town(state, n, "r_" + id + "0", population);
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
    void devotionWorkedExample()
    {
        // Design 3.2: 30 adherents, one level-2 hut with one clergy worker.
        final double c = Devotion.coverage(1, 2, 30);
        assertEquals(0.533, c, 1e-3);
        final double t = Devotion.target(c, 2, 0, 0);
        assertEquals(44.67, t, 0.01);
        assertEquals(30.73, Devotion.step(30, t, 0.05), 0.01);
        double d = 30;
        for (int i = 0; i < 30; i++)
        {
            d = Devotion.step(d, t, 0.05);
        }
        assertEquals(41.5, d, 0.2, "after 30 days d is about 41.5");
        assertEquals(61, Devotion.target(Devotion.coverage(2, 2, 30), 2, 0, 0), 1e-9, "a second clergy worker: c = 1, T = 61");
        assertEquals(2.0, Devotion.step(0, 100, 0.05), 1e-9, "at most 2 points a day");
        assertEquals(0, Devotion.coverage(0, 3, 30), 1e-9, "no clergy, no coverage");
    }

    @Test
    void stabilityWorkedExamples()
    {
        // Design 3.3.
        assertEquals(-1.25, Religion.stabilityTerm(0.7, Religion.defaultPolicy("sultanate")), 1e-9);
        assertEquals(-7.5, Religion.stabilityTerm(0.6, Religion.defaultPolicy("military_order_state")), 1e-9);
        assertEquals(5.0, Religion.stabilityTerm(1.0, Religion.defaultPolicy("jarldom")), 1e-9);
        assertEquals(-10.0 * 1.25, Religion.stabilityTerm(0.0, Religion.REGISTRATION_BAN), 1e-9, "clamped at -10, then times k");
        assertEquals(0.75, Religion.k(Religion.INCORPORATION), 1e-9);
        assertEquals(Religion.TOLERATION, Religion.defaultPolicy("holy_lordship"), "D-R15: game default");
    }

    @Test
    void compositionScalesToThePopulation()
    {
        final Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("latin_christianity", 70);
        counts.put("utraquism", 30);
        final Map<String, Integer> half = Composition.scale(counts, 47);
        assertEquals(47, Composition.total(half));
        assertEquals(Map.of("latin_christianity", 33, "utraquism", 14), half);
        assertEquals(Map.of("latin_christianity", 1), Composition.scale(counts, 1), "the larger group keeps the last person");
        assertTrue(Composition.scale(counts, 0).isEmpty());
        assertEquals("latin_christianity", Composition.majority(counts));
        assertEquals(Map.of("islam", 70, Religion.OTHER, 30), Composition.split("islam", Religion.OTHER, 0.3, 100));
    }

    @Test
    void theFirstRunGivesEveryFactionItsStateReligion()
    {
        final WorldState state = world();
        final Nation monarchy = faction(state, "m", "monarchy", 100);
        final Nation jarldom = faction(state, "j", "jarldom", 100);
        final Nation mft = faction(state, "k", "mining_free_town", 100);
        final Nation sultanate = faction(state, "s", "sultanate", 100);
        final Nation player = faction(state, "p", "monarchy", 40);
        player.kind = NationKind.PLAYER;
        player.government = null;

        final ReligionDay.Result r = ReligionDay.run(state, C, ON, Map.of(), DAY);
        assertTrue(r.ran());
        assertTrue(r.changes().isEmpty(), "a first assignment is no change");
        assertEquals("latin_christianity", state.religion.state("m").religion);
        assertEquals("norse", state.religion.state("j").religion);
        assertEquals("islam", state.religion.state("s").religion);
        assertEquals("latin_christianity", state.religion.state("p").religion, "design 3.4: religion.playerDefault");
        assertEquals(Map.of("latin_christianity", 70, "utraquism", 30), state.religion.town("r_k0").counts, "D-R11 start share 0.3");
        assertEquals(Map.of("islam", 70, Religion.OTHER, 30), state.religion.town("r_s0").counts, "protectedShare 0.3 as the start");
        assertEquals(Map.of("norse", 100), state.religion.town("r_j0").counts);

        assertEquals(5.0, jarldom.gov.religion.get(ReligionDay.STABILITY), 1e-9, "only Norse: +5");
        assertEquals(-1.875, mft.gov.religion.get(ReligionDay.STABILITY), 1e-9, "0.7 share: -2.5 x 0.75 (toleration)");
        assertEquals(-1.25, sultanate.gov.religion.get(ReligionDay.STABILITY), 1e-9, "0.7 share: -2.5 x 0.5 (protected minority)");
        assertEquals(5.0, monarchy.gov.religion.get(ReligionDay.STABILITY), 1e-9);

        // Devotion starts at 50 and moves 5% of the way to 20 (no clergy before Phase 2a).
        assertEquals(48.5, state.religion.town("r_j0").devotion.get("norse"), 1e-9);
        // The Sultanate's jizya base is now the counted minority.
        assertEquals(30, Religion.minority("r_s0"));
        assertEquals(30, Sultanate.protectedPeople(state.settlement("r_s0")), 1e-9);
        state.settlement("r_s0").population = 50;
        ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        assertEquals(Map.of("islam", 35, Religion.OTHER, 15), state.religion.town("r_s0").counts, "a smaller town keeps its proportions");
        assertEquals(15, Sultanate.protectedPeople(state.settlement("r_s0")), 1e-9);
    }

    @Test
    void theStabilityTermMovesTheTarget()
    {
        final WorldState state = world();
        final Nation mft = faction(state, "k", "mining_free_town", 100);
        final double before = GovStats.target(C, mft, "stability", 50);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        assertEquals(before - 1.875, GovStats.target(C, mft, "stability", 50), 1e-9);
        ReligionDay.run(state, C, new Religion.Settings(true, false, 0.05, 0.3, "latin_christianity", false).withCustoms(false), Map.of(), DAY + 1);
        assertEquals(before, GovStats.target(C, mft, "stability", 50), 1e-9, "religion.stabilityEnabled off");
    }

    @Test
    void aReformMovesTheStateReligionButAChosenOneStays()
    {
        final WorldState state = world();
        final Nation j = faction(state, "j", "jarldom", 20);
        final Nation m = faction(state, "m", "monarchy", 20);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        j.government = "monarchy";
        final ReligionDay.Result r = ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        assertEquals(List.of(new ReligionDay.Change("j", "norse", "latin_christianity")), r.changes());
        assertEquals("latin_christianity", state.religion.state("j").religion);
        assertEquals(Map.of("norse", 20), state.religion.town("r_j0").counts, "people keep their faith (conversion is Phase 3)");
        assertEquals(-10.0 * 0.75, j.gov.religion.get(ReligionDay.STABILITY), 1e-9, "no one follows the new state religion yet");

        final ReligionRecord.State st = state.religion.state("m");
        st.religion = "norse";
        st.chosen = true;
        m.government = "polis";
        assertTrue(ReligionDay.run(state, C, ON, Map.of(), DAY + 2).changes().isEmpty(), "a chosen religion does not follow the government");
        assertEquals("norse", st.religion);
    }

    @Test
    void realCitizensChildrenCaptivesAndForgetting()
    {
        final WorldState state = world();
        final Nation m = faction(state, "m", "monarchy", 0);
        faction(state, "j", "jarldom", 10);
        final List<ReligionDay.Citizen> list = new ArrayList<>();
        list.add(new ReligionDay.Citizen("u1", "Ann", false, "", "", false, null));
        list.add(new ReligionDay.Citizen("u2", "Bob", false, "", "", false, null));
        list.add(new ReligionDay.Citizen("u3", "Cid", false, "", "", true, "j"));
        ReligionDay.run(state, C, ON, Map.of("r_m0", list), DAY);
        assertEquals("latin_christianity", state.religion.faiths.get("u1").tradition);
        assertEquals("norse", state.religion.faiths.get("u3").tradition, "a captive keeps the home faction's religion");
        assertEquals(Map.of("latin_christianity", 2), state.religion.town("r_m0").counts, "captives are not counted");
        assertEquals(2, state.religion.town("r_m0").people);
        assertEquals(5.0, m.gov.religion.get(ReligionDay.STABILITY), 1e-9);

        // A child of a Norse convert takes the parent's religion at the parent's devotion - 10.
        state.religion.faiths.get("u2").tradition = "norse";
        state.religion.faiths.get("u2").devotion = 60;
        list.add(new ReligionDay.Citizen("u4", "Dag", true, "Bob", "Ann", false, null));
        ReligionDay.run(state, C, ON, Map.of("r_m0", list), DAY + 1);
        final ReligionRecord.Faith child = state.religion.faiths.get("u4");
        assertEquals("norse", child.tradition);
        assertEquals(Devotion.step(50, 20, 0.05), child.devotion, 1e-9, "60 - 10, then one day's step");
        assertEquals(1.0 / 3, state.religion.state("m").share, 1e-9, "Ann of Ann, Bob and Dag; the captive is not counted");

        // Unseen for more than 30 days: forgotten.
        ReligionDay.run(state, C, ON, Map.of("r_m0", List.of()), DAY + 1 + ReligionDay.FORGET_DAYS + 1);
        assertTrue(state.religion.faiths.isEmpty());
    }

    @Test
    void miningFreeTownCitizensSplitByAStableShare()
    {
        final WorldState state = world();
        faction(state, "k", "mining_free_town", 0);
        final List<ReligionDay.Citizen> list = new ArrayList<>();
        for (int i = 0; i < 1000; i++)
        {
            list.add(new ReligionDay.Citizen(new java.util.UUID(7L * i + 1, 31L * i + 3).toString(), "c" + i, false, "", "", false, null));
        }
        ReligionDay.run(state, C, ON, Map.of("r_k0", list), DAY);
        final int utraquists = state.religion.town("r_k0").counts.getOrDefault("utraquism", 0);
        assertTrue(utraquists > 250 && utraquists < 350, "about 30%: " + utraquists);
        final Map<String, Integer> again = new LinkedHashMap<>(state.religion.town("r_k0").counts);
        state.religion.faiths.clear();
        ReligionDay.run(state, C, ON, Map.of("r_k0", list), DAY + 1);
        assertEquals(again, state.religion.town("r_k0").counts, "the split never changes between runs");
    }

    @Test
    void switchedOffTheTermGoesAndTheSultanateFallsBack()
    {
        final WorldState state = world();
        final Nation s = faction(state, "s", "sultanate", 100);
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        state.religion.town("r_s0").counts.put(Religion.OTHER, 10);
        state.religion.town("r_s0").counts.put("islam", 90);
        ReligionDay.run(state, C, ON, Map.of(), DAY + 1);
        assertEquals(10, Sultanate.protectedPeople(state.settlement("r_s0")), 1e-9);
        final Religion.Settings off = ON.withEnabled(false);
        Religion.settings = off;
        assertFalse(ReligionDay.run(state, C, off, Map.of(), DAY + 2).ran());
        assertNull(s.gov.religion.get(ReligionDay.STABILITY));
        assertEquals(-1, Religion.minority("r_s0"));
        assertEquals(30, Sultanate.protectedPeople(state.settlement("r_s0")), 1e-9, "the stand-in share again");
        assertNotNull(state.religion.town("r_s0"), "the record is kept");
    }

    @Test
    void theRecordSavesAndAnOldSaveGetsAnEmptyOne()
    {
        final WorldState state = world();
        faction(state, "k", "mining_free_town", 100);
        ReligionDay.run(state, C, ON, Map.of("r_k0", List.of(new ReligionDay.Citizen("u1", "Ann", false, "", "", false, null))), DAY);
        final List<String> warnings = new ArrayList<>();
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), warnings::add);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(DAY, back.religion.day);
        assertEquals("latin_christianity", back.religion.state("k").religion);
        assertEquals(state.religion.faiths.get("u1").tradition, back.religion.faiths.get("u1").tradition);
        assertEquals(state.religion.town("r_k0").counts, back.religion.town("r_k0").counts);
        assertEquals(state.nations.get("k").gov.religion, back.nations.get("k").gov.religion);

        final String old = WorldStateJson.write(world()).replaceAll(",\\s*\"religion\"\\s*:\\s*\\{[^{}]*(\\{[^{}]*\\}[^{}]*)*\\}", "");
        assertFalse(old.contains("\"religion\""), old);
        final WorldState loaded = WorldStateJson.read(old, warnings::add);
        assertNotNull(loaded.religion);
        assertEquals(-1, loaded.religion.day);
        assertEquals(ReligionRecord.VERSION, loaded.religion.version);
    }
}
