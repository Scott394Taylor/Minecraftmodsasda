package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.mojang.serialization.JsonOps;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Save schema 2 (Phase 2): marks, waiting events, scheduled items and timed moods survive a save and a load. */
class LifeSaveTest
{
    private static ColonyBook sample()
    {
        final ColonyBook book = new ColonyBook();
        book.getOrCreate("c:4", "c:9", 12, 24, id -> false).setStateUnchecked(RomanticState.ENGAGED);
        book.getOrCreate("c:9", "c:4", 12, 24, id -> false).setStateUnchecked(RomanticState.ENGAGED);
        book.setMark("clock", 4800);
        book.setMark("engaged|4|9", 198);
        book.setMark("cd|4>7", 205);
        book.setMark("widowed|7", 190);
        book.pending().add(new ColonyBook.Pending(3, "colonyrelations:wedding_blessing", Map.of("a", "c:4", "b", "c:9"), 198, 4776, Map.of("name", "?")));
        book.pending().add(new ColonyBook.Pending(4, "colonyrelations:grief", Map.of("a", "c:7"), 190, 4790, Map.of("name", "Ada")));
        book.scheduled().add(new ColonyBook.Scheduled(200, "wedding", Map.of("a", "c:4", "b", "c:9"), Map.of("effects", "[]")));
        book.timed().add(new ColonyBook.Timed("happy", 7, "grief", -15f, 190, 10, true));
        book.timed().add(new ColonyBook.Timed("speed", 4, "wedding", 5f, 198, 2, false));
        return book;
    }

    private static void assertSameLife(final ColonyBook expected, final ColonyBook actual)
    {
        assertEquals(expected.marks(), actual.marks());
        assertEquals(expected.pending(), actual.pending());
        assertEquals(expected.scheduled(), actual.scheduled());
        assertEquals(expected.timed(), actual.timed());
        assertEquals(RomanticState.ENGAGED, actual.find("c:4", "c:9").state());
        assertEquals(1, actual.outgoing("c:4").size());
    }

    @Test
    void lifeDataRoundTripsThroughJsonAndNbt()
    {
        final ColonyBook book = sample();
        final var json = ColonyBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow();
        assertSameLife(book, ColonyBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        final Tag nbt = ColonyBook.CODEC.encodeStart(NbtOps.INSTANCE, book).getOrThrow();
        assertSameLife(book, ColonyBook.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
    }

    /** A save written by Phase 1 (schema 1) has none of the new fields and must still load, with them empty. */
    @Test
    void aPhaseOneSaveLoadsWithEmptyLifeData()
    {
        final ColonyBook phaseOne = new ColonyBook();
        phaseOne.getOrCreate("c:1", "c:2", 5, 24, id -> false).set(Stat.FAMILIARITY, 33);
        final var json = ColonyBook.CODEC.encodeStart(JsonOps.INSTANCE, phaseOne).getOrThrow().getAsJsonObject();
        for (final String added : List.of("marks", "pending", "scheduled", "timed"))
        {
            json.remove(added);
        }
        final ColonyBook loaded = ColonyBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(33, loaded.find("c:1", "c:2").get(Stat.FAMILIARITY), 1e-6);
        assertTrue(loaded.marks().isEmpty() && loaded.pending().isEmpty() && loaded.scheduled().isEmpty() && loaded.timed().isEmpty());
    }

    @Test
    void taperedMoodFadesToZero()
    {
        final ColonyBook.Timed grief = new ColonyBook.Timed("happy", 7, "grief", -15f, 190, 10, true);
        assertEquals(0f, grief.amountOn(189), 1e-6);
        assertEquals(-15f, grief.amountOn(190), 1e-6);   // -15 x 10/10
        assertEquals(-7.5f, grief.amountOn(195), 1e-6);  // -15 x 5/10
        assertEquals(-1.5f, grief.amountOn(199), 1e-6);  // -15 x 1/10
        assertEquals(0f, grief.amountOn(200), 1e-6);
        final ColonyBook.Timed flat = new ColonyBook.Timed("speed", 4, "wedding", 5f, 198, 2, false);
        assertEquals(5f, flat.amountOn(199), 1e-6);
        assertEquals(0f, flat.amountOn(200), 1e-6);
    }

    @Test
    void citizensMentionedListsEveryoneWithRecordsOrTraits()
    {
        final ColonyBook book = sample();
        book.getOrCreate("c:4", "p:00000000-0000-0000-0000-000000000001", 12, 24, id -> false);
        book.setTraits(11, List.of(com.aexm.colonyrelations.api.Trait.WARM));
        assertEquals(List.of(4, 9, 11), List.copyOf(book.citizensMentioned()));
        book.forget("c:9");
        assertEquals(List.of(4, 11), List.copyOf(book.citizensMentioned()));
    }

    @Test
    void forgettingACitizenDropsEverythingThatNamesThem()
    {
        final ColonyBook book = sample();
        book.forget("c:7");
        assertEquals(-1, book.mark("widowed|7", -1));
        assertEquals(-1, book.mark("cd|4>7", -1));
        assertEquals(198, book.mark("engaged|4|9", -1));
        assertEquals(4800, book.mark("clock", -1));
        assertEquals(1, book.pending().size());
        assertEquals(3, book.pending().get(0).uid());
        assertEquals(1, book.timed().size());
        assertEquals(1, book.scheduled().size());

        book.forget("c:9");
        assertNull(book.find("c:4", "c:9"));
        assertNull(book.find("c:9", "c:4"));
        assertTrue(book.outgoing("c:4").isEmpty());
        assertTrue(book.pending().isEmpty() && book.scheduled().isEmpty());
        assertEquals(-1, book.mark("engaged|4|9", -1));
    }

    @Test
    void theRecordCapNeverDropsAPartner()
    {
        final ColonyBook book = new ColonyBook();
        final RelationshipRecord partner = book.getOrCreate("c:1", "c:2", 0, 3, id -> false);
        partner.setStateUnchecked(RomanticState.COURTING);
        partner.set(Stat.FAMILIARITY, 1);
        for (int i = 3; i <= 6; i++)
        {
            book.getOrCreate("c:1", "c:" + i, 0, 3, id -> false).set(Stat.FAMILIARITY, i * 10);
        }
        assertEquals(3, book.outgoing("c:1").size());
        assertNotNull(book.find("c:1", "c:2"), "the courting partner stays although least familiar");
        assertNull(book.find("c:1", "c:3"));
        assertNull(book.find("c:1", "c:4"));
    }

    @Test
    void waitingEventCanBePushedBack()
    {
        final ColonyBook.Pending pending = new ColonyBook.Pending(1, "colonyrelations:grief", Map.of("a", "c:7"), 10, 264, Map.of());
        assertEquals(265, pending.extendedBy(1).deadlineHour());
        assertEquals(pending.roles(), pending.extendedBy(5).roles());
    }
}
