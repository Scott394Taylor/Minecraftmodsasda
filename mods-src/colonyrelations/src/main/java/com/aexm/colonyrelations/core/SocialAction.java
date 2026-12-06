package com.aexm.colonyrelations.core;

import java.util.Locale;

/**
 * The four everyday player actions (spec section 6), on the Relationships tab and in the dialogue window. Each spends
 * one of the player's daily actions on that citizen. The romance answers (flirt, date, court, propose, comfort) live
 * in the dialogue window ({@code PlayerRomance}); leader actions arrive in Phase 4.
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
