package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.Strength;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.managers.interfaces.ICitizenManager;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.entity.citizen.citizenhandlers.ICitizenSkillHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Keeps a real AI town alive while a player is near (Scott, 2026-12-05: "the towns should be fully functional").
 * MineColonies itself runs the citizens (jobs, building, sleeping); this fills the gaps a missing human owner leaves:
 * <ul>
 *   <li>Moving in: citizens are added until the colony has min(abstract population, beds) of them, at most
 *       {@code newCitizensPerRun} per update. By itself MineColonies only fills a colony up to its first
 *       {@code initialCitizenAmount} citizens; more come from births or from visitors a player recruits.</li>
 *   <li>Moving out (Phase 2): if the town shrank while nobody was there (famine, emigration), citizens without a job
 *       leave until the colony is back at max(abstract population, initialCitizenAmount), at most
 *       {@code newCitizensPerRun} per update. They are removed, never killed; workers are never removed.</li>
 *   <li>Food: a citizen with saturation below 10 (of 20) and no food in its inventory gets up to 4 bread, paid from
 *       the town's abstract food stock (1 stock unit = 16 items). If the stock is empty, a starving citizen (below 4)
 *       still gets 1 bread: the town scrapes by.</li>
 *   <li>Skills: if a citizen's average skill is below the town's {@link Strength#skillTarget}, every skill is raised by
 *       the difference, which keeps the citizen's strong and weak skills. Skills are never lowered.</li>
 * </ul>
 * Government Phase 7 part 3 (design 25.1): captive citizens ({@link CaptiveKeeper}) are not the town's people. Every
 * count above is of free citizens, the free people fill the beds the captives do not take, a captive never moves out
 * here and is never trained (its skills stay below the free citizens').
 * Runs every {@code townLifeIntervalTicks} for awake towns, and once when a town wakes.
 */
final class TownKeeper
{
    static final double FED_BELOW = 10;
    static final double STARVING_BELOW = 4;
    static final int BREAD_PER_CITIZEN = 4;
    static final double ITEMS_PER_UNIT = 16;

    record Result(int moved, int left, int fed, int trained)
    {
    }

    private TownKeeper()
    {
    }

    static void tick(final NationsService service, final Set<String> awake, final long ticks)
    {
        if (!NationsConfig.TOWN_LIFE.get() || ticks % NationsConfig.TOWN_LIFE_INTERVAL.get() != 0)
        {
            return;
        }
        for (final String id : List.copyOf(awake))
        {
            final Settlement s = service.state().settlement(id);
            if (s != null)
            {
                runSafely(service, s);
            }
        }
    }

    static void runSafely(final NationsService service, final Settlement s)
    {
        if (!NationsConfig.TOWN_LIFE.get() || s.playerOwned || s.state != SettlementState.REAL)
        {
            return;
        }
        final IColony colony = RealColonies.colony(s);
        if (colony == null || !colony.isActive())
        {
            return;
        }
        try
        {
            final Result r = run(service.state(), s, colony);
            if (r.moved() + r.left() + r.fed() + r.trained() > 0)
            {
                service.markDirty();
                ColonyNations.LOGGER.debug("[colonynations] {}: {} moved in, {} left, {} fed, {} trained", s.name, r.moved(), r.left(), r.fed(),
                    r.trained());
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.warn("[colonynations] town life for {} failed: {}", s.name, e.toString());
        }
    }

    static Result run(final WorldState state, final Settlement s, final IColony colony)
    {
        final ICitizenManager citizens = colony.getCitizenManager();
        int moved = 0;
        // Government Phase 7 part 3 (design 25.1): captive citizens are not the town's free people. They have their
        // share of the beds (CaptiveKeeper brings them), and the free people the rest.
        final int captives = CaptiveCitizens.count(state, s.id);
        final int free = citizens.getCurrentCitizenCount() - captives;
        final int beds = citizens.getMaxCitizens();
        final int target = com.aexm.colonynations.outpost.Outposts.isOutpost(s)
            // Outposts (design 6): garrison and staff only, at most the population cap. Their huts (5.4) have no residence,
            // so the staff move in without a bed (MineColonies' homelessness, D-O33); MOVE_IN is off, so nobody else comes.
            ? Math.min(Math.max(0, s.population), com.aexm.colonynations.outpost.Outposts.populationCap(s))
            : Math.min(Math.max(0, s.population), Math.max(0, beds - CaptiveCitizens.wanted(state, s, beds, free)));
        final int missing = target - free;
        if (missing > 0 && colony.getServerBuildingManager().hasTownHall())
        {
            final BlockPos hall = colony.getServerBuildingManager().getTownHall().getPosition();
            for (int i = 0; i < Math.min(missing, NationsConfig.NEW_CITIZENS_PER_RUN.get()); i++)
            {
                final ICitizenData added = citizens.spawnOrCreateCivilian((ICitizenData) null, colony.getWorld(), new ArrayList<>(List.of(hall)), true);
                if (added == null)
                {
                    break;
                }
                moved++;
            }
        }

        int left = 0;
        final int floor = Math.max(Math.max(0, s.population), IMinecoloniesAPI.getInstance().getConfig().getServer().initialCitizenAmount.get());
        int excess = free - floor;
        for (final ICitizenData c : List.copyOf(citizens.getCitizens()))
        {
            if (excess <= 0 || left >= NationsConfig.NEW_CITIZENS_PER_RUN.get())
            {
                break;
            }
            if (c.getJob() == null && c.getWorkBuilding() == null && !c.isChild() && !CaptiveCitizens.isCaptive(state, c.getUUID().toString()))
            {
                c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                citizens.removeCivilian(c);
                left++;
                excess--;
            }
        }

        int fed = 0;
        double stock = s.stock(Resource.FOOD);
        for (final ICitizenData c : citizens.getCitizens())
        {
            if (c.getSaturation() >= FED_BELOW || hasFood(c.getInventory()))
            {
                continue;
            }
            int bread = (int) Math.min(BREAD_PER_CITIZEN, Math.floor(stock * ITEMS_PER_UNIT + 1e-9));
            final boolean charity = bread <= 0;
            if (charity)
            {
                if (c.getSaturation() >= STARVING_BELOW)
                {
                    continue;
                }
                bread = 1;
            }
            final ItemStack rest = ItemHandlerHelper.insertItemStacked(c.getInventory(), new ItemStack(Items.BREAD, bread), false);
            final int given = bread - rest.getCount();
            if (given > 0)
            {
                fed++;
                if (!charity)
                {
                    stock = Math.max(0, stock - given / ITEMS_PER_UNIT);
                }
            }
        }
        s.setStock(Resource.FOOD, stock);

        int trained = 0;
        if (NationsConfig.TRAIN_CITIZENS.get())
        {
            final int skill = Strength.skillTarget(s);
            for (final ICitizenData c : citizens.getCitizens())
            {
                // Captives are not trained (CaptiveKeeper holds their skills below the free citizens', design 25.3).
                if (!CaptiveCitizens.isCaptive(state, c.getUUID().toString()) && raiseSkills(c.getCitizenSkillHandler(), skill))
                {
                    c.markDirty(40);
                    trained++;
                }
            }
        }
        return new Result(moved, left, fed, trained);
    }

    private static boolean hasFood(final IItemHandler inventory)
    {
        for (int i = 0; i < inventory.getSlots(); i++)
        {
            final ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty() && stack.has(DataComponents.FOOD))
            {
                return true;
            }
        }
        return false;
    }

    /** Raises every skill by (target - average) when the average is below target. Returns true if anything changed. */
    static boolean raiseSkills(final ICitizenSkillHandler skills, final int target)
    {
        double sum = 0;
        final Skill[] all = Skill.values();
        for (final Skill k : all)
        {
            sum += skills.getLevel(k);
        }
        final int by = (int) Math.round(target - sum / all.length);
        if (by <= 0)
        {
            return false;
        }
        for (final Skill k : all)
        {
            skills.incrementLevel(k, by);
        }
        return true;
    }
}
