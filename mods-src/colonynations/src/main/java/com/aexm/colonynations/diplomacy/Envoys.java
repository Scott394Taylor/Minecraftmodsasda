package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.trade.Caravans;

import java.util.ArrayList;
import java.util.List;

/**
 * Envoys (spec B1; Phase 3, docs/12-phase-3.md "Envoys"). Travel uses the caravan formulas so both feel the same:
 * <pre>
 *   travel days = ceil(max(1, distance / blocksPerDay))                     (no roads in Phase 3)
 *   answer day  = arrival + floor(government.decisionIntervalDays / 2)      (polis 2, merchant republic 1,
 *                                                                            monarchy 1, ecclesiastical principality 2, clan chiefdom 1)
 *   lost        = roll &lt; Caravans.risk(distance, riskPer1000, no road, hostile land when standing is Unfriendly or worse, no escort)
 * </pre>
 * One envoy per pair of nations at a time. The answer is known to the sender on the answer day (no return trip is
 * simulated). A lost envoy is reported on its arrival day; a lost gift is gone.
 * Worked example (DiplomacyCoreTest): 2600 blocks at 1000 blocks/day = 3 days; to a council nation the answer comes
 * on day 3 + 2 = 5 after sending; risk 0.05 (no road).
 */
public final class Envoys
{
    public static final double MIN_DAYS = 1;

    private Envoys()
    {
    }

    public static int travelDays(final double distance, final double blocksPerDay)
    {
        return (int) Math.ceil(Caravans.travelDays(distance, blocksPerDay, false, MIN_DAYS) - 1e-9);
    }

    public static int deliberation(final GovernmentDef gov)
    {
        return gov == null ? 1 : Math.max(0, gov.decisionIntervalDays / 2);
    }

    public static double risk(final double distance, final double riskPer1000, final boolean hostileLand)
    {
        return Caravans.risk(distance, riskPer1000, false, hostileLand, false);
    }

    /** The envoy on the road between these two nations (either direction), or null. */
    public static Envoy onTheRoad(final WorldState state, final String x, final String y)
    {
        for (final Envoy e : state.envoys)
        {
            if ((e.from.equals(x) && e.to.equals(y)) || (e.from.equals(y) && e.to.equals(x)))
            {
                return e;
            }
        }
        return null;
    }

    /**
     * Sends an envoy. {@code roll} is a uniform 0..1 random number drawn by the caller (fixed in tests).
     * The caller fills the kind-specific fields (treaty, treatyId, amount) before or after.
     */
    public static Envoy send(final WorldState state, final Envoy.Kind kind, final String from, final String to, final String player,
                             final String playerName, final double distance, final double blocksPerDay, final double riskPer1000,
                             final boolean hostileLand, final GovernmentDef receiverGov, final double roll, final long day, final int ledgerCap)
    {
        return send(state, kind, from, to, player, playerName, distance, blocksPerDay, riskPer1000, Caravans.Route.PLAIN, hostileLand, receiverGov,
            roll, day, ledgerCap);
    }

    /** Sends an envoy along a route (a trade road between the two nations makes it faster and safer, Phase 5). */
    public static Envoy send(final WorldState state, final Envoy.Kind kind, final String from, final String to, final String player,
                             final String playerName, final double distance, final double blocksPerDay, final double riskPer1000,
                             final Caravans.Route route, final boolean hostileLand, final GovernmentDef receiverGov, final double roll,
                             final long day, final int ledgerCap)
    {
        return send(state, kind, from, to, player, playerName, distance, blocksPerDay, riskPer1000, route, hostileLand, receiverGov, roll, day,
            ledgerCap, 0);
    }

    /**
     * Same, with the sender's haste (Capitals design 6.1: an envoy sent from a capital with an Envoy Hall travels
     * {@code haste} x the days fewer, rounded up, at least 1; 0 = none).
     */
    public static Envoy send(final WorldState state, final Envoy.Kind kind, final String from, final String to, final String player,
                             final String playerName, final double distance, final double blocksPerDay, final double riskPer1000,
                             final Caravans.Route route, final boolean hostileLand, final GovernmentDef receiverGov, final double roll,
                             final long day, final int ledgerCap, final double haste)
    {
        // Government Phase 7 part 3c (design section 27): relay runners on royal roads; envoys to the faction go as on a trade road.
        final Caravans.Route way = com.aexm.colonynations.government.Institutions.has(receiverGov, com.aexm.colonynations.government.Institutions.RELAY_RUNNERS)
            ? com.aexm.colonynations.government.Institutions.relay(route) : route;
        final Envoy e = new Envoy();
        e.id = state.newId("e");
        e.kind = kind;
        e.from = from;
        e.to = to;
        e.player = player;
        e.playerName = playerName;
        e.sentDay = day;
        e.distance = (int) Math.round(distance);
        e.arriveDay = day + com.aexm.colonynations.capital.HutEffects.hasten(Caravans.days(distance, blocksPerDay, way), haste);
        e.answerDay = e.arriveDay + deliberation(receiverGov);
        e.lost = roll < Caravans.risk(distance, riskPer1000, way, hostileLand);
        state.envoys.add(e);
        state.log(new LedgerEntry(day, from, to, "colonynations.ledger.envoy_sent",
            List.of(Ledger.nation(from), Ledger.nation(to), String.valueOf(e.answerDay - day))), ledgerCap);
        return e;
    }

    /** Removes and returns the envoys whose day has come (lost ones on arrival, the rest on their answer day), oldest first. */
    public static List<Envoy> due(final WorldState state, final long day)
    {
        final List<Envoy> out = new ArrayList<>();
        for (final Envoy e : List.copyOf(state.envoys))
        {
            if ((e.lost ? e.arriveDay : e.answerDay) <= day)
            {
                state.envoys.remove(e);
                out.add(e);
            }
        }
        return out;
    }

    /** Envoys a nation has on the road (as sender or receiver). */
    public static List<Envoy> of(final WorldState state, final String nationId)
    {
        final List<Envoy> out = new ArrayList<>();
        for (final Envoy e : state.envoys)
        {
            if (e.from.equals(nationId) || e.to.equals(nationId))
            {
                out.add(e);
            }
        }
        return out;
    }
}
