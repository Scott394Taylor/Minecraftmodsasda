package com.aexm.colonytrade.server;

import com.aexm.colonytrade.ColonyTrade;
import com.aexm.colonytrade.OwnedColonies;
import com.aexm.colonytrade.network.FoundColonyPayload;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.configuration.ServerConfiguration;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.util.constant.BuildingConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/**
 * Founds an additional colony for a player who already owns one.
 * <p>
 * MineColonies' own founding flow refuses when the player already owns a colony. This repeats the same checks
 * it makes (range, spawn distance, distance to other colonies), then creates the colony through the public
 * {@link IColonyManager} API, so MineColonies' internals are left untouched.
 */
public final class ColonyFounding
{
    /** Same reach MineColonies allows for its own founding packet. */
    private static final int MAX_RANGE = 15;

    private ColonyFounding()
    {
    }

    public static void found(final ServerPlayer player, final FoundColonyPayload p)
    {
        final ServerLevel level = player.serverLevel();
        final BlockPos pos = p.townHall();

        if (player.blockPosition().distSqr(pos) > MAX_RANGE * MAX_RANGE || !level.isLoaded(pos))
        {
            return;
        }

        final List<IColony> owned = OwnedColonies.of(player.getUUID());
        if (owned.size() >= OwnedColonies.limit())
        {
            fail(player, Component.translatable("colonytrade.found.limit", owned.size(), OwnedColonies.limit()));
            return;
        }

        final IColonyManager manager = IColonyManager.getInstance();
        if (manager.getColonyByPosFromWorld(level, pos) != null)
        {
            fail(player, Component.translatable("colonytrade.found.already_colony"));
            return;
        }

        final BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof AbstractTileEntityColonyBuilding hut))
        {
            fail(player, Component.translatable("colonytrade.found.no_town_hall"));
            return;
        }
        if (hut.getPositionedTags().getOrDefault(BlockPos.ZERO, List.of()).contains(BuildingConstants.DEACTIVATED))
        {
            fail(player, Component.translatable("colonytrade.found.deactivated"));
            return;
        }

        final ServerConfiguration config = IMinecoloniesAPI.getInstance().getConfig().getServer();
        final BlockPos spawn = level.getSharedSpawnPos();
        final double dx = pos.getX() - spawn.getX();
        final double dz = pos.getZ() - spawn.getZ();
        final double spawnDistance = Math.sqrt(dx * dx + dz * dz);
        if (spawnDistance < config.minDistanceFromWorldSpawn.get())
        {
            fail(player, Component.translatable("colonytrade.found.too_close_spawn", (int) (config.minDistanceFromWorldSpawn.get() - spawnDistance)));
            return;
        }
        if (spawnDistance > config.maxDistanceFromWorldSpawn.get())
        {
            fail(player, Component.translatable("colonytrade.found.too_far_spawn", (int) (spawnDistance - config.maxDistanceFromWorldSpawn.get())));
            return;
        }
        if (!manager.isFarEnoughFromColonies(level, pos))
        {
            final IColony closest = manager.getClosestColony(level, pos);
            fail(player, Component.translatable("colonytrade.found.too_close_colony", closest == null ? "?" : closest.getName()));
            return;
        }

        String name = p.name().trim();
        if (name.isEmpty())
        {
            name = Component.translatable("colonytrade.found.default_name", player.getGameProfile().getName(), owned.size() + 1).getString();
        }
        if (name.length() > 64)
        {
            name = name.substring(0, 64);
        }

        // Same pack/blueprint handling as MineColonies' founding packet: the hut keeps the pack the player picked.
        String pack = p.pack();
        if (pack.isEmpty() || StructurePacks.getStructurePack(pack) == null)
        {
            pack = hut.getStructurePack() != null ? hut.getStructurePack().getName() : owned.isEmpty() ? pack : owned.get(0).getStructurePack();
        }
        if (StructurePacks.getStructurePack(pack) != null)
        {
            hut.setStructurePack(StructurePacks.getStructurePack(pack));
        }
        if (!p.blueprint().isEmpty())
        {
            hut.setBlueprintPath(p.blueprint());
        }

        final IColony colony = manager.createColony(level, pos, player, name, pack);
        if (colony == null)
        {
            fail(player, Component.translatable("colonytrade.found.failed"));
            return;
        }
        colony.getServerBuildingManager().addNewBuilding(hut, level);
        IMinecoloniesAPI.getInstance().getEventBus().post(new ColonyCreatedModEvent(colony));

        ColonyTrade.LOGGER.info("[colonytrade] {} founded extra colony '{}' (#{}) at {} ({} of {})",
            player.getGameProfile().getName(), name, colony.getID(), pos, owned.size() + 1, OwnedColonies.limit());
        player.sendSystemMessage(Component.translatable("colonytrade.found.success", name, owned.size() + 1, OwnedColonies.limit())
            .withStyle(ChatFormatting.GOLD));
    }

    private static void fail(final ServerPlayer player, final Component message)
    {
        player.sendSystemMessage(message.copy().withStyle(ChatFormatting.RED));
    }
}
