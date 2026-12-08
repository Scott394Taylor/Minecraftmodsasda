package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.settlement.Materializer;
import com.aexm.colonynations.territory.ExpansionBorder;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The expansion border for players (docs/territory/expansion-border.md): a player whose faction already holds a
 * settlement or outpost in this dimension may not place a Town Hall for a new colony outside the faction's expansion
 * border. The first colony is free (no faction or no holding here yet), a Town Hall inside an existing colony is a
 * MineColonies matter, and the mod's own foundings (AI towns, outposts, capital kits: FakePlayers and the
 * {@link Materializer} and {@link OutpostService} windows) are never refused here. While spec 10's regions are on
 * ({@code overhaul.regions}), a spot that lies in a region follows {@link RegionRules} instead (overhaul design 1.6).
 * <p>
 * Two placement paths (MineColonies v1.21.1-1.1.1420): by hand, {@code EventHandler.handleEventCancellation} decides
 * on {@link PlayerInteractEvent.RightClickBlock} (both sides cancel there, the server decides), so this guard cancels
 * the same event after MineColonies (lowest priority). With the build tool, {@code SurvivalHandler.handle} places the
 * hut first and then posts {@link BlockEvent.EntityPlaceEvent} without reading its result, so the guard takes the Town
 * Hall up again at the end of that tick and gives the item back (a creative player gets nothing back).
 */
public final class ExpansionBorderGuard
{
    private record Pending(ResourceKey<Level> dimension, BlockPos pos, UUID player)
    {
    }

    private static final List<Pending> PENDING = new ArrayList<>();

    private ExpansionBorderGuard()
    {
    }

    /** By hand: cancel the right click that would place the Town Hall (after MineColonies' own check). */
    public static void onRightClick(final PlayerInteractEvent.RightClickBlock event)
    {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof final ServerPlayer player)
            || Block.byItem(event.getItemStack().getItem()) != ModBlocks.blockHutTownHall)
        {
            return;
        }
        final BlockPos pos = event.getPos().relative(event.getFace() == null ? net.minecraft.core.Direction.UP : event.getFace());
        if (refusal(player, pos) != null)
        {
            event.setCanceled(true);
        }
    }

    /** The build tool (and any other path that posts the event): take the hall up at the end of the tick. */
    public static void onPlace(final BlockEvent.EntityPlaceEvent event)
    {
        if (!(event.getEntity() instanceof final ServerPlayer player) || !(event.getLevel() instanceof final ServerLevel level)
            || !event.getPlacedBlock().is(ModBlocks.blockHutTownHall))
        {
            return;
        }
        if (refusal(player, event.getPos()) != null)
        {
            event.setCanceled(true);
            synchronized (PENDING)
            {
                PENDING.add(new Pending(level.dimension(), event.getPos().immutable(), player.getUUID()));
            }
        }
    }

    /** End of a server tick: a refused Town Hall still standing without a colony is taken up and given back. */
    public static void onServerTick(final ServerTickEvent.Post event)
    {
        final List<Pending> due;
        synchronized (PENDING)
        {
            if (PENDING.isEmpty())
            {
                return;
            }
            due = new ArrayList<>(PENDING);
            PENDING.clear();
        }
        for (final Pending p : due)
        {
            final ServerLevel level = event.getServer().getLevel(p.dimension());
            if (level == null || !level.isLoaded(p.pos()) || !level.getBlockState(p.pos()).is(ModBlocks.blockHutTownHall)
                || IColonyManager.getInstance().getColonyByPosFromWorld(level, p.pos()) != null)
            {
                continue; // the placement was undone already (a path that honours the cancel) or a colony stands there
            }
            level.setBlock(p.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            final ServerPlayer player = event.getServer().getPlayerList().getPlayer(p.player());
            if (player != null && !player.isCreative())
            {
                final ItemStack hall = new ItemStack(ModBlocks.blockHutTownHall);
                if (!player.getInventory().add(hall))
                {
                    player.drop(hall, false);
                }
                player.sendSystemMessage(Component.translatable("colonynations.territory.border.returned").withStyle(ChatFormatting.GRAY));
            }
        }
    }

    public static void clear()
    {
        synchronized (PENDING)
        {
            PENDING.clear();
        }
    }

    /**
     * The message when {@code player} may not start a new colony at {@code pos} (and sends it), else null. Only a real
     * player at a spot no colony claims yet: under spec 10's regions, any player in a region that already has a
     * settlement, and a faction's player outside the regions next to its own; elsewhere, a player whose faction holds a
     * settlement or outpost in this dimension, outside its expansion border.
     */
    private static Component refusal(final ServerPlayer player, final BlockPos pos)
    {
        if (player instanceof FakePlayer || Materializer.isCreating() || OutpostService.isCreating() || !NationsConfig.factions())
        {
            return null;
        }
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || (!ExpansionBorder.settings.enabled() && !RegionRules.active()))
        {
            return null;
        }
        final ServerLevel level = player.serverLevel();
        if (IColonyManager.getInstance().getIColony(level, pos) != null)
        {
            return null; // inside an existing colony: MineColonies decides
        }
        final Nation n = Factions.factionOf(svc.state(), player.getUUID().toString());
        final String dim = level.dimension().location().toString();
        // Spec 10 regions (overhaul design 1.2, D-V17, Scott 2026-12-08 "Regions replace it"): where the spot lies in a
        // region, one settlement per region (for any player) and, for a faction, a region next to one it holds decide
        // instead of the expansion border.
        final RegionRules.Verdict verdict = RegionRules.settlement(svc.state(), n == null ? null : n.id, dim, pos.getX(), pos.getZ(), null);
        if (verdict != null && verdict.decides())
        {
            if (verdict.allowed())
            {
                return null;
            }
            final Component msg = (verdict.reason() == RegionRules.Reason.SETTLED
                ? Component.translatable("colonynations.overhaul.found.settled", verdict.region().name, verdict.holder().name)
                : Component.translatable("colonynations.overhaul.found.not_adjacent", n == null ? "" : n.name, verdict.region().name))
                .withStyle(ChatFormatting.RED);
            player.sendSystemMessage(msg);
            return msg;
        }
        if (n == null || !ExpansionBorder.settings.enabled())
        {
            return null;
        }
        final ExpansionBorder.Zone zone = ExpansionBorder.zone(svc.state(), svc.content(), n, dim, pos.getX(), pos.getZ(),
            ExpansionBorder.Kind.SETTLEMENT);
        if (zone == null || zone.inside())
        {
            return null;
        }
        final Component msg = Component.translatable("colonynations.territory.border.refused", n.name, zone.holding().name,
            (int) Math.floor(zone.limitBlocks()), (int) Math.ceil(zone.distanceBlocks())).withStyle(ChatFormatting.RED);
        player.sendSystemMessage(msg);
        return msg;
    }
}
