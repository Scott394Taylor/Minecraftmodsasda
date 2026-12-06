package com.aexm.colonyrelations.core.romance;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.life.Family;
import com.aexm.colonyrelations.core.life.Housing;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.life.Moods;
import com.aexm.colonyrelations.events.EventService;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * The Leader's Household (spec 6): the leader names one Residence their household. Their spouse lives there when it
 * has room, an adopted child moves in, and with {@code leaderHouseholdChildren} on a child arrives after 10 married
 * days with Romance above 70 ("New Arrival" announcement, here the personal event {@code household_arrival}).
 * Leader actions belong to the colony owner (spec 6), so only the owner can name a household.
 */
public final class Household
{
    /** Spec 6: the first child after 10 married days. Ours: the next one no sooner than 20 days after the last. */
    public static final int FIRST_CHILD_DAYS = 10;
    public static final int NEXT_CHILD_DAYS = 20;
    /** Spec 6: Romance above 70. */
    public static final float CHILD_ROMANCE = 70f;

    private Household()
    {
    }

    public static String key(final UUID player)
    {
        return "household|" + player;
    }

    public static String surnameKey(final UUID player)
    {
        return "surname|" + player;
    }

    public static String weddingDayKey(final UUID player)
    {
        return "pwed|" + player;
    }

    /** The household building, or null if none is named or it is no longer a home. */
    @Nullable
    public static IBuilding home(final RelationsService svc, final UUID player)
    {
        final long packed = svc.book().mark(key(player), Long.MIN_VALUE);
        if (packed == Long.MIN_VALUE)
        {
            return null;
        }
        final IBuilding building = svc.colony().getServerBuildingManager().getBuilding(BlockPos.of(packed));
        return Housing.isHome(building) ? building : null;
    }

    /** Names a Residence the Leader's Household; the spouse moves in if there is room. False if it is not a home. */
    public static boolean set(final RelationsService svc, final UUID player, final IBuilding building)
    {
        if (!Housing.isHome(building) || !player.equals(svc.colony().getPermissions().getOwner()))
        {
            return false;
        }
        svc.book().setMark(key(player), building.getPosition().asLong());
        svc.markDirty();
        final Integer spouse = PlayerMarriage.spouses(svc).get(player);
        final ICitizenData data = spouse == null ? null : svc.citizen(spouse);
        if (data != null)
        {
            Housing.moveInto(data, building);
        }
        return true;
    }

    /** The surname of the leader's children: the one set with the command, else the player's name. */
    public static String surname(final RelationsService svc, final UUID player)
    {
        final String set = svc.book().note(surnameKey(player));
        return set != null ? set : LifePaths.name(svc, PartyRef.player(player));
    }

    /**
     * The leader adopts a child into the household (spec 6, "children via adoption"): their spouse in this colony, if
     * any, is the other parent. Spec 7 (event 10) numbers: parents +12 happiness, the child +5; for 7 days as in spec 5.
     */
    public static boolean adopt(final RelationsService svc, final UUID player, final int childId)
    {
        final IBuilding home = home(svc, player);
        if (home == null || !Housing.hasFreeBed(home) || !player.equals(svc.colony().getPermissions().getOwner()))
        {
            return false;
        }
        final Integer spouse = PlayerMarriage.spouses(svc).get(player);
        final long day = svc.today();
        if (!Family.adopt(svc, childId, spouse == null ? java.util.List.of() : java.util.List.of(spouse), player, home, day))
        {
            return false;
        }
        if (spouse != null)
        {
            Moods.happy(svc, spouse, "adopted", 12f, 7, false, day);
        }
        Moods.happy(svc, childId, "adopted", 5f, 7, false, day);
        return true;
    }

    /** Once a colony day, for the colony owner married to a citizen here: spouse at home, and maybe a child. */
    public static void daily(final RelationsService svc, final long day)
    {
        final UUID owner = svc.colony().getPermissions().getOwner();
        final Integer spouseId = owner == null ? null : PlayerMarriage.spouses(svc).get(owner);
        if (spouseId == null)
        {
            return;
        }
        final long wedded = svc.book().mark(weddingDayKey(owner), Long.MIN_VALUE);
        if (wedded == Long.MIN_VALUE)
        {
            // Married before 0.4.0: the count starts today.
            svc.book().setMark(weddingDayKey(owner), day);
            svc.markDirty();
            return;
        }
        final IBuilding home = home(svc, owner);
        final ICitizenData spouse = svc.citizen(spouseId);
        if (home == null || spouse == null)
        {
            return;
        }
        Housing.moveInto(spouse, home);
        if (!RelationsConfig.LEADER_HOUSEHOLD_CHILDREN.get() || day - wedded < FIRST_CHILD_DAYS
            || svc.get(PartyRef.citizen(svc.colony().getID(), spouseId), PartyRef.player(owner)).get(Stat.ROMANCE) <= CHILD_ROMANCE
            || svc.book().mark(nextChildKey(owner), Long.MIN_VALUE) > day)
        {
            return;
        }
        final ICitizenData child = Family.leaderChild(svc, owner, spouseId, home, surname(svc, owner), day);
        if (child == null)
        {
            return;
        }
        svc.book().setMark(nextChildKey(owner), day + NEXT_CHILD_DAYS);
        svc.markDirty();
        Moods.happy(svc, spouseId, "new_child", 8f, 7, false, day);
        LifePaths.say(svc, "colonyrelations.life.leader_child", spouse.getName(), child.getName());
        final Map<String, String> roles = PlayerMarriage.personal(spouseId, owner);
        roles.put("child", "c:" + child.getId());
        EventService.fire(svc, ColonyRelations.MOD_ID + ":household_arrival", roles, Map.of("name", child.getName()), day);
    }

    public static String nextChildKey(final UUID player)
    {
        return "pchild|" + player;
    }

    /** A line for the Social tab: where the household is, or that none is named. */
    public static Component describe(final RelationsService svc, final UUID player)
    {
        final IBuilding home = home(svc, player);
        if (home == null)
        {
            return Component.translatable("colonyrelations.social.household_none");
        }
        final BlockPos pos = home.getPosition();
        return Component.translatable("colonyrelations.social.household",
            Component.translatable(home.getBuildingDisplayName()), home.getBuildingLevel(),
            pos.getX() + " " + pos.getY() + " " + pos.getZ());
    }
}
