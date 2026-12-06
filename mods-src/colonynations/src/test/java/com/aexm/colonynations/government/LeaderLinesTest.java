package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.LeaderLineSet;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.nation.Nation;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Leader dialogue lines (spec 01 section 5.3; docs/government/design.md section 17). */
class LeaderLinesTest
{
    private static final Content C = TestContent.get();

    private static JsonObject lang() throws IOException
    {
        Path p = Path.of("src/main/resources/assets/colonynations/lang/en_us.json");
        if (!Files.exists(p))
        {
            p = Path.of("mods-src/colonynations").resolve(p);
        }
        return JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void everyGovernmentHasThirtyLinesAcrossEveryContextAndBand() throws IOException
    {
        final JsonObject lang = lang();
        assertEquals(13, C.governments.size());
        for (final String g : C.governments.keySet())
        {
            final LeaderLineSet set = C.leaderLines.get(g);
            assertNotNull(set, g);
            assertTrue(set.lines.size() >= 30, g + " has " + set.lines.size());
            for (final String context : LeaderLines.CONTEXTS)
            {
                if ("greeting".equals(context))
                {
                    for (final String band : LeaderLines.BANDS)
                    {
                        assertFalse(LeaderLines.governmentLines(C, g, context, band).isEmpty(), g + " greeting " + band);
                    }
                }
                else
                {
                    assertFalse(LeaderLines.governmentLines(C, g, context, null).isEmpty(), g + " " + context);
                }
            }
            for (final LeaderLineSet.Line l : set.lines)
            {
                assertTrue(lang.has(set.key(l)), set.key(l));
            }
        }
    }

    @Test
    void everyLeaderTraitHasItsVariantsAndNothingWasDropped() throws IOException
    {
        final JsonObject lang = lang();
        for (final String t : C.leaderTraits.keySet())
        {
            for (final String context : List.of("greeting", "accept", "refuse"))
            {
                final List<String> lines = LeaderLines.traitLines(C, List.of(t), context, null);
                assertFalse(lines.isEmpty(), t + " " + context);
                lines.forEach(k -> assertTrue(lang.has(k), k));
            }
        }
        assertTrue(C.problems.stream().noneMatch(p -> p.startsWith("leader lines")), C.problems.toString());
    }

    @Test
    void linesThatNameAnInstitutionCiteItsHistoricalBasisSection()
    {
        int cited = 0;
        for (final LeaderLineSet set : C.leaderLines.values())
        {
            for (final LeaderLineSet.Line l : set.lines)
            {
                if (set.trait != null)
                {
                    assertTrue(l.institutions.isEmpty() && l.basis.isEmpty(), "trait lines make no historical claim: " + set.key(l));
                    continue;
                }
                for (final String inst : l.institutions)
                {
                    final var found = C.governments.get(set.government).institutions.stream().filter(i -> i.id.equals(inst)).findFirst().orElseThrow();
                    assertTrue(l.basis.contains("basis-" + set.government + " " + found.source), set.key(l));
                    cited++;
                }
            }
        }
        assertTrue(cited > 100, "most governments' lines speak through their institutions: " + cited);
    }

    @Test
    void theSpecExamplesAreThere()
    {
        // Spec 01 section 5.3: a Polis envoy says the Assembly must vote; a Jarl refers the matter to the next Thing;
        // a Doge defers to the Great Council; a Sapa offers goods from the storehouses rather than coin.
        assertTrue(cites("polis", "refuse", "assembly"));
        assertTrue(cites("jarldom", "refuse", "the_thing"));
        assertTrue(cites("merchant_republic", "refuse", "great_council"));
        assertTrue(cites("sapa_empire", "accept", "storehouse_network"));
        assertTrue(cites("sapa_empire", "accept", "no_internal_market"));
    }

    private static boolean cites(final String government, final String context, final String institution)
    {
        return C.leaderLines.get(government).lines.stream().anyMatch(l -> context.equals(l.context) && l.institutions.contains(institution));
    }

    @Test
    void contentDropsALineWhoseBasisDoesNotMatch()
    {
        final Content.Builder b = new Content.Builder();
        b.add("governments", "polis", JsonParser.parseString("{\"institutions\":[{\"id\":\"assembly\",\"source\":\"S1\"}]}"));
        b.add("leader_lines", "polis", JsonParser.parseString("{\"government\":\"polis\",\"lines\":["
            + "{\"id\":\"refuse_1\",\"context\":\"refuse\",\"institutions\":[\"assembly\"],\"basis\":[\"basis-polis S1\"]},"
            + "{\"id\":\"refuse_2\",\"context\":\"refuse\",\"institutions\":[\"assembly\"],\"basis\":[\"basis-polis S9\"]},"
            + "{\"id\":\"refuse_3\",\"context\":\"refuse\",\"institutions\":[\"senate\"],\"basis\":[\"basis-polis S1\"]}]}"));
        b.add("leader_lines", "trait_nobody", JsonParser.parseString("{\"trait\":\"nobody\",\"lines\":[{\"id\":\"accept_1\",\"context\":\"accept\"}]}"));
        final Content c = b.build();
        assertEquals(List.of("refuse_1"), c.leaderLines.get("polis").lines.stream().map(l -> l.id).toList());
        assertFalse(c.leaderLines.containsKey("trait_nobody"));
        assertEquals(3, c.problems.stream().filter(p -> p.startsWith("leader lines")).count(), c.problems.toString());
    }

    @Test
    void standingsMapToThreeBands()
    {
        assertEquals("hostile", LeaderLines.band(Standing.HOSTILE));
        assertEquals("hostile", LeaderLines.band(Standing.UNFRIENDLY));
        assertEquals("neutral", LeaderLines.band(Standing.COLD));
        assertEquals("neutral", LeaderLines.band(Standing.NEUTRAL));
        assertEquals("neutral", LeaderLines.band(Standing.CORDIAL));
        assertEquals("warm", LeaderLines.band(Standing.FRIENDLY));
        assertEquals("warm", LeaderLines.band(Standing.ALLIED));
        assertEquals("neutral", LeaderLines.band(null));
    }

    @Test
    void theLeaderPicksFromTheGovernmentAndSometimesFromTheirTraits()
    {
        final Nation n = GovTestNations.ai(C, "jarldom");
        n.gov.leaderTraits.clear();
        final String once = LeaderLines.pick(C, n, "refuse", null, 7);
        assertEquals(once, LeaderLines.pick(C, n, "refuse", null, 7), "same salt, same line");
        assertTrue(once.startsWith("colonynations.leader_line.jarldom.refuse_"), once);
        final String greeting = LeaderLines.pick(C, n, "greeting", "warm", 7);
        assertTrue(greeting.startsWith("colonynations.leader_line.jarldom.greeting_warm_"), greeting);
        n.gov.leaderTraits.add("paranoid");
        int trait = 0;
        for (long salt = 0; salt < 3000; salt++)
        {
            final String k = LeaderLines.pick(C, n, "accept", null, salt);
            assertTrue(k.startsWith("colonynations.leader_line.jarldom.accept_") || k.startsWith("colonynations.leader_line.trait_paranoid.accept_"), k);
            trait += k.contains("trait_paranoid") ? 1 : 0;
        }
        // TRAIT_CHANCE 0.3: 900 of 3000 expected; the binomial standard deviation is sqrt(3000 x 0.3 x 0.7) = 25.
        assertTrue(trait > 800 && trait < 1000, "trait lines " + trait);
        assertNull(LeaderLines.pick(C, n, "bribe", null, 1), "no such context");
        n.government = null;
        n.gov.leaderTraits.clear();
        assertNull(LeaderLines.pick(C, n, "accept", null, 1), "no government, no traits: nothing to say");
    }
}
