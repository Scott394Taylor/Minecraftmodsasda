package com.aexm.colonyrelations.core;

/**
 * The single romance gate (spec section 2). Pure Java so it is unit-tested without Minecraft.
 * <p>
 * Order matters and is fixed: the child check comes first and does not depend on any config value, so no
 * setting, listener or API call can let a child into a romantic state. The unfree check comes next and does not depend
 * on any config value either: a citizen another mod reports as unfree (a war captive of Colony Nations, see
 * {@code integration/Vetoes}) never courts, loves or marries. Config switches can only add refusals.
 */
public final class RomanceGate
{
    public enum Pool
    {
        ADULT_FEMALE,
        ADULT_MALE,
        ADULT_ANY
    }

    /** What the gate needs to know about one side. Players are always adults and free. */
    public record Party(boolean player, boolean child, boolean female, boolean unfree)
    {
        public static Party ofPlayer()
        {
            return new Party(true, false, false, false);
        }

        public static Party ofCitizen(final boolean child, final boolean female)
        {
            return new Party(false, child, female, false);
        }

        /** A citizen with the unfree flag (a captive, reported by another mod over IMC). */
        public static Party ofCitizen(final boolean child, final boolean female, final boolean unfree)
        {
            return new Party(false, child, female, unfree);
        }
    }

    public record Settings(boolean enableRomance, boolean enablePlayerRomance, Pool playerPool)
    {
        public static final Settings DEFAULT = new Settings(true, true, Pool.ADULT_FEMALE);
    }

    private RomanceGate()
    {
    }

    /**
     * @param related true when MineColonies links them as parent/child/sibling (either direction).
     */
    public static boolean canRomance(final Party a, final Party b, final boolean related, final Settings settings)
    {
        // 1. Adults only. Hard rule, never configurable.
        if (a.child() || b.child())
        {
            return false;
        }
        // 1b. Never an unfree citizen (Colony Nations' war captives: its spec 01 section 1.5 says captive status excludes
        //     courtship, romance and marriage). Hard rule, never configurable.
        if (a.unfree() || b.unfree())
        {
            return false;
        }
        // 2. Player–player relationships are out of scope.
        if (a.player() && b.player())
        {
            return false;
        }
        // 3. Family members never.
        if (related)
        {
            return false;
        }
        // 4. Server switches.
        if (!settings.enableRomance())
        {
            return false;
        }
        if (a.player() || b.player())
        {
            if (!settings.enablePlayerRomance())
            {
                return false;
            }
            final Party citizen = a.player() ? b : a;
            return switch (settings.playerPool())
            {
                case ADULT_FEMALE -> citizen.female();
                case ADULT_MALE -> !citizen.female();
                case ADULT_ANY -> true;
            };
        }
        return true;
    }
}
