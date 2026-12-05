package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;

import java.util.ArrayList;
import java.util.List;

/**
 * Score of giving batch b to courier c (docs/03 section 4). Higher is better.
 * <pre>
 * score = wPri * P/1000 - wTravel * T/100 + wFit * fit + wSpec * spec - wLoad * queued
 *       - wFatigue * (1 - saturation/20) + wSkill * (agility + adaptability + strength) / 297
 * P      = sum of effective priorities of the tasks the courier would take
 * T      = route length in blocks (straight lines; Colony Minds route costs in Phase 5)
 * fit    = tasks taken / tasks in batch
 * spec   = role match, see {@link #specMatch}
 * </pre>
 * Relationship pairing and district affinity terms are 0 until Phase 4/5 provide them.
 */
public final class AssignmentScorer
{
    public record Weights(double pri, double travel, double fit, double spec, double load, double fatigue, double skill)
    {
        public static final Weights DEFAULT = new Weights(1.0, 1.0, 0.5, 0.5, 0.2, 0.3, 0.3);
    }

    /**
     * @param score  the score, {@code Double.NEGATIVE_INFINITY} if the courier can take nothing
     * @param taken  tasks the courier would take, in the order to put them in its queue
     * @param route  route length in blocks
     * @param spec   role match 0..1
     */
    public record Scored(double score, List<PlanTask> taken, double route, double spec)
    {
    }

    private final Weights w;
    private final int backhaulMax;

    public AssignmentScorer(final Weights w, final int backhaulMax)
    {
        this.w = w;
        this.backhaulMax = backhaulMax;
    }

    public Scored score(final CourierState c, final Batch b, final Pos warehouse)
    {
        return score(c, b, warehouse, c.slots(backhaulMax));
    }

    /** Score with an explicit number of free queue slots (used for Critical preemption). */
    public Scored score(final CourierState c, final Batch b, final Pos warehouse, final int slots)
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
        final double route = route(c, taken, warehouse, b.kind());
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
            + w.skill() * skill;
        return new Scored(score, List.copyOf(taken), route, spec);
    }

    /**
     * Route: a courier with work queued is assumed to start from the Warehouse (couriers return there after a
     * trip); an idle one starts where it stands. Deliveries go via the Warehouse racks to the destination, then
     * through any backhaul pickups and back. Pickup loops go stop to stop and back to the Warehouse to unload.
     */
    static double route(final CourierState c, final List<PlanTask> taken, final Pos warehouse, final Batch.Kind kind)
    {
        Pos at = c.queued() > 0 ? warehouse : c.pos();
        double d = 0;
        if (kind == Batch.Kind.DELIVERY)
        {
            d += at.dist(warehouse);
            at = warehouse;
        }
        Pos last = null;
        for (final PlanTask t : taken)
        {
            if (t.target().equals(last))
            {
                continue;
            }
            d += at.dist(t.target());
            at = t.target();
            last = t.target();
        }
        return d + at.dist(warehouse);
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
