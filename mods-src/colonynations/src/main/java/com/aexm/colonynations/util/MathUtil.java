package com.aexm.colonynations.util;

public final class MathUtil
{
    private MathUtil()
    {
    }

    public static double clamp(final double v, final double lo, final double hi)
    {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static int clamp(final int v, final int lo, final int hi)
    {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static double round2(final double v)
    {
        return Math.round(v * 100.0) / 100.0;
    }
}
