package com.aexm.colonynations.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * All datapack content, immutable once built. Pure Java + Gson (Minecraft ships Gson), so the parsing and the
 * cross-reference checks are unit tested; {@code NationsDataLoader} feeds it from the resource manager on /reload.
 * <p>
 * Folders under {@code data/<namespace>/colonynations/}: cultures, governments, personalities, treaties, events,
 * projects, trade_goods, name_lists, building_profiles, settlement_templates, encounters. Ids are the file names; a later
 * datapack with the same id replaces the earlier one (vanilla datapack order).
 */
public final class Content
{
    public static final List<String> FOLDERS = List.of("cultures", "governments", "personalities", "treaties", "events",
        "projects", "trade_goods", "name_lists", "building_profiles", "settlement_templates", "encounters");

    private static final Gson GSON = new GsonBuilder().create();

    public final Map<String, CultureDef> cultures;
    public final Map<String, GovernmentDef> governments;
    public final Map<String, PersonalityDef> personalities;
    public final Map<String, TreatyDef> treaties;
    public final Map<String, EventDef> events;
    public final Map<String, ProjectDef> projects;
    public final Map<String, TradeGoodDef> tradeGoods;
    public final Map<String, NameList> nameLists;
    public final Map<String, BuildingProfile> buildings;
    public final Map<String, SettlementTemplate> templates;
    public final Map<String, EncounterDef> encounters;
    public final List<String> problems;

    private Content(final Builder b)
    {
        cultures = Collections.unmodifiableMap(b.cultures);
        governments = Collections.unmodifiableMap(b.governments);
        personalities = Collections.unmodifiableMap(b.personalities);
        treaties = Collections.unmodifiableMap(b.treaties);
        events = Collections.unmodifiableMap(b.events);
        projects = Collections.unmodifiableMap(b.projects);
        tradeGoods = Collections.unmodifiableMap(b.tradeGoods);
        nameLists = Collections.unmodifiableMap(b.nameLists);
        buildings = Collections.unmodifiableMap(b.buildings);
        templates = Collections.unmodifiableMap(b.templates);
        encounters = Collections.unmodifiableMap(b.encounters);
        problems = List.copyOf(b.problems);
    }

    public static Content empty()
    {
        return new Builder().build();
    }

    public static final class Builder
    {
        final Map<String, CultureDef> cultures = new LinkedHashMap<>();
        final Map<String, GovernmentDef> governments = new LinkedHashMap<>();
        final Map<String, PersonalityDef> personalities = new LinkedHashMap<>();
        final Map<String, TreatyDef> treaties = new LinkedHashMap<>();
        final Map<String, EventDef> events = new LinkedHashMap<>();
        final Map<String, ProjectDef> projects = new LinkedHashMap<>();
        final Map<String, TradeGoodDef> tradeGoods = new LinkedHashMap<>();
        final Map<String, NameList> nameLists = new LinkedHashMap<>();
        final Map<String, BuildingProfile> buildings = new LinkedHashMap<>();
        final Map<String, SettlementTemplate> templates = new LinkedHashMap<>();
        final Map<String, EncounterDef> encounters = new LinkedHashMap<>();
        final List<String> problems = new ArrayList<>();

        /**
         * Adds one file. {@code folder} is one of {@link #FOLDERS}; {@code id} the file name without extension.
         * A file that does not parse is recorded in {@link #problems} and skipped, never fatal.
         */
        public Builder add(final String folder, final String id, final JsonElement json)
        {
            try
            {
                switch (folder)
                {
                    case "cultures" -> put(cultures, id, GSON.fromJson(json, CultureDef.class), d -> d.id = id);
                    case "governments" -> put(governments, id, GSON.fromJson(json, GovernmentDef.class), d -> d.id = id);
                    case "personalities" -> put(personalities, id, GSON.fromJson(json, PersonalityDef.class), d -> d.id = id);
                    case "treaties" -> put(treaties, id, GSON.fromJson(json, TreatyDef.class), d -> d.id = id);
                    case "events" -> put(events, id, GSON.fromJson(json, EventDef.class), d -> d.id = id);
                    case "projects" -> put(projects, id, GSON.fromJson(json, ProjectDef.class), d -> d.id = id);
                    case "trade_goods" -> put(tradeGoods, id, GSON.fromJson(json, TradeGoodDef.class), d -> { });
                    case "name_lists" -> put(nameLists, id, GSON.fromJson(json, NameList.class), d -> d.id = id);
                    case "building_profiles" -> put(buildings, id, GSON.fromJson(json, BuildingProfile.class), d -> {
                        if (d.type == null)
                        {
                            d.type = id;
                        }
                        if (d.blueprint == null)
                        {
                            d.blueprint = d.type;
                        }
                    });
                    case "settlement_templates" -> put(templates, id, GSON.fromJson(json, SettlementTemplate.class), d -> {
                        if (d.tier == null)
                        {
                            d.tier = id;
                        }
                    });
                    case "encounters" -> put(encounters, id, GSON.fromJson(json, EncounterDef.class), d -> d.id = id);
                    default -> problems.add("unknown folder " + folder + " for " + id);
                }
            }
            catch (final JsonParseException | IllegalStateException | ClassCastException e)
            {
                problems.add(folder + "/" + id + ": " + e.getMessage());
            }
            return this;
        }

        private <T> void put(final Map<String, T> map, final String id, final T value, final Consumer<T> fix)
        {
            if (value == null)
            {
                problems.add("empty file " + id);
                return;
            }
            fix.accept(value);
            map.put(id, value);
        }

        public Content build()
        {
            crossCheck();
            return new Content(this);
        }

        /** Drops definitions that point at things that do not exist, so the simulation never meets a dangling id. */
        private void crossCheck()
        {
            cultures.values().removeIf(c -> {
                final boolean bad = c.names == null || !nameLists.containsKey(c.names);
                if (bad)
                {
                    problems.add("culture " + c.id + ": unknown name list " + c.names);
                }
                return bad;
            });
            for (final CultureDef c : cultures.values())
            {
                c.governments.keySet().removeIf(g -> {
                    final boolean bad = !governments.containsKey(g);
                    if (bad)
                    {
                        problems.add("culture " + c.id + ": unknown government " + g);
                    }
                    return bad;
                });
                c.personalities.keySet().removeIf(p -> {
                    final boolean bad = !personalities.containsKey(p);
                    if (bad)
                    {
                        problems.add("culture " + c.id + ": unknown personality " + p);
                    }
                    return bad;
                });
            }
            for (final TreatyDef t : treaties.values())
            {
                for (final String req : t.requiresTreaties)
                {
                    if (!treaties.containsKey(req))
                    {
                        problems.add("treaty " + t.id + ": unknown required treaty " + req);
                    }
                }
            }
            for (final SettlementTemplate tpl : templates.values())
            {
                tpl.buildings.removeIf(e -> {
                    final boolean bad = !buildings.containsKey(e.type);
                    if (bad)
                    {
                        problems.add("template " + tpl.tier + ": unknown building " + e.type);
                    }
                    return bad;
                });
            }
            for (final EventDef e : events.values())
            {
                if (e.choices.isEmpty() || e.choices.stream().noneMatch(c -> c.id.equals(e.defaultChoice)))
                {
                    problems.add("event " + e.id + ": default choice " + e.defaultChoice + " is not one of its choices");
                }
            }
        }
    }
}
