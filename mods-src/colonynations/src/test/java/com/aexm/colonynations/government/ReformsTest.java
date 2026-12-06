package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/government/design.md section 21 (reforms and revolutions). */
class ReformsTest
{
    private static final Content C = TestContent.get();
    private static final AiDiplomacy.Settings S = new AiDiplomacy.Settings(1.0, 3, false, 200, m -> false);
    private static final Reforms.Settings ON = new Reforms.Settings(true, true, S);

    private static WorldState world(final Nation... nations)
    {
        final WorldState state = new WorldState();
        for (final Nation n : nations)
        {
            state.nations.put(n.id, n);
        }
        return state;
    }

    private static List<Reforms.Kind> kinds(final List<Reforms.Change> changes)
    {
        return changes.stream().map(Reforms.Change::kind).toList();
    }

    /** Runs days {@code from..to} for one faction (stats held still) and returns every change. */
    private static List<Reforms.Change> days(final WorldState state, final Nation n, final long from, final long to)
    {
        final List<Reforms.Change> out = new ArrayList<>();
        for (long d = from; d <= to; d++)
        {
            out.addAll(Reforms.day(state, C, n, d, ON));
        }
        return out;
    }

    @Test
    void unrestIsTwentyDaysBelowThirtyFiveAndIsReportedOnce()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        final WorldState state = world(n);
        n.gov.stability = 30;
        final List<Reforms.Change> c = days(state, n, 1, 25);
        assertEquals(List.of(Reforms.Kind.BELOW, Reforms.Kind.UNREST), kinds(c), "a crossing on day 1, unrest on day 20");
        assertEquals(25, n.gov.lowDays);
        assertTrue(n.history.stream().anyMatch(e -> FactionEvent.GOVERNMENT.equals(e.type) && "unrest".equals(e.b) && e.day == 20));
        n.gov.stability = 35;
        assertEquals(List.of(Reforms.Kind.ABOVE), kinds(Reforms.day(state, C, n, 26, ON)), "35 is out of unrest");
        assertEquals(0, n.gov.lowDays);
        n.gov.stability = 10;
        assertTrue(Reforms.day(state, C, n, 27, Reforms.Settings.off()).isEmpty(), "config government.reforms off: nothing counts");
        assertEquals(0, n.gov.lowDays);
    }

    @Test
    void crisisChanceWorkedExamples()
    {
        final GovState st = new GovState();
        st.stability = 30;
        assertEquals(0.35, Reforms.crisisChance(st), 1e-9, "0.25 + 5 / 50");
        st.stability = 10;
        assertEquals(0.75, Reforms.crisisChance(st), 1e-9, "0.25 + 25 / 50");
        st.stability = 0;
        assertEquals(0.75, Reforms.crisisChance(st), 1e-9, "capped");
        st.stability = 34;
        assertEquals(0.27, Reforms.crisisChance(st), 1e-9, "0.25 + 1 / 50");
    }

    @Test
    void aiCrisisWithLegitimacyBringsAReformToACulturallyEligibleGovernment()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        n.nameForm = Governments.KINGDOM_FORM;
        final WorldState state = world(n);
        GovTestNations.stats(n, 20, 60, 70, 50);
        n.gov.lowDays = 40;
        // Within its first 120 days a government faces no crisis.
        assertTrue(days(state, n, 100, 119).stream().noneMatch(c -> c.kind() == Reforms.Kind.PROPOSED));
        Reforms.Change proposed = null;
        long day = 120;
        for (; day < 400 && proposed == null; day++)
        {
            for (final Reforms.Change c : Reforms.day(state, C, n, day, ON))
            {
                proposed = c.kind() == Reforms.Kind.PROPOSED ? c : proposed;
            }
        }
        assertNotNull(proposed, "chance 0.55 on every review day");
        final long start = day - 1;
        assertTrue(GovernmentDay.reviewDay(n, start), "crises come on review days");
        // Valeborn's governments: Monarchy 4, Ecclesiastical Principality 2, Merchant Republic 1; the current one is left out.
        assertEquals(Set.of("ecclesiastical_principality", "merchant_republic"), Reforms.candidates(state, C, n).keySet());
        assertTrue(Set.of("ecclesiastical_principality", "merchant_republic").contains(proposed.to()), proposed.to());
        assertEquals(Reforms.DEBATE, n.gov.reformStage);
        assertEquals(start + Reforms.DEBATE_DAYS, n.gov.reformEnds);
        // Authority 70 decrees it when the debate ends; the transition shakes Stability by 10.
        final List<Reforms.Change> mid = days(state, n, start + 1, start + Reforms.DEBATE_DAYS);
        final Reforms.Change transition = mid.stream().filter(c -> c.kind() == Reforms.Kind.TRANSITION).findFirst().orElseThrow();
        assertTrue(transition.decreed());
        assertEquals(10, n.gov.stability, 1e-9);
        assertEquals("monarchy", n.government, "nothing changes before the transition ends");
        final List<String> oldTraits = List.copyOf(n.gov.traits);
        final long ends = n.gov.reformEnds;
        assertEquals(start + Reforms.DEBATE_DAYS + Reforms.TRANSITION_DAYS, ends);
        final List<Reforms.Change> done = days(state, n, start + Reforms.DEBATE_DAYS + 1, ends);
        final Reforms.Change reformed = done.stream().filter(c -> c.kind() == Reforms.Kind.REFORMED).findFirst().orElseThrow();
        assertEquals("monarchy", reformed.from());
        assertEquals(proposed.to(), n.government);
        assertEquals(50, n.gov.legitimacy, 1e-9, "a new order: Legitimacy -10");
        assertEquals(ends, n.gov.since);
        assertEquals(2, n.gov.traits.size());
        assertNotEquals(Governments.KINGDOM_FORM, n.nameForm, "a Kingdom is always a Monarchy, so the name changes");
        assertEquals(Governments.nameForm(C.governments.get(n.government), n.gov.seed), n.nameForm);
        assertNull(n.gov.reformStage);
        assertEquals("First Ruler", n.leaderName, "the ruler who led the reform stays");
        assertNotNull(oldTraits);
    }

    @Test
    void theCouncilRejectsAReformAsOftenAsItRejectsAPolicy()
    {
        // Authority 30, Legitimacy 40, Stability 20: approval = 0.5 - 0.10 - 0.15 = 0.25.
        int rejected = 0;
        final int runs = 4000;
        for (int i = 0; i < runs; i++)
        {
            final Nation n = GovTestNations.ai(C, "monarchy");
            n.id = "t_" + i;
            final WorldState state = world(n);
            GovTestNations.stats(n, 20, 40, 30, 50);
            assertEquals(0.25, Policies.approval(n.gov), 1e-9);
            n.gov.reformStage = Reforms.DEBATE;
            n.gov.reformTo = "merchant_republic";
            n.gov.reformEnds = 300;
            final List<Reforms.Kind> k = kinds(Reforms.day(state, C, n, 300, ON));
            if (k.contains(Reforms.Kind.REJECTED))
            {
                rejected++;
                assertEquals(35, n.gov.legitimacy, 1e-9, "an AI ruler whose reform fails loses 5 Legitimacy");
                assertEquals(300 + Reforms.AI_COOLDOWN, n.gov.reformCooldown);
                assertNull(n.gov.reformStage);
            }
            else
            {
                assertTrue(k.contains(Reforms.Kind.TRANSITION), k.toString());
            }
        }
        assertEquals(0.75, rejected / (double) runs, 0.03, rejected + " of " + runs);
    }

    @Test
    void aPlayerReformIsAProjectThatCostsInfluenceAndCanBeAbandoned()
    {
        final Nation p = GovTestNations.player(C, "monarchy");
        p.gov.chosen = true;
        final WorldState state = world(p);
        final List<String> eligible = List.of("monarchy", "merchant_republic", "polis");
        GovTestNations.stats(p, 60, 60, 70, 30);
        assertEquals(Reforms.Start.NO_INFLUENCE, Reforms.start(C, p, "polis", eligible, 10, Reforms.DEFAULT_COST));
        p.gov.influence = 50;
        assertEquals(Reforms.Start.SAME, Reforms.check(C, p, "monarchy", eligible, 10, Reforms.DEFAULT_COST));
        assertEquals(Reforms.Start.NOT_ELIGIBLE, Reforms.check(C, p, "jarldom", eligible, 10, Reforms.DEFAULT_COST));
        assertEquals(Reforms.Start.STARTED, Reforms.start(C, p, "polis", eligible, 10, Reforms.DEFAULT_COST));
        assertEquals(10, p.gov.influence, 1e-9);
        assertEquals(Reforms.Start.RUNNING, Reforms.check(C, p, "merchant_republic", eligible, 11, Reforms.DEFAULT_COST));
        // Abandoned during the debate: half the Influence comes back, no new reform for 30 days.
        assertTrue(Reforms.abandon(p, 12));
        assertEquals(30, p.gov.influence, 1e-9);
        assertEquals(Reforms.Start.COOLDOWN, Reforms.check(C, p, "polis", eligible, 41, Reforms.DEFAULT_COST));
        p.gov.influence = 60;
        p.gov.policies.add("royal_decrees");
        p.gov.policies.add("light_taxes");
        assertEquals(Reforms.Start.STARTED, Reforms.start(C, p, "polis", eligible, 42, Reforms.DEFAULT_COST));
        final List<Reforms.Change> c = days(state, p, 43, 42 + Reforms.DEBATE_DAYS + Reforms.TRANSITION_DAYS);
        assertEquals(List.of(Reforms.Kind.TRANSITION, Reforms.Kind.REFORMED), kinds(c).stream()
            .filter(k -> k != Reforms.Kind.BELOW && k != Reforms.Kind.ABOVE).toList());
        assertEquals("polis", p.government);
        assertNull(p.nameForm, "a player faction keeps its colony's own name");
        assertEquals(List.of("light_taxes"), p.gov.policies, "the Monarchy's Royal Decrees go, shared policies stay");
        assertEquals(50, p.gov.legitimacy, 1e-9);
        assertTrue(p.gov.chosen);
        // Abandoning during the transition costs 5 Legitimacy instead.
        p.gov.influence = 60;
        assertEquals(Reforms.Start.STARTED, Reforms.start(C, p, "merchant_republic", eligible, 200, Reforms.DEFAULT_COST));
        days(state, p, 201, 200 + Reforms.DEBATE_DAYS);
        assertEquals(Reforms.TRANSITION, p.gov.reformStage);
        final double before = p.gov.legitimacy;
        assertTrue(Reforms.abandon(p, 215));
        assertEquals(before - 5, p.gov.legitimacy, 1e-9);
        assertFalse(Reforms.abandon(p, 216), "nothing left to abandon");
    }

    @Test
    void aPlayerFactionIsNeverOverthrown()
    {
        final Nation p = GovTestNations.player(C, "monarchy");
        p.gov.chosen = true;
        final WorldState state = world(p);
        GovTestNations.stats(p, 5, 5, 20, 0);
        final List<Reforms.Kind> k = kinds(days(state, p, 1, 500));
        assertEquals(List.of(Reforms.Kind.BELOW, Reforms.Kind.UNREST), k, "unrest is reported, nothing else happens (D-G19)");
        assertEquals("monarchy", p.government);
    }

    @Test
    void aRisingFadesWhenStabilityRecoversAndOtherwiseBecomesARevolution()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        n.nameForm = Governments.KINGDOM_FORM;
        final WorldState state = world(n);
        GovTestNations.stats(n, 40, 20, 50, 60);
        n.gov.reformStage = Reforms.RISING;
        n.gov.reformTo = "merchant_republic";
        n.gov.reformEnds = 300;
        assertEquals(List.of(Reforms.Kind.FADED), kinds(Reforms.day(state, C, n, 300, ON)));
        assertEquals("monarchy", n.government);
        assertEquals(300 + Reforms.AI_COOLDOWN, n.gov.reformCooldown);

        n.gov.stability = 15;
        n.gov.lowDays = 30;
        n.gov.policies.add("royal_decrees");
        n.gov.reformStage = Reforms.RISING;
        n.gov.reformTo = "merchant_republic";
        n.gov.reformEnds = 400;
        final String oldLeader = n.leaderName;
        final List<Reforms.Change> c = Reforms.day(state, C, n, 400, ON);
        final Reforms.Change rev = c.stream().filter(x -> x.kind() == Reforms.Kind.REVOLUTION).findFirst().orElseThrow();
        assertEquals("monarchy", rev.from());
        assertEquals("merchant_republic", n.government);
        assertNotNull(rev.succession());
        assertNotEquals(oldLeader, n.leaderName, "a new ruler");
        assertEquals(Reforms.REVOLUTION_OUTCOME, n.gov.lastSuccession);
        assertTrue(n.history.stream().anyMatch(e -> FactionEvent.SUCCESSION.equals(e.type) && Reforms.REVOLUTION_OUTCOME.equals(e.b)));
        assertEquals(Reforms.REVOLUTION_STABILITY, n.gov.stability, 1e-9);
        assertEquals(Reforms.REVOLUTION_LEGITIMACY, n.gov.legitimacy, 1e-9);
        assertTrue(n.gov.policies.isEmpty());
        assertEquals(30, n.gov.influence, 1e-9, "half the Influence");
        assertEquals(Reforms.DISORDER_OUTPUT, Reforms.output(n.gov, 400), 1e-9);
        assertEquals(Reforms.DISORDER_OUTPUT, Reforms.output(n.gov, 429), 1e-9);
        assertEquals(0, Reforms.output(n.gov, 430), 1e-9, "30 days of disorder");
        assertNotEquals(Governments.KINGDOM_FORM, n.nameForm);
        assertEquals(400 + Reforms.MIN_TENURE, n.gov.reformCooldown);
    }

    @Test
    void aNordicSpruceJarldomHasNothingToChangeToSoARisingEndsInACoup()
    {
        final Nation n = GovTestNations.ai(C, "jarldom");
        n.culture = "northfolk";
        n.nameForm = Governments.JARLDOM_FORM;
        final Settlement cap = new Settlement();
        cap.id = "cap";
        cap.nation = n.id;
        cap.stylePack = "Nordic Spruce";
        n.capital = cap.id;
        final WorldState state = world(n);
        state.settlements.put(cap.id, cap);
        assertTrue(Reforms.candidates(state, C, n).isEmpty(), Reforms.candidates(state, C, n).toString());
        GovTestNations.stats(n, 10, 20, 50, 40);
        final List<Reforms.Change> c = Reforms.forceRevolution(state, C, n, 200, S);
        assertEquals(List.of(Reforms.Kind.COUP), kinds(c));
        assertEquals("jarldom", n.government);
        assertEquals(Governments.JARLDOM_FORM, n.nameForm);
        assertEquals(Reforms.COUP_OUTCOME, n.gov.lastSuccession);
        // Without the Nordic Spruce pairing, Northfolk may become a Clan Chiefdom, Military Order State or Monarchy.
        cap.stylePack = "Caledonia";
        assertEquals(Set.of("clan_chiefdom", "military_order_state", "monarchy"), Reforms.candidates(state, C, n).keySet());
    }

    @Test
    void kingdomStaysMonarchyThroughEveryChange()
    {
        for (int seed = 0; seed < 60; seed++)
        {
            final Nation n = GovTestNations.ai(C, "monarchy");
            n.id = "k_" + seed;
            n.nameForm = Governments.KINGDOM_FORM;
            n.leaderSeed = seed;
            final WorldState state = world(n);
            for (int round = 0; round < 3; round++)
            {
                GovTestNations.stats(n, 10, 20, 50, 40);
                Reforms.forceRevolution(state, C, n, 100 + round * 200L, S);
                assertEquals(Governments.KINGDOM_FORM.equals(n.nameForm), Governments.MONARCHY.equals(n.government),
                    n.government + " " + n.nameForm);
                assertEquals(Governments.nameForm(C.governments.get(n.government), n.gov.seed) != null, n.nameForm != null);
            }
        }
    }

    @Test
    void aReformChangesTheSameGovernmentBonusWithPartners()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        final Nation polis = GovTestNations.ai(C, "polis");
        final Nation monarchy = GovTestNations.ai(C, "monarchy");
        monarchy.id = "t_other_monarchy";
        final WorldState state = world(n, polis, monarchy);
        final Relation toPolis = state.relationOrCreate(n.id, polis.id);
        final Relation toMonarchy = state.relationOrCreate(n.id, monarchy.id);
        toPolis.base = 0;
        toMonarchy.base = 10;
        GovTestNations.stats(n, 50, 60, 70, 50);
        n.gov.reformStage = Reforms.TRANSITION;
        n.gov.reformTo = "polis";
        n.gov.reformEnds = 50;
        Reforms.day(state, C, n, 50, ON);
        assertEquals("polis", n.government);
        assertEquals(Relations.SAME_GOVERNMENT, toPolis.base, 1e-9);
        assertEquals(10 - Relations.SAME_GOVERNMENT, toMonarchy.base, 1e-9);
    }

    @Test
    void reformStateSurvivesASave()
    {
        final Nation n = GovTestNations.ai(C, "monarchy");
        final WorldState state = world(n);
        n.gov.lowDays = 7;
        n.gov.reformStage = Reforms.TRANSITION;
        n.gov.reformTo = "polis";
        n.gov.reformEnds = 77;
        n.gov.reformByPlayer = true;
        n.gov.reformPaid = 40;
        n.gov.reformCooldown = 12;
        n.gov.disorderUntil = 99;
        final GovState back = WorldStateJson.read(WorldStateJson.write(state), w -> { }).nation(n.id).gov;
        assertEquals(7, back.lowDays);
        assertEquals(Reforms.TRANSITION, back.reformStage);
        assertEquals("polis", back.reformTo);
        assertEquals(77, back.reformEnds);
        assertTrue(back.reformByPlayer);
        assertEquals(40, back.reformPaid, 1e-9);
        assertEquals(12, back.reformCooldown);
        assertEquals(99, back.disorderUntil);
        // A save from before Phase 6 has none of these fields.
        final GovState old = new Gson().fromJson("{\"stability\": 40}", GovState.class);
        assertNull(old.reformStage);
        assertEquals(-1, old.reformCooldown);
        assertEquals(-1, old.disorderUntil);
        assertEquals(0, Reforms.output(old, 0), 1e-9);
    }

    @Test
    void everyKindAndOutcomeHasText() throws Exception
    {
        final JsonObject lang;
        try (Reader r = Files.newBufferedReader(Path.of("src/main/resources/assets/colonynations/lang/en_us.json")))
        {
            lang = new Gson().fromJson(r, JsonObject.class);
        }
        for (final Reforms.Kind k : Reforms.Kind.values())
        {
            if (k != Reforms.Kind.BELOW && k != Reforms.Kind.ABOVE)
            {
                assertTrue(lang.has("colonynations.reform_kind." + k.id()), "history text for " + k);
                assertTrue(lang.has("colonynations.news.reform." + k.id()), "news text for " + k);
            }
        }
        for (final String o : List.of(Reforms.REVOLUTION_OUTCOME, Reforms.COUP_OUTCOME))
        {
            assertTrue(lang.has("colonynations.succession_outcome." + o), o);
        }
        assertTrue(lang.has("colonynations.faction.history.government"));
    }
}
