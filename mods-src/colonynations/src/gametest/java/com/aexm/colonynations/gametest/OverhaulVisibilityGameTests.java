package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.AgendaDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.diplomacy.Agendas;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord;
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.perception.Intel;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spec 10 Phase 5 part 2a on a real server (docs/overhaul/design.md 8.1, 8.2 and 8.9; roadmap row 5). Visibility and
 * agendas are off on the GameTest server (system property {@code colonynations.overhaul.diplomacyRules=false}); this test
 * turns them on through {@link DiplomacyService#testVisibility} (AI exchanges off, so no other test's factions are
 * touched) and off again. A player's faction "cnv_p" and two AI factions "cnv_a" (goal maritime commerce, an embargo from
 * the player) and "cnv_b".
 * <ol>
 *   <li>Contact: level 1, 04's intelligence band NONE; the leader page offers a delegation and shows the AI leader's public
 *       agenda, its hidden one unknown.</li>
 *   <li>The player asks for a delegation on the leader page: level 2 (band ENVOYS), a due on the Treasury page while the
 *       economy runs. A asks B: A pays 5 emeralds. An embassy needs an Envoy Hall on both sides (NO_HALL for the
 *       player); with halls A and B open one (level 3) and learn each other's hidden agenda.</li>
 *   <li>One overhaul day: the server counts the real Envoy Halls (none here: simulated capitals), so the embassy closes
 *       (level 2) and the secret is kept; A's public agenda moves its opinion of the player half a point down (the
 *       embargo it dislikes).</li>
 *   <li>Save and reload (the save's JSON) carries the exchanges and the secret.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] visibility} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulVisibilityGameTests
{
    private static final int X = 920_000;
    private static final int Z = 60_000;
    private static final String P = "cnv_p";
    private static final String A = "cnv_a";
    private static final String B = "cnv_b";
    private static final List<String> ALL = List.of(P, A, B);
    private static final String UUID = "00000000-0000-4000-8000-0000000c0a5e";
    private static final String GOAL = "maritime_commerce";
    private static final int WAIT = 3;

    private OverhaulVisibilityGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        EXCHANGE,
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
        List<String> halls = List.of();
        Map<String, Long> delegations = Map.of();
        Map<String, Long> embassies = Map.of();
        Set<String> revealed = Set.of();
        Set<String> dues = Set.of();

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] visibility: {}", line);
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
                    case EXCHANGE -> exchange(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] visibility threw", e);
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
            check(content.agendas.size() == 21, "agendas loaded: " + content.agendas.keySet());
            nextId = state.nextId;
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            recDay = rec.day;
            halls = List.copyOf(rec.envoyHalls);
            delegations = new HashMap<>(rec.delegations);
            embassies = new HashMap<>(rec.embassies);
            revealed = new HashSet<>(rec.revealed.keySet());
            final EconomyRecord eco = state.economy;
            final Set<String> d = new HashSet<>();
            if (eco != null)
            {
                for (final Due due : eco.dues)
                {
                    d.add(due.id);
                }
            }
            dues = d;
            DiplomacyService.testVisibility = new Visibility.Settings(true, true, 5, 15, 0.05, false);
            int i = 0;
            for (final String id : ALL)
            {
                faction(state, content, id, X + i * 400);
                i++;
            }
            final Nation p = state.nation(P);
            p.kind = NationKind.PLAYER;
            p.ownerUuid = UUID;
            p.goal = null;
            state.nation(A).goal = GOAL;
            state.nation(A).treasury.put(Treasury.CURRENCY, 100.0);
            meet(state, P, A, 10).embargo = true;
            meet(state, P, B, 0);
            meet(state, A, B, 20);
            note("set up " + ALL + "; A's goal " + GOAL + ", the player embargoes A");
            stage = Stage.EXCHANGE;
            wait = WAIT;
        }

        private void exchange(final NationsService svc)
        {
            check(Visibility.settings.visibility() && Visibility.settings.agendas(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day = state.day;
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            // Contact: level 1, band NONE; the page offers a delegation and shows A's public agenda, the hidden one unknown.
            check(Visibility.level(state, P, A, day) == Visibility.CONTACT, "P-A level " + Visibility.level(state, P, A, day));
            check(Visibility.intelFor(state, content.threat(), P, A, day, List.of(), false) == Intel.NONE, "contact is not band NONE");
            final AgendaDef pub = Agendas.publicOf(content, state.nation(A));
            check(pub != null && GOAL.equals(pub.goal), "A's public agenda: " + (pub == null ? null : pub.id));
            check(Agendas.hiddenOf(content, state.nation(A)) != null, "A has no hidden agenda");
            PageSnapshot snap = page(svc, state, "");
            check(has(snap, ".visibility") && hasAction(snap, "delegate") && has(snap, ".agenda_public") && has(snap, ".agenda_hidden_unknown"),
                "the leader page at contact: " + keys(snap));
            note("contact: level 1, band NONE; page offers a delegation, shows A's agenda " + pub.id + ", hidden unknown");
            // The player's delegation, asked on the page.
            snap = page(svc, state, "delegate");
            check(snap.status() != null && snap.status().getContents() instanceof TranslatableContents t
                && t.getKey().endsWith(".exchanged_delegation"), "the page's answer: " + snap.status());
            check(Visibility.level(state, P, A, day) == Visibility.DELEGATION, "P-A level after the delegation " + Visibility.level(state, P, A, day));
            check(Visibility.intelFor(state, content.threat(), P, A, day, List.of(), false) == Intel.ENVOYS, "a delegation is not band ENVOYS");
            check(rec.delegations.containsKey(Relation.key(P, A)), "the delegation was not saved");
            final boolean economy = EconomySettings.get().enabled();
            boolean due = false;
            if (state.economy != null)
            {
                for (final Due x : state.economy.dues)
                {
                    due |= P.equals(x.faction) && Category.GIFT.id().equals(x.category) && !dues.contains(x.id);
                }
            }
            check(due == economy, "economy " + economy + " but a due for the delegation: " + due);
            note("the player's delegation: level 2, band ENVOYS; economy " + economy + ", due " + due);
            // A asks B: A pays; an embassy needs halls.
            final double before = Treasury.funds(state, state.nation(A), day);
            check(Visibility.exchange(state, content, Visibility.Kind.EMBASSY, A, B, day, DiplomacyService.ledgerCap()) == Visibility.Verdict.NO_DELEGATION,
                "an embassy without a delegation");
            check(Visibility.exchange(state, content, Visibility.Kind.DELEGATION, A, B, day, DiplomacyService.ledgerCap()) == Visibility.Verdict.OK,
                "A's delegation to B");
            final double paid = before - Treasury.funds(state, state.nation(A), day);
            check(Math.abs(paid - 5) < 1e-6, "A paid " + paid + ", not 5");
            check(Visibility.check(state, Visibility.Kind.EMBASSY, P, A, day) == Visibility.Verdict.NO_HALL, "the player's embassy without halls: "
                + Visibility.check(state, Visibility.Kind.EMBASSY, P, A, day));
            final List<String> withHalls = new ArrayList<>(rec.envoyHalls);
            withHalls.add(A);
            withHalls.add(B);
            rec.envoyHalls = withHalls;
            check(Visibility.exchange(state, content, Visibility.Kind.EMBASSY, A, B, day, DiplomacyService.ledgerCap()) == Visibility.Verdict.OK,
                "A's embassy with B");
            check(Visibility.level(state, A, B, day) == Visibility.EMBASSY, "A-B level " + Visibility.level(state, A, B, day));
            check(Agendas.knows(state, A, B, day) && Agendas.knows(state, B, A, day), "the embassy did not tell the hidden agendas");
            check(!Agendas.knows(state, P, A, day), "the player knows A's hidden agenda without an embassy");
            note("A paid 5 for its delegation; with halls A and B opened an embassy (level 3) and know each other's hidden agenda");
            stage = Stage.DAY;
        }

        private void day(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            final Relation pa = state.relation(P, A);
            final AgendaDef pub = Agendas.publicOf(content, state.nation(A));
            final double before = Agendas.value(pa, pub.id, A);
            final long d1 = Math.max(rec.day + 1, OverhaulClock.day() + 1);
            final DiplomacyDay.Result r = DiplomacyService.run(svc, d1);
            check(r.steps() >= 1, "the day did not run: " + r);
            final long day = state.day;
            check(!rec.envoyHalls.contains(A) && !rec.envoyHalls.contains(B), "the server's count kept halls for simulated capitals: " + rec.envoyHalls);
            check(r.visibility().closed() >= 1 && Visibility.level(state, A, B, day) == Visibility.DELEGATION,
                "the embassy did not close: " + r.visibility() + ", level " + Visibility.level(state, A, B, day));
            check(Agendas.knows(state, A, B, day), "A forgot B's hidden agenda when the embassy closed");
            final double after = Agendas.value(pa, pub.id, A);
            final double expected = Math.max(-Agendas.CAP, before - Agendas.STEP * r.steps());
            check(Math.abs(after - expected) < 0.001, "A's agenda opinion of the player: " + before + " -> " + after + ", not " + expected);
            note("overhaul day " + d1 + ": no real Envoy Halls, the embassy closed, the secret kept; A's agenda " + before + " -> " + after);
            // Save and reload.
            final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
            final DiplomacyRecord copy = back.overhaul.diplomacy;
            check(copy.delegations.containsKey(Relation.key(P, A)) && copy.delegations.containsKey(Relation.key(A, B))
                && copy.revealed.containsKey(A + ">" + B) && Visibility.level(back, P, A, day) == Visibility.DELEGATION
                && Agendas.value(back.relation(P, A), pub.id, A) == after, "the reloaded copy differs: " + copy.delegations.keySet() + ", "
                + copy.revealed.keySet());
            note("saved and reloaded: exchanges, the secret and the agenda opinion are kept");
            stage = Stage.DONE;
        }

        private PageSnapshot page(final NationsService svc, final WorldState state, final String action)
        {
            final LinkId link = new LinkId(Chapter.DIPLOMACY, "leader", A);
            final LedgerApi.PageDef page = LedgerApi.page(link);
            check(page != null, "the leader page is not registered");
            return page.provider().build(new LedgerContext(null, UUID, svc, state, state.nation(P), state.day, link, action));
        }

        private static boolean has(final PageSnapshot snap, final String suffix)
        {
            for (final LedgerBlock b : snap.blocks())
            {
                if (key(b.text()).endsWith(suffix))
                {
                    return true;
                }
            }
            return false;
        }

        private static boolean hasAction(final PageSnapshot snap, final String action)
        {
            for (final LedgerBlock b : snap.blocks())
            {
                if (action.equals(b.action()))
                {
                    return true;
                }
            }
            return false;
        }

        private static List<String> keys(final PageSnapshot snap)
        {
            final List<String> out = new ArrayList<>();
            for (final LedgerBlock b : snap.blocks())
            {
                out.add(key(b.text()));
            }
            return out;
        }

        private static String key(final Component c)
        {
            return c != null && c.getContents() instanceof TranslatableContents t ? t.getKey() : String.valueOf(c);
        }

        private static Relation meet(final WorldState state, final String x, final String y, final double opinion)
        {
            final Relation r = state.relationOrCreate(x, y);
            r.base = opinion;
            r.trust = 50;
            return r;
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
            DiplomacyService.testVisibility = null;
            final WorldState state = svc.state();
            final DiplomacyRecord rec = state.overhaul.diplomacy;
            rec.delegations.clear();
            rec.delegations.putAll(delegations);
            rec.embassies.clear();
            rec.embassies.putAll(embassies);
            rec.revealed.keySet().removeIf(k -> !revealed.contains(k));
            rec.envoyHalls = new ArrayList<>(halls);
            rec.day = recDay;
            if (state.economy != null)
            {
                state.economy.dues.removeIf(d -> !dues.contains(d.id) && ALL.contains(d.faction));
            }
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

    /** Spec 10 Phase 5 part 2a: visibility levels rise with exchanges; an embassy reveals a hidden agenda; agendas move opinion. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "colonynations_ovisibility")
    public static void exchangesRaiseVisibilityAndRevealAgendas(final GameTestHelper helper)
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
                throw new GameTestAssertException("visibility test at stage " + sc.stage);
            }
        });
    }
}
