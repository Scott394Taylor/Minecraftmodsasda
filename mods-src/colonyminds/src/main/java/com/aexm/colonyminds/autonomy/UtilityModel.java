package com.aexm.colonyminds.autonomy;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

/**
 * The leisure utility model (docs/03-workstream-b-autonomy.md, B2). Pure Java.
 *
 * <pre>
 * U(a) = Σ_k W[a][k]·need_k + Σ_t B[a][t]·intensity_t + R(a) − 0.004·distance(a)
 * P(a) = exp(U(a)/τ) / Σ_b exp(U(b)/τ)
 * </pre>
 */
public final class UtilityModel
{
    public static final double DISTANCE_COST = 0.004;
    public static final double DEFER_BASE = 0.35;

    private static final Map<Activity, Map<Need, Double>> W = new EnumMap<>(Activity.class);
    private static final Map<Activity, Map<Trait, Double>> B = new EnumMap<>(Activity.class);

    static
    {
        w(Activity.VISIT_FRIEND, Need.SOCIAL, 0.9, Need.LEISURE, 0.3, Need.DUTY, -0.2);
        w(Activity.GATHER_AT_LEISURE, Need.SOCIAL, 0.6, Need.LEISURE, 0.5, Need.DUTY, -0.2);
        w(Activity.STUDY, Need.LEISURE, 0.4, Need.DUTY, 0.1);
        w(Activity.REST_AT_HOME, Need.LEISURE, 0.3, Need.SAFETY, 0.8);
        w(Activity.STROLL_SAFE, Need.SOCIAL, 0.1, Need.LEISURE, 0.5, Need.SAFETY, -0.3);
        w(Activity.DEFER, Need.DUTY, 0.4);

        b(Activity.VISIT_FRIEND, Trait.SOCIABLE, 0.2);
        b(Activity.GATHER_AT_LEISURE, Trait.SOCIABLE, 0.2);
        b(Activity.REST_AT_HOME, Trait.RESERVED, 0.2);
        b(Activity.STROLL_SAFE, Trait.RESERVED, 0.2);
        b(Activity.STUDY, Trait.CURIOUS, 0.3);
        b(Activity.REST_AT_HOME, Trait.CAUTIOUS, 0.2);
        b(Activity.REST_AT_HOME, Trait.LAZY, 0.15);
    }

    private UtilityModel()
    {
    }

    /**
     * Inputs for one decision.
     *
     * @param needs            need levels 0..1
     * @param traits           trait intensities 0.5..1
     * @param bestFriendAffinity affinity (−100..100) of the best idle friend in range, or 0
     * @param distances        blocks to each activity's target; missing = activity unavailable (except DEFER)
     */
    public record Inputs(Map<Need, Double> needs, Map<Trait, Float> traits, double bestFriendAffinity, Map<Activity, Double> distances)
    {
    }

    /** Deterministic part of U(a) (no noise). Returns NEGATIVE_INFINITY for unavailable activities. */
    public static double utility(final Activity a, final Inputs in)
    {
        if (a != Activity.DEFER && !in.distances().containsKey(a))
        {
            return Double.NEGATIVE_INFINITY;
        }
        double u = a == Activity.DEFER ? DEFER_BASE : 0;
        for (final Map.Entry<Need, Double> e : W.getOrDefault(a, Map.of()).entrySet())
        {
            u += e.getValue() * in.needs().getOrDefault(e.getKey(), 0.0);
        }
        for (final Map.Entry<Trait, Double> e : B.getOrDefault(a, Map.of()).entrySet())
        {
            u += e.getValue() * in.traits().getOrDefault(e.getKey(), 0f);
        }
        if (a == Activity.VISIT_FRIEND)
        {
            u += 0.3 * in.bestFriendAffinity() / 100.0;
        }
        if (a != Activity.DEFER)
        {
            u -= DISTANCE_COST * in.distances().get(a);
        }
        return u;
    }

    /** Softmax probabilities with temperature τ. */
    public static Map<Activity, Double> probabilities(final Inputs in, final double temperature)
    {
        final Map<Activity, Double> u = new EnumMap<>(Activity.class);
        double max = Double.NEGATIVE_INFINITY;
        for (final Activity a : Activity.values())
        {
            final double v = utility(a, in);
            u.put(a, v);
            max = Math.max(max, v);
        }
        double z = 0;
        final Map<Activity, Double> p = new EnumMap<>(Activity.class);
        for (final Map.Entry<Activity, Double> e : u.entrySet())
        {
            final double ex = Double.isInfinite(e.getValue()) ? 0 : Math.exp((e.getValue() - max) / temperature);
            p.put(e.getKey(), ex);
            z += ex;
        }
        for (final Activity a : Activity.values())
        {
            p.put(a, p.get(a) / z);
        }
        return p;
    }

    /** Samples an activity from the softmax distribution. */
    public static Activity choose(final Inputs in, final double temperature, final Random random)
    {
        final Map<Activity, Double> p = probabilities(in, temperature);
        double r = random.nextDouble();
        for (final Map.Entry<Activity, Double> e : p.entrySet())
        {
            r -= e.getValue();
            if (r <= 0)
            {
                return e.getKey();
            }
        }
        return Activity.DEFER;
    }

    private static void w(final Activity a, final Object... pairs)
    {
        final Map<Need, Double> m = W.computeIfAbsent(a, k -> new EnumMap<>(Need.class));
        for (int i = 0; i < pairs.length; i += 2)
        {
            m.put((Need) pairs[i], (Double) pairs[i + 1]);
        }
    }

    private static void b(final Activity a, final Trait t, final double v)
    {
        B.computeIfAbsent(a, k -> new EnumMap<>(Trait.class)).put(t, v);
    }
}
