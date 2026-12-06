package com.aexm.colonynations.persist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.util.function.Consumer;

/**
 * JSON form of {@link WorldState}, with step-by-step migrations. Pure Java + Gson so the round trip and the
 * migrations are unit tested (persist tests). The SavedData wrapper stores the string under one NBT key.
 */
public final class WorldStateJson
{
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    private WorldStateJson()
    {
    }

    public static String write(final WorldState state)
    {
        state.schema = WorldState.SCHEMA_VERSION;
        return GSON.toJson(state);
    }

    /**
     * Reads a saved state. A newer schema is read as far as understood (unknown fields are ignored) with a warning;
     * unreadable text gives an empty state and a warning, and never throws: a broken addon save must not stop the
     * world from loading.
     */
    public static WorldState read(final String json, final Consumer<String> warn)
    {
        if (json == null || json.isBlank())
        {
            return new WorldState();
        }
        try
        {
            final JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject())
            {
                warn.accept("save is not a JSON object; starting empty");
                return new WorldState();
            }
            final JsonObject migrated = migrate(root.getAsJsonObject(), warn);
            final WorldState state = GSON.fromJson(migrated, WorldState.class);
            return state == null ? new WorldState() : repair(state);
        }
        catch (final JsonSyntaxException | IllegalStateException e)
        {
            warn.accept("save could not be read (" + e.getMessage() + "); starting empty");
            return new WorldState();
        }
    }

    static JsonObject migrate(final JsonObject root, final Consumer<String> warn)
    {
        int version = root.has("schema") ? root.get("schema").getAsInt() : 1;
        if (version > WorldState.SCHEMA_VERSION)
        {
            warn.accept("save schema " + version + " is newer than this build (" + WorldState.SCHEMA_VERSION + "); loading what is understood");
        }
        // Future steps: if (version == 1) { migrate1to2(root); version = 2; }
        root.addProperty("schema", WorldState.SCHEMA_VERSION);
        return root;
    }

    /** Gson leaves missing collections null when a field is absent from older JSON; put empty ones back. */
    private static WorldState repair(final WorldState s)
    {
        final WorldState d = new WorldState();
        if (s.nations == null) s.nations = d.nations;
        if (s.settlements == null) s.settlements = d.settlements;
        if (s.relations == null) s.relations = d.relations;
        if (s.treaties == null) s.treaties = d.treaties;
        if (s.ledgers == null) s.ledgers = d.ledgers;
        if (s.reputations == null) s.reputations = d.reputations;
        if (s.envoys == null) s.envoys = d.envoys;
        if (s.caravans == null) s.caravans = d.caravans;
        if (s.contracts == null) s.contracts = d.contracts;
        s.caravans.removeIf(c -> c == null || c.id == null);
        s.caravans.forEach(c -> {
            if (c.cargo == null) c.cargo = new java.util.ArrayList<>();
        });
        s.contracts.removeIf(c -> c == null || c.id == null);
        if (s.projects == null) s.projects = d.projects;
        s.projects.removeIf(p -> p == null || p.id == null || p.type == null || p.a == null || p.b == null || p.stage == null);
        s.projects.forEach(p -> {
            if (p.paid == null) p.paid = new java.util.LinkedHashMap<>();
            if (p.delivered == null) p.delivered = new java.util.LinkedHashMap<>();
        });
        if (s.events == null) s.events = d.events;
        s.events.removeIf(e -> e == null || e.id == null || e.type == null || e.state == null);
        s.events.forEach(e -> {
            if (e.outcome == null) e.outcome = new java.util.ArrayList<>();
        });
        if (s.moods == null) s.moods = d.moods;
        s.moods.removeIf(m -> m == null || m.dimension == null);
        if (s.researchBank == null) s.researchBank = d.researchBank;
        s.relations.values().forEach(r -> {
            if (r.modifiers == null) r.modifiers = new java.util.ArrayList<>();
            if (r.proposals == null) r.proposals = new java.util.LinkedHashMap<>();
            if (r.events == null) r.events = new java.util.LinkedHashMap<>();
        });
        s.nations.values().forEach(n -> {
            if (n.knownBy == null) n.knownBy = new java.util.LinkedHashSet<>();
            if (n.insight == null) n.insight = new java.util.LinkedHashMap<>();
        });
        if (s.plannedRegions == null) s.plannedRegions = d.plannedRegions;
        if (s.rejectedRegions == null) s.rejectedRegions = d.rejectedRegions;
        s.settlements.values().forEach(st -> {
            if (st.buildings == null) st.buildings = new java.util.ArrayList<>();
            if (st.stock == null) st.stock = new java.util.LinkedHashMap<>();
            if (st.buildQueue == null) st.buildQueue = new java.util.ArrayList<>();
            if (st.lastNeed == null) st.lastNeed = new java.util.LinkedHashMap<>();
            if (st.lastSurplus == null) st.lastSurplus = new java.util.LinkedHashMap<>();
            if (st.bordersOpenTo == null) st.bordersOpenTo = new java.util.LinkedHashSet<>();
        });
        return s;
    }
}
