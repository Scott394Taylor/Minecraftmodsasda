package com.aexm.colonynations.api.event;

/**
 * A faction went bankrupt: upkeep fell due and its funds no longer cover what it owes (spec 06 Public API
 * "bankruptcy"; docs/economy/design.md section 2.7). Posted once when it happens, and again only after the faction has
 * gone {@code economy.solventDays} days without being bankrupt. {@code shortfall} = owed - funds; {@code arrears} =
 * everything it owes (unpaid upkeep plus a Sultanate's unpaid Janissary wages).
 */
public class BankruptcyEvent extends NationsEvent
{
    private final String factionId;
    private final double shortfall;
    private final double arrears;

    public BankruptcyEvent(final String factionId, final double shortfall, final double arrears)
    {
        this.factionId = factionId;
        this.shortfall = shortfall;
        this.arrears = arrears;
    }

    public String factionId()
    {
        return factionId;
    }

    public double shortfall()
    {
        return shortfall;
    }

    public double arrears()
    {
        return arrears;
    }
}
