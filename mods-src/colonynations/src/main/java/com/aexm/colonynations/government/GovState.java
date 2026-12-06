package com.aexm.colonynations.government;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A nation's government state (spec 01 section 2), saved with the nation (schema 2). Plain public fields, like the
 * rest of the saved state. Treasury is not here: emeralds come with the Emerald Economy module (06) and the resource
 * stockpile is the nation's existing treasury.
 */
public final class GovState
{
    /** Climate id of the capital when the government was set up. */
    public String climate;
    /** Seed of this government's rolls (traits, council names), so they can be explained and repeated. */
    public long seed;
    /** Day this government began. */
    public long since = -1;
    /** Institutional trait ids (two at founding). */
    public List<String> traits = new ArrayList<>();
    /** The current leader's personal trait ids (two; empty for player nations, where the player is the sovereign). */
    public List<String> leaderTraits = new ArrayList<>();
    public double stability = 50;
    public double legitimacy = 50;
    public double authority = 50;
    /** Accumulating points; earning and spending them starts in Phase 2. */
    public double influence;
    public double warSupport = 50;
    /** AI nations: ministry id -> councillor name. Player colonies staff the seats with citizens (council jobs). */
    public Map<String, String> council = new LinkedHashMap<>();
    /** Player nations: true once the player chose the government (Phase 1 allows one choice). */
    public boolean chosen;

    /** Fills collections a save left out. */
    public void repair()
    {
        if (traits == null) traits = new ArrayList<>();
        if (leaderTraits == null) leaderTraits = new ArrayList<>();
        if (council == null) council = new LinkedHashMap<>();
    }
}
