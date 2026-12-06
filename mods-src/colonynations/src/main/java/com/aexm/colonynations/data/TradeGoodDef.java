package com.aexm.colonynations.data;

/** A tradeable item and its price curve (data/.../trade_goods). Prices are in the configured currency. */
public final class TradeGoodDef
{
    public String item;
    public String resource;
    /** Price of one item at a settlement with no need and no surplus. */
    public double basePrice = 1.0;
    /** How strongly need/surplus move the price (docs/03, "Prices"). */
    public double elasticity = 0.6;
    /** Items in one abstract resource unit (for caravans and contracts). */
    public int perUnit = 16;
}
