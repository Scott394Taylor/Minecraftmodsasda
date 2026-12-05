package com.aexm.colonyminds.api.event;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Fired on {@code NeoForge.EVENT_BUS}, server thread, after a text event and line were chosen and before the
 * line is shown and its effects applied. Cancel to suppress both.
 */
public class TextEventFiredEvent extends Event implements ICancellableEvent
{
    private final ResourceLocation eventId;
    private final ICitizenData speaker;
    @Nullable
    private final ICitizenData other;
    private Component line;

    public TextEventFiredEvent(final ResourceLocation eventId, final ICitizenData speaker, @Nullable final ICitizenData other, final Component line)
    {
        this.eventId = eventId;
        this.speaker = speaker;
        this.other = other;
        this.line = line;
    }

    public ResourceLocation getEventId()
    {
        return eventId;
    }

    public ICitizenData getSpeaker()
    {
        return speaker;
    }

    @Nullable
    public ICitizenData getOther()
    {
        return other;
    }

    public Component getLine()
    {
        return line;
    }

    /** Replace the line, for example with a translation key from your own lang file. */
    public void setLine(final Component line)
    {
        this.line = line;
    }
}
