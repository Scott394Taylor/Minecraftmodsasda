package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

/**
 * Spec 10 migration step 1 (docs/overhaul/design.md section 15): a copy of 03's territory save as it stood when the
 * dimension moved to culture borders, {@code <dimension folder>/data/colonynations_territory_v1_bak.dat}. Written once,
 * never read by the mod; it is there if the move ever has to be looked into or undone by hand. Same bytes as
 * {@code colonynations_territory.dat}'s {@code territoryGz} ({@code TerritoryCodec}).
 */
public final class TerritoryBackupSavedData extends SavedData
{
    public static final String FILE = ColonyNations.MOD_ID + "_territory_v1_bak";
    private static final String TAG_DATA = "territoryGz";
    private static final String TAG_DAY = "day";

    private byte[] data;
    private long day = -1;

    private TerritoryBackupSavedData()
    {
    }

    public static TerritoryBackupSavedData get(final ServerLevel level)
    {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(TerritoryBackupSavedData::new, TerritoryBackupSavedData::load, null),
            FILE);
    }

    private static TerritoryBackupSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final TerritoryBackupSavedData d = new TerritoryBackupSavedData();
        d.data = tag.contains(TAG_DATA) ? tag.getByteArray(TAG_DATA) : null;
        d.day = tag.contains(TAG_DAY) ? tag.getLong(TAG_DAY) : -1;
        return d;
    }

    /** True when a copy is already kept (an earlier migration attempt made it). */
    public boolean has()
    {
        return data != null;
    }

    /** Keeps {@code bytes} unless a copy is already there. */
    public void keep(final byte[] bytes, final long day)
    {
        if (data != null || bytes == null)
        {
            return;
        }
        this.data = bytes;
        this.day = day;
        setDirty();
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        if (data != null)
        {
            tag.putByteArray(TAG_DATA, data);
            tag.putLong(TAG_DAY, day);
        }
        return tag;
    }
}
