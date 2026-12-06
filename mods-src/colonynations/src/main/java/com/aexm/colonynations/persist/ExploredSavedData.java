package com.aexm.colonynations.persist;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.territory.ExploredSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Which chunks each player has been near in one dimension, {@code <dimension folder>/data/colonynations_explored.dat}
 * (spec 03 section 3.3, visibility mode "explored only"; docs/territory/design.md section 9.3). One {@link ExploredSet}
 * per player UUID. Deleting the file only forgets what players explored; the territory layer then fills in again as
 * they move. An entry that cannot be read is dropped (logged) and starts empty.
 */
public final class ExploredSavedData extends SavedData
{
    public static final String FILE = ColonyNations.MOD_ID + "_explored";

    private final Map<String, ExploredSet> players = new HashMap<>();

    private ExploredSavedData()
    {
    }

    public static ExploredSavedData get(final ServerLevel level)
    {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(ExploredSavedData::new, ExploredSavedData::load, null), FILE);
    }

    private static ExploredSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final ExploredSavedData d = new ExploredSavedData();
        for (final String uuid : tag.getAllKeys())
        {
            try
            {
                d.players.put(uuid, ExploredSet.read(tag.getByteArray(uuid)));
            }
            catch (final Exception e)
            {
                ColonyNations.LOGGER.warn("[colonynations] explored chunks of {} could not be read; starting empty", uuid, e);
            }
        }
        return d;
    }

    /** The player's set (created empty). */
    public ExploredSet of(final String uuid)
    {
        return players.computeIfAbsent(uuid, k -> new ExploredSet());
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        for (final Map.Entry<String, ExploredSet> e : players.entrySet())
        {
            try
            {
                tag.putByteArray(e.getKey(), e.getValue().write());
            }
            catch (final Exception ex)
            {
                ColonyNations.LOGGER.error("[colonynations] explored chunks of {} could not be saved", e.getKey(), ex);
            }
        }
        return tag;
    }
}
