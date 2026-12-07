package com.aexm.colonynations.api.event;

import java.util.Map;

/**
 * Religion (spec 07 Public API; docs/religion/design.md sections 7.2 and 18): people are about to convert. Posted on the
 * NeoForge bus at dawn before the conversion applies: once for each real citizen who converts (its UUID, one move) and
 * once for each simulated town and day with all of its moves (citizen null). Cancellable: cancelled, none of the
 * event's moves happen today.
 */
public class ConversionEvent extends NationsEvent implements net.neoforged.bus.api.ICancellableEvent
{
    private final String settlementId;
    private final String factionId;
    private final String citizenUuid;
    private final Map<String, Map<String, Integer>> moves;

    public ConversionEvent(final String settlementId, final String factionId, final String citizenUuid,
                           final Map<String, Map<String, Integer>> moves)
    {
        this.settlementId = settlementId;
        this.factionId = factionId;
        this.citizenUuid = citizenUuid;
        this.moves = moves;
    }

    public String settlementId()
    {
        return settlementId;
    }

    /** The faction that holds the settlement. */
    public String factionId()
    {
        return factionId;
    }

    /** A real citizen's UUID, or null for a simulated town's moves of the day. */
    public String citizenUuid()
    {
        return citizenUuid;
    }

    /** From tradition id to tradition id to people (unmodifiable). */
    public Map<String, Map<String, Integer>> moves()
    {
        return moves;
    }

    public int people()
    {
        int n = 0;
        for (final Map<String, Integer> m : moves.values())
        {
            for (final int v : m.values())
            {
                n += v;
            }
        }
        return n;
    }
}
