package com.aexm.colonynations.ledger.api;

import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.server.level.ServerPlayer;

/**
 * Everything a page provider may use to build one player's page (docs/ledger/design.md section 3, audit fix S09-1):
 * who is reading, their faction ({@code own}, null without one), the realm day, the page asked for and the action the
 * player pressed ("" when the page is only being shown or refreshed). Providers must show other factions only through
 * the discovery rules ({@code FactionDirectory}); the Phase 2 GameTest checks that nothing of an unmet faction leaves
 * the server.
 */
public record LedgerContext(ServerPlayer player, String uuid, NationsService service, WorldState state, Nation own, long day, LinkId link,
                            String action)
{
    public boolean acting()
    {
        return action != null && !action.isEmpty();
    }
}
