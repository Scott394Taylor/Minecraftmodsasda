package com.aexm.colonynations.power.strategy;

/**
 * The seven response strategies of spec 04 section 3 (docs/power/design.md section 12). A faction picks one toward every
 * significant threat, and Opportunist or Hegemonic toward a weaker or distracted neighbour (reading D-P21). The ids are
 * the keys of {@code strategy_weights/} and {@code trait_modifiers/} and of the lang keys
 * {@code colonynations.power.strategy.<id>}. "Buck-pass" is the spec's label, which it marks UNVERIFIED; ground-truth
 * section 3 traces it to Mearsheimer (2001) at second hand (risk R-P7).
 */
public enum Strategy
{
    /** Seeks alliances against the threat, arms up, signs defensive pacts; a weak faction seeks a protector. */
    BALANCE("balance"),
    /** Aligns with the threat: tribute, vassal treaty, favourable trade. */
    BANDWAGON("bandwagon"),
    /** Waits for a third faction to confront the threat; stays neutral. */
    BUCK_PASS("buck_pass"),
    /** Attacks or pressures a weakening or distracted neighbour. */
    OPPORTUNIST("opportunist"),
    /** Uses superiority to demand vassalage or tribute from a weaker neighbour. */
    HEGEMONIC("hegemonic"),
    /** Ignores the threat unless it is adjacent; fortifies. */
    SECLUSION("seclusion"),
    /** Improves relations with a strong but non-hostile faction. */
    ACCOMMODATE("accommodate");

    private final String id;

    Strategy(final String id)
    {
        this.id = id;
    }

    public String id()
    {
        return id;
    }

    /** The strategy of an id, or null. */
    public static Strategy of(final String id)
    {
        for (final Strategy s : values())
        {
            if (s.id.equals(id))
            {
                return s;
            }
        }
        return null;
    }
}
