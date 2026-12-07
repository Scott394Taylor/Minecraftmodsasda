package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TraditionDef;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion data (spec 07; docs/religion/design.md section 2): the nine traditions load, every government has exactly one
 * state religion, every basis cites an anchor of Historical Basis section 20 and F ids that its subsection cites and the
 * source list holds (the Java twin of {@code religion_checks}), ethnic traditions have no missionary or apostle, and no
 * religion text quotes scripture (design 11.3; GameTest 6's twin on the shipped lang file).
 */
class TraditionsContentTest
{
    private final Content content = TestContent.get();

    private static String read(final String rel) throws IOException
    {
        Path p = Path.of(rel);
        if (!Files.isRegularFile(p))
        {
            p = Path.of("mods-src/colonynations").resolve(p);
        }
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    @Test
    void nineTraditionsAndOneStateReligionPerGovernment()
    {
        assertEquals(Set.of("latin_christianity", "utraquism", "norse", "shinbutsu", "egyptian", "inca", "greek", "classic_maya", "islam"),
            content.traditions.keySet());
        assertTrue(content.problems.stream().noneMatch(p -> p.startsWith("tradition")), content.problems.toString());
        final Map<String, String> expected = Map.ofEntries(Map.entry("monarchy", "latin_christianity"),
            Map.entry("merchant_republic", "latin_christianity"), Map.entry("ecclesiastical_principality", "latin_christianity"),
            Map.entry("clan_chiefdom", "latin_christianity"), Map.entry("mining_free_town", "latin_christianity"),
            Map.entry("military_order_state", "latin_christianity"), Map.entry("jarldom", "norse"), Map.entry("shogunate", "shinbutsu"),
            Map.entry("pharaonic_throne", "egyptian"), Map.entry("sapa_empire", "inca"), Map.entry("polis", "greek"),
            Map.entry("holy_lordship", "classic_maya"), Map.entry("sultanate", "islam"));
        for (final String g : content.governments.keySet())
        {
            assertEquals(expected.get(g), Religion.stateReligionFor(content, g), "design 2.2: " + g);
            int owners = 0;
            for (final TraditionDef t : content.traditions.values())
            {
                owners += t.governments.containsKey(g) ? 1 : 0;
            }
            assertEquals(1, owners, g);
        }
    }

    @Test
    void ethnicTraditionsSendNobodyAndSpreadRowsBelongToTheirOwnGovernments()
    {
        for (final TraditionDef t : content.traditions.values())
        {
            if (t.ethnic())
            {
                assertTrue(t.missionary.isEmpty() && t.apostle.isEmpty(), "design 2.3 rule 2: " + t.id);
            }
            for (final String g : t.missionary.keySet())
            {
                assertTrue(t.governments.containsKey(g), t.id + " missionary " + g);
            }
            for (final String g : t.apostle.keySet())
            {
                assertTrue(t.governments.containsKey(g), t.id + " apostle " + g);
            }
            assertNotNull(t.clergyFor("any"), t.id + " has a default clergy title");
        }
        // Sources corrected the spec (design 2.1, D-R7, D-R8): the Shogunate sent no missionaries; Ottoman dervishes only
        // to own or conquered land.
        assertTrue(content.traditions.get("shinbutsu").missionary.isEmpty());
        assertEquals("own_and_conquered", content.traditions.get("islam").scope);
        assertEquals(1.5, content.traditions.get("latin_christianity").compatibilityWith("utraquism"), 1e-9);
        assertEquals(1.0, content.traditions.get("norse").compatibilityWith("islam"), 1e-9);
    }

    @Test
    void everyBasisCitesSection20() throws IOException
    {
        final String basis = read("docs/religion/historical-basis.md");
        final Set<String> sources = new HashSet<>();
        final Matcher m = Pattern.compile("(?m)^- (F\\d+) ").matcher(basis);
        while (m.find())
        {
            sources.add(m.group(1));
        }
        assertEquals(248, sources.size(), "F1-F248");
        int checked = 0;
        for (final TraditionDef t : content.traditions.values())
        {
            assertTrue(basis.contains("<a id=\"basis-religion-" + t.id + "\"></a>"), t.id);
            for (final String b : t.governments.values())
            {
                checked += cites(basis, sources, t.id, b);
            }
            for (final Map<String, TraditionDef.Role> group : java.util.List.of(t.clergy, t.missionary, t.apostle))
            {
                for (final TraditionDef.Role r : group.values())
                {
                    checked += cites(basis, sources, t.id, r.basis);
                }
            }
            // Phase 5a part 4 (design 23): the rites the clergy officiate, and each government's exception.
            for (final TraditionDef.RiteRow r : t.rites.values())
            {
                checked += cites(basis, sources, t.id, r.basis);
                for (final String b : r.except.values())
                {
                    checked += cites(basis, sources, t.id, b);
                }
            }
        }
        assertTrue(checked > 50, "checked " + checked);
    }

    private static int cites(final String basis, final Set<String> sources, final String id, final String one)
    {
        final String[] parts = one.split(" ");
        final String mark = "<a id=\"" + parts[0] + "\"></a>";
        assertTrue(basis.contains(mark), id + ": anchor " + parts[0]);
        final String section = basis.split(Pattern.quote(mark), 2)[1].split("<a id=\"basis-", 2)[0];
        assertTrue(parts.length > 1, id + ": " + one + " names no source");
        for (int i = 1; i < parts.length; i++)
        {
            assertTrue(sources.contains(parts[i]), id + ": " + parts[i] + " not in the source list");
            assertTrue(Pattern.compile("\\b" + parts[i] + "\\b").matcher(section).find(), id + ": " + parts[0] + " does not cite " + parts[i]);
        }
        return parts.length - 1;
    }

    @Test
    void noReligionTextQuotesScripture() throws IOException
    {
        final JsonObject lang = JsonParser.parseString(read("src/main/resources/assets/colonynations/lang/en_us.json")).getAsJsonObject();
        final Pattern verse = Pattern.compile("\\b\\d{1,3}:\\d{1,3}\\b");
        final Pattern quote = Pattern.compile("[\"“‘]([^\"“”‘’]+)[\"”’]");
        int seen = 0;
        for (final String key : lang.keySet())
        {
            if (!key.startsWith("colonynations.religion.") && !key.startsWith("colonynations.codex.religion."))
            {
                continue;
            }
            seen++;
            final String text = lang.get(key).getAsString();
            assertFalse(verse.matcher(text).find(), key + ": chapter-and-verse reference");
            final Matcher q = quote.matcher(text);
            while (q.find())
            {
                assertTrue(q.group(1).trim().split("\\s+").length <= 12, key + ": quotation of more than 12 words");
            }
        }
        assertTrue(seen >= 30, "religion lang keys " + seen);
        for (final TraditionDef t : content.traditions.values())
        {
            assertTrue(lang.has(t.codex) && lang.has(t.name) && lang.has(t.generic), t.id);
        }
    }
}
