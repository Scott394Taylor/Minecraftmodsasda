package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;

/**
 * Reliability, a global rating per faction (spec 10 section 6.5; docs/overhaul/design.md 8.3 and 8.8). R in 0..100, start
 * 60; a faction first seen gets 60 + 2 x treaties kept - 15 x treaties broken (01's counters {@code Nation.treatiesKept}
 * and {@code treatiesBroken}), clamped. Five levels: 0-19 Oath-breaker, 20-39 Doubtful, 40-59 Fair, 60-79 Steadfast,
 * 80-100 Honourable. Changes: a treaty broken -15 (-25 within {@code earlyBreakDays} of its signing); war declared within
 * 30 days after a peace with the same faction -20; a surprise war (no casus belli and no denouncement of the target at
 * least 10 days old) -25; a promise broken -10 (Phase 5 part 2); a threat (01's ultimatum or demand) -5; a treaty kept
 * to its end (or renewed: 01 counts both as kept) +2; each overhaul day below 60, +0.15 back toward 60. Effect: every AI
 * faction's deal value gets V_rel = 0.3 x (R - 50) toward it, and below 20 (Oath-breaker) no AI faction signs an alliance
 * with it. Per-pair trust ({@code Relation.trust}) is unchanged. Pure.
 * <p>Worked example (design 8.3, {@code DiplomacyTest}): B at 60 breaks a non-aggression pact on its day 12: 35; it
 * declares war 10 days after the next peace: 15 (Oath-breaker); back to 20 takes 34 overhaul days; V_rel -10.5.
 */
public final class Reliability
{
    public static final double START = 60;
    public static final double KEPT_MIGRATION = 2;
    public static final double BROKEN_MIGRATION = 15;
    public static final double BREAK = 15;
    public static final double EARLY_BREAK = 25;
    public static final double WAR_AFTER_PEACE = 20;
    public static final int PEACE_DAYS = 30;
    public static final double SURPRISE_WAR = 25;
    public static final double BROKEN_PROMISE = 10;
    public static final double THREAT = 5;
    public static final double KEPT = 2;
    public static final double RECOVERY = 0.15;
    public static final double RECOVER_TO = 60;
    public static final double V_REL = 0.3;

    /** The five levels (lang {@code colonynations.overhaul.reliability.<id>}); {@code from} is the level's lowest R. */
    public enum Level
    {
        OATH_BREAKER("oath_breaker", 0),
        DOUBTFUL("doubtful", 20),
        FAIR("fair", 40),
        STEADFAST("steadfast", 60),
        HONOURABLE("honourable", 80);

        public final String id;
        public final double from;

        Level(final String id, final double from)
        {
            this.id = id;
            this.from = from;
        }

        public String key()
        {
            return "colonynations.overhaul.reliability." + id;
        }
    }

    private Reliability()
    {
    }

    public static double clamp(final double r)
    {
        return Double.isNaN(r) ? START : Math.max(0, Math.min(100, r));
    }

    /** The first value of a faction never rated: 60 + 2 x kept - 15 x broken, clamped (design 8.3 migration). */
    public static double migrate(final Nation n)
    {
        return n == null ? START : clamp(START + KEPT_MIGRATION * n.treatiesKept - BROKEN_MIGRATION * n.treatiesBroken);
    }

    /** R of {@code id} now: the saved value, else its migration value (not saved by reading). */
    public static double of(final WorldState state, final String id)
    {
        final Double r = id == null ? null : state.overhaul.diplomacy.reliability.get(id);
        return r != null ? r : migrate(state.nation(id));
    }

    /** Moves R of {@code id} by {@code delta} (saving its migration value first); returns the new value. */
    public static double change(final WorldState state, final String id, final double delta)
    {
        if (id == null || state.nation(id) == null)
        {
            return START;
        }
        final double r = round(clamp(of(state, id) + delta));
        state.overhaul.diplomacy.reliability.put(id, r);
        return r;
    }

    public static Level level(final double r)
    {
        Level out = Level.OATH_BREAKER;
        for (final Level l : Level.values())
        {
            if (r >= l.from)
            {
                out = l;
            }
        }
        return out;
    }

    /** V_rel = 0.3 x (R - 50), added to every AI faction's value of a deal with the faction (design 8.7). */
    public static double value(final double r)
    {
        return V_REL * (r - 50);
    }

    /** One overhaul day of recovery: +0.15 while below 60, never past it. */
    public static double recover(final double r)
    {
        return r < RECOVER_TO ? round(Math.min(RECOVER_TO, r + RECOVERY)) : r;
    }

    static double round(final double v)
    {
        return Math.round(v * 1000) / 1000.0;
    }
}
