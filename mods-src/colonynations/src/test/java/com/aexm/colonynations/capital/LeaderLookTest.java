package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.NameList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The AI faction leader's own skin (docs/capitals/design.md 15.27, Scott 2026-12-08). */
class LeaderLookTest
{
    private static final Path ASSETS = Path.of("src/main/resources/assets/colonynations");

    @AfterEach
    void reset()
    {
        LeaderLook.reset();
        LeaderCitizen.enabled = true;
    }

    @Test
    void everyCultureAndGovernmentHasALookWithEverySkin()
    {
        final Content content = TestContent.get();
        assertEquals(new TreeSet<>(content.cultures.keySet()), new TreeSet<>(LeaderLook.CULTURES), "a culture without leader skins");
        assertEquals(new TreeSet<>(content.governments.keySet()), new TreeSet<>(LeaderLook.GOVERNMENTS), "a government without leader skins");
        int files = 0;
        for (final String c : LeaderLook.CULTURES)
        {
            for (final String g : LeaderLook.GOVERNMENTS)
            {
                final String path = LeaderLook.path(c, g);
                assertEquals("leader_" + c + "_" + g, path);
                assertEquals("colonynations:" + path, LeaderLook.modelId(c, g));
                for (final boolean female : new boolean[] {false, true})
                {
                    for (final String tone : LeaderLook.TONES)
                    {
                        final Path png = ASSETS.resolve(LeaderLook.texture(path, female, tone));
                        assertTrue(Files.isRegularFile(png), "missing " + png);
                        files++;
                    }
                }
            }
        }
        assertEquals(520, files);
    }

    @Test
    void theTexturePathKeepsTheDefaultStyleAndTheTone()
    {
        final String t = LeaderLook.texture("leader_northfolk_jarldom", true, "_d");
        assertEquals("textures/entity/citizen/default/leader/leader_northfolk_jarldom_f_d.png", t);
        assertTrue(t.contains("default") && t.contains("_d"), "MineColonies recomputes a texture whose path lacks the style or tone");
        assertEquals("_b", LeaderLook.tone("_x"));
        assertEquals("_b", LeaderLook.tone(null));
    }

    @Test
    void anUnknownCultureOrGovernmentHasNoLookAndTheSwitchHidesThem()
    {
        assertNull(LeaderLook.path("atlantis", "jarldom"));
        assertNull(LeaderLook.modelId("northfolk", "council"));
        LeaderLook.publish(Map.of(7, "colonynations:leader_northfolk_jarldom"));
        assertEquals("colonynations:leader_northfolk_jarldom", LeaderLook.forColony(7));
        assertNull(LeaderLook.forColony(8));
        LeaderLook.enabled = false;
        assertNull(LeaderLook.forColony(7));
    }

    @Test
    void everyLeaderNameHasASexAndTheLeaderIsChosenToMatch()
    {
        final Content content = TestContent.get();
        for (final NameList list : content.nameLists.values())
        {
            assertFalse(list.leaderFemale.isEmpty(), list.id + ": no women's names");
            assertTrue(list.leaderFirst.containsAll(list.leaderFemale), list.id + ": a woman's name not in leaderFirst");
            assertTrue(list.leaderFemale.size() < list.leaderFirst.size(), list.id + ": no men's names");
        }
        final NameList north = content.nameLists.get("northfolk");
        assertEquals(Boolean.TRUE, LeaderCitizen.femaleName(north.leaderFirst, north.leaderFemale, "Ingrid Skarsson"));
        assertEquals(Boolean.FALSE, LeaderCitizen.femaleName(north.leaderFirst, north.leaderFemale, "Eirik Frostborn"));
        assertNull(LeaderCitizen.femaleName(north.leaderFirst, north.leaderFemale, "Elder"));

        final List<LeaderCitizen.Candidate> cs = List.of(
            new LeaderCitizen.Candidate(1, "u1", false, false, true, false, true, false),
            new LeaderCitizen.Candidate(2, "u2", false, false, false, false, false, true),
            new LeaderCitizen.Candidate(3, "u3", false, false, true, false, false, true));
        assertEquals(3, LeaderCitizen.choose(cs, null, Boolean.TRUE).id(), "a jobless woman before a working one");
        assertEquals(3, LeaderCitizen.choose(cs, "u1", Boolean.TRUE).id(), "a seated man gives way to a woman for Ingrid");
        assertEquals(1, LeaderCitizen.choose(cs, "u1", Boolean.FALSE).id());
        assertEquals(1, LeaderCitizen.choose(cs, "u1", null).id());
        final List<LeaderCitizen.Candidate> men = List.of(new LeaderCitizen.Candidate(4, "u4", false, false, true, false, false, false));
        assertEquals(4, LeaderCitizen.choose(men, null, Boolean.TRUE).id(), "no woman: anyone");
    }
}
