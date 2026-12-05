package com.aexm.colonynations.diplomacy;

import java.util.ArrayList;
import java.util.List;

/** One line of the Diplomatic Ledger (spec B1): a translation key and its arguments, never pre-rendered text. */
public final class LedgerEntry
{
    public long day;
    public String from;
    public String to;
    public String key;
    public List<String> args = new ArrayList<>();

    public LedgerEntry()
    {
    }

    public LedgerEntry(final long day, final String from, final String to, final String key, final List<String> args)
    {
        this.day = day;
        this.from = from;
        this.to = to;
        this.key = key;
        this.args = new ArrayList<>(args);
    }
}
