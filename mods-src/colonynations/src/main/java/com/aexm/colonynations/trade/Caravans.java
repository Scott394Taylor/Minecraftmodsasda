package com.aexm.colonynations.trade;

import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Caravan travel time and risk (spec B4, docs/03 "Caravans", worked example there) and the caravans on the road
 * (Phase 4, docs/13-phase-4.md "Caravans").
 * Speed matches Colony Trade's supply caravans (1000 blocks per in-game day, Scott's setting there) so both mods
 * feel the same.
 * <pre>
 *   days  = max(minDays, distance / (blocksPerDay * (road ? 1.5 : 1)))
 *   risk  = clamp(baseRiskPer1000 * distance / 1000 * (road ? 0.25 : 1) * (hostileTerritory ? 1.5 : 1) * (escort ? 0.7 : 1), 0, 0.5)
 *   arrival day = sent day + ceil(days)           (whole days, like envoys; no roads before Phase 5)
 *   lost  = roll &lt; risk, rolled when it leaves; the cargo is gone and the loss is reported on the arrival day
 * </pre>
 * Who carries the risk: the buyer (goods travel at the buyer's risk once paid, FOB). A lost BUY caravan costs the
 * player the goods; a lost SELL caravan costs the town (the player was paid when the goods left).
 * A lost caravan's cargo is gone; a contract counts it as delivered (the route's fault, not a broken agreement).
 */
public final class Caravans
{
    public static final double MIN_DAYS = 1;
    /** Days a caravan waits at a full warehouse before the rest is unloaded at the Town Hall. */
    public static final int WAIT_DAYS = 10;

    private Caravans()
    {
    }

    /**
     * What joint projects do to a route (Phase 5, docs/14): {@code speed} multiplies blocks per day (trade road 1.5),
     * {@code risk} multiplies the loss chance (trade road 0.25), {@code distance} multiplies the distance (bridge or
     * harbor 0.75). {@link #PLAIN} changes nothing.
     */
    public record Route(double speed, double risk, double distance)
    {
        public static final Route PLAIN = new Route(1, 1, 1);

        public boolean plain()
        {
            return speed == 1 && risk == 1 && distance == 1;
        }
    }

    /** Whole days on the road along a route (rounded up, at least 1). */
    public static int days(final double distance, final double blocksPerDay, final Route route)
    {
        final double d = distance * route.distance();
        return (int) Math.ceil(Math.max(MIN_DAYS, d / (blocksPerDay * route.speed())) - 1e-9);
    }

    /** Loss chance along a route: B5's formula with the route's multipliers instead of the road flag. */
    public static double risk(final double distance, final double baseRiskPer1000, final Route route, final boolean hostileTerritory)
    {
        double r = baseRiskPer1000 * distance * route.distance() / 1000.0 * route.risk();
        if (hostileTerritory)
        {
            r *= 1.5;
        }
        return MathUtil.round2(MathUtil.clamp(r, 0, 0.5));
    }

    public static double travelDays(final double distance, final double blocksPerDay, final boolean road, final double minDays)
    {
        return Math.max(minDays, distance / (blocksPerDay * (road ? 1.5 : 1.0)));
    }

    /** Whole days on the road (rounded up, at least 1). */
    public static int days(final double distance, final double blocksPerDay)
    {
        return (int) Math.ceil(travelDays(distance, blocksPerDay, false, MIN_DAYS) - 1e-9);
    }

    public static double risk(final double distance, final double baseRiskPer1000, final boolean road,
                              final boolean hostileTerritory, final boolean escort)
    {
        double r = baseRiskPer1000 * distance / 1000.0;
        if (road)
        {
            r *= 0.25;
        }
        if (hostileTerritory)
        {
            r *= 1.5;
        }
        if (escort)
        {
            r *= 0.7;
        }
        return MathUtil.round2(MathUtil.clamp(r, 0, 0.5));
    }

