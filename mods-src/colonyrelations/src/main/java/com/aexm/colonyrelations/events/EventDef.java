package com.aexm.colonyrelations.events;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One player-resolved event from {@code data/<namespace>/relationship_events/<name>.json} (spec section 7): a title,
 * a text, a response window and 2-4 choices, each with requirements and effects. Effects stay as JSON objects and are
 * interpreted by {@code Effects}; this class only reads the structure and checks it, so it has no Minecraft types
 * and is unit-tested against the shipped files.
 *
 * <pre>
 * { "window_days": 2, "title": "...", "text": "...",
 *   "choices": [ { "id": "mediate", "label": "...", "hint": "...", "default": false,
 *                  "requires": [ { "type": "stat", "stat": "trust", "from": ["a","b"], "to": "leader", "min": 40 } ],
 *                  "effects":  [ { "type": "stat", "stat": "tension", "between": ["a","b"], "set": 20 } ] } ] }
 * </pre>
 * A {@code "personal": true} event (Phase 3: Neglect, Jealousy) is about one player's own relationship: only the
 * player in its "player" role sees it and answers it, and "leader" in its effects means that player.
 * <p>
 * Phase 4: {@code "third_role"} names the role a third citizen plays ("target", "child", "confidant", "heir0"), so
 * {@code /colonyrelations debug fire <event> <a> [b] [c]} knows where to put c; {@code "needs"} lists the roles an
 * event cannot do without (checked when it is fired by hand).
 */
