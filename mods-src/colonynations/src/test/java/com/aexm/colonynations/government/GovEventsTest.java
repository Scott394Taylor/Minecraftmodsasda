package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovEventDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/government/design.md section 22 (government events). */
class GovEventsTest
{
    private static final Content C = TestContent.get();
    private static final AiDiplomacy.Settings S = new AiDiplomacy.Settings(1.0, 3, false, 200, m -> false);
    private static final GovEvents.Settings ON = new GovEvents.Settings(true, GovEvents.DEFAULT_CHANCE, S);

    private static WorldState world(final Nation... nations)
    {
        final WorldState state = new WorldState();
        for (final Nation n : nations)
        {
            state.nations.put(n.id, n);
        }
        return state;
    }

    private static GovEventDef.Choice choice(final String event, final String id)
    {
        return C.govEvents.get(event).choice(id);
    }

    @Test
    void contentHasFifteenUsableEventsAndEveryHistoricalOneCitesItsGovernments() throws Exception
    {
        assertTrue(C.problems.stream().noneMatch(p -> p.startsWith("government event")), C.problems.toString());
        assertEquals(24, C.govEvents.size());
        final long usable = C.govEvents.values().stream().filter(e -> e.available).count();
        assertTrue(usable >= 15, "spec 01 deliverable 5: 15+ events, " + usable + " can happen");
        // Every event on the spec's list is there.
        for (final String id : List.of("succession_crisis_monarchy", "succession_crisis_pharaonic", "succession_crisis_sapa", "barons_concessions",
            "thing_challenge", "attendance_defied", "poor_flood", "storehouse_shortfall", "ostracism_vote", "doge_deadlock", "tanistry_contest",
            "divine_king_fails", "chapter_dispute", "mines_flood", "jizya_dispute", "devshirme_resistance", "captives_flee", "ransom_offer",
            "holy_day", "corruption_scandal"))
        {
            assertTrue(C.govEvents.containsKey(id), id);
        }
        final String basis = Files.readString(Path.of("docs/government/historical-basis.md"));
        for (final GovEventDef e : C.govEvents.values())
        {
            final GovEventDef.Choice def = e.choice(e.defaultChoice);
            assertNotNull(def, e.id);
            assertFalse(def.aiOnly, e.id + ": players must be able to take the default");
            assertEquals(0, GovEvents.cost(def), 1e-9, e.id + ": the default costs no Influence");
            if (e.governments.isEmpty())
            {
                assertTrue(e.basis.isEmpty(), e.id + ": an any-government event makes no claim");
                continue;
            }
            for (final String g : e.governments)
            {
                assertTrue(e.basis.stream().anyMatch(b -> b.startsWith("basis-" + g + " ")), e.id + " cites nothing for " + g);
            }
            for (final String b : e.basis)
            {
                final String[] p = b.split(" ");
                final String mark = "<a id=\"" + p[0] + "\"></a>";
                assertTrue(basis.contains(mark), b);
                final String section = basis.split(mark, 2)[1].split("<a id=\"basis-", 2)[0];
                assertTrue(section.contains("\n- " + p[1] + " "), e.id + ": " + b + " is not a source of that section");
            }
        }
        // The jizya appears only on the Sultanate (spec 01 GameTest list). Captives flee and the ransom offer came with
        // Phase 7 part 1 (design section 23), the jizya dispute and resistance to the levy with part 2 (section 24):
        // every event can happen now.
        assertEquals(List.of("sultanate"), C.govEvents.get("jizya_dispute").governments);
        assertEquals(List.of("sultanate"), C.govEvents.get("devshirme_resistance").governments);
        for (final String id : List.of("jizya_dispute", "devshirme_resistance", "captives_flee", "ransom_offer"))
        {
            assertTrue(C.govEvents.get(id).available, id);
        }
        assertEquals("captives", C.govEvents.get("captives_flee").trigger);
        assertEquals("ransom", C.govEvents.get("ransom_offer").trigger);
        assertEquals("jizya", C.govEvents.get("jizya_dispute").trigger);
        assertEquals("levy_due", C.govEvents.get("devshirme_resistance").trigger);
    }

