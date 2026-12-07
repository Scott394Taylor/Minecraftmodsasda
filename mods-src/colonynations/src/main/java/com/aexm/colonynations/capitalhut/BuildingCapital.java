package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Tuple;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * One capital-only hut's building (Capitals Phase 4, design 6.1): max level 5, schematic {@code cn_<hut>} (blueprints
 * {@code cn_<hut>1..5} in each form's folder of the three packs "Colony Nations Capitals: <Theme>"; upgrades follow the
 * pack and path the hut was placed from, as for every MineColonies hut). Upgrades are refused outside the capital
 * (design 6.3; {@code AbstractBuilding#requestUpgrade}, MineColonies 1.1.1420
 * {@code core/colony/buildings/AbstractBuilding.java:791}). Effects come in Phase 4 part 2.
 * <p>
 * Phase 4 part 3 (design 15.12, D-C54): the Treasury keeps every emerald in its racks. A courier's pickup takes from a
 * building only what {@code buildingRequiresCertainAmountOfItem} does not keep ({@code EntityAIWorkDeliveryman.java:244},
 * {@code AbstractBuilding.java:1053-1096}), and the kept amounts come from {@code getRequiredItemsAndAmount}
 * ({@code AbstractBuilding.java:1105}), so the faction's treasury never travels to the warehouse on its own.
 */
public class BuildingCapital extends AbstractBuilding
{
    private final String hut;

    public BuildingCapital(@NotNull final IColony colony, final BlockPos pos, final String hut)
    {
        super(colony, pos);
        this.hut = hut;
    }

    /** The capital hut id ({@link CapitalHuts#HUTS}). */
    public String hut()
    {
        return hut;
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return CapitalHuts.type(hut);
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return CapitalHuts.MAX_LEVEL;
    }

    /** Emeralds a Treasury keeps against pickups: more than its racks can hold. */
    static final int TREASURY_KEEP = 1_000_000;

    @Override
    public Map<Predicate<ItemStack>, Tuple<Integer, Boolean>> getRequiredItemsAndAmount()
    {
        final Map<Predicate<ItemStack>, Tuple<Integer, Boolean>> keep = super.getRequiredItemsAndAmount();
        if (!CapitalHuts.TREASURY.equals(hut))
        {
            return keep;
        }
        final Map<Predicate<ItemStack>, Tuple<Integer, Boolean>> out = new HashMap<>(keep);
        // false: kept in the building, not in the treasurer's own inventory (AbstractBuilding.java:1057-1060)
        out.put(stack -> stack.is(Items.EMERALD), new Tuple<>(TREASURY_KEEP, false));
        return out;
    }

    @Override
    public void requestUpgrade(final Player player, final BlockPos builder)
    {
        if (CapitalHutKeeper.mayUpgrade(getColony(), player))
        {
            super.requestUpgrade(player, builder);
        }
    }
}
