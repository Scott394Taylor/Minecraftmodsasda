package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;

import java.util.Map;
import java.util.Set;

/**
 * Religion Phase 2b part 2 (spec 07; docs/religion/design.md section 16), pure: what a real colony's customs do to its
 * people today. Scott's decision D-R1 (2026-12-07) lets one Mixin into MineColonies' citizen AI send them to services
 * ({@code mixin/citizen/CitizenAIServiceMixin}); this class answers the questions that Mixin and the happiness keeper ask.
 * <pre>
 *   a service day:  a custom of the state religion with attendance hours and a pause is kept today (Customs.active)
 *   window:         from SERVICE_START (tick 1000, the second hour of MineColonies' day) for hours x 1000 ticks;
 *                   several customs on one day: the longest window
 *   share:          min(1, pause x m) times the custom's paid share, the largest of the day's customs
 *   who:            an eligible adherent whose stable draw unit(uuid | day) is below the share
 *   happiness:      factor 1 + 4 x happiness (+ 0.25 x relief for an adherent below happiness 4, until 5), clamped 0..2,
 *                   with happiness = the customs' happiness + festival happiness x the pious festivalMorale
 * </pre>
 * Eligible (design 5.4): an adult of the state religion who is not a captive, not a guard, builder, courier or clergy,
 * and whose job can be interrupted (MineColonies' own rule for meals). Nobody is taken from sleep, food, sickness,
 * mourning or a raid, because the Mixin only replaces MineColonies' choice when that choice is work or idle.
 * The 4 and 0.25 are the simulated towns' 40 morale per unit of happiness and 2.5 per unit of relief (D-R31) on
 * MineColonies' 0-10 scale, where factor 1 is neutral (D-R34, a game conversion).
 */
public final class Services
{
    /** First tick of a service: MineColonies' day starts at tick 0 (sunrise), so 1000 is the start of its second hour. */
    public static final long SERVICE_START = 1000;
    public static final long HOUR = 1000;
    public static final long DAY_TICKS = 24000;
    /** Jobs never sent to a service (design 5.4): builders, couriers and the clergy, who hold the service. */
    public static final Set<String> EXEMPT_JOBS = Set.of("minecolonies:builder", "minecolonies:deliveryman", "colonynations:clergy");
    /** Happiness modifier id; MineColonies drops unknown ids on load, so the keeper puts it back every minute. */
    public static final String HAPPINESS_ID = "colonynations_religion";
    /** Weight of the modifier, as MineColonies' own social and quest modifiers. */
    public static final double HAPPINESS_WEIGHT = 2.0;
    public static final double FACTOR_PER_HAPPINESS = Customs.MORALE_PER_HAPPINESS / 10.0;
    public static final double FACTOR_PER_RELIEF = Customs.MORALE_PER_RELIEF / 10.0;
    /** Relief reaches an adherent below happiness 4 (the almonry's morale 40) and stays until happiness 5. */
    public static final double LOW = Institutions.ALMS_BELOW / 10.0;
    public static final double RELIEVED = LOW + 1;

    /** Today's services for a tradition: the window in ticks of the day and the share of adherents who attend. */
    public record Window(long start, long end, double share)
    {
        public static final Window NONE = new Window(0, 0, 0);

        public boolean open(final long timeOfDay)
        {
            final long t = Math.floorMod(timeOfDay, DAY_TICKS);
            return share > 0 && t >= start && t < end;
        }
    }

    /** What a real colony's customs do today: its state religion, the services and the happiness of its adherents. */
    public record Today(String religion, Window window, double happiness, double relief)
    {
        public static final Today NONE = new Today(null, Window.NONE, 0, 0);

        public boolean any()
        {
            return religion != null && (window.share() > 0 || happiness != 0 || relief != 0);
        }
    }

    private Services()
    {
    }

