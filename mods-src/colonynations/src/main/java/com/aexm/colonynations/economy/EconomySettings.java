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
 * @param legacyPurseIncome Phase 4b part 2 (design 4.3): AI town purses still refill by themselves each day (the
 *                        pre-06 faucet); off, a town's money comes only from taxes' wages, mining, the Mint and trade
 * @param attrition       Phase 4b part 2 (design 4.1): the share of every AI town purse and citizen purse lost each day
 */
public record EconomySettings(boolean enabled, int logSize, int solventDays, int writeOffDays, double stabilityCost,
                              double legitimacyCost, boolean ledgerIncome, int reformDays, double reformStabilityCost,
                              boolean legacyPurseIncome, double attrition)
{
    /** Design 4.1's delta: 0.2% a day. */
    public static final double ATTRITION = 0.002;
    /** Whether the legacy purse refill runs by default (D-E34). */
    public static final boolean LEGACY_PURSE_INCOME = false;

    public static final EconomySettings DEFAULT = new EconomySettings(true, 2000, 10, 60, 5, 5, true, 30, 5, LEGACY_PURSE_INCOME, ATTRITION);

    /** Phase 2a's arguments; the Phase 4b ones take their defaults. */
    public EconomySettings(final boolean enabled, final int logSize, final int solventDays, final int writeOffDays, final double stabilityCost,
                           final double legitimacyCost, final boolean ledgerIncome, final int reformDays, final double reformStabilityCost)
    {
        this(enabled, logSize, solventDays, writeOffDays, stabilityCost, legitimacyCost, ledgerIncome, reformDays, reformStabilityCost,
            LEGACY_PURSE_INCOME, ATTRITION);
    }

    /** The same settings with the legacy purse refill on or off (tests and soaks). */
    public EconomySettings withPurseRefill(final boolean on)
    {
        return new EconomySettings(enabled, logSize, solventDays, writeOffDays, stabilityCost, legitimacyCost, ledgerIncome, reformDays,
            reformStabilityCost, on, attrition);
    }

    /** Whether AI town purses refill by themselves today: always with the module off (the pre-06 behaviour). */
    public boolean purseRefill()
    {
        return !enabled || legacyPurseIncome;
    }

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
