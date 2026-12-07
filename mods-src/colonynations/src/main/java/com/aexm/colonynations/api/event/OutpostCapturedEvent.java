package com.aexm.colonynations.api.event;

/**
 * Outposts (spec 05 Public API; docs/outposts/design.md section 9.1, 9.2 and 10.4, Phase 5a): an outpost changed
 * faction by a siege ({@code captured}), a peace or an ultimatum ({@code ceded}) or the garrison's surrender
 * ({@code surrendered}). Posted on the NeoForge bus after the records moved; not cancellable.
 */
public class OutpostCapturedEvent extends NationsEvent
{
    private final String settlementId;
    private final String fromFactionId;
    private final String toFactionId;
    private final String how;

    public OutpostCapturedEvent(final String settlementId, final String fromFactionId, final String toFactionId, final String how)
    {
        this.settlementId = settlementId;
        this.fromFactionId = fromFactionId;
        this.toFactionId = toFactionId;
        this.how = how;
    }

    /** The outpost's settlement id. */
    public String settlementId()
    {
        return settlementId;
    }

    /** The faction that lost it. */
    public String fromFactionId()
    {
        return fromFactionId;
    }

    /** The faction that holds it now. */
    public String toFactionId()
    {
        return toFactionId;
    }

    /** captured, ceded or surrendered. */
    public String how()
    {
        return how;
    }
}