public record EventDef(String id, int windowDays, String title, String text, List<Choice> choices, boolean personal, String thirdRole,
                       List<String> needs)
{
    /** Spec 7 asks for 2-4 choices; Love Triangle has 5, because "back one suitor" has to name which one (phase-4 report, D40). */
    public static final int MAX_CHOICES = 5;

    /** Effect types this build understands; others are reported when the datapack loads. */
    public static final List<String> EFFECT_TYPES = List.of("stat", "happiness", "work_speed", "leave_day", "consume", "state", "wedding",
        "elope", "chance", "schedule", "scale_mood", "reputation", "depart", "rehouse", "name_child", "consume_social_actions",
        "promise", "pause", "consume_held", "use_action", "memory",
        "pick", "reassign", "adopt", "court", "grant", "player_state", "fight", "rite");
    public static final List<String> REQUIREMENT_TYPES = List.of("stat", "items", "role", "holding", "free_bed", "owner");

    public record Choice(String id, String label, String hint, boolean isDefault, List<JsonObject> requires, List<JsonObject> effects,
                         boolean implicitUpside, boolean implicitDownside)
    {
    }

    /** @throws IllegalArgumentException with a readable reason when the file cannot be used at all. */
    public static EventDef parse(final String id, final JsonObject json)
    {
        final int window = json.has("window_days") ? json.get("window_days").getAsInt() : 2;
        final String title = string(json, "title", "event." + id.replace(':', '.') + ".title");
        final String text = string(json, "text", "event." + id.replace(':', '.') + ".text");
        final List<Choice> choices = new ArrayList<>();
        if (!json.has("choices") || !json.get("choices").isJsonArray())
        {
            throw new IllegalArgumentException("no choices");
        }
        for (final JsonElement e : json.getAsJsonArray("choices"))
        {
            final JsonObject c = e.getAsJsonObject();
            final String cid = string(c, "id", null);
            if (cid == null)
            {
                throw new IllegalArgumentException("a choice has no id");
            }
            final String base = "event." + id.replace(':', '.') + "." + cid;
            choices.add(new Choice(cid, string(c, "label", base), string(c, "hint", base + ".hint"),
                c.has("default") && c.get("default").getAsBoolean(), objects(c, "requires"), objects(c, "effects"),
                c.has("implicit_upside") && c.get("implicit_upside").getAsBoolean(),
                c.has("implicit_downside") && c.get("implicit_downside").getAsBoolean()));
        }
        if (choices.size() < 2 || choices.size() > MAX_CHOICES)
        {
            throw new IllegalArgumentException("needs 2-" + MAX_CHOICES + " choices, has " + choices.size());
        }
        if (choices.stream().filter(Choice::isDefault).count() != 1)
        {
            throw new IllegalArgumentException("exactly one choice must be the default (the outcome when nobody answers)");
        }
        if (window < 1 || window > 30)
        {
            throw new IllegalArgumentException("window_days must be 1-30");
        }
        return new EventDef(id, window, title, text, List.copyOf(choices), json.has("personal") && json.get("personal").getAsBoolean(),
            string(json, "third_role", "c"), List.copyOf(strings(json, "needs")));
    }

    public Choice choice(final String choiceId)
    {
        for (final Choice c : choices)
        {
            if (c.id().equals(choiceId))
            {
                return c;
            }
        }
        return null;
    }

    public Choice defaultChoice()
    {
        for (final Choice c : choices)
        {
            if (c.isDefault())
            {
                return c;
            }
        }
        return choices.get(choices.size() - 1);
    }

    // ---- checks ------------------------------------------------------------------------------------------------------

    /**
     * Problems worth a log line: unknown effect/requirement types, a default choice that has requirements (it must
     * always be possible), and the spec's balance rule: every choice needs at least one upside and one downside.
     */
    public List<String> problems()
    {
        final List<String> out = new ArrayList<>();
        for (final Choice c : choices)
        {
            final int[] signs = new int[2];
            for (final JsonObject effect : c.effects())
            {
                scan(effect, signs, out, c.id());
            }
            for (final JsonObject req : c.requires())
            {
                if (!REQUIREMENT_TYPES.contains(string(req, "type", "")))
                {
                    out.add("choice '" + c.id() + "': unknown requirement type '" + string(req, "type", "") + "'");
                }
            }
            if (c.isDefault() && !c.requires().isEmpty())
            {
                out.add("choice '" + c.id() + "': the default choice must not have requirements");
            }
            if (signs[0] == 0 && !c.implicitUpside())
            {
                out.add("balance: choice '" + c.id() + "' has no upside");
            }
            if (signs[1] == 0 && !c.implicitDownside())
            {
                out.add("balance: choice '" + c.id() + "' has no downside");
            }
        }
        return out;
    }

    /** Counts upsides in signs[0] and downsides in signs[1], looking inside chance and schedule effects. */
    private static void scan(final JsonObject effect, final int[] signs, final List<String> out, final String choiceId)
    {
        final String type = string(effect, "type", "");
        if (!EFFECT_TYPES.contains(type))
        {
            out.add("choice '" + choiceId + "': unknown effect type '" + type + "'");
            return;
        }
        switch (type)
        {
            case "stat" ->
            {
                final boolean tension = "tension".equals(string(effect, "stat", ""));
                final double v = effect.has("add") ? number(effect, "add", 0)
                    : effect.has("raise_to") ? 1 : effect.has("lower_to") ? -1
                    : number(effect, "set", 0) - (tension ? 50 : 0);
                if (v != 0)
                {
                    signs[(v > 0) != tension ? 0 : 1]++;
                }
            }
            case "happiness" -> signs[number(effect, "points", 0) >= 0 ? 0 : 1]++;
            case "work_speed" -> signs[number(effect, "percent", 0) >= 0 ? 0 : 1]++;
            case "scale_mood" -> signs[number(effect, "scale", 1) <= 1 ? 0 : 1]++;
            case "name_child" -> signs[0]++;
            case "wedding" ->
            {
                signs[0]++;
                for (final JsonObject nested : objects(effect, "effects"))
                {
                    scan(nested, signs, out, choiceId);
                }
            }
            case "leave_day", "consume", "depart", "elope", "consume_social_actions", "consume_held", "use_action", "fight", "reassign" -> signs[1]++;
            case "adopt", "grant", "court" -> signs[0]++;
            case "player_state" -> signs["none".equals(string(effect, "set", "none")) ? 1 : 0]++;
            case "pick" ->
            {
                // A contest: what the winner and the loser get is inside, and so is anything per winner ("if").
                for (final JsonObject nested : objects(effect, "effects"))
                {
                    scan(nested, signs, out, choiceId);
                }
                if (effect.has("if") && effect.get("if").isJsonObject())
                {
                    for (final String key : effect.getAsJsonObject("if").keySet())
                    {
                        for (final JsonObject nested : objects(effect.getAsJsonObject("if"), key))
                        {
                            scan(nested, signs, out, choiceId);
                        }
                    }
                }
            }
            case "pause" -> signs[0]++;
            case "memory" -> signs[number(effect, "valence", 0) >= 0 ? 0 : 1]++;
            case "promise" ->
            {
                // Keeping it is the point; breaking it costs (its "broken" effects).
                for (final JsonObject nested : objects(effect, "broken"))
                {
                    scan(nested, signs, out, choiceId);
                }
            }
            case "state" ->
            {
                final String set = string(effect, "set", "");
                signs[set.equals("separated") || set.equals("divorced") ? 1 : 0]++;
            }
            case "chance", "schedule" ->
            {
                for (final String key : new String[] {"effects", "else"})
                {
                    for (final JsonObject nested : objects(effect, key))
                    {
                        scan(nested, signs, out, choiceId);
                    }
                }
            }
            default ->
            {
                // reputation and rehouse are neither clearly good nor bad for the validator.
            }
        }
    }

    // ---- JSON helpers --------------------------------------------------------------------------------------------------

    public static String string(final JsonObject o, final String key, final String fallback)
    {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : fallback;
    }

    public static double number(final JsonObject o, final String key, final double fallback)
    {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsDouble() : fallback;
    }

    /** A string or a list of strings under {@code key}, as a list. */
    public static List<String> strings(final JsonObject o, final String key)
    {
        final List<String> out = new ArrayList<>();
        if (!o.has(key))
        {
            return out;
        }
        if (o.get(key).isJsonArray())
        {
            for (final JsonElement e : o.getAsJsonArray(key))
            {
                out.add(e.getAsString());
            }
        }
        else if (o.get(key).isJsonPrimitive())
        {
            out.add(o.get(key).getAsString());
        }
        return out;
    }

    public static List<JsonObject> objects(final JsonObject o, final String key)
    {
        final List<JsonObject> out = new ArrayList<>();
        if (o.has(key) && o.get(key).isJsonArray())
        {
            final JsonArray array = o.getAsJsonArray(key);
            for (final JsonElement e : array)
            {
                if (e.isJsonObject())
                {
                    out.add(e.getAsJsonObject());
                }
            }
        }
        return out;
    }
}
