package com.aexm.colonynations.outpost.wall;

import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.data.WallStyleDef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Wall levels, build order, cost and defense rating of an outpost wall (docs/outposts/design.md 7.6 to 7.8; pure, no
 * Minecraft types). Levels: 0 none, 1 palisade, 2 stone wall, 3 wall with towers. {@code WallPlan.Cell.built} holds the
 * level a cell is built at; a cell that is not a tower slot tops out at 2 (level 3 adds towers only), a tower slot at 3.
 * Cliff cells ({@link Piece#NONE}) need nothing. A level is reached when every cell is built at it (design 7.7); the
 * wall is raised one level at a time.
 */
public final class WallBuild
{
    public static final int MAX_LEVEL = 3;

    private WallBuild()
    {
    }

    /** The level cell {@code i} must be built at for the wall to be at {@code level}. */
    public static int need(final WallPlan p, final int i, final int level)
    {
        final WallPlan.Cell c = p.loop.get(i);
        if (c.piece == Piece.NONE || level <= 0)
        {
            return 0;
        }
        if (level >= MAX_LEVEL)
        {
            return p.towers.contains(i) ? MAX_LEVEL : MAX_LEVEL - 1;
        }
        return level;
    }

    /** The wall's level: the highest level every cell is built at; 0 for a plan that is not ok or holds no piece. */
    public static int level(final WallPlan p)
    {
        if (p == null || !p.ok() || p.pieces() == 0)
        {
            return 0;
        }
        int level = MAX_LEVEL;
        for (int i = 0; i < p.loop.size() && level > 0; i++)
        {
            while (level > 0 && p.loop.get(i).built < need(p, i, level))
            {
                level--;
            }
        }
        return level;
    }

    /** Tower slots built (built at level 3). */
    public static int towersBuilt(final WallPlan p)
    {
        if (p == null)
        {
            return 0;
        }
        int n = 0;
        for (final int i : p.towers)
        {
            n += p.loop.get(i).built >= MAX_LEVEL ? 1 : 0;
        }
        return n;
    }

    /** Pieces built at {@code level} or above (towers counted at level 3), for "pieces built of the plan". */
    public static int builtAt(final WallPlan p, final int level)
    {
        int n = 0;
        for (int i = 0; i < p.loop.size(); i++)
        {
            final int need = need(p, i, level);
            n += need > 0 && p.loop.get(i).built >= need ? 1 : 0;
        }
        return n;
    }

    /** True when the wall may be raised to {@code target}: the plan is ok and the wall stands at {@code target - 1}. */
    public static boolean canRaise(final WallPlan p, final int target)
    {
        return p != null && p.ok() && p.pieces() > 0 && target >= 1 && target <= MAX_LEVEL && level(p) == target - 1;
    }

    /**
     * Build order (design 7.6): the gate first, then outward from it in both directions, so a part-built wall is one arc.
     * Breadth-first over loop cells that touch (8 neighbours, cliff cells passed through but not listed); cells it does
     * not reach follow in loop order. Cliff cells are left out.
     */
    public static List<Integer> order(final WallPlan p)
    {
        final int n = p.loop.size();
        final List<Integer> out = new ArrayList<>(n);
        if (n == 0)
        {
            return out;
        }
        final Map<Long, Integer> at = new LinkedHashMap<>();
        for (int i = 0; i < n; i++)
        {
            at.put(key(p.loop.get(i).x, p.loop.get(i).z), i);
        }
        final boolean[] seen = new boolean[n];
        final ArrayDeque<Integer> queue = new ArrayDeque<>();
        final int start = p.gates.isEmpty() ? 0 : p.gates.get(0);
        seen[start] = true;
        queue.add(start);
        while (!queue.isEmpty())
        {
            final int i = queue.poll();
            final WallPlan.Cell c = p.loop.get(i);
            if (c.piece != Piece.NONE)
            {
                out.add(i);
            }
            for (int dz = -1; dz <= 1; dz++)
            {
                for (int dx = -1; dx <= 1; dx++)
                {
                    final Integer j = (dx | dz) == 0 ? null : at.get(key(c.x + dx, c.z + dz));
                    if (j != null && !seen[j])
                    {
                        seen[j] = true;
                        queue.add(j);
                    }
                }
            }
        }
        for (int i = 0; i < n; i++)
        {
            if (!seen[i] && p.loop.get(i).piece != Piece.NONE)
            {
                out.add(i);
            }
        }
        return out;
    }

    private static long key(final int x, final int z)
    {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    /** The cells still to build to reach {@code target}, in build order. */
    public static List<Integer> todo(final WallPlan p, final int target)
    {
        if (p == null || !p.ok())
        {
            return Collections.emptyList();
        }
        final List<Integer> out = new ArrayList<>();
        for (final int i : order(p))
        {
            if (p.loop.get(i).built < need(p, i, target))
            {
                out.add(i);
            }
        }
        return out;
    }

    /** The next cell to build towards {@code target}, or -1. */
    public static int next(final WallPlan p, final int target)
    {
        final List<Integer> t = todo(p, target);
        return t.isEmpty() ? -1 : t.get(0);
    }

    /** The blueprint piece id a cell is built with at {@code target}: {@code tower} for a tower slot at level 3. */
    public static String segment(final WallPlan p, final int i, final int target)
    {
        return target >= MAX_LEVEL && p.towers.contains(i) ? WallStyleDef.TOWER : p.loop.get(i).piece.id();
    }

    /** Records a cell as built at {@code level} (never lowers it). */
    public static void markBuilt(final WallPlan p, final int i, final int level)
    {
        final WallPlan.Cell c = p.loop.get(i);
        c.built = Math.max(c.built, Math.min(level, need(p, i, MAX_LEVEL)));
    }

    /** What raising the wall to a level costs (Rule 9: shown before the player commits). */
    public static final class Cost
    {
        public int target;
        public int pieces;
        public double fee;
        public final Map<String, Double> materials = new LinkedHashMap<>();
        /** Days a simulated outpost needs at {@code wallPiecesPerDay}, materials on hand; -1 when it builds nothing. */
        public int days;
        public double ratingBefore;
        public double ratingAfter;
    }

    /**
     * The cost of raising the wall to {@code target} from where it stands: the fee (design 7.7 table), and per piece still
     * to build the materials of the style's level (towers: per tower). A real outpost's builder asks for the blueprint's
     * own blocks instead; the materials here are what a simulated outpost uses. The rating terms use the given guards,
     * morale and readiness.
     */
    public static Cost cost(final WallPlan p, final int target, final OutpostRulesDef rules, final WallStyleDef style,
        final int guards, final double morale, final double readiness)
    {
        final Cost c = new Cost();
        c.target = target;
        c.pieces = todo(p, target).size();
        c.fee = rules.wallFee(target);
        final WallStyleDef.Level level = style == null ? null : style.level(target);
        if (level != null)
        {
            for (final Map.Entry<String, Double> e : level.materials.entrySet())
            {
                c.materials.put(e.getKey(), e.getValue() * c.pieces);
            }
        }
        c.days = rules.wallPiecesPerDay <= 0 ? -1 : (c.pieces + rules.wallPiecesPerDay - 1) / rules.wallPiecesPerDay;
        c.ratingBefore = rating(rules, level(p), towersBuilt(p), guards, morale, readiness);
        final int towersAfter = target >= MAX_LEVEL ? p.towers.size() : towersBuilt(p);
        c.ratingAfter = rating(rules, Math.max(level(p), target), towersAfter, guards, morale, readiness);
        return c;
    }

    /**
     * Defense rating (design 7.8): (W[level] + tower x towers built + garrison x guards) x (0.5 + 0.5 x morale / 100) x
     * readiness, morale clamped to 0..100 and readiness to 0..1.
     */
    public static double rating(final OutpostRulesDef rules, final int level, final int towers, final int guards,
        final double morale, final double readiness)
    {
        return rating(rules, level, towers, guards, morale, readiness, 1.0);
    }

    /**
     * Same, the guards' term multiplied by {@code garrisonFactor}: the government's outpost form (Phase 5b, design 12.1;
     * {@code OutpostFormDef.Bonus.garrison}, game balance).
     */
    public static double rating(final OutpostRulesDef rules, final int level, final int towers, final int guards,
        final double morale, final double readiness, final double garrisonFactor)
    {
        final OutpostRulesDef.Defense d = rules.defense;
        final double base = d.wall(level) + d.tower * Math.max(0, towers) + d.garrison * Math.max(0, garrisonFactor) * Math.max(0, guards);
        final double m = Math.max(0, Math.min(100, morale));
        final double r = Math.max(0, Math.min(1, readiness));
        return base * (0.5 + 0.5 * m / 100.0) * r;
    }

    /**
     * One day of simulated building for an unloaded AI outpost (design 7.6): up to {@code rules.wallPiecesPerDay} pieces
     * towards {@code target}, in build order, each taking the style level's materials from {@code stock} (resource id ->
     * amount); stops at the first piece the stock cannot pay for. Returns the pieces built.
     */
    public static int simulateDay(final WallPlan p, final int target, final OutpostRulesDef rules, final WallStyleDef style,
        final Map<String, Double> stock)
    {
        return simulateDay(p, target, rules, style, List.of(stock));
    }

    /**
     * Same, paying each material from the first stock that holds it, then the next (an outpost's own stock, then its
     * parent's: D-O55). A piece is built only when all its materials can be paid.
     */
    public static int simulateDay(final WallPlan p, final int target, final OutpostRulesDef rules, final WallStyleDef style,
        final List<Map<String, Double>> stocks)
    {
        final WallStyleDef.Level level = style == null ? null : style.level(target);
        if (level == null || p == null || !p.ok())
        {
            return 0;
        }
        int built = 0;
        for (final int i : todo(p, target))
        {
            if (built >= rules.wallPiecesPerDay || !affords(stocks, level.materials))
            {
                break;
            }
            for (final Map.Entry<String, Double> e : level.materials.entrySet())
            {
                double left = e.getValue();
                for (final Map<String, Double> st : stocks)
                {
                    final double take = Math.min(left, Math.max(0, st.getOrDefault(e.getKey(), 0.0)));
                    if (take > 0)
                    {
                        st.put(e.getKey(), st.getOrDefault(e.getKey(), 0.0) - take);
                        left -= take;
                    }
                }
            }
            markBuilt(p, i, target);
            built++;
        }
        return built;
    }

    private static boolean affords(final List<Map<String, Double>> stocks, final Map<String, Double> cost)
    {
        for (final Map.Entry<String, Double> e : cost.entrySet())
        {
            double have = 0;
            for (final Map<String, Double> st : stocks)
            {
                have += Math.max(0, st.getOrDefault(e.getKey(), 0.0));
            }
            if (have + 1e-9 < e.getValue())
            {
                return false;
            }
        }
        return true;
    }
}
