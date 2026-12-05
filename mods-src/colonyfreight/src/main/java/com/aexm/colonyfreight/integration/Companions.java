package com.aexm.colonyfreight.integration;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DockService;
import com.aexm.colonyfreight.dispatch.Pos;
import com.aexm.colonyfreight.dispatch.RouteMetric;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToDoubleBiFunction;

/**
 * Phase 5 companion links over NeoForge InterModComms (IMC), docs/07 "Companion protocol". Neither side needs the
 * other on its compile classpath: messages carry only JDK functional types, Minecraft types and MineColonies API
 * types, and every link is optional.
 * <p>
 * <b>Colony Freight sends</b> (during {@code InterModEnqueueEvent}) to {@code colonytrade} and {@code colonynations},
 * if loaded:
 * <ul>
 *     <li>{@value #METHOD_FREIGHT_DOCK}: {@code BiFunction<IColony, List<ItemStack>, List<ItemStack>>}. Hands cargo to
 *     the colony's Freight Docks and returns what did not fit (everything when there is no Dock). Server thread only.</li>
 * </ul>
 * <b>Colony Freight accepts</b> (read during {@code InterModProcessEvent}; the first message per method wins):
 * <ul>
 *     <li>{@value #METHOD_ROUTE_COST}: {@code Function<IColony, ToDoubleBiFunction<BlockPos, BlockPos>>}, travel cost
 *     in blocks between two points (for example Colony Minds' hazard and road costs). Must be cheap.</li>
 *     <li>{@value #METHOD_CREW_AFFINITY}: {@code Function<IColony, ToDoubleBiFunction<Integer, Integer>>}, affinity of
 *     two citizen ids in [-1, 1], negative infinity for rivals (Colony Relations, or Colony Minds' graph).</li>
 *     <li>{@value #METHOD_PLANNED_DEMAND}: {@code Function<IColony, Map<String, Integer>>}, item id to items per day
 *     (Colony Nations trade contracts and joint projects).</li>
 * </ul>
 * A provider that throws or returns the wrong type is logged once and switched off for the session.
 */
public final class Companions
{
    public static final String METHOD_FREIGHT_DOCK = "freight_dock";
    public static final String METHOD_ROUTE_COST = "route_cost";
    public static final String METHOD_CREW_AFFINITY = "crew_affinity";
    public static final String METHOD_PLANNED_DEMAND = "planned_demand";

    /** Companion mod ids that may carry freight (Colony Trade is in this repo too, PR #8). */
    public static final String COLONY_TRADE = "colonytrade";

    private static volatile Provider routeCost;
    private static volatile Provider crewAffinity;
    private static volatile Provider plannedDemand;

    /** A received provider and who sent it. */
    private static final class Provider
    {
        final String sender;
        final Function<Object, Object> fn;
        volatile boolean broken;

        Provider(final String sender, final Function<Object, Object> fn)
        {
            this.sender = sender;
            this.fn = fn;
        }

        void fail(final String method, final Throwable t)
        {
            if (!broken)
            {
                broken = true;
                ColonyFreight.LOGGER.warn("[colonyfreight] companion '{}' {} failed and is switched off until restart: {}", sender, method, t.toString());
            }
        }
    }

    private Companions()
    {
    }

    // ---------------------------------------------------------------- IMC lifecycle

