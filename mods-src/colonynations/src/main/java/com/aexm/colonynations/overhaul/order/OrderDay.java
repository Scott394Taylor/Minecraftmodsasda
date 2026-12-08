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
        JOINED,
        /** A rebel band (design 5.2 and 5.3): {@code from} the town's faction; applied already when the town is not REAL. */
        BAND
    }

    /**
     * What happened: a Free City formed ({@code from} the old faction, {@code to} the new one), a rebellion, a join, a
     * rebel band. {@code order} is true when Public Order caused it (PO at -100 or below -50), false for Allegiance.
     */
    public record Event(Kind kind, String settlement, String from, String to, boolean order)
    {
        public Event(final Kind kind, final String settlement, final String from, final String to)
        {
            this(kind, settlement, from, to, false);
        }
    }

    /**
     * The day's events and faction changes; Allegiance terms and Public Order terms by settlement id; Public Order by
     * province key ({@link PublicOrder#provinceKey}).
     */
    public record Result(List<Event> events, List<Factions.Change> changes, Map<String, Allegiance.Terms> terms,
                         Map<String, PublicOrder.Terms> order, Map<String, Double> provinces, List<Governors.News> governors,
                         List<com.aexm.colonynations.overhaul.decree.Decrees.News> decrees)
    {
        public Result(final List<Event> events, final List<Factions.Change> changes, final Map<String, Allegiance.Terms> terms,
                      final Map<String, PublicOrder.Terms> order, final Map<String, Double> provinces, final List<Governors.News> governors)
        {
            this(events, changes, terms, order, provinces, governors, List.of());
        }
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
        return run(state, content, stores, real, null, set, day, overhaulDay);
    }

    /**
     * As {@link #run(WorldState, Content, RegionRules.Stores, RealInputs, Allegiance.Settings, long, long)}, with the server's
     * answer to who holds a governor's seat ({@code holders} null: an AI faction's council; a player's governor keeps its
     * seat). Governors (design 6.2) run first, once a day, so the day's Allegiance and order see them.
     */
    public static Result run(final WorldState state, final Content content, final RegionRules.Stores stores, final RealInputs real,
                             final Governors.Holders holders, final Allegiance.Settings set, final long day, final long overhaulDay)
    {
        Governors.keys(state, stores);
        final List<Governors.News> governors = state.overhaul.orderDay != overhaulDay
            ? Governors.day(state, content, holders, day, overhaulDay) : List.of();
        // Provincial Decrees (design 7.1) after the governors (an issue may dismiss one), before the day's terms read them.
        final List<com.aexm.colonynations.overhaul.decree.Decrees.News> decrees = state.overhaul.orderDay != overhaulDay
            ? com.aexm.colonynations.overhaul.decree.Decrees.day(state, content,
                com.aexm.colonynations.overhaul.decree.Decrees.owners(state, stores), day, overhaulDay) : List.of();
        final List<Event> events = new ArrayList<>();
        final List<Factions.Change> changes = new ArrayList<>();
        final Map<String, Allegiance.Terms> terms = new LinkedHashMap<>();
        final Map<String, PublicOrder.Terms> orderTerms = new LinkedHashMap<>();
        final boolean orderOn = PublicOrder.settings.enabled();
        final List<Settlement> sorted = new ArrayList<>(state.settlements.values());
        sorted.sort(java.util.Comparator.comparing(s -> s.id));
        final List<Settlement> atZero = new ArrayList<>();
        for (final Settlement s : sorted)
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
            if (orderOn)
            {
                // Public Order (design 5.3): O moves toward O* with the same day's inputs.
                final PublicOrder.Terms o = PublicOrder.terms(state, content, s, in == null ? Allegiance.Inputs.SIMULATED : in, rec, overhaulDay, day);
                rec.orderTarget = o.target();
                rec.order = PublicOrder.step(rec.order, o.target());
                orderTerms.put(s.id, o);
            }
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
        // A day run twice counts once (D-V42): provinces, bands and rebellions only the first time.
        final Map<String, Double> provinces = orderOn && state.overhaul.orderDay != overhaulDay
            ? province(state, content, stores, set, day, overhaulDay, events, changes) : Map.of();
        state.overhaul.orders.keySet().removeIf(id -> !counts(state, state.settlement(id)));
        state.overhaul.orderDay = overhaulDay;
        return new Result(events, changes, terms, orderTerms, provinces, governors, decrees);
    }

    /**
     * Public Order of each province, per faction (design 5.3): the population-weighted mean of O over the settlements
     * updated today, written to each one's {@code OrderRecord.po}; then a rebel band where PO is below -50 and the day's
     * draw falls under {@link PublicOrder#bandChance}, and a rebellion where PO is at -100, at most once per province key
     * in {@code rebellionCooldown} days. Returns PO by province key.
     */
    public static Map<String, Double> province(final WorldState state, final Content content, final RegionRules.Stores stores,
                                        final Allegiance.Settings set, final long day, final long overhaulDay, final List<Event> events,
                                        final List<Factions.Change> changes)
    {
        final Map<String, List<Settlement>> groups = new java.util.TreeMap<>();
        final List<Settlement> sorted = new ArrayList<>(state.settlements.values());
        sorted.sort(java.util.Comparator.comparing(s -> s.id));
        for (final Settlement s : sorted)
        {
            final OrderRecord rec = state.overhaul.orders.get(s.id);
            if (rec == null || rec.day != overhaulDay || !counts(state, s))
            {
                continue;
            }
            final String key = PublicOrder.provinceKey(s, stores == null ? null : stores.store(s.dimension));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(s);
        }
        final PublicOrder.Settings ps = PublicOrder.settings;
        final Map<String, Long> last = state.overhaul.orderRebellions;
        last.values().removeIf(d -> d == null || overhaulDay - d >= set.rebellionCooldown() || d > overhaulDay);
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final Map.Entry<String, List<Settlement>> g : groups.entrySet())
        {
            double weight = 0;
            double sum = 0;
            for (final Settlement s : g.getValue())
            {
                final double w = Math.max(1, s.population);
                weight += w;
                sum += w * state.overhaul.orders.get(s.id).order;
            }
            final double po = PublicOrder.round(sum / weight);
            out.put(g.getKey(), po);
            for (final Settlement s : g.getValue())
            {
                state.overhaul.orders.get(s.id).po = po;
            }
            // Provincial Decrees (design 7.1): a rebellion term (Heavier Rice Levy, Military Land Grants) raises the chance.
            if (ps.bands() && PublicOrder.roll(g.getKey(), overhaulDay) < PublicOrder.bandChance(po,
                com.aexm.colonynations.overhaul.decree.Decrees.provinceEffect(state, g.getKey(), com.aexm.colonynations.overhaul.decree.Decrees.REBELLION)))
            {
                final Settlement target = g.getValue().stream()
                    .min(java.util.Comparator.<Settlement>comparingDouble(s -> state.overhaul.orders.get(s.id).order).thenComparing(s -> s.id))
                    .orElseThrow();
                if (target.state != SettlementState.REAL)
                {
                    PublicOrder.abstractBand(target);
                }
                events.add(new Event(Kind.BAND, target.id, target.nation, null, true));
            }
            if (ps.rebellions() && po <= PublicOrder.REBELLION_LINE && !last.containsKey(g.getKey()))
            {
                final Event e = rebellion(state, content, g.getValue(), set, day, overhaulDay, changes);
                if (e != null)
                {
                    events.add(e);
                    last.put(g.getKey(), overhaulDay);
                }
            }
        }
        return out;
    }

    /**
     * A rebellion in a province at PO -100 (design 5.2): the settlement with the lowest Allegiance that may break away
     * becomes a Free City; if none may, and the faction is a player's, the lowest rebels (no output for
     * {@code rebellionDays}, Allegiance -20). Null when nothing happened (an AI faction's capital alone, a player's
     * rebellion cooling down).
     */
    public static Event rebellion(final WorldState state, final Content content, final List<Settlement> members, final Allegiance.Settings set,
                           final long day, final long overhaulDay, final List<Factions.Change> changes)
    {
        final List<Settlement> byAllegiance = new ArrayList<>(members);
        byAllegiance.sort(java.util.Comparator.<Settlement>comparingDouble(s -> state.overhaul.orders.get(s.id).allegiance)
            .thenComparing(s -> s.id));
        for (final Settlement s : byAllegiance)
        {
            final Nation n = state.nation(s.nation);
            if (n != null && !n.ended() && FreeCities.mayBreakAway(state, s, set))
            {
                final Nation free = FreeCities.form(state, content, s, day, overhaulDay, changes);
                return new Event(Kind.FREE_CITY, s.id, n.id, free.id, true);
            }
        }
        final Settlement lowest = byAllegiance.get(0);
        final Nation n = state.nation(lowest.nation);
        if (n != null && !n.ended() && !n.isAi() && rebel(state.overhaul.orders.get(lowest.id), set, overhaulDay))
        {
            return new Event(Kind.REBELLION, lowest.id, n.id, null, true);
        }
        return null;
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
