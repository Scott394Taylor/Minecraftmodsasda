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
        if (version == 1)
        {
            migrate1to2(root);
            version = 2;
        }
        // Future steps: if (version == 2) { migrate2to3(root); version = 3; }
        root.addProperty("schema", WorldState.SCHEMA_VERSION);
        return root;
    }

    /** The five Phase-1 governments and what they become in Government v2 (spec 01). */
    static final java.util.Map<String, String> LEGACY_GOVERNMENTS = java.util.Map.of(
        "council", "polis",
        "monarchy", "monarchy",
        "merchant_republic", "merchant_republic",
        "theocracy", "ecclesiastical_principality",
        "tribal_chiefdom", "clan_chiefdom");

    /**
     * Schema 1 -> 2 (Government v2): the five old government ids become their closest v2 type, and the fixed pairings
     * hold for old nations too: a nation named "Kingdom of ..." is a Monarchy and a "Jarldom of ..." is a Jarldom
     * (spec 01 section 1.2). Names are not changed. The government state (traits, stats, council) is created when the
     * world runs ({@code core/GovernmentService}), because it needs the datapack.
     */
    private static void migrate1to2(final JsonObject root)
    {
        if (!root.has("nations") || !root.get("nations").isJsonObject())
        {
            return;
        }
        for (final java.util.Map.Entry<String, JsonElement> e : root.getAsJsonObject("nations").entrySet())
        {
            if (!e.getValue().isJsonObject())
            {
                continue;
            }
            final JsonObject n = e.getValue().getAsJsonObject();
            final String old = n.has("government") && n.get("government").isJsonPrimitive() ? n.get("government").getAsString() : null;
            final String form = n.has("nameForm") && n.get("nameForm").isJsonPrimitive() ? n.get("nameForm").getAsString() : null;
            String now = old == null ? null : LEGACY_GOVERNMENTS.getOrDefault(old, old);
            if (com.aexm.colonynations.government.Governments.KINGDOM_FORM.equals(form))
            {
                now = com.aexm.colonynations.government.Governments.MONARCHY;
            }
            else if (com.aexm.colonynations.government.Governments.JARLDOM_FORM.equals(form))
            {
                now = com.aexm.colonynations.government.Governments.JARLDOM;
            }
            if (now != null)
            {
                n.addProperty("government", now);
            }
        }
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
        if (s.power == null) s.power = d.power;
        s.power.values().removeIf(java.util.Objects::isNull);
        s.power.values().forEach(com.aexm.colonynations.power.PowerRecord::repair);
        if (s.threats == null) s.threats = d.threats;
        s.threats.values().removeIf(r -> r == null || r.observer == null || r.source == null);
        s.threats.values().forEach(com.aexm.colonynations.power.threat.ThreatRecord::repair);
        if (s.strategies == null) s.strategies = d.strategies;
        s.strategies.values().removeIf(r -> r == null || r.observer == null || r.target == null
            || com.aexm.colonynations.power.strategy.Strategy.of(r.strategy) == null);
        s.strategies.values().forEach(com.aexm.colonynations.power.strategy.StrategyRecord::repair);
        if (s.coalitions == null) s.coalitions = d.coalitions;
        s.coalitions.removeIf(c -> c == null || c.id == null || c.target == null);
        s.coalitions.forEach(com.aexm.colonynations.power.strategy.Coalition::repair);
        s.relations.values().forEach(r -> {
            if (r.modifiers == null) r.modifiers = new java.util.ArrayList<>();
            if (r.proposals == null) r.proposals = new java.util.LinkedHashMap<>();
            if (r.events == null) r.events = new java.util.LinkedHashMap<>();
        });
        s.nations.values().forEach(n -> {
            if (n.knownBy == null) n.knownBy = new java.util.LinkedHashSet<>();
            if (n.insight == null) n.insight = new java.util.LinkedHashMap<>();
            if (n.gov != null) n.gov.repair();
            if (n.members == null) n.members = new java.util.LinkedHashMap<>();
            if (n.invites == null) n.invites = new java.util.LinkedHashMap<>();
            if (n.leaving == null) n.leaving = new java.util.LinkedHashMap<>();
            if (n.history == null) n.history = new java.util.ArrayList<>();
            if (n.roads == null) n.roads = new java.util.ArrayList<>();
            n.roads.removeIf(r -> r == null || r.a == null || r.b == null);
            if (n.network == null) n.network = new com.aexm.colonynations.faction.Network.Stats();
            if (n.goalScores == null) n.goalScores = new java.util.LinkedHashMap<>();
            n.members.values().removeIf(java.util.Objects::isNull);
        });
        if (s.factionPins == null) s.factionPins = d.factionPins;
        if (s.wars == null) s.wars = d.wars;
        s.wars.removeIf(w -> w == null || w.id == null || w.attacker == null || w.defender == null);
        s.wars.forEach(com.aexm.colonynations.war.War::repair);
        if (s.grievances == null) s.grievances = d.grievances;
        s.grievances.removeIf(g -> g == null || g.holder == null || g.target == null || g.casusBelli == null);
        if (s.demands == null) s.demands = d.demands;
        s.demands.removeIf(x -> x == null || x.id == null || x.from == null || x.to == null || x.goal == null);
        if (s.captives == null) s.captives = d.captives;
        s.captives.removeIf(g -> g == null || g.holder == null || g.home == null || g.count <= 0);
        if (s.captiveCitizens == null) s.captiveCitizens = d.captiveCitizens;
        s.captiveCitizens.removeIf(m -> m == null || m.settlement == null || m.uuid == null || m.holder == null || m.home == null);
        if (s.plannedRegions == null) s.plannedRegions = d.plannedRegions;
        if (s.rejectedRegions == null) s.rejectedRegions = d.rejectedRegions;
        s.settlements.values().forEach(st -> {
            if (st.buildings == null) st.buildings = new java.util.ArrayList<>();
            if (st.stock == null) st.stock = new java.util.LinkedHashMap<>();
            if (st.buildQueue == null) st.buildQueue = new java.util.ArrayList<>();
            if (st.lastNeed == null) st.lastNeed = new java.util.LinkedHashMap<>();
            if (st.lastSurplus == null) st.lastSurplus = new java.util.LinkedHashMap<>();
            if (st.lastOutput == null) st.lastOutput = new java.util.LinkedHashMap<>();
            if (st.priceFactor == null) st.priceFactor = new java.util.LinkedHashMap<>();
            if (st.bordersOpenTo == null) st.bordersOpenTo = new java.util.LinkedHashSet<>();
            if (st.hostileTo == null) st.hostileTo = new java.util.LinkedHashSet<>();
            if (st.grantedRanks == null) st.grantedRanks = new java.util.LinkedHashMap<>();
            if (st.visitedBy == null) st.visitedBy = new java.util.LinkedHashSet<>();
        });
        if (s.outposts == null) s.outposts = d.outposts;
        s.outposts.values().removeIf(java.util.Objects::isNull);
        s.outposts.values().forEach(com.aexm.colonynations.outpost.OutpostRecord::repair);
        if (s.economy == null) s.economy = d.economy;
        s.economy.repair();
        // Outposts design 2.3 "Downgrade": a settlement with role outpost and no record (saved by an older build) gets one.
        com.aexm.colonynations.outpost.Outposts.refresh(s);
        if (s.religion == null) s.religion = d.religion;
        s.religion.repair();
        if (s.capitals == null) s.capitals = d.capitals;
        s.capitals.values().removeIf(java.util.Objects::isNull);
        s.capitals.values().forEach(com.aexm.colonynations.capital.CapitalRecord::repair);
        if (s.overhaul == null) s.overhaul = d.overhaul;
        s.overhaul.repair();
        if (s.pending == null) s.pending = d.pending;
        s.pending.normalize();
        return s;
    }
}
