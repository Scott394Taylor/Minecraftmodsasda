package com.aexm.colonynations.api.event;

/**
 * A trade completed (spec 06 Public API; docs/economy/design.md 16). Posted on the server thread for each purchase a
 * citizen makes at a Market stall (Phase 3b). {@code sellerSide} and {@code buyerSide} are ledger account keys (for
 * example {@code "p:<settlementId>"} for a town's payroll, {@code "h:<settlementId>|<citizenUuid>"} for a citizen's
 * purse); {@code goods} is the item id; {@code value} its price in emeralds; {@code emeralds} the emeralds that moved
 * (equal to the value: barter modes still pay from purses, D-E25); {@code barter} is true where the settlement's
 * exchange mode is mostly barter (coin share below one half).
 */
public class TradeCompletedEvent extends NationsEvent
{
    private final String sellerSide;
    private final String buyerSide;
    private final String goods;
    private final double value;
    private final double emeralds;
    private final boolean barter;

    public TradeCompletedEvent(final String sellerSide, final String buyerSide, final String goods, final double value, final double emeralds,
        final boolean barter)
    {
        this.sellerSide = sellerSide;
        this.buyerSide = buyerSide;
        this.goods = goods;
        this.value = value;
        this.emeralds = emeralds;
        this.barter = barter;
    }

    public String sellerSide()
    {
        return sellerSide;
    }

    public String buyerSide()
    {
        return buyerSide;
    }

    public String goods()
    {
        return goods;
    }

    public double value()
    {
        return value;
    }

    public double emeralds()
    {
        return emeralds;
    }

    public boolean barter()
    {
        return barter;
    }
}