    @Test
    void lastingEffectsMoveTargetsAndEndOnTheirDay()
    {
        final Nation n = GovTestNations.ai(C, "pharaonic_throne");
        final WorldState state = world(n);
        GovTestNations.stats(n, 50, 50, 50, 50);
        final double before = GovStats.target(C, n, "stability", 50);
        final GovEvents.Fired f = GovEvents.force(state, C, n, "poor_flood", 100, ON);
        assertNotNull(f);
        assertEquals(GovEvents.Kind.CHOSEN, f.kind());
        // The flood itself, whatever the ruler answers: town output -15% for 30 days, Stability target -8 for 40 days.
        final boolean works = f.choice().equals("keep_works");
        assertEquals(works ? -0.05 : -0.15, GovEvents.effect(n.gov, "production"), 1e-9);
        assertEquals(works ? 0 : 5, GovEvents.effect(n.gov, "morale"), 1e-9);
        assertEquals(before + (works ? -16 : -8), GovStats.target(C, n, "stability", 50), 1e-9);
        GovEvents.expire(n.gov, 129);
        assertEquals(works ? 4 : 3, n.gov.mods.size(), "all still on day 129");
        GovEvents.expire(n.gov, 130);
        assertEquals(1, n.gov.mods.size(), "the 30-day effects ended on day 130");
        assertEquals(before - 8, GovStats.target(C, n, "stability", 50), 1e-9);
        GovEvents.expire(n.gov, 140);
        assertTrue(n.gov.mods.isEmpty(), "the 40-day one on day 140");
        assertEquals(before, GovStats.target(C, n, "stability", 50), 1e-9);
        assertTrue(n.history.stream().anyMatch(e -> FactionEvent.GOV_EVENT.equals(e.type) && "poor_flood".equals(e.a) && f.choice().equals(e.b)));
    }

    @Test
    void aiUtilityWorkedExample()
    {
        final GovState st = new GovState();
        st.stability = 50;
        st.legitimacy = 50;
        st.policies.add("heavy_taxes");
        // concede: repeal held -3, repeal not held 0, Legitimacy +5 x 1, Authority -5 x 0.5
        assertEquals(-0.5, GovEvents.utility(st, choice("barons_concessions", "concede")), 1e-9);
        // summon the council: Influence -15 x 0.4, Legitimacy +3
        assertEquals(-3, GovEvents.utility(st, choice("barons_concessions", "summon_council")), 1e-9);
        // refuse: Authority +6 x 0.5, Stability target -8 for 40 days = -8 x 1 x 40 / 20
        assertEquals(-13, GovEvents.utility(st, choice("barons_concessions", "refuse")), 1e-9);
        // Stability 20 weighs Stability 1.6 times: the same refusal is worse.
        st.stability = 20;
        assertEquals(3 - 8 * 1.6 * 2, GovEvents.utility(st, choice("barons_concessions", "refuse")), 1e-9);
        // production: -0.05 x 20 days x 2 = -2; Legitimacy +5 at L 50
        assertEquals(3, GovEvents.utility(st, choice("doge_deadlock", "more_rounds")), 1e-9);
        // A ruler change is avoided (-10) unless Legitimacy is below 30 (+15).
        // ruler -10, Legitimacy -3 x 1 at L 50
        assertEquals(-13, GovEvents.utility(st, choice("thing_challenge", "challenger_wins")), 1e-9);
        st.legitimacy = 20;
        // ruler +15 below Legitimacy 30, Legitimacy -3 x (1 + 30 / 50)
        assertEquals(10.2, GovEvents.utility(st, choice("thing_challenge", "challenger_wins")), 1e-9);
    }

    @Test
    void aiRulerAtLowLegitimacyIsReplacedByTheChallenger()
    {
        final Nation n = GovTestNations.ai(C, "jarldom");
        final WorldState state = world(n);
        GovTestNations.stats(n, 50, 20, 50, 50);
        final String old = n.leaderName;
        final int successions = n.successions;
        final GovEvents.Fired f = GovEvents.force(state, C, n, "thing_challenge", 200, ON);
        assertEquals("challenger_wins", f.choice(), "utility 10.2 beats the others by more than the noise");
        assertNotNull(f.succession());
        assertEquals("challenger", n.gov.lastSuccession);
        assertEquals(successions + 1, n.successions);
        assertEquals(200, n.leaderSince);
        assertNotEquals(old, n.leaderName);
    }

