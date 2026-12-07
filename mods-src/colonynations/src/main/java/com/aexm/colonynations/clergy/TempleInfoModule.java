package com.aexm.colonynations.clergy;

import com.aexm.colonynations.core.TempleViews;
import com.aexm.colonynations.network.NationsViewPayload;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Religion Phase 5b part 2 (docs/religion/design.md section 25): the temple's own window tab. It stores nothing; when
 * MineColonies serializes the building's view it writes the rows {@code core/TempleViews} builds from Colony Nations'
 * world state (workers, the congregation here, missions in progress, congregations abroad, the upgrade path).
 */
public class TempleInfoModule extends AbstractBuildingModule
{
    /** The rows as the client reads them ({@code ui/TempleInfoModuleView}). */
    public static final StreamCodec<RegistryFriendlyByteBuf, List<NationsViewPayload.Row>> ROWS =
        NationsViewPayload.Row.CODEC.apply(ByteBufCodecs.list(NationsViewPayload.MAX_ROWS));

    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf)
    {
        List<NationsViewPayload.Row> rows;
        try
        {
            rows = TempleViews.rows(building);
        }
        catch (final RuntimeException e)
        {
            // Never break MineColonies' building sync because of this tab.
            com.aexm.colonynations.ColonyNations.LOGGER.warn("[colonynations] temple tab rows failed: {}", e.toString());
            rows = List.of();
        }
        ROWS.encode(buf, rows);
    }
}
