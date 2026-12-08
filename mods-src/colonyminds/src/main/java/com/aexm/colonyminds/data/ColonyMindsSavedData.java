package com.aexm.colonyminds.data;

import com.aexm.colonyminds.ColonyMinds;
import com.mojang.serialization.Codec;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Colony Minds' own save file, {@code <world>/data/colonyminds.dat}, stored with the overworld.
 * <p>
 * Layout: {@code { "schema": <int>, "colonies": { "<dimension>|<colonyId>": ColonyData } }}.
 * MineColonies' citizen and colony NBT are never written, so deleting this file (or removing the mod) leaves
 * MineColonies' data exactly as MineColonies wrote it.
 */
public final class ColonyMindsSavedData extends SavedData
{
    public static final String FILE_NAME = ColonyMinds.MOD_ID;

    /** Increase when the layout changes and add a step to {@link #migrate}. */
    public static final int SCHEMA_VERSION = 2;

    private static final Codec<Map<String, ColonyData>> COLONIES_CODEC = Codec.unboundedMap(Codec.STRING, ColonyData.CODEC);

    private final Map<String, ColonyData> colonies = new HashMap<>();

    public static final SavedData.Factory<ColonyMindsSavedData> FACTORY =
        new SavedData.Factory<>(ColonyMindsSavedData::new, ColonyMindsSavedData::load, null);

    public static ColonyMindsSavedData get(final MinecraftServer server)
    {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE_NAME);
    }

    public static String colonyKey(final String dimension, final int colonyId)
    {
        return dimension + "|" + colonyId;
    }

    public ColonyData colony(final String key)
    {
        return colonies.computeIfAbsent(key, k -> new ColonyData());
    }

    public void removeColony(final String key)
    {
        if (colonies.remove(key) != null)
        {
            setDirty();
        }
    }

    public Map<String, ColonyData> colonies()
    {
        return colonies;
    }

    private static ColonyMindsSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final ColonyMindsSavedData data = new ColonyMindsSavedData();
        final CompoundTag migrated = migrate(tag);
        final Tag colonies = migrated.get("colonies");
        if (colonies != null)
        {
            COLONIES_CODEC.parse(NbtOps.INSTANCE, colonies)
                .resultOrPartial(e -> ColonyMinds.LOGGER.error("[colonyminds] part of the save could not be read and was skipped: {}", e))
                .ifPresent(data.colonies::putAll);
        }
        return data;
    }

    /**
     * Upgrades older layouts step by step. A save from a newer version is loaded as far as possible and
     * a warning is logged; unknown keys are ignored, never deleted from MineColonies' data.
     */
    static CompoundTag migrate(final CompoundTag tag)
    {
        int version = tag.contains("schema") ? tag.getInt("schema") : SCHEMA_VERSION;
        if (version > SCHEMA_VERSION)
        {
            ColonyMinds.LOGGER.warn("[colonyminds] save schema {} is newer than this build ({}); loading what is understood", version, SCHEMA_VERSION);
        }
        // 1 -> 2 (2026-12-08): the autonomous-upgrade budget moved from game ticks ("auto_upgrades") to day indices
        // ("auto_upgrade_days", optional). Nothing to convert: the old key is ignored by the codec.
        if (version == 1)
        {
            version = 2;
        }
        tag.putInt("schema", SCHEMA_VERSION);
        return tag;
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        tag.putInt("schema", SCHEMA_VERSION);
        COLONIES_CODEC.encodeStart(NbtOps.INSTANCE, colonies)
            .resultOrPartial(e -> ColonyMinds.LOGGER.error("[colonyminds] could not save: {}", e))
            .ifPresent(t -> tag.put("colonies", t));
        return tag;
    }
}
