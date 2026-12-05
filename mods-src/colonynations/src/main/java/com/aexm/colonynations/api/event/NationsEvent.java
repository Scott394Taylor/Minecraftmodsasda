package com.aexm.colonynations.api.event;

import net.neoforged.bus.api.Event;

/**
 * Base of every Colony Nations event, posted on {@code NeoForge.EVENT_BUS} on the server thread. Ids are Colony
 * Nations ids (see {@link com.aexm.colonynations.api.INationsApi}). Events are notifications; the few that are
 * cancellable say so.
 */
public abstract class NationsEvent extends Event
{
}
