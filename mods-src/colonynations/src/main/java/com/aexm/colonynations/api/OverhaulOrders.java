package com.aexm.colonynations.api;

import java.util.Map;
import java.util.Optional;

/**
 * Settlement and Diplomacy Overhaul (spec 10 "Public API"; docs/overhaul/design.md 14.4): Allegiance and Public Order of a
 * settlement, read from a world state. Pure (no server classes), so the tests call it directly; {@link OverhaulApi}
 * reads it on the running world.
 */
public final class OverhaulOrders
{
    private OverhaulOrders()
    {
    }

    /**
     * Phase 8 part 3 (design 4.3, 14.4): a settlement's Allegiance, 0 to 100, and the target A* of its last daily update
     * (-1 before the first); {@code pressure} is the pressure of each foreign faction on it, by faction id, sorted by id
     * (design 4.2: its towns and outposts within 64 chunks; the Free City join rule reads it).
     */
    public record AllegianceInfo(String settlementId, String factionId, double allegiance, double target, Map<String, Double> pressure)
    {
    }

    /**
     * Phase 8 part 3 (design 5.3, 14.4): a settlement's order O and target O* (-100 to 100), its province key
     * ("dimension|province|faction"; null outside a province), the Public Order PO of its province for its faction (its
     * own O outside a province), and the factor PO leaves its simulated output (1 = none lost, 0 while it rebels).
     */
    public record OrderInfo(String settlementId, String factionId, double order, double target, String provinceKey, double provincePublicOrder,
                            double outputFactor)
    {
    }

    /** A settlement's Allegiance while the rule runs; empty when off, unknown, or a settlement the rule skips (a ruin, an outpost). */
    public static Optional<AllegianceInfo> allegiance(final com.aexm.colonynations.persist.WorldState state, final String settlementId)
    {
        final com.aexm.colonynations.settlement.Settlement s = state == null || settlementId == null ? null : state.settlement(settlementId);
        if (s == null || !com.aexm.colonynations.overhaul.order.Allegiance.settings.enabled()
            || !com.aexm.colonynations.overhaul.order.OrderDay.counts(state, s))
        {
            return Optional.empty();
        }
        final com.aexm.colonynations.overhaul.order.OrderRecord r = state.overhaul.orders.get(s.id);
        final double a = r == null ? com.aexm.colonynations.overhaul.order.Allegiance.START : r.allegiance;
        return Optional.of(new AllegianceInfo(s.id, s.nation, a, r == null ? -1 : r.target,
            java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(
                com.aexm.colonynations.overhaul.order.Allegiance.pressureByFaction(state, s)))));
    }

    /** A settlement's order and its province's Public Order while the rule runs; empty when off, unknown, or before its first day. */
    public static Optional<OrderInfo> publicOrder(final com.aexm.colonynations.persist.WorldState state, final String settlementId)
    {
        final com.aexm.colonynations.settlement.Settlement s = state == null || settlementId == null ? null : state.settlement(settlementId);
        if (s == null || !com.aexm.colonynations.overhaul.order.PublicOrder.settings.enabled())
        {
            return Optional.empty();
        }
        final com.aexm.colonynations.overhaul.order.OrderRecord r = state.overhaul.orders.get(s.id);
        if (r == null || r.target < 0)
        {
            return Optional.empty();
        }
        return Optional.of(new OrderInfo(s.id, s.nation, r.order, r.orderTarget, r.province, r.po,
            com.aexm.colonynations.overhaul.order.PublicOrder.outputFactor(state, s)));
    }
}
