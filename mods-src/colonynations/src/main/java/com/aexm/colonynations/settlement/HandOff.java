package com.aexm.colonynations.settlement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Data mapping between the abstract and the real form of a settlement (docs/01, "Hand-off rules"). Pure Java:
 * the world-touching side (placing blueprints, reading MineColonies buildings) lives in {@code Materializer} (founding)
 * and {@code Construction} (wake), which feed and consume these records; the round trip is unit tested (HandOffTest).
 * <p>
 * Truth rules:
 * <ul>
 *     <li>While REAL and a player is near, MineColonies is the truth: on sleep, buildings (type, level, offset)
 *         and population are copied from the real colony into the abstract record ({@link #sync}).</li>
 *     <li>While nobody is near, the abstract model is the truth: growth happens in the record. On wake,
 *         {@link #plan} lists what to place or upgrade so the real colony catches up. Stockpiles stay abstract
 *         (they are never written into MineColonies warehouses, so a player can't lose items to the sim).</li>
 *     <li>A building the player or MineColonies removed in real form is removed from the record (real wins);
 *         the planner may choose to rebuild it later.</li>
 * </ul>
 */
public final class HandOff
{
    /** One building as read from the real colony. */
    public record RealBuilding(String type, int level, int dx, int dz) {}

    public record RealSnapshot(int population, List<RealBuilding> buildings) {}

    public enum Action
    {
        PLACE,
        UPGRADE
    }

    public record Step(Action action, int index, String type, int fromLevel, int toLevel) {}

    private static final Pattern LEVEL_SUFFIX = Pattern.compile("(\\d+)(\\.blueprint)$");

    private HandOff()
    {
    }

    /**
     * Order in which wake steps are applied: Town Hall upgrades first (a higher Town Hall claims more land), then
     * other upgrades (each also claims land around its building), then new buildings, smallest index first.
     */
    public static List<Step> ordered(final List<Step> steps)
    {
        final List<Step> out = new ArrayList<>(steps);
        out.sort(Comparator.comparingInt(HandOff::rank).thenComparingInt(Step::index));
        return out;
    }

    private static int rank(final Step s)
    {
        if (s.action() == Action.UPGRADE)
        {
            return "townhall".equals(s.type()) ? 0 : 1;
        }
        return "townhall".equals(s.type()) ? 2 : 3;
    }

    /**
     * The blueprint path of the same building at another level: MineColonies names levels by a trailing number
     * ({@code fundamentals/townhall1.blueprint} to {@code fundamentals/townhall3.blueprint}). Null if the path has no
     * level number.
     */
    public static String upgradedPath(final String path, final int toLevel)
    {
        if (path == null)
        {
            return null;
        }
        final Matcher m = LEVEL_SUFFIX.matcher(path);
        return m.find() ? path.substring(0, m.start(1)) + toLevel + m.group(2) : null;
    }

    /** Steps that make the real colony match the abstract record. Index points into {@code s.buildings}. */
    public static List<Step> plan(final Settlement s, final RealSnapshot real)
    {
        final List<Step> steps = new ArrayList<>();
        final List<RealBuilding> unmatched = new ArrayList<>(real.buildings());
        for (int i = 0; i < s.buildings.size(); i++)
        {
            final BuildingRecord b = s.buildings.get(i);
            RealBuilding match = null;
            if (b.placed)
            {
                for (final RealBuilding r : unmatched)
                {
                    if (r.type().equals(b.type) && r.dx() == b.dx && r.dz() == b.dz)
                    {
                        match = r;
                        break;
                    }
                }
            }
            if (match == null)
            {
                steps.add(new Step(Action.PLACE, i, b.type, 0, b.level));
            }
            else
            {
                unmatched.remove(match);
                if (b.level > match.level())
                {
                    steps.add(new Step(Action.UPGRADE, i, b.type, match.level(), b.level));
                }
            }
        }
        return steps;
    }

    /** Copies the real colony into the abstract record (on sleep, and after materialization). */
    public static void sync(final Settlement s, final RealSnapshot real)
    {
        syncBuildings(s, real);
        s.population = real.population();
    }

    /**
     * Real wins for buildings: every real building replaces the placed abstract ones. Abstract buildings that were
     * never placed (they did not fit when the colony was founded, or were planned while it slept) are kept, so
     * Phase 2 can still place them.
     */
    public static void syncBuildings(final Settlement s, final RealSnapshot real)
    {
        final List<BuildingRecord> next = new ArrayList<>();
        for (final RealBuilding r : real.buildings())
        {
            final BuildingRecord b = new BuildingRecord(r.type(), r.level());
            b.dx = r.dx();
            b.dz = r.dz();
            b.placed = true;
            next.add(b);
        }
        for (final BuildingRecord b : s.buildings)
        {
            if (!b.placed)
            {
                next.add(b);
            }
        }
        s.buildings = next;
    }
}
