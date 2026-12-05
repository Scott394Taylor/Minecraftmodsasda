package com.aexm.colonyminds.textevent;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.api.event.TextEventFiredEvent;
import com.aexm.colonyminds.api.relationship.RelationshipDelta;
import com.aexm.colonyminds.api.relationship.RelationshipDimension;
import com.aexm.colonyminds.api.textevent.ITextEventTriggerRegistry;
import com.aexm.colonyminds.api.textevent.TextEventTrigger;
import com.aexm.colonyminds.autonomy.Trait;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.CitizenMind;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.relationship.RelationshipGraph;
import com.aexm.colonyminds.api.relationship.RelationshipKey;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.happiness.ExpirationBasedHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.StaticHappinessSupplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Chooses, shows and applies text events (docs/04-workstream-c-relationships.md, C5). Server thread only.
 */
public final class TextEventService implements ITextEventTriggerRegistry
{
    public static final ResourceLocation RANDOM_TICK = id("random_tick");
    public static final ResourceLocation RAID_ENDED = id("raid_ended");
    public static final ResourceLocation CITIZEN_DIED = id("citizen_died");
    public static final ResourceLocation CITIZEN_BORN = id("citizen_born");
    public static final ResourceLocation BUILDING_COMPLETED = id("building_completed");
    public static final ResourceLocation JOB_CHANGED = id("job_changed");
    public static final ResourceLocation STATE_CHANGED = id("state_changed");

    private final Map<ResourceLocation, TextEventTrigger> triggers = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<String, Long> colonyLastEvent = new HashMap<>();
    private final Map<String, WeightedNoRepeatPicker.Memory> memories = new HashMap<>();
    private final Random random = new Random();
    /** Which citizen's gender picks the variant of the line just chosen (from its pool's gender_subject). */
    private final Map<TextPool.Entry, String> lineSubjects = new java.util.IdentityHashMap<>();
    private boolean frozen;
    /** Re-entrancy guard, see {@link #fire(ResourceLocation, ICitizenData, ICitizenData, ResourceLocation)}. */
    private boolean firing;

    public TextEventService()
    {
        for (final ResourceLocation builtin : List.of(RANDOM_TICK, RAID_ENDED, CITIZEN_DIED, CITIZEN_BORN, BUILDING_COMPLETED, JOB_CHANGED, STATE_CHANGED))
        {
            register(new TextEventTrigger(builtin, "built-in"));
        }
    }

