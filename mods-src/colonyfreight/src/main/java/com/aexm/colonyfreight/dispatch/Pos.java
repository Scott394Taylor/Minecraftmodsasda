package com.aexm.colonyfreight.dispatch;

/** A block position without Minecraft classes, so planning code can be unit tested. */
public record Pos(int x, int y, int z)
{
    public double dist(final Pos o)
    {
        final double dx = x - o.x;
        final double dy = y - o.y;
        final double dz = z - o.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
