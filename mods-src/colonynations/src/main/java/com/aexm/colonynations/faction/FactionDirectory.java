package com.aexm.colonynations.faction;

import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.Strength;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the Faction panel may show a player (spec 02 section 5.2; docs/factions/design.md section 11). Pure logic, so
 * the discovery filter is unit-tested: the server builds every panel packet from these answers, and a faction that
 * {@link #visible} leaves out never reaches the client.
 * <ul>
 *   <li><b>Met factions only.</b> A faction is listed when the player, their faction, or any member of their faction
 *       knows it (Colony Nations' discovery rules: visiting a settlement, an envoy, or hearing of it through an ally,
 *       docs/12-phase-3.md). Ended factions and the player's own faction are not in the list.</li>
 *   <li><b>Insight</b> is the best any of those holders has, so faction members share what they know (spec 02 section
 *       2, "Knowledge"; simplification: shared in full). The player's own faction counts as {@link Diplomacy#TRUSTED}.</li>
 * </ul>
 */
public final class FactionDirectory
{
    /** Approximate locations are rounded to this many blocks until a faction member has visited the settlement. */
    public static final int APPROX_BLOCKS = 250;

    private FactionDirectory()
    {
    }

    /** Who can hold knowledge for {@code viewer}: the player, their faction and its members (in that order). */
    public static List<String> holders(final WorldState state, final String viewer)
    {
        final Set<String> out = new LinkedHashSet<>();
        if (viewer != null)
        {
            out.add(viewer);
        }
        final Nation own = Factions.factionOf(state, viewer);
        if (own != null)
        {
            out.add(own.id);
            out.addAll(own.members.keySet());
            if (own.ownerUuid != null)
            {
                out.add(own.ownerUuid);
            }
        }
        return new ArrayList<>(out);
    }

    /** The viewer's insight about {@code target}: -1 unknown, {@link Diplomacy#HEARD} to {@link Diplomacy#TRUSTED}. */
    public static int insight(final WorldState state, final Nation target, final String viewer)
    {
        if (target == null)
        {
            return -1;
        }
        if (target == Factions.factionOf(state, viewer))
        {
            return Diplomacy.TRUSTED;
        }
        int best = -1;
        for (final String h : holders(state, viewer))
        {
            best = Math.max(best, Diplomacy.insight(target, h));
        }
        return best;
    }

    /** The factions the panel lists for {@code viewer} (never the own faction, never an ended one), by name. */
    public static List<Nation> visible(final WorldState state, final String viewer)
    {
        final Nation own = Factions.factionOf(state, viewer);
        final List<Nation> out = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (n == own || n.ended() || insight(state, n, viewer) < Diplomacy.HEARD)
            {
                continue;
            }
            out.add(n);
        }
        out.sort(Comparator.comparing((Nation n) -> n.name == null ? "" : n.name).thenComparing(n -> n.id));
        return out;
    }

    /** True when the panel may show anything about {@code target} to {@code viewer} (the own faction included). */
    public static boolean mayView(final WorldState state, final Nation target, final String viewer)
    {
        return target != null && !target.ended() && insight(state, target, viewer) >= Diplomacy.HEARD;
    }

    /** Where distances are measured from: the viewer's capital, else the first settlement they own, else null. */
    public static Settlement home(final WorldState state, final String viewer)
    {
        final Nation own = Factions.factionOf(state, viewer);
        if (own != null)
        {
            final Settlement cap = state.settlement(own.capital);
            if (cap != null)
            {
                return cap;
            }
        }
        for (final Settlement s : state.settlements.values())
        {
            if (viewer != null && viewer.equals(s.ownerUuid))
            {
                return s;
            }
        }
        return null;
    }

    /** Straight-line distance in blocks on the x-z plane; -1 when either is missing or they are in other dimensions. */
    public static double distance(final Settlement a, final Settlement b)
    {
        if (a == null || b == null || a.dimension == null || !a.dimension.equals(b.dimension))
        {
            return -1;
        }
        final double dx = a.x - b.x;
        final double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** True when the viewer or a member of their faction has been to the settlement (exact location known). */
    public static boolean visited(final WorldState state, final Settlement s, final String viewer)
    {
        if (s == null)
        {
            return false;
        }
        if (viewer != null && viewer.equals(s.ownerUuid))
        {
            return true;
        }
        for (final String h : holders(state, viewer))
        {
            if (s.visitedBy.contains(h))
            {
                return true;
            }
        }
        final Nation own = Factions.factionOf(state, viewer);
        return own != null && own.id.equals(s.nation);
    }

    /** A coordinate rounded to the nearest {@link #APPROX_BLOCKS} (spec 02: "approximate location, exact once visited"). */
    public static int approx(final int coordinate)
    {
        return (int) Math.round(coordinate / (double) APPROX_BLOCKS) * APPROX_BLOCKS;
    }

    /** Population as shown to others: exact for the own faction, else rounded to the nearest 5 ("about"). */
    public static int shownPopulation(final int population, final boolean exact)
    {
        return exact ? population : (int) Math.round(population / 5.0) * 5;
    }

    /** Total population and strength of the faction's standing settlements. */
    public static int population(final WorldState state, final Nation n)
    {
        int total = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            total += Math.max(0, s.population);
        }
        return total;
    }

    /** Military strength estimate: the sum of {@link Strength#of} over the faction's standing settlements. */
    public static int strength(final WorldState state, final Nation n)
    {
        int total = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            total += Strength.of(s);
        }
        return total;
    }

    // ------------------------------------------------------------------------------------------------ pins

    /** Pinned favourites are kept per player in the save. Returns true when the faction is pinned afterwards. */
    public static boolean togglePin(final WorldState state, final String viewer, final String factionId)
    {
        final List<String> pins = state.factionPins.computeIfAbsent(viewer, k -> new ArrayList<>());
        if (pins.remove(factionId))
        {
            if (pins.isEmpty())
            {
                state.factionPins.remove(viewer);
            }
            return false;
        }
        pins.add(factionId);
        return true;
    }

    public static boolean pinned(final WorldState state, final String viewer, final String factionId)
    {
        final List<String> pins = state.factionPins.get(viewer);
        return pins != null && pins.contains(factionId);
    }
}
