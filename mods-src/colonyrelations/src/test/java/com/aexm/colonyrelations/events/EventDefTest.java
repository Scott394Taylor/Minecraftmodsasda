package com.aexm.colonyrelations.events;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shipped events (spec 7: numbers 1, 2, 4, 9, 13 and, Phase 3, 7 and 8) parse, are balanced, and bad files are rejected. */
class EventDefTest
{
    private static final List<String> SHIPPED = List.of("wedding_blessing", "housing_petition", "marital_dispute", "grief", "new_arrival",
        "neglect", "jealousy");

    private static EventDef shipped(final String name) throws IOException
    {
        final String path = "/data/colonyrelations/relationship_events/" + name + ".json";
        try (InputStream in = EventDefTest.class.getResourceAsStream(path))
        {
            assertNotNull(in, path + " is not on the classpath");
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
            {
                return EventDef.parse("colonyrelations:" + name, JsonParser.parseReader(reader).getAsJsonObject());
            }
        }
    }

    private static JsonObject json(final String text)
    {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void shippedEventsParseAndPassTheBalanceValidator() throws IOException
    {
        for (final String name : SHIPPED)
        {
            final EventDef def = shipped(name);
            assertTrue(def.choices().size() >= 2 && def.choices().size() <= 4, name);
            assertEquals(List.of(), def.problems(), name);
            assertTrue(def.defaultChoice().isDefault(), name);
            assertTrue(def.defaultChoice().requires().isEmpty(), name + ": the default must always be possible");
            assertEquals("event.colonyrelations." + name + ".title", def.title());
        }
    }

    /** The exit criterion needs weddings with no player input: the blessing's default must lead to a wedding, fast. */
    @Test
    void weddingBlessingDefaultsToACeremonyWithinADay() throws IOException
    {
        final EventDef def = shipped("wedding_blessing");
        assertEquals(1, def.windowDays());
        final EventDef.Choice byDefault = def.defaultChoice();
        assertEquals("simple_ceremony", byDefault.id());
        assertTrue(byDefault.effects().stream().anyMatch(e -> "wedding".equals(EventDef.string(e, "type", ""))));
    }

    /** Phase 3: Neglect and Jealousy belong to one player (their spouse's), and their defaults cost something. */
    @Test
    void neglectAndJealousyArePersonalAndTheirDefaultsHurt() throws IOException
    {
        for (final String name : List.of("neglect", "jealousy"))
        {
            final EventDef def = shipped(name);
            assertTrue(def.personal(), name + " must be personal");
            assertEquals(1, def.windowDays(), name);
        }
        assertEquals("say_nothing", shipped("neglect").defaultChoice().id());
        assertEquals("dismiss", shipped("jealousy").defaultChoice().id());
        for (final String name : SHIPPED.subList(0, 5))
        {
            assertFalse(shipped(name).personal(), name + " is a colony event");
        }
    }

    @Test
    void refusesFilesThatCannotWork()
    {
        final String one = "{\"choices\":[{\"id\":\"a\",\"default\":true}]}";
        final String noDefault = "{\"choices\":[{\"id\":\"a\"},{\"id\":\"b\"}]}";
        final String twoDefaults = "{\"choices\":[{\"id\":\"a\",\"default\":true},{\"id\":\"b\",\"default\":true}]}";
        final String longWindow = "{\"window_days\":31,\"choices\":[{\"id\":\"a\",\"default\":true},{\"id\":\"b\"}]}";
        for (final String bad : List.of(one, noDefault, twoDefaults, longWindow, "{}"))
        {
            boolean refused = false;
            try
            {
                EventDef.parse("test:bad", json(bad));
            }
            catch (final IllegalArgumentException expected)
            {
                refused = true;
            }
            assertTrue(refused, bad);
        }
    }

    @Test
    void validatorReportsUnbalancedAndUnknown()
    {
        final EventDef def = EventDef.parse("test:event", json("{\"choices\":["
            + "{\"id\":\"free_lunch\",\"effects\":[{\"type\":\"happiness\",\"targets\":[\"a\"],\"points\":5}]},"
            + "{\"id\":\"typo\",\"default\":true,\"requires\":[{\"type\":\"mood\"}],"
            + " \"effects\":[{\"type\":\"hapiness\"},{\"type\":\"stat\",\"stat\":\"loyalty\",\"from\":[\"a\"],\"to\":[\"leader\"],\"add\":-5},"
            + "              {\"type\":\"stat\",\"stat\":\"tension\",\"between\":[\"a\",\"b\"],\"add\":-10}]}]}"));
        final List<String> problems = def.problems();
        assertTrue(problems.contains("balance: choice 'free_lunch' has no downside"), problems.toString());
        assertTrue(problems.contains("choice 'typo': unknown effect type 'hapiness'"), problems.toString());
        assertTrue(problems.contains("choice 'typo': unknown requirement type 'mood'"), problems.toString());
        assertTrue(problems.contains("choice 'typo': the default choice must not have requirements"), problems.toString());
        // Lower tension counts as an upside and lost loyalty as a downside, so 'typo' is balanced.
        assertFalse(problems.stream().anyMatch(p -> p.startsWith("balance: choice 'typo'")), problems.toString());
    }

    @Test
    void defaultsFillInTranslationKeysAndWindow()
    {
        final EventDef def = EventDef.parse("mypack:feud", json("{\"choices\":[{\"id\":\"a\",\"default\":true},{\"id\":\"b\"}]}"));
        assertEquals(2, def.windowDays());
        assertEquals("event.mypack.feud.title", def.title());
        assertEquals("event.mypack.feud.a", def.choice("a").label());
        assertEquals("event.mypack.feud.b.hint", def.choice("b").hint());
    }
}
