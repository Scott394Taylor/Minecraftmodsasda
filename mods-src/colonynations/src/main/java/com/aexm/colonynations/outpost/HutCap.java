package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Phase 1b: the rules that hold a real outpost colony to its caps (docs/outposts/design.md sections 5.2, 5.3, 5.4 and 6).
 * Pure: the server side ({@code core/OutpostColonies}) reads MineColonies' buildings, ranks and citizens, asks these
 * methods what to do, and does it.
 * <ul>
 *   <li>{@link #verdict}: whether a hut that just entered the colony stays, or is undone (not on the government's list,
 *       or one counted hut too many). The newest hut is the one undone (design 5.3).</li>
 *   <li>{@link #permissions}: which ranks get MineColonies' {@code PLACE_HUTS} switched off at the cap and back on below
 *       it (design 5.2). Only ranks that had it are switched off, and they are remembered so exactly those come back;
 *       below the cap Officer (MineColonies' default holder) is switched on too.</li>
 *   <li>{@link #excess}: how many people are above the population cap (design 6 step 4).</li>
 *   <li>{@link #levelRefused}: whether a build or upgrade work order goes past the building's outpost level cap (design
 *       5.4 and 5.5, R-O11; Phase 1b part 2).</li>
 * </ul>
 */
public final class HutCap
{
    private HutCap()
    {
    }

    /** What happens to a hut that just entered an outpost colony. */
    public enum Verdict
    {
        /** It stays. */
        KEEP,
        /** Not on the government's list of outpost buildings (design 5.4), or never allowed (tavern, gatehouse). */
        NOT_ALLOWED,
        /** One counted hut too many (design 5.3). */
        OVER_CAP
    }

    /**
     * @param added   the hut that entered (its MineColonies id, and whether it is a child such as a Barracks Tower)
     * @param counted counted huts of the colony with the new one included (design 5.1)
     */
    public static Verdict verdict(final Content content, final String government, final Outposts.Hut added, final int counted,
        final Outposts.Settings set)
    {
        if (added == null || added.type() == null)
        {
            return Verdict.KEEP;
        }
        // A child belongs to its parent (allowed or not, the parent is judged), helpers are not huts, the hub is the hub.
        if (added.child() || Outposts.HELPERS.contains(added.type()) || Outposts.HUB.equals(added.type()))
        {
            return Verdict.KEEP;
        }
        if (!Outposts.allowed(content, government, added.type()))
        {
            return Verdict.NOT_ALLOWED;
        }
        return counted > Math.max(0, set.buildingCap()) ? Verdict.OVER_CAP : Verdict.KEEP;
    }

    /** True when no further counted hut may be placed (design 5.2: "At 3 counted huts"). */
    public static boolean full(final int counted, final Outposts.Settings set)
    {
        return counted >= Math.max(0, set.buildingCap());
    }

    /** One colony rank and whether it may place huts now. */
    public record RankState(int id, boolean placeHuts)
    {
    }

    /** Ranks to switch, and the ranks to remember as switched off by Colony Nations afterwards. */
    public record Plan(List<Integer> switchOff, List<Integer> switchOn, List<Integer> remembered)
    {
        public boolean changes()
        {
            return !switchOff.isEmpty() || !switchOn.isEmpty();
        }
    }

    /**
     * Design 5.2. {@code enforce} false (config {@code outposts.capEnforcement} off): every remembered rank is switched
     * back on and nothing is switched off, so switching the option off and loading the world once undoes all of it
     * (the uninstall path). Otherwise, at the cap every rank that may place huts is switched off and remembered; below
     * it the remembered ranks and Officer are switched back on.
     *
     * @param ranks      the colony's ranks with their current {@code PLACE_HUTS}
     * @param remembered ranks Colony Nations switched off before (the record's {@code placeHutsOff})
     * @param officer    id of the colony's Officer rank, or -1
     */
    public static Plan permissions(final boolean enforce, final boolean full, final Collection<RankState> ranks,
        final Collection<Integer> remembered, final int officer)
    {
        final List<Integer> off = new ArrayList<>();
        final List<Integer> on = new ArrayList<>();
        final Set<Integer> keep = new LinkedHashSet<>(remembered == null ? List.of() : remembered);
        if (enforce && full)
        {
            for (final RankState r : ranks)
            {
                if (r.placeHuts())
                {
                    off.add(r.id());
                    keep.add(r.id());
                }
            }
            return new Plan(off, on, new ArrayList<>(keep));
        }
        for (final RankState r : ranks)
        {
            if (!r.placeHuts() && (keep.contains(r.id()) || (enforce && r.id() == officer)))
            {
                on.add(r.id());
            }
        }
        return new Plan(off, on, new ArrayList<>());
    }

    /** People above the outpost's cap (design 6 step 4): free citizens (not captives) minus the cap, at least 0. */
    public static int excess(final int freeCitizens, final int cap)
    {
        return Math.max(0, freeCitizens - Math.max(1, cap));
    }

    /**
     * Design 5.5 (R-O11): a build or upgrade work order whose target level is above the building's outpost cap (the hub
     * {@code hubMaxLevel}, default 3; others their list entry, design 5.4) is removed. Buildings without a cap here (not
     * on the list, so already taken down by {@link #verdict}; helpers and child buildings) are left alone.
     */
    public static boolean levelRefused(final Content content, final String government, final String type, final int targetLevel,
                                       final Outposts.Settings set)
    {
        if (type == null)
        {
            return false;
        }
        if (!Outposts.HUB.equals(type) && content.outpostBuildings(government).entry(type) == null)
        {
            return false;
        }
        return targetLevel > Outposts.levelCap(content, government, type, set);
    }
}
