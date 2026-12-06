package com.aexm.colonyfreight.network;

/**
 * Phase 6: fits colony coordinates (x, z) into the Network Map pane. One scale for both axes (no distortion), north
 * up, the area centred, a margin around it, and at least {@code minSpan} blocks shown so a tiny colony is not blown
 * up. Example: blocks x 0..200, z 0..100 into a 164 x 104 pane with margin 4: span 200, scale = min(156/200, 96/100)
 * = 0.78; x 0 maps to 4, x 200 to 160, and z is centred vertically.
 */
public record MapProjection(double centreX, double centreZ, double scale, double offX, double offZ)
{
    public static MapProjection fit(final int minX, final int minZ, final int maxX, final int maxZ, final int width, final int height,
                                    final int margin, final int minSpan)
    {
        final double spanX = Math.max(minSpan, maxX - minX);
        final double spanZ = Math.max(minSpan, maxZ - minZ);
        final double usableW = Math.max(1, width - 2 * margin);
        final double usableH = Math.max(1, height - 2 * margin);
        final double scale = Math.min(usableW / spanX, usableH / spanZ);
        final double cx = (minX + maxX) / 2.0;
        final double cz = (minZ + maxZ) / 2.0;
        // Pixel = (block - centre) * scale + paneCentre
        return new MapProjection(cx, cz, scale, width / 2.0, height / 2.0);
    }

    public int px(final double x)
    {
        return (int) Math.round((x - centreX) * scale + offX);
    }

    public int py(final double z)
    {
        return (int) Math.round((z - centreZ) * scale + offZ);
    }
}
