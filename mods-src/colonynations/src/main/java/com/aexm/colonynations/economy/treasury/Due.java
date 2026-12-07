package com.aexm.colonynations.economy.treasury;

/**
 * Money a player faction owes (docs/economy/design.md 2.5): nothing leaves a player's storage without a player action,
 * so a payment it owes waits here until the player pays it from the Treasury page. Plain data, saved in
 * {@code EconomyRecord.dues}.
 */
public final class Due
{
    /** "d" + a number, unique in the save. */
    public String id;
    /** The player faction that owes it. */
    public String faction;
    /** Who gets it when paid: an account key ({@code f:<id>}, {@code t:<id>} or {@code w}). */
    public String creditor;
    /** A category id ({@link Category#id()}). */
    public String category;
    public double amount;
    /** The day it was first owed, and the last day more was added. */
    public long since;
    public long day;

    public Due()
    {
    }
}
