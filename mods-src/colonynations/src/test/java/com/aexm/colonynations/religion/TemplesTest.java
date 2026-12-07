package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Sultanate;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 2a (docs/religion/design.md sections 3.2, 4.1 and 4.3): clergy per temple level, the pack and path of each
 * form's blueprint, every blueprint present in the jar's packs, and the temples' coverage in the daily run for simulated
 * towns (building records) and real colonies (temples read by the server).
 */
class TemplesTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 300;
    private static final Religion.Settings ON = Religion.Settings.defaults();

    @AfterEach
    void reset()
    {
        Religion.reset();
        Sultanate.protectedShare = Sultanate.DEFAULT_PROTECTED_SHARE;
    }

    @Test
    void clergyPerLevelAndBlueprintPaths()
    {
        assertEquals(List.of(0, 1, 1, 2, 2, 3, 3), List.of(Temples.workers(0), Temples.workers(1), Temples.workers(2), Temples.workers(3),
            Temples.workers(4), Temples.workers(5), Temples.workers(6)), "design 4.1: 1, 1, 2, 2, 3");
        final Temples.Blueprint own = Temples.blueprint("parish_church", "northfolk", 3);
        assertEquals("Colony Nations Temples: Northfolk", own.pack());
        assertEquals("religion/parishchurch/cn_temple3.blueprint", own.path());
        final Temples.Blueprint home = Temples.blueprint("mosque", "valeborn", 1);
        assertEquals("sunreach", home.theme(), "a culture whose pack lacks the form uses the form's home theme");
        assertEquals("religion/mosque/cn_temple1.blueprint", home.path());
        assertEquals("religion/temenos/cn_temple5.blueprint", Temples.path("temenos", 9), "levels are capped at 5");
        assertNull(Temples.blueprint("no_such_form", "valeborn", 1));
    }

    @Test
    void everyTraditionsFormHasFiveBlueprintsInEachOfItsPacks()
    {
        int files = 0;
        for (final TraditionDef t : C.traditions.values())
        {
            assertTrue(Temples.FORM_THEMES.containsKey(t.buildingForm), t.id + ": form " + t.buildingForm + " has no pack");
        }
        for (final Map.Entry<String, List<String>> e : Temples.FORM_THEMES.entrySet())
        {
            for (final String theme : e.getValue())
            {
                assertTrue(C.cultures.containsKey(theme), theme + " is not a culture");
                final Path pack = Path.of("src/main/resources/blueprints/colonynations/temples_" + theme);
                assertTrue(Files.isRegularFile(pack.resolve("pack.json")), pack + "/pack.json");
                for (int l = 1; l <= Temples.MAX_LEVEL; l++)
                {
                    final Path bp = pack.resolve(Temples.path(e.getKey(), l));
                    assertTrue(Files.isRegularFile(bp), "missing " + bp);
                    files++;
                }
            }
        }
        assertEquals(55, files, "design 4.3: 11 form-and-theme pairs x 5 levels");
    }

    @Test
    void templesRaiseTheStateReligionsDevotion()
    {
        // Design 3.2's worked example: 30 adherents, one level-2 temple with one clergy worker: T = 44.67.
        assertEquals(44.67, Devotion.target(Devotion.coverage(Devotion.capacity(1, 2), 30), 2, 0, 0), 0.01);

        final WorldState state = new WorldState();
        state.day = DAY;
        final Nation n = faction(state, "t", "monarchy");
        final Settlement sim = town(state, n, "r_t0", 30);
        n.capital = sim.id;
        sim.buildings.add(new BuildingRecord(Temples.TYPE, 2));
        final Settlement real = town(state, n, "r_t1", 0);

        ReligionDay.run(state, C, ON, Map.of(), DAY);
        final double target = Devotion.target(Devotion.coverage(Devotion.capacity(Temples.workers(2), 2), 30), 2, 0, 0);
        assertEquals(Devotion.step(Devotion.START, target, ON.devotionRate()), state.religion.town(sim.id).devotion.get("latin_christianity"), 1e-9,
            "a simulated town staffs its recorded temple fully");

        // A real colony: the server's temple list wins over building records; unstaffed temples give no coverage.
        final List<ReligionDay.Citizen> people = new ArrayList<>();
        for (int i = 0; i < 4; i++)
        {
            people.add(new ReligionDay.Citizen("c" + i, "P" + i, false, "", "", false, null));
        }
        real.buildings.add(new BuildingRecord(Temples.TYPE, 5));
        ReligionDay.run(state, C, ON, Map.of(real.id, people), Map.of(real.id, List.of(new ReligionDay.Temple(1, 0))), DAY + 1);
        final double unstaffed = Devotion.target(0, 1, 0, 0);
        assertEquals(Devotion.step(Devotion.START, unstaffed, ON.devotionRate()), state.religion.faiths.get("c0").devotion, 1e-9,
            "no clergy: c = 0, only the level counts");
        final double before = state.religion.faiths.get("c0").devotion;
        ReligionDay.run(state, C, ON, Map.of(real.id, people), Map.of(real.id, List.of(new ReligionDay.Temple(1, 1), new ReligionDay.Temple(3, 2))),
            DAY + 2);
        final double cap = Devotion.capacity(1, 1) + Devotion.capacity(2, 3);
        final double staffed = Devotion.target(Devotion.coverage(cap, 4), 3, 0, 0);
        assertEquals(64, staffed, 1e-9, "two temples: c = 1, L = 3, T = 20 + 35 + 9");
        assertEquals(Devotion.step(before, staffed, ON.devotionRate()), state.religion.faiths.get("c0").devotion, 1e-9);
    }

    @Test
    void minoritiesGetNoCoverageFromTheStateTemple()
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        final Nation n = faction(state, "m", "mining_free_town");
        final Settlement s = town(state, n, "r_m0", 20);
        n.capital = s.id;
        s.buildings.add(new BuildingRecord(Temples.TYPE, 3));
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        final ReligionRecord.Town t = state.religion.town(s.id);
        assertEquals(Map.of("latin_christianity", 14, "utraquism", 6), t.counts);
        assertEquals(Devotion.step(Devotion.START, Devotion.target(0, 0, 0, 0), ON.devotionRate()), t.devotion.get("utraquism"), 1e-9,
            "a minority without its own clergy keeps c = 0, L = 0 (design 3.2)");
        final double latin = Devotion.target(Devotion.coverage(Devotion.capacity(2, 3), 14), 3, 0, 0);
        assertEquals(Devotion.step(Devotion.START, latin, ON.devotionRate()), t.devotion.get("latin_christianity"), 1e-9);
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
}
