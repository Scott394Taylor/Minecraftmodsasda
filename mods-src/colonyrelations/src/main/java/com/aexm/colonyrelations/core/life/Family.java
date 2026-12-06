package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.core.RelationsService;
import com.minecolonies.api.colony.CitizenNameFile;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.util.Tuple;
import net.minecraft.core.particles.ParticleTypes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Phase 4 family: adoption (spec 5 "any married couple can adopt an unhoused/orphaned child via event", event 10)
 * and the leader's household children (spec 6).
 * <p>
 * Family is MineColonies' own data (parents by name, children and siblings by id, ground truth #5), so an adoption
 * writes it with the same public {@code ICitizenData} calls ReproductionManager uses for a birth (setParents,
 * addChildren, addSiblings). The child then counts as family everywhere, RomanceGate included, and the links stay
 * valid MineColonies data if this mod is removed.
 */
public final class Family
{
    private static final Random RANDOM = new Random();

    private Family()
    {
    }

    private static PartyRef c(final RelationsService svc, final int id)
    {
        return PartyRef.citizen(svc.colony().getID(), id);
    }

    public static String adoptedKey(final int childId)
    {
        return LifeEngine.single("adopted", childId);
    }

    // ---- who needs a home ----------------------------------------------------------------------------------------------

    /** True when none of the child's parents (by name, as MineColonies stores them) is a living citizen here. */
    public static boolean orphaned(final IColony colony, final ICitizenData child)
    {
        final Tuple<String, String> parents = child.getParents();
        if (parents == null)
        {
            return true;
        }
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (c.getId() != child.getId() && !c.getName().isEmpty() && (c.getName().equals(parents.getA()) || c.getName().equals(parents.getB())))
            {
                return false;
            }
        }
        return true;
    }

    /** Children who are orphaned or have no home and have not been adopted yet (spec 5: "an unhoused/orphaned child"). */
    public static List<ICitizenData> adoptable(final RelationsService svc)
    {
        final List<ICitizenData> out = new ArrayList<>();
        for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
        {
            if (c.isChild() && svc.book().mark(adoptedKey(c.getId()), -1) < 0
                && (c.getHomeBuilding() == null || orphaned(svc.colony(), c)))
            {
                out.add(c);
            }
        }
        return out;
    }

    /** Married citizen couples, each pair once as [lower id, higher id]. */
    public static List<int[]> marriedCouples(final RelationsService svc)
    {
        final List<int[]> out = new ArrayList<>();
        final ServiceRelations rel = new ServiceRelations(svc);
        for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
        {
            if (c.isChild())
            {
                continue;
            }
            for (final int other : rel.known(c.getId()))
            {
                if (other > c.getId() && svc.citizen(other) != null && rel.state(c.getId(), other) == RomanticState.MARRIED)
                {
                    out.add(new int[] {c.getId(), other});
                }
            }
        }
        return out;
    }

    /**
     * Adoption Request, "place with another family": another married couple whose home has a free bed, the one with
     * the fewest children first. Empty if there is none.
     */
    public static List<Integer> otherFamily(final RelationsService svc, final List<Integer> notThese, final int childId)
    {
        int[] best = null;
        int bestKids = Integer.MAX_VALUE;
        for (final int[] couple : marriedCouples(svc))
        {
            if (notThese.contains(couple[0]) || notThese.contains(couple[1]) || couple[0] == childId || couple[1] == childId)
            {
                continue;
            }
            final ICitizenData a = svc.citizen(couple[0]);
            final ICitizenData b = svc.citizen(couple[1]);
            if (a == null || b == null || !(Housing.hasFreeBed(a.getHomeBuilding()) || Housing.hasFreeBed(b.getHomeBuilding())))
            {
                continue;
            }
            final int kids = a.getChildren().size() + b.getChildren().size();
            if (kids < bestKids)
            {
                best = couple;
                bestKids = kids;
            }
        }
        return best == null ? List.of() : List.of(best[0], best[1]);
    }

    // ---- adoption ------------------------------------------------------------------------------------------------------

    /**
     * The child becomes the parents' child: MineColonies family links, our records (spec 5: "New child starts Family,
     * Affinity 60, Trust 70 toward each parent"), a home with them if one of their homes has a bed, and a permanent
     * memory. {@code leader} is a player parent (the Leader's Household): their name goes in as a parent and the child
     * starts at Loyalty 80 toward them (spec 6); {@code home} is where the child should live (the household), else
     * the first parent's home with a free bed.
     *
     * @return true if the child was adopted.
     */
    public static boolean adopt(final RelationsService svc, final int childId, final List<Integer> parentIds, @Nullable final UUID leader,
        @Nullable final IBuilding home, final long day)
    {
        final ICitizenData child = svc.citizen(childId);
        if (child == null || !child.isChild() || (parentIds.isEmpty() && leader == null))
        {
            return false;
        }
        final List<ICitizenData> parents = new ArrayList<>();
        for (final int id : parentIds)
        {
            final ICitizenData p = svc.citizen(id);
            if (p != null && !p.isChild() && p.getId() != childId && !parents.contains(p))
            {
                parents.add(p);
            }
        }
        if (parents.isEmpty() && leader == null)
        {
            return false;
        }
        final String leaderName = leader == null ? "" : LifePaths.name(svc, PartyRef.player(leader));
        final String first = parents.isEmpty() ? leaderName : parents.get(0).getName();
        final String second = parents.size() > 1 ? parents.get(1).getName() : parents.isEmpty() ? "" : leaderName;
        link(svc, child, parents, first, second);
        final Reason family = Reason.of(ColonyRelations.MOD_ID + ":adopted");
        final PartyRef kid = c(svc, childId);
        for (final ICitizenData parent : parents)
        {
            bond(svc, kid, c(svc, parent.getId()), family);
            svc.remember(kid, c(svc, parent.getId()), ColonyRelations.MOD_ID + ":adopted", 1, true);
            svc.remember(c(svc, parent.getId()), kid, ColonyRelations.MOD_ID + ":adopted", 1, true);
        }
        if (leader != null)
        {
            bond(svc, kid, PartyRef.player(leader), family);
            svc.setStat(kid, PartyRef.player(leader), Stat.LOYALTY, 80f, family);
            svc.remember(kid, PartyRef.player(leader), ColonyRelations.MOD_ID + ":adopted", 1, true);
        }
        if (home == null || !Housing.moveInto(child, home))
        {
            for (final ICitizenData parent : parents)
            {
                if (Housing.moveInto(child, parent.getHomeBuilding()))
                {
                    break;
                }
            }
        }
        svc.book().setMark(adoptedKey(childId), day);
        // Known to the birth check, so no late "new arrival" for this child.
        svc.book().setMark(LifeEngine.single("kid", childId), 1);
        svc.markDirty();
        LifePaths.particles(svc, childId, ParticleTypes.HEART, 4);
        LifePaths.say(svc, "colonyrelations.life.adopted", child.getName(), first, second.isEmpty() ? first : second);
        return true;
    }

    /** The MineColonies family links of a birth (ReproductionManager#trySpawnChild), for an adoption. */
    private static void link(final RelationsService svc, final ICitizenData child, final List<ICitizenData> parents, final String first, final String second)
    {
        child.setParents(first, second);
        for (final ICitizenData parent : parents)
        {
            for (final int sibling : parent.getChildren())
            {
                final ICitizenData s = svc.citizen(sibling);
                if (sibling != child.getId() && s != null)
                {
                    if (!child.getSiblings().contains(sibling))
                    {
                        child.addSiblings(sibling);
                    }
                    if (!s.getSiblings().contains(child.getId()))
                    {
                        s.addSiblings(child.getId());
                        s.markDirty(0);
                    }
                }
            }
            if (!parent.getChildren().contains(child.getId()))
            {
                parent.addChildren(child.getId());
            }
            parent.markDirty(0);
        }
        child.markDirty(0);
    }

    private static void bond(final RelationsService svc, final PartyRef kid, final PartyRef parent, final Reason reason)
    {
        for (final PartyRef[] dir : new PartyRef[][] {{kid, parent}, {parent, kid}})
        {
            if (dir[0].isPlayer())
            {
                continue;
            }
            svc.setStat(dir[0], dir[1], Stat.FAMILIARITY, Math.max(50f, svc.get(dir[0], dir[1]).get(Stat.FAMILIARITY)), reason);
            svc.setStat(dir[0], dir[1], Stat.AFFINITY, Math.max(60f, svc.get(dir[0], dir[1]).get(Stat.AFFINITY)), reason);
            svc.setStat(dir[0], dir[1], Stat.TRUST, Math.max(70f, svc.get(dir[0], dir[1]).get(Stat.TRUST)), reason);
        }
    }

    // ---- the leader's children -----------------------------------------------------------------------------------------

    /**
     * Spec 6: a child citizen for the leader and their spouse, with the leader's surname, living in the Leader's
     * Household. Made the way ReproductionManager#trySpawnChild makes a newborn (createAndRegisterCivilianData, skills
     * from the parent, setIsChild, family links, generateName, a home, spawnOrCreateCitizen); only when the colony
     * has room for one more citizen.
     *
     * @return the new child, or null if the colony is full or something failed (logged).
     */
    @Nullable
    public static ICitizenData leaderChild(final RelationsService svc, final UUID leader, final int spouseId, final IBuilding home, final String surname,
        final long day)
    {
        final IColony colony = svc.colony();
        final ICitizenData spouse = svc.citizen(spouseId);
        if (spouse == null || colony.getCitizenManager().getCurrentCitizenCount() >= colony.getCitizenManager().getMaxCitizens()
            || !Housing.hasFreeBed(home))
        {
            return null;
        }
        try
        {
            final ICitizenData child = colony.getCitizenManager().createAndRegisterCivilianData();
            child.getCitizenSkillHandler().init(colony, spouse, null, RANDOM);
            child.setIsChild(true);
            child.generateName(RANDOM, spouse.getName(), spouse.getName(), colony.getCitizenNameFile());
            child.setName(withSurname(child.getName(), surname, colony.getCitizenNameFile()));
            final String leaderName = LifePaths.name(svc, PartyRef.player(leader));
            link(svc, child, List.of(spouse), spouse.getName(), leaderName);
            child.setSuffix(spouse.getTextureSuffix());
            Housing.moveInto(child, home);
            colony.getCitizenManager().spawnOrCreateCitizen(child, colony.getWorld(), home.getPosition());
            // Known to the birth check (no colony "new arrival" for it; the household event is raised instead).
            svc.book().setMark(LifeEngine.single("kid", child.getId()), 1);
            svc.book().setMark(LifeEngine.single("leaderchild", child.getId()), day);
            final Reason family = Reason.of(ColonyRelations.MOD_ID + ":family");
            final PartyRef kid = c(svc, child.getId());
            bond(svc, kid, c(svc, spouseId), family);
            bond(svc, kid, PartyRef.player(leader), family);
            svc.setStat(kid, PartyRef.player(leader), Stat.LOYALTY, 80f, family);
            svc.markDirty();
            return child;
        }
        catch (final RuntimeException e)
        {
            ColonyRelations.LOGGER.error("[colonyrelations] could not create the leader's child in colony {}", colony.getID(), e);
            return null;
        }
    }

    /**
     * The generated name with its family name replaced by {@code surname}: the last word for western name files, the
     * first word for eastern ones (CitizenNameFile#order). A blank surname keeps the name.
     */
    public static String withSurname(final String name, final String surname, @Nullable final CitizenNameFile file)
    {
        final String clean = surname == null ? "" : surname.strip();
        if (clean.isEmpty() || name == null || name.isBlank())
        {
            return name;
        }
        final String[] words = name.strip().split(" ");
        if (words.length < 2)
        {
            return name + " " + clean;
        }
        final boolean eastern = file != null && file.order == CitizenNameFile.NameOrder.EASTERN;
        words[eastern ? 0 : words.length - 1] = clean;
        return String.join(" ", words);
    }
}
