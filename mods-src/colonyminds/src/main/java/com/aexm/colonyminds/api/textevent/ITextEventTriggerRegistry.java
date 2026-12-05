package com.aexm.colonyminds.api.textevent;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Lets other mods add trigger types for data-driven text events and fire them.
 */
public interface ITextEventTriggerRegistry
{
    /** Only during {@code FMLCommonSetupEvent}. */
    void register(TextEventTrigger trigger);

    Optional<TextEventTrigger> get(ResourceLocation id);

    /**
     * Fires a registered trigger for a citizen (and optionally a second citizen). Server thread only.
     * Events listening to this trigger are evaluated immediately, subject to their cooldowns and conditions.
     */
    void fire(ResourceLocation triggerId, ICitizenData subject, @Nullable ICitizenData other);
}
