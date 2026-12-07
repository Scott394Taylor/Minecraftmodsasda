package com.aexm.colonynations.capital;

import com.aexm.colonynations.data.CoreBuildingDef;
import com.aexm.colonynations.data.CoreUnlockDef;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Capitals Phase 5 part 1 (spec 08 section 3; docs/capitals/design.md 7.1-7.5 and 15.13): the rules of the core
 * buildings. Pure: no Minecraft class, the caller pays and reads the world.
 * <pre>
 *   W(L)   = the building's workers at level L (1, 1, 2, 2, 3)
 *   s      = assigned / W(L)                  (0..1; an unpaid day, an idle or a disabled building counts 0)
 *   k      = L x s                            (strength 0..5)
 *   effect = rate x k                          (capped where the data says; switches from a level)
 *   upkeep = u x L emeralds a day; fee(L) = f x L emeralds (x (1 - rebuildDiscount) for the first buildings after a
 *            capital transfer, design 4.5); pillar = p x k (Balance of Power, design 7.6)
 *   slots  : 3 per capital, one of each type, the fourth refused; a demolished slot stays shut 20 days (design 7.5)
 *   AI     : score(b) = (1 + sum w_g fit(b, g)) x (0.5 + need_m) x E_m - fee(1) / max(1, funds)   (design 7.4)
 * </pre>
 */
public final class CoreBuildings
{
    public static final String SLOT = "slot";
    public static final String HELD = "held";
    public static final String IDLE = "idle";
    public static final String DISABLED = "disabled";
    /** The output effect: its key in a day's effects is {@code out.<resource>}. */
    public static final String OUT = "out";
    /** Effects on the settlement the building stands in (read by the world simulation), not on the faction. */
    public static final Set<String> TOWN = Set.of(OUT, "defense", "farmOut");
    /** Design 7.4: a built type is replaced only when the best unbuilt one scores this many times the weakest built one. */
    public static final double REPLACE_FACTOR = 1.5;

    /** Config section {@code capitals} (design 10.3); static like {@code Capitals.settings}. */
    public record Settings(boolean enabled, int slots, int citySlots, double replaceCost, int replaceCooldownDays, int reviewDays)
    {
        public static Settings defaults()
        {
            return new Settings(true, 3, 0, 30, 20, 10);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** Why a core building can or cannot be built (lang {@code colonynations.core.check.<id>}). */
    public enum Check
    {
        OK,
        NOT_CAPITAL,
        LOCKED,
        BUILT,
        NO_SLOT,
        COOLDOWN,
        FUNDS,
        MODULE,
        /** Core buildings are switched off ({@code capitals.coreBuildings}), Phase 5 part 2. */
        DISABLED;

        public String key()
        {
            return "colonynations.core.check." + name().toLowerCase(Locale.ROOT);
        }
    }

    private CoreBuildings()
    {
    }

    // ------------------------------------------------------------------------------------------------ the frame (7.3)

    /** s: the share of the building's job slots that are filled, 0..1. */
    public static double share(final CoreBuildingDef def, final int level, final int workers)
    {
        final int w = def == null ? 0 : def.workers(level);
        return w <= 0 || workers <= 0 ? 0 : Math.min(1.0, (double) workers / w);
    }

    /** k = L x s. */
    public static double strength(final int level, final double share)
    {
        return Math.max(0, level) * MathUtil.clamp(share, 0, 1);
    }

    public static double upkeep(final CoreBuildingDef def, final int level)
    {
        return def == null || level < 1 ? 0 : MathUtil.round2(def.upkeep * level);
    }

    /** fee(L) = f x L, times {@code 1 - discount} (design 4.5). */
    public static double fee(final CoreBuildingDef def, final int level, final double discount)
    {
        return def == null || level < 1 ? 0 : MathUtil.round2(def.fee * level * (1 - MathUtil.clamp(discount, 0, 1)));
    }

    public static double pillar(final CoreBuildingDef def, final double k)
    {
        return def == null ? 0 : def.power * Math.max(0, k);
    }

    /**
     * The building's effects at strength k: key -> value, only non-zero entries. The output effect is keyed
     * {@code out.<resource>} ({@code choice}, or the first of the building's choices). Effects in {@code drop} (the
     * government's corrected form, design 7.2) are left out.
     */
    public static Map<String, Double> effects(final CoreBuildingDef def, final double k, final String choice, final List<String> drop)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        if (def == null || k <= 0)
        {
            return out;
        }
        for (final CoreBuildingDef.Effect e : def.effects)
        {
            if (drop != null && drop.contains(e.key))
            {
                continue;
            }
            final double v = e.value(k);
            if (v == 0)
            {
                continue;
            }
            final String key = OUT.equals(e.key) ? OUT + "." + choice(def, choice) : e.key;
            out.merge(key, v, Double::sum);
        }
        return out;
    }

