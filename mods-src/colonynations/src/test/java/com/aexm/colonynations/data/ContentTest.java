package com.aexm.colonynations.data;

import com.aexm.colonynations.TestContent;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ContentTest
{
    @Test
    void shippedContentMeetsTheSpecMinimums()
    {
        final Content c = TestContent.get();
        assertEquals(java.util.List.of(), c.problems, "datapack problems");
        assertTrue(c.cultures.size() >= 5, "5 cultures");
        assertEquals(13, c.governments.size());
        assertEquals(8, c.personalities.size());
        assertTrue(c.treaties.keySet().containsAll(java.util.List.of("open_borders", "trade_agreement", "non_aggression",
            "research_exchange", "defensive_pact", "alliance", "marriage_alliance")));
        assertTrue(c.events.size() >= 12, "12+ events");
        assertTrue(c.projects.size() >= 8, "8+ projects");
        assertTrue(c.tradeGoods.size() >= 10);
        assertTrue(c.templates.keySet().containsAll(java.util.List.of("hamlet", "village", "town")));
    }

    @Test
    void everyEventChoiceHasCostsAndBenefitsAndAValidDefault()
    {
        for (final EventDef e : TestContent.get().events.values())
        {
            assertTrue(e.choices.size() >= 2 && e.choices.size() <= 4, e.id + " has 2-4 choices");
            assertTrue(e.responseDays > 0, e.id + " has a response window");
            assertTrue(e.choices.stream().anyMatch(ch -> ch.id.equals(e.defaultChoice)), e.id + " default");
            // Phase 6: nobody answering must never fail, so the default takes nothing from the player.
            e.choices.stream().filter(ch -> ch.id.equals(e.defaultChoice)).forEach(ch -> assertTrue(ch.effects.stream()
                .noneMatch(x -> x.get("type").getAsString().equals("give") || x.get("type").getAsString().equals("project_extra")),
                e.id + " default takes nothing"));
        }
    }

    @Test
    void danglingReferencesAreDroppedAndReported()
    {
        final Content c = new Content.Builder()
            .add("cultures", "x", JsonParser.parseString("{\"names\":\"missing\"}"))
            .add("governments", "g", JsonParser.parseString("[1,2]"))
            .build();
        assertTrue(c.cultures.isEmpty());
        assertEquals(2, c.problems.size(), c.problems.toString());
    }
}