    @Test
    void playerAnswersOrTheDefaultAppliesAndIsNeverOverthrown()
    {
        final Nation n = GovTestNations.player(C, "jarldom");
        final WorldState state = world(n);
        GovTestNations.stats(n, 50, 20, 50, 5);
        final String ruler = n.leaderName;
        final GovEvents.Fired f = GovEvents.force(state, C, n, "thing_challenge", 300, ON);
        assertEquals(GovEvents.Kind.PENDING, f.kind());
        assertNull(f.choice());
        assertEquals("thing_challenge", n.gov.event);
        assertEquals(305, n.gov.eventUntil);
        assertEquals(List.of("answer_at_thing", "pay_compensation"), GovEvents.playerChoices(C.govEvents.get("thing_challenge")).stream()
            .map(c -> c.id).toList(), "the AI-only choice is never offered");
        assertNull(GovEvents.force(state, C, n, "holy_day", 300, ON), "one pending event at a time");
        assertEquals(GovEvents.Answer.UNKNOWN, GovEvents.answer(state, C, n, "challenger_wins", 301, ON));
        assertEquals(GovEvents.Answer.NO_INFLUENCE, GovEvents.answer(state, C, n, "pay_compensation", 301, ON), "costs 15, has 5");
        // Nothing for 4 days, then the default on day 305.
        for (long d = 301; d < 305; d++)
        {
            assertTrue(GovEvents.day(state, C, n, d, ON).isEmpty());
        }
        final List<GovEvents.Fired> late = GovEvents.day(state, C, n, 305, ON);
        assertEquals(1, late.size());
        assertEquals(GovEvents.Kind.DEFAULTED, late.get(0).kind());
        assertEquals("answer_at_thing", late.get(0).choice());
        assertNull(n.gov.event);
        assertEquals(24, n.gov.legitimacy, 1e-9, "Legitimacy +4");
        assertEquals(-9, GovEvents.effect(n.gov, "stability"), 1e-9, "the challenge: target -6 for 30 days; the answer: -3 for 20 days");
        assertEquals(ruler, n.leaderName, "the player is the sovereign");
        // A second event, answered in time.
        n.gov.influence = 20;
        GovEvents.force(state, C, n, "council_feud", 306, ON);
        assertEquals(46, n.gov.authority, 1e-9, "the feud itself: Authority -4");
        assertEquals(GovEvents.Answer.CHOSEN, GovEvents.answer(state, C, n, "reconcile", 307, ON));
        assertEquals(10, n.gov.influence, 1e-9);
        assertNull(n.gov.event);
    }

    @Test
    void triggersAndRequiredPoliciesDecideWhichEventsCanHappen()
    {
        final Nation mon = GovTestNations.ai(C, "monarchy");
        final Nation sho = GovTestNations.ai(C, "shogunate");
        final Nation holy = GovTestNations.ai(C, "holy_lordship");
        final Nation sul = GovTestNations.ai(C, "sultanate");
        final WorldState state = world(mon, sho, holy, sul);
        mon.gov.policies.clear();
        assertFalse(GovEvents.candidates(state, C, mon, false).containsKey("barons_concessions"), "needs heavy taxes or conscription");
        mon.gov.policies.add("conscription");
        assertTrue(GovEvents.candidates(state, C, mon, false).containsKey("barons_concessions"));
        sho.gov.policies.clear();
        assertFalse(GovEvents.candidates(state, C, sho, false).containsKey("attendance_defied"));
        sho.gov.policies.add("alternate_attendance");
        assertTrue(GovEvents.candidates(state, C, sho, false).containsKey("attendance_defied"));
        // Any-government events, never another government's, never Phase 7 ones.
        final Map<String, Double> sultan = GovEvents.candidates(state, C, sul, false);
        assertEquals(Set.of("holy_day", "corruption_scandal", "bumper_harvest", "council_feud"), sultan.keySet());
        // Famine, war and an heir.
        final Settlement town = new Settlement();
        town.id = "town1";
        state.settlements.put(town.id, town);
        mon.settlements.add(town.id);
        assertFalse(GovEvents.candidates(state, C, mon, false).containsKey("hunger_unrest"));
        town.famineDays = 3;
        assertTrue(GovEvents.candidates(state, C, mon, false).containsKey("hunger_unrest"));
        assertFalse(GovEvents.candidates(state, C, mon, false).containsKey("war_burden"));
        // Divine Kingship below Stability 45; Council Rule ends it.
        holy.gov.stability = 50;
        assertFalse(GovEvents.candidates(state, C, holy, false).containsKey("divine_king_fails"));
        holy.gov.stability = 40;
        assertTrue(GovEvents.candidates(state, C, holy, false).containsKey("divine_king_fails"));
        holy.gov.mode = Successions.COUNCIL;
        assertFalse(GovEvents.candidates(state, C, holy, false).containsKey("divine_king_fails"));
        // Weight x3 for a faction holding the event's policy.
        final Nation pha = GovTestNations.ai(C, "pharaonic_throne");
        state.nations.put(pha.id, pha);
        pha.gov.policies.clear();
        assertEquals(1, GovEvents.candidates(state, C, pha, false).get("poor_flood"), 1e-9);
        pha.gov.policies.add("inundation_corvee");
        assertEquals(3, GovEvents.candidates(state, C, pha, false).get("poor_flood"), 1e-9);
        assertFalse(GovEvents.candidates(state, C, pha, false).containsKey("succession_crisis_pharaonic"), "no heir named yet");
        pha.gov.heir = "Heir";
        assertTrue(GovEvents.candidates(state, C, pha, false).containsKey("succession_crisis_pharaonic"));
    }

