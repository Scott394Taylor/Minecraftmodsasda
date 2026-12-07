package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.CoreBuildings;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.capitalhut.CoreHutBuildings;
import com.aexm.colonynations.capitalhut.CoreHutModules;
import com.aexm.colonynations.clergy.ClergyModules;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * The 15 core buildings as players' huts in the world (Capitals Phase 5 part 2, docs/capitals/design.md 7.1, 7.5 and
 * 15.14). Rules are pure in {@link CoreHuts}; this class reads the colony and talks to players:
 * <ul>
 *   <li>Placement: {@code canPlaceAt} of every core hut block asks {@link #mayPlace} (capital, unlock, one of each, a free
 *   slot not cooling down, the module).</li>
 *   <li>Binding and the take-down net: one tick after a core hut's building entered a colony
 *   ({@code BuildingAddedModEvent}) it is admitted again without the player (creative placements skip
 *   {@code canPlaceAt}); admitted, it takes the lowest open slot ({@link CoreHuts#bind}); refused, it is taken down and
 *   the hut item given back, as the capital huts' net does.</li>
 *   <li>Removal ({@code BuildingRemovedModEvent}, MineColonies 1.1.1420
 *   {@code core/colony/managers/RegisteredStructureManager.java:672}): the slot shuts for the cooldown and the
 *   replacement cost is owed (design 7.5, {@link CoreHuts#removed}).</li>
 *   <li>Dawn sync before the core day ({@link CoreBuildingKeeper#day}): level and workers from each bound hut, fees for
 *   levels reached as dues, a bound hut that is gone is removed.</li>
 * </ul>
 */
public final class CoreHutKeeper
{
    private static final List<Pending> PENDING = new ArrayList<>();

    private record Pending(ResourceKey<Level> dim, int colonyId, BlockPos pos, long due)
    {
    }

    private CoreHutKeeper()
    {
    }

    static void clear()
    {
        PENDING.clear();
    }

    private static String dim(final IColony colony)
    {
        return colony.getDimension().location().toString();
    }

    // ------------------------------------------------------------------------------------------------ rules

    /** The refusal for {@code player} placing {@code core} at {@code pos} (server side). */
    public static CoreBuildings.Check placeCheck(final String core, final Level level, final BlockPos pos, final Player player)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return CoreBuildings.Check.DISABLED;
        }
        final IColony colony = IColonyManager.getInstance().getIColony(level, pos);
        if (colony == null)
        {
            return CoreBuildings.Check.NOT_CAPITAL;
        }
        return CoreHuts.place(svc.state(), svc.content(), dim(colony), colony.getID(), player == null ? null : player.getStringUUID(), core,
            svc.state().day, CoreBuildingKeeper.modulesOff());
    }

    /** {@code canPlaceAt}: true when the hut may go there; otherwise the player is told why. Client side: true (the server decides). */
    public static boolean mayPlace(final String core, final BlockPos pos, final Player player)
    {
        if (player == null || player.level().isClientSide())
        {
            return true;
        }
        final CoreBuildings.Check r = placeCheck(core, player.level(), pos, player);
        if (r == CoreBuildings.Check.OK)
        {
            return true;
        }
        player.sendSystemMessage(Component.translatable(r.key()).withStyle(ChatFormatting.RED));
        return false;
    }

    /** {@code requestUpgrade}: true while the colony is its player faction's capital and the government unlocks the type. */
    public static boolean mayUpgrade(final IColony colony, final String core, final Player player)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final CoreBuildings.Check r = svc == null || colony == null ? CoreBuildings.Check.DISABLED
            : CoreHuts.standing(svc.state(), svc.content(), dim(colony), colony.getID(), core);
        if (r == CoreBuildings.Check.OK)
        {
            return true;
        }
        if (player != null)
        {
            player.sendSystemMessage(Component.translatable("colonynations.core.upgrade_refused", Component.translatable(r.key()))
                .withStyle(ChatFormatting.RED));
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ events

    static void onBuildingAdded(final IColony colony, final IBuilding building)
    {
        if (colony == null || building == null || colony.getWorld() == null || colony.getWorld().isClientSide()
            || CoreHutBuildings.coreOf(building.getBuildingType()) == null)
        {
            return;
        }
        NationsService.current().ifPresent(svc -> PENDING.add(new Pending(colony.getDimension(), colony.getID(),
            building.getPosition().immutable(), svc.ticks() + 1)));
    }

    static void onBuildingRemoved(final IColony colony, final IBuilding building)
    {
        if (colony == null || building == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        final String core = CoreHutBuildings.coreOf(building.getBuildingType());
        if (core == null)
        {
            return;
        }
        NationsService.current().ifPresent(svc -> {
            final WorldState state = svc.state();
            final Settlement s = com.aexm.colonynations.nation.PlayerNations.find(state, dim(colony), colony.getID());
            final Nation n = s == null || s.nation == null ? null : state.nations.get(s.nation);
            final CapitalRecord rec = n == null ? null : state.capitals.get(n.id);
            final CapitalRecord.Core c = CoreHuts.at(rec, s == null ? null : s.id, core, building.getPosition().asLong());
            if (c != null)
            {
                gone(svc, n, rec, c);
                svc.markDirty();
            }
        });
    }

    /** A bound hut is gone: slot, cooldown and cost (design 7.5), members told, logged. */
    private static void gone(final NationsService svc, final Nation n, final CapitalRecord rec, final CapitalRecord.Core c)
    {
        final long day = svc.state().day;
        final boolean built = c.level > 0;
        final double cost = CoreHuts.removed(svc.state(), n, rec, c, day, EconomySettings.get().enabled());
        final Component name = Component.translatable("colonynations.core." + c.type);
        tell(svc, n, built
            ? Component.translatable("colonynations.core.demolished", name, String.valueOf(day + CoreBuildings.settings.replaceCooldownDays()),
                fmt(cost))
            : Component.translatable("colonynations.core.removed_unbuilt", name));
        ColonyNations.LOGGER.info("[colonynations] core building {} of {} removed (level {}, slot {}): cost {}", c.type, n == null ? "?" : n.id,
            c.level, c.slot, fmt(cost));
    }

    // ------------------------------------------------------------------------------------------------ demolish (9.2)

    /**
     * Design 7.5 and 9.2: "Demolish" on the capital page (the Sovereign, checked and confirmed by {@link CoreViews}).
     * The hut is taken down as the capital huts' net does (building removed, hut block gone, the hut item to the nearest
     * member within range or dropped there; the rest of the structure stands, Rule 6); its {@code BuildingRemovedModEvent}
     * books the slot, cooldown and cost through {@link #gone}. A building with no hut (or a hut that is already gone) is
     * removed from the record directly.
     */
    static Component demolish(final NationsService svc, final ServerPlayer player, final Nation n, final int slot)
    {
        final WorldState state = svc.state();
        final CapitalRecord rec = state.capitals.get(n.id);
        final CapitalRecord.Core c = com.aexm.colonynations.capital.CoreView.inSlot(rec, n.capital, slot);
        if (c == null)
        {
            return Component.translatable("colonynations.core.demolish.empty");
        }
        final Component name = Component.translatable("colonynations.core." + c.type);
        final IColony colony = c.pos == CapitalRecord.Core.NO_POS ? null : colonyOf(state.settlement(c.settlement));
        final IBuilding b = colony == null ? null : colony.getServerBuildingManager().getBuilding(BlockPos.of(c.pos));
        if (b != null && c.type.equals(CoreHutBuildings.coreOf(b.getBuildingType())))
        {
            CapitalHutKeeper.takeDown(colony, b, Component.translatable("colonynations.core.demolish.reason"), "demolished");
        }
        if (rec.core.contains(c))
        {
            gone(svc, n, rec, c);
        }
        svc.markDirty();
        ColonyNations.LOGGER.info("[colonynations] core building {} of {} demolished from the capital page by {}", c.type, n.id,
            player == null ? "?" : player.getGameProfile().getName());
        return Component.translatable("colonynations.core.demolish.done", name);
    }

    /** The colony of a real settlement, or null (simulated, unknown or not loaded by MineColonies). */
    private static IColony colonyOf(final Settlement s)
    {
        return s == null || s.colonyId < 0 || s.dimension == null ? null
            : IColonyManager.getInstance().getColonyByDimension(s.colonyId,
                ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(s.dimension)));
    }

    // ------------------------------------------------------------------------------------------------ tick

    /** Each server tick from {@code CapitalHutKeeper.tick}. */
    static void tick(final NationsService svc)
    {
        if (PENDING.isEmpty())
        {
            return;
        }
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
            admit(svc, p);
        }
    }

    private static void admit(final NationsService svc, final Pending p)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(p.colonyId(), p.dim());
        if (colony == null)
        {
            return;
        }
        final IBuilding b = colony.getServerBuildingManager().getBuilding(p.pos());
        final String core = b == null ? null : CoreHutBuildings.coreOf(b.getBuildingType());
        if (core == null)
        {
            return;
        }
        final WorldState state = svc.state();
        final Settlement s = com.aexm.colonynations.nation.PlayerNations.find(state, dim(colony), colony.getID());
        final Nation n = s == null || s.nation == null ? null : state.nations.get(s.nation);
        if (n != null && CoreHuts.at(state.capitals.get(n.id), s.id, core, p.pos().asLong()) != null)
        {
            return;
        }
        final CoreBuildings.Check r = CoreHuts.admit(state, svc.content(), dim(colony), colony.getID(), core, state.day, CoreBuildingKeeper.modulesOff());
        if (r == CoreBuildings.Check.OK)
        {
            final CapitalRecord.Core c = CoreHuts.bind(state, dim(colony), colony.getID(), core, p.pos().asLong(), b.getBuildingLevel(), state.day);
            if (c != null)
            {
                ColonyNations.LOGGER.info("[colonynations] core building {} of {} placed at {} (slot {})", core, n == null ? "?" : n.id,
                    p.pos().toShortString(), c.slot);
                svc.markDirty();
            }
            return;
        }
        if (r != CoreBuildings.Check.DISABLED)
        {
            CapitalHutKeeper.takeDown(colony, b, Component.translatable(r.key()), r.name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    // ------------------------------------------------------------------------------------------------ dawn sync

    /**
     * Before the core day (design 7.3): every player faction's bound huts get their level and workers from the colony; a
     * level reached costs its fee as a due; a hut that is no longer there is removed (a missed event, a capital colony
     * that was deleted). Colonies MineColonies does not know are skipped (their buildings keep yesterday's values).
     */
    static void sync(final NationsService svc)
    {
        final WorldState state = svc.state();
        final boolean economy = EconomySettings.get().enabled();
        for (final Nation n : new ArrayList<>(state.nations.values()))
        {
            final CapitalRecord rec = n.isAi() ? null : state.capitals.get(n.id);
            if (rec == null || rec.core.isEmpty())
            {
                continue;
            }
            for (final CapitalRecord.Core c : new ArrayList<>(rec.core))
            {
                if (c.pos == CapitalRecord.Core.NO_POS)
                {
                    continue;
                }
                final Settlement s = state.settlement(c.settlement);
                final IColony colony = colonyOf(s);
                if (colony == null)
                {
                    if (s == null)
                    {
                        gone(svc, n, rec, c);
                    }
                    continue;
                }
                final IBuilding b = colony.getServerBuildingManager().getBuilding(BlockPos.of(c.pos));
                if (b == null || !c.type.equals(CoreHutBuildings.coreOf(b.getBuildingType())))
                {
                    gone(svc, n, rec, c);
                    continue;
                }
                final double fee = CoreHuts.sync(state, svc.content(), n, rec, c, b.getBuildingLevel(), workers(b, c.type), state.day, economy);
                if (fee > 0)
                {
                    tell(svc, n, Component.translatable("colonynations.core.fee_owed", Component.translatable("colonynations.core." + c.type),
                        String.valueOf(c.level), fmt(fee)));
                }
            }
        }
    }

    /** Citizens assigned to the hut's worker modules (the Great Temple: the Religion module's clergy module). */
    public static int workers(final IBuilding b, final String core)
    {
        int n = 0;
        if (CoreHuts.temple(core))
        {
            final WorkerBuildingModule m = b.getModule(ClergyModules.CLERGY_WORK);
            return m == null ? 0 : m.getAssignedCitizen().size();
        }
        for (final var producer : CoreHutModules.work(core))
        {
            final WorkerBuildingModule m = b.getModule(producer);
            n += m == null ? 0 : m.getAssignedCitizen().size();
        }
        return n;
    }

    private static void tell(final NationsService svc, final Nation n, final Component line)
    {
        if (n == null || svc.server() == null)
        {
            return;
        }
        for (final String uuid : n.members.keySet())
        {
            try
            {
                final ServerPlayer p = svc.server().getPlayerList().getPlayer(UUID.fromString(uuid));
                if (p != null)
                {
                    p.sendSystemMessage(line.copy().withStyle(ChatFormatting.GOLD));
                }
            }
            catch (final IllegalArgumentException ignored)
            {
                // not a player's UUID
            }
        }
    }

    private static String fmt(final double v)
    {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.2f", v);
    }
}
