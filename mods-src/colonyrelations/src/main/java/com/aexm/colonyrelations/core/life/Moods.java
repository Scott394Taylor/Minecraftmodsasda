package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.RelationsService;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.entity.citizen.happiness.ExpirationBasedHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.StaticHappinessSupplier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.ArrayList;
import java.util.List;

/**
 * Timed effects on citizens (spec section 8: happiness, work_speed, leave_day), kept in our own save and re-applied,
 * because MineColonies only restores happiness modifiers it knows by name (ground truth #6).
 * <ul>
 * <li><b>Happiness</b>: an {@code ExpirationBasedHappinessModifier} with id "cr_&lt;id&gt;". MineColonies averages
 * modifier factors by weight, leaving out every factor that is exactly 1.0 (happiness = min(10, 10 x sum(factor x
 * weight) / sum(weight)), CitizenHappinessHandler lines 139-156), so "points" map to weight = |points| / 3 at factor
 * 2 (good) or 0 (bad). The size on the 0-10 scale depends on how many of MineColonies' own factors are not neutral:
 * with 14.5 weight of them averaging 0.7 (happiness 7), +8 points gives 9.0 and -15 gives 5.2; worked in
 * docs/phase-2-report.md. UNVERIFIED in game.</li>
 * <li><b>Work speed</b>: no hook exists (ground truth #7), so vanilla Speed/Haste or Slowness/Mining Fatigue on the
 * entity, refreshed each in-game hour. UNVERIFIED how much real output changes per job.</li>
 * <li><b>Leave</b>: {@code ICitizen#setPaused}, undone when the leave ends.</li>
 * </ul>
 */
public final class Moods
{
    public static final String HAPPY = "happy", SPEED = "speed", LEAVE = "leave";
    private static final String PREFIX = "cr_";

    private Moods()
    {
    }

    public static double weight(final float points)
    {
        return Math.max(0.3, Math.min(6.0, Math.abs(points) / 3.0));
    }

    private static void put(final RelationsService svc, final ColonyBook.Timed timed)
    {
        svc.book().timed().removeIf(t -> t.kind().equals(timed.kind()) && t.citizen() == timed.citizen() && t.id().equals(timed.id()));
        svc.book().timed().add(timed);
        svc.markDirty();
    }

    public static void happy(final RelationsService svc, final int citizen, final String id, final float points, final int days, final boolean taper, final long day)
    {
        if (points == 0f || days <= 0)
        {
            return;
        }
        final ColonyBook.Timed timed = new ColonyBook.Timed(HAPPY, citizen, id, points, day, days, taper);
        put(svc, timed);
        applyHappy(svc, timed, day);
    }

    public static void speed(final RelationsService svc, final int citizen, final String id, final float percent, final int days, final long day)
    {
        if (percent != 0f && days > 0)
        {
            final ColonyBook.Timed timed = new ColonyBook.Timed(SPEED, citizen, id, percent, day, days, false);
            put(svc, timed);
            applySpeed(svc, timed);
        }
    }

    public static void leave(final RelationsService svc, final int citizen, final int days, final long day)
    {
        if (days > 0)
        {
            put(svc, new ColonyBook.Timed(LEAVE, citizen, "leave", 0f, day, days, false));
            final ICitizenData data = svc.citizen(citizen);
            if (data != null)
            {
                data.setPaused(true);
            }
        }
    }

    /** Multiplies a running happiness effect (a funeral halves grief). */
    public static void scale(final RelationsService svc, final int citizen, final String id, final float scale, final long day)
    {
        final List<ColonyBook.Timed> timed = svc.book().timed();
        for (int i = 0; i < timed.size(); i++)
        {
            final ColonyBook.Timed t = timed.get(i);
            if (t.kind().equals(HAPPY) && t.citizen() == citizen && t.id().equals(id))
            {
                final ColonyBook.Timed scaled = new ColonyBook.Timed(HAPPY, citizen, id, t.amount() * scale, t.startDay(), t.days(), t.taper());
                timed.set(i, scaled);
                applyHappy(svc, scaled, day);
                svc.markDirty();
            }
        }
    }

    /** Once per in-game day and once after a load: expire what has ended, re-apply what is still running. */
    public static void daily(final RelationsService svc, final long day)
    {
        final List<ColonyBook.Timed> ended = new ArrayList<>();
        for (final ColonyBook.Timed t : svc.book().timed())
        {
            if (day >= t.startDay() + t.days())
            {
                ended.add(t);
            }
            else if (t.kind().equals(HAPPY))
            {
                applyHappy(svc, t, day);
            }
        }
        for (final ColonyBook.Timed t : ended)
        {
            if (t.kind().equals(LEAVE))
            {
                final ICitizenData data = svc.citizen(t.citizen());
                if (data != null)
                {
                    data.setPaused(false);
                }
            }
        }
        if (!ended.isEmpty())
        {
            svc.book().timed().removeAll(ended);
            svc.markDirty();
        }
    }

    /** Each in-game hour: keep happiness modifiers, speed effects and leave going. */
    public static void hourly(final RelationsService svc, final long day)
    {
        for (final ColonyBook.Timed t : svc.book().timed())
        {
            if (!t.activeOn(day))
            {
                continue;
            }
            if (t.kind().equals(HAPPY))
            {
                // MineColonies counts a modifier's days at its own day change, which need not be ours: renewing it
                // every hour keeps it present for exactly as long as our own record says.
                applyHappy(svc, t, day);
            }
            else if (t.kind().equals(SPEED))
            {
                applySpeed(svc, t);
            }
            else if (t.kind().equals(LEAVE))
            {
                final ICitizenData data = svc.citizen(t.citizen());
                if (data != null && !data.isPaused())
                {
                    data.setPaused(true);
                }
            }
        }
    }

    private static void applyHappy(final RelationsService svc, final ColonyBook.Timed t, final long day)
    {
        final ICitizenData data = svc.citizen(t.citizen());
        final float amount = t.amountOn(day);
        if (data == null || amount == 0f)
        {
            return;
        }
        final int remaining = (int) Math.max(1, t.startDay() + t.days() - day);
        data.getCitizenHappinessHandler().addModifier(new ExpirationBasedHappinessModifier(PREFIX + t.id(), weight(amount),
            new StaticHappinessSupplier(amount > 0 ? 2.0 : 0.0), t.taper() ? 1 : remaining));
        data.markDirty(0);
    }

    private static void applySpeed(final RelationsService svc, final ColonyBook.Timed t)
    {
        final ICitizenData data = svc.citizen(t.citizen());
        if (data == null)
        {
            return;
        }
        final AbstractEntityCitizen entity = data.getEntity().orElse(null);
        if (entity == null || !entity.isAlive())
        {
            return;
        }
        final boolean faster = t.amount() > 0;
        // 1300 ticks: a little over one in-game hour, so the hourly refresh never leaves a gap.
        entity.addEffect(new MobEffectInstance(faster ? MobEffects.MOVEMENT_SPEED : MobEffects.MOVEMENT_SLOWDOWN, 1300, 0, true, false));
        entity.addEffect(new MobEffectInstance(faster ? MobEffects.DIG_SPEED : MobEffects.DIG_SLOWDOWN, 1300, 0, true, false));
    }
}
