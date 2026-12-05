package com.aexm.colonynations.diplomacy;

/**
 * One itemized reason in an Opinion score (spec B2), e.g. "+15 Trade partner, 20 days left".
 * <ul>
 *     <li>FIXED: full {@code amount} until {@code expiresDay}, then gone (ongoing situations: an active treaty).</li>
 *     <li>DECAY: falls linearly from {@code amount} at {@code startDay} to 0 at {@code expiresDay} (one-off acts: gifts, insults).</li>
 * </ul>
 * {@code expiresDay < 0} means it never expires (FIXED only, e.g. marriage alliance).
 */
public final class OpinionModifier
{
    public enum Mode
    {
        FIXED,
        DECAY
    }

    public String reason;
    public double amount;
    public long startDay;
    public long expiresDay = -1;
    public Mode mode = Mode.DECAY;

    public OpinionModifier()
    {
    }

    public OpinionModifier(final String reason, final double amount, final long startDay, final long expiresDay, final Mode mode)
    {
        this.reason = reason;
        this.amount = amount;
        this.startDay = startDay;
        this.expiresDay = expiresDay;
        this.mode = mode;
    }

    public double valueAt(final long day)
    {
        if (expiresDay >= 0 && day >= expiresDay)
        {
            return 0;
        }
        if (mode == Mode.FIXED || expiresDay < 0)
        {
            return amount;
        }
        final double span = Math.max(1, expiresDay - startDay);
        final double left = (expiresDay - day) / span;
        return amount * Math.max(0, Math.min(1, left));
    }

    public boolean expired(final long day)
    {
        return expiresDay >= 0 && day >= expiresDay;
    }

    public long daysLeft(final long day)
    {
        return expiresDay < 0 ? -1 : Math.max(0, expiresDay - day);
    }
}
