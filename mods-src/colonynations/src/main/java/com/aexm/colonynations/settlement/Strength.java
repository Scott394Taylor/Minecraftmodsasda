package com.aexm.colonynations.settlement;

import com.aexm.colonynations.util.MathUtil;

import java.util.Locale;

/**
 * How strong a town is (Scott, 2026-12-05: "strength scaling with average building tier and population size").
 * <pre>
 *   averageLevel = total building levels / number of buildings
 *   strength     = round(population x (0.5 + 0.5 x averageLevel))
 *   skillTarget  = clamp(round(4 + 5 x averageLevel + strength / 20), 5, 40)
 * </pre>
 * Strength sets the skill level citizens of a real AI colony are trained to, the size and reward of quests, and is
 * shown when you talk to the town. Worked examples (StrengthTest): hamlet, 3 people, all level 1: strength 3 (Weak),
 * skills 9; village, 10 people, average level 2: 15 (Modest), skills 15; town, 25 people, average 3: 50 (Strong),
 * skills 22; city, 50 people, average 4: 125 (Mighty), skills 30.
 */
public final class Strength
{
    public enum Rank
    {
        WEAK(0),
        MODEST(10),
        STRONG(30),
        MIGHTY(70);

        public final int min;

        Rank(final int min)
        {
            this.min = min;
        }

        public String translationKey()
        {
            return "colonynations.strength." + name().toLowerCase(Locale.ROOT);
        }
    }

    private Strength()
    {
    }

    public static double averageLevel(final Settlement s)
    {
        return s.buildings.isEmpty() ? 0 : (double) s.totalLevels() / s.buildings.size();
    }

    public static int of(final Settlement s)
    {
        return (int) Math.round(Math.max(0, s.population) * (0.5 + 0.5 * averageLevel(s)));
    }

    public static Rank rank(final int strength)
    {
        Rank out = Rank.WEAK;
        for (final Rank r : Rank.values())
        {
            if (strength >= r.min)
            {
                out = r;
            }
        }
        return out;
    }

    public static int skillTarget(final Settlement s)
    {
        return (int) MathUtil.clamp(Math.round(4 + 5 * averageLevel(s) + of(s) / 20.0), 5, 40);
    }
}
