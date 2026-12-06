package com.aexm.colonyrelations.core.romance;

import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.RelationshipRecord;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * "One partner at a time" across colonies (spec 3 and 6): a player courts, is engaged to or is married to at most one
 * citizen in all their colonies, and a citizen has at most one partner, player or citizen.
 */
public final class PlayerBonds
{
    /** A player's partner: the colony's service, the citizen id and the state of the bond. */
    public record Bond(RelationsService svc, int citizenId, RomanticState state)
    {
        public PartyRef citizen()
        {
            return PartyRef.citizen(svc.colony().getID(), citizenId);
        }
    }

    private PlayerBonds()
    {
    }

    /** The citizen this player is courting, engaged to, married to or separated from, in any colony; null if none. */
    @Nullable
    public static Bond partnerOf(final UUID player)
    {
        final String key = PartyRef.player(player).key();
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            if (colony.getWorld() == null || colony.getWorld().isClientSide())
            {
                continue;
            }
            final RelationsService svc = RelationsService.of(colony);
            for (final RelationshipRecord r : svc.book().incoming(key))
            {
                if (r.state().exclusive() && r.fromKey().startsWith("c:") && svc.citizen(Integer.parseInt(r.fromKey().substring(2))) != null)
                {
                    return new Bond(svc, Integer.parseInt(r.fromKey().substring(2)), r.state());
                }
            }
        }
        return null;
    }

    /** The married partner, or null. */
    @Nullable
    public static Bond spouseOf(final UUID player)
    {
        final Bond bond = partnerOf(player);
        return bond != null && bond.state() == RomanticState.MARRIED ? bond : null;
    }

    /** True when the citizen has an exclusive bond with anyone other than {@code except} (a citizen or another player). */
    public static boolean takenByOther(final RelationsService svc, final int citizenId, final PartyRef except)
    {
        for (final RelationshipRecord r : svc.book().outgoing(PartyRef.citizen(svc.colony().getID(), citizenId).key()))
        {
            if (r.state().exclusive() && !r.toKey().equals(except.key()))
            {
                return true;
            }
        }
        return false;
    }
}
