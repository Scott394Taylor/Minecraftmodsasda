package com.aexm.colonynations.core;

import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capitalhut.BuildingCapital;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Capitals Phase 4 part 3 (docs/capitals/design.md 6.4 and 15.12, D-C54): a player faction's emeralds live in its
 * capital's Treasury hut once one is built. The Emerald Economy's {@link TreasuryStorage} (its design 2.5) counts and
 * takes them there: the emeralds in the racks the Treasury registered, never the hut block's own inventory (R-C13: the
 * hut block's inventory is lost if the addon is removed, racks keep theirs). A capital without a built Treasury (none, or
 * placed but at level 0) keeps the storage it had before, the Warehouse ({@link WarehouseTreasury}).
 * <p>
 * Set at server start by {@code CapitalService} while capital huts are on, wrapping whatever storage was set. Counting
 * never loads a chunk ({@link WarehouseTreasury#countAt}); taking is a player action and may.
 */
public final class TreasuryHutStorage implements TreasuryStorage
{
    public static final String ID = "treasury_hut";

    private final TreasuryStorage fallback;

    public TreasuryHutStorage(final TreasuryStorage fallback)
    {
        this.fallback = fallback == null || fallback instanceof TreasuryHutStorage ? new WarehouseTreasury() : fallback;
    }

    /** The storage used where a capital has no built Treasury. */
    public TreasuryStorage fallback()
    {
        return fallback;
    }

    @Override
    public String id()
    {
        return ID;
    }

    @Override
    public int count(final ServerLevel level, final IColony colony)
    {
        final Set<BlockPos> racks = racks(colony);
        return racks == null ? fallback.count(level, colony) : WarehouseTreasury.countAt(level, racks);
    }

    @Override
    public int take(final ServerLevel level, final IColony colony, final int amount)
    {
        final Set<BlockPos> racks = racks(colony);
        if (racks == null)
        {
            return fallback.take(level, colony, amount);
        }
        final WarehouseStore store = amount <= 0 || level == null ? null : WarehouseStore.of(level, racks);
        return store == null ? 0 : WarehouseStore.total(store.extract(new ItemStack(Items.EMERALD), amount));
    }

    /**
     * The rack positions of the colony's built Treasury (its registered containers without the hut block itself), or null
     * when the colony has no Treasury at level 1 or more. A built Treasury with no rack registered gives an empty set: its
     * treasury is then 0, which the Government page shows (design 15.12).
     */
    public static Set<BlockPos> racks(final IColony colony)
    {
        final IBuilding b = treasury(colony);
        if (b == null)
        {
            return null;
        }
        final Set<BlockPos> out = new LinkedHashSet<>(b.getContainers());
        out.remove(b.getPosition());
        return out;
    }

    /** The colony's Treasury hut at level 1 or more, or null. */
    public static IBuilding treasury(final IColony colony)
    {
        if (colony == null)
        {
            return null;
        }
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b instanceof BuildingCapital c && CapitalHuts.TREASURY.equals(c.hut()) && b.getBuildingLevel() >= 1)
            {
                return b;
            }
        }
        return null;
    }
}
