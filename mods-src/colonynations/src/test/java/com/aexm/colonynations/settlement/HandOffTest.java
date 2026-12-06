package com.aexm.colonynations.settlement;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Hand-off integrity (deliverable 7): abstract -> real -> abstract loses nothing. */
class HandOffTest
{
    /** Stands in for the Materializer: places each step at a grid offset and reports the real colony back. */
    static HandOff.RealSnapshot applyToFakeWorld(final Settlement s, final HandOff.RealSnapshot before, final List<HandOff.Step> steps)
    {
        final List<HandOff.RealBuilding> real = new ArrayList<>(before.buildings());
        int slot = real.size();
        for (final HandOff.Step step : steps)
        {
            final BuildingRecord b = s.buildings.get(step.index());
            if (step.action() == HandOff.Action.PLACE)
            {
                b.dx = (slot % 4) * 24;
                b.dz = (slot / 4) * 24;
                b.placed = true;
                slot++;
                real.add(new HandOff.RealBuilding(b.type, step.toLevel(), b.dx, b.dz));
            }
            else
            {
                real.replaceAll(r -> r.dx() == b.dx && r.dz() == b.dz ? new HandOff.RealBuilding(r.type(), step.toLevel(), r.dx(), r.dz()) : r);
            }
        }
        return new HandOff.RealSnapshot(s.population, real);
    }

    static Settlement sample()
    {
        final Settlement s = new Settlement();
        s.population = 9;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.buildings.add(new BuildingRecord("residence", 2));
        s.buildings.add(new BuildingRecord("residence", 1));
        s.buildings.add(new BuildingRecord("farmer", 2));
        s.buildings.add(new BuildingRecord("lumberjack", 1));
        return s;
    }

    static List<String> signature(final Settlement s)
    {
        return s.buildings.stream().map(b -> b.type + ":" + b.level).sorted().toList();
    }

    @Test
    void roundTripLosesNothing()
    {
        final Settlement s = sample();
        final List<String> before = signature(s);
        final HandOff.RealSnapshot empty = new HandOff.RealSnapshot(0, List.of());
        final List<HandOff.Step> steps = HandOff.plan(s, empty);
        assertEquals(5, steps.size());
        assertTrue(steps.stream().allMatch(st -> st.action() == HandOff.Action.PLACE));

        final HandOff.RealSnapshot real = applyToFakeWorld(s, empty, steps);
        HandOff.sync(s, real);
        assertEquals(before, signature(s));
        assertEquals(9, s.population);
        assertTrue(HandOff.plan(s, real).isEmpty(), "nothing left to do after a round trip");
    }

    @Test
    void abstractGrowthBecomesUpgradesAndNewBuildings()
    {
        final Settlement s = sample();
        HandOff.RealSnapshot real = applyToFakeWorld(s, new HandOff.RealSnapshot(0, List.of()), HandOff.plan(s, new HandOff.RealSnapshot(0, List.of())));
        HandOff.sync(s, real);
        s.buildings.get(0).level = 3;
        s.buildings.add(new BuildingRecord("guardtower", 1));
        final List<HandOff.Step> steps = HandOff.plan(s, real);
        assertEquals(2, steps.size());
        assertEquals(HandOff.Action.UPGRADE, steps.get(0).action());
        assertEquals(2, steps.get(0).fromLevel());
        assertEquals(HandOff.Action.PLACE, steps.get(1).action());
        real = applyToFakeWorld(s, real, steps);
        HandOff.sync(s, real);
        assertTrue(HandOff.plan(s, real).isEmpty());
    }

    @Test
    void realColonyWinsWhenABuildingWasRemoved()
    {
        final Settlement s = sample();
        HandOff.RealSnapshot real = applyToFakeWorld(s, new HandOff.RealSnapshot(0, List.of()), HandOff.plan(s, new HandOff.RealSnapshot(0, List.of())));
        final List<HandOff.RealBuilding> fewer = new ArrayList<>(real.buildings());
        fewer.removeIf(b -> b.type().equals("lumberjack"));
        HandOff.sync(s, new HandOff.RealSnapshot(7, fewer));
        assertEquals(4, s.buildings.size());
        assertEquals(7, s.population);
    }

    @Test
    void syncBuildingsKeepsUnplacedRecords()
    {
        final Settlement s = sample();
        s.buildings.get(0).placed = true;
        s.buildings.get(1).placed = true;
        final HandOff.RealSnapshot real = new HandOff.RealSnapshot(4, List.of(new HandOff.RealBuilding("townhall", 3, 0, 0),
            new HandOff.RealBuilding("residence", 2, 20, 0)));
        HandOff.syncBuildings(s, real);
        assertEquals(9, s.population, "population is not copied by syncBuildings");
        assertEquals(List.of("farmer:2", "lumberjack:1", "residence:1", "residence:2", "townhall:3"), signature(s));
        assertEquals(2, s.buildings.stream().filter(b -> b.placed).count());
    }

    @Test
    void wakeStepsAreOrderedTownHallFirst()
    {
        final List<HandOff.Step> steps = List.of(
            new HandOff.Step(HandOff.Action.PLACE, 5, "residence", 0, 1),
            new HandOff.Step(HandOff.Action.UPGRADE, 3, "farmer", 1, 2),
            new HandOff.Step(HandOff.Action.UPGRADE, 0, "townhall", 1, 2),
            new HandOff.Step(HandOff.Action.PLACE, 4, "bakery", 0, 1));
        final List<HandOff.Step> o = HandOff.ordered(steps);
        assertEquals("townhall", o.get(0).type());
        assertEquals("farmer", o.get(1).type());
        assertEquals("bakery", o.get(2).type());
        assertEquals("residence", o.get(3).type());
    }

    @Test
    void upgradedBlueprintPathKeepsTheVariant()
    {
        assertEquals("fundamentals/townhall3.blueprint", HandOff.upgradedPath("fundamentals/townhall1.blueprint", 3));
        assertEquals("craftsmanship/storage/warehouse2.blueprint", HandOff.upgradedPath("craftsmanship/storage/warehouse1.blueprint", 2));
        assertEquals("residence10/residence2.blueprint", HandOff.upgradedPath("residence10/residence1.blueprint", 2));
        assertNull(HandOff.upgradedPath("decorations/well.blueprint", 2));
        assertNull(HandOff.upgradedPath(null, 2));
    }
}