    private static ResourceLocation id(final String path)
    {
        return ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, path);
    }

    @Override
    public void register(final TextEventTrigger trigger)
    {
        if (frozen)
        {
            throw new IllegalStateException("Text event triggers can only be registered during common setup: " + trigger.id());
        }
        triggers.put(trigger.id(), trigger);
    }

    public void freeze()
    {
        frozen = true;
    }

    @Override
    public Optional<TextEventTrigger> get(final ResourceLocation id)
    {
        return Optional.ofNullable(triggers.get(id));
    }

    @Override
    public void fire(final ResourceLocation triggerId, final ICitizenData subject, @Nullable final ICitizenData other)
    {
        fire(triggerId, subject, other, null);
    }

    /**
     * @param detail for {@code state_changed}: the new state id, matched against the event's {@code trigger.to}.
     */
    public void fire(final ResourceLocation triggerId, final ICitizenData subject, @Nullable final ICitizenData other,
        @Nullable final ResourceLocation detail)
    {
        if (!ColonyMindsConfig.loaded() || !ColonyMindsConfig.TEXT_EVENTS_ENABLED.get() || !triggers.containsKey(triggerId))
        {
            return;
        }
        // An event's effects can change a relationship, which can fire state_changed again: allow one level only.
        if (firing)
        {
            return;
        }
        firing = true;
        try
        {
            tryFire(triggerId, subject, other, detail);
        }
        finally
        {
            firing = false;
        }
    }

    /** Random-tick roll for one citizen's scheduler turn. */
    public void onTurn(final ICitizenData citizen, @Nullable final ICitizenData nearby)
    {
        if (ColonyMindsConfig.TEXT_EVENTS_ENABLED.get() && random.nextDouble() < ColonyMindsConfig.TEXT_CHANCE_PER_TURN.get())
        {
            fire(RANDOM_TICK, citizen, nearby, null);
        }
    }

    private void tryFire(final ResourceLocation trigger, final ICitizenData speaker, @Nullable final ICitizenData other,
        @Nullable final ResourceLocation detail)
    {
        final IColony colony = speaker.getColony();
        final Level level = colony.getWorld();
        final long now = level.getGameTime();
        final String colonyKey = ColonyMindsState.key(colony);
        if (now - colonyLastEvent.getOrDefault(colonyKey, Long.MIN_VALUE / 2) < ColonyMindsConfig.TEXT_COLONY_MIN_GAP_TICKS.get())
        {
            return;
        }
        final ColonyData data = ColonyMindsState.colonyData(colony);
        if (data == null)
        {
            return;
        }

        final List<Map.Entry<ResourceLocation, TextEventDefinition>> candidates = new ArrayList<>();
        for (final Map.Entry<ResourceLocation, TextEventDefinition> e : TextDataLoader.EVENTS.entries().entrySet())
        {
            final TextEventDefinition def = e.getValue();
            if (!def.trigger().type().equals(trigger.toString()))
            {
                continue;
            }
            if (def.trigger().to().isPresent() && (detail == null || !def.trigger().to().get().equals(detail.toString())))
            {
                continue;
            }
            if (needsOther(def) && other == null)
            {
                continue;
            }
            if (onCooldown(e.getKey(), def, speaker, other, now))
            {
                continue;
            }
            if (!TextConditions.matches(def.conditions(), speaker, other, data, level))
            {
                continue;
            }
            candidates.add(e);
        }
        if (candidates.isEmpty())
        {
            return;
        }
        final Map.Entry<ResourceLocation, TextEventDefinition> chosen = WeightedNoRepeatPicker.pick(
            candidates, e -> e.getValue().weight(), e -> e.getKey().toString(), new WeightedNoRepeatPicker.Memory(0), random);
        if (chosen == null)
        {
            return;
        }

        final TextPool.Entry line = pickLine(chosen.getValue(), speaker, other);
        if (line == null)
        {
            return;
        }
        final String genderSource = lineSubjects.getOrDefault(line, "speaker");
        final ICitizenData genderOf = "other".equals(genderSource) && other != null ? other : speaker;
        final String key = line.resolve(genderOf.isFemale() ? "female" : "male", ColonyMindsConfig.TEXT_GENDERED_VARIANTS.get());
        final Component text = Component.translatable(key, Placeholders.args(speaker, other));

        final TextEventFiredEvent event = NeoForge.EVENT_BUS.post(new TextEventFiredEvent(chosen.getKey(), speaker, other, text));
        if (event.isCanceled())
        {
            return;
        }
        colonyLastEvent.put(colonyKey, now);
        cooldowns.put(cooldownKey(chosen.getKey(), speaker, null), now);
        if (other != null)
        {
            cooldowns.put(cooldownKey(chosen.getKey(), speaker, other), now);
        }
        TextDisplay.show(speaker, event.getLine(), key, chosen.getValue(), data);
        applyEffects(chosen.getValue().effects(), speaker, other, data, now);
    }

    private static boolean needsOther(final TextEventDefinition def)
    {
        return !"none".equals(def.participants().other()) && !"deceased".equals(def.participants().other());
    }

    private boolean onCooldown(final ResourceLocation id, final TextEventDefinition def, final ICitizenData speaker, @Nullable final ICitizenData other, final long now)
    {
        final Long last = cooldowns.get(cooldownKey(id, speaker, null));
        if (last != null && now - last < def.cooldownTicks())
        {
            return true;
        }
        if (other != null && def.pairCooldownTicks() > 0)
        {
            final Long pair = cooldowns.get(cooldownKey(id, speaker, other));
            return pair != null && now - pair < def.pairCooldownTicks();
        }
        return false;
    }

    private static String cooldownKey(final ResourceLocation id, final ICitizenData speaker, @Nullable final ICitizenData other)
    {
        final String base = id + "#" + ColonyMindsState.key(speaker.getColony()) + "#" + speaker.getId();
        return other == null ? base : base + "~" + other.getId();
    }

    @Nullable
    private TextPool.Entry pickLine(final TextEventDefinition def, final ICitizenData speaker, @Nullable final ICitizenData other)
    {
        final String group = JobGroups.groupOf(speaker);
        final List<TextPool.Entry> lines = new ArrayList<>();
        lineSubjects.clear();
        for (final String poolId : def.textPools())
        {
            final ResourceLocation rl = ResourceLocation.tryParse(poolId.replace("{job_group}", group));
            final TextPool pool = rl == null ? null : TextDataLoader.POOLS.entries().get(rl);
            if (pool != null)
            {
                lines.addAll(pool.entries());
                pool.entries().forEach(entry -> lineSubjects.put(entry, pool.genderSubject()));
            }
        }
        final String memKey = ColonyMindsState.key(speaker.getColony()) + "#" + speaker.getId();
        final WeightedNoRepeatPicker.Memory memory = memories.computeIfAbsent(memKey,
            k -> new WeightedNoRepeatPicker.Memory(ColonyMindsConfig.TEXT_NO_REPEAT_MEMORY.get()));
        return WeightedNoRepeatPicker.pick(lines, TextPool.Entry::weight, TextPool.Entry::identity, memory, random);
    }

    private static void applyEffects(final TextEventDefinition.Effects effects, final ICitizenData speaker, @Nullable final ICitizenData other,
        final ColonyData data, final long now)
    {
        if (other != null && !effects.relationship().isEmpty())
        {
            final RelationshipDelta delta = new RelationshipDelta();
            effects.relationship().forEach((dim, v) -> {
                try
                {
                    delta.set(RelationshipDimension.valueOf(dim.toUpperCase(Locale.ROOT)), v.floatValue());
                }
                catch (final IllegalArgumentException ignored)
                {
                    ColonyMinds.LOGGER.warn("[colonyminds] unknown relationship value '{}' in a text event", dim);
                }
            });
            ColonyMinds.relationships().applyDelta(speaker, other, delta, id("text_event"));
        }
        effects.happiness().ifPresent(h -> speaker.getCitizenHappinessHandler().addModifier(
            new ExpirationBasedHappinessModifier(ColonyMinds.MOD_ID + "_" + h.id(), h.value(), new StaticHappinessSupplier(h.value()), h.days())));
        if (effects.satisfies().contains("social"))
        {
            final CitizenMind mind = data.minds.get(speaker.getId());
            if (mind != null)
            {
                mind.lastSocialTick = now;
            }
        }
    }

    /** Pair value lookup used by conditions. */
    static RelationshipGraph.Edge edge(final ColonyData data, final ICitizenData a, final ICitizenData b)
    {
        return a.getId() == b.getId() ? null : data.relationships.get(RelationshipKey.of(a.getId(), b.getId()));
    }

    static boolean hasTrait(final ColonyData data, final ICitizenData c, final String trait)
    {
        final CitizenMind mind = data.minds.get(c.getId());
        try
        {
            return mind != null && mind.traits.containsKey(Trait.valueOf(trait.toUpperCase(Locale.ROOT)));
        }
        catch (final IllegalArgumentException e)
        {
            return false;
        }
    }
}
