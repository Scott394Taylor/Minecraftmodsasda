package com.aexm.colonynations.persist;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.territory.TerritoryCodec;
import com.aexm.colonynations.territory.TerritoryEngine;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

/**
 * One dimension's territory, {@code <dimension folder>/data/colonynations_territory.dat} (Factions module 03; spec 03
 * "per-dimension territory store ... versioned"). The territory is a separate political layer: deleting this file
 * loses only borders, which are computed again from the settlements; no colony, claim or block depends on it. A save
 * that cannot be read is kept aside under {@code unreadable} and never overwritten.
 */
public final class TerritorySavedData extends SavedData
{
    public static final String FILE = ColonyNations.MOD_ID + "_territory";
    private static final String TAG_DATA = "territoryGz";
    private static final String TAG_VERSION = "version";
    private static final String TAG_UNREADABLE = "unreadable";

    private byte[] loaded;
    private byte[] unreadable;
    private TerritoryEngine engine;

    private TerritorySavedData()
    {
    }

    public static TerritorySavedData get(final ServerLevel level)
    {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(TerritorySavedData::new, TerritorySavedData::load, null), FILE);
    }

    private static TerritorySavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final TerritorySavedData d = new TerritorySavedData();
        d.loaded = tag.contains(TAG_DATA) ? tag.getByteArray(TAG_DATA) : null;
        d.unreadable = tag.contains(TAG_UNREADABLE) ? tag.getByteArray(TAG_UNREADABLE) : null;
        return d;
    }

    /** Fills an empty engine from the save (once) and keeps it for saving. Returns a note for the log, or null. */
    public String attach(final TerritoryEngine e)
    {
        this.engine = e;
        if (loaded == null)
        {
            return null;
        }
        final byte[] data = loaded;
        loaded = null;
        try
        {
            return TerritoryCodec.read(e, data);
        }
        catch (final Exception ex)
        {
            if (unreadable == null)
            {
                unreadable = data;
            }
            e.map.clear();
            e.terrain.clear();
            e.claims.clear();
            ColonyNations.LOGGER.error("[colonynations] territory save could not be read; kept aside, recomputing", ex);
            return "unreadable";
        }
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        tag.putInt(TAG_VERSION, TerritoryCodec.VERSION);
        try
        {
            if (engine != null)
            {
                tag.putByteArray(TAG_DATA, TerritoryCodec.write(engine));
            }
            else if (loaded != null)
            {
                tag.putByteArray(TAG_DATA, loaded);
            }
        }
        catch (final Exception ex)
        {
            ColonyNations.LOGGER.error("[colonynations] territory could not be saved", ex);
        }
        if (unreadable != null)
        {
            tag.putByteArray(TAG_UNREADABLE, unreadable);
        }
        return tag;
    }
}
