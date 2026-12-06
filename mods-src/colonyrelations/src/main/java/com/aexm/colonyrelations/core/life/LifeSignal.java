package com.aexm.colonyrelations.core.life;

/** Things the rules report so the game side can announce them, start events or handle items. */
public enum LifeSignal
{
    COURT_ACCEPTED,
    COURT_REFUSED,
    DATE,
    /** a asked b on a date and b said no (2-day cooldown). */
    DATE_REFUSED,
    ARGUMENT,
    BREAKUP,
    /** a wants to propose to b and needs a ring. */
    RING_WANTED,
    /** a proposed to b with a Wedding Ring and b accepted. */
    ENGAGED,
    /** The same, but a gave up waiting for a ring and proposed without one. */
    ENGAGED_NO_RING,
    PROPOSAL_REFUSED,
    /** A married couple needs the leader (Marital Dispute). */
    DISPUTE,
    RECONCILED,
    DIVORCED,
    GRIEF_OVER;

    /** Receives signals; a and b are citizen ids (b is -1 when there is no second party). */
    @FunctionalInterface
    public interface Sink
    {
        void accept(LifeSignal signal, int a, int b);
    }
}
