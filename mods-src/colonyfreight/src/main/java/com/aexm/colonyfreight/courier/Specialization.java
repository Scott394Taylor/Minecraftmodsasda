package com.aexm.colonyfreight.courier;

import java.util.Locale;

/**
 * Courier specializations (spec B5). In Phase 2 they are routing roles for MineColonies' own couriers: the
 * Dispatcher prefers to give each courier the kind of work its role is for. Native carry capacity and speed are
 * unchanged (changing them would mean patching MineColonies' courier AI); docs/03 section 6.
 */
public enum Specialization
{
    /** Default: takes anything, no preference. */
    GENERALIST,
    /** Critical and High single deliveries. */
    RUNNER,
    /** Big same-destination batches: builder waves, bulk. */
    HAULER,
    /** Pickup loops. */
    COLLECTOR,
    /** Reserved: works inside the Distribution Center (Phase 3). */
    STOCKER,
    /** Reserved: stationed at a Depot (Phase 4). */
    DEPOT_KEEPER;

    public String key()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Specialization parse(final String s)
    {
        if (s == null)
        {
            return null;
        }
        for (final Specialization v : values())
        {
            if (v.name().equalsIgnoreCase(s.trim()))
            {
                return v;
            }
        }
        return null;
    }

    /** Roles a player can pick in Phase 2. */
    public boolean selectable()
    {
        return this != STOCKER && this != DEPOT_KEEPER;
    }

    /** Next role a player can pick, in the order Generalist, Runner, Hauler, Collector, then back to Generalist. */
    public Specialization nextSelectable()
    {
        final Specialization[] all = values();
        int i = ordinal();
        for (int n = 0; n < all.length; n++)
        {
            i = (i + 1) % all.length;
            if (all[i].selectable())
            {
                return all[i];
            }
        }
        return GENERALIST;
    }
}
