package com.aexm.colonyrelations.events;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.content.GiftTaste;
import com.aexm.colonyrelations.core.romance.Dates;
import com.aexm.colonyrelations.core.romance.PlayerMarriage;
import com.aexm.colonyrelations.core.life.ColonyStorage;
import com.aexm.colonyrelations.core.life.Housing;
import com.aexm.colonyrelations.core.life.LifeEngine;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.life.Moods;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Interprets the effect and requirement objects of relationship events (spec section 8).
 * <p>
 * Who an effect touches is named by role ("a", "b", "child", "confidant", "moved", "leader") or by group:
 * "guests" (friends and family of a or b), "kin" (a's children and close friends), "romantics" (citizens with the
 * Romantic trait) and "colony" (everyone). Stat changes go through RelationsService, so trait multipliers,
 * diminishing returns and RomanceGate apply to events exactly as to everything else.
 */
public final class Effects
{
    private static final Random RANDOM = new Random();

    /** Everything an effect needs to know about the event it belongs to. Roles can grow while effects run ("moved"). */
    public record Context(RelationsService svc, String eventId, Map<String, PartyRef> roles, @Nullable UUID leader, long day)
    {
        public Reason reason()
        {
            final int colon = eventId.indexOf(':');
            return Reason.of(ColonyRelations.MOD_ID + ":event_" + (colon < 0 ? eventId : eventId.substring(colon + 1)));
        }

        public Map<String, String> roleKeys()
        {
            final Map<String, String> out = new HashMap<>();
            roles.forEach((role, party) -> out.put(role, party.key()));
            return out;
        }
    }

    private Effects()
    {
    }

    public static Map<String, PartyRef> roles(final int colonyId, final Map<String, String> keys)
    {
        final Map<String, PartyRef> out = new HashMap<>();
        keys.forEach((role, key) -> {
            try
            {
                out.put(role, PartyRef.fromKey(colonyId, key));
            }
            catch (final IllegalArgumentException e)
            {
                ColonyRelations.LOGGER.warn("[colonyrelations] ignoring role {} with a bad key {}", role, key);
            }
        });
        return out;
    }

    public static List<JsonObject> parseList(final String json)
    {
        final List<JsonObject> out = new ArrayList<>();
        try
        {
            final JsonArray array = JsonParser.parseString(json).getAsJsonArray();
            array.forEach(e -> out.add(e.getAsJsonObject()));
        }
        catch (final RuntimeException e)
        {
            ColonyRelations.LOGGER.warn("[colonyrelations] could not read saved effects: {}", e.getMessage());
        }
        return out;
    }

    // ---- who ---------------------------------------------------------------------------------------------------------

    /** Citizen ids for a list of role and group names; unknown roles and gone citizens are skipped. */
    public static List<Integer> citizens(final Context ctx, final List<String> names)
    {
        final Set<Integer> out = new LinkedHashSet<>();
        final RelationsService svc = ctx.svc();
        final int colonyId = svc.colony().getID();
        final PartyRef a = ctx.roles().get("a");
        final PartyRef b = ctx.roles().get("b");
        for (final String name : names)
        {
            switch (name)
            {
                case "colony" -> svc.colony().getCitizenManager().getCitizens().forEach(c -> out.add(c.getId()));
                case "romantics" ->
                {
                    for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
                    {
                        if (svc.traits(c.getId()).contains(Trait.ROMANTIC))
                        {
                            out.add(c.getId());
                        }
                    }
                }
                case "guests", "kin" ->
                {
                    final Tier needed = name.equals("guests") ? Tier.FRIEND : Tier.CLOSE_FRIEND;
                    for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
                    {
                        final PartyRef me = PartyRef.citizen(colonyId, c.getId());
                        if (me.equals(a) || me.equals(b))
                        {
                            continue;
                        }
                        for (final PartyRef host : name.equals("guests") ? new PartyRef[] {a, b} : new PartyRef[] {a})
                        {
                            if (host == null || !host.isCitizen())
                            {
                                continue;
                            }
                            final ICitizenData hostData = svc.citizen(host.citizenId());
                            final boolean family = hostData != null && (hostData.isRelatedTo(c) || c.isRelatedTo(hostData));
                            final Tier tier = svc.tier(me, host);
                            if (family || (!tier.negative() && tier.atLeast(needed)))
                            {
                                out.add(c.getId());
                                break;
                            }
                        }
                    }
                }
                default ->
                {
                    final PartyRef party = ctx.roles().get(name);
                    if (party != null && party.isCitizen() && svc.citizen(party.citizenId()) != null)
                    {
                        out.add(party.citizenId());
                    }
                }
            }
        }
        return new ArrayList<>(out);
    }