    @Test
    void successionEventsComeOnTheDayOfANewRuler()
    {
        final Nation mon = GovTestNations.ai(C, "monarchy");
        final Nation sapa = GovTestNations.ai(C, "sapa_empire");
        final WorldState state = world(mon, sapa);
        mon.gov.lastSuccession = "heir";
        assertTrue(GovEvents.candidates(state, C, mon, true).isEmpty(), "an orderly succession");
        mon.gov.lastSuccession = "contested";
        assertEquals(Set.of("succession_crisis_monarchy"), GovEvents.candidates(state, C, mon, true).keySet());
        assertEquals(Set.of("succession_crisis_sapa"), GovEvents.candidates(state, C, sapa, true).keySet(), "any new Sapa ruler");
        assertFalse(GovEvents.candidates(state, C, mon, false).containsKey("succession_crisis_monarchy"), "never on a review day");
        // Over many new rulers about half bring the event (chance 0.5); never after a revolution or a coup.
        int fired = 0;
        for (long d = 1000; d < 3000; d++)
        {
            sapa.gov.event = null;
            sapa.leaderSince = d;
            sapa.successions = 1;
            sapa.gov.lastSuccession = d % 2 == 0 ? "heir" : Reforms.COUP_OUTCOME;
            sapa.gov.lastEventDay = d;
            sapa.leaderSeed = d * 7919;
            for (final GovEvents.Fired f : GovEvents.day(state, C, sapa, d, ON))
            {
                assertEquals("succession_crisis_sapa", f.event());
                assertEquals(0, d % 2, "never on the day of a coup");
                fired++;
            }
        }
        assertEquals(500, fired, 60, "1000 orderly successions x 0.5");
    }

    @Test
    void reviewDayEventsAreAtLeastThirtyDaysApartAndAboutOneInFiftyThreeDays()
    {
        final Nation n = GovTestNations.ai(C, "polis");
        final WorldState state = world(n);
        final List<Long> days = new ArrayList<>();
        for (long d = 1; d <= 10_000; d++)
        {
            GovStats.shock(n.gov, "stability", 50 - n.gov.stability);
            GovStats.shock(n.gov, "legitimacy", 50 - n.gov.legitimacy);
            n.gov.influence = 50;
            n.leaderSince = 0;
            for (final GovEvents.Fired f : GovEvents.day(state, C, n, d, ON))
            {
                assertTrue(GovernmentDay.reviewDay(n, d));
                days.add(d);
            }
        }
        for (int i = 1; i < days.size(); i++)
        {
            assertTrue(days.get(i) - days.get(i - 1) >= GovEvents.MIN_GAP, days.get(i - 1) + " then " + days.get(i));
        }
        // The first review day 30 days after an event is eligible; each has chance 0.3, so on average 0.7 / 0.3 = 2.33 misses
        // come first: expected gap 30 + 10 x 2.33 = 53.3 days, about 188 events in 10,000 days (standard deviation about 7).
        assertEquals(188, days.size(), 25, "events in 10,000 days");
        assertTrue(GovEvents.day(state, C, n, 10_001, GovEvents.Settings.off()).isEmpty());
    }

