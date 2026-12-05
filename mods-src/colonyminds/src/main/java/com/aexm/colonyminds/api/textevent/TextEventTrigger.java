package com.aexm.colonyminds.api.textevent;

import net.minecraft.resources.ResourceLocation;

/**
 * A trigger type that text-event JSON can reference in {@code "trigger": {"type": "<id>"}}.
 * <p>
 * Built-in ids: {@code colonyminds:random_tick}, {@code colonyminds:raid_ended}, {@code colonyminds:citizen_died},
 * {@code colonyminds:citizen_born}, {@code colonyminds:building_completed}, {@code colonyminds:job_changed},
 * {@code colonyminds:state_changed}. Other mods register theirs and then call
 * {@link ITextEventTriggerRegistry#fire} when it happens.
 *
 * @param id          the id used in JSON.
 * @param description short English text for logs and docs.
 */
public record TextEventTrigger(ResourceLocation id, String description)
{
}
