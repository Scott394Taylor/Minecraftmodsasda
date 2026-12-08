package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.data.WallStyleDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallPlannerTest;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Outposts Phase 5b part 2 (docs/outposts/design.md 12.2, D-O105): wall styles keyed by government for sunreach and
 * jadecourt, their level names and materials, and the style a standing wall keeps.
 */
class WallStylesTest
{
    private static final Content C = TestContent.get();

    private static Nation faction(final String culture, final String government)
    {
        final Nation n = new Nation();
        n.id = "f1";
        n.name = "f1";
        n.kind = NationKind.AI;
        n.culture = culture;
        n.government = government;
        return n;
    }

    private static OutpostRecord record()
    {
        final OutpostRecord r = new OutpostRecord();
        final WallPlanner w = new WallPlanner(WallPlannerTest.example());
        w.run();
        r.wall = w.plan(0, 0, 5, WallPlannerTest.bearing(200), 8);
        return r;
    }

    @Test
    void eachGovernmentOfSunreachAndJadecourtWithASourceHasItsOwnStyle()
    {
        final Map<String, List<String>> want = Map.of(
            "polis", List.of("basis-outposts O25"),
            "sultanate", List.of("basis-outposts O26"),
            "shogunate", List.of("basis-outposts O15", "basis-outposts O17"),
            "holy_lordship", List.of("basis-outposts O29"),
            "sapa_empire", List.of("basis-outposts O6"));
        for (final Map.Entry<String, List<String>> e : want.entrySet())
        {
            final String culture = C.cultures.get("sunreach").governments.containsKey(e.getKey()) ? "sunreach" : "jadecourt";
            final WallStyleDef d = C.wallStyle(culture, e.getKey());
            assertEquals(e.getKey(), d.id, culture + " " + e.getKey());
            assertEquals(e.getKey(), d.government);
            assertEquals(e.getValue(), d.basis, e.getKey() + " cites Historical Basis section 18");
        }
        assertEquals("generic", C.wallStyle("sunreach", "pharaonic_throne").id, "wall material UNVERIFIED (O21): generic, labeled");
        assertEquals("generic", C.wallStyle("sunreach", "merchant_republic").id, "sunreach has no culture style");
        assertEquals("valeborn", C.wallStyle("valeborn", "merchant_republic").id);
        assertEquals("polis", C.wallStyle("valeborn", "polis").id, "the government's style wins over the culture's (D-O13)");
    }

    @Test
    void aLevelWhoseBlocksAreNoPalisadeHasItsOwnName()
    {
        final WallStyleDef polis = C.wallStyles.get("polis");
        assertEquals("colonynations.wall_style.polis.level.palisade", WallStyleDef.levelKey(polis, 1), "a rubble enclosure");
        assertEquals("colonynations.wall_style.polis.level.towers", WallStyleDef.levelKey(polis, 7), "above 3 is towers");
        assertEquals("colonynations.wall.level.palisade", WallStyleDef.levelKey(C.wallStyles.get("holy_lordship"), 1));
        assertEquals("colonynations.wall_style.holy_lordship.level.stone", WallStyleDef.levelKey(C.wallStyles.get("holy_lordship"), 2));
        assertEquals("colonynations.wall.level.stone", WallStyleDef.levelKey(C.wallStyles.get("valeborn"), 2));
        assertEquals("colonynations.wall.level.none", WallStyleDef.levelKey(polis, 0));
        assertEquals("colonynations.wall.level.stone", WallStyleDef.levelKey(null, 2));
    }

