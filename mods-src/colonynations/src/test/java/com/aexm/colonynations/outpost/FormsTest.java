package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostFormDef;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Outposts Phase 5b part 1 (docs/outposts/design.md 12.1, 13, 14): government forms, their game effects and the codex. */
class FormsTest
{
    private static final Content C = TestContent.get();
    private static final String DIM = "minecraft:overworld";
    private static final List<String> GOVERNMENTS = List.of("monarchy", "merchant_republic", "military_order_state", "clan_chiefdom",
        "jarldom", "polis", "sultanate", "shogunate", "sapa_empire", "pharaonic_throne", "holy_lordship", "ecclesiastical_principality",
        "mining_free_town");

    @AfterEach
    void reset()
    {
        Outposts.settings = Outposts.Settings.defaults();
        Fates.settings = Fates.Settings.defaults();
        Fates.formAllows = n -> true;
    }

    private static Nation faction(final WorldState st, final String id, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.culture = C.cultures.keySet().iterator().next();
        n.government = government;
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final int cx, final int cz, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = cx * 16 + 8;
        s.z = cz * 16 + 8;
        s.tier = SettlementTier.VILLAGE;
        s.state = SettlementState.ABSTRACT;
        s.population = people;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.setStock(Resource.FOOD, 200);
        s.setStock(Resource.WOOD, 100);
        s.setStock(Resource.STONE, 100);
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    // ------------------------------------------------------------------------------------------------ data

    /** Every government has a form; one with a documented form cites section 18 and has a fit; the other four are generic. */
    @Test
    void everyGovernmentHasAFormAndOnlyDocumentedFormsClaimAnything()
    {
        assertEquals(13, C.outpostForms.size());
        int documented = 0;
        for (final String gov : GOVERNMENTS)
        {
            final OutpostFormDef f = C.outpostForms.get(gov);
            assertNotNull(f, gov);
            assertTrue(f.allowsOutposts, gov + ": every shipped form allows outposts (D-O22)");
            if (f.available)
            {
                documented++;
                assertFalse(f.basis.isEmpty(), gov);
                assertFalse("none".equals(f.fit), gov);
                for (final String b : f.basis)
                {
                    assertTrue(b.matches("basis-outposts O[0-9]+"), gov + " " + b);
                }
            }
            else
            {
                assertEquals(OutpostFormDef.GENERIC, f.form, gov);
                assertTrue(f.basis.isEmpty() && f.buildings.isEmpty() && f.bonus.none(), gov);
            }
        }
        assertEquals(9, documented, "nine governments have a documented form (Historical Basis section 18)");
        assertTrue(C.outpostForm("no_such_government").allowsOutposts, "an unknown government gets the generic form");
        assertEquals(OutpostFormDef.GENERIC, C.outpostForm(null).form);
    }

    /** A form's own huts are on its government's list and on no other (design 12.1: the chapel, the market). */
    @Test
    void aFormsOwnHutsAreAllowedOnlyForItsGovernment()
    {
        assertTrue(Outposts.allowed(C, "military_order_state", "cn_temple"));
        assertTrue(Outposts.allowed(C, "merchant_republic", "cn_market"));
        assertTrue(Outposts.allowed(C, "military_order_state", "guardtower"), "the default list is kept");
        assertFalse(Outposts.allowed(C, "monarchy", "cn_temple"));
        assertFalse(Outposts.allowed(C, "military_order_state", "cn_market"));
        assertEquals(3, Outposts.levelCap(C, "military_order_state", "cn_temple", Outposts.settings));
    }

    // ------------------------------------------------------------------------------------------------ effects

    /** Military Order: each guard counts 1.5 times in the rating (design 7.8 with the form's factor). */
    @Test
    void theConventCastleWeighsItsGuardsMore()
    {
        assertEquals(10.0, WallBuild.rating(C.outpostRules(), 2, 0, 4, 100, 1), 1e-9);
        assertEquals(11.0, WallBuild.rating(C.outpostRules(), 2, 0, 4, 100, 1, 1.5), 1e-9);
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f", "military_order_state");
        final Settlement s = town(st, n, "o", 0, 0, 8);
        s.buildings.add(new BuildingRecord("guardtower", 1));
        s.buildings.add(new BuildingRecord("guardtower", 1));
        final OutpostRecord r = new OutpostRecord();
        r.morale = 100;
        r.readiness = 1;
        assertEquals(1.0, WallDay.rate(C, s, r), 1e-9, "no wall, 2 guards x 0.5");
        assertEquals(1.5, WallDay.rate(C, s, r, "military_order_state"), 1e-9);
        assertEquals(1.0, WallDay.rate(C, s, r, "monarchy"), 1e-9);
    }

    /** Sapa Empire: the tambo's parent sends up to 4 days of food (3 otherwise). */
    @Test
    void theTamboIsSuppliedFourDaysADay()
    {
        final var rules = C.outpostRules().supply;
        assertEquals(4.0, C.outpostForm("sapa_empire").sendCap(rules), 1e-9);
        assertEquals(rules.sendCap, C.outpostForm("monarchy").sendCap(rules), 1e-9);
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f", "sapa_empire");
        final Settlement parent = town(st, n, "p", 0, 0, 40);
        final Settlement o = town(st, n, "o", 20, 0, 4);
        final OutpostRecord a = new OutpostRecord();
        final OutpostRecord b = new OutpostRecord();
        final Supply.Day plain = Supply.day(rules, o, a, parent, false, false, 100);
        final Supply.Day tambo = Supply.day(rules, o, b, parent, false, false, 100, C.outpostForm("sapa_empire").sendCap(rules));
        assertEquals(rules.sendCap, plain.sent(), 1e-9);
        assertEquals(4.0, tambo.sent(), 1e-9);
        assertEquals(Math.min(rules.max, a.supplyDays + 1), b.supplyDays, 1e-9, "one more day in store");
    }

    /** Shogunate and Sultanate: the road link weighs more, so a well-linked site scores higher than without the form. */
    @Test
    void aRoadFormWeighsTheLinkMore()
    {
        final var p = C.outpostRules().sites;
        final SiteScore.Terms linked = new SiteScore.Terms(0.2, 0.2, 0.9, 0.2, "wood");
        final double plain = SiteScore.score(p, linked, 1, 1).score();
        final double sekisho = SiteScore.score(p, linked, 1, 1, C.outpostForm("shogunate").bonus.link).score();
        final double derbend = SiteScore.score(p, linked, 1, 1, C.outpostForm("sultanate").bonus.link).score();
        assertTrue(sekisho > derbend && derbend > plain, plain + " < " + derbend + " < " + sekisho);
        // wL x 2: (0.3 x 0.2 + 0.4 x 0.9 + 0.25 x 0.2 + 0.25 x 0.2) / (0.3 + 0.4 + 0.5) = 0.52 / 1.2
        assertEquals((0.30 * 0.2 + 0.40 * 0.9 + 0.25 * 0.2 + 0.25 * 0.2) / 1.2, sekisho, 1e-9);
        assertEquals(plain, SiteScore.score(p, linked, 1, 1, 1.0).score(), 0);
    }

    /** Jarldom and Merchant Republic: a site with no water in its window scores x inlandFactor; one by water keeps its score. */
    @Test
    void aCoastalFormPrefersSitesByWater()
    {
        final SiteSearchTest.Map2 t = new SiteSearchTest.Map2();
        for (int z = -40; z <= 40; z++)
        {
            for (int x = -40; x <= 40; x++)
            {
                t.put(x, z, x < -22 ? "ocean" : "plains", 64, 0.05);
            }
        }
        final var p = C.outpostRules().sites;
        final SiteSearch.Home home = new SiteSearch.Home("p", 0, 0, 8, 8);
        final SiteSearch.Context plainCtx = new SiteSearch.Context(List.of(home), List.of(home), Set.of(), Map.of(), List.of(), 2, null);
        final OutpostFormDef longphort = C.outpostForm("jarldom");
        assertTrue(longphort.bonus.coastal && C.outpostForm("merchant_republic").bonus.coastal);
        final SiteSearch.Context coastCtx = new SiteSearch.Context(List.of(home), List.of(home), Set.of(), Map.of(), List.of(), 2, null,
            longphort.bonus.link, longphort.bonus.coastal);
        final SiteSearch.Job plain = new SiteSearch.Job(p, t, plainCtx, 1, 1);
        final SiteSearch.Job coast = new SiteSearch.Job(p, t, coastCtx, 1, 1);
        assertTrue(plain.step(Long.MAX_VALUE) && coast.step(Long.MAX_VALUE));
        final Map<Long, Double> before = new HashMap<>();
        for (final SiteSearch.Candidate c : plain.ranked())
        {
            before.put(com.aexm.colonynations.territory.Grid.key(c.chunkX(), c.chunkZ()), c.result().score());
        }
        int wet = 0;
        int dry = 0;
        for (final SiteSearch.Candidate c : coast.ranked())
        {
            final double was = before.get(com.aexm.colonynations.territory.Grid.key(c.chunkX(), c.chunkZ()));
            final boolean water = c.chunkX() - p.window <= -23;
            if (water)
            {
                wet++;
                assertEquals(was, c.result().score(), 1e-12, "by water at " + c.chunkX());
            }
            else
            {
                dry++;
                assertEquals(was * p.inlandFactor, c.result().score(), 1e-12, "inland at " + c.chunkX());
            }
        }
        assertTrue(wet > 0 && dry > 0, wet + " by water, " + dry + " inland");
        final SiteSearch.Candidate best = coast.ranked().get(0);
        assertTrue(best.chunkX() - p.window <= -23, "the best coastal site is by water: " + best.chunkX());
    }

    /** Jarldom: the outpost stages a war from 45 chunks instead of 30. */
    @Test
    void theLongphortStagesFromFurther()
    {
        final WorldState st = new WorldState();
        final Nation jarl = faction(st, "j", "jarldom");
        final Nation king = faction(st, "k", "monarchy");
        assertEquals(45.0, Staging.stagingChunks(C, jarl), 1e-9);
        assertEquals(30.0, Staging.stagingChunks(C, king), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ allowsOutposts

    /** A datapack form with allowsOutposts false: no founding (FORM), no AI search (FORM), a capture only occupies. */
    @Test
    void aFormThatAllowsNoOutpostsStopsFoundingAndCapture()
    {
        final Content none = TestContent.with("outpost_forms", "monarchy",
            "{\"form\": \"generic\", \"fit\": \"none\", \"basis\": [], \"allowsOutposts\": false, \"available\": false}");
        assertFalse(none.outpostForm("monarchy").allowsOutposts);
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", "monarchy");
        n.treasury.put(Treasury.CURRENCY, 5000.0);
        town(st, n, "home", 0, 0, 40);
        final Outposts.Site site = new Outposts.Site(DIM, 20 * 16 + 8, 64, 8);
        assertTrue(Outposts.check(st, none, n, site, Outposts.settings, new Outposts.World() { }, 0).failures().contains(Outposts.Failure.FORM));
        assertFalse(Outposts.check(st, C, n, site, Outposts.settings, new Outposts.World() { }, 0).failures().contains(Outposts.Failure.FORM));
        assertEquals(AiSites.Skip.FORM, AiSites.gate(st, none, n, Outposts.settings, 0));
        assertFalse(AiSites.gate(st, C, n, Outposts.settings, 0) == AiSites.Skip.FORM);

        final Nation other = faction(st, "f2", "polis");
        final Settlement theirs = town(st, other, "theirs", 40, 0, 10);
        final Settlement post = town(st, other, "post", 30, 0, 3);
        post.kind = Outposts.KIND;
        post.role = Outposts.ROLE;
        st.outposts.put(post.id, new OutpostRecord());
        assertTrue(Fates.mayTake(post, n), "every shipped form allows outposts");
        Fates.formAllows = Fates.formAllows(none);
        assertFalse(Fates.mayTake(post, n), "a capture by this government only occupies");
        assertTrue(Fates.mayTake(post, other), "another government still may");
        assertNotNull(theirs);
    }

    // ------------------------------------------------------------------------------------------------ codex

    /** Every government's codex lines have English text, name the form's sources and end with its game effects. */
    @Test
    void theCodexHasTextForEveryGovernment() throws Exception
    {
        final JsonObject lang = JsonParser.parseString(Files.readString(
            Path.of("src/main/resources/assets/colonynations/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        assertTrue(lang.has(Forms.HEADER));
        for (final String gov : GOVERNMENTS)
        {
            final List<Forms.Line> lines = Forms.codex(C, gov);
            assertTrue(lines.size() >= 4, gov + ": form, sources, note, effect");
            for (final Forms.Line l : lines)
            {
                assertTrue(lang.has(l.key()), gov + ": " + l.key());
                if (l.argsAreKeys())
                {
                    for (final String a : l.args())
                    {
                        assertTrue(lang.has(a), gov + ": " + a);
                    }
                }
            }
            final OutpostFormDef f = C.outpostForm(gov);
            final String note = lang.get("colonynations.outpost.form." + gov + ".note").getAsString();
            for (final String label : Forms.sources(f).isEmpty() ? List.<String>of() : List.of(Forms.sources(f).split(", ")))
            {
                assertTrue(note.matches("(?s).*\\b" + label + "\\b.*"), gov + ": the note names " + label);
            }
        }
        assertEquals("O1, O3, O4", Forms.sources(C.outpostForm("military_order_state")));
        final List<Forms.Line> order = Forms.codex(C, "military_order_state");
        assertEquals("colonynations.outpost.form.effect.building.cn_temple", order.get(3).key());
        assertEquals(List.of("1.5"), order.get(4).args());
        assertEquals("colonynations.outpost.form.effect.none", Forms.codex(C, "monarchy").get(3).key());
        assertEquals(List.of("45", "30"), Forms.codex(C, "jarldom").get(4).args());
    }
}
