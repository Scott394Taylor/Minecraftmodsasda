package com.aexm.colonyrelations.core;

import java.util.Locale;

/**
 * Player social actions available so far (spec section 6). Each one spends one of the player's daily actions on
 * that citizen. Flirt, dates, courting and leader actions arrive in Phases 3 and 4.
 */
public enum SocialAction
{
    TALK,
    ASK_WORK,
    COMPLIMENT,
    GIFT;

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey()
    {
        return "colonyrelations.action." + id();
    }

    public static SocialAction byId(final String id)
    {
        for (final SocialAction a : values())
        {
            if (a.id().equals(id))
            {
                return a;
            }
        }
        return null;
    }
}
