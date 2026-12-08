package com.aexm.colonynations.ledger.imc;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Realm Ledger Phase 3b (docs/ledger/design.md section 13, D-L26): the IMC contract other mods register pages with. */
class ImcContractTest
{
    private static Map<String, Object> valid()
    {
        final Map<String, Object> m = new HashMap<>();
        m.put("api", 1);
        m.put("chapter", "logistics");
        m.put("page", "cover");
        final BiFunction<Object, Map<String, String>, List<Map<String, Object>>> provider = (p, c) -> List.of();
        m.put("provider", provider);
        return m;
    }

    @Test
    void aVersionOnePageForLogisticsOrPeopleIsAccepted()
    {
        assertNull(ImcContract.problem(valid()));
        final Map<String, Object> people = valid();
        people.put("chapter", "people");
        people.put("page", "family");
        people.put("parent", "cover");
        assertNull(ImcContract.problem(people));
        assertEquals("cover", ImcContract.parent(people));
        assertNull(ImcContract.parent(valid()), "a cover has no parent");
    }

    @Test
    void otherChaptersVersionsAndShapesAreRefused()
    {
        assertNotNull(ImcContract.problem("not a map"));
        final Map<String, Object> v2 = valid();
        v2.put("api", 2);
        assertNotNull(ImcContract.problem(v2));
        for (final String chapter : List.of("government", "diplomacy", "today", "settings", "nowhere"))
        {
            final Map<String, Object> m = valid();
            m.put("chapter", chapter);
            assertNotNull(ImcContract.problem(m), chapter + " belongs to Colony Nations");
        }
        final Map<String, Object> badPage = valid();
        badPage.put("page", "Bad/Page");
        assertNotNull(ImcContract.problem(badPage));
        final Map<String, Object> noProvider = valid();
        noProvider.put("provider", "x");
        assertNotNull(ImcContract.problem(noProvider));
        final Map<String, Object> badParent = valid();
        badParent.put("parent", 3);
        assertNotNull(ImcContract.problem(badParent));
    }

    @Test
    void stylesAndActionsAreKeptInBounds()
    {
        assertEquals(3, ImcContract.style(3));
        assertEquals(0, ImcContract.style(9));
        assertEquals(0, ImcContract.style("1"));
        assertEquals("ship:12", ImcContract.action("ship:12"));
        assertEquals("", ImcContract.action("client:territory_map"), "another mod cannot send the book's own client actions");
        assertEquals("", ImcContract.action("x".repeat(201)));
        assertEquals("", ImcContract.action(5));
    }
}
