package com.aexm.colonynations.persist;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

/**
 * The whole Colony Nations world state in one file, {@code <world>/data/colonynations.dat} (overworld storage).
 * <p>
 * Spec constraints: namespaced (own file, nothing written into MineColonies' data), versioned
 * ({@link WorldState#SCHEMA_VERSION} plus {@link WorldStateJson#migrate}), and removable: deleting this file or the
 * mod leaves every colony intact; AI colonies already founded stay as ordinary MineColonies colonies.
 * <p>
 * A save that cannot be read is kept untouched under {@code unreadable} (never overwritten) and the mod starts with
 * an empty state, so a bug can never destroy the data that a fixed build could still read.
 */
public final class NationsSavedData extends SavedData
{
    public static final String FILE = ColonyNations.MOD_ID;
    private static final String TAG_STATE = "stateGz";
    private static final String TAG_UNREADABLE = "unreadable";
    private static final String TAG_SCHEMA = "schema";

    private final WorldState state;
    private final byte[] unreadable;

    private NationsSavedData(final WorldState state, final byte[] unreadable)
    {
        this.state = state;
        this.unreadable = unreadable;
    }

    public static NationsSavedData get(final MinecraftServer server)
    {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(() -> new NationsSavedData(new WorldState(), null), NationsSavedData::load, null), FILE);
    }

    public WorldState state()
    {
        return state;
    }

    private static NationsSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        byte[] keep = tag.contains(TAG_UNREADABLE) ? tag.getByteArray(TAG_UNREADABLE) : null;
        if (!tag.contains(TAG_STATE))
        {
            return new NationsSavedData(new WorldState(), keep);
        }
        final byte[] data = tag.getByteArray(TAG_STATE);
        final boolean[] failed = {false};
        WorldState state;
        try
        {
            state = WorldStateJson.read(Gzip.unpack(data), w -> {
                ColonyNations.LOGGER.warn("[colonynations] save: {}", w);
                if (w.contains("starting empty"))
                {
                    failed[0] = true;
                }
            });
        }
        catch (final Exception e)
        {
            ColonyNations.LOGGER.error("[colonynations] save could not be unpacked; keeping it aside and starting empty", e);
            state = new WorldState();
            failed[0] = true;
        }
        if (failed[0] && keep == null)
        {
            keep = data;
        }
        return new NationsSavedData(state, keep);
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        tag.putInt(TAG_SCHEMA, WorldState.SCHEMA_VERSION);
        tag.putByteArray(TAG_STATE, Gzip.pack(WorldStateJson.write(state)));
        if (unreadable != null)
        {
            tag.putByteArray(TAG_UNREADABLE, unreadable);
        }
        return tag;
    }
}
