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
import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.IPermissions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.nio.file.Path;
import java.util.List;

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

            @Override
            public int realPeople(final Settlement s)
            {
                final IColony colony = RealColonies.colony(s);
                return colony == null ? -1 : Math.max(0, colony.getCitizenManager().getCurrentCitizenCount() - CaptiveCitizens.count(svc.state(), s.id));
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

    // ------------------------------------------------------------------------------------------------ the charter

    /** True while {@link #foundForPlayer} creates a colony, so MineColonies' "colony created" event does not record it again. */
    private static boolean creating;

    public static boolean isCreating()
    {
        return creating;
    }

    /**
     * Result of {@link #foundForPlayer}: the checks, the outpost (null when refused or when only checked), the hub's
     * position (null when there is no room in front of the player), the names of the settlers moved, and a problem's
     * lang key when the checks passed but the founding could not be done (null otherwise).
     */
    public record Charter(Outposts.Check check, Settlement outpost, BlockPos hub, List<String> settlers, String problem)
    {
    }

    /**
     * Design 3.5, the player's charter (Phase 1b part 2). Checks every requirement of 3.1 at the hub's spot in front of
     * the player (with {@code act} false only that), then: creates the record first ({@link Outposts#foundReal}), the
     * colony with the faction's FakePlayer as owner (taken off the subscribers, as the {@code Materializer} does), takes
     * the emerald items and the Town Hall hut item, places the Town Hall at level 0 as MineColonies' build tool does
     * ({@code AbstractBlockHut#onBlockPlacedByBuildTool} with the parent's style pack and its {@code townhall1}
     * blueprint, path (a) of design 3.5 step 3), grants the faction's ranks (the founder Officer at least), switches
     * "move in" off and counts the huts ({@link OutpostColonies#afterSettle}), moves the settlers from the parent and
     * posts {@link OutpostFoundedEvent}. The player's builder builds the Town Hall's level 1.
     */
    public static Charter foundForPlayer(final NationsService svc, final ServerPlayer player, final Nation n, final boolean act)
    {
        applySettings();
        final ServerLevel level = player.serverLevel();
        final String dim = level.dimension().location().toString();
        final long day = svc.state().day;
        final BlockPos hub = hubSpot(level, player);
        final BlockPos at = hub == null ? player.blockPosition() : hub;
        final Outposts.Site site = new Outposts.Site(dim, at.getX(), at.getY(), at.getZ());
        final Outposts.Charter charter = new Outposts.Charter(player.getUUID().toString(), player.getInventory().countItem(Items.EMERALD),
            player.getInventory().countItem(ModBlocks.blockHutTownHall.asItem()) > 0);
        final Outposts.Check c = Outposts.check(svc.state(), svc.content(), n, site, Outposts.settings, world(svc, n, dim), day, charter);
        if (!c.ok())
        {
            return new Charter(c, null, hub, List.of(), null);
        }
        if (hub == null)
        {
            return new Charter(c, null, null, List.of(), "colonynations.outpost.charter.no_space");
        }
        final IColony from = RealColonies.colony(c.parent());
        if (from == null)
        {
            return new Charter(c, null, hub, List.of(), "colonynations.outpost.charter.no_parent_colony");
        }
        if (!act)
        {
            return new Charter(c, null, hub, List.of(), null);
        }
        // Read from the style pack's files only when founding, not for every look at the page.
        final String pack = from.getStructurePack();
        final Path found = pack == null || !StructurePacks.hasPack(pack) ? null : StructurePacks.findBlueprint(pack, Outposts.HUB + "1");
        if (found == null)
        {
            return new Charter(c, null, hub, List.of(), "colonynations.outpost.charter.no_blueprint");
        }
        final String blueprintPath = StructurePacks.getStructurePack(pack).getSubPath(found);

        final Settlement s = Outposts.foundReal(svc.state(), svc.content(), n, c, site, charter, day);
        final FakePlayer owner = FakeOwners.get(level, n);
        IColony colony = null;
        creating = true;
        try
        {
            colony = IColonyManager.getInstance().createColony(level, hub, owner, s.name, pack);
        }
        catch (final RuntimeException ex)
        {
            ColonyNations.LOGGER.error("[colonynations] outpost charter: createColony failed", ex);
        }
        finally
        {
            creating = false;
        }
        if (colony == null)
        {
            Outposts.unfound(svc.state(), n, s);
            return new Charter(c, null, hub, List.of(), "colonynations.outpost.charter.no_colony");
        }
        colony.getPackageManager().removeImportantColonyPlayer(owner);
        colony.getPackageManager().removeCloseSubscriber(owner);
        s.colonyId = colony.getID();
        s.name = colony.getName();
        svc.markDirty();

        // The cost: emerald items and the Town Hall hut item (design 3.4, D-O25).
        final int paid = Outposts.emeraldItems(c.cost());
        player.getInventory().clearOrCountMatchingItems(st -> st.is(Items.EMERALD), paid, player.inventoryMenu.getCraftSlots());
        player.getInventory().clearOrCountMatchingItems(st -> st.is(ModBlocks.blockHutTownHall.asItem()), 1, player.inventoryMenu.getCraftSlots());
        player.inventoryMenu.broadcastChanges();

        // The hub, level 0, as the build tool places it.
        final AbstractBlockHut<?> hall = ModBlocks.blockHutTownHall;
        final BlockState st = hall.defaultBlockState();
        level.setBlock(hub, st, 3);
        hall.onBlockPlacedByBuildTool(level, hub, st, player, new ItemStack(hall), RotationMirror.NONE, pack, blueprintPath);

        svc.factions().syncRanks();
        final IPermissions perms = colony.getPermissions();
        if (!perms.isColonyMember(player))
        {
            perms.addPlayer(player.getGameProfile(), perms.getRankOfficer());
        }
        OutpostColonies.afterSettle(svc, s, colony);
        final List<String> moved = OutpostColonies.moveSettlers(svc.state(), from, colony, hub, svc.content().outpostRules().settlers.total());
        s.population = moved.size();
        Factions.record(n, day, FactionEvent.OUTPOST, s.name, c.parent().name);
        Factions.refreshLords(svc.state(), n);
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] outpost charter: {} founded {} (colony {}) from {} at {}: {} emeralds, settlers {}",
            player.getGameProfile().getName(), s.name, colony.getID(), c.parent().name, hub.toShortString(), paid, moved);
        NeoForge.EVENT_BUS.post(new OutpostFoundedEvent(s.id, n.id, c.parent().id));
        return new Charter(c, s, hub, moved, null);
    }

    /**
     * Where the hub goes: the first spot 2 to 4 blocks in front of the player (same height, one up, one down) that can
     * be replaced and stands on a solid top face; null when there is none.
     */
    static BlockPos hubSpot(final ServerLevel level, final ServerPlayer player)
    {
        final Direction d = player.getDirection();
        final BlockPos base = player.blockPosition();
        for (int dist = 2; dist <= 4; dist++)
        {
            for (final int dy : new int[] {0, 1, -1})
            {
                final BlockPos p = base.relative(d, dist).above(dy);
                if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.above()).canBeReplaced()
                    && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP))
                {
                    return p;
                }
            }
        }
        return null;
    }
}
