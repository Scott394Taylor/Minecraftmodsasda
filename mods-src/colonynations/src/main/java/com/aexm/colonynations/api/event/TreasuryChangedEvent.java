package com.aexm.colonynations.api.event;

/**
 * A faction's funds changed through the Emerald Economy's ledger (spec 06 Public API "treasury changed";
 * docs/economy/design.md section 16). Posted at most once per faction per tick with the net change of that tick, so a
 * busy day does not post hundreds. {@code funds} is the faction's spendable emeralds afterwards (treasury plus, for an
 * AI faction, its capital's purse).
 */
public class TreasuryChangedEvent extends NationsEvent
{
    private final String factionId;
    private final double change;
    private final double funds;

    public TreasuryChangedEvent(final String factionId, final double change, final double funds)
    {
        this.factionId = factionId;
        this.change = change;
        this.funds = funds;
    }

    public String factionId()
    {
        return factionId;
    }

    public double change()
    {
        return change;
    }

    public double funds()
    {
        return funds;
    }
}
