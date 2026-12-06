package com.aexm.colonynations.integration;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;

import java.util.function.BiPredicate;

/**
 * Government Phase 7 part 3 (spec 01 section 1.5: "Captive status excludes courtship, romance, and marriage";
 * docs/government/design.md section 25.2). Tells Colony Relations which citizens are captives, over NeoForge
 * InterModComms (the pattern Colony Freight's {@code integration/Companions} uses), so neither mod needs the other on
 * its classpath. Colony Relations 0.5.0 and later read the method {@value #METHOD_ROMANCE_VETO}: a
 * {@code BiPredicate<IColony, Integer>} that is true for a citizen id who may not court, love or marry; its romance gate
 * refuses such a citizen before any setting is read. Older Colony Relations builds ignore the message (no veto).
 */
public final class RelationsLink
{
    public static final String COLONY_RELATIONS = "colonyrelations";
    public static final String METHOD_ROMANCE_VETO = "romance_veto";

    private RelationsLink()
    {
    }

    /** True when the citizen with this id in this colony has captive status. Server thread only. */
    public static boolean unfree(final IColony colony, final Integer citizenId)
    {
        if (colony == null || citizenId == null)
        {
            return false;
        }
        final ICitizenData c = colony.getCitizenManager().getCivilian(citizenId);
        return c != null && NationsService.current().map(s -> CaptiveCitizens.isCaptive(s.state(), c.getUUID().toString())).orElse(false);
    }

    public static void enqueue(final InterModEnqueueEvent event)
    {
        if (!ModList.get().isLoaded(COLONY_RELATIONS))
        {
            return;
        }
        final BiPredicate<IColony, Integer> veto = RelationsLink::unfree;
        if (InterModComms.sendTo(ColonyNations.MOD_ID, COLONY_RELATIONS, METHOD_ROMANCE_VETO, () -> veto))
        {
            ColonyNations.LOGGER.info("[colonynations] told Colony Relations which citizens are captives (IMC {})", METHOD_ROMANCE_VETO);
        }
    }
}
