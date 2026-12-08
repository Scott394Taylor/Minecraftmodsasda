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
 *       Stability (50 without a government) and its government's expansion drive (moderate, 1 x 1, without data),
 *       times the drive modifier {@link #driveModifier} (goal, leader traits, Balance of Power; Phase 5).</li>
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
     * or the faction's government has the Seafaring trait. Ports and harbours: see {@link #harbour}
     * (docs/territory/design.md section 11.2).
     */
    public static boolean naval(final ExpansionDriveDef drive, final Nation n)
    {
        return drive.naval || n.gov != null && n.gov.traits != null && n.gov.traits.contains(SEAFARING);
    }

    /** Government trait id that gives naval capacity. */
    public static final String SEAFARING = "seafaring";
    /** Joint project type that is a harbour (or bridge) between two partners. */
    public static final String HARBOUR_PROJECT = "bridge_harbor";
    /** Goal factor tag that says how much a faction's goals favour expansion (goals/*.json {@code factors}). */
    public static final String EXPANSION = "expansion";

    /**
     * Phase 5 (spec 03 section 2.5, "Modifiers"): {@code goalWeight} scales how far the goals' expansion factor moves the
     * drive (0 = not at all); the product is kept within [{@code min}, {@code max}]; {@code harbourNaval}: a finished
     * Bridge or Harbor joint project gives both partners naval capacity. Game balance (config {@code territory.drive}).
     */
    public record DriveParams(double goalWeight, double min, double max, boolean harbourNaval)
    {
        public static DriveParams defaults()
        {
            return new DriveParams(0.3, 0.7, 1.4, true);
        }

        /** No modifier and no harbours: Phase 1 to 4 behaviour. */
        public static DriveParams none()
        {
            return new DriveParams(0, 1, 1, false);
        }
    }

    /**
     * Balance of Power (spec 04) adjusts the drive: a multiplier by faction id, 1 until module 04 sets it. Kept as a hook
     * so module 03 does not depend on 04.
     */
    public static volatile java.util.function.ToDoubleFunction<String> balanceOfPower = id -> 1.0;

    /**
     * The drive modifier of a faction (multiplies its strength):
     * <pre>
     *   goal   = 1 + goalWeight x (expansion factor of its goals - 1)     (Goals.factor; 1 without goals: players)
     *   traits = product over leader traits of (1 + expansionDrive effect) (Ambitious +0.1, Cautious -0.1)
     *   power  = balanceOfPower(faction)                                  (1 until module 04)
     *   modifier = clamp(goal x traits x power, min, max)
     * </pre>
     */
    public static double driveModifier(final Content content, final Nation n, final DriveParams dp)
    {
        if (content == null || n == null)
        {
            return 1.0;
        }
        final double goal = 1 + dp.goalWeight() * (com.aexm.colonynations.faction.Goals.factor(content, n, EXPANSION) - 1);
        double traits = 1;
        if (n.gov != null && n.gov.leaderTraits != null)
        {
            for (final String t : n.gov.leaderTraits)
            {
                final com.aexm.colonynations.data.LeaderTraitDef d = content.leaderTraits.get(t);
                if (d != null)
                {
                    traits *= Math.max(0, 1 + d.effect("expansionDrive"));
                }
            }
        }
        final double power = balanceOfPower.applyAsDouble(n.id);
        return Math.max(dp.min(), Math.min(dp.max(), goal * traits * power));
    }

    /**
     * Ports (spec 03 section 2.1 "naval capacity (a port or harbour, or a seafaring government)"; Phase 5): a finished
     * Bridge or Harbor joint project the faction is a partner of, and which serves it (not held by an enemy in a war).
     * MineColonies 1.1.1420 has no building that marks a port (R-T7, UNVERIFIED), so the joint project is the marker.
     */
    public static boolean harbour(final WorldState state, final Nation n)
    {
        for (final com.aexm.colonynations.project.JointProject p : state.projects)
        {
            if (HARBOUR_PROJECT.equals(p.type) && (n.id.equals(p.a) || n.id.equals(p.b))
                && com.aexm.colonynations.project.Projects.serves(state, p, n.id))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Outposts Phase 3b (design 10.1): S = effects.influence (0.8) x the faction's drive strength for a standing outpost
     * while the module is on; -1 for any other settlement (the tier formula applies).
     */
    public static double outpostStrength(final Content content, final Settlement s, final double driveStrength)
    {
        if (content == null || !com.aexm.colonynations.outpost.Outposts.settings.enabled() || !com.aexm.colonynations.outpost.Outposts.isOutpost(s))
        {
            return -1;
        }
        return content.outpostRules().effects.influence * driveStrength;
    }

    /**
     * Outposts Phase 3c part 2 (design 10.1, 13): how far an outpost's influence reaches, in cost units (chunks over open
     * land; a road chunk costs half): Dmax = lambda x ln(S / I_min) with S = {@link #outpostStrength} of the faction's
     * modified drive strength and lambda from its drive reach. -1 for a settlement that is not an outpost or with the
     * module off.
     */
    public static double outpostReach(final Content content, final Nation n, final Settlement s, final Influence.Params p, final DriveParams dp)
    {
        if (content == null || n == null || s == null)
        {
            return -1;
        }
        final ExpansionDriveDef drive = drive(content, n);
        final double strength = outpostStrength(content, s, drive.strength * driveModifier(content, n, dp));
        return strength < 0 ? -1 : Influence.maxDistance(strength, Influence.lambda(p, drive.reach), p.minInfluence());
    }

    /**
     * The border radius of one holding (a settlement or an outpost) in cost units, about chunks over open land:
     * Dmax = lambda x ln(S / I_min) with the same S as {@link #build} gives it (an outpost's fixed strength, else the tier
     * formula with the capital bonus, population and Stability), kept within {@code maxRadius}. 0 when the source is too
     * weak to own a chunk. Used by {@link ExpansionBorder} (Scott's expansion border).
     */
    public static double borderRadius(final Content content, final Nation n, final Settlement s, final Influence.Params p, final DriveParams dp)
    {
        if (content == null || n == null || s == null)
        {
            return 0;
        }
        final ExpansionDriveDef drive = drive(content, n);
        final double driveStrength = drive.strength * driveModifier(content, n, dp);
        final double stability = n.gov == null ? 50 : n.gov.stability;
        final double fixed = outpostStrength(content, s, driveStrength);
        final double strength = fixed >= 0 ? fixed
            : Influence.strength(p, s.tier.ordinal(), s.id.equals(n.capital), s.population, driveStrength, stability);
        return Math.min(p.maxRadius(), Influence.maxDistance(strength, Influence.lambda(p, drive.reach), p.minInfluence()));
    }

    public static List<Influence.FactionInput> build(final WorldState state, final Content content, final Influence.Params p,
                                                     final String dimension, final long day)
    {
        return build(state, content, p, DriveParams.none(), dimension, day);
    }

    public static List<Influence.FactionInput> build(final WorldState state, final Content content, final Influence.Params p,
                                                     final DriveParams dp, final String dimension, final long day)
    {
        final List<Influence.FactionInput> out = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (n.ended())
            {
                continue;
            }
            final ExpansionDriveDef drive = drive(content, n);
            final boolean naval = naval(drive, n) || dp.harbourNaval() && harbour(state, n);
            final Influence.FactionInput f = new Influence.FactionInput(n.id, Influence.lambda(p, drive.reach), naval);
            final double driveStrength = drive.strength * driveModifier(content, n, dp);
            final double stability = n.gov == null ? 50 : n.gov.stability;
            for (final String sid : n.settlements)
            {
                final Settlement s = state.settlements.get(sid);
                if (s == null || s.state == SettlementState.RUIN || !dimension.equals(s.dimension))
                {
                    continue;
                }
                // Outposts Phase 3b (design 10.1): an outpost is a fixed, smaller source (no tier, population or Stability term).
                final double fixed = outpostStrength(content, s, driveStrength);
                final double strength = fixed >= 0 ? fixed
                    : Influence.strength(p, s.tier.ordinal(), sid.equals(n.capital), s.population, driveStrength, stability);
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
