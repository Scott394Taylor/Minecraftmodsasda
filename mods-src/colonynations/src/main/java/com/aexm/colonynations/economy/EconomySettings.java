package com.aexm.colonynations.economy;

/**
 * Config section {@code economy} as the pure classes see it (pushed by {@code core/EconomyService} each tick, reset by
 * {@code NationsService.clear}). Defaults are the design's (docs/economy/design.md section 17).
 *
 * @param enabled         master switch: off = the flows behave as before 06 (the ledger still logs, nothing else
 *                        changes)
 * @param logSize         transfers kept in the overall log
 * @param solventDays     days solvent before a new bankruptcy posts its event again (design 2.7)
 * @param writeOffDays    arrears older than this are written off
 * @param stabilityCost   Stability target lost while bankrupt
 * @param legitimacyCost  Legitimacy lost when arrears are written off
 * @param ledgerIncome    Balance of Power reads income from the ledger (design 2.8) instead of the change in funds
 * @param reformDays      days a reform's change of exchange mode takes (design 7.4)
 * @param reformStabilityCost Stability target lost while the mode changes
 */
public record EconomySettings(boolean enabled, int logSize, int solventDays, int writeOffDays, double stabilityCost,
                              double legitimacyCost, boolean ledgerIncome, int reformDays, double reformStabilityCost)
{
    public static final EconomySettings DEFAULT = new EconomySettings(true, 2000, 10, 60, 5, 5, true, 30, 5);

    /** Phase 1a's arguments; the Phase 2a ones take their defaults. */
    public EconomySettings(final boolean enabled, final int logSize, final int solventDays, final int writeOffDays, final double stabilityCost,
                           final double legitimacyCost, final boolean ledgerIncome)
    {
        this(enabled, logSize, solventDays, writeOffDays, stabilityCost, legitimacyCost, ledgerIncome, 30, 5);
    }

    private static volatile EconomySettings current = DEFAULT;

    public static EconomySettings get()
    {
        return current;
    }

    public static void set(final EconomySettings s)
    {
        current = s == null ? DEFAULT : s;
    }

    public static void reset()
    {
        current = DEFAULT;
    }
}
