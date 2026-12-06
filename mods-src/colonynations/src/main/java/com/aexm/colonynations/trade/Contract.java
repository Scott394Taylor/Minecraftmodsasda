package com.aexm.colonynations.trade;

/**
 * A recurring delivery between a player colony and an AI town (spec B4 "Trade contracts"; Phase 4). Plain data
 * saved as JSON; the rules are in {@link Contracts}.
 */
public final class Contract
{
    /** Seen from the player: BUY = the town delivers to the player's warehouse; SELL = the player delivers to the town. */
    public enum Kind
    {
        BUY,
        SELL
    }

    public String id;
    public Kind kind;
    public String playerNation;
    public String nation;
    public String town;
    public int colonyId = -1;
    public String dimension;
    public String player;
    public String playerName;
    public String good;
    public String item;
    public int lots;
    public int items;
    /** Currency per delivery, fixed when signed. */
    public int price;
    public int intervalDays;
    public int deliveries;
    public int done;
    public long signedDay;
    public long nextDay;
    /** Deliveries in a row the player could not make (no currency or no goods in the warehouse). */
    public int misses;
    /** Deliveries the town could not make (no stock, no room or no money). */
    public int shortfalls;
}
