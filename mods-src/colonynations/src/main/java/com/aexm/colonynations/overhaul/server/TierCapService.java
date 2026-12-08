package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostColonies;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.outpost.HutCap;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.border.OverhaulRecord;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.tier.SiteTiers;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.minecolonies.api.eventbus.EventBus;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingRemovedModEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Site tiers' hut caps on the server (spec 10 Phase 3 part 1; docs/overhaul/design.md 3.1 and 3.3). The rules are pure
 * ({@link SiteTiers}, Outposts' {@link HutCap}); this class reads MineColonies' buildings and ranks and does what they
 * say, the way Outposts holds an outpost to its cap ({@code core/OutpostColonies}, ground truth item 3):
 * <ul>
 *   <li>Which settlements: REAL settlements of a player's faction whose site tier has a cap ({@link SiteTiers#capNow}:
 *       minor settlements, 15 counted huts; never the faction's capital, a province capital or an outpost). AI towns are
 *       capped in the build planner ({@code BuildPlanner.siteCap}), so their pasted huts are never taken down here.</li>
 *   <li>Permission: at the cap every rank with MineColonies' {@code PLACE_HUTS} has it switched off and remembered
 *       ({@code OverhaulRecord.placeHutsOff}); below the cap, with the cap gone, tiers off or regions off, exactly the
 *       remembered ranks get it back (Officer is not switched on, unlike outposts: a player's colony keeps its own
 *       settings). Counted after each {@code BuildingAddedModEvent} / {@code BuildingRemovedModEvent}, at server start
 *       and once a minute.</li>
 *   <li>Safety net: one tick after a counted hut entered such a settlement with the count above the cap, it is taken
 *       down ({@code IBuilding#destroy()}, the block removed) and a fresh hut item goes to the nearest member within
 *       {@value #REFUND_RANGE} blocks, else drops at the hut (config {@code overhaul.tiers.undoExtraHuts}). One tick,
 *       because undoing inside the event loses the item (Outposts ground truth section 2). A town already over the cap
 *       keeps its huts: only a new one is taken down.</li>
 * </ul>
 * Subscribed to MineColonies' own event bus from the module's common setup ({@link #registerHooks}), so the shared hook
 * class is not edited.
 */
public final class TierCapService
{
    /** Ticks between counts of every capped settlement. */
    static final int RECOUNT_TICKS = 1200;
    /** Blocks within which the nearest member gets a refunded hut item. */
    static final int REFUND_RANGE = 64;

    private record PendingHut(ResourceKey<Level> dim, int colonyId, BlockPos pos, long due)
    {
    }

    private record ColonyKey(ResourceKey<Level> dim, int colonyId)
    {
    }

    private static final List<PendingHut> HUTS = new ArrayList<>();
    private static final Set<ColonyKey> RECOUNT = new LinkedHashSet<>();
    private static boolean counted;
    private static boolean hooked;
    private static boolean released;
    private static int undone;

    private TierCapService()
    {
    }

    /** Once, from the module's common setup. */
    public static void registerHooks()
    {
        if (hooked)
        {
            return;
        }
        hooked = true;
        final EventBus bus = IMinecoloniesAPI.getInstance().getEventBus();
        bus.subscribe(BuildingAddedModEvent.class, e -> guarded("site tier hut added", () -> onBuildingAdded(e.getColony(), e.getBuilding())));
        bus.subscribe(BuildingRemovedModEvent.class, e -> guarded("site tier hut removed", () -> onBuildingRemoved(e.getColony())));
    }

    /** Server stop. */
    static void clear()
    {
        HUTS.clear();
        RECOUNT.clear();
        counted = false;
        released = false;
        undone = 0;
        com.aexm.colonynations.overhaul.tier.CapitalWalls.enabled = true;
        com.aexm.colonynations.overhaul.tier.CapitalWalls.planBudget = -1;
        com.aexm.colonynations.faction.Factions.preferredCapital = null;
    }

    /** Huts taken down since the server started (GameTest). */
    public static int undoneCount()
    {
        return undone;
    }

    // ------------------------------------------------------------------------------------------------ which settlements

    /** The settlement of a colony that this service holds to a cap, with its cap; null when none applies. */
    private record Capped(Settlement settlement, int cap)
    {
    }

    /** The cap of {@code s} for this service: a REAL settlement of a player's faction with a site tier cap, else -1. */
    public static int cap(final NationsService svc, final Settlement s)
    {
        if (s == null || s.state != SettlementState.REAL || s.nation == null || Outposts.isOutpost(s))
        {
            return -1;
        }
        final Nation n = svc.state().nation(s.nation);
        if (n == null || n.isAi())
        {
            return -1;
        }
        return SiteTiers.capNow(svc.content(), svc.state(), s);
    }

    private static Capped capped(final NationsService svc, final IColony colony)
    {
        if (colony == null)
        {
            return null;
        }
        final Settlement s = PlayerNations.find(svc.state(), colony.getDimension().location().toString(), colony.getID());
        if (s == null)
        {
            return null;
        }
        return new Capped(s, cap(svc, s));
    }

    /** Counted huts of a settlement as players see them: its colony's when REAL and loaded, else its simulated list. */
    public static int huts(final Settlement s)
    {
        if (s != null && s.state == SettlementState.REAL)
        {
            final IColony colony = RealColonies.colony(s);
            if (colony != null)
            {
                return OutpostColonies.countedHuts(colony);
            }
        }
        return s == null ? 0 : Outposts.countedHuts(s);
    }

    // ------------------------------------------------------------------------------------------------ events

    static void onBuildingAdded(final IColony colony, final IBuilding building)
    {
        if (colony == null || building == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            final Capped c = capped(svc, colony);
            if (c != null && (c.cap() >= 0 || remembered(svc.state(), c.settlement().id)))
            {
                HUTS.add(new PendingHut(colony.getDimension(), colony.getID(), building.getPosition().immutable(), svc.ticks() + 1));
            }
        });
    }

    static void onBuildingRemoved(final IColony colony)
    {
        if (colony == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            final Capped c = capped(svc, colony);
            if (c != null && (c.cap() >= 0 || remembered(svc.state(), c.settlement().id)))
            {
                RECOUNT.add(new ColonyKey(colony.getDimension(), colony.getID()));
            }
        });
    }

    private static boolean remembered(final WorldState state, final String id)
    {
        final OverhaulRecord r = state.overhaul;
        return r != null && r.placeHutsOff.containsKey(id);
    }

    // ------------------------------------------------------------------------------------------------ tick

    /** Each server tick while regions are on ({@code RegionService.tick}), after the stores were published. */
    static void tick(final NationsService svc)
    {
        SiteTiers.settings = OverhaulConfig.tierSettings();
        com.aexm.colonynations.overhaul.tier.CapitalWalls.enabled = OverhaulConfig.capitalWalls();
        com.aexm.colonynations.overhaul.tier.CapitalWalls.planBudget = 1;
        // Design 3.4: a lost faction capital passes preferably to a held province capital (08's order otherwise).
        com.aexm.colonynations.faction.Factions.preferredCapital = SiteTiers::provinceCapital;
        released = false;
        final long now = svc.ticks();
        if (!counted || now % RECOUNT_TICKS == 0)
        {
            counted = true; // server start, then once a minute
            recountAll(svc);
        }
        if (!HUTS.isEmpty())
        {
            final List<PendingHut> due = new ArrayList<>();
            for (final Iterator<PendingHut> it = HUTS.iterator(); it.hasNext(); )
            {
                final PendingHut h = it.next();
                if (h.due() <= now)
                {
                    it.remove();
                    due.add(h);
                }
            }
            // Newest first, as outposts do: the newest hut is the one taken down.
            for (int i = due.size() - 1; i >= 0; i--)
            {
                hut(svc, due.get(i));
            }
        }
        if (!RECOUNT.isEmpty())
        {
            final List<ColonyKey> keys = new ArrayList<>(RECOUNT);
            RECOUNT.clear();
            for (final ColonyKey k : keys)
            {
                final IColony colony = IColonyManager.getInstance().getColonyByDimension(k.colonyId(), k.dim());
                final Capped c = capped(svc, colony);
                if (c != null)
                {
                    apply(svc, c.settlement(), colony, c.cap(), true);
                }
            }
        }
    }

    /**
     * Regions off (or the module off): the caps stop, so every remembered {@code PLACE_HUTS} is given back once (the
     * uninstall path: switch {@code overhaul.tiers.enabled} or {@code overhaul.regions} off and load the world once).
     */
    static void off(final NationsService svc)
    {
        SiteTiers.settings = new SiteTiers.Settings(false, OverhaulConfig.tierSettings().playerCaps());
        com.aexm.colonynations.faction.Factions.preferredCapital = null;
        if (released)
        {
            return;
        }
        released = true;
        counted = false;
        HUTS.clear();
        RECOUNT.clear();
        final OverhaulRecord r = svc.state().overhaul;
        if (r == null || r.placeHutsOff.isEmpty())
        {
            return;
        }
        for (final String id : List.copyOf(r.placeHutsOff.keySet()))
        {
            final Settlement s = svc.state().settlement(id);
            final IColony colony = s == null ? null : RealColonies.colony(s);
            if (colony != null)
            {
                apply(svc, s, colony, -1, false);
            }
            else if (s == null || s.state == SettlementState.RUIN)
            {
                r.placeHutsOff.remove(id);
                svc.markDirty();
            }
        }
    }

    /** Counts every capped settlement and every one with remembered ranks, and sets their permissions. */
    static void recountAll(final NationsService svc)
    {
        final OverhaulRecord r = svc.state().overhaul;
        for (final Settlement s : List.copyOf(svc.state().settlements.values()))
        {
            final int cap = cap(svc, s);
            if (cap < 0 && (r == null || !r.placeHutsOff.containsKey(s.id)))
            {
                continue;
            }
            final IColony colony = RealColonies.colony(s);
            if (colony != null)
            {
                apply(svc, s, colony, cap, false);
            }
        }
        if (r != null)
        {
            // A settlement that is gone or a ruin keeps no remembered ranks.
            final boolean dropped = r.placeHutsOff.keySet().removeIf(id -> {
                final Settlement s = svc.state().settlement(id);
                return s == null || s.state == SettlementState.RUIN;
            });
            if (dropped)
            {
                svc.markDirty();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ the rules

    private static void hut(final NationsService svc, final PendingHut h)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(h.colonyId(), h.dim());
        final Capped c = capped(svc, colony);
        if (c == null)
        {
            return;
        }
        final IBuilding b = colony.getServerBuildingManager().getBuilding(h.pos());
        if (b != null && c.cap() >= 0 && OverhaulConfig.tierUndo())
        {
            final Outposts.Hut hut = hut(b);
            final int n = OutpostColonies.countedHuts(colony);
            if (Outposts.counts(hut.type(), hut.child()) && SiteTiers.overCap(n, c.cap()))
            {
                undo(svc, c.settlement(), colony, b, n, c.cap());
            }
        }
        apply(svc, c.settlement(), colony, c.cap(), true);
    }

    private static Outposts.Hut hut(final IBuilding b)
    {
        return new Outposts.Hut(b.getBuildingType() == null ? null : b.getBuildingType().getRegistryName().getPath(), b.hasParent());
    }

    /**
     * Counts the huts and sets {@code PLACE_HUTS}: off for every rank that has it at the cap, the remembered ranks back
     * below it ({@code cap} -1: all remembered ranks back). Members are told when the settlement reaches or leaves its cap.
     */
    static void apply(final NationsService svc, final Settlement s, final IColony colony, final int cap, final boolean announce)
    {
        final OverhaulRecord r = svc.state().overhaul;
        if (r == null)
        {
            return;
        }
        final List<Integer> remembered = r.placeHutsOff.getOrDefault(s.id, List.of());
        if (cap < 0 && remembered.isEmpty())
        {
            return;
        }
        final int n = OutpostColonies.countedHuts(colony);
        final IPermissions p = colony.getPermissions();
        final List<HutCap.RankState> ranks = new ArrayList<>();
        for (final Rank rank : p.getRanks().values())
        {
            ranks.add(new HutCap.RankState(rank.getId(), p.hasPermission(rank, Action.PLACE_HUTS)));
        }
        final HutCap.Plan plan = HutCap.permissions(cap >= 0, SiteTiers.full(n, cap), ranks, remembered, -1);
        for (final int id : plan.switchOff())
        {
            final Rank rank = p.getRanks().get(id);
            if (rank != null)
            {
                p.setPermission(rank, Action.PLACE_HUTS, false);
            }
        }
        for (final int id : plan.switchOn())
        {
            final Rank rank = p.getRanks().get(id);
            if (rank != null)
            {
                p.setPermission(rank, Action.PLACE_HUTS, true);
            }
        }
        final boolean rememberedChanged = !remembered.equals(plan.remembered());
        if (plan.remembered().isEmpty())
        {
            r.placeHutsOff.remove(s.id);
        }
        else
        {
            r.placeHutsOff.put(s.id, new ArrayList<>(plan.remembered()));
        }
        if (plan.changes() || rememberedChanged)
        {
            svc.markDirty();
        }
        if (plan.changes())
        {
            ColonyNations.LOGGER.info("[colonynations] overhaul: {} holds {} of {} huts ({}), place huts off for ranks {}, on for {}", s.name, n,
                cap, tierId(svc, s), plan.switchOff(), plan.switchOn());
            if (announce || !plan.switchOff().isEmpty())
            {
                final Component tier = tierName(svc, s);
                tellMembers(colony, !plan.switchOff().isEmpty()
                    ? Component.translatable("colonynations.overhaul.tier.full", s.name, tier, String.valueOf(n), String.valueOf(cap))
                    : cap >= 0
                        ? Component.translatable("colonynations.overhaul.tier.open", s.name, tier, String.valueOf(n), String.valueOf(cap))
                        : Component.translatable("colonynations.overhaul.tier.lifted", s.name));
            }
        }
    }

    private static String tierId(final NationsService svc, final Settlement s)
    {
        final SiteTiers.Tier t = SiteTiers.tierNow(svc.state(), s);
        return t == null ? "none" : t.id();
    }

    /** The tier's lang name ({@code colonynations.overhaul.tier.<id>}). */
    public static Component tierName(final NationsService svc, final Settlement s)
    {
        final SiteTiers.Tier t = SiteTiers.tierNow(svc.state(), s);
        return t == null ? Component.translatable("colonynations.overhaul.tier.none") : Component.translatable("colonynations.overhaul.tier." + t.id());
    }

    /** Design 3.3: destroy, remove the block, give back a fresh hut item (as Outposts' undo). */
    private static void undo(final NationsService svc, final Settlement s, final IColony colony, final IBuilding b, final int n, final int cap)
    {
        final Block block = b.getBuildingType() == null ? null : b.getBuildingType().getBuildingBlock();
        final BlockPos pos = b.getPosition().immutable();
        final Level level = colony.getWorld();
        final String type = hut(b).type();
        b.destroy();
        if (block != null && level.getBlockState(pos).is(block))
        {
            level.removeBlock(pos, false);
        }
        undone++;
        final Component what = block == null ? Component.literal(String.valueOf(type)) : block.getName();
        ServerPlayer to = null;
        if (level instanceof ServerLevel sl)
        {
            double best = (double) REFUND_RANGE * REFUND_RANGE;
            for (final ServerPlayer p : sl.players())
            {
                final double d = p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (d <= best && colony.getPermissions().isColonyMember(p))
                {
                    best = d;
                    to = p;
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
        final Component line = Component.translatable("colonynations.overhaul.tier.undo", s.name, tierName(svc, s), String.valueOf(n - 1),
            String.valueOf(cap), what);
        if (to != null)
        {
            to.sendSystemMessage(line);
        }
        ColonyNations.LOGGER.info("[colonynations] overhaul: {} ({}) took down {} at {}: {} of {} huts, item {}", s.name, tierId(svc, s), type,
            pos.toShortString(), n - 1, cap, to == null ? "dropped" : "given to " + to.getGameProfile().getName());
    }

    private static void tellMembers(final IColony colony, final Component line)
    {
        if (!(colony.getWorld() instanceof ServerLevel sl))
        {
            return;
        }
        for (final ServerPlayer p : sl.getServer().getPlayerList().getPlayers())
        {
            if (colony.getPermissions().isColonyMember(p))
            {
                p.sendSystemMessage(line);
            }
        }
    }

    private static void guarded(final String what, final Runnable r)
    {
        try
        {
            r.run();
        }
        catch (final RuntimeException ex)
        {
            ColonyNations.LOGGER.error("[colonynations] {} handler failed", what, ex);
        }
    }
}
