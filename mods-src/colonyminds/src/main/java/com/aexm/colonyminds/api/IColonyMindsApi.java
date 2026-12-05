package com.aexm.colonyminds.api;

import com.aexm.colonyminds.api.relationship.IRelationshipApi;
import com.aexm.colonyminds.api.relationship.IRelationshipStateRegistry;
import com.aexm.colonyminds.api.textevent.ITextEventTriggerRegistry;

/**
 * Everything Colony Minds exposes to other mods. All methods are server-side only unless stated.
 */
public interface IColonyMindsApi
{
    /** Read and change relationships. Server thread only. */
    IRelationshipApi relationships();

    /** Register extra relationship states. Only during {@code FMLCommonSetupEvent}; frozen afterwards. */
    IRelationshipStateRegistry relationshipStates();

    /** Register extra text-event trigger types. Only during {@code FMLCommonSetupEvent}; frozen afterwards. */
    ITextEventTriggerRegistry textEventTriggers();
}
