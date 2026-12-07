package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TraditionDef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 5a part 4 (docs/religion/design.md section 23; D-R4, D-R43): the faith factor Colony Relations adds to
 * its affinity baseline, and which clergy officiate weddings and funerals.
 */
class RitesTest
{
    private static final Content C = TestContent.get();
    private static final String LATIN = "latin_christianity";
    private static final String UTRAQUISM = "utraquism";
    private static final String ISLAM = "islam";
    private static final String SHINBUTSU = "shinbutsu";
    private static final String NORSE = "norse";

    private static TraditionDef t(final String id)
    {
        return C.traditions.get(id);
    }

    @Test
    void sameFaithDrawsTogetherOthersMildlyApartUnknownCountsNothing()
    {
        assertEquals(1.0, Rites.affinity(C, ISLAM, ISLAM), 1e-9);
        assertEquals(-1.0, Rites.affinity(C, ISLAM, LATIN), 1e-9);
        assertEquals(-1.0, Rites.affinity(C, NORSE, SHINBUTSU), 1e-9);
        // Latin Christianity and Utraquism share a family (conversion compatibility 1.5): less apart.
        assertEquals(-1.0 / 1.5, Rites.affinity(C, LATIN, UTRAQUISM), 1e-9);
        assertEquals(-1.0 / 1.5, Rites.affinity(C, UTRAQUISM, LATIN), 1e-9);
        assertEquals(0.0, Rites.affinity(C, null, ISLAM), 1e-9);
        assertEquals(0.0, Rites.affinity(C, ISLAM, ""), 1e-9);
        // An id no datapack defines still counts as a different faith, never as a ban.
        assertEquals(-1.0, Rites.affinity(C, ISLAM, "unknown_faith"), 1e-9);
    }

    @Test
    void ritesFollowTheSourcesTraditionByTradition()
    {
        // Design 23.2: weddings and funerals only where a source read says the clergy officiated them.
        final Map<String, String> table = new TreeMap<>();
        for (final TraditionDef def : C.traditions.values())
        {
            table.put(def.id, (Rites.officiates(def, null, Rites.WEDDING) ? "W" : "-") + (Rites.officiates(def, null, Rites.FUNERAL) ? "F" : "-"));
        }
        assertEquals(Map.of(
            LATIN, "WF", UTRAQUISM, "W-", ISLAM, "WF", SHINBUTSU, "-F", NORSE, "--",
            "egyptian", "--", "inca", "--", "greek", "--", "classic_maya", "--"), table);
    }

    @Test
    void theGaelicClanChiefdomKeepsSecularMarriageButBuriesInTheParish()
    {
        assertFalse(Rites.officiates(t(LATIN), "clan_chiefdom", Rites.WEDDING));
        assertTrue(Rites.officiates(t(LATIN), "clan_chiefdom", Rites.FUNERAL));
        assertTrue(Rites.officiates(t(LATIN), "monarchy", Rites.WEDDING));
        assertFalse(Rites.officiates(t(LATIN), "monarchy", "baptism"));
        assertFalse(Rites.officiates(null, "monarchy", Rites.WEDDING));
    }

    @Test
    void aRowWithoutABasisIsDropped()
    {
        final TraditionDef def = new TraditionDef();
        def.id = "test";
        final TraditionDef.RiteRow row = new TraditionDef.RiteRow();
        row.except = null;
        def.rites.put(Rites.WEDDING, row);
        final TraditionDef.RiteRow ok = new TraditionDef.RiteRow();
        ok.basis = "basis-religion-test F1";
        ok.except = null;
        def.rites.put(Rites.FUNERAL, ok);
        def.repair();
        assertFalse(Rites.officiates(def, null, Rites.WEDDING));
        assertTrue(Rites.officiates(def, "any", Rites.FUNERAL));
        assertTrue(def.rites.get(Rites.FUNERAL).except.isEmpty());
    }

    @Test
    void onlyASharedFaithIsMarriedInAndOnlyTheStateReligionsClergyServe()
    {
        assertEquals(ISLAM, Rites.weddingFaith(ISLAM, ISLAM));
        assertNull(Rites.weddingFaith(ISLAM, LATIN));
        assertNull(Rites.weddingFaith(null, null));
        assertNull(Rites.weddingFaith("", ""));
        assertTrue(Rites.serves(ISLAM, ISLAM));
        assertFalse(Rites.serves(LATIN, UTRAQUISM));
        assertFalse(Rites.serves(null, ISLAM));
        assertFalse(Rites.serves(ISLAM, null));
    }

    @Test
    void theOfficiantIsTheFirstHiredOfTheHighestTemple()
    {
        final Rites.Candidate a = new Rites.Candidate(7, "Ada", 2, 0);
        final Rites.Candidate b = new Rites.Candidate(3, "Bo", 4, 1);
        final Rites.Candidate c = new Rites.Candidate(9, "Cy", 4, 0);
        final Rites.Candidate d = new Rites.Candidate(2, "Di", 4, 0);
        assertEquals(d, Rites.choose(List.of(a, b, c, d)));
        assertEquals(b, Rites.choose(List.of(a, b)));
        assertNull(Rites.choose(List.of()));
        assertNull(Rites.choose(null));
    }

    @Test
    void settingsDefaultOnAndResetRestoresThem()
    {
        Rites.settings = new Rites.Settings(false);
        Religion.reset();
        assertTrue(Rites.settings.enabled());
    }
}
