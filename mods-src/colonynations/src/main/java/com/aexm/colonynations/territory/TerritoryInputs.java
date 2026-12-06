package com.aexm.colonynations.territory;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExpansionDriveDef;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds each faction's {@link Influence.FactionInput} for one dimension from the world state (spec 03 sections 2.2
 * and 2.5; docs/territory/design.md section 3.1). Pure.
 * <ul>
 *   <li>Every settlement of a faction that has not ended is a source, except ruins; abstract (simulated) settlements
 *       count, because they exist politically before their blocks do.</li>
 *   <li>Strength: {@link Influence#strength} with the settlement's tier, capital flag and population, the faction's
 *       Stability (50 without a government) and its government's expansion drive (moderate, 1 x 1, without data).</li>
 *   <li>Naval capacity: {@link #naval}.</li>
 *   <li>Roads: every finished {@link FactionRoad} between two of its settlements, drawn chunk by chunk.</li>
 *   <li>Colonies: the MineColonies colony id of each real settlement, so its claimed chunks are forced inside.</li>
 * </ul>
 */
public final class TerritoryInputs
{
    private TerritoryInputs()
    {
    }

    public static ExpansionDriveDef drive(final Content content, final Nation n)
    {
        final ExpansionDriveDef d = n.government == null || content == null ? null : content.expansionDrives.get(n.government);
        if (d != null)
        {
            return d;
        }
        final ExpansionDriveDef neutral = new ExpansionDriveDef();
        neutral.id = n.government == null ? "none" : n.government;
        return neutral;
    }

    /**
     * Naval capacity (spec 03 section 2.1): the government's expansion drive says so (Jarldom, Merchant Republic, Polis),
     * or the faction's government has the Seafaring trait. Ports and harbours count once a building for them exists
     * (docs/territory/risks-and-questions.md R-T7).
     */
    public static boolean naval(final ExpansionDriveDef drive, final Nation n)
    {
        return drive.naval || n.gov != null && n.gov.traits != null && n.gov.traits.contains(SEAFARING);
    }

    /** Government trait id that gives naval capacity. */
    public static final String SEAFARING = "seafaring";

    public static List<Influence.FactionInput> build(final WorldState state, final Content content, final Influence.Params p,
                                                     final String dimension, final long day)
    {
        final List<Influence.FactionInput> out = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (n.ended())
            {
                continue;
            }
            final ExpansionDriveDef drive = drive(content, n);
            final Influence.FactionInput f = new Influence.FactionInput(n.id, Influence.lambda(p, drive.reach), naval(drive, n));
            final double stability = n.gov == null ? 50 : n.gov.stability;
            for (final String sid : n.settlements)
            {
                final Settlement s = state.settlements.get(sid);
                if (s == null || s.state == SettlementState.RUIN || !dimension.equals(s.dimension))
                {
                    continue;
                }
                final double strength = Influence.strength(p, s.tier.ordinal(), sid.equals(n.capital), s.population, drive.strength, stability);
                f.sources.add(new Influence.Source(sid, s.x >> 4, s.z >> 4, strength));
                if (s.colonyId >= 0)
                {
                    f.colonies.add(s.colonyId);
                }
            }
            for (final FactionRoad r : n.roads)
            {
                if (day < r.doneDay)
                {
                    continue;
                }
                final Settlement a = state.settlements.get(r.a);
                final Settlement b = state.settlements.get(r.b);
                if (a != null && b != null && dimension.equals(a.dimension) && dimension.equals(b.dimension))
                {
                    line(a.x >> 4, a.z >> 4, b.x >> 4, b.z >> 4, f.roads);
                }
            }
            if (!f.sources.isEmpty())
            {
                out.add(f);
            }
        }
        return out;
    }

    /** Chunks on the straight line between two chunks (Bresenham), added as {@link Grid#key}s. */
    public static void line(int x0, int z0, final int x1, final int z1, final java.util.Set<Long> into)
    {
        final int dx = Math.abs(x1 - x0);
        final int dz = -Math.abs(z1 - z0);
        final int sx = x0 < x1 ? 1 : -1;
        final int sz = z0 < z1 ? 1 : -1;
        int err = dx + dz;
        while (true)
        {
            into.add(Grid.key(x0, z0));
            if (x0 == x1 && z0 == z1)
            {
                break;
            }
            final int e2 = 2 * err;
            if (e2 >= dz)
            {
                err += dz;
                x0 += sx;
            }
            if (e2 <= dx)
            {
                err += dx;
                z0 += sz;
            }
        }
    }
}
