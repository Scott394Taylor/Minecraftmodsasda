package com.aexm.colonynations.core;

import com.aexm.colonynations.api.event.OutpostFoundedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.CapitalPath;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.claim.IChunkClaimData;
import com.minecolonies.api.util.constant.ColonyManagerConstants;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Outposts (Factions module 05; docs/outposts/design.md) on the server, Phase 1a: keeps {@link Outposts#settings} in step
 * with the config, keeps records in step at dawn, and founds a simulated outpost for an AI faction (admin command) with
 * what it reads from the world: the cost distance over the territory module's sampled terrain (design 3.2), territory
 * owners (spec 03), and MineColonies' claims ({@code IColonyManager#getClaimData}, ground-truth section 1; no chunk is
 * loaded).
 */
public final class OutpostService
{
    private OutpostService()
    {
    }

    /** Each tick: the config's settings for the pure rules (Economy, BuildPlanner, the checks). */
    static void applySettings()
    {
        Outposts.settings = NationsConfig.outpostSettings();
    }

    /** Each dawn: kind, role, record and parent in step (design 2.3). */
    static void onNewDay(final NationsService svc)
    {
        if (Outposts.refresh(svc.state()) > 0)
        {
            svc.markDirty();
        }
    }

    /** What the checks read from the world for one faction. */
    static Outposts.World world(final NationsService svc, final Nation n, final String dimension)
    {
        final TerritoryService.Dim d = NationsConfig.territory() ? svc.territory().dim(dimension) : null;
        final TerritoryEngine e = d == null ? null : d.engine;
        final int claimRadius = IMinecoloniesAPI.getInstance().getConfig().getServer().initialColonySize.get();
        return new Outposts.World()
        {
            @Override
            public double costDistance(final Settlement from, final int chunkX, final int chunkZ)
            {
                if (e == null)
                {
                    return CapitalPath.INFINITY;
                }
                return Outposts.pathCost(from.x >> 4, from.z >> 4, chunkX, chunkZ, (x, z) -> e.cost(x, z, n.id), minCost());
            }

            @Override
            public double minCost()
            {
                return e == null ? 1.0 : e.rules().minCost();
            }

            @Override
            public String owner(final String dim, final int chunkX, final int chunkZ)
            {
                return e == null ? null : e.map.ownerAt(chunkX, chunkZ);
            }

            @Override
            public boolean contested(final String dim, final int chunkX, final int chunkZ)
            {
                return e != null && e.map.contested(chunkX, chunkZ);
            }

            @Override
            public boolean claimed(final String dim, final int chunkX, final int chunkZ)
            {
                return OutpostService.claimed(dim, chunkX, chunkZ);
            }

            @Override
            public int claimRadius()
            {
                return claimRadius;
            }
        };
    }

    /** True when MineColonies records an owning colony for the chunk (in-memory claim data, no chunk is loaded). */
    static boolean claimed(final String dim, final int chunkX, final int chunkZ)
    {
        final IChunkClaimData c = IColonyManager.getInstance().getClaimData(RealColonies.dimension(dim), new ChunkPos(chunkX, chunkZ));
        return c != null && c.getOwningColony() != ColonyManagerConstants.NO_COLONY_ID;
    }

    /**
     * Phase 1b: MineColonies' claims only (design 3.1 rule 6), for the {@code Materializer} when it picks an AI outpost's
     * real centre: {@link Outposts#claimFree} over this replaces the 500-block {@code minColonyDistance} check there.
     */
    public static Outposts.World claims()
    {
        final int claimRadius = IMinecoloniesAPI.getInstance().getConfig().getServer().initialColonySize.get();
        return new Outposts.World()
        {
            @Override
            public boolean claimed(final String dim, final int chunkX, final int chunkZ)
            {
                return OutpostService.claimed(dim, chunkX, chunkZ);
            }

            @Override
            public int claimRadius()
            {
                return claimRadius;
            }
        };
    }

    /** Result of {@link #found}: the checks and the outpost (null when refused). */
    public record Founded(Outposts.Check check, Settlement outpost)
    {
    }

    /** Checks the site and, when allowed, founds the outpost and posts {@link OutpostFoundedEvent}. */
    public static Founded found(final NationsService svc, final Nation n, final Outposts.Site site, final String purpose)
    {
        applySettings();
        final long day = svc.state().day;
        final Outposts.Check c = Outposts.check(svc.state(), svc.content(), n, site, Outposts.settings, world(svc, n, site.dimension()), day);
        final Settlement s = c.ok() ? Outposts.found(svc.state(), svc.content(), n, c, site, purpose, day) : null;
        if (s != null)
        {
            svc.markDirty();
            NeoForge.EVENT_BUS.post(new OutpostFoundedEvent(s.id, n.id, c.parent().id));
        }
        return new Founded(c, s);
    }
}