    /** Today's window for adherents at devotion {@code devotion} of {@code tradition}; {@link Window#NONE} without a service. */
    public static Window window(final Content content, final String tradition, final double devotion, final long day,
                                final Religion.Settings set, final Map<String, Double> paid)
    {
        if (!Customs.on(set) || tradition == null)
        {
            return Window.NONE;
        }
        final double m = Customs.multiplier(devotion);
        double hours = 0;
        double share = 0;
        for (final CustomDef c : Customs.kept(content, tradition))
        {
            if (c.hours <= 0 || c.effect("pause") <= 0 || !Customs.active(c, day, set.yearDays()))
            {
                continue;
            }
            final double r = paid == null ? 1 : MathUtil.clamp(paid.getOrDefault(c.id, 1.0), 0, 1);
            hours = Math.max(hours, c.hours);
            share = Math.max(share, Math.min(1, c.effect("pause") * m) * r);
        }
        if (hours <= 0 || share <= 0)
        {
            return Window.NONE;
        }
        return new Window(SERVICE_START, SERVICE_START + Math.round(hours * HOUR), Math.round(share * 10000) / 10000.0);
    }

    /**
     * Today's customs for the real colony of settlement {@code s}: none when it is not a real colony, its faction keeps no
     * customs ({@link ReligionDay#keepsCustoms}) or the faction has no state religion yet.
     */
    public static Today today(final WorldState state, final Content content, final Religion.Settings set, final Settlement s)
    {
        if (s == null || s.state != SettlementState.REAL || state.religion == null)
        {
            return Today.NONE;
        }
        final Nation n = state.nation(s.nation);
        final ReligionRecord.State st = n == null || n.ended() ? null : state.religion.states.get(n.id);
        final String religion = st == null ? null : st.religion;
        if (!ReligionDay.keepsCustoms(set, n, religion))
        {
            return Today.NONE;
        }
        final ReligionRecord.Town town = state.religion.towns.get(s.id);
        final double devotion = town == null ? Devotion.START : town.devotion.getOrDefault(religion, Devotion.START);
        final Map<String, Double> effects = Customs.today(content, religion, devotion, state.day, set, st.paid);
        final double happiness = effects.getOrDefault("happiness", 0.0)
            + effects.getOrDefault(Customs.FESTIVAL_HAPPINESS, 0.0) * Customs.festivalBonus(content, n);
        return new Today(religion, window(content, religion, devotion, state.day, set, st.paid), round(happiness),
            round(effects.getOrDefault("relief", 0.0)));
    }

    /** Whether a citizen may be sent to a service (design 5.4); {@code job} is the job's registry id, null without a job. */
    public static boolean eligible(final ReligionRecord.Faith faith, final String religion, final boolean child, final String job,
                                   final boolean guard, final boolean interruptible)
    {
        return faith != null && religion != null && religion.equals(faith.tradition) && !faith.captive && !child && !guard
            && interruptible && (job == null || !EXEMPT_JOBS.contains(job));
    }

    /** The stable draw of one citizen on one day: the same citizen attends all day or not at all. */
    public static boolean attends(final String uuid, final long day, final double share)
    {
        return share > 0 && Religion.unit(uuid + "|" + day) < share;
    }

    /** Whether an adherent gets relief: below {@link #LOW}, and once relieved until {@link #RELIEVED} (no flicker). */
    public static boolean low(final double happiness, final boolean wasLow)
    {
        return happiness < (wasLow ? RELIEVED : LOW);
    }

    /** The happiness modifier's factor for one adherent today; 1 is neutral (MineColonies skips it). */
    public static double factor(final Today t, final boolean low)
    {
        if (t == null || t.religion() == null)
        {
            return 1.0;
        }
        final double f = 1 + FACTOR_PER_HAPPINESS * t.happiness() + (low ? FACTOR_PER_RELIEF * Math.max(0, t.relief()) : 0);
        return round(MathUtil.clamp(f, 0, 2));
    }

    private static double round(final double v)
    {
        return Math.round(v * 10000) / 10000.0;
    }
}