    private static List<PartyRef> parties(final Context ctx, final List<String> names)
    {
        final List<PartyRef> out = new ArrayList<>();
        final List<String> rest = new ArrayList<>();
        for (final String name : names)
        {
            if (name.equals("leader"))
            {
                if (ctx.leader() != null)
                {
                    out.add(PartyRef.player(ctx.leader()));
                }
            }
            else
            {
                rest.add(name);
            }
        }
        final int colonyId = ctx.svc().colony().getID();
        for (final int id : citizens(ctx, rest))
        {
            out.add(PartyRef.citizen(colonyId, id));
        }
        return out;
    }

    public static Predicate<ItemStack> items(final JsonObject json)
    {
        if (json.has("tag"))
        {
            final TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(EventDef.string(json, "tag", "")));
            return stack -> stack.is(tag);
        }
        final Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(EventDef.string(json, "item", "minecraft:air")));
        return stack -> stack.is(item);
    }

    private static Component itemName(final JsonObject json)
    {
        if (json.has("tag"))
        {
            return Component.literal("#" + EventDef.string(json, "tag", ""));
        }
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(EventDef.string(json, "item", "minecraft:air"))).getDescription();
    }

    // ---- requirements ------------------------------------------------------------------------------------------------

    /** @return null when every requirement is met, otherwise what is missing. */
    @Nullable
    public static Component unmet(final Context ctx, final List<JsonObject> requirements)
    {
        for (final JsonObject req : requirements)
        {
            switch (EventDef.string(req, "type", ""))
            {
                case "items" ->
                {
                    final int count = (int) EventDef.number(req, "count", 1);
                    if (ColonyStorage.count(ctx.svc().colony(), items(req)) < count)
                    {
                        return Component.translatable("colonyrelations.event.need_items", count, itemName(req));
                    }
                }
                case "stat" ->
                {
                    final Stat stat = Stat.byId(EventDef.string(req, "stat", ""));
                    final float min = (float) EventDef.number(req, "min", 0);
                    if (stat == null)
                    {
                        continue;
                    }
                    for (final PartyRef from : parties(ctx, EventDef.strings(req, "from")))
                    {
                        for (final PartyRef to : parties(ctx, EventDef.strings(req, "to")))
                        {
                            if (ctx.svc().get(from, to).get(stat) < min)
                            {
                                return Component.translatable("colonyrelations.event.need_stat", Math.round(min),
                                    Component.translatable(stat.translationKey()), LifePaths.name(ctx.svc(), from));
                            }
                        }
                    }
                }
                case "role" ->
                {
                    if (!ctx.roles().containsKey(EventDef.string(req, "role", "")))
                    {
                        return Component.translatable("colonyrelations.event.need_role");
                    }
                }
                case "holding" ->
                {
                    // Phase 3: the deciding player holds a gift in their main hand ("taste": "loved" = one "of" loves).
                    final ServerPlayer player = leaderOnline(ctx);
                    final ItemStack held = player == null ? ItemStack.EMPTY : player.getMainHandItem();
                    if (held.isEmpty())
                    {
                        return Component.translatable("colonyrelations.lock.hold_gift");
                    }
                    final PartyRef of = ctx.roles().get(EventDef.string(req, "of", "a"));
                    if ("loved".equals(EventDef.string(req, "taste", "any")) && (of == null || !of.isCitizen()
                        || GiftTaste.tasteOf(ctx.svc().traits(of.citizenId()), held.copyWithCount(1)) != GiftTaste.Taste.LOVED))
                    {
                        return Component.translatable("colonyrelations.event.need_loved_gift", of == null ? "?" : LifePaths.name(ctx.svc(), of));
                    }
                }
                default ->
                {
                    // Unknown requirement types were reported when the datapack loaded; they do not block a choice.
                }
            }
        }
        return null;
    }

    // ---- effects -----------------------------------------------------------------------------------------------------

    public static void apply(final Context ctx, final List<JsonObject> effects)
    {
        for (final JsonObject effect : effects)
        {
            try
            {
                applyOne(ctx, effect);
            }
            catch (final RuntimeException e)
            {
                // One broken effect (a datapack typo, a citizen who just left) must not lose the rest of the choice.
                ColonyRelations.LOGGER.error("[colonyrelations] effect {} of event {} failed", effect, ctx.eventId(), e);
            }
        }
    }

    private static void applyOne(final Context ctx, final JsonObject effect)
    {
        final RelationsService svc = ctx.svc();
        if (effect.has("if_trait") && effect.get("if_trait").isJsonObject())
        {
            final JsonObject cond = effect.getAsJsonObject("if_trait");
            final PartyRef who = ctx.roles().get(EventDef.string(cond, "role", ""));
            final Trait trait = Trait.byId(EventDef.string(cond, "trait", ""));
            if (who == null || !who.isCitizen() || trait == null || !svc.traits(who.citizenId()).contains(trait))
            {
                return;
            }
        }
        final List<Integer> targets = citizens(ctx, EventDef.strings(effect, "targets"));
        final int days = (int) EventDef.number(effect, "days", 1);
        switch (EventDef.string(effect, "type", ""))
        {
            case "stat" -> stat(ctx, effect);
            case "happiness" ->
            {
                for (final int id : targets)
                {
                    Moods.happy(svc, id, EventDef.string(effect, "id", "event"), (float) EventDef.number(effect, "points", 0), days, false, ctx.day());
                }
            }
            case "work_speed" ->
            {
                for (final int id : targets)
                {
                    Moods.speed(svc, id, EventDef.string(effect, "id", "event"), (float) EventDef.number(effect, "percent", 0), days, ctx.day());
                }
            }
            case "leave_day" -> targets.forEach(id -> Moods.leave(svc, id, days, ctx.day()));
            case "scale_mood" ->
                targets.forEach(id -> Moods.scale(svc, id, EventDef.string(effect, "id", "grief"), (float) EventDef.number(effect, "scale", 1), ctx.day()));
            case "consume" -> ColonyStorage.take(svc.colony(), items(effect), (int) EventDef.number(effect, "count", 1));
            case "consume_social_actions" ->
            {
                if (ctx.leader() != null)
                {
                    final String player = PartyRef.player(ctx.leader()).key();
                    for (final int id : targets)
                    {
                        for (int i = svc.book().actionsUsed(player, id, svc.today()); i < RelationsConfig.DAILY_SOCIAL_ACTIONS.get(); i++)
                        {
                            svc.book().useAction(player, id, svc.today());
                        }
                    }
                    svc.markDirty();
                }
            }
            case "state" ->
            {
                final List<Integer> pair = citizens(ctx, EventDef.strings(effect, "pair"));
                if (pair.size() == 2)
                {
                    LifePaths.setState(svc, pair.get(0), pair.get(1), RomanticState.byId(EventDef.string(effect, "set", "none")), ctx.day());
                }
            }
            case "wedding" ->
            {
                final Map<String, String> data = new HashMap<>();
                data.put("event", ctx.eventId());
                data.put("effects", effect.has("effects") ? effect.get("effects").toString() : "[]");
                svc.book().scheduled().add(new ColonyBook.Scheduled(ctx.day() + Math.max(1, days), "wedding", ctx.roleKeys(), data));
                svc.markDirty();
            }
            case "elope" ->
            {
                final List<Integer> pair = citizens(ctx, EventDef.strings(effect, "pair"));
                if (pair.size() == 2)
                {
                    LifePaths.elope(svc, pair.get(0), pair.get(1), ctx.leader(), ctx.day());
                }
            }
            case "chance" ->
                apply(ctx, EventDef.objects(effect, RANDOM.nextDouble() < EventDef.number(effect, "p", 0.5) ? "effects" : "else"));
            case "schedule" ->
            {
                final Map<String, String> data = new HashMap<>();
                data.put("event", effect.has("event") ? EventDef.string(effect, "event", "") : ctx.eventId());
                if (ctx.leader() != null)
                {
                    data.put("leader", ctx.leader().toString());
                }
                if (!effect.has("event"))
                {
                    data.put("effects", effect.has("effects") ? effect.get("effects").toString() : "[]");
                }
                svc.book().scheduled().add(new ColonyBook.Scheduled(ctx.day() + Math.max(1, days), effect.has("event") ? "event" : "effects", ctx.roleKeys(), data));
                svc.markDirty();
            }
            case "reputation" ->
            {
                if (ctx.leader() != null)
                {
                    final String key = "rep|" + ctx.leader() + "|" + EventDef.string(effect, "profile", "just");
                    svc.book().setMark(key, svc.book().mark(key, 0) + (long) EventDef.number(effect, "add", 1));
                    svc.markDirty();
                }
            }
            case "depart" -> targets.forEach(id -> LifePaths.depart(svc, id));
            case "promise" -> promise(ctx, effect, days);
            case "pause" ->
            {
                final PartyRef with = ctx.roles().get(EventDef.string(effect, "with", "a"));
                if (ctx.leader() != null && with != null && with.isCitizen())
                {
                    svc.book().setMark(PlayerMarriage.pauseKey(ctx.leader(), with.citizenId()), ctx.day() + days);
                    svc.markDirty();
                }
            }
            case "consume_held" ->
            {
                final ServerPlayer player = leaderOnline(ctx);
                if (player != null && !player.getAbilities().instabuild)
                {
                    player.getMainHandItem().shrink(1);
                }
            }
            case "use_action" ->
            {
                if (ctx.leader() != null)
                {
                    targets.forEach(id -> svc.book().useAction(PartyRef.player(ctx.leader()).key(), id, svc.today()));
                    svc.markDirty();
                }
            }
            case "memory" ->
            {
                for (final PartyRef from : parties(ctx, EventDef.strings(effect, "from")))
                {
                    for (final PartyRef to : parties(ctx, EventDef.strings(effect, "to")))
                    {
                        if (!from.equals(to))
                        {
                            svc.remember(from, to, ColonyRelations.MOD_ID + ":" + EventDef.string(effect, "id", "event"),
                                (int) EventDef.number(effect, "valence", 0), false);
                        }
                    }
                }
            }
            case "rehouse" -> rehouse(ctx, effect, days);
            case "name_child" -> nameChild(ctx, effect);
            default -> ColonyRelations.LOGGER.warn("[colonyrelations] unknown effect type in {}: {}", ctx.eventId(), effect);
        }
    }

    private static void stat(final Context ctx, final JsonObject effect)
    {
        final Stat stat = Stat.byId(EventDef.string(effect, "stat", ""));
        if (stat == null)
        {
            return;
        }
        final List<PartyRef[]> pairs = new ArrayList<>();
        if (effect.has("between"))
        {
            final List<PartyRef> both = parties(ctx, EventDef.strings(effect, "between"));
            if (both.size() == 2)
            {
                pairs.add(new PartyRef[] {both.get(0), both.get(1)});
                pairs.add(new PartyRef[] {both.get(1), both.get(0)});
            }
        }
        else
        {
            final boolean mutual = effect.has("mutual") && effect.get("mutual").getAsBoolean();
            for (final PartyRef from : parties(ctx, EventDef.strings(effect, "from")))
            {
                for (final PartyRef to : parties(ctx, EventDef.strings(effect, "to")))
                {
                    if (!from.equals(to))
                    {
                        pairs.add(new PartyRef[] {from, to});
                        if (mutual)
                        {
                            pairs.add(new PartyRef[] {to, from});
                        }
                    }
                }
            }
        }
        float scale = 1f;
        if (effect.has("halve_within_days") && ctx.leader() != null)
        {
            // Phase 3 (Neglect, loved gift): the same answer again within N days counts half.
            final String memo = "memo|" + EventDef.string(effect, "memo", ctx.eventId()) + "|" + ctx.leader();
            final long last = ctx.svc().book().mark(memo, Long.MIN_VALUE);
            if (last != Long.MIN_VALUE && ctx.day() - last < EventDef.number(effect, "halve_within_days", 0))
            {
                scale = 0.5f;
            }
            ctx.svc().book().setMark(memo, ctx.day());
            ctx.svc().markDirty();
        }
        for (final PartyRef[] pair : pairs)
        {
            if (effect.has("set"))
            {
                ctx.svc().setStat(pair[0], pair[1], stat, (float) EventDef.number(effect, "set", 0), ctx.reason());
            }
            else
            {
                ctx.svc().modify(pair[0], pair[1], stat, scale * (float) EventDef.number(effect, "add", 0), ctx.reason());
            }
        }
    }

    @Nullable
    private static ServerPlayer leaderOnline(final Context ctx)
    {
        if (ctx.leader() == null || ctx.svc().colony().getWorld().getServer() == null)
        {
            return null;
        }
        return ctx.svc().colony().getWorld().getServer().getPlayerList().getPlayer(ctx.leader());
    }

    /**
     * Phase 3 promises. "date": see a date through with "with" by the end of the next {@code days} days, or the
     * "broken" effects run (checked by {@link #checkPromise}). "distance": for {@code days} days, flirting near the
     * spouse breaks the promise each time (PlayerMarriage#flirted).
     */
    private static void promise(final Context ctx, final JsonObject effect, final int days)
    {
        if (ctx.leader() == null)
        {
            return;
        }
        final RelationsService svc = ctx.svc();
        if ("distance".equals(EventDef.string(effect, "kind", "date")))
        {
            svc.book().setMark(PlayerMarriage.promiseKey(ctx.leader()), ctx.day() + days);
            svc.markDirty();
            return;
        }
        final Map<String, String> data = new HashMap<>();
        data.put("event", ctx.eventId());
        data.put("leader", ctx.leader().toString());
        data.put("since", Long.toString(ctx.day()));
        data.put("with", EventDef.string(effect, "with", "a"));
        data.put("effects", effect.has("broken") ? effect.get("broken").toString() : "[]");
        svc.book().scheduled().add(new ColonyBook.Scheduled(ctx.day() + days + 1, "promise", ctx.roleKeys(), data));
        svc.markDirty();
    }

    /** A "date" promise falls due: kept if a date with them was seen through since it was made, else its costs apply. */
    public static void checkPromise(final Context ctx, final ColonyBook.Scheduled item)
    {
        final PartyRef with = ctx.roles().get(item.data().getOrDefault("with", "a"));
        if (ctx.leader() == null || with == null || !with.isCitizen())
        {
            return;
        }
        long since;
        try
        {
            since = Long.parseLong(item.data().getOrDefault("since", "0"));
        }
        catch (final NumberFormatException e)
        {
            since = 0;
        }
        final ServerPlayer player = leaderOnline(ctx);
        if (ctx.svc().book().mark(Dates.datedKey(ctx.leader(), with.citizenId()), Long.MIN_VALUE) >= since)
        {
            if (player != null)
            {
                player.sendSystemMessage(Component.translatable("colonyrelations.marriage.promise_kept", LifePaths.name(ctx.svc(), with))
                    .withStyle(ChatFormatting.GREEN));
            }
            return;
        }
        apply(ctx, parseList(item.data().getOrDefault("effects", "[]")));
        if (player != null)
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.marriage.promise_missed", LifePaths.name(ctx.svc(), with))
                .withStyle(ChatFormatting.RED));
        }
    }

    private static void rehouse(final Context ctx, final JsonObject effect, final int days)
    {
        final List<Integer> pair = citizens(ctx, EventDef.strings(effect, "pair"));
        if (pair.size() != 2)
        {
            return;
        }
        final RelationsService svc = ctx.svc();
        final ICitizenData a = svc.citizen(pair.get(0));
        final ICitizenData b = svc.citizen(pair.get(1));
        if (EventDef.string(effect, "mode", "").equals("promise"))
        {
            svc.book().setMark(LifeEngine.pair("promise", pair.get(0), pair.get(1)), ctx.day() + days);
            svc.markDirty();
        }
        else if (a != null && b != null)
        {
            final ICitizenData moved = Housing.evictFor(svc.colony(), a, b);
            if (moved != null)
            {
                ctx.roles().put("moved", PartyRef.citizen(svc.colony().getID(), moved.getId()));
                if (Housing.together(a, b))
                {
                    LifePaths.say(svc, "colonyrelations.life.moved_in", a.getName(), b.getName());
                }
            }
        }
    }

    private static void nameChild(final Context ctx, final JsonObject effect)
    {
        final PartyRef child = ctx.roles().get(EventDef.string(effect, "target", "child"));
        if (child == null || !child.isCitizen() || ctx.leader() == null || ctx.svc().colony().getWorld().getServer() == null)
        {
            return;
        }
        // Opens the name for /colonyrelations name; the command closes it again.
        ctx.svc().book().setMark(LifeEngine.single("naming", child.citizenId()), ctx.day());
        ctx.svc().markDirty();
        final ServerPlayer player = ctx.svc().colony().getWorld().getServer().getPlayerList().getPlayer(ctx.leader());
        if (player != null)
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.event.name_child", LifePaths.name(ctx.svc(), child))
                .withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/colonyrelations name " + child.citizenId() + " "))));
        }
    }

    /** One line per relationship, for the debug command. */
    public static String describe(final IRelationship r)
    {
        return r.state().id() + " fam " + Math.round(r.get(Stat.FAMILIARITY)) + " aff " + Math.round(r.get(Stat.AFFINITY))
            + " trust " + Math.round(r.get(Stat.TRUST)) + " rom " + Math.round(r.get(Stat.ROMANCE)) + " ten " + Math.round(r.get(Stat.TENSION));
    }
}
