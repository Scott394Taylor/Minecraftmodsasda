package com.aexm.colonyfreight.dispatch;

/**
 * What the Dispatcher's skills buy (spec B1, docs/03 section 1). MineColonies skills are levels 1..99;
 * the Dispatcher uses Intelligence (planning) and Adaptability (juggling many couriers).
 * <pre>
 *   q              = (intelligence + adaptability) / 2
 *   intervalTicks  = clamp(round(200 - 1.8 * q), 20, 200)
 *   managed        = 2 + floor(q / 10)
 *   lookahead      = managed * 4        (tasks at the head of the queue the planner orders)
 * </pre>
 * Example: Intelligence 12, Adaptability 8 gives q = 10, a plan every 182 ticks (9.1 s), 3 couriers
 * managed, the first 12 queued tasks ordered. Skills 60/40 give q = 50: every 110 ticks, 7 couriers, 28 tasks.
 */
public record DispatcherProfile(int intervalTicks, int managedCouriers, int lookahead)
{
    public static DispatcherProfile fromSkills(final int intelligence, final int adaptability)
    {
        final double q = (clampSkill(intelligence) + clampSkill(adaptability)) / 2.0;
        final int interval = (int) Math.max(20, Math.min(200, Math.round(200 - 1.8 * q)));
        final int managed = 2 + (int) Math.floor(q / 10.0);
        return new DispatcherProfile(interval, managed, managed * 4);
    }

    private static int clampSkill(final int s)
    {
        return Math.max(0, Math.min(99, s));
    }
}