    /** The resource a producing building makes: {@code choice} when it is one of its choices, else its first. */
    public static String choice(final CoreBuildingDef def, final String choice)
    {
        if (def == null || def.choices.isEmpty())
        {
            return "food";
        }
        return choice != null && def.choices.contains(choice) ? choice : def.choices.get(0);
    }

    // ------------------------------------------------------------------------------------------------ slots (7.1, 7.5)

    /** The record's buildings in the given use (e.g. {@link #SLOT}: those filling a slot of the builder's capital). */
    public static List<CapitalRecord.Core> inUse(final CapitalRecord rec, final String use)
    {
        final List<CapitalRecord.Core> out = new ArrayList<>();
        if (rec != null)
        {
            for (final CapitalRecord.Core c : rec.core)
            {
                if (use.equals(c.use))
                {
                    out.add(c);
                }
            }
        }
        return out;
    }

    /** The builder's buildings standing in {@code capitalId} (they fill its slots; design 4.5: the others no longer do). */
    public static List<CapitalRecord.Core> inCapital(final CapitalRecord rec, final String capitalId)
    {
        final List<CapitalRecord.Core> out = new ArrayList<>();
        if (rec != null && capitalId != null)
        {
            for (final CapitalRecord.Core c : rec.core)
            {
                if (capitalId.equals(c.settlement))
                {
                    out.add(c);
                }
            }
        }
        return out;
    }

    /** The lowest slot of the capital that holds no building and is not cooling down; -1 if none. */
    public static int freeSlot(final CapitalRecord rec, final String capitalId, final int slots, final long day)
    {
        final List<CapitalRecord.Core> built = inCapital(rec, capitalId);
        for (int i = 0; i < slots; i++)
        {
            final int slot = i;
            if (built.stream().noneMatch(c -> c.slot == slot) && cooledDown(rec, slot, day))
            {
                return slot;
            }
        }
        return -1;
    }

    public static boolean cooledDown(final CapitalRecord rec, final int slot, final long day)
    {
        return rec == null || slot >= rec.slotFree.size() || rec.slotFree.get(slot) <= day;
    }

    /**
     * Design 7.1 and 7.5: may this faction build {@code type} in its capital today? Checks, in order: the settlement is
     * the capital, the government unlocks the type, one of each, a slot is open (the fourth is refused), the open slot is
     * not cooling down, the module the building needs is on, the fee can be paid ({@code funds < 0}: not checked).
     */
    public static Check check(final CapitalRecord rec, final String capitalId, final String settlementId, final CoreUnlockDef unlocks,
                              final CoreBuildingDef def, final int slots, final long day, final double fee, final double funds,
                              final Set<String> modulesOff)
    {
        if (capitalId == null || !capitalId.equals(settlementId))
        {
            return Check.NOT_CAPITAL;
        }
        if (def == null || unlocks == null || unlocks.entry(def.id) == null)
        {
            return Check.LOCKED;
        }
        final List<CapitalRecord.Core> built = inCapital(rec, capitalId);
        if (built.stream().anyMatch(c -> c.type.equals(def.id)))
        {
            return Check.BUILT;
        }
        int open = 0;
        for (int i = 0; i < slots; i++)
        {
            final int slot = i;
            if (built.stream().noneMatch(c -> c.slot == slot))
            {
                open++;
            }
        }
        if (open == 0)
        {
            return Check.NO_SLOT;
        }
        if (freeSlot(rec, capitalId, slots, day) < 0)
        {
            return Check.COOLDOWN;
        }
        if (def.module != null && modulesOff != null && modulesOff.contains(def.module))
        {
            return Check.MODULE;
        }
        if (funds >= 0 && funds + 1e-9 < fee)
        {
            return Check.FUNDS;
        }
        return Check.OK;
    }

