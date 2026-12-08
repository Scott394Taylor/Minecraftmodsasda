package com.aexm.colonynations.economy.geo;

import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.FactionBook;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emeralds in faction politics (Emerald Economy Phase 4b part 3; docs/economy/design.md 5.3 and 20.13; spec 06 section 2.3:
 * "Emerald-rich regions raise the Mineral Wealth goal weight (02) and become contested ground (03, 04). Emerald-poor
 * factions must trade, raid, or conquer to stay solvent."). Every number is game balance. Pure.
 * <pre>
 *   Mineral Wealth   goal score x (1 + 0.5 x R_near)
 *                    R_near = emerald share of the sample points (every 4th chunk) within 24 chunks of the faction's
 *                    towns that the faction does not hold
 *   contested ground a war goal that cedes a settlement, against a faction holding emerald country the attacker lacks:
 *                    D + 2 (Government design 18.4)
 *   emerald-poor     an AI faction whose income over the last 30 days is below its upkeep over them:
 *                    propose_trade x 1.25, raid x 1.15, a ceding war goal's value V x 1.15, and it puts tribute forward
 *                    to weaker factions even when they do not bandwagon toward it
 * </pre>
 */
public final class EmeraldPolitics
{
    /** Goal id of Mineral Wealth (spec 02, {@code goals/mineral_wealth.json}). */
    public static final String MINERAL_WEALTH = "mineral_wealth";
    public static final double MINERAL_WEIGHT = 0.5;
    /** How far from its towns a faction looks for emerald country, in chunks (Territory design 3.1: a capital reaches about 29). */
    public static final int NEAR_REACH = 24;
    /** Sample spacing in chunks: one point in every 4 x 4 chunks, aligned to multiples of 4. */
    public static final int NEAR_STEP = 4;
    /** Added to a conquest plan's D when the target holds emerald country and the attacker holds none. */
    public static final double CONTESTED_BONUS = 2;
    /**
     * Phase 4b part 4: weight of a shared border's emerald share in its border pressure (design 5.3, "0.25 x emerald share
     * of the shared border chunks"; Territory's {@code BorderEffects.emeraldWeight}; config {@code economy.geography.borderWeight}).
     * Game balance.
     */
    public static final double BORDER_WEIGHT = 0.25;
    public static final double POOR_TRADE = 1.25;
    public static final double POOR_RAID = 1.15;
    public static final double POOR_CONQUEST = 1.15;
    /** The window income and upkeep are compared over (the faction books keep 30 days). */
    public static final int POOR_DAYS = FactionBook.DAYS;
    /** Recurring costs that count as upkeep: buildings and council upkeep, coin wages, the janissaries, hired companies. */
    public static final List<String> UPKEEP = List.of(Category.UPKEEP.id(), Category.WAGES.id(), Category.JANISSARIES.id(), Category.COMPANIES.id());

    /** Config {@code economy.geography.politics}: off = none of the effects above. */
    public static volatile boolean enabled = true;

    private EmeraldPolitics()
    {
    }

    // ------------------------------------------------------------------------------------------------ Mineral Wealth

    /** The Mineral Wealth goal's multiplier for a faction with near richness {@code rNear} (1 when unknown). */
    public static double mineralFactor(final double rNear)
    {
        return !enabled || !(rNear > 0) ? 1.0 : 1 + MINERAL_WEIGHT * Math.min(1, rNear);
    }

    /** R_near of a faction from the record (0 when not sampled yet or for players). */
    public static double near(final WorldState state, final String faction)
    {
        return state == null || state.economy == null || faction == null ? 0 : state.economy.near.getOrDefault(faction, 0.0);
    }

    /** Whether the faction holds the chunk (its territory, or near one of its towns without territory). */
    @FunctionalInterface
    public interface Held
    {
        boolean held(int cx, int cz);
    }

    /** A sample point's state: 1 emerald country, 0 not, -1 not sampled yet. */
    @FunctionalInterface
    public interface Known
    {
        int emerald(int cx, int cz);
    }

    /**
     * The sample points (chunk x, z) within {@code reach} chunks (Euclidean) of any of the town chunks, on the grid of
     * multiples of {@code step}, each once, in a fixed order.
     */
    public static List<int[]> points(final List<int[]> towns, final int reach, final int step)
    {
        final List<int[]> out = new ArrayList<>();
        final Set<Long> seen = new HashSet<>();
        final long r2 = (long) reach * reach;
        for (final int[] t : towns)
        {
            final int x0 = Math.floorDiv(t[0] - reach, step) * step;
            final int z0 = Math.floorDiv(t[1] - reach, step) * step;
            for (int x = x0; x <= t[0] + reach; x += step)
            {
                for (int z = z0; z <= t[1] + reach; z += step)
                {
                    final long dx = x - t[0];
                    final long dz = z - t[1];
                    if (dx * dx + dz * dz <= r2 && seen.add(((long) x << 32) | (z & 0xffffffffL)))
                    {
                        out.add(new int[] {x, z});
                    }
                }
            }
        }
        return out;
    }

    /**
     * R_near over {@code points}: emerald share of the points the faction does not hold, rounded to 3 places; 0 when it
     * holds them all; NaN while a point it does not hold is not sampled yet.
     */
    public static double near(final List<int[]> points, final Held held, final Known known)
    {
        int total = 0;
        int hits = 0;
        for (final int[] p : points)
        {
            if (held.held(p[0], p[1]))
            {
                continue;
            }
            final int e = known.emerald(p[0], p[1]);
            if (e < 0)
            {
                return Double.NaN;
            }
            total++;
            hits += e > 0 ? 1 : 0;
        }
        return total == 0 ? 0 : Math.round((double) hits / total * 1000) / 1000.0;
    }

    /** Held without territory: within {@link EmeraldCountry#RADIUS} chunks (the town's own square) of one of its towns. */
    public static Held nearTowns(final List<int[]> towns)
    {
        return (cx, cz) ->
        {
            for (final int[] t : towns)
            {
                if (Math.abs(cx - t[0]) <= EmeraldCountry.RADIUS && Math.abs(cz - t[1]) <= EmeraldCountry.RADIUS)
                {
                    return true;
                }
            }
            return false;
        };
    }

    // ------------------------------------------------------------------------------------------------ contested ground

    /** Whether a standing town of the faction lies in emerald country (sampled richness above 0). */
    public static boolean holdsEmeraldCountry(final WorldState state, final Nation n)
    {
        if (state == null || n == null)
        {
            return false;
        }
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (s.emeraldRichness > 0)
            {
                return true;
            }
        }
        return false;
    }

    /** Whether a war goal takes a settlement (border settlement, capture of the capital). */
    public static boolean conquest(final String goal)
    {
        return com.aexm.colonynations.war.Cession.cedes(goal);
    }

    /** What emeralds add to a war plan's D: {@link #CONTESTED_BONUS} for conquest of emerald country the attacker lacks. */
    public static double contestedBonus(final WorldState state, final Nation attacker, final Nation target, final String goal)
    {
        return enabled && conquest(goal) && holdsEmeraldCountry(state, target) && !holdsEmeraldCountry(state, attacker) ? CONTESTED_BONUS : 0;
    }

    // ------------------------------------------------------------------------------------------------ emerald-poor

    /**
     * Income and upkeep of the faction over the last {@link #POOR_DAYS} days ending on {@code day}, or null while the
     * ledger covers fewer days. Income is money in less money paid to other factions (as Balance of Power reads it).
     */
    public static double[] incomeAndUpkeep(final WorldState state, final Nation n, final long day)
    {
        final EconomyRecord rec = state == null ? null : state.economy;
        if (rec == null || n == null || rec.baselineDay < 0 || day - rec.baselineDay < POOR_DAYS)
        {
            return null;
        }
        final FactionBook book = rec.books.get(n.id);
        if (book == null)
        {
            return new double[] {0, 0};
        }
        final double income = book.income(day, POOR_DAYS) * POOR_DAYS;
        double upkeep = 0;
        for (final Map.Entry<String, Double> e : book.total(false, day, POOR_DAYS).entrySet())
        {
            if (UPKEEP.contains(e.getKey()))
            {
                upkeep += e.getValue();
            }
        }
        return new double[] {MathUtil.round2(income), MathUtil.round2(upkeep)};
    }

    /** Design 5.3: an AI faction is emerald-poor when its upkeep over the last 30 days is more than its income over them. */
    public static boolean poorToday(final WorldState state, final Nation n, final long day)
    {
        if (n == null || !n.isAi() || n.ended())
        {
            return false;
        }
        final double[] iu = incomeAndUpkeep(state, n, day);
        return iu != null && iu[1] > 0 && iu[0] < iu[1];
    }

    /**
     * Each dawn after the ledger's day is booked: which AI factions are emerald-poor ({@code EconomyRecord.poor}, with the
     * first dawn of the run). Returns the factions that became poor today and those that stopped, as "+id" and "-id".
     */
    public static List<String> dawn(final WorldState state, final long day)
    {
        final List<String> out = new ArrayList<>();
        final EconomyRecord rec = state == null ? null : state.economy;
        if (rec == null)
        {
            return out;
        }
        for (final Nation n : state.nations.values())
        {
            final boolean poor = enabled && poorToday(state, n, day);
            if (poor && !rec.poor.containsKey(n.id))
            {
                rec.poor.put(n.id, day);
                out.add("+" + n.id);
            }
            else if (!poor && rec.poor.remove(n.id) != null)
            {
                out.add("-" + n.id);
            }
        }
        return out;
    }

    public static boolean poor(final WorldState state, final String faction)
    {
        return enabled && state != null && state.economy != null && faction != null && state.economy.poor.containsKey(faction);
    }

    /** The goal action multiplier of an emerald-poor faction: propose_trade x 1.25, raid x 1.15, otherwise 1. */
    public static double actionFactor(final WorldState state, final String faction, final String action)
    {
        if (!poor(state, faction))
        {
            return 1.0;
        }
        return switch (action)
        {
            case "propose_trade" -> POOR_TRADE;
            case "raid" -> POOR_RAID;
            default -> 1.0;
        };
    }

    /** A war goal's value multiplier for the attacker: x 1.15 for conquest when it is emerald-poor. */
    public static double conquestFactor(final WorldState state, final Nation attacker, final String goal)
    {
        return attacker != null && conquest(goal) && poor(state, attacker.id) ? POOR_CONQUEST : 1.0;
    }

    /** An emerald-poor faction that is the stronger of the two puts tribute forward (AiDiplomacy.tributeFits). */
    public static boolean asksTribute(final WorldState state, final String proposer, final String lord)
    {
        return proposer != null && proposer.equals(lord) && poor(state, proposer);
    }
}