    @Test
    void councilRuleAndANewHeirComeOnlyFromTheirChoices()
    {
        final Nation holy = GovTestNations.player(C, "holy_lordship");
        final WorldState state = world(holy);
        holy.gov.stability = 40;
        GovEvents.force(state, C, holy, "divine_king_fails", 10, ON);
        assertEquals(GovEvents.Answer.CHOSEN, GovEvents.answer(state, C, holy, "share_power", 11, ON));
        assertEquals(Successions.COUNCIL, holy.gov.mode);
        assertEquals(48, holy.gov.stability, 1e-9, "Stability +8");
        final Nation clan = GovTestNations.ai(C, "clan_chiefdom");
        clan.gov.heir = "Kinsman";
        clan.gov.legitimacy = 50;
        clan.gov.stability = 50;
        final GovState st = clan.gov;
        // AI value of a new heir: -2 - 3 x 0.5; the brehon: Legitimacy +4 x 1, Stability target -3 x 1 x 20 / 20.
        assertEquals(-3.5, GovEvents.utility(st, choice("tanistry_contest", "kin_choose_again")), 1e-9);
        assertEquals(1, GovEvents.utility(st, choice("tanistry_contest", "brehon_judgement")), 1e-9);
    }

    @Test
    void eventStateSurvivesASave()
    {
        final Nation n = GovTestNations.player(C, "polis");
        final WorldState state = world(n);
        GovEvents.force(state, C, n, "ostracism_vote", 40, ON);
        n.gov.mods.add(new GovEvents.Mod("production", -0.15, 70, "poor_flood"));
        final GovState back = WorldStateJson.read(WorldStateJson.write(state), w -> { }).nation(n.id).gov;
        assertEquals("ostracism_vote", back.event);
        assertEquals(45, back.eventUntil);
        assertEquals(40, back.lastEventDay);
        assertEquals(2, back.mods.size(), "the vote's Stability target -4 for 30 days and the added one");
        assertEquals(-4, GovEvents.effect(back, "stability"), 1e-9);
        assertEquals(70, back.mods.get(0).until);
        assertEquals(-0.15, GovEvents.effect(back, "production"), 1e-9);
        assertEquals(70, back.mods.get(1).until);
        // A save from before part 2 has none of these fields.
        final GovState old = new Gson().fromJson("{\"stability\": 40}", GovState.class);
        old.repair();
        assertNull(old.event);
        assertEquals(-1, old.lastEventDay);
        assertTrue(old.mods.isEmpty());
    }

    @Test
    void everyEventChoiceAndOutcomeHasText() throws Exception
    {
        final JsonObject lang;
        try (Reader r = Files.newBufferedReader(Path.of("src/main/resources/assets/colonynations/lang/en_us.json")))
        {
            lang = new Gson().fromJson(r, JsonObject.class);
        }
        for (final GovEventDef e : C.govEvents.values())
        {
            final String base = "colonynations.gov_event." + e.id;
            for (final String k : List.of(".title", ".text", ".effects", ".when"))
            {
                assertTrue(lang.has(base + k), base + k);
            }
            assertEquals(!e.basis.isEmpty(), lang.has(base + ".note"), e.id + ": a note exactly when the event makes a claim");
            for (final GovEventDef.Choice c : e.choices)
            {
                assertTrue(lang.has(base + ".choice." + c.id) && lang.has(base + ".choice." + c.id + ".effects"), e.id + "/" + c.id);
                for (final GovEventDef.Effect x : c.effects)
                {
                    if ("ruler".equals(x.type))
                    {
                        assertTrue(c.aiOnly, e.id + ": only an AI choice replaces the ruler");
                        assertTrue(lang.has("colonynations.succession_outcome." + x.outcome), x.outcome);
                    }
                }
            }
        }
        for (final String k : List.of("colonynations.faction.history.gov_event", "colonynations.news.gov_event", "colonynations.news.gov_event.own",
            "colonynations.news.gov_event.default", "colonynations.news.gov_event.answered", "colonynations.gov.title.events"))
        {
            assertTrue(lang.has(k), k);
        }
        for (final String m : List.of("stability", "legitimacy", "authority", "warSupport", "production", "morale"))
        {
            assertTrue(lang.has("colonynations.gov.mod." + m), m);
        }
    }
}
