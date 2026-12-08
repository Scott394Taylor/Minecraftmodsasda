package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.overhaul.diplomacy.Deals;
import com.aexm.colonynations.overhaul.ledger.DealPage;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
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
import java.util.List;

/**
 * Spec 10 Phase 5 part 3a on a real server (docs/overhaul/design.md 8.7 and 8.11; roadmap row 5). The deal rules are off on
 * the GameTest server (system property {@code colonynations.overhaul.diplomacyRules=false}); this test turns them on
 * through {@link com.aexm.colonynations.overhaul.server.DiplomacyService#testDeals} and off again. A player's faction
 * "cndl_p" (its owner has dealt with the AI) and an AI faction "cndl_a"; the AI's opinion is set so that one treaty is
 * a soft refusal the AI would sign for a payment.
 * <ol>
 *   <li>The Realm Ledger's leader page links the deal page; the deal page shows the treaty's willingness bar and links
 *       its detail page, which lists the payments with "Send".</li>
 *   <li>"Send" with 10 emeralds puts an envoy on the road carrying 10; with nothing, one carrying 0.</li>
 *   <li>The envoy arrives: the AI counters (asks emeralds), no cooldown, the counter survives a save.</li>
 *   <li>"Accept" on the deal page signs the treaty and the player's faction owes the AI the asked emeralds (a due,
 *       Emerald Economy design 2.5); the counter is gone.</li>
 * </ol>
 * Everything added is removed again. Lines starting {@code [colonynations-test] deals} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverhaulDealGameTests
{
    private static final int X = 940_000;
    private static final int Z = 60_000;
    private static final String P = "cndl_p";
    private static final String A = "cndl_a";
    private static final List<String> ALL = List.of(P, A);
    private static final String UUID = "00000000-0000-4000-8000-0000000c0d7e";
    private static final int WAIT = 3;

    private OverhaulDealGameTests()
    {
    }

    private enum Stage
    {
        SETUP,
        PAGES,
        ARRIVE,
        ACCEPT,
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
        String treaty;
        int expectedAsk;
        int ask;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] deals: {}", line);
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
                    case PAGES -> pages(svc);
                    case ARRIVE -> arrive(svc);
                    case ACCEPT -> accept(svc);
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
                ColonyNations.LOGGER.error("[colonynations-test] deals threw", e);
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
            final WorldState state = svc.state();
            final Content content = svc.content();
            nextId = state.nextId;
            com.aexm.colonynations.overhaul.server.DiplomacyService.testDeals = Deals.Settings.defaults();
            faction(state, content, P, X);
            faction(state, content, A, X + 400);
            final Nation p = state.nation(P);
            p.kind = NationKind.PLAYER;
            p.ownerUuid = UUID;
            p.goal = null;
            final Nation a = state.nation(A);
            a.knownBy.add(UUID);
            a.insight.put(UUID, Diplomacy.DEALT);
            final Relation r = state.relationOrCreate(P, A);
            r.trust = 50;
            note("set up " + ALL + "; the player's owner has dealt with the AI");
            stage = Stage.PAGES;
            wait = WAIT;
        }

        private void pages(final NationsService svc)
        {
            check(Deals.settings.deals(), "the test settings were not applied by the tick");
            final WorldState state = svc.state();
            final Content content = svc.content();
            final Nation p = state.nation(P);
            final Nation a = state.nation(A);
            check(Deals.canPay(p), "the player's faction cannot pay: is the Emerald Economy (economy.enabled) off on the test server?");
            pick(state, content, p, a);
            // The leader page links the deal page, which links the treaty's detail page.
            check(links(page(svc, state, Chapter.DIPLOMACY, "leader", A, ""), DealPage.link(A)), "the leader page does not link the deal page");
            final PageSnapshot overview = page(svc, state, Chapter.DIPLOMACY, DealPage.PAGE, A, "");
            check(has(overview, ".header") && links(overview, DealPage.link(A, treaty)), "the deal page: " + keys(overview));
            check(willingLine(overview), "no willingness line: " + keys(overview));
            final String detailEntity = A + "." + treaty;
            PageSnapshot detail = page(svc, state, Chapter.DIPLOMACY, DealPage.PAGE, detailEntity, "");
            check(willingLine(detail) && hasAction(detail, "propose_" + treaty + "_0") && hasAction(detail, "propose_" + treaty + "_10"),
                "the detail page: " + keys(detail) + " actions " + actions(detail));
            // "Send" with 10 emeralds: an envoy carrying 10.
            detail = page(svc, state, Chapter.DIPLOMACY, DealPage.PAGE, detailEntity, "propose_" + treaty + "_10");
            check(key(detail.status()).equals("colonynations.diplomacy.envoy_sent"), "the page's answer to Send 10: " + key(detail.status()));
            Envoy e = Envoys.onTheRoad(state, P, A);
            check(e != null && e.kind == Envoy.Kind.PROPOSE && treaty.equals(e.treaty) && e.amount == 10, "the envoy with 10: " + describe(e));
            check(!hasAction(page(svc, state, Chapter.DIPLOMACY, DealPage.PAGE, detailEntity, ""), "propose_" + treaty + "_0"),
                "Send is offered while an envoy is on the road");
            state.envoys.remove(e);
            // "Send" with nothing: the envoy the rest of the test follows.
            detail = page(svc, state, Chapter.DIPLOMACY, DealPage.PAGE, detailEntity, "propose_" + treaty + "_0");
            check(key(detail.status()).equals("colonynations.diplomacy.envoy_sent"), "the page's answer to Send 0: " + key(detail.status()));
            e = Envoys.onTheRoad(state, P, A);
            check(e != null && e.amount == 0 && treaty.equals(e.treaty), "the envoy with nothing: " + describe(e));
            note("deal page: " + treaty + " willing " + judge(state, content, p, a, 0).willingness() + "%, asks " + expectedAsk
                + "; envoys sent with 10 and with nothing");
            stage = Stage.ARRIVE;
            wait = WAIT;
        }

        private void arrive(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final Nation p = state.nation(P);
            final Nation a = state.nation(A);
            final long day = state.day;
            final Envoy e = Envoys.onTheRoad(state, P, A);
            check(e != null, "the envoy left the road early");
            final Deals.Deal before = judge(state, content, p, a, 0);
            check(before != null && before.verdict() == Deals.Verdict.COUNTER, "the AI's judgement changed before arrival: " + before);
            expectedAsk = before.ask();
            state.envoys.remove(e);
            e.lost = false;
            svc.diplomacy().arrive(e, day);
            final Deals.Counter c = Deals.counterOf(state, P, A, treaty, day);
            check(c != null && Math.abs(c.ask - expectedAsk) <= 2 && c.ask >= 1, "the counter-offer: " + (c == null ? null : c.ask) + " (expected "
                + expectedAsk + ")");
            ask = c.ask;
            final Relation r = state.relation(P, A);
            check(!Treaties.onCooldown(r, treaty, day), "a counter-offer put the treaty on cooldown");
            check(find(state) == null, "the treaty was signed without the payment");
            final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
            final Deals.Counter b = Deals.counterOf(back, P, A, treaty, day);
            check(b != null && b.ask == ask && b.day == c.day, "the reloaded counter differs: " + (b == null ? null : b.ask));
            note("the envoy arrived: the AI asks " + ask + " emeralds for " + treaty + ", no cooldown, the counter survives a save");
            stage = Stage.ACCEPT;
            wait = WAIT;
        }

        private void accept(final NationsService svc)
        {
            final WorldState state = svc.state();
            final String detailEntity = A + "." + treaty;
            PageSnapshot detail = page(svc, state, Chapter.DIPLOMACY, DealPage.PAGE, detailEntity, "");
            check(has(detail, ".counter") && hasAction(detail, "accept_" + treaty), "the counter row: " + keys(detail) + " actions " + actions(detail));
            final int duesBefore = Dues.of(state, P).size();
            detail = page(svc, state, Chapter.DIPLOMACY, DealPage.PAGE, detailEntity, "accept_" + treaty);
            final Treaty t = find(state);
            check(t != null, "accepting the counter signed nothing: " + key(detail.status()));
            check(Deals.counterOf(state, P, A, treaty, state.day) == null, "the counter is still there");
            final List<Due> dues = Dues.of(state, P);
            check(dues.size() == duesBefore + 1, "dues " + duesBefore + " -> " + dues.size());
            final Due d = dues.get(dues.size() - 1);
            check(Math.abs(d.amount - ask) < 1e-6 && Account.faction(A).key().equals(d.creditor) && "gift".equals(d.category),
                "the due: " + d.amount + " to " + d.creditor + " (" + d.category + ")");
            note("accepted on the page: " + treaty + " signed, the player's faction owes " + ask + " emeralds to " + A);
            stage = Stage.DONE;
        }

        /** The offered treaty and the opinion for which the AI counters with an ask of 5 to 60 emeralds. */
        private void pick(final WorldState state, final Content content, final Nation p, final Nation a)
        {
            final Relation r = state.relationOrCreate(P, A);
            final List<String> seen = new ArrayList<>();
            for (int base = -30; base <= 60; base++)
            {
                r.base = base;
                for (final TreatyDef def : content.treaties.values())
                {
                    if (!def.proposable || def.subordinate || !Treaties.offered(def))
                    {
                        continue;
                    }
                    treaty = def.id;
                    final Deals.Deal d = judge(state, content, p, a, 0);
                    if (base % 15 == 0 && d != null)
                    {
                        seen.add(base + ":" + def.id + "=" + d.verdict() + "/" + d.ask() + "/" + d.reason());
                    }
                    if (d != null && d.verdict() == Deals.Verdict.COUNTER && d.ask() >= 5 && d.ask() <= 60)
                    {
                        expectedAsk = d.ask();
                        note("opinion base " + base + ": " + def.id + " is a counter-offer asking " + d.ask() + " (U' " + d.utility() + ")");
                        return;
                    }
                }
            }
            treaty = null;
            throw new IllegalStateException("no treaty becomes a counter-offer at any opinion: " + seen);
        }

        private Deals.Deal judge(final WorldState state, final Content content, final Nation p, final Nation a, final int pay)
        {
            final TreatyDef def = content.treaties.get(treaty);
            final ProposalEvaluator.Result res = Diplomacy.evaluate(state, content, p, a, def, state.day, aggressiveness(),
                DiplomacyService::modLoaded, null);
            return Deals.judge(state, content, a, p, res, pay, state.day);
        }

        private static double aggressiveness()
        {
            try
            {
                return NationsConfig.AGGRESSIVENESS.get();
            }
            catch (final RuntimeException e)
            {
                return 1.0;
            }
        }

        private Treaty find(final WorldState state)
        {
            for (final Treaty t : state.treaties)
            {
                if (treaty.equals(t.type) && ALL.contains(t.a) && ALL.contains(t.b))
                {
                    return t;
                }
            }
            return null;
        }

        private static String describe(final Envoy e)
        {
            return e == null ? "none" : e.kind + " " + e.treaty + " amount " + e.amount;
        }

        private PageSnapshot page(final NationsService svc, final WorldState state, final Chapter chapter, final String pageId, final String entity,
                                  final String action)
        {
            final LinkId link = new LinkId(chapter, pageId, entity);
            final LedgerApi.PageDef page = LedgerApi.page(link);
            check(page != null, "page " + pageId + " is not registered");
            return page.provider().build(new LedgerContext(null, UUID, svc, state, state.nation(P), state.day, link, action));
        }

        /** The willingness line: "line_full", "line_hint" or "line_hidden" (DealPage.willingLine), with "willing" as its label. */
        private static boolean willingLine(final PageSnapshot snap)
        {
            return has(snap, ".line_full") || has(snap, ".line_hint") || has(snap, ".line_hidden");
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

        private static boolean links(final PageSnapshot snap, final String link)
        {
            for (final LedgerBlock b : snap.blocks())
            {
                if (link.equals(b.link()))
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

        private static List<String> actions(final PageSnapshot snap)
        {
            final List<String> out = new ArrayList<>();
            for (final LedgerBlock b : snap.blocks())
            {
                if (b.action() != null && !b.action().isEmpty())
                {
                    out.add(b.action());
                }
            }
            return out;
        }

        private static String key(final Component c)
        {
            return c != null && c.getContents() instanceof TranslatableContents t ? t.getKey() : String.valueOf(c);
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
            com.aexm.colonynations.overhaul.server.DiplomacyService.testDeals = null;
            final WorldState state = svc.state();
            state.overhaul.diplomacy.counters.removeIf(c -> ALL.contains(c.proposer) || ALL.contains(c.ai));
            state.envoys.removeIf(e -> ALL.contains(e.from) || ALL.contains(e.to));
            if (state.economy != null)
            {
                state.economy.dues.removeIf(d -> ALL.contains(d.faction));
                state.economy.books.keySet().removeAll(ALL);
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

    /** Spec 10 Phase 5 part 3a: the deal page sends a payment by envoy, the AI counters, and accepting the counter signs and owes. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "colonynations_odeal")
    public static void aCounterOfferAcceptedOnTheDealPageSignsWithThePaymentOwed(final GameTestHelper helper)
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
                throw new GameTestAssertException("deal test at stage " + sc.stage);
            }
        });
    }
}
