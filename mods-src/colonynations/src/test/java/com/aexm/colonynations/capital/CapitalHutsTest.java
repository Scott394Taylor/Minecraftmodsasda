package com.aexm.colonynations.capital;

import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Capitals Phase 4 (docs/capitals/design.md 6.1, 6.3, 15.7): the six capital huts' names, the forms and packs the Java
 * side knows (against the generator's digests), and the placement and standing rules.
 */
class CapitalHutsTest
{
    private static final String DIM = "minecraft:overworld";
    /** MineColonies 1.1.1420 {@code api/entity/citizen/Skill.java}. */
    private static final Set<String> SKILLS = Set.of("Athletics", "Dexterity", "Strength", "Agility", "Stamina", "Mana", "Adaptability", "Focus",
        "Creativity", "Knowledge", "Intelligence");

    private static Nation faction(final WorldState st, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        st.nations.put(id, n);
        return n;
    }

    private static Settlement colony(final WorldState st, final Nation n, final String id, final int colonyId)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.colonyId = colonyId;
        s.state = SettlementState.REAL;
        s.playerOwned = !n.isAi();
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    @Test
    void namesFollowTheTemplesPatternAndAreUnique()
    {
        final Set<String> blocks = new HashSet<>();
        final Set<String> jobs = new HashSet<>();
        for (final String hut : CapitalHuts.HUTS)
        {
            assertEquals("cn_" + hut, CapitalHuts.type(hut));
            assertEquals(hut, CapitalHuts.hutOfType(CapitalHuts.type(hut)));
            assertEquals(hut, CapitalHuts.hutOfJob(CapitalHuts.job(hut)));
            assertTrue(blocks.add(CapitalHuts.block(hut)), hut);
            assertTrue(jobs.add(CapitalHuts.job(hut)), hut);
            assertTrue(CapitalHuts.block(hut).matches("blockhut[a-z]+"), CapitalHuts.block(hut));
            final List<String> skills = CapitalHuts.skills(hut);
            assertEquals(2, skills.size());
            assertTrue(SKILLS.containsAll(skills), skills.toString());
            assertNotEquals(skills.get(0), skills.get(1));
            assertFalse(CapitalHuts.model(hut).isEmpty());
        }
        assertEquals("blockhutluxuryworkshop", CapitalHuts.block(CapitalHuts.LUXURY_WORKSHOP));
        assertNull(CapitalHuts.hutOfType("cn_temple"));
        assertEquals(6, CapitalHuts.HUTS.size());
    }

    /** Design 6.1 and tools/capitalgen/huts.py: steward and artisan 1, 2 from level 3; the others 1; housing in two. */
    @Test
    void workersAndHousingFollowTheDesign()
    {
        final int[] two = {1, 1, 2, 2, 2};
        for (int l = 1; l <= 5; l++)
        {
            assertEquals(two[l - 1], CapitalHuts.workers(CapitalHuts.PALACE, l));
            assertEquals(two[l - 1], CapitalHuts.workers(CapitalHuts.LUXURY_WORKSHOP, l));
            assertEquals(1, CapitalHuts.workers(CapitalHuts.FEAST_HALL, l));
        }
        assertEquals(0, CapitalHuts.workers(CapitalHuts.PALACE, 0));
        assertTrue(CapitalHuts.houses(CapitalHuts.PALACE));
        assertTrue(CapitalHuts.houses(CapitalHuts.ENVOY_HALL));
        assertFalse(CapitalHuts.houses(CapitalHuts.TREASURY));
        // Residents per level (design 5.2, 6.1; tools/capitalgen/huts.py "beds"): Palace 2 x L, Envoy Hall L, none elsewhere.
        for (int l = 1; l <= 5; l++)
        {
            assertEquals(2 * l, CapitalHuts.beds(CapitalHuts.PALACE, l));
            assertEquals(l, CapitalHuts.beds(CapitalHuts.ENVOY_HALL, l));
            for (final String hut : CapitalHuts.HUTS)
            {
                assertEquals(CapitalHuts.houses(hut), CapitalHuts.beds(hut, l) > 0, hut);
            }
        }
        assertEquals(0, CapitalHuts.beds(CapitalHuts.PALACE, 0), "placed, not built");
        assertEquals(10, CapitalHuts.beds(CapitalHuts.PALACE, 9), "levels above 5 count as 5");
    }

    /**
     * Phase 4 part 5 (design 15.11): every government in the datapack has a name for every hut in the lang file, the key
     * the Government page asks for; a faction without a government falls back to the hut block's generic name.
     */
    @Test
    void everyGovernmentNamesEveryHut() throws IOException
    {
        final Path root = Path.of("src/main/resources");
        final String lang = Files.readString(root.resolve("assets/colonynations/lang/en_us.json"));
        final List<String> governments = new ArrayList<>();
        try (var files = Files.list(root.resolve("data/colonynations/colonynations/governments")))
        {
            files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json")).map(f -> f.substring(0, f.length() - 5)).sorted()
                .forEach(governments::add);
        }
        assertEquals(13, governments.size(), "governments " + governments);
        for (final String gov : governments)
        {
            for (final String hut : CapitalHuts.HUTS)
            {
                final String key = CapitalHuts.nameKey(hut, gov);
                assertEquals("colonynations.capital_hut." + hut + "." + gov, key);
                assertTrue(lang.contains("\"" + key + "\":"), "no lang key " + key);
            }
        }
        assertEquals("block.colonynations." + CapitalHuts.block(CapitalHuts.PALACE), CapitalHuts.nameKey(CapitalHuts.PALACE, null));
        assertTrue(lang.contains("\"colonynations.capital_hut.treasury.monarchy\": \"Exchequer\""), "the Exchequer (HB 21.1, C1)");
        assertTrue(lang.contains("\"colonynations.capital_hut.palace.holy_lordship\": \"Palace\""), "a row naming no institution keeps the generic name");
    }

    /** The packs, forms and paths the Java side knows are exactly the blueprints the generator wrote (390 huts; 225 default and 315 documented core forms). */
    @Test
    void formsAndPacksMatchTheGeneratorsDigests() throws IOException
    {
        final JsonObject d = JsonParser.parseString(Files.readString(Path.of("tools/capitalgen/digests.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        final Set<String> written = new TreeSet<>(d.getAsJsonObject("blueprints").keySet());
        final Set<String> known = new TreeSet<>();
        for (final String theme : CapitalHuts.PACKS.keySet())
        {
            for (final String hut : CapitalHuts.HUTS)
            {
                for (final String form : CapitalHuts.FORMS.get(hut))
                {
                    for (int l = 1; l <= CapitalHuts.MAX_LEVEL; l++)
                    {
                        known.add("capitals_" + theme + "/" + CapitalHuts.path(hut, form, l));
                    }
                }
            }
        }
        assertEquals(390, known.size());
        // Phase 6 (design 15.17, 15.19): the 15 core buildings, default plans and documented forms, in the same packs
        for (final String theme : CapitalHuts.PACKS.keySet())
        {
            for (final String core : CoreHuts.TYPES)
            {
                for (final String form : CoreHuts.FORMS.get(core))
                {
                    for (int l = 1; l <= CoreHuts.MAX_LEVEL; l++)
                    {
                        known.add("capitals_" + theme + "/" + CoreHuts.path(core, form, l));
                    }
                }
            }
        }
        assertEquals(written, known);
        assertEquals(390 + 225 + 315, known.size());
        assertEquals("sultanate", CoreHuts.form(CoreHuts.GREAT_TEMPLE, "sultanate"));
        assertEquals("default", CoreHuts.form(CoreHuts.GREAT_TEMPLE, "monarchy"));
        assertEquals("default", CoreHuts.form("garrison", null));
        assertEquals("core/treasurymint/default/cn_treasury_mint3.blueprint", CoreHuts.path("treasury_mint", "default", 3));
        // the pack names the blueprints carry (generate.pack_name) are the ones Java looks up
        final Pattern name = Pattern.compile("\"name\":\\s*\"([^\"]+)\"");
        for (final var e : CapitalHuts.PACKS.entrySet())
        {
            final Path json = Path.of("src/main/resources/blueprints/colonynations/capitals_" + e.getKey() + "/pack.json");
            final Matcher m = name.matcher(Files.readString(json, StandardCharsets.UTF_8));
            assertTrue(m.find(), json.toString());
            assertEquals(e.getValue(), m.group(1));
        }
    }

    /** Design 6.3: only in the placing player's own faction capital, one of each. */
    @Test
    void aCapitalHutGoesOnlyIntoItsPlayersCapitalOnce()
    {
        final WorldState st = new WorldState();
        final Nation p = faction(st, "p", NationKind.PLAYER);
        p.members.put("u1", FactionRank.SOVEREIGN);
        p.members.put("u2", FactionRank.MEMBER);
        final Settlement cap = colony(st, p, "cap", 7);
        final Settlement town = colony(st, p, "town", 8);
        final Nation ai = faction(st, "ai", NationKind.AI);
        colony(st, ai, "aitown", 9);
        final String h = CapitalHuts.PALACE;

        assertEquals(CapitalHuts.Refusal.OK, CapitalHuts.check(st, true, DIM, 7, "u1", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.OK, CapitalHuts.check(st, true, DIM, 7, "u2", h, Set.of(CapitalHuts.TREASURY)));
        assertEquals(CapitalHuts.Refusal.DUPLICATE, CapitalHuts.check(st, true, DIM, 7, "u1", h, Set.of(h)));
        assertEquals(CapitalHuts.Refusal.NOT_CAPITAL, CapitalHuts.check(st, true, DIM, 8, "u1", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.NOT_MEMBER, CapitalHuts.check(st, true, DIM, 7, "stranger", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.NOT_MEMBER, CapitalHuts.check(st, true, DIM, 9, "u1", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.NOT_SETTLEMENT, CapitalHuts.check(st, true, DIM, 99, "u1", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.NOT_SETTLEMENT, CapitalHuts.check(st, true, "minecraft:the_nether", 7, "u1", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.DISABLED, CapitalHuts.check(st, false, DIM, 7, "u1", h, Set.of()));

        assertEquals(CapitalHuts.Refusal.OK, CapitalHuts.standing(st, true, DIM, 7));
        assertEquals(CapitalHuts.Refusal.NOT_CAPITAL, CapitalHuts.standing(st, true, DIM, 8));
        assertEquals(CapitalHuts.Refusal.NOT_MEMBER, CapitalHuts.standing(st, true, DIM, 9));
        assertEquals(CapitalHuts.Refusal.DISABLED, CapitalHuts.standing(st, false, DIM, 7));

        // the capital moves: the old one refuses, the new one takes the hut (design 4.5: standing huts stay, no new ones)
        p.capital = town.id;
        assertEquals(CapitalHuts.Refusal.NOT_CAPITAL, CapitalHuts.check(st, true, DIM, 7, "u1", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.OK, CapitalHuts.check(st, true, DIM, 8, "u1", h, Set.of()));
        // a ruined capital or an ended faction takes none
        town.state = SettlementState.RUIN;
        assertEquals(CapitalHuts.Refusal.NOT_SETTLEMENT, CapitalHuts.check(st, true, DIM, 8, "u1", h, Set.of()));
        town.state = SettlementState.REAL;
        p.endedDay = 5;
        assertEquals(CapitalHuts.Refusal.NOT_MEMBER, CapitalHuts.standing(st, true, DIM, 8));
        // an outpost that became the capital (R-C24) takes none: Outposts' hut list has no capital hut
        town.kind = Outposts.KIND;
        p.endedDay = -1;
        assertEquals(CapitalHuts.Refusal.OUTPOST, CapitalHuts.check(st, true, DIM, 8, "u1", h, Set.of()));
        assertEquals(CapitalHuts.Refusal.OUTPOST, CapitalHuts.standing(st, true, DIM, 8));
        assertEquals("colonynations.capital.place.not_capital", CapitalHuts.Refusal.NOT_CAPITAL.key());
        assertNotNull(cap);
    }
}
