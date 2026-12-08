package com.aexm.colonynations.capital;

import java.util.List;
import java.util.Map;

/**
 * The AI faction leader's own skin (docs/capitals/design.md section 15.27, Scott 2026-12-08: "I want the faction leader of an
 * AI faction to have a unique skin that matches their factions settlement type and government type").
 * <p>
 * One look per culture and government, all 65 combinations (a faction can change its government, {@code
 * Governments.java}). The culture sets the colours, the government the dress (sources in design 15.27). Each look has a
 * male and a female skin in each of MineColonies' four citizen skin tones, so the leader keeps the tone it was born with.
 * The skins are original art made by {@code tools/art/gen_leader_skins.py}.
 * <p>
 * The server publishes which colonies' leader seat wears which look ({@link #publish}); the councillor job's model lookup
 * reads it ({@code JobCouncillor#getModel}). The client registers every look as a MineColonies model type
 * ({@code ui/LeaderModelTypes}). Pure: no game classes.
 */
public final class LeaderLook
{
    /** Set by the server from {@code capitals.aiLeaderLook}; tests keep true. */
    public static volatile boolean enabled = true;

    public static final String NAMESPACE = "colonynations";

    /** The cultures with skins (data/colonynations/colonynations/cultures; {@code LeaderLookTest} checks the list). */
    public static final List<String> CULTURES = List.of("jadecourt", "northfolk", "stonehold", "sunreach", "valeborn");

    /** The governments with skins (data/colonynations/colonynations/governments; checked by {@code LeaderLookTest}). */
    public static final List<String> GOVERNMENTS = List.of("clan_chiefdom", "ecclesiastical_principality", "holy_lordship", "jarldom",
        "merchant_republic", "military_order_state", "mining_free_town", "monarchy", "pharaonic_throne", "polis", "sapa_empire", "shogunate",
        "sultanate");

    /**
     * MineColonies' citizen skin tones, the texture suffixes of {@code CitizenData.SUFFIXES}
     * ({@code core/colony/CitizenData.java:101} at tag v1.21.1-1.1.1420: "_b", "_d", "_a", "_w"; default "_b",
     * {@code AbstractEntityCitizen.java:311}).
     */
    public static final List<String> TONES = List.of("_a", "_b", "_d", "_w");

    public static final String DEFAULT_TONE = "_b";

    private static volatile Map<Integer, String> byColony = Map.of();

    private LeaderLook()
    {
    }

    /** The look's path ("leader_northfolk_jarldom"), or null for a culture or government without skins. */
    public static String path(final String culture, final String government)
    {
        if (culture == null || government == null || !CULTURES.contains(culture) || !GOVERNMENTS.contains(government))
        {
            return null;
        }
        return "leader_" + culture + "_" + government;
    }

    /** The model type id ("colonynations:leader_northfolk_jarldom"), or null as {@link #path}. */
    public static String modelId(final String culture, final String government)
    {
        final String path = path(culture, government);
        return path == null ? null : NAMESPACE + ":" + path;
    }

    /** {@code tone} when it is one of {@link #TONES}, else {@link #DEFAULT_TONE}. */
    public static String tone(final String tone)
    {
        return tone != null && TONES.contains(tone) ? tone : DEFAULT_TONE;
    }

    /**
     * The skin's resource path in the colonynations namespace. It sits under {@code citizen/default/} so its path contains
     * the default texture style and the tone suffix: {@code AbstractEntityCitizen#getTexture} (lines 277-287 at the tag)
     * recomputes a texture whose path lacks either, every frame.
     */
    public static String texture(final String path, final boolean female, final String tone)
    {
        return "textures/entity/citizen/default/leader/" + path + (female ? "_f" : "_m") + tone(tone) + ".png";
    }

    /** The look published for {@code colonyId}'s leader seat, or null (the stock aristocrat). */
    public static String forColony(final int colonyId)
    {
        return enabled ? byColony.get(colonyId) : null;
    }

    /** Colony id to model id, from the server's leader keeper. */
    public static void publish(final Map<Integer, String> looks)
    {
        byColony = looks == null ? Map.of() : Map.copyOf(looks);
    }

    public static void reset()
    {
        byColony = Map.of();
        enabled = true;
    }
}
