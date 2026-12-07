package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.aexm.colonynations.ui.CapitalHutClient;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.AbstractColonyBlock;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * One capital-only hut block (Capitals Phase 4, design 6.3). Same base class as every MineColonies hut; the block-entity
 * type is Colony Nations' own, as for the temple. Placement: {@link #canPlaceAt} is MineColonies' own per-hut check
 * (the Town Hall's and the Tavern's one-of-a-kind rules use it), reached from the build tool's survival placement, the
 * build tool's paste ({@code AbstractBlockHut#setup} -> {@code canPaste}), a right-click placement and a reactivation
 * (MineColonies 1.1.1420: {@code core/placementhandlers/main/SurvivalHandler.java:145},
 * {@code api/blocks/AbstractBlockHut.java:337}, {@code core/event/EventHandler.java:582} and {@code :638},
 * {@code core/network/messages/server/ReactivateBuildingMessage.java:84}). Creative placements skip it; the take-down net
 * in {@link CapitalHutKeeper} catches those.
 */
public class BlockHutCapital extends AbstractBlockHut<BlockHutCapital>
{
    /**
     * The hut id while a block is being constructed: MineColonies' {@code AbstractColonyBlock} constructor calls
     * {@link #getHutName()} ({@code api/blocks/AbstractColonyBlock.java:101} and {@code :128}) before this class's field
     * is set, so the id travels through the constructor argument instead.
     */
    private static final ThreadLocal<String> CONSTRUCTING = new ThreadLocal<>();

    private final String hut;

    public BlockHutCapital(final String hut)
    {
        super(constructing(hut));
        CONSTRUCTING.remove();
        this.hut = hut;
    }

    /** The same block properties as MineColonies' huts ({@code AbstractColonyBlock.java:99}; the super constructor adds noOcclusion). */
    private static Properties constructing(final String hut)
    {
        CONSTRUCTING.set(hut);
        return Properties.of().mapColor(MapColor.WOOD).sound(SoundType.WOOD)
            .strength(AbstractColonyBlock.HARDNESS, AbstractColonyBlock.RESISTANCE);
    }

    /** The capital hut id ({@link CapitalHuts#HUTS}). */
    public String hut()
    {
        return hut;
    }

    @NotNull
    @Override
    public String getHutName()
    {
        return CapitalHuts.block(hut != null ? hut : CONSTRUCTING.get());
    }

    @Override
    public BuildingEntry getBuildingEntry()
    {
        return CapitalHutBuildings.building(hut);
    }

    /** MineColonies uses this for the mod name in hut tooltips; ours is colonynations:. */
    @Override
    public ResourceLocation getRegistryName()
    {
        return ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, getHutName());
    }

    @Override
    public BlockEntity newBlockEntity(@NotNull final BlockPos blockPos, @NotNull final BlockState blockState)
    {
        final TileEntityColonyBuilding building = new TileEntityColonyBuilding(CapitalHutBuildings.blockEntity(hut), blockPos, blockState);
        building.registryName = getBuildingEntry().getRegistryName();
        return building;
    }

    /** Design 6.3: only in the placing player's faction capital, one of each; the player is told why not. */
    @Override
    public boolean canPlaceAt(final BlockPos pos, final Player player)
    {
        return CapitalHutKeeper.mayPlace(hut, pos, player);
    }

    /**
     * Design 9.3: the build tool greys the hut out with "Only in your capital" where the client knows its capital and the
     * colony there is not it (the per-colony hiding the spec asks for is not supported by the build tool, R-C14). The
     * server's {@link #canPlaceAt} decides in every case.
     */
    @Override
    @OnlyIn(Dist.CLIENT)
    public List<MutableComponent> getRequirements(final ClientLevel level, final BlockPos pos, final LocalPlayer player)
    {
        final List<MutableComponent> requirements = super.getRequirements(level, pos, player);
        if (requirements.isEmpty())
        {
            final MutableComponent line = CapitalHutClient.requirement(level, pos);
            if (line != null)
            {
                requirements.add(line);
            }
        }
        return requirements;
    }
}
