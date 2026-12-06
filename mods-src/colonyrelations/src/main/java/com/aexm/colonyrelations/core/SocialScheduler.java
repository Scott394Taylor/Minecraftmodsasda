package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.content.JobGroup;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.romance.Dates;
import com.aexm.colonyrelations.core.romance.PlayerMarriage;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Citizen ↔ citizen familiarity (spec section 11 performance model): once per second, each colony evaluates 1/60
 * of its citizens, so every citizen gets one turn per minute.
 * <p>
 * This turn only builds acquaintance: a citizen near others gains Familiarity toward them; coworkers and housemates
 * get a daily bonus. Courtship, dates and the other life paths (Phase 2) run from the same once-a-second pass but on
 * their own in-game clock, one step per in-game hour: see {@link LifePaths}.
 * Measured cost is reported by {@code /colonyrelations debug perf}.
 */
public final class SocialScheduler
{
    private static final int PERIOD_TICKS = 20;
    private static final int SLICES = 60;
    private static final Reason PROXIMITY = Reason.of("colonyrelations:proximity");
    private static final Reason COWORKER = Reason.of("colonyrelations:same_workplace");
    private static final Reason HOUSEMATE = Reason.of("colonyrelations:same_home");

    private static final Map<String, Integer> CURSORS = new HashMap<>();
    private static int tick;
    private static long totalNanos;
    private static long runs;

    private SocialScheduler()
    {
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        if (++tick % PERIOD_TICKS != 0 || !RelationsConfig.loaded())
        {
            return;
        }
        final long start = System.nanoTime();
        try
        {
            for (final IColony colony : IColonyManager.getInstance().getAllColonies())
            {
                runColony(colony);
            }
            // Phase 3: player dates end on time, when either side is gone, or when the player walks away.
            Dates.tick(event.getServer());
        }
        catch (final RuntimeException e)
        {
            ColonyRelations.LOGGER.error("[colonyrelations] social scheduler error", e);
        }
        totalNanos += System.nanoTime() - start;
        runs++;
    }

    /** Average milliseconds per server tick spent here (the scheduler runs every 20th tick). */
    public static double averageMsPerTick()
    {
        return runs == 0 ? 0 : totalNanos / 1e6 / runs / PERIOD_TICKS;
    }

    public static void clear()
    {
        CURSORS.clear();
        totalNanos = 0;
        runs = 0;
    }

    private static void runColony(final IColony colony)
    {
        if (colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        final RelationsService svc = RelationsService.of(colony);
        // Phase 2: the hourly life paths (courtship, weddings, events, moods) keep their own in-game clock.
        LifePaths.tick(svc);
        // Phase 3: a player standing in the colony is "home" for their spouse (the Away rule counts days since then).
        if (colony.getWorld() instanceof ServerLevel level)
        {
            for (final ServerPlayer player : level.players())
            {
                if (colony.isCoordInColony(level, player.blockPosition()))
                {
                    PlayerMarriage.seen(svc, player);
                }
            }
        }

        final List<ICitizenData> citizens = colony.getCitizenManager().getCitizens();
        final int n = citizens.size();
        if (n < 2)
        {
            return;
        }
        final String key = colony.getDimension().location() + "|" + colony.getID();
        final int perRun = (n + SLICES - 1) / SLICES;
        int cursor = CURSORS.getOrDefault(key, 0);
        for (int i = 0; i < perRun; i++)
        {
            cursor = (cursor + 1) % n;
            turn(svc, citizens.get(cursor), citizens);
        }
        CURSORS.put(key, cursor);
    }

    private static void turn(final RelationsService svc, final ICitizenData self, final List<ICitizenData> all)
    {
        final Optional<AbstractEntityCitizen> entity = self.getEntity();
        if (entity.isEmpty() || !entity.get().isAlive())
        {
            return;
        }
        final int colonyId = svc.colony().getID();
        final PartyRef me = PartyRef.citizen(colonyId, self.getId());
        final double range = RelationsConfig.PROXIMITY_RANGE.get();
        final boolean adventurous = svc.traits(self.getId()).contains(Trait.ADVENTUROUS);
        final long today = svc.today();

        for (final ICitizenData other : all)
        {
            if (other.getId() == self.getId())
            {
                continue;
            }
            final PartyRef them = PartyRef.citizen(colonyId, other.getId());
            final RelationshipRecord existing = svc.book().find(me.key(), them.key());
            final boolean daily = existing == null || existing.lastContactDay() < today;

            if (daily && sameBuilding(self.getWorkBuilding(), other.getWorkBuilding()))
            {
                svc.modify(me, them, Stat.FAMILIARITY, 2, COWORKER);
                svc.touch(me, them);
            }
            if (daily && sameBuilding(self.getHomeBuilding(), other.getHomeBuilding()))
            {
                svc.modify(me, them, Stat.FAMILIARITY, 2, HOUSEMATE);
                svc.touch(me, them);
            }
            final Optional<AbstractEntityCitizen> otherEntity = other.getEntity();
            if (otherEntity.isPresent() && otherEntity.get().isAlive() && otherEntity.get().level() == entity.get().level()
                && otherEntity.get().distanceToSqr(entity.get()) <= range * range)
            {
                // Adventurous citizens warm up faster to guards and diggers (spec section 4).
                final String group = JobGroup.groupOf(jobId(other));
                final float amount = adventurous && ("guards".equals(group) || "diggers".equals(group)) ? 0.75f : 0.5f;
                svc.modify(me, them, Stat.FAMILIARITY, amount, PROXIMITY);
                svc.touch(me, them);
            }
        }
    }

    private static ResourceLocation jobId(final ICitizenData data)
    {
        return data.getJob() == null ? null : data.getJob().getJobRegistryEntry().getKey();
    }

    private static boolean sameBuilding(final IBuilding a, final IBuilding b)
    {
        return a != null && b != null && a.getPosition().equals(b.getPosition());
    }
}
