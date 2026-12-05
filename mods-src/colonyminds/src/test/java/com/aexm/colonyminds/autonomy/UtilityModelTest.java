package com.aexm.colonyminds.autonomy;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UtilityModelTest
{
    private static UtilityModel.Inputs inputs(final double social, final Map<Activity, Double> distances)
    {
        final Map<Need, Double> needs = new EnumMap<>(Need.class);
        needs.put(Need.SOCIAL, social);
        needs.put(Need.LEISURE, 0.4);
        needs.put(Need.DUTY, 0.5);
        final Map<Trait, Float> traits = new EnumMap<>(Trait.class);
        traits.put(Trait.SOCIABLE, 0.8f);
        return new UtilityModel.Inputs(needs, traits, 60, distances);
    }

    private static Map<Activity, Double> allAt(final double d)
    {
        final Map<Activity, Double> m = new EnumMap<>(Activity.class);
        for (final Activity a : Activity.values())
        {
            if (a != Activity.DEFER)
            {
                m.put(a, d);
            }
        }
        return m;
    }

    @Test
    void probabilitiesSumToOne()
    {
        final Map<Activity, Double> p = UtilityModel.probabilities(inputs(0.7, allAt(30)), 0.15);
        assertEquals(1.0, p.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
    }

    @Test
    void unavailableActivitiesAreNeverChosenAndDeferAlwaysIs()
    {
        final UtilityModel.Inputs in = inputs(0.7, Map.of());
        final Map<Activity, Double> p = UtilityModel.probabilities(in, 0.15);
        assertEquals(1.0, p.get(Activity.DEFER), 1e-9);
        final Random r = new Random(1);
        for (int i = 0; i < 100; i++)
        {
            assertEquals(Activity.DEFER, UtilityModel.choose(in, 0.15, r));
        }
    }

    @Test
    void lonelierCitizensVisitFriendsMore()
    {
        final double low = UtilityModel.probabilities(inputs(0.1, allAt(30)), 0.15).get(Activity.VISIT_FRIEND);
        final double high = UtilityModel.probabilities(inputs(0.9, allAt(30)), 0.15).get(Activity.VISIT_FRIEND);
        assertTrue(high > low, "P(visit) should rise with the social need");
    }

    @Test
    void distanceLowersUtility()
    {
        final double near = UtilityModel.utility(Activity.VISIT_FRIEND, inputs(0.7, allAt(10)));
        final double far = UtilityModel.utility(Activity.VISIT_FRIEND, inputs(0.7, allAt(110)));
        assertEquals(UtilityModel.DISTANCE_COST * 100, near - far, 1e-9);
    }

    @Test
    void lowerTemperatureIsGreedier()
    {
        final UtilityModel.Inputs in = inputs(0.7, allAt(30));
        final double warm = max(UtilityModel.probabilities(in, 0.5));
        final double cold = max(UtilityModel.probabilities(in, 0.05));
        assertTrue(cold > warm);
    }

    private static double max(final Map<Activity, Double> p)
    {
        return p.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
    }
}
