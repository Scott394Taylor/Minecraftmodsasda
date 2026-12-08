package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.GrievanceScore;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.overhaul.diplomacy.Reliability;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Wars;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Spec 10 Phase 5 part 1 on a real server (docs/overhaul/design.md 8.3, 8.4 and 8.8; roadmap row 5). The diplomacy rules
 * are off on the GameTest server (system property {@code colonynations.overhaul.diplomacyRules=false}); this test turns
 * them on through {@link DiplomacyService#testSettings} (AI denouncements off, so no other test's factions are touched)
 * and off again. Three AI factions: "cnr_a" and "cnr_b" sign a non-aggression pact; "cnr_c" is Friendly with "cnr_a".
 * <ol>
 *   <li>"Reliability falls after breaking a pact": B breaks the pact on the day it was signed: Reliability 60 -&gt; 35
 *       (Doubtful), A holds grievance 45 and 01's casus belli {@code broken_treaty}; the grievance event is posted.</li>
 *   <li>One overhaul day: G 45 -&gt; 44.1; C's third-party term toward B -8.82; running the same day again changes nothing
 *       (the timers count game days only, so a paused game freezes them: R-V12, game-time part).</li>
 *   <li>Save and reload (the save's JSON): the copy carries Reliability, the grievance and the day; the next day gives the
 *       same grievance on the copy and on the server (resume exactly). The leader page shows B's Reliability to A.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] diplomacy} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulDiplomacyGameTests
{
    private static final int X = 910_000;
    private static final int Z = 60_000;
    private static final String A = "cnr_a";
    private static final String B = "cnr_b";
    private static final String C = "cnr_c";
    private static final List<String> ALL = List.of(A, B, C);
    private static final int WAIT = 3;

    private OverhaulDiplomacyGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        BREAK,
        POSTED,
        DAY,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        long recDay;
        Set<String> rated = Set.of();
        Treaty nap;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] diplomacy: {}", line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        @Override
        public void run()
        {
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            if (wait > 0)
            {
                wait--;
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case BREAK -> breakPact(svc);
                    case POSTED -> posted(svc);
                    case DAY -> day(svc);
                    default -> {
                    }
                }
                if (stage == Stage.DONE)
                {
                    note("PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] diplomacy threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        private void setup(final NationsService svc)
        {
            check(OverhaulClock.day() >= 0, "the overhaul clock has not started");
            final WorldState state = svc.state();
            final Content content = svc.content();
            check(content.grievanceRules.size() == Grievances.RULES.size(), "grievance rules loaded: " + content.grievanceRules.keySet());
            nextId = state.nextId;
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            recDay = rec.day;
            rated = new HashSet<>(rec.reliability.keySet());
            DiplomacyService.testSettings = new DiplomacyRules.Settings(true, true, true, 20, 30, false);
            int i = 0;
            for (final String id : ALL)
            {
                faction(state, content, id, X + i * 400);
                i++;
            }
            meet(state, A, B, 0, 50);
            meet(state, C, A, 60, 60);
            meet(state, C, B, 0, 50);
            nap = Treaties.sign(state, content, content.treaties.get("non_aggression"), A, B, state.day, DiplomacyService.ledgerCap());
            check(nap != null, "the pact was not signed");
            note("set up " + ALL + ", pact " + nap.id + " signed on day " + state.day);
            stage = Stage.BREAK;
            wait = WAIT;
        }

        private void breakPact(final NationsService svc)
        {
            check(DiplomacyRules.settings.reliability() && DiplomacyRules.settings.grievances(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final double before = Reliability.of(state, B);
            check(before == Reliability.START, "B starts at " + before + ", not 60");
            Treaties.breakTreaty(state, content, nap, B, state.day, DiplomacyService.ledgerCap());
            final double after = Reliability.of(state, B);
            check(after == 35.0, "Reliability after an early break: " + after + ", not 35");
            check(Reliability.level(after) == Reliability.Level.DOUBTFUL, "level " + Reliability.level(after));
            check(Grievances.value(state, A, B) == 45.0, "A's grievance: " + Grievances.value(state, A, B) + ", not 45");
            check(!Wars.grievances(state, A, B, state.day).isEmpty(), "01's casus belli broken_treaty is missing");
            check(!state.overhaul.diplomacy.added.isEmpty(), "no grievance waits to be posted");
            note("B broke the pact: Reliability " + before + " -> " + after + " (" + Reliability.level(after).id + "), G(A <- B) 45");
            stage = Stage.POSTED;
            wait = 1;
        }

        private void posted(final NationsService svc)
        {
            check(svc.state().overhaul.diplomacy.added.isEmpty(), "the grievance event was not posted by the tick");
            stage = Stage.DAY;
        }

        private void day(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            final long d1 = Math.max(rec.day + 1, OverhaulClock.day() + 1);
            final DiplomacyDay.Result r = DiplomacyService.run(svc, d1);
            check(r.steps() >= 1, "the day did not run: " + r);
            final double g1 = Grievances.value(state, A, B);
            check(Math.abs(g1 - 45 * Math.pow(0.98, r.steps())) < 0.001, "after " + r.steps() + " day(s) G = " + g1);
            final Relation cb = state.relation(C, B);
            final double third = cb.modifiers.stream().filter(m -> Grievances.MODIFIER.equals(m.reason)).mapToDouble(m -> m.amount).sum();
            check(Math.abs(third + 0.2 * g1) < 0.01, "C's term toward B is " + third + ", not " + (-0.2 * g1));
            final DiplomacyDay.Result again = DiplomacyService.run(svc, d1);
            check(again.steps() == 0 && Grievances.value(state, A, B) == g1, "the same day ran twice: " + again);
            note("overhaul day " + d1 + ": G 45 -> " + g1 + ", C toward B " + third + "; the same day again changed nothing");
            // Save and reload, then one more day on both.
            // The day's run let B's Reliability recover a little from 35 (design 8.3), so the copy is compared with today's value.
            final double rb = Reliability.of(state, B);
            check(Math.abs(rb - Math.min(Reliability.RECOVER_TO, 35.0 + r.steps() * Reliability.RECOVERY)) < 0.01,
                "B's Reliability after " + r.steps() + " day(s): " + rb);
            final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
            final GrievanceScore copy = back.overhaul.diplomacy.grievances.get(Grievances.key(A, B));
            check(copy != null && copy.value == g1 && back.overhaul.diplomacy.day == d1 && Reliability.of(back, B) == rb,
                "the reloaded copy differs: " + (copy == null ? "no grievance" : copy.value) + ", day " + back.overhaul.diplomacy.day
                    + ", Reliability " + Reliability.of(back, B) + " (server " + rb + ")");
            DiplomacyDay.run(back, content, d1 + 1, back.day, DiplomacyService.ledgerCap());
            DiplomacyService.run(svc, d1 + 1);
            final double g2 = Grievances.value(state, A, B);
            check(Math.abs(g2 - g1 * 0.98) < 0.001 && g2 == Grievances.value(back, A, B)
                && Reliability.of(state, B) == Reliability.of(back, B), "the next day: server " + g2 + ", copy "
                + Grievances.value(back, A, B) + "; Reliability server " + Reliability.of(state, B) + ", copy " + Reliability.of(back, B));
            note("saved and reloaded: the next day gives " + g2 + " on both");
            // The leader page: A reads B's Reliability.
            final LinkId link = new LinkId(Chapter.DIPLOMACY, "leader", B);
            final LedgerApi.PageDef page = LedgerApi.page(link);
            check(page != null, "the leader page is not registered");
            final PageSnapshot snap = page.provider().build(new LedgerContext(null, null, svc, state, state.nation(A), state.day, link, ""));
            final String expected = String.format(java.util.Locale.ROOT, "%.1f", Reliability.of(state, B));
            boolean shown = false;
            for (final LedgerBlock b : snap.blocks())
            {
                if (b.text().getContents() instanceof TranslatableContents t && t.getKey().endsWith(".reliability_them"))
                {
                    shown = List.of(t.getArgs()).contains(expected);
                }
            }
            check(shown, "the leader page does not show B's Reliability " + expected + ": " + snap.blocks().size() + " block(s)");
            note("the leader page shows B's Reliability " + expected + " to A");
            stage = Stage.DONE;
        }

        private static void meet(final WorldState state, final String x, final String y, final double opinion, final double trust)
        {
            final Relation r = state.relationOrCreate(x, y);
            r.base = opinion;
            r.trust = trust;
        }

        private void faction(final WorldState state, final Content content, final String id, final int x)
        {
            final Nation n = new Nation();
            n.id = id;
            n.name = id;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 11L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            final Settlement s = new Settlement();
            s.id = id + "_s";
            s.nation = id;
            s.name = id + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = Z;
            s.population = 8;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.settlements.put(s.id, s);
            state.nations.put(id, n);
        }

        private void cleanUp(final NationsService svc)
        {
            DiplomacyService.testSettings = null;
            final WorldState state = svc.state();
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            rec.reliability.keySet().removeIf(id -> !rated.contains(id));
            rec.grievances.values().removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.target));
            rec.denouncements.values().removeIf(d -> ALL.contains(d.from) || ALL.contains(d.to));
            rec.drainAdded();
            rec.drainNews();
            rec.day = recDay;
            state.grievances.removeIf(g -> ALL.contains(g.holder) || ALL.contains(g.target));
            for (final String id : ALL)
            {
                state.nations.remove(id);
                state.settlements.remove(id + "_s");
                state.ledgers.remove(id);
                state.capitals.remove(id);
                state.religion.states.remove(id);
                state.religion.towns.remove(id + "_s");
            }
            state.relations.values().removeIf(r -> ALL.contains(r.a) || ALL.contains(r.b));
            state.treaties.removeIf(t -> ALL.contains(t.a) || ALL.contains(t.b));
            for (final Nation other : state.nations.values())
            {
                other.knownBy.removeAll(ALL);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            svc.markDirty();
            NationsGameTests.undrive(this);
        }
    }

    /** Spec 10 Phase 5 part 1: "Reliability falls after breaking a pact"; grievance timers count game days and survive a reload. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "colonynations_odiplomacy")
    public static void reliabilityFallsAfterBreakingAPact(final GameTestHelper helper)
    {
        final Scenario sc = new Scenario(helper.getLevel());
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("diplomacy test at stage " + sc.stage);
            }
        });
    }
}
