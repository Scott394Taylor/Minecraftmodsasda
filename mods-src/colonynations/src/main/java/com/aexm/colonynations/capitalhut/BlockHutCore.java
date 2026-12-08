package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.core.CoreHutKeeper;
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
 * One core building's hut block (Capitals Phase 5 part 2, design 7.1 and 7.5), built like the capital huts'
 * {@link BlockHutCapital}: same base class as every MineColonies hut, Colony Nations' own block-entity type, and
 * {@link #canPlaceAt} (MineColonies' own per-hut check, reached from the build tool, the build tool's paste, a right-click
 * placement and a reactivation; see {@link BlockHutCapital}) checks capital, unlock, one of each, a free slot that is not
 * cooling down and the module the building needs. Creative placements skip it; the take-down net in
 * {@link CoreHutKeeper} catches those.
 */
public class BlockHutCore extends AbstractBlockHut<BlockHutCore>
{
    /**
     * The hut id while a block is being constructed: MineColonies' {@code AbstractColonyBlock} constructor calls
     * {@link #getHutName()} ({@code api/blocks/AbstractColonyBlock.java:101} and {@code :128}) before this class's field
     * is set, so the id travels through the constructor argument instead.
     */
    private static final ThreadLocal<String> CONSTRUCTING = new ThreadLocal<>();

    private final String core;

    public BlockHutCore(final String core)
    {
        super(constructing(core));
        CONSTRUCTING.remove();
        this.core = core;
    }

    /** The same block properties as MineColonies' huts ({@code AbstractColonyBlock.java:99}; the super constructor adds noOcclusion). */
    private static Properties constructing(final String core)
    {
        CONSTRUCTING.set(core);
        return Properties.of().mapColor(MapColor.WOOD).sound(SoundType.WOOD)
            .strength(AbstractColonyBlock.HARDNESS, AbstractColonyBlock.RESISTANCE);
    }

    /** The core building type ({@link CoreHuts#TYPES}). */
    public String core()
    {
        return core;
    }

    @NotNull
    @Override
    public String getHutName()
    {
        return CoreHuts.block(core != null ? core : CONSTRUCTING.get());
    }

    @Override
    public BuildingEntry getBuildingEntry()
    {
        return CoreHutBuildings.building(core);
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
        final TileEntityColonyBuilding building = new TileEntityColonyBuilding(CoreHutBuildings.blockEntity(core), blockPos, blockState);
        building.registryName = getBuildingEntry().getRegistryName();
        return building;
    }

    /** Design 7.1 and 7.5: only in the placing player's faction capital, unlocked, one of each, a free slot; else the player is told why. */
    @Override
    public boolean canPlaceAt(final BlockPos pos, final Player player)
    {
        return CoreHutKeeper.mayPlace(core, pos, player);
    }

    /**
     * Design 9.3, as the capital huts: the build tool greys the hut out with "Only in your capital" where the client knows
     * its capital and the colony there is not it (the per-colony hiding the spec asks for is not supported by the build tool, R-C14). The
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
