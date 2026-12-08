package com.aexm.colonynations.overhaul.order;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One overhaul day of Allegiance (spec 10 section 4; docs/overhaul/design.md 4.3): every standing settlement of a living
 * faction (not an outpost: 05 keeps its own rules) moves toward its A*; at 0 an eligible settlement becomes a Free City,
 * a player's own colony rebels instead; then each Free City checks the join rule. Pure; the server measures REAL
 * colonies ({@link RealInputs}) and applies what changed in the world.
 */
public final class OrderDay
{
    /** The server's measurement of a REAL colony (null for "use the simulated values"). */
    public interface RealInputs
    {
        Allegiance.Inputs of(Settlement s);
    }

    public enum Kind
    {
        FREE_CITY,
        REBELLION,
        JOINED
    }

    /** What happened: a Free City formed ({@code from} the old faction, {@code to} the new one), a rebellion, a join. */
    public record Event(Kind kind, String settlement, String from, String to)
    {
    }

    public record Result(List<Event> events, List<Factions.Change> changes, Map<String, Allegiance.Terms> terms)
    {
    }

    private OrderDay()
    {
    }

    /** Whether {@code s} has an Allegiance: standing, in a living faction, not an outpost. */
    public static boolean counts(final WorldState state, final Settlement s)
    {
        if (s == null || s.nation == null || s.state == SettlementState.RUIN || Outposts.isOutpost(s))
        {
            return false;
        }
        final Nation n = state.nation(s.nation);
        return n != null && !n.ended();
    }

    /**
     * Runs overhaul day {@code overhaulDay}. {@code day} is Colony Nations' day, for faction history and changes.
     * {@code stores} may be null (no province term).
     */
    public static Result run(final WorldState state, final Content content, final RegionRules.Stores stores, final RealInputs real,
                             final Allegiance.Settings set, final long day, final long overhaulDay)
    {
        final List<Event> events = new ArrayList<>();
        final List<Factions.Change> changes = new ArrayList<>();
        final Map<String, Allegiance.Terms> terms = new LinkedHashMap<>();
        final List<Settlement> order = new ArrayList<>(state.settlements.values());
        order.sort(java.util.Comparator.comparing(s -> s.id));
        final List<Settlement> atZero = new ArrayList<>();
        for (final Settlement s : order)
        {
            if (!counts(state, s))
            {
                continue;
            }
            final OrderRecord rec = state.overhaul.orders.computeIfAbsent(s.id, k -> new OrderRecord());
            if (rec.day == overhaulDay)
            {
                continue;
            }
            final Allegiance.Inputs in = s.state == SettlementState.REAL && real != null ? real.of(s) : null;
            final Allegiance.Terms t = Allegiance.terms(state, s, stores == null ? null : stores.store(s.dimension),
                in == null ? Allegiance.Inputs.SIMULATED : in, rec, overhaulDay);
            rec.target = t.target();
            rec.allegiance = Allegiance.step(rec.allegiance, t.target(), t.capital());
            rec.day = overhaulDay;
            terms.put(s.id, t);
            if (rec.allegiance <= 0)
            {
                atZero.add(s);
            }
        }
        for (final Settlement s : atZero)
        {
            final Nation n = state.nation(s.nation);
            if (n == null || n.ended())
            {
                continue;
            }
            if (FreeCities.mayBreakAway(state, s, set))
            {
                final Nation free = FreeCities.form(state, content, s, day, overhaulDay, changes);
                events.add(new Event(Kind.FREE_CITY, s.id, n.id, free.id));
            }
            else if (!n.isAi() && rebel(state.overhaul.orders.get(s.id), set, overhaulDay))
            {
                events.add(new Event(Kind.REBELLION, s.id, n.id, null));
            }
        }
        for (final MinorRecord m : List.copyOf(state.overhaul.minors.values()))
        {
            final String from = m.nation;
            final FreeCities.Join j = FreeCities.joinDay(state, m, set, day, overhaulDay, changes);
            if (j == FreeCities.Join.GONE)
            {
                state.overhaul.minors.remove(m.nation);
            }
            else if (j == FreeCities.Join.JOINED)
            {
                state.overhaul.minors.remove(m.nation);
                events.add(new Event(Kind.JOINED, m.settlement, from, state.settlement(m.settlement).nation));
            }
        }
        state.overhaul.orders.keySet().removeIf(id -> !counts(state, state.settlement(id)));
        state.overhaul.orderDay = overhaulDay;
        return new Result(events, changes, terms);
    }

    /**
     * A player's own colony at Allegiance 0 rebels (design 4.2 and 5.2): no output for {@code rebellionDays} and
     * Allegiance -20, at most once per {@code rebellionCooldown} days. False while the cooldown runs.
     */
    public static boolean rebel(final OrderRecord rec, final Allegiance.Settings set, final long overhaulDay)
    {
        if (rec == null || rec.rebelled >= 0 && overhaulDay - rec.rebelled < set.rebellionCooldown())
        {
            return false;
        }
        rec.rebelled = overhaulDay;
        rec.rebelUntil = overhaulDay + set.rebellionDays();
        rec.allegiance = Math.max(0, rec.allegiance - 20);
        return true;
    }

    /** True while a rebellion stops the settlement's output (design 5.2). */
    public static boolean rebelling(final WorldState state, final String settlementId, final long overhaulDay)
    {
        final OrderRecord rec = state.overhaul.orders.get(settlementId);
        return rec != null && rec.rebelUntil > overhaulDay;
    }

    /**
     * A settlement changed hands by cession (Cession listener): Allegiance 40 and the capture day for F_conq (design 4.1).
     */
    public static void captured(final WorldState state, final String settlementId, final long overhaulDay)
    {
        final OrderRecord rec = state.overhaul.orders.computeIfAbsent(settlementId, k -> new OrderRecord());
        rec.allegiance = Allegiance.START_CAPTURED;
        rec.captured = overhaulDay;
        rec.target = -1;
    }
}
