package com.aexm.colonynations.ledger.data;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.book.LinkId;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Realm Ledger's save, {@code <world>/data/colonynations_ledger.dat} (overworld storage; audit fix S09-5, D-L12):
 * one {@link LedgerMemory} per player UUID. Versioned per entry ({@code v}); an entry that cannot be read is dropped
 * (logged) and starts empty, so the worst a bad file does is forget where the book was open. Deleting the file loses
 * nothing but that memory and the "book given" marks.
 */
public final class LedgerSavedData extends SavedData
{
    public static final String FILE = ColonyNations.MOD_ID + "_ledger";

    private final Map<String, LedgerMemory> players = new HashMap<>();

    private LedgerSavedData()
    {
    }

    public static LedgerSavedData get(final MinecraftServer server)
    {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(LedgerSavedData::new, LedgerSavedData::load, null), FILE);
    }

    /** Reads a save tag (also used by the GameTest's save round trip). */
    public static LedgerSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final LedgerSavedData d = new LedgerSavedData();
        for (final String uuid : tag.getAllKeys())
        {
            try
            {
                final CompoundTag p = tag.getCompound(uuid);
                if (p.getInt("v") > LedgerMemory.VERSION)
                {
                    ColonyNations.LOGGER.warn("[colonynations] Ledger memory of {} is from a newer version ({}); starting empty", uuid, p.getInt("v"));
                    continue;
                }
                final LedgerMemory m = new LedgerMemory();
                final LinkId last = LinkId.parse(p.getString("last"));
                m.last(last);
                final ListTag list = p.getList("places", Tag.TAG_STRING);
                final List<String> places = new ArrayList<>();
                for (int i = 0; i < list.size(); i++)
                {
                    places.add(list.getString(i));
                }
                m.places(places);
                m.bookGiven(p.getBoolean("given"));
                d.players.put(uuid, m);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] Ledger memory of {} could not be read; starting empty", uuid, e);
            }
        }
        return d;
    }

    /** The player's memory (created empty; call {@link #setDirty()} after a change). */
    public LedgerMemory of(final String uuid)
    {
        return players.computeIfAbsent(uuid, k -> new LedgerMemory());
    }

    /** Drops a player's memory (GameTests clean up with it). */
    public void forget(final String uuid)
    {
        if (players.remove(uuid) != null)
        {
            setDirty();
        }
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        for (final Map.Entry<String, LedgerMemory> e : players.entrySet())
        {
            final CompoundTag p = new CompoundTag();
            p.putInt("v", LedgerMemory.VERSION);
            p.putString("last", e.getValue().last().toString());
            final ListTag list = new ListTag();
            for (final String s : e.getValue().encodedPlaces())
            {
                list.add(StringTag.valueOf(s));
            }
            p.put("places", list);
            p.putBoolean("given", e.getValue().bookGiven());
            tag.put(e.getKey(), p);
        }
        return tag;
    }
}
