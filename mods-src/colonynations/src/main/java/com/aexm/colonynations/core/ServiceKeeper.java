package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.clergy.EntityAIService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Services;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.citizen.happiness.ExpirationBasedHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.StaticHappinessSupplier;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Religion Phase 2b part 2 (spec 07; docs/religion/design.md section 16) on the server: what real colonies' customs do to
 * their citizens. Once a minute (and at each new day) it reads today's customs of every real colony
 * ({@link Services#today}) and puts the happiness modifier {@link Services#HAPPINESS_ID} on its adherents
 * ({@code ExpirationBasedHappinessModifier} with a {@code StaticHappinessSupplier}, the pair Colony Nations' events use,
 * because MineColonies drops unknown modifier ids when a citizen loads). The D-R1 Mixin asks {@link #decide} whether a
 * citizen MineColonies would send to work or idle goes to a service instead.
 */
public final class ServiceKeeper
{
    private static final long MINUTE = 1200;
    private static final long OFFSET = 13;

    /**
     * Marker that the D-R1 Mixin adds to MineColonies' {@code CitizenAI}: if the class does not carry it, the Mixin did
     * not apply (a MineColonies update moved its targets, R-R30) and real colonies get neither services nor their
     * happiness (D-R36).
     */
    public interface Hooked
    {
    }

    /** Today's customs of one real colony. */
    public record Entry(String settlement, Services.Today today)
    {
    }

    /** "dimension|colonyId" -> today's customs; only colonies whose customs do something today. */
    private static volatile Map<String, Entry> colonies = Map.of();
    /** Adherents receiving relief (hysteresis of {@link Services#low}); memory only, rebuilt within a minute after a restart. */
    private static final Set<String> relieved = new HashSet<>();
    private static long builtDay = Long.MIN_VALUE;
    private static int errors;
    /** Whether MineColonies' citizen AI carries the Mixin; null until first asked. */
    private static Boolean hooked;

    /** GameTest hook: today's customs of chosen settlements by id, used instead of the calendar's; null in play. */
    public static volatile Map<String, Services.Today> testToday;

    private ServiceKeeper()
    {
    }

    static void clear()
    {
        colonies = Map.of();
        synchronized (relieved)
        {
            relieved.clear();
        }
        builtDay = Long.MIN_VALUE;
        testToday = null;
    }

    static void tick(final NationsService svc, final long ticks)
    {
        final long day = svc.state().day;
        final boolean minute = ticks % MINUTE == OFFSET;
        if (!minute && day == builtDay)
        {
            return;
        }
        try
        {
            refresh(svc);
            if (minute)
            {
                applyHappiness(svc);
            }
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] religion services failed", e);
            }
        }
    }

    /** Whether the D-R1 Mixin applied to MineColonies' citizen AI (asked once; logs a warning when it did not). */
    public static boolean hookActive()
    {
        if (hooked == null)
        {
            boolean on;
            try
            {
                on = Hooked.class.isAssignableFrom(Class.forName("com.minecolonies.core.entity.ai.workers.CitizenAI"));
            }
            catch (final ClassNotFoundException | LinkageError e)
            {
                on = false;
            }
            hooked = on;
            if (!on)
            {
                ColonyNations.LOGGER.warn("[colonynations] religion services: the citizen AI Mixin did not apply; real colonies get no services "
                    + "and no service happiness (docs/religion/risks-and-questions.md R-R30, D-R36)");
            }
        }
        return hooked;
    }

    /** Reads today's customs of every real colony again (also the GameTest's way to apply {@link #testToday} at once). */
    public static void refresh(final NationsService svc)
    {
        final WorldState state = svc.state();
        builtDay = state.day;
        final Map<String, Entry> out = new HashMap<>();
        if (Religion.settings.enabled() && hookActive())
        {
            final Map<String, Services.Today> forced = testToday;
            for (final Settlement s : state.settlements.values())
            {
                if (s.state != SettlementState.REAL || s.colonyId < 0)
                {
                    continue;
                }
                final Services.Today t = forced != null && forced.containsKey(s.id) ? forced.get(s.id)
                    : Services.today(state, svc.content(), Religion.settings, s);
                if (t.any())
                {
                    out.put(key(s.dimension, s.colonyId), new Entry(s.id, t));
                }
            }
        }
        colonies = Map.copyOf(out);
    }

    private static String key(final String dimension, final int colonyId)
    {
        return dimension + "|" + colonyId;
    }

    /** Today's customs of a colony, or null when they do nothing today. */
    public static Entry of(final IColony colony)
    {
        return colony == null ? null : colonies.get(key(colony.getDimension().location().toString(), colony.getID()));
    }

    /**
     * The D-R1 Mixin's question, asked whenever MineColonies' citizen AI decides (every 10 ticks): MineColonies chose
     * {@code chosen}; null keeps it, else the citizen goes to a service. Only work and idle are replaced (design 5.4).
     */
    public static IState decide(final EntityCitizen citizen, final IState chosen)
    {
        if (chosen != CitizenAIState.WORK && chosen != CitizenAIState.IDLE || colonies.isEmpty())
        {
            return null;
        }
        try
        {
            final Level level = citizen.level();
            if (level.isClientSide())
            {
                return null;
            }
            final ICitizenData data = citizen.getCitizenData();
            final Entry e = data == null ? null : of(data.getColony());
            if (e == null || !e.today().window().open(level.getDayTime()))
            {
                return null;
            }
            final NationsService svc = NationsService.current().orElse(null);
            if (svc == null)
            {
                return null;
            }
            final WorldState state = svc.state();
            final String uuid = data.getUUID().toString();
            if (!attends(state, data, uuid, e))
            {
                return null;
            }
            return EntityAIService.ServiceState.GO_TO_SERVICE;
        }
        catch (final RuntimeException ex)
        {
            if (errors++ < 3)
            {
                ColonyNations.LOGGER.error("[colonynations] religion services: decision failed", ex);
            }
            return null;
        }
    }

    private static boolean attends(final WorldState state, final ICitizenData data, final String uuid, final Entry e)
    {
        final ReligionRecord.Faith f = state.religion.faiths.get(uuid);
        final IJob<?> job = data.getJob();
        final String jobId = job == null || job.getJobRegistryEntry() == null ? null : job.getJobRegistryEntry().getKey().toString();
        return Services.eligible(f, e.today().religion(), data.isChild(), jobId, job != null && job.isGuard(),
            job == null || job.canAIBeInterrupted())
            && Services.attends(uuid, state.day, e.today().window().share());
    }

    /** Adherents of the colony's state religion who are at a service or on the way now, and all its adherents. */
    public static int[] attending(final NationsService svc, final IColony colony)
    {
        final Entry e = of(colony);
        int at = 0;
        int all = 0;
        if (colony == null || e == null)
        {
            return new int[] {0, 0};
        }
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            final ReligionRecord.Faith f = svc.state().religion.faiths.get(c.getUUID().toString());
            if (f == null || f.captive || !e.today().religion().equals(f.tradition))
            {
                continue;
            }
            all++;
            if (c.getEntity().filter(en -> en instanceof EntityCitizen ec
                && ec.getCitizenAI().getState() instanceof EntityAIService.ServiceState).isPresent())
            {
                at++;
            }
        }
        return new int[] {at, all};
    }

    /** Puts today's happiness factor on every adherent of every real colony, and neutral on everyone else who had one. */
    static void applyHappiness(final NationsService svc)
    {
        final WorldState state = svc.state();
        for (final Settlement s : state.settlements.values())
        {
            if (s.state != SettlementState.REAL || s.colonyId < 0)
            {
                continue;
            }
            final IColony colony = RealColonies.colony(s);
            if (colony == null)
            {
                continue;
            }
            final Entry e = of(colony);
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                final String uuid = c.getUUID().toString();
                final ReligionRecord.Faith f = state.religion.faiths.get(uuid);
                double factor = 1.0;
                synchronized (relieved)
                {
                    if (e != null && f != null && !f.captive && e.today().religion().equals(f.tradition))
                    {
                        final boolean low = Services.low(c.getCitizenHappinessHandler().getHappiness(colony, c), relieved.contains(uuid));
                        if (low)
                        {
                            relieved.add(uuid);
                        }
                        else
                        {
                            relieved.remove(uuid);
                        }
                        factor = Services.factor(e.today(), low);
                    }
                    else
                    {
                        relieved.remove(uuid);
                    }
                }
                setHappiness(c, factor);
            }
        }
    }

    /** The modifier on one citizen, replaced only when the factor changes (neutral 1.0 counts for nothing in MineColonies). */
    static void setHappiness(final ICitizenData c, final double factor)
    {
        final IHappinessModifier m = c.getCitizenHappinessHandler().getModifier(Services.HAPPINESS_ID);
        if (m == null && factor == 1.0)
        {
            return;
        }
        if (m != null && Math.abs(m.getFactor(c) - factor) < 1e-6)
        {
            return;
        }
        c.getCitizenHappinessHandler().addModifier(new ExpirationBasedHappinessModifier(Services.HAPPINESS_ID, Services.HAPPINESS_WEIGHT,
            new StaticHappinessSupplier(factor), 1));
        c.markDirty(20);
    }

    /** The factor a citizen carries now, or 1.0 without one (GameTests and the command). */
    public static double factorOf(final ICitizenData c)
    {
        final IHappinessModifier m = c.getCitizenHappinessHandler().getModifier(Services.HAPPINESS_ID);
        return m == null ? 1.0 : m.getFactor(c);
    }

    /** GameTest: applies the happiness keeper now. */
    public static void applyNow(final NationsService svc)
    {
        refresh(svc);
        applyHappiness(svc);
    }
}
