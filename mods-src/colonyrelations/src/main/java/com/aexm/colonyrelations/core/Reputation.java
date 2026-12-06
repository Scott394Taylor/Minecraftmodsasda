package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Trait;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The player's Reputation profile (spec 4): Just, Merciful, Strict, Generous and Romantic-minded, built from the
 * choices they make in events ({@code reputation} effect). Citizens whose traits favour the player's top profile gain
 * Loyalty toward them faster.
 * <p>
 * Points are kept in each colony's save, where the choice was made (mark {@code rep|<player>|<profile>}), and a
 * player's profile is the sum over every colony on the server, so it follows the player like the spec's player
 * attachment would, without a second save (phase-4 report, D41).
 * <p>
 * Which traits favour which profile: the spec gives two examples ("Loyal/Proud favor Strict; Gentle/Warm favor
 * Merciful"); the other three rows are ours, read from the trait table's "event preference" column. The size of
 * "faster" is ours too: {@link #LOYALTY_BONUS}.
 */
public final class Reputation
{
    /** Loyalty gains toward a player whose top profile the citizen favours count this much more (ours: +20%). */
    public static final float LOYALTY_BONUS = 1.2f;

    public enum Profile
    {
        /** Spec 4 has no example; ours: Practical ("fast, cheap fixes") and Stubborn ("being proven right"). */
        JUST(Trait.PRACTICAL, Trait.STUBBORN),
        /** Spec 4: Gentle and Warm. */
        MERCIFUL(Trait.GENTLE, Trait.WARM),
        /** Spec 4: Loyal and Proud. */
        STRICT(Trait.LOYAL, Trait.PROUD),
        /** Ours: Ambitious ("rare materials"), Adventurous ("exotic food") and Cheerful ("festivals"). */
        GENEROUS(Trait.AMBITIOUS, Trait.ADVENTUROUS, Trait.CHEERFUL),
        /** Ours: Romantic ("courtship, weddings") and Jealous ("exclusive commitment"). */
        ROMANTIC(Trait.ROMANTIC, Trait.JEALOUS);

        private final List<Trait> favouredBy;

        Profile(final Trait... favouredBy)
        {
            this.favouredBy = List.of(favouredBy);
        }

        public List<Trait> favouredBy()
        {
            return favouredBy;
        }

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }

        public String translationKey()
        {
            return "colonyrelations.reputation." + id();
        }

        @Nullable
        public static Profile byId(final String id)
        {
            for (final Profile p : values())
            {
                if (p.id().equals(id) || ("romantic_minded".equals(id) && p == ROMANTIC))
                {
                    return p;
                }
            }
            return null;
        }
    }

    private Reputation()
    {
    }

    public static String key(final UUID player, final Profile profile)
    {
        return "rep|" + player + "|" + profile.id();
    }

    public static void add(final RelationsService svc, final UUID player, final Profile profile, final int points)
    {
        if (points == 0)
        {
            return;
        }
        final String key = key(player, profile);
        svc.book().setMark(key, svc.book().mark(key, 0) + points);
        svc.markDirty();
    }

    /** Points of one colony only. */
    public static Map<Profile, Integer> points(final RelationsService svc, final UUID player)
    {
        final Map<Profile, Integer> out = new EnumMap<>(Profile.class);
        for (final Profile p : Profile.values())
        {
            out.put(p, (int) svc.book().mark(key(player, p), 0));
        }
        return out;
    }

    /** Points summed over every colony on this server. */
    public static Map<Profile, Integer> points(final UUID player)
    {
        final Map<Profile, Integer> out = new EnumMap<>(Profile.class);
        for (final Profile p : Profile.values())
        {
            out.put(p, 0);
        }
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            if (colony.getWorld() == null || colony.getWorld().isClientSide())
            {
                continue;
            }
            points(RelationsService.of(colony), player).forEach((p, n) -> out.merge(p, n, Integer::sum));
        }
        return out;
    }

    /** The profile with the most points (above 0), first in the list on a tie; null while all are 0 or below. */
    @Nullable
    public static Profile top(final Map<Profile, Integer> points)
    {
        Profile best = null;
        int bestPoints = 0;
        for (final Profile p : Profile.values())
        {
            final int n = points.getOrDefault(p, 0);
            if (n > bestPoints)
            {
                best = p;
                bestPoints = n;
            }
        }
        return best;
    }

    /** Multiplier for a positive Loyalty gain from a citizen with these traits toward a player with these points. */
    public static float loyaltyMultiplier(final List<Trait> citizenTraits, final Map<Profile, Integer> playerPoints)
    {
        final Profile top = top(playerPoints);
        if (top == null)
        {
            return 1f;
        }
        for (final Trait t : citizenTraits)
        {
            if (top.favouredBy().contains(t))
            {
                return LOYALTY_BONUS;
            }
        }
        return 1f;
    }
}
