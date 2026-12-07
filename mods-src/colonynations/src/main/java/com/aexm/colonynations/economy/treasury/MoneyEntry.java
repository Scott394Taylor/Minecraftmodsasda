package com.aexm.colonynations.economy.treasury;

/** One logged transfer (saved; plain public fields for Gson). Accounts are {@link Account#key()} strings. */
public final class MoneyEntry
{
    public long day;
    public String from;
    public String to;
    public double amount;
    public String category;
    public String note;

    public MoneyEntry()
    {
    }

    public MoneyEntry(final long day, final String from, final String to, final double amount, final String category, final String note)
    {
        this.day = day;
        this.from = from;
        this.to = to;
        this.amount = amount;
        this.category = category;
        this.note = note;
    }
}
