package com.aexm.colonyrelations.api;

/**
 * Why a stat changed. Shown in the UI on hover ("Readable systems" pillar), so every change carries one.
 * The id is a namespaced string, e.g. {@code colonyrelations:gift_loved} or {@code mymod:quest_done};
 * its translation key is {@code reason.<namespace>.<path>}.
 */
public record Reason(String id)
{
    public static Reason of(final String id)
    {
        if (id == null || !id.contains(":"))
        {
            throw new IllegalArgumentException("Reason ids are namespaced (namespace:path): " + id);
        }
        return new Reason(id);
    }

    public String translationKey()
    {
        return "reason." + id.replace(':', '.');
    }
}
