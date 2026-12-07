package com.aexm.colonynations.api.event;

/**
 * A settlement's price of a resource jumped (spec 06 Public API "price spike"; docs/economy/design.md 9.2): today's
 * price is at least {@code price_rules} {@code spikeRatio} (1.5) times the mean of the previous 7 days. Posted at dawn,
 * once per spike, and again for that settlement and resource only after the price fell back below the mean. Prices are
 * emeralds per resource unit; {@code resource} is a resource id (food, wood, stone, ore, goods, luxury).
 */
public class PriceSpikeEvent extends NationsEvent
{
    private final String settlementId;
    private final String resource;
    private final double previousMean;
    private final double price;

    public PriceSpikeEvent(final String settlementId, final String resource, final double previousMean, final double price)
    {
        this.settlementId = settlementId;
        this.resource = resource;
        this.previousMean = previousMean;
        this.price = price;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public String resource()
    {
        return resource;
    }

    public double previousMean()
    {
        return previousMean;
    }

    public double price()
    {
        return price;
    }
}
