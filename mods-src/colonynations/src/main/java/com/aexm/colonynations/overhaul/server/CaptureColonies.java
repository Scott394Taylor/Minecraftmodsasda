package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostColonies;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.overhaul.capture.Captures;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Removal;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Spec 10 Phase 7 part 2c (docs/overhaul/design.md 12.3): the real-colony side of a capture choice, run on the server
 * thread right after the capture ({@link DiplomacyService#postCaptures}). Uses only what Colony Nations already uses
 * for its own removals (ground truth item 6): {@code Removal.emptyOut} (citizens removed, move-in off, colony, buildings,
 * containers and claims kept) and {@code OutpostColonies.moveSettlers} (the citizen-move fallback with inventories).
 * <ul>
 *   <li><b>kill</b> (Sack): {@code count} adult citizens who are not captives leave the colony (entity discarded,
 *       {@code removeCivilian}: no death, no grave, carried items lost, as {@code Removal}), those without a job first,
 *       then the newest.</li>
 *   <li><b>raze</b>: each real receiver takes its share of refugees as citizens with their inventories; everyone left is
 *       removed and the colony stays as ruins (never {@code deleteColony}, never REMOVE).</li>
 * </ul>
 */
final class CaptureColonies
{
    private CaptureColonies()
    {
    }

    /** Runs {@code job}; returns how many citizens left the colony (moved or removed), or -1 when it is not there. */
    static int run(final NationsService svc, final Captures.RealJob job)
    {
        final WorldState state = svc.state();
        final Settlement s = state.settlement(job.settlement());
        final IColony colony = s == null ? null : RealColonies.colony(s);
        if (colony == null)
        {
            return -1;
        }
        final int n = switch (job.kind())
        {
            case "kill" -> kill(state, colony, job.count());
            case "raze" -> raze(state, colony, job.refugees());
            default -> 0;
        };
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] overhaul capture: {} of {} ({}): {} citizen(s) left", job.kind(), s.name, colony.getID(), n);
        return n;
    }

    /** Sack: {@code count} adults who are not captives are removed. */
    static int kill(final WorldState state, final IColony colony, final int count)
    {
        final List<ICitizenData> pick = new ArrayList<>();
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (!c.isChild() && !CaptiveCitizens.isCaptive(state, c.getUUID().toString()))
            {
                pick.add(c);
            }
        }
        pick.sort(Comparator.comparing((ICitizenData c) -> c.getJob() != null).thenComparing(c -> -c.getId()));
        int n = 0;
        for (final ICitizenData c : pick)
        {
            if (n >= count)
            {
                break;
            }
            c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
            colony.getCitizenManager().removeCivilian(c);
            n++;
        }
        colony.markDirty();
        return n;
    }

    /** Raze: refugees go to real receivers as citizens, then the colony is emptied and stays as ruins. */
    static int raze(final WorldState state, final IColony colony, final Map<String, Integer> refugees)
    {
        int moved = 0;
        for (final Map.Entry<String, Integer> e : refugees.entrySet())
        {
            final Settlement to = state.settlement(e.getKey());
            final IColony toColony = to == null || to.state != SettlementState.REAL ? null : RealColonies.colony(to);
            if (toColony != null && toColony != colony && e.getValue() > 0)
            {
                moved += OutpostColonies.moveSettlers(state, colony, toColony, hall(toColony), e.getValue()).size();
            }
        }
        return moved + Removal.emptyOut(colony);
    }

    /** The Town Hall's position, else the colony's centre (as {@code WarService.hall}). */
    static BlockPos hall(final IColony colony)
    {
        if (colony.getServerBuildingManager().hasTownHall() && colony.getServerBuildingManager().getTownHall() != null)
        {
            return colony.getServerBuildingManager().getTownHall().getPosition();
        }
        return colony.getCenter();
    }
}
