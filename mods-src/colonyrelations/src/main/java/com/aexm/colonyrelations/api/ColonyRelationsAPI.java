package com.aexm.colonyrelations.api;

/**
 * Static access point. Installed by Colony Relations during mod construction, so dependants can call
 * {@link #get()} from their own common setup onwards.
 */
public final class ColonyRelationsAPI
{
    /** Bumped on breaking API changes only; additive changes keep the number. */
    public static final int API_VERSION = 1;

    private static IColonyRelationsAPI instance;

    private ColonyRelationsAPI()
    {
    }

    public static IColonyRelationsAPI get()
    {
        if (instance == null)
        {
            throw new IllegalStateException("Colony Relations is not loaded yet");
        }
        return instance;
    }

    /** Internal: called once by the mod constructor. */
    public static void install(final IColonyRelationsAPI api)
    {
        if (instance != null)
        {
            throw new IllegalStateException("Colony Relations API already installed");
        }
        instance = api;
    }
}
