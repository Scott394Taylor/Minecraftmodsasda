package com.aexm.colonyrelations.core.life;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.colony.buildings.modules.LivingBuildingModule;
import org.jetbrains.annotations.Nullable;

/**
 * Moving citizens between homes (spec 5, shared household). Homes are MineColonies' {@code LivingBuildingModule};
 * a move is the same two calls MineColonies' own "assign citizen to home" message makes
 * (core/network/messages/server/colony/building/home/AssignUnassignMessage: removeCitizen on the old module,
 * assignCitizen on the new one). LivingBuildingModule is a public core class, not API: see the risk register.
 */
public final class Housing
{
    private Housing()
    {
    }

    @Nullable
    private static LivingBuildingModule living(@Nullable final IBuilding building)
    {
        return building == null ? null : building.getModule(LivingBuildingModule.class);
    }

    public static boolean together(final ICitizenData a, final ICitizenData b)
    {
        final IBuilding ha = a.getHomeBuilding();
        final IBuilding hb = b.getHomeBuilding();
        return ha != null && hb != null && ha.getPosition().equals(hb.getPosition());
    }

    private static int freeBeds(final LivingBuildingModule module)
    {
        return module.getModuleMax() - module.getAssignedCitizen().size();
    }

    /** Phase 4 (Adoption Request): the building is a home with a bed for one more. */
    public static boolean hasFreeBed(@Nullable final IBuilding building)
    {
        final LivingBuildingModule module = living(building);
        return module != null && !module.isFull();
    }

    /** Phase 4: moves one citizen into this home if it has a bed for them (an adopted child, the leader's spouse). */
    public static boolean moveInto(final ICitizenData citizen, @Nullable final IBuilding home)
    {
        if (home != null && citizen.getHomeBuilding() != null && citizen.getHomeBuilding().getPosition().equals(home.getPosition()))
        {
            return true;
        }
        return move(citizen, home);
    }

    /** Phase 4 (reassign effect, "home"): the citizen moves to another home with a spare bed, if there is one. */
    public static boolean moveAway(final IColony colony, final ICitizenData citizen)
    {
        final IBuilding elsewhere = spareBedElsewhere(colony, citizen.getHomeBuilding());
        return elsewhere != null && move(citizen, elsewhere);
    }

    /** Is this building a home (has MineColonies' living module)? */
    public static boolean isHome(@Nullable final IBuilding building)
    {
        return living(building) != null;
    }

    private static boolean move(final ICitizenData citizen, @Nullable final IBuilding to)
    {
        final LivingBuildingModule target = living(to);
        if (target == null || target.isFull() || target.hasAssignedCitizen(citizen))
        {
            return false;
        }
        final LivingBuildingModule old = living(citizen.getHomeBuilding());
        if (old != null)
        {
            old.removeCitizen(citizen);
        }
        return target.assignCitizen(citizen);
    }

    private static boolean hasChildAtHome(final ICitizenData parent)
    {
        final LivingBuildingModule home = living(parent.getHomeBuilding());
        if (home != null)
        {
            for (final ICitizenData mate : home.getAssignedCitizen())
            {
                if (mate.isChild() && parent.getChildren().contains(mate.getId()))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** Puts a couple under one roof if any home has the room. Parents with children at home stay put if possible. */
    public static boolean unite(final IColony colony, final ICitizenData a, final ICitizenData b)
    {
        if (together(a, b))
        {
            return true;
        }
        final boolean aFirst = !hasChildAtHome(b);
        final ICitizenData mover = aFirst ? b : a;
        final ICitizenData host = aFirst ? a : b;
        if (move(mover, host.getHomeBuilding()) || move(host, mover.getHomeBuilding()))
        {
            return true;
        }
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values())
        {
            final LivingBuildingModule module = living(building);
            if (module != null && freeBeds(module) >= 2 && move(a, building))
            {
                return move(b, building);
            }
        }
        return false;
    }

    @Nullable
    private static IBuilding spareBedElsewhere(final IColony colony, @Nullable final IBuilding not)
    {
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values())
        {
            final LivingBuildingModule module = living(building);
            if (module != null && !module.isFull() && (not == null || !building.getPosition().equals(not.getPosition())))
            {
                return building;
            }
        }
        return null;
    }

    /**
     * Housing Petition, "move a single citizen out": an adult housemate who is nobody's partner, parent or child
     * here makes room, going to any home with a spare bed (or homeless if there is none), then the couple unites.
     *
     * @return the citizen who moved, or null if nobody could.
     */
    @Nullable
    public static ICitizenData evictFor(final IColony colony, final ICitizenData a, final ICitizenData b)
    {
        for (final ICitizenData host : new ICitizenData[] {a, b})
        {
            final LivingBuildingModule home = living(host.getHomeBuilding());
            if (home == null)
            {
                continue;
            }
            for (final ICitizenData mate : home.getAssignedCitizen())
            {
                if (mate.getId() == a.getId() || mate.getId() == b.getId() || mate.isChild() || mate.getPartner() != null
                    || mate.isRelatedTo(a) || mate.isRelatedTo(b) || a.isRelatedTo(mate) || b.isRelatedTo(mate))
                {
                    continue;
                }
                final IBuilding elsewhere = spareBedElsewhere(colony, host.getHomeBuilding());
                if (elsewhere == null || !move(mate, elsewhere))
                {
                    home.removeCitizen(mate);
                }
                unite(colony, a, b);
                return mate;
            }
        }
        return null;
    }

    /** Separation: one spouse moves out if another home has a bed. */
    public static void split(final IColony colony, final ICitizenData a, final ICitizenData b)
    {
        if (together(a, b))
        {
            final ICitizenData mover = hasChildAtHome(a) ? b : a;
            final IBuilding elsewhere = spareBedElsewhere(colony, mover.getHomeBuilding());
            if (elsewhere != null)
            {
                move(mover, elsewhere);
            }
        }
    }
}