    @Test
    void aPalankaCostsWoodAndARubbleEnclosureStone()
    {
        final OutpostRulesDef rules = C.outpostRules();
        final WallStyleDef sultanate = C.wallStyles.get("sultanate");
        for (int level = 1; level <= 3; level++)
        {
            assertEquals(java.util.Set.of("wood"), sultanate.level(level).materials.keySet(), "palanka level " + level);
        }
        final WallPlan p = record().wall;
        final Map<String, Double> stock = new HashMap<>(Map.of("wood", 100.0));
        assertEquals(2, WallBuild.simulateDay(p, 1, rules, sultanate, stock), "wood alone builds a palanka");
        final WallPlan q = record().wall;
        final Map<String, Double> wood = new HashMap<>(Map.of("wood", 100.0));
        assertEquals(0, WallBuild.simulateDay(q, 1, rules, C.wallStyles.get("polis"), wood), "a rubble enclosure needs stone");
        final Map<String, Double> stone = new HashMap<>(Map.of("stone", 100.0));
        assertEquals(2, WallBuild.simulateDay(q, 1, rules, C.wallStyles.get("polis"), stone));
        assertEquals(88.0, stone.get("stone"), 1e-9, "6 stone a piece");
    }

    @Test
    void aStandingWallKeepsItsStyleAfterAReformOrACapture()
    {
        final Nation n = faction("sunreach", "polis");
        final OutpostRecord r = record();
        assertEquals("polis", WallDay.pin(C, n, r).id);
        assertNull(r.wallStyle, "no wall and nothing raised");
        n.government = "monarchy";
        assertEquals("generic", WallDay.pin(C, n, r).id, "nothing pinned: the faction's style now");
        n.government = "polis";
        r.wallTarget = 1;
        assertEquals("polis", WallDay.pin(C, n, r).id, "a level is started");
        assertEquals("polis", r.wallStyle);
        n.government = "monarchy";
        assertEquals("polis", WallDay.pin(C, n, r).id, "a reform before the first piece keeps the started style");
        WallBuild.markBuilt(r.wall, r.wall.gates.get(0), 1);
        assertEquals("polis", WallDay.pin(C, n, r).id, "a reform keeps the standing wall's style");
        final Nation captor = faction("jadecourt", "shogunate");
        r.wallTarget = 0; // Fates.taken lowers the target to the finished level
        assertEquals("polis", WallDay.pin(C, captor, r).id, "so does a new owner");
        for (final WallPlan.Cell c : r.wall.loop)
        {
            c.built = 0;
        }
        assertEquals("shogunate", WallDay.pin(C, captor, r).id, "no piece left and nothing raised: the owner's style");
        assertNull(r.wallStyle);
        assertEquals(1, r.version, "the record format is unchanged (design 2.3)");
    }

    @Test
    void aWallFromAnOlderSaveKeepsItsCulturesStyle()
    {
        final Nation n = faction("sunreach", "sultanate");
        final OutpostRecord r = record();
        WallBuild.markBuilt(r.wall, r.wall.gates.get(0), 1);
        assertNull(r.wallStyle, "saved before Phase 5b part 2");
        assertEquals("generic", WallDay.pin(C, n, r).id, "built before government styles: sunreach had the generic one");
        assertEquals("generic", r.wallStyle);
        final OutpostRecord fresh = record();
        fresh.wallTarget = 1;
        assertEquals("sultanate", WallDay.pin(C, n, fresh).id, "nothing stood: the new lookup when the level starts");
        WallBuild.markBuilt(fresh.wall, fresh.wall.gates.get(0), 1);
        assertEquals("sultanate", WallDay.pin(C, n, fresh).id);
    }

    @Test
    void everyGovernmentStyleHasItsBlueprintsInThePack() throws Exception
    {
        final Path pack = Path.of("src/main/resources/blueprints/colonynations/walls");
        for (final String id : List.of("polis", "sultanate", "shogunate", "holy_lordship", "sapa_empire"))
        {
            final WallStyleDef d = C.wallStyles.get(id);
            for (final WallStyleDef.Level l : d.levels)
            {
                for (final String path : l.segments.values())
                {
                    assertTrue(Files.isRegularFile(pack.resolve(path)), id + " " + path);
                }
            }
        }
        assertTrue(Files.readString(pack.resolve("pack.json")).contains("sapa_empire"));
    }
}
