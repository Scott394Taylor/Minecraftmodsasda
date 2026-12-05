package com.aexm.colonyminds.api;

/**
 * Entry point for other mods.
 * <p>
 * Versioning: {@link #API_VERSION} only changes on a breaking change. Additions keep the number.
 * Check it in your mod constructor if you depend on a minimum version.
 */
public final class ColonyMindsApi
{
    /** Bumped on breaking API changes only. */
    public static final int API_VERSION = 1;

    private static volatile IColonyMindsApi instance;

    private ColonyMindsApi()
    {
    }

    /**
     * @return the API, available from {@code FMLCommonSetupEvent} onwards.
     * @throws IllegalStateException if Colony Minds has not finished setting up yet.
     */
    public static IColonyMindsApi get()
    {
        final IColonyMindsApi api = instance;
        if (api == null)
        {
            throw new IllegalStateException("Colony Minds API requested before common setup");
        }
        return api;
    }

    /** Internal: set once by Colony Minds. */
    public static void install(final IColonyMindsApi api)
    {
        if (instance != null)
        {
            throw new IllegalStateException("Colony Minds API installed twice");
        }
        instance = api;
    }
}
