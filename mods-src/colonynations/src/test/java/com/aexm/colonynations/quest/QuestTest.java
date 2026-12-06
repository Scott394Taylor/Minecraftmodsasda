package com.aexm.colonynations.quest;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestTest
{
    private static Content breadOnly()
    {
        return new Content.Builder()
            .add("trade_goods", "bread", JsonParser.parseString("{\"item\":\"minecraft:bread\",\"resource\":\"food\",\"basePrice\":0.25,\"perUnit\":16}"))
            .add("trade_goods", "cake", JsonParser.parseString("{\"item\":\"minecraft:cake\",\"resource\":\"luxury\",\"basePrice\":0.6,\"perUnit\":16}"))
            .build();
    }

    /** A village of 10 people, buildings averaging level 2 (strength 15), short of food. */
    private static Settlement village()
    {
        final Settlement s = new Settlement();
        s.id = "aldford";
        s.nation = "n1";
        s.name = "Aldford";
        s.population = 10;
        for (final int level : new int[] {1, 2, 3, 2})
        {
            s.buildings.add(new BuildingRecord("residence", level));
        }
        s.lastNeed.put("food", 0.5);
        return s;
    }

    @Test
    void workedExampleSupplyQuest()
    {
        final Quest q = Quests.offer(breadOnly(), village(), Standing.NEUTRAL, 3, new SplittableRandom(1), "minecraft:emerald");
        assertNotNull(q);
        assertEquals(Quest.Kind.SUPPLY, q.kind);
        assertEquals("minecraft:bread", q.item);
        // ceil(16 x (1 + 15/20)) = 28, rounded up to a multiple of 8 = 32
        assertEquals(32, q.amount);
        // ceil(0.25 x 32 x 1.25) = 10
        assertEquals(10, q.reward);
        assertEquals(8, q.dueDay);
        final Quest friendly = Quests.offer(breadOnly(), village(), Standing.FRIENDLY, 3, new SplittableRandom(1), "minecraft:emerald");
        // ceil(0.25 x 32 x 1.35) = 11
        assertEquals(11, friendly.reward);
    }

    @Test
    void badStandingAsksForTribute()
    {
        final Quest q = Quests.offer(breadOnly(), village(), Standing.UNFRIENDLY, 0, new SplittableRandom(1), "minecraft:emerald");
        assertEquals(Quest.Kind.TRIBUTE, q.kind);
        assertEquals("minecraft:emerald", q.item);
        assertEquals(7, q.amount);
        assertEquals(0, q.reward);
        assertEquals(7, q.dueDay);
        final Quest cold = Quests.offer(breadOnly(), village(), Standing.COLD, 0, new SplittableRandom(1), "minecraft:emerald");
        assertEquals(Quest.Kind.SUPPLY, cold.kind);
    }

    @Test
    void unstackableGoodsAreCapped()
    {
        final Settlement s = village();
        s.lastNeed.clear();
        s.lastNeed.put("luxury", 0.9);
        final Quest q = Quests.offer(breadOnly(), s, Standing.NEUTRAL, 0, new SplittableRandom(1), "minecraft:emerald",
            item -> item.equals("minecraft:cake") ? 1 : 64);
        assertEquals("minecraft:cake", q.item);
        assertEquals(4, q.amount);
    }

    @Test
    void completingAndFailing()
    {
        final Settlement s = village();
        final Reputation r = new Reputation();
        r.quest = Quests.offer(breadOnly(), s, Standing.NEUTRAL, 3, new SplittableRandom(1), "minecraft:emerald");
        assertFalse(Quests.canOffer(r, 3));
        Quests.complete(r, s, 4);
        assertNull(r.quest);
        assertEquals(1, r.questsDone);
        assertEquals(2, r.base, 1e-9);
        assertEquals(52.5, r.trust, 1e-9);
        assertEquals(12, Reputations.own(r, 4), 1e-9);
        assertEquals(2, s.stock(Resource.FOOD), 1e-9, "32 bread = 2 stock units");
        assertFalse(Quests.canOffer(r, 4), "one quest per day");
        assertTrue(Quests.canOffer(r, 5));

        r.quest = Quests.offer(breadOnly(), s, Standing.NEUTRAL, 5, new SplittableRandom(1), "minecraft:emerald");
        assertFalse(Quests.expire(r, 9));
        assertTrue(Quests.expire(r, 10));
        assertEquals(1, r.questsFailed);
        assertEquals(0, r.base, 1e-9);
        assertEquals(47.5, r.trust, 1e-9);
    }

    @Test
    void shippedContentOffersAQuestForEveryResource()
    {
        final Content content = TestContent.get();
        for (final Resource res : Resource.values())
        {
            final Settlement s = village();
            s.lastNeed.clear();
            s.lastNeed.put(res.id(), 0.9);
            final Quest q = Quests.offer(content, s, Standing.NEUTRAL, 0, new SplittableRandom(7), "minecraft:emerald");
            assertNotNull(q, res.id());
            assertEquals(res.id(), q.resource);
            assertTrue(q.reward >= 1, res.id());
        }
    }
}
