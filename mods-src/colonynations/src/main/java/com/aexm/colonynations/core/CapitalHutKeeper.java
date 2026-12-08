package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.CapitalHutPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Capitals Phase 4 (docs/capitals/design.md 6.3, 9.3, 15.7): the server side of the six capital-only huts.
 * <ul>
 *   <li>Placement ({@link #mayPlace}, from the hut block's {@code canPlaceAt}): {@link CapitalHuts#check} for the colony
 *       at the position and the placing player; a refusal is told to the player.</li>
 *   <li>Upgrades ({@link #mayUpgrade}, from {@code BuildingCapital#requestUpgrade}): {@link CapitalHuts#standing}.</li>
 *   <li>Take-down net: one tick after a capital hut's building entered a colony ({@code BuildingAddedModEvent}), a hut
 *       in a colony that is not a player faction's capital, or a second hut of the same kind, is taken down the way
 *       Outposts takes down a fourth hut ({@code OutpostColonies}, outposts design 5.3): {@code IBuilding#destroy()},
 *       the block removed, a fresh hut item to the nearest colony member within {@value #REFUND_RANGE} blocks or dropped
 *       at the hut. Catches the creative paths that skip {@code canPlaceAt} (GT 6). Never while the huts are switched
 *       off (Rule 6) and never for huts already standing when a capital moves (design 4.5: they stay).</li>
 *   <li>Build tool greying: every {@value #SYNC_TICKS} ticks each online player is sent their capital colony when it
 *       changed ({@link CapitalHutPayload}).</li>
 * </ul>
 */
public final class CapitalHutKeeper
{
    /** Blocks within which the nearest member gets a refunded hut item (as Outposts). */
    static final int REFUND_RANGE = 64;
    /** Ticks between two capital-colony syncs to the players. */
    static final int SYNC_TICKS = 200;

    private record Pending(ResourceKey<Level> dim, int colonyId, BlockPos pos, long due)
    {
    }

    /** A preview paste waiting for its blueprint (design 10.4, op 2): one at a time. */
    private record Preview(CommandSourceStack source, ServerLevel level, BlockPos anchor, String pack, String path,
                           CompletableFuture<Blueprint> future, long started)
    {
    }

    /** Ticks a preview waits for its blueprint before it gives up. */
    static final int PREVIEW_TIMEOUT = 2400;

    private static final List<Pending> PENDING = new ArrayList<>();
    private static Preview preview;
    /** Player UUID to the last capital colony sent ("dimension|id"). */
    private static final Map<String, String> SENT = new HashMap<>();
    private static int takenDown;

    private CapitalHutKeeper()
    {
    }

    /** Huts taken down by the net since the server started (GameTest). */
    public static int takenDownCount()
    {
        return takenDown;
    }

    /** Server stop or a new world. */
    static void clear()
    {
        PENDING.clear();
        SENT.clear();
        preview = null;
        takenDown = 0;
        CapitalHutDay.clear();
        CoreHutKeeper.clear();
        CoreViews.clear();
    }

    /** Settings: Capitals on and {@code capitals.capitalHuts} on (each tick, from {@code CapitalService.applySettings}). */
    static void applySettings()
    {
        CapitalHuts.enabled = Capitals.settings.enabled() && (!NationsConfig.loaded() || NationsConfig.CAPITAL_HUTS.get());
        final Boolean kitTest = com.aexm.colonynations.capital.CapitalKit.testOn;
        com.aexm.colonynations.capital.CapitalKit.enabled = CapitalHuts.enabled && (kitTest != null ? kitTest
            : com.aexm.colonynations.capital.CapitalKit.DEFAULT_ON && (!NationsConfig.loaded() || NationsConfig.CAPITAL_AI_KIT.get()));
        com.aexm.colonynations.capital.LeaderCitizen.enabled = com.aexm.colonynations.capital.CapitalKit.enabled
            && (!NationsConfig.loaded() || NationsConfig.CAPITAL_AI_LEADER.get());
        com.aexm.colonynations.capital.LeaderLook.enabled = com.aexm.colonynations.capital.LeaderCitizen.enabled
            && (!NationsConfig.loaded() || NationsConfig.CAPITAL_AI_LEADER_LOOK.get());
        CapitalHuts.upkeepGraceDays = NationsConfig.loaded() ? NationsConfig.CAPITAL_HUT_GRACE.get() : 7;
        treasuryStorage(CapitalHuts.enabled);
    }

    /**
     * Phase 4 part 3 (D-C54): while capital huts are on, a player faction's emeralds are counted in its capital's
     * Treasury hut ({@link TreasuryHutStorage}, wrapping the Emerald Economy's storage); off or at server stop, the
     * storage it wrapped comes back.
     */
    static void treasuryStorage(final boolean on)
    {
        final TreasuryStorage current = EconomyService.treasuryStorage();
        if (on && !(current instanceof TreasuryHutStorage))
        {
            EconomyService.setTreasuryStorage(new TreasuryHutStorage(current));
        }
        else if (!on && current instanceof TreasuryHutStorage t)
        {
            EconomyService.setTreasuryStorage(t.fallback());
        }
    }

    // ------------------------------------------------------------------------------------------------ rules

    /** The capital huts standing in {@code colony}, by hut id, leaving out the building at {@code except}. */
    public static Set<String> existing(final IColony colony, final BlockPos except)
    {
        final Set<String> out = new HashSet<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            final String hut = CapitalHutBuildings.hutOf(b.getBuildingType());
            if (hut != null && (except == null || !b.getPosition().equals(except)))
            {
                out.add(hut);
            }
        }
        return out;
    }

    /** The refusal for placing {@code hut} at {@code pos} by {@code player} (server side). */
    public static CapitalHuts.Refusal placeRefusal(final String hut, final Level level, final BlockPos pos, final Player player)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return CapitalHuts.Refusal.DISABLED;
        }
        final IColony colony = IColonyManager.getInstance().getIColony(level, pos);
        if (colony == null)
        {
            return CapitalHuts.Refusal.NOT_SETTLEMENT;
        }
        return CapitalHuts.check(svc.state(), CapitalHuts.enabled, colony.getDimension().location().toString(), colony.getID(),
            player == null ? null : player.getStringUUID(), hut, existing(colony, pos));
    }

    /** {@code canPlaceAt}: true when the hut may go there; otherwise the player is told why. Client side: true (the server decides). */
    public static boolean mayPlace(final String hut, final BlockPos pos, final Player player)
    {
        if (player == null || player.level().isClientSide())
        {
            return true;
        }
        final CapitalHuts.Refusal r = placeRefusal(hut, player.level(), pos, player);
        if (r == CapitalHuts.Refusal.OK)
        {
            return true;
        }
        player.sendSystemMessage(Component.translatable(r.key()).withStyle(ChatFormatting.RED));
        return false;
    }

    /** {@code requestUpgrade}: true when the colony is its player faction's capital and the huts are on; else the player is told. */
    public static boolean mayUpgrade(final IColony colony, final Player player)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final CapitalHuts.Refusal r = svc == null || colony == null ? CapitalHuts.Refusal.DISABLED
            : CapitalHuts.standing(svc.state(), CapitalHuts.enabled, colony.getDimension().location().toString(), colony.getID());
        if (r == CapitalHuts.Refusal.OK)
        {
            return true;
        }
        if (player != null)
        {
            player.sendSystemMessage(Component.translatable("colonynations.capital.upgrade_refused", Component.translatable(r.key()))
                .withStyle(ChatFormatting.RED));
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ events

    static void onBuildingAdded(final IColony colony, final IBuilding building)
    {
        if (colony == null || building == null || colony.getWorld() == null || colony.getWorld().isClientSide()
            || CapitalHutBuildings.hutOf(building.getBuildingType()) == null)
        {
            return;
        }
        NationsService.current().ifPresent(svc -> PENDING.add(new Pending(colony.getDimension(), colony.getID(),
            building.getPosition().immutable(), svc.ticks() + 1)));
    }

    // ------------------------------------------------------------------------------------------------ tick

    /** Each server tick from {@code NationsService.tick}, after the settings were applied. */
    static void tick(final NationsService svc)
    {
        if (!PENDING.isEmpty())
        {
            final long now = svc.ticks();
            final List<Pending> due = new ArrayList<>();
            for (final Iterator<Pending> it = PENDING.iterator(); it.hasNext(); )
            {
                final Pending p = it.next();
                if (p.due() <= now)
                {
                    it.remove();
                    due.add(p);
                }
            }
            for (final Pending p : due)
            {
                check(svc, p);
            }
        }
        if (svc.ticks() % SYNC_TICKS == 0)
        {
            sync(svc);
        }
        if (preview != null)
        {
            previewTick(svc);
        }
        // Phase 4 part 2: the Luxury Workshop's happiness modifier, once a minute.
        CapitalHutDay.tick(svc);
        // Phase 5 part 2: core huts admitted or taken down one tick after they entered a colony.
        CoreHutKeeper.tick(svc);
        // Design 15.26: an AI faction's leader is a citizen of its capital, in the Palace and the leader seat.
        CapitalLeaderKeeper.tick(svc);
    }

    // ------------------------------------------------------------------------------------------------ preview

    /**
     * {@code /colonynations capital preview} (design 10.4, op 2, for Scott's review of the packs, Q-C8): pastes one
     * generated blueprint with its primary block (the hut) at {@code anchor}, unrotated, through Structurize's creative
     * paste (fancy placement, so {@code structurize:blocksubstitution} keeps the ground). Inside a colony the hut registers
     * like any creative paste, and the take-down net applies; outside a colony it is a plain structure. False while
     * another preview waits.
     */
    public static boolean preview(final CommandSourceStack source, final ServerLevel level, final BlockPos anchor, final String pack,
                                  final String path, final long now)
    {
        if (preview != null)
        {
            return false;
        }
        preview = new Preview(source, level, anchor.immutable(), pack, path, StructurePacks.getBlueprintFuture(pack, path, level.registryAccess()), now);
        return true;
    }

    private static void previewTick(final NationsService svc)
    {
        final Preview p = preview;
        if (!p.future().isDone())
        {
            if (svc.ticks() - p.started() > PREVIEW_TIMEOUT)
            {
                preview = null;
                p.source().sendFailure(Component.translatable("colonynations.command.capital.preview_missing", p.pack(), p.path()));
            }
            return;
        }
        preview = null;
        final Blueprint bp = p.future().getNow(null);
        if (bp == null)
        {
            p.source().sendFailure(Component.translatable("colonynations.command.capital.preview_missing", p.pack(), p.path()));
            return;
        }
        bp.setRotationMirror(RotationMirror.NONE, p.level());
        final CreativeStructureHandler handler = new CreativeStructureHandler(p.level(), p.anchor(), bp, RotationMirror.NONE, true);
        Manager.addToQueue(new PlaceStructureOperation(new StructurePlacer(handler), null));
        p.source().sendSuccess(() -> Component.translatable("colonynations.command.capital.preview_pasted", p.path(), p.pack(),
            p.anchor().toShortString(), bp.getSizeX() + " x " + bp.getSizeY() + " x " + bp.getSizeZ()), true);
        ColonyNations.LOGGER.info("[colonynations] capital preview {} | {} pasted at {}", p.pack(), p.path(), p.anchor().toShortString());
    }

    private static void check(final NationsService svc, final Pending p)
    {
        if (!CapitalHuts.enabled)
        {
            return;
        }
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(p.colonyId(), p.dim());
        if (colony == null)
        {
            return;
        }
        final IBuilding b = colony.getServerBuildingManager().getBuilding(p.pos());
        final String hut = b == null ? null : CapitalHutBuildings.hutOf(b.getBuildingType());
        if (hut == null)
        {
            return;
        }
        // Design 15.25: an AI faction's capital keeps the huts its kit placed.
        CapitalHuts.Refusal r = CapitalHuts.standing(svc.state(), true, colony.getDimension().location().toString(), colony.getID(), true);
        if (r == CapitalHuts.Refusal.OK && existing(colony, p.pos()).contains(hut))
        {
            r = CapitalHuts.Refusal.DUPLICATE;
        }
        if (r != CapitalHuts.Refusal.OK && r != CapitalHuts.Refusal.DISABLED)
        {
            takeDown(colony, b, Component.translatable(r.key()), r.name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /**
     * Destroy, remove the block, give back a fresh hut item (Outposts design 5.3); the nearest member is told why
     * ({@code reason}). Also the core buildings' net ({@link CoreHutKeeper}).
     */
    static void takeDown(final IColony colony, final IBuilding b, final Component reason, final String logReason)
    {
        final Block block = b.getBuildingType() == null ? null : b.getBuildingType().getBuildingBlock();
        final BlockPos pos = b.getPosition().immutable();
        final Level level = colony.getWorld();
        b.destroy();
        if (block != null && level.getBlockState(pos).is(block))
        {
            level.removeBlock(pos, false);
        }
        takenDown++;
        ServerPlayer to = null;
        if (level instanceof ServerLevel sl)
        {
            double best = (double) REFUND_RANGE * REFUND_RANGE;
            for (final ServerPlayer pl : sl.players())
            {
                final double d = pl.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (d <= best && colony.getPermissions().isColonyMember(pl))
                {
                    best = d;
                    to = pl;
                }
            }
        }
        if (block != null)
        {
            final ItemStack stack = new ItemStack(block);
            if (to != null)
            {
                to.getInventory().add(stack);
                if (!stack.isEmpty())
                {
                    to.drop(stack, false);
                }
                to.inventoryMenu.broadcastChanges();
            }
            else
            {
                level.addFreshEntity(new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack));
            }
        }
        final Component what = block == null ? Component.literal(String.valueOf(b.getBuildingType())) : block.getName();
        if (to != null)
        {
            to.sendSystemMessage(Component.translatable("colonynations.capital.place.taken_down", what, reason)
                .withStyle(ChatFormatting.RED));
        }
        ColonyNations.LOGGER.info("[colonynations] capital hut {} at {} in colony {} taken down ({}), item {}",
            b.getBuildingType() == null ? "?" : b.getBuildingType().getRegistryName(), pos.toShortString(), colony.getID(),
            logReason, to == null ? "dropped" : "given to " + to.getGameProfile().getName());
    }

    // ------------------------------------------------------------------------------------------------ client sync

    /** "dimension|colonyId" of the capital colony of {@code uuid}'s player faction, "|-1" for none. */
    public static String capitalColony(final WorldState state, final String uuid)
    {
        if (!CapitalHuts.enabled)
        {
            return "|-1";
        }
        final Nation n = Factions.factionOf(state, uuid);
        if (n == null || n.isAi() || n.ended())
        {
            return "|-1";
        }
        final Settlement s = state.settlement(n.capital);
        return s == null || s.colonyId < 0 || s.dimension == null ? "|-1" : s.dimension + "|" + s.colonyId;
    }

    private static void sync(final NationsService svc)
    {
        final Set<String> online = new HashSet<>();
        for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = p.getStringUUID();
            online.add(uuid);
            if (!NetworkRegistry.hasChannel(p.connection, CapitalHutPayload.TYPE.id()))
            {
                continue;
            }
            final String key = capitalColony(svc.state(), uuid);
            if (!key.equals(SENT.get(uuid)))
            {
                SENT.put(uuid, key);
                final int bar = key.lastIndexOf('|');
                PacketDistributor.sendToPlayer(p, new CapitalHutPayload(key.substring(0, bar), Integer.parseInt(key.substring(bar + 1))));
            }
        }
        SENT.keySet().retainAll(online);
    }
}
