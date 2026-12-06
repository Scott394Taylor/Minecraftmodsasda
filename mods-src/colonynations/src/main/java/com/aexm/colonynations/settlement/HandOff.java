package com.aexm.colonynations.settlement;

import java.util.ArrayList;
import java.util.List;

/**
 * Data mapping between the abstract and the real form of a settlement (docs/01, "Hand-off rules"). Pure Java:
 * the world-touching side (placing blueprints, reading MineColonies buildings) lives in {@code worldgen.Materializer}
 * and feeds/consumes these records, and the round trip is unit tested (HandOffTest).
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

    private HandOff()
    {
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
