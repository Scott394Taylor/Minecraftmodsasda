package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovTraitDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.LeaderTraitDef;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The content validator of spec 01 (deliverable 9) and the shared rules (00, Rule 1), for the parts Phase 1 ships:
 * every institution cites a Historical Basis entry of its government's model; the jizya appears only on the
 * Sultanate; captive labour only where the appendix documents it; counts; every trait has a benefit and a drawback.
 */
class GovernmentContentTest
{
    private final Content content = TestContent.get();

    private static String basis() throws IOException
    {
        Path p = Path.of("docs/government/historical-basis.md");
        if (!Files.isRegularFile(p))
        {
            p = Path.of("mods-src/colonynations").resolve(p);
        }
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    @Test
    void thirteenGovernmentsSixteenTraitsTwelveLeaderTraits()
    {
        assertEquals(Set.of("monarchy", "jarldom", "shogunate", "pharaonic_throne", "sapa_empire", "polis", "merchant_republic", "clan_chiefdom",
            "holy_lordship", "ecclesiastical_principality", "mining_free_town", "military_order_state", "sultanate"), content.governments.keySet());
        assertTrue(content.govTraits.size() >= 16, "spec: at least 16 government traits");
        assertTrue(content.leaderTraits.size() >= 12, "spec: at least 12 leader traits");
        assertTrue(content.problems.isEmpty(), content.problems.toString());
    }

    @Test
    void everyInstitutionCitesItsGovernmentsHistoricalBasis() throws IOException
    {
        final String basis = basis();
        for (final GovernmentDef g : content.governments.values())
        {
            assertEquals("basis-" + g.id, g.basis, g.id);
            final String anchor = "<a id=\"" + g.basis + "\"></a>";
            assertTrue(basis.contains(anchor), g.id + ": no Historical Basis section");
            String section = basis.substring(basis.indexOf(anchor) + anchor.length());
            final int next = section.indexOf("<a id=\"basis-");
            section = next < 0 ? section : section.substring(0, next);
            assertFalse(g.institutions.isEmpty(), g.id + " has institutions");
            for (final GovernmentDef.Institution i : g.institutions)
            {
                assertNotNull(i.source, g.id + "/" + i.id);
                assertTrue(section.contains("\n- " + i.source + " "), g.id + "/" + i.id + " cites " + i.source + ", which its section does not list");
            }
        }
    }

    /**
     * Phase 7 part 3b (design section 26): every institution says whether it acts in play, and the institution audit
     * (docs/government/institution-audit.md) lists each one with the same status and source.
     */
    @Test
    void everyInstitutionHasAStatusAndTheAuditAgrees() throws IOException
    {
        Path p = Path.of("docs/government/institution-audit.md");
        if (!Files.isRegularFile(p))
        {
            p = Path.of("mods-src/colonynations").resolve(p);
        }
        final java.util.Map<String, String> audit = new java.util.HashMap<>();
        final java.util.regex.Pattern row = java.util.regex.Pattern.compile("^\\| (\\w+) \\| (\\w+) \\| (S\\d+) \\| (mechanic|office|planned|waits 0[3-8]) \\|.*");
        for (final String line : Files.readAllLines(p, StandardCharsets.UTF_8))
        {
            final java.util.regex.Matcher m = row.matcher(line);
            if (m.matches())
            {
                assertNull(audit.put(m.group(1) + "/" + m.group(2), m.group(3) + " " + m.group(4)), "audit lists " + m.group(1) + "/" + m.group(2) + " twice");
            }
        }
        int count = 0;
        for (final GovernmentDef g : content.governments.values())
        {
            for (final GovernmentDef.Institution i : g.institutions)
            {
                count++;
                assertTrue(GovernmentDef.Institution.STATUSES.contains(i.status), g.id + "/" + i.id + ": status " + i.status);
                if ("waits".equals(i.status))
                {
                    assertTrue(i.module != null && i.module.matches("0[3-8]"), g.id + "/" + i.id + ": waits for module " + i.module);
                }
                final String want = i.source + " " + ("waits".equals(i.status) ? "waits " + i.module : i.status);
                assertEquals(want, audit.get(g.id + "/" + i.id), g.id + "/" + i.id + " in docs/government/institution-audit.md");
            }
        }
        assertEquals(count, audit.size(), "the audit lists exactly the institutions in the data");
    }

    @Test
    void theJizyaIsOnlyOnTheSultanate()
    {
        for (final GovernmentDef g : content.governments.values())
        {
            final boolean has = g.institutions.stream().anyMatch(i -> i.id.contains("jizya"));
            assertEquals(g.id.equals("sultanate"), has, g.id);
        }
    }

    @Test
    void captiveLabourOnlyWhereDocumented()
    {
        // Historical Basis, "Captive labour": Jarldom (thralls), Polis (state mines), Pharaonic Throne (labelled, exchange only).
        for (final GovernmentDef g : content.governments.values())
        {
            if (Set.of("jarldom", "polis", "pharaonic_throne").contains(g.id))
            {
                assertNotNull(g.captiveLabor, g.id);
                assertFalse(g.captiveLabor.exits.isEmpty(), g.id + ": a captive always has a way out (spec 1.5)");
            }
            else
            {
                assertNull(g.captiveLabor, g.id);
            }
        }
    }

    @Test
    void everyTraitHasABenefitAndADrawback()
    {
        for (final GovTraitDef t : content.govTraits.values())
        {
            assertFalse(t.benefits.isEmpty(), t.id);
            assertFalse(t.drawbacks.isEmpty(), t.id);
        }
        for (final LeaderTraitDef t : content.leaderTraits.values())
        {
            assertFalse(t.benefits.isEmpty(), t.id);
            assertFalse(t.drawbacks.isEmpty(), t.id);
            for (final String x : t.excludes)
            {
                assertTrue(content.leaderTraits.get(x).excludes.contains(t.id), t.id + " and " + x + " exclude each other both ways");
            }
        }
    }

    @Test
    void everyCultureHasGovernmentsAndEveryGovernmentHasACulture()
    {
        final java.util.HashSet<String> reachable = new java.util.HashSet<>();
        content.cultures.values().forEach(c -> {
            assertFalse(c.governments.isEmpty(), c.id);
            reachable.addAll(c.governments.keySet());
        });
        assertEquals(content.governments.keySet(), reachable);
    }
}
