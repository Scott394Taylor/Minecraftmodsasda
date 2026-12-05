package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Memory;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.mojang.serialization.JsonOps;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordAndSaveTest
{
    @Test
    void driftRules()
    {
        final RelationshipRecord r = new RelationshipRecord("c:1", "c:2", 0);
        r.set(Stat.FAMILIARITY, 50);
        r.set(Stat.AFFINITY, 40);
        r.set(Stat.TENSION, 30);
        r.set(Stat.RESPECT, 20);
        r.set(Stat.ROMANCE, 20);
        r.touch(0);
        assertTrue(r.catchUp(14, 10, false));
        assertEquals(48, r.get(Stat.FAMILIARITY), 1e-6);   // days 7 and 14 apart
        assertEquals(26, r.get(Stat.AFFINITY), 1e-6);      // 14 days toward 10
        assertEquals(0, r.get(Stat.TENSION), 1e-6);        // -5/day
        assertEquals(19, r.get(Stat.RESPECT), 1e-6);       // day 14
        assertEquals(18, r.get(Stat.ROMANCE), 1e-6);       // days 5 and 10
        assertTrue(!r.catchUp(14, 10, false));
    }

    @Test
    void noAffinityDriftWhileInContact()
    {
        final RelationshipRecord r = new RelationshipRecord("c:1", "p:00000000-0000-0000-0000-000000000001", 0);
        r.set(Stat.AFFINITY, 40);
        for (long day = 1; day <= 6; day++)
        {
            r.touch(day);
            r.catchUp(day, 0, false);
        }
        assertEquals(40, r.get(Stat.AFFINITY), 1e-6);
    }

    @Test
    void cheerfulTensionDecaysTwiceAsFast()
    {
        final RelationshipRecord r = new RelationshipRecord("c:1", "c:2", 0);
        r.set(Stat.TENSION, 30);
        r.catchUp(2, 0, true);
        assertEquals(10, r.get(Stat.TENSION), 1e-6);
    }

    @Test
    void marriedRomanceDoesNotDecay()
    {
        final RelationshipRecord r = new RelationshipRecord("c:1", "c:2", 0);
        r.set(Stat.ROMANCE, 80);
        r.setStateUnchecked(RomanticState.MARRIED);
        r.catchUp(30, 0, false);
        assertEquals(80, r.get(Stat.ROMANCE), 1e-6);
    }

    @Test
    void memoriesRollOffButPermanentStay()
    {
        final RelationshipRecord r = new RelationshipRecord("c:1", "c:2", 0);
        r.remember(new Memory("colonyrelations:wedding", 1, 5, true));
        for (int i = 0; i < 20; i++)
        {
            r.remember(new Memory("colonyrelations:talk", i, 1, false));
        }
        assertEquals(13, r.memories().size());
        assertEquals("colonyrelations:wedding", r.memories().get(0).eventId());
        assertEquals(8, r.memories().get(1).day());
    }

    @Test
    void recordCapDropsWeakestNonFamily()
    {
        final ColonyBook book = new ColonyBook();
        for (int i = 2; i <= 5; i++)
        {
            book.getOrCreate("c:1", "c:" + i, 0, 3, id -> false).set(Stat.FAMILIARITY, i * 10);
        }
        assertEquals(3, book.outgoing("c:1").size());
        assertNull(book.find("c:1", "c:2"));
        final ColonyBook family = new ColonyBook();
        for (int i = 2; i <= 5; i++)
        {
            family.getOrCreate("c:1", "c:" + i, 0, 3, id -> id == 2).set(Stat.FAMILIARITY, i * 10);
        }
        assertNotNull(family.find("c:1", "c:2"));
        assertNull(family.find("c:1", "c:3"));
    }

    @Test
    void dailyActions()
    {
        final ColonyBook book = new ColonyBook();
        book.useAction("p:x", 7, 3);
        book.useAction("p:x", 7, 3);
        assertEquals(2, book.actionsUsed("p:x", 7, 3));
        assertEquals(0, book.actionsUsed("p:x", 7, 4));
    }

    @Test
    void saveLoadRoundTripJsonAndNbt()
    {
        final ColonyBook book = sample();
        for (final var ops : List.of(JsonOps.INSTANCE))
        {
            final var encoded = ColonyBook.CODEC.encodeStart(ops, book).getOrThrow();
            assertSame(book, ColonyBook.CODEC.parse(ops, encoded).getOrThrow());
        }
        final Tag nbt = ColonyBook.CODEC.encodeStart(NbtOps.INSTANCE, book).getOrThrow();
        assertSame(book, ColonyBook.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
    }

    private static ColonyBook sample()
    {
        final ColonyBook book = new ColonyBook();
        book.setTraits(4, List.of(Trait.WARM, Trait.LOYAL));
        book.setTraits(9, TraitRoller.roll(Map.of(), new Random(1)));
        final RelationshipRecord r = book.getOrCreate("c:4", "p:00000000-0000-0000-0000-000000000001", 12, 24, id -> false);
        r.change(Stat.AFFINITY, 12.5f, "colonyrelations:compliment", 12);
        r.change(Stat.FAMILIARITY, 30, "colonyrelations:talk", 12);
        r.change(Stat.LOYALTY, 7, "colonyrelations:gift", 12);
        r.remember(new Memory("colonyrelations:first_meeting", 12, 1, false));
        r.recordGift("minecraft:poppy", 12);
        r.setStateUnchecked(RomanticState.INTERESTED);
        book.getOrCreate("c:4", "c:9", 12, 24, id -> false).change(Stat.TENSION, 40, "colonyrelations:argument", 11);
        book.useAction("p:00000000-0000-0000-0000-000000000001", 4, 12);
        return book;
    }

    private static void assertSame(final ColonyBook expected, final ColonyBook actual)
    {
        assertEquals(expected.size(), actual.size());
        assertEquals(expected.traits(4), actual.traits(4));
        assertEquals(expected.traits(9), actual.traits(9));
        final RelationshipRecord a = expected.find("c:4", "p:00000000-0000-0000-0000-000000000001");
        final RelationshipRecord b = actual.find("c:4", "p:00000000-0000-0000-0000-000000000001");
        assertNotNull(b);
        for (final Stat s : Stat.values())
        {
            assertEquals(a.get(s), b.get(s), 1e-6, s.id());
            assertEquals(a.lastChange(s), b.lastChange(s), s.id());
        }
        assertEquals(a.memories(), b.memories());
        assertEquals(a.state(), b.state());
        assertEquals(12, b.lastGiftDay("minecraft:poppy"));
        assertEquals(a.lastContactDay(), b.lastContactDay());
        assertEquals(40, actual.find("c:4", "c:9").get(Stat.TENSION), 1e-6);
        assertEquals(1, actual.actionsUsed("p:00000000-0000-0000-0000-000000000001", 4, 12));
        assertNotEquals(actual.traits(9).get(0), actual.traits(9).get(1));
    }
}