    /** Puts a new level-1 building into the lowest open slot (the caller checked and paid). Returns it, or null. */
    public static CapitalRecord.Core build(final CapitalRecord rec, final String capitalId, final String type, final int slots, final long day)
    {
        final int slot = freeSlot(rec, capitalId, slots, day);
        if (slot < 0)
        {
            return null;
        }
        final CapitalRecord.Core c = new CapitalRecord.Core(type, capitalId, slot, 1, day);
        rec.core.add(c);
        return c;
    }

    /** Design 7.5: removes the building; its slot stays shut until {@code day + cooldownDays}. The levels are lost. */
    public static void demolish(final CapitalRecord rec, final CapitalRecord.Core c, final long day, final int cooldownDays)
    {
        if (rec == null || c == null || !rec.core.remove(c))
        {
            return;
        }
        while (rec.slotFree.size() <= c.slot)
        {
            rec.slotFree.add(-1L);
        }
        rec.slotFree.set(c.slot, day + Math.max(0, cooldownDays));
    }

    /** Design 4.5: the fee discount for the next building, 0 when none is left or the window closed. */
    public static double discount(final CapitalRecord rec, final long day, final double rebuildDiscount)
    {
        return rec != null && rec.discountLeft > 0 && day <= rec.discountUntil ? rebuildDiscount : 0;
    }

    // ------------------------------------------------------------------------------------------------ AI choice (7.4)

    /** One type's AI score and its parts (for the {@code capital core} command). */
    public record Score(String type, double fit, double need, double e, double score)
    {
    }

    /**
     * Design 7.4: {@code (1 + sum over goals g of w_g x fit(b, g)) x (0.5 + need_m) x E_m - fee(1) / max(1, funds)}.
     *
     * @param goals goal id -> weight (primary 1.0, secondary 0.5)
     */
    public static Score score(final CoreBuildingDef def, final Map<String, Double> goals, final double need, final double e, final double funds,
                              final double fee1)
    {
        double fit = 0;
        for (final Map.Entry<String, Double> g : goals.entrySet())
        {
            fit += g.getValue() * def.fits.getOrDefault(g.getKey(), 0.0);
        }
        final double s = (1 + fit) * (0.5 + need) * e - fee1 / Math.max(1, funds);
        return new Score(def.id, fit, need, e, MathUtil.round2(s * 1000) / 1000.0);
    }

    /** Scores, best first (ties by id), of the given types. */
    public static List<Score> rank(final List<Score> scores)
    {
        final List<Score> out = new ArrayList<>(scores);
        out.sort(Comparator.comparingDouble((Score s) -> -s.score()).thenComparing(Score::type));
        return out;
    }

    /**
     * Design 7.4: the built type to replace, or null: only when the best unbuilt type scores at least
     * {@link #REPLACE_FACTOR} times the weakest built one (and that is above 0).
     */
    public static String replace(final List<Score> built, final Score bestUnbuilt)
    {
        if (bestUnbuilt == null || bestUnbuilt.score() <= 0 || built.isEmpty())
        {
            return null;
        }
        final Score weakest = rank(built).get(built.size() - 1);
        return bestUnbuilt.score() >= REPLACE_FACTOR * Math.max(0, weakest.score()) && bestUnbuilt.score() > weakest.score() ? weakest.type() : null;
    }
}
