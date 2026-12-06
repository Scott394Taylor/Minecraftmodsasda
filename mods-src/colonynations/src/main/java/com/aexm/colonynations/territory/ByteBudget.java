package com.aexm.colonynations.territory;

/**
 * Bandwidth budget of the territory sync per player (spec 03 section 3.4: "no more than X KB per second per player in
 * steady state"; design.md section 8.2). A token bucket: {@code bytesPerSecond} flow in (20 ticks a second) up to
 * {@code burst}; a message may be sent while the bucket is above zero and its size is taken out, so one large region
 * never stalls the queue but the average stays at the rate. Pure.
 */
public final class ByteBudget
{
    private final double perTick;
    private final double burst;
    private double tokens;
    private long sent;

    public ByteBudget(final int bytesPerSecond, final int burst)
    {
        this.perTick = Math.max(1, bytesPerSecond) / 20.0;
        this.burst = Math.max(1, burst);
        this.tokens = this.burst;
    }

    public void tick(final int ticks)
    {
        tokens = Math.min(burst, tokens + perTick * Math.max(0, ticks));
    }

    public boolean canSend()
    {
        return tokens > 0;
    }

    public void spend(final int bytes)
    {
        tokens -= bytes;
        sent += bytes;
    }

    public long sent()
    {
        return sent;
    }

    public double tokens()
    {
        return tokens;
    }
}
