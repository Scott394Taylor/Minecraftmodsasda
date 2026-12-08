package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.region.RegionStoreCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

/**
 * One dimension's regions and provinces, {@code <dimension folder>/data/colonynations_overhaul_regions.dat} (spec 10
 * section 1.1: "saved and never recomputed"; docs/overhaul/design.md section 1.1 "Region record"). Like the territory's
 * save ({@code persist/TerritorySavedData}) it holds the store as one compressed byte array with its own version; a save
 * that cannot be read is kept aside under {@code unreadable}, never overwritten, and the dimension starts a new store.
 * Deleting the file loses only the regions, which are generated again from the seed (ownership follows the
 * settlements again).
 */
public final class RegionSavedData extends SavedData
{
    public static final String FILE = ColonyNations.MOD_ID + "_overhaul_regions";
    private static final String TAG_DATA = "regionsGz";
    private static final String TAG_VERSION = "version";
    private static final String TAG_UNREADABLE = "unreadable";

    private byte[] loaded;
    private byte[] unreadable;
    private RegionStore store;

    private RegionSavedData()
    {
    }

    public static RegionSavedData get(final ServerLevel level)
    {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(RegionSavedData::new, RegionSavedData::load, null), FILE);
    }

    /** Reads a saved tag (also used by the GameTest to check a save and reload). */
    public static RegionSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final RegionSavedData d = new RegionSavedData();
        d.loaded = tag.contains(TAG_DATA) ? tag.getByteArray(TAG_DATA) : null;
        d.unreadable = tag.contains(TAG_UNREADABLE) ? tag.getByteArray(TAG_UNREADABLE) : null;
        return d;
    }

    /**
     * The saved store (read once), or a new empty one with the given geometry when nothing is saved or the save cannot be
     * read. Either way it becomes the store this file saves from now on.
     */
    public RegionStore attach(final int parcelChunks, final int cellChunks, final String dimension)
    {
        if (store != null)
        {
            return store;
        }
        RegionStore s = null;
        if (loaded != null)
        {
            final byte[] data = loaded;
            loaded = null;
            try
            {
                s = RegionStoreCodec.read(data);
            }
            catch (final Exception ex)
            {
                if (unreadable == null)
                {
                    unreadable = data;
                }
                ColonyNations.LOGGER.error("[colonynations] overhaul: the regions of {} could not be read; kept aside, generating again", dimension, ex);
            }
        }
        store = s != null ? s : new RegionStore(parcelChunks, cellChunks);
        return store;
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        tag.putInt(TAG_VERSION, RegionStore.VERSION);
        try
        {
            if (store != null)
            {
                tag.putByteArray(TAG_DATA, RegionStoreCodec.write(store));
            }
            else if (loaded != null)
            {
                tag.putByteArray(TAG_DATA, loaded);
            }
        }
        catch (final Exception ex)
        {
            ColonyNations.LOGGER.error("[colonynations] overhaul: regions could not be saved", ex);
        }
        if (unreadable != null)
        {
            tag.putByteArray(TAG_UNREADABLE, unreadable);
        }
        return tag;
    }
}
