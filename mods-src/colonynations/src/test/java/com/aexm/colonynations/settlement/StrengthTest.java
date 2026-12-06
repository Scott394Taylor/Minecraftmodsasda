package com.aexm.colonynations.settlement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Worked examples of docs/10-player-relations.md section 2 (strength = population x (0.5 + 0.5 x average level)). */
class StrengthTest
{
    private static Settlement town(final int population, final int... levels)
    {
        final Settlement s = new Settlement();
        s.population = population;
        for (final int level : levels)
        {
            s.buildings.add(new BuildingRecord("residence", level));
        }
        return s;
    }

    @Test
    void workedExamples()
    {
        final Settlement hamlet = town(3, 1, 1, 1);
        assertEquals(3, Strength.of(hamlet));
        assertEquals(Strength.Rank.WEAK, Strength.rank(Strength.of(hamlet)));
        assertEquals(9, Strength.skillTarget(hamlet));

        final Settlement village = town(10, 1, 2, 3, 2);
        assertEquals(2.0, Strength.averageLevel(village), 1e-9);
        assertEquals(15, Strength.of(village));
        assertEquals(Strength.Rank.MODEST, Strength.rank(15));
        assertEquals(15, Strength.skillTarget(village));

        final Settlement big = town(25, 3, 3, 3);
        assertEquals(50, Strength.of(big));
        assertEquals(Strength.Rank.STRONG, Strength.rank(50));
        assertEquals(22, Strength.skillTarget(big));

        final Settlement city = town(50, 4, 4, 4, 4);
        assertEquals(125, Strength.of(city));
        assertEquals(Strength.Rank.MIGHTY, Strength.rank(125));
        assertEquals(30, Strength.skillTarget(city));
    }

    @Test
    void emptyTownIsWeakAndSkillsHaveAFloor()
    {
        final Settlement none = town(0);
        assertEquals(0, Strength.of(none));
        assertEquals(5, Strength.skillTarget(none));
        assertEquals(40, Strength.skillTarget(town(400, 5, 5, 5)));
    }
}
