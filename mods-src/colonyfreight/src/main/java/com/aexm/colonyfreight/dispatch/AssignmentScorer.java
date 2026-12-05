package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.integration.CrewAffinityProvider;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Score of giving batch b to courier c (docs/03 section 4). Higher is better.
 * <pre>
 * score = wPri * P/1000 - wTravel * T/100 + wFit * fit + wSpec * spec - wLoad * queued
 *       - wFatigue * (1 - saturation/20) + wSkill * (agility + adaptability + strength) / 297 + wPair * pair
 * P      = sum of effective priorities of the tasks the courier would take
 * T      = route length in blocks ({@link RouteMetric}: straight lines, or a companion's route costs, Phase 5)
 * fit    = tasks taken / tasks in batch
 * spec   = role match, see {@link #specMatch}
 * pair   = mean crew affinity (-1..1) with the other couriers already working the batch's delivery destinations,
 *          see {@link #pairing}; a rival among them makes the score negative infinity (never paired). Phase 5.
 * </pre>
 * District affinity is not a separate term: Depots (Phase 4) already make district runs shorter.
 */
public final class AssignmentScorer
{
    public record Weights(double pri, double travel, double fit, double spec, double load, double fatigue, double skill, double pair)
    {
        public static final double DEFAULT_PAIR = 0.3;
        public static final Weights DEFAULT = new Weights(1.0, 1.0, 0.5, 0.5, 0.2, 0.3, 0.3, DEFAULT_PAIR);

        public Weights(final double pri, final double travel, final double fit, final double spec, final double load,
                       final double fatigue, final double skill)
        {
            this(pri, travel, fit, spec, load, fatigue, skill, DEFAULT_PAIR);
        }
    }

    /**
     * @param score  the score, {@code Double.NEGATIVE_INFINITY} if the courier can take nothing
     * @param taken  tasks the courier would take, in the order to put them in its queue
     * @param route  route length in blocks
     * @param spec   role match 0..1
     * @param pair   crew affinity term -1..1 (0 when nobody else works those destinations)
     */
    public record Scored(double score, List<PlanTask> taken, double route, double spec, double pair)
    {
        public Scored(final double score, final List<PlanTask> taken, final double route, final double spec)
        {
            this(score, taken, route, spec, 0.0);
        }
    }

    private final Weights w;
    private final int backhaulMax;
    private final RouteMetric metric;
    private final CrewAffinityProvider crew;

    public AssignmentScorer(final Weights w, final int backhaulMax)
    {
        this(w, backhaulMax, RouteMetric.STRAIGHT, CrewAffinityProvider.NEUTRAL);
    }

    public AssignmentScorer(final Weights w, final int backhaulMax, final RouteMetric metric, final CrewAffinityProvider crew)
    {
        this.w = w;
        this.backhaulMax = backhaulMax;
        this.metric = metric == null ? RouteMetric.STRAIGHT : metric;
        this.crew = crew == null ? CrewAffinityProvider.NEUTRAL : crew;
    }

    public Scored score(final CourierState c, final Batch b, final Pos warehouse)
    {
        return score(c, b, warehouse, c.slots(backhaulMax), Map.of());
    }

    public Scored score(final CourierState c, final Batch b, final Pos warehouse, final Map<Pos, Set<Integer>> serving)
    {
        return score(c, b, warehouse, c.slots(backhaulMax), serving);
    }

    /** Score with an explicit number of free queue slots (used for Critical preemption). */
    public Scored score(final CourierState c, final Batch b, final Pos warehouse, final int slots)
    {
        return score(c, b, warehouse, slots, Map.of());
    }

    /**
     * @param serving couriers already working each delivery destination (their own queues plus earlier
     *                assignments of the same plan), for the crew pairing term
     */
    public Scored score(final CourierState c, final Batch b, final Pos warehouse, final int slots, final Map<Pos, Set<Integer>> serving)
    {
        final List<PlanTask> taken = new ArrayList<>();
        if (b.kind() == Batch.Kind.DELIVERY)
        {
            final int deliveries = Math.min(Math.min(slots, Math.max(1, c.maxParallel())), b.main().size());
            taken.addAll(b.main().subList(0, Math.max(0, deliveries)));
            final int left = slots - taken.size();
            if (!taken.isEmpty() && left > 0)
            {
                taken.addAll(b.backhaul().subList(0, Math.min(left, b.backhaul().size())));
            }
        }
        else
        {
            taken.addAll(b.main().subList(0, Math.min(slots, b.main().size())));
        }
        if (taken.isEmpty())
        {
            return new Scored(Double.NEGATIVE_INFINITY, List.of(), 0, 0);
        }

        double p = 0;
        for (final PlanTask t : taken)
        {
            p += t.effective();
        }
        final double pair = pairing(c.id(), b, serving, crew);
        if (pair == Double.NEGATIVE_INFINITY)
        {
            return new Scored(Double.NEGATIVE_INFINITY, List.of(), 0, 0, pair);
        }
        final double route = route(c, taken, warehouse, b.kind(), metric);
        final double fit = (double) taken.size() / b.size();
        final double spec = specMatch(c.spec(), b);
        final double fatigue = 1.0 - Math.max(0, Math.min(20, c.saturation())) / 20.0;
        final double skill = (c.agility() + c.adaptability() + c.strength()) / 297.0;
        final double score = w.pri() * p / 1000.0
            - w.travel() * route / 100.0
            + w.fit() * fit
            + w.spec() * spec
            - w.load() * c.queued()
            - w.fatigue() * fatigue
            + w.skill() * skill
            + w.pair() * pair;
        return new Scored(score, List.copyOf(taken), route, spec, pair);
    }

    /**
     * Crew term: mean affinity between courier {@code id} and every other courier already working one of the
     * batch's delivery destinations. Affinities are clamped to -1..1; negative infinity (rivals) is returned as is.
     * Pickup loops are not hauls, so they get 0.
     */
    public static double pairing(final int id, final Batch b, final Map<Pos, Set<Integer>> serving, final CrewAffinityProvider crew)
    {
        if (b.kind() != Batch.Kind.DELIVERY || serving == null || serving.isEmpty())
        {
            return 0.0;
        }
        final Set<Integer> others = new HashSet<>();
        for (final PlanTask t : b.main())
        {
            final Set<Integer> s = serving.get(t.target());
            if (s != null)
            {
                others.addAll(s);
            }
        }
        others.remove(id);
        double sum = 0;
        int n = 0;
        for (final int other : others)
        {
            double a;
            try
            {
                a = crew.pairing(id, other);
            }
            catch (final RuntimeException e)
            {
                continue;
            }
            if (a == Double.NEGATIVE_INFINITY)
            {
                return Double.NEGATIVE_INFINITY;
            }
            if (Double.isNaN(a))
            {
                continue;
            }
            sum += Math.max(-1.0, Math.min(1.0, a));
            n++;
        }
        return n == 0 ? 0.0 : sum / n;
    }

    /**
     * Route: a courier with work queued is assumed to start from the Warehouse (couriers return there after a
     * trip); an idle one starts where it stands. Deliveries go via the Warehouse racks to the destination, then
     * through any backhaul pickups and back. Pickup loops go stop to stop and back to the Warehouse to unload.
     */
    static double route(final CourierState c, final List<PlanTask> taken, final Pos warehouse, final Batch.Kind kind)
    {
        return route(c, taken, warehouse, kind, RouteMetric.STRAIGHT);
    }

    static double route(final CourierState c, final List<PlanTask> taken, final Pos warehouse, final Batch.Kind kind, final RouteMetric m)
    {
        Pos at = c.queued() > 0 ? warehouse : c.pos();
        double d = 0;
        if (kind == Batch.Kind.DELIVERY)
        {
            d += m.cost(at, warehouse);
            at = warehouse;
        }
        Pos last = null;
        for (final PlanTask t : taken)
        {
            if (t.target().equals(last))
            {
                continue;
            }
            d += m.cost(at, t.target());
            at = t.target();
            last = t.target();
        }
        return d + m.cost(at, warehouse);
    }

    /**
     * Runner: 1 for Critical/High deliveries of at most 2 tasks. Hauler: 1 for 3+ deliveries, 0.5 for other
     * deliveries. Collector: 1 for pickup loops, 0.5 for deliveries with backhaul. Generalist: 0.5 always.
     * Anything else 0.
     */
    public static double specMatch(final Specialization s, final Batch b)
    {
        final boolean delivery = b.kind() == Batch.Kind.DELIVERY;
        return switch (s)
        {
            case GENERALIST -> 0.5;
            case RUNNER -> delivery && b.main().size() <= 2
                && (b.topClass() == PriorityClass.CRITICAL || b.topClass() == PriorityClass.HIGH) ? 1.0 : 0.0;
            case HAULER -> !delivery ? 0.0 : b.main().size() >= 3 ? 1.0 : 0.5;
            case COLLECTOR -> !delivery ? 1.0 : b.backhaul().isEmpty() ? 0.0 : 0.5;
            default -> 0.0;
        };
    }
}
