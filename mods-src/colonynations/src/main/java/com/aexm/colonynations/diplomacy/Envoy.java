package com.aexm.colonynations.diplomacy;

/**
 * An envoy on the road (spec B1, "Envoy"; Phase 3). Plain data saved with the world. The envoy is abstract: it is
 * not a real citizen walking the road, its travel time comes from the distance (docs/12-phase-3.md, deviation D1).
 * Rules are in {@link Envoys}.
 */
public final class Envoy
{
    public enum Kind
    {
        /** First contact with a nation the player has only heard of. */
        INTRODUCE,
        /** Carries a treaty proposal ({@link #treaty}). */
        PROPOSE,
        /** Asks to extend an active treaty ({@link #treatyId}). */
        RENEW,
        /** Carries a gift of {@link #amount} currency. */
        GIFT,
        /** Proposes a joint project of type {@link #treaty} with town {@link #treatyId}; {@link #amount} is the player's share in percent. */
        PROJECT
    }

    public String id;
    public Kind kind = Kind.PROPOSE;
    /** Sending (player) nation and receiving (AI) nation. */
    public String from;
    public String to;
    /** UUID and name of the player who sent it, so the answer reaches them. */
    public String player;
    public String playerName;
    /** Treaty type for PROPOSE. */
    public String treaty;
    /** Treaty id for RENEW. */
    public String treatyId;
    /** Currency amount for GIFT. */
    public int amount;
    /** PROPOSE with a payment (spec 10 part 3b2, overhaul design 8.13): how many times {@link #amount} is paid; 0 or 1 = once. */
    public int installments;
    public long sentDay;
    /** Day it reaches the other nation's capital. */
    public long arriveDay;
    /** Day the other nation answers (arrival plus its government's deliberation). */
    public long answerDay;
    /** Distance travelled in blocks (shown in the ledger and the UI). */
    public int distance;
    /** Decided when it leaves (chance from {@code Caravans.risk}); a lost envoy never arrives. */
    public boolean lost;
    /** PROJECT: the player colony that would fund it (its warehouse) and its dimension. */
    public int colonyId = -1;
    public String dimension;
}