    /**
     * A caravan that leaves today on this route and can take more cargo: spot purchases (or sales) on one day share
     * one caravan, so its fate is shared too. Contract and PAY caravans never merge.
     */
    public static Caravan joinable(final WorldState state, final Caravan.Kind kind, final String town, final String playerNation, final int colonyId,
                                   final long day)
    {
        for (final Caravan c : state.caravans)
        {
            if (c.kind == kind && c.contract == null && c.sentDay == day && c.town.equals(town) && c.playerNation.equals(playerNation)
                && c.colonyId == colonyId && c.waitingSince < 0)
            {
                return c;
            }
        }
        return null;
    }

    /**
     * Sends a caravan. {@code roll} is a uniform 0..1 random number drawn by the caller (fixed in tests).
     * The caller adds the cargo.
     */
    public static Caravan send(final WorldState state, final Caravan.Kind kind, final String town, final String nation, final String playerNation,
                               final int colonyId, final String dimension, final String player, final String playerName, final double distance,
                               final double blocksPerDay, final double riskPer1000, final boolean hostileLand, final double roll, final long day)
    {
        return send(state, kind, town, nation, playerNation, colonyId, dimension, player, playerName, distance, blocksPerDay, riskPer1000,
            Route.PLAIN, hostileLand, roll, day);
    }

    /** Sends a caravan along a route (joint projects may shorten it or make it safer). */
    public static Caravan send(final WorldState state, final Caravan.Kind kind, final String town, final String nation, final String playerNation,
                               final int colonyId, final String dimension, final String player, final String playerName, final double distance,
                               final double blocksPerDay, final double riskPer1000, final Route route, final boolean hostileLand,
                               final double roll, final long day)
    {
        final Caravan c = new Caravan();
        c.id = state.newId("c");
        c.kind = kind;
        c.town = town;
        c.nation = nation;
        c.playerNation = playerNation;
        c.colonyId = colonyId;
        c.dimension = dimension;
        c.player = player;
        c.playerName = playerName;
        c.sentDay = day;
        c.distance = (int) Math.round(distance);
        if (kind == Caravan.Kind.PAY)
        {
            c.arriveDay = day;
            c.risk = 0;
            c.lost = false;
        }
        else
        {
            c.arriveDay = day + days(distance, blocksPerDay, route);
            c.risk = risk(distance, riskPer1000, route, hostileLand);
            c.lost = roll < c.risk;
        }
        state.caravans.add(c);
        return c;
    }

    /** Adds items to a caravan's cargo (one entry per good). */
    public static void load(final Caravan c, final String good, final String item, final int count, final double units)
    {
        for (final Caravan.Cargo k : c.cargo)
        {
            if (k.good.equals(good))
            {
                k.count += count;
                k.units = MathUtil.round2(k.units + units);
                return;
            }
        }
        c.cargo.add(new Caravan.Cargo(good, item, count, units));
    }

    /** Caravans whose arrival day has come (waiting ones included: they try again every day), oldest first. Not removed. */
    public static List<Caravan> due(final WorldState state, final long day)
    {
        final List<Caravan> out = new ArrayList<>();
        for (final Caravan c : state.caravans)
        {
            if (c.arriveDay <= day)
            {
                out.add(c);
            }
        }
        return out;
    }

    /** Caravans of one player nation (both directions). */
    public static List<Caravan> of(final WorldState state, final String playerNation)
    {
        final List<Caravan> out = new ArrayList<>();
        for (final Caravan c : state.caravans)
        {
            if (c.playerNation.equals(playerNation))
            {
                out.add(c);
            }
        }
        return out;
    }

    public static void log(final WorldState state, final Caravan c, final long day, final String key, final List<String> args, final int cap)
    {
        state.log(new LedgerEntry(day, c.playerNation, c.nation, key, args), cap);
    }

    /** Ledger arguments naming the cargo: "16 Bread, 64 Wheat" is built by the UI from "good:count" pairs. */
    public static String cargoArg(final Caravan c)
    {
        final StringBuilder b = new StringBuilder(Ledger.CARGO);
        for (int i = 0; i < c.cargo.size(); i++)
        {
            final Caravan.Cargo k = c.cargo.get(i);
            b.append(i == 0 ? "" : ",").append(k.item).append('=').append(k.count);
        }
        return b.toString();
    }
}
