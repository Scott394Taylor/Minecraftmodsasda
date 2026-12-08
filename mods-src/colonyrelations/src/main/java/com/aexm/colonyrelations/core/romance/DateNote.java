package com.aexm.colonyrelations.core.romance;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A date in progress as one colony note string (single-player audit SP-4, D50), read and written by {@link Dates}:
 * citizen;startHour;offered;picked;spot;place;gift. Prompt and place ids are lower-case words, so ';' and ',' never
 * occur in them. Pure (no Minecraft or MineColonies classes), so JUnit can load it; unit tested.
 */
final class DateNote
{
    private DateNote()
    {
    }

    static String encode(final int citizenId, final long startHour, final List<String> offered, final List<String> picked,
                         @Nullable final Long spot, final String place, final boolean gift)
    {
        return citizenId + ";" + startHour + ";" + String.join(",", offered) + ";" + String.join(",", picked) + ";"
            + (spot == null ? "-" : Long.toString(spot)) + ";" + place + ";" + (gift ? 1 : 0);
    }

    /** The fields of {@link #encode} (Integer, Long, List, List, Long or null, String, Boolean), or null when the note is not one. */
    @Nullable
    static Object[] decode(@Nullable final String note)
    {
        if (note == null)
        {
            return null;
        }
        final String[] f = note.split(";", -1);
        if (f.length != 7)
        {
            return null;
        }
        try
        {
            final int citizen = Integer.parseInt(f[0]);
            final long start = Long.parseLong(f[1]);
            final List<String> offered = f[2].isEmpty() ? List.of() : List.of(f[2].split(","));
            final List<String> picked = f[3].isEmpty() ? List.of() : List.of(f[3].split(","));
            final Long spot = "-".equals(f[4]) ? null : Long.parseLong(f[4]);
            return new Object[] {citizen, start, offered, picked, spot, f[5], "1".equals(f[6])};
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }
}
