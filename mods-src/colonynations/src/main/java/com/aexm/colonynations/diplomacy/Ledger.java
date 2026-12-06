package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.persist.WorldState;

import java.util.ArrayList;
import java.util.List;

/**
 * Argument encoding for {@link LedgerEntry} (spec B1, "Diplomatic Ledger"). Entries store a translation key and
 * plain-string arguments, so the ledger is rendered in the reader's language and shows current nation names:
 * <ul>
 *     <li>{@code key:<translation key>}: translated text (e.g. a refusal reason);</li>
 *     <li>{@code nation:<id>}: the nation's current name;</li>
 *     <li>{@code treaty:<type>}: the treaty's translated name;</li>
 *     <li>anything else: shown as written (numbers).</li>
 * </ul>
 */
public final class Ledger
{
    public static final String KEY = "key:";
    public static final String NATION = "nation:";
    public static final String TREATY = "treaty:";

    private Ledger()
    {
    }

    public static String key(final String translationKey)
    {
        return KEY + translationKey;
    }

    public static String nation(final String id)
    {
        return NATION + id;
    }

    public static String treaty(final String type)
    {
        return TREATY + type;
    }

    /** Newest first, at most {@code max} entries of one nation's ledger, optionally only those involving {@code other}. */
    public static List<LedgerEntry> read(final WorldState state, final String nationId, final String other, final int max)
    {
        final List<LedgerEntry> all = state.ledgers.getOrDefault(nationId, List.of());
        final List<LedgerEntry> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < max; i--)
        {
            final LedgerEntry e = all.get(i);
            if (other == null || other.equals(e.from) || other.equals(e.to))
            {
                out.add(e);
            }
        }
        return out;
    }
}
