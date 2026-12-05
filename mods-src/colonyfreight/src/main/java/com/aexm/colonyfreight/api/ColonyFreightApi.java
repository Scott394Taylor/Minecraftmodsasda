package com.aexm.colonyfreight.api;

import org.jetbrains.annotations.Nullable;

/** Holder for the API instance. Null until Colony Freight's constructor has run. */
public final class ColonyFreightApi
{
    private static IColonyFreightApi instance;

    private ColonyFreightApi()
    {
    }

    @Nullable
    public static IColonyFreightApi get()
    {
        return instance;
    }

    public static void install(final IColonyFreightApi api)
    {
        if (instance != null)
        {
            throw new IllegalStateException("Colony Freight API already installed");
        }
        instance = api;
    }
}
