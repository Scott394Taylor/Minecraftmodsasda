package com.aexm.colonynations.trade;

import java.util.ArrayList;
import java.util.List;

/**
 * A caravan on the road between an AI town and a player colony's warehouse (spec B4; Phase 4). Plain data saved
 * as JSON; the rules are in {@link Caravans}. Caravans are abstract in Phase 4: no entity walks (docs/13, D1).
 */
public final class Caravan
{
    public enum Kind
    {
        /** Goods the player bought: from the AI town to the player colony's warehouse. */
        BUY,
        /** Goods the player sold: from the player colony's warehouse to the AI town's stores. */
        SELL,
        /** Currency a town pays for a contract delivery: into the player colony's warehouse. */
        PAY,
        /** The player's share of a joint project: from the warehouse to the project's site (Phase 5, {@link #project}). */
        FUND
    }

    /** One kind of item on board. */
    public static final class Cargo
    {
        public String good;
        public String item;
        public int count;
        /** Abstract resource units these items are worth to the town (count / perUnit). */
        public double units;

        public Cargo()
        {
        }

        public Cargo(final String good, final String item, final int count, final double units)
        {
            this.good = good;
            this.item = item;
            this.count = count;
            this.units = units;
        }
    }

    public String id;
    public Kind kind;
    /** Contract this caravan serves, or null for a spot trade. */
    public String contract;
    /** Joint project this caravan serves (FUND deliveries and granary draws), or null. */
    public String project;
    /** The AI town (settlement id) at the other end. */
    public String town;
    public String nation;
    public String playerNation;
    /** The player colony whose warehouse receives or sent the goods. */
    public int colonyId = -1;
    public String dimension;
    public String player;
    public String playerName;
    public List<Cargo> cargo = new ArrayList<>();
    /** Currency paid for the cargo (for the ledger and the board). */
    public int value;
    public long sentDay;
    public long arriveDay;
    public int distance;
    public double risk;
    /** Rolled when the caravan leaves (like envoys): a lost caravan is reported on its arrival day. */
    public boolean lost;
    /** Government Phase 5 (design 19.4): the enemy faction that intercepted it (it is then lost), or null. */
    public String interceptedBy;
    /** Whether the war's interdiction roll has been made for this caravan. */
    public boolean interdictionChecked;
    /** Day it first found the warehouse full (it waits and tries again daily); -1 when not waiting. */
    public long waitingSince = -1;

    public boolean empty()
    {
        for (final Cargo c : cargo)
        {
            if (c.count > 0)
            {
                return false;
            }
        }
        return true;
    }

    public int items()
    {
        int n = 0;
        for (final Cargo c : cargo)
        {
            n += c.count;
        }
        return n;
    }
}
