package com.aexm.colonyrelations.data;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.core.ColonyBook;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

/**
 * One file per colony, {@code <world>/<dimension>/data/colonyrelations_<colonyId>.dat}, stored in the colony's own
 * dimension (colony ids are unique per dimension). No Mixin into MineColonies' serialization: deleting these files or
 * removing the mod leaves MineColonies' colonies exactly as they were.
 */
public final class ColonyRelationsSavedData extends SavedData
{
    private ColonyBook book;

    private ColonyRelationsSavedData(final ColonyBook book)
    {
        this.book = book;
    }

    public static String fileName(final int colonyId)
    {
        return ColonyRelations.MOD_ID + "_" + colonyId;
    }

    public static ColonyRelationsSavedData get(final ServerLevel level, final int colonyId)
    {
        return level.getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(() -> new ColonyRelationsSavedData(new ColonyBook()), ColonyRelationsSavedData::load, null),
            fileName(colonyId));
    }

    public ColonyBook book()
    {
        return book;
    }

    /** Used when the colony is deleted: the file is emptied (vanilla offers no API to delete a data file). */
    public void clear()
    {
        book = new ColonyBook();
        setDirty();
    }

    private static ColonyRelationsSavedData load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final CompoundTag migrated = migrate(tag);
        final Tag body = migrated.get("book");
        ColonyBook book = new ColonyBook();
        if (body != null)
        {
            book = ColonyBook.CODEC.parse(NbtOps.INSTANCE, body)
                .resultOrPartial(e -> ColonyRelations.LOGGER.error("[colonyrelations] part of a colony save could not be read and was skipped: {}", e))
                .orElseGet(ColonyBook::new);
        }
        return new ColonyRelationsSavedData(book);
    }

    /** Step-by-step upgrades of older layouts. A newer schema is read as far as understood, with a warning. */
    static CompoundTag migrate(final CompoundTag tag)
    {
        final int version = tag.contains("schemaVersion") ? tag.getInt("schemaVersion") : ColonyBook.SCHEMA_VERSION;
        if (version > ColonyBook.SCHEMA_VERSION)
        {
            ColonyRelations.LOGGER.warn("[colonyrelations] save schema {} is newer than this build ({}); loading what is understood",
                version, ColonyBook.SCHEMA_VERSION);
        }
        // 1 -> 2 (Phase 2) only added optional fields (marks, pending, scheduled, timed), so a schema-1 save loads as it
        // is and needs no step here. Future: if (version == 2) { tag = migrate2to3(tag); }
        tag.putInt("schemaVersion", ColonyBook.SCHEMA_VERSION);
        return tag;
    }

    @Override
    public @NotNull CompoundTag save(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries)
    {
        tag.putInt("schemaVersion", ColonyBook.SCHEMA_VERSION);
        ColonyBook.CODEC.encodeStart(NbtOps.INSTANCE, book)
            .resultOrPartial(e -> ColonyRelations.LOGGER.error("[colonyrelations] could not save: {}", e))
            .ifPresent(t -> tag.put("book", t));
        return tag;
    }
}
