package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.CoreViews;
import com.aexm.colonynations.network.NationsViewPayload;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Capitals Phase 5 part 3 (docs/capitals/design.md 9.2 and 15.15): the Core Buildings tab of the Palace and of every core
 * hut. It stores nothing; when MineColonies serializes the building's view it writes the faction id and the rows
 * {@code core/CoreViews} builds (read-only: "Demolish" is on the Faction panel's capital page, which the tab opens).
 * Same pattern as the Religion module's {@code clergy/TempleInfoModule}.
 */
public class CoreInfoModule extends AbstractBuildingModule
{
    /** The rows as the client reads them ({@code ui/CoreInfoModuleView}). */
    public static final StreamCodec<RegistryFriendlyByteBuf, List<NationsViewPayload.Row>> ROWS =
        NationsViewPayload.Row.CODEC.apply(ByteBufCodecs.list(NationsViewPayload.MAX_ROWS));

    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf)
    {
        CoreViews.Hut hut;
        try
        {
            hut = CoreViews.hut(building);
        }
        catch (final RuntimeException e)
        {
            // Never break MineColonies' building sync because of this tab.
            ColonyNations.LOGGER.warn("[colonynations] core buildings tab rows failed: {}", e.toString());
            hut = new CoreViews.Hut("", List.of());
        }
        buf.writeUtf(hut.faction(), 64);
        ROWS.encode(buf, hut.rows());
    }
}
