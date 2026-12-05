package com.aexm.colonyfreight.dispatch;

/**
 * Effective priority with aging (spec B3, docs/03-workstream-b-dispatch.md section 2).
 * <pre>
 *   steps     = floor(waitTicks / stepTicks)
 *   agingBonus = min(cap, steps * perStep)
 *   effective = base(class) + agingBonus
 * </pre>
 * Defaults: stepTicks = 600 (30 s), perStep = 50, cap = 1500. With these, a Low task overtakes a fresh
 * Normal task after 10 minutes, a Normal task overtakes a fresh High task after 10 minutes, and nothing
 * ever overtakes a Critical task (max Normal = 2500 &lt; 3000).
 */
public record AgingModel(int stepTicks, int perStep, int cap)
{
    public static final AgingModel DEFAULT = new AgingModel(600, 50, 1500);

    public AgingModel
    {
        if (stepTicks <= 0)
        {
            throw new IllegalArgumentException("stepTicks must be > 0");
        }
        if (perStep < 0 || cap < 0)
        {
            throw new IllegalArgumentException("perStep and cap must be >= 0");
        }
    }

    public int agingBonus(final long waitTicks)
    {
        if (waitTicks <= 0)
        {
            return 0;
        }
        final long steps = waitTicks / stepTicks;
        final long bonus = steps * (long) perStep;
        return (int) Math.min(cap, bonus);
    }

    public int effective(final PriorityClass priorityClass, final long waitTicks)
    {
        return priorityClass.base() + agingBonus(waitTicks);
    }
}