    public static void enqueue(final InterModEnqueueEvent event)
    {
        for (final String target : List.of(COLONY_TRADE, CompatDetector.COLONY_NATIONS))
        {
            final BiFunction<IColony, List<ItemStack>, List<ItemStack>> receiver = (colony, cargo) -> DockService.receive(colony, cargo, target);
            if (InterModComms.sendTo(ColonyFreight.MOD_ID, target, METHOD_FREIGHT_DOCK, () -> receiver))
            {
                ColonyFreight.LOGGER.info("[colonyfreight] offered the Freight Dock to {} over IMC", target);
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static void process(final InterModProcessEvent event)
    {
        event.getIMCStream().forEach(msg -> {
            final Object payload;
            try
            {
                payload = msg.messageSupplier().get();
            }
            catch (final RuntimeException e)
            {
                ColonyFreight.LOGGER.warn("[colonyfreight] IMC {} from {} could not be read: {}", msg.method(), msg.senderModId(), e.toString());
                return;
            }
            if (!(payload instanceof Function<?, ?> fn))
            {
                ColonyFreight.LOGGER.warn("[colonyfreight] IMC {} from {} is not a java.util.function.Function; ignored", msg.method(), msg.senderModId());
                return;
            }
            final Provider p = new Provider(msg.senderModId(), (Function<Object, Object>) fn);
            switch (msg.method())
            {
                case METHOD_ROUTE_COST -> routeCost = keepFirst(routeCost, p, msg.method());
                case METHOD_CREW_AFFINITY -> crewAffinity = keepFirst(crewAffinity, p, msg.method());
                case METHOD_PLANNED_DEMAND -> plannedDemand = keepFirst(plannedDemand, p, msg.method());
                default -> ColonyFreight.LOGGER.warn("[colonyfreight] unknown IMC method {} from {}; ignored", msg.method(), msg.senderModId());
            }
        });
    }

    private static Provider keepFirst(final Provider current, final Provider next, final String method)
    {
        if (current != null)
        {
            ColonyFreight.LOGGER.warn("[colonyfreight] second {} provider from {} ignored (using {})", method, next.sender, current.sender);
            return current;
        }
        ColonyFreight.LOGGER.info("[colonyfreight] using {} from {}", method, next.sender);
        return next;
    }

    /** For the status command: which links are live. */
    public static String summary()
    {
        return "routeCost=" + name(routeCost) + ", crewAffinity=" + name(crewAffinity) + ", plannedDemand=" + name(plannedDemand);
    }

    private static String name(final Provider p)
    {
        return p == null ? "-" : p.broken ? p.sender + " (off)" : p.sender;
    }

    // ---------------------------------------------------------------- runtime use (server thread)

    /**
     * Route metric for one planning pass of one colony: the companion's costs (bounded, memoized for the pass)
     * when one was sent and {@code routeCosts} is on, else straight lines.
     */
    public static RouteMetric routeMetric(final IColony colony)
    {
        final Provider p = routeCost;
        if (p == null || p.broken || !FreightConfig.COMPANION_ROUTE_COSTS.get())
        {
            return RouteMetric.STRAIGHT;
        }
        final ToDoubleBiFunction<BlockPos, BlockPos> fn;
        try
        {
            fn = castBi(p.fn.apply(colony));
        }
        catch (final RuntimeException e)
        {
            p.fail(METHOD_ROUTE_COST, e);
            return RouteMetric.STRAIGHT;
        }
        if (fn == null)
        {
            return RouteMetric.STRAIGHT;
        }
        final Map<PosPair, Double> memo = new HashMap<>();
        final RouteMetric raw = (a, b) -> {
            if (p.broken)
            {
                return a.dist(b);
            }
            final PosPair key = new PosPair(a, b);
            final Double hit = memo.get(key);
            if (hit != null)
            {
                return hit;
            }
            double c;
            try
            {
                c = fn.applyAsDouble(new BlockPos(a.x(), a.y(), a.z()), new BlockPos(b.x(), b.y(), b.z()));
            }
            catch (final RuntimeException e)
            {
                p.fail(METHOD_ROUTE_COST, e);
                c = a.dist(b);
            }
            memo.put(key, c);
            return c;
        };
        return RouteMetric.bounded(raw, FreightConfig.ROUTE_COST_MAX_FACTOR.get());
    }

    /**
     * Crew affinity for one colony: the companion's when one was sent, else MineColonies' partner link (spouses get
     * {@code nativePartnerAffinity}), else neutral. Off when {@code crewAffinity} is false.
     */
    public static CrewAffinityProvider crew(final IColony colony)
    {
        if (!FreightConfig.COMPANION_CREW_AFFINITY.get())
        {
            return CrewAffinityProvider.NEUTRAL;
        }
        final Provider p = crewAffinity;
        if (p != null && !p.broken)
        {
            try
            {
                final ToDoubleBiFunction<Integer, Integer> fn = castBi(p.fn.apply(colony));
                if (fn != null)
                {
                    return (a, b) -> {
                        if (p.broken)
                        {
                            return 0.0;
                        }
                        try
                        {
                            return fn.applyAsDouble(a, b);
                        }
                        catch (final RuntimeException e)
                        {
                            p.fail(METHOD_CREW_AFFINITY, e);
                            return 0.0;
                        }
                    };
                }
            }
            catch (final RuntimeException e)
            {
                p.fail(METHOD_CREW_AFFINITY, e);
            }
        }
        final double partner = FreightConfig.NATIVE_PARTNER_AFFINITY.get();
        if (partner <= 0)
        {
            return CrewAffinityProvider.NEUTRAL;
        }
        return (a, b) -> {
            final ICitizenData ca = colony.getCitizenManager().getCivilian(a);
            final ICitizenData mate = ca == null ? null : ca.getPartner();
            return mate != null && mate.getId() == b ? partner : 0.0;
        };
    }

    /** Planned demand (item id to items per day) for the colony, empty when no companion sent one. */
    public static Map<String, Integer> plannedDemand(final IColony colony)
    {
        final Provider p = plannedDemand;
        if (p == null || p.broken || !FreightConfig.COMPANION_PLANNED_DEMAND.get())
        {
            return Map.of();
        }
        try
        {
            final Object o = p.fn.apply(colony);
            if (!(o instanceof Map<?, ?> m))
            {
                return Map.of();
            }
            final Map<String, Integer> out = new HashMap<>();
            for (final Map.Entry<?, ?> e : m.entrySet())
            {
                if (e.getKey() instanceof String id && e.getValue() instanceof Integer n && n > 0)
                {
                    out.put(id, n);
                }
            }
            return out;
        }
        catch (final RuntimeException e)
        {
            p.fail(METHOD_PLANNED_DEMAND, e);
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private static <A, B> ToDoubleBiFunction<A, B> castBi(final Object o)
    {
        return o instanceof ToDoubleBiFunction<?, ?> f ? (ToDoubleBiFunction<A, B>) f : null;
    }

    private record PosPair(Pos a, Pos b)
    {
    }
}
