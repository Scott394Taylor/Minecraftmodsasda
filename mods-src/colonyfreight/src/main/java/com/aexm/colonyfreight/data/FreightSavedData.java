package com.aexm.colonyfreight.data;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.dispatch.FreightClock;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Colony Freight's own save file, {@code <world>/data/colonyfreight.dat}, stored with the overworld.
 * <p>
 * Layout: {@code { "schema": <int>, "colonies": { "<dimension>|<colonyId>": ColonyFreightData }, "clock": long[] }}
 * ("clock" since 0.6.2, {@link FreightClock#encode()}; older builds ignore it).
 * MineColonies' own NBT is never extended. Phase 1 changes only the ORDER of tokens in the Warehouse request
 * queue (and, if boostCritical is on, raises a Critical request's native priority the way MineColonies'
 * aging does), so deleting this file or removing the mod leaves a working colony with no items lost.
 */
public final class FreightSavedData extends SavedData
{
    public static final String FILE_NAME = ColonyFreight.MOD_ID;

    /** Increase when the layout changes and add a step to {@link #migrate}. */
    public static final int SCHEMA_VERSION = 1;

    private final Map<String, ColonyFreightData> colonies = new HashMap<>();
    /** SP-3: the sun clock all of Colony Freight's days are counted on (key "clock"; older saves start a new one). */
    private FreightClock clock = new FreightClock();

    public static final SavedData.Factory<FreightSavedData> FACTORY =
        new SavedData.Factory<>(FreightSavedData::new, FreightSavedData::load, null);

    public static FreightSavedData get(final MinecraftServer server)
    {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE_NAME);
    }

    public static String colonyKey(final String dimension, final int colonyId)
    {
        return dimension + "|" + colonyId;
    }

    public ColonyFreightData colony(final String key)
    {
        return colonies.computeIfAbsent(key, k -> new ColonyFreightData(kpiCapacity()));
    }

    public void removeColony(final String key)
    {
        if (colonies.remove(key) != null)
        {
            setDirty();
        }
    }

    public Map<String, ColonyFreightData> colonies()
    {
        return colonies;
    }

    public FreightClock clock()
    {
        return clock;
    }

    private static int kpiCapacity()
    {
        return FreightConfig.loaded() ? FreightConfig.KPI_SAMPLES.get() : 2048;
    }

    private static FreightSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final FreightSavedData data = new FreightSavedData();
        final CompoundTag migrated = migrate(tag);
        if (migrated.contains("clock"))
        {
            data.clock = FreightClock.decode(migrated.getLongArray("clock"));
        }
        final CompoundTag colonies = migrated.getCompound("colonies");
        for (final String key : colonies.getAllKeys())
        {
            try
            {
                data.colonies.put(key, ColonyFreightData.load(colonies.getCompound(key), kpiCapacity()));
            }
            catch (final RuntimeException e)
            {
                ColonyFreight.LOGGER.error("[colonyfreight] data for colony {} could not be read and was reset", key, e);
            }
        }
        return data;
    }

    /**
     * Upgrades older layouts step by step. A save from a newer build is loaded as far as possible.
     */
    static CompoundTag migrate(final CompoundTag tag)
    {
        final int version = tag.contains("schema") ? tag.getInt("schema") : SCHEMA_VERSION;
        if (version > SCHEMA_VERSION)
        {
            ColonyFreight.LOGGER.warn("[colonyfreight] save schema {} is newer than this build ({}); loading what is understood", version, SCHEMA_VERSION);
        }
        // Future: if (version == 1) { tag = migrate1to2(tag); version = 2; }
        tag.putInt("schema", SCHEMA_VERSION);
        return tag;
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        tag.putInt("schema", SCHEMA_VERSION);
        final CompoundTag colonies = new CompoundTag();
        this.colonies.forEach((k, v) -> colonies.put(k, v.save()));
        tag.put("colonies", colonies);
        tag.putLongArray("clock", clock.encode());
        return tag;
    }
}
