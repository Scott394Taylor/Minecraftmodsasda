package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.INationsApi;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.api.event.CapitalChangedEvent;
import com.aexm.colonynations.api.event.CapitalDesignatedEvent;
import com.aexm.colonynations.api.event.CapitalLostEvent;
import com.aexm.colonynations.api.event.CapitalTransferredEvent;
import com.aexm.colonynations.api.event.FactionEndedEvent;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.core.CapitalService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Capitals (spec 08) Phase 1 in-game tests, spec deliverable 6 tests 1 to 5 (docs/capitals/design.md section 14; batch
 * {@code colonynations_capital}), on the real server's state, content, services and event bus:
 * <ol>
 *   <li>An AI faction's capital is its first settlement and hosts its leader.</li>
 *   <li>A player faction's selection window: one change, then confirmed; a second change is refused.</li>
 *   <li>The capital is the most populous and highest-tier settlement at founding (every roll forced to a Town).</li>
 *   <li>Transfer order on loss: tier, then population, then connectivity; outposts last; the shock by government.</li>
 *   <li>No settlements left: the faction ends and the capital is reported lost.</li>
 * </ol>
 * Settlements live at X 296000 (abstract records, no colony), far from every other test. Everything added is removed again.
 * Lines starting with {@code [colonynations-test] capital} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CapitalGameTests
{
    private static final int X = 296_000;
    private static final int Z = 60_000;
    private static final String DIM = "minecraft:overworld";

    /** Capital events seen on the NeoForge bus, as "type:faction:detail" strings. */
    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private CapitalGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(CapitalDesignatedEvent.class, e -> SEEN.add("designated:" + e.factionId() + ":" + e.settlementId() + ":" + e.cause()));
        NeoForge.EVENT_BUS.addListener(CapitalLostEvent.class, e -> SEEN.add("lost:" + e.factionId() + ":" + e.settlementId() + ":" + e.cause()));
        NeoForge.EVENT_BUS.addListener(CapitalTransferredEvent.class,
            e -> SEEN.add("transferred:" + e.factionId() + ":" + e.fromSettlementId() + ":" + e.toSettlementId()));
        NeoForge.EVENT_BUS.addListener(CapitalChangedEvent.class, e -> SEEN.add("changed:" + e.factionId() + ":" + e.newCapital()));
        NeoForge.EVENT_BUS.addListener(FactionEndedEvent.class, e -> SEEN.add("ended:" + e.factionId()));
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] capital: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            note("FAILED " + what);
            throw new GameTestAssertException(what);
        }
    }

    /** What a test added to the live state, removed again at the end (also on failure). */
    private static final class Added
    {
        final WorldState state;
        final Set<String> nations = new LinkedHashSet<>();
        final Set<String> settlements = new LinkedHashSet<>();

        Added(final WorldState state)
        {
            this.state = state;
        }

        void remove()
        {
            for (final String id : settlements)
            {
                state.settlements.remove(id);
                state.outposts.remove(id);
            }
            for (final String id : nations)
            {
                state.nations.remove(id);
                state.capitals.remove(id);
                state.ledgers.remove(id);
                state.relations.keySet().removeIf(k -> k.contains(id));
            }
        }
    }

    private static Nation faction(final Added a, final String id, final NationKind kind, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = NationsService.current().orElseThrow().content().cultures.keySet().iterator().next();
        n.government = government;
        n.gov = new GovState();
        n.foundedDay = a.state.day;
        a.state.nations.put(id, n);
        a.nations.add(id);
        return n;
    }

    private static Settlement town(final Added a, final Nation n, final String id, final int dx, final SettlementTier tier, final int people,
                                   final double connectivity)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = X + dx;
        s.z = Z;
        s.tier = tier;
        s.state = SettlementState.ABSTRACT;
        s.population = people;
        s.connectivity = connectivity;
        s.foundedDay = a.state.day;
        s.lastSimDay = a.state.day;
        s.buildings.add(new BuildingRecord("townhall", 2));
        a.state.settlements.put(id, s);
        a.settlements.add(id);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    // ------------------------------------------------------------------------------------------------ test 1

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_capital")
    public static void anAiCapitalIsItsFirstSettlementAndHostsTheLeader(final GameTestHelper helper)
    {
        listen();
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        final WorldState state = svc.state();
        final Added a = new Added(state);
        try
        {
            final Set<String> before = Set.copyOf(state.nations.keySet());
            final Settlement s = Founding.found(state, svc.content(), new SitePlanner.Site(9001, 1, X, Z, 4242L), DIM, 64, Set.of("c:is_plains"),
                new Founding.Settings(0.0, 3000, 4, 0.0, 0.0, 3500));
            check(s != null, "no settlement founded");
            a.settlements.add(s.id);
            state.nations.keySet().stream().filter(id -> !before.contains(id)).forEach(a.nations::add);
            final Nation n = state.nation(s.nation);
            check(n != null && a.nations.contains(n.id), "a new faction expected");
            CapitalService.afterFounding(svc, s);
            check(s.id.equals(n.capital), "the first settlement is the capital: " + n.capital);
            check(n.leaderName != null && n.leaderName.equals(s.leaderName), "the leader lives in the capital: " + n.leaderName + " / " + s.leaderName);
            final CapitalRecord r = state.capitals.get(n.id);
            check(r != null && !r.open() && Capitals.FOUNDED.equals(r.last().cause), "record confirmed with cause founded");
            check(SEEN.contains("designated:" + n.id + ":" + s.id + ":founded"), "no CapitalDesignatedEvent: " + SEEN);
            final INationsApi api = NationsApi.get().orElseThrow();
            check(api.capital(n.id).orElse("").equals(s.id), "API capital");
            check(api.capitalInfo(n.id).map(INationsApi.CapitalInfo::lastCause).orElse("").equals(Capitals.FOUNDED), "API capitalInfo");
            note("test 1: " + n.name + " founded with capital " + s.name + ", leader " + n.leaderName + "; PASSED");
        }
        finally
        {
            a.remove();
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------ test 2

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_capital")
    public static void aPlayerFactionChoosesItsCapitalOnce(final GameTestHelper helper)
    {
        listen();
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        final WorldState state = svc.state();
        final Added a = new Added(state);
        final String uuid = "00000000-0000-0000-0000-00000000c0a2";
        try
        {
            final Settlement first = new Settlement();
            first.id = "cnc_p1";
            first.name = "Firstholm";
            first.dimension = DIM;
            first.x = X + 2000;
            first.z = Z;
            first.playerOwned = true;
            first.ownerUuid = uuid;
            first.state = SettlementState.REAL; // no colony (colonyId -1): never read from MineColonies
            first.foundedDay = state.day;
            state.settlements.put(first.id, first);
            a.settlements.add(first.id);
            final List<Factions.Change> changes = new ArrayList<>();
            final Nation n = Factions.newPlayerFaction(state, first, uuid, state.day, changes);
            a.nations.add(n.id);
            svc.factions().post(changes);
            final CapitalRecord r = state.capitals.get(n.id);
            check(r != null && r.open() && r.changesLeft == 1, "a new player faction's window is open with one change");
            check(SEEN.contains("designated:" + n.id + ":" + first.id + ":founded"), "no designation event: " + SEEN);
            final Settlement second = new Settlement();
            second.id = "cnc_p2";
            second.name = "Secondholm";
            second.dimension = DIM;
            second.x = X + 2400;
            second.z = Z;
            second.playerOwned = true;
            second.ownerUuid = uuid;
            second.state = SettlementState.REAL;
            second.nation = n.id;
            state.settlements.put(second.id, second);
            a.settlements.add(second.id);
            n.settlements.add(second.id);
            check(CapitalService.select(svc, "00000000-0000-0000-0000-00000000dead", second.id) == Capitals.Select.NO_FACTION,
                "a player outside the faction is refused");
            check(CapitalService.select(svc, uuid, second.id) == Capitals.Select.OK, "the one change is allowed");
            check(second.id.equals(n.capital), "capital moved to the chosen settlement");
            check(!r.open() && r.changesLeft == 0 && Capitals.SELECTED.equals(r.last().cause), "window closed after the change");
            check(SEEN.contains("changed:" + n.id + ":" + second.id) && SEEN.contains("designated:" + n.id + ":" + second.id + ":selected"),
                "events of the selection: " + SEEN);
            check(CapitalService.select(svc, uuid, first.id) == Capitals.Select.CLOSED, "a second change is refused");
            check(CapitalService.confirm(svc, uuid) == Capitals.Select.CLOSED, "nothing left to confirm");
            check(second.id.equals(n.capital), "the refused change changed nothing");
            note("test 2: player faction " + n.id + " chose " + second.name + "; a second change was refused; PASSED");
        }
        finally
        {
            a.remove();
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------ test 3

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_capital")
    public static void theCapitalIsTheLargestSettlementAtFounding(final GameTestHelper helper)
    {
        listen();
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        final WorldState state = svc.state();
        final Content content = svc.content();
        final Added a = new Added(state);
        check(Capitals.settings.enabled(), "capitals are on in the test server's config");
        try
        {
            final Set<String> before = Set.copyOf(state.nations.keySet());
            final Settlement cap = Founding.found(state, content, new SitePlanner.Site(9002, 1, X + 6000, Z, 777L), DIM, 64, Set.of("c:is_plains"),
                new Founding.Settings(0.0, 3000, 8, 0.0, 0.0, 3500));
            check(cap != null && cap.tier == SettlementTier.HAMLET, "a Hamlet capital");
            a.settlements.add(cap.id);
            final Founding.Settings towns = new Founding.Settings(1.0, 3000, 8, 0.0, 1.0, 3500);
            int joined = 0;
            for (long roll = 1; roll <= 60 && joined < 3; roll++)
            {
                final Settlement j = Founding.found(state, content, new SitePlanner.Site(9002, 2, X + 6600, Z + (int) roll * 40, roll * 7919L), DIM, 64,
                    Set.of("c:is_plains"), towns);
                state.nations.keySet().stream().filter(id -> !before.contains(id)).forEach(a.nations::add);
                if (j == null)
                {
                    continue;
                }
                a.settlements.add(j.id);
                if (!cap.nation.equals(j.nation))
                {
                    continue;
                }
                joined++;
                check(j.tier.ordinal() <= cap.tier.ordinal(), "joiner " + j.id + " tier " + j.tier + " above the capital's " + cap.tier);
                check(j.population <= cap.population, "joiner population " + j.population + " above " + cap.population);
                check(j.buildings.size() <= cap.buildings.size(), "joiner buildings " + j.buildings.size() + " above " + cap.buildings.size());
            }
            check(joined >= 1, "no site joined the faction");
            note("test 3: " + joined + " forced-Town joiner(s) started at most a " + cap.tier + " of " + cap.population + " people; PASSED");
        }
        finally
        {
            a.remove();
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------ test 4

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_capital")
    public static void theCapitalMovesInTheSpecsOrder(final GameTestHelper helper)
    {
        listen();
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        final WorldState state = svc.state();
        final Added a = new Added(state);
        try
        {
            final Nation n = faction(a, "cnc_f4", NationKind.AI, "monarchy");
            n.gov.legitimacy = 70;
            n.gov.stability = 60;
            final Settlement capA = town(a, n, "cnc_4a", 8000, SettlementTier.CITY, 60, 100);
            final Settlement b = town(a, n, "cnc_4b", 8160, SettlementTier.TOWN, 30, 62);
            final Settlement c = town(a, n, "cnc_4c", 8480, SettlementTier.TOWN, 30, 71);
            final Settlement d = town(a, n, "cnc_4d", 8800, SettlementTier.CITY, 12, 40);
            final Settlement e = town(a, n, "cnc_4e", 8016, SettlementTier.VILLAGE, 40, 90);
            e.kind = Outposts.KIND;
            e.role = Outposts.ROLE;
            final OutpostRecord or = new OutpostRecord();
            or.parent = capA.id;
            state.outposts.put(e.id, or);
            Capitals.ensure(state, n, state.day);

            capA.state = SettlementState.RUIN;
            svc.factions().post(Factions.checkCapitals(state, state.day));
            check(d.id.equals(n.capital), "tier first: the City wins, got " + n.capital);
            check(SEEN.contains("lost:" + n.id + ":" + capA.id + ":abandoned"), "CapitalLostEvent abandoned: " + SEEN);
            check(SEEN.contains("transferred:" + n.id + ":" + capA.id + ":" + d.id), "CapitalTransferredEvent: " + SEEN);
            check(SEEN.contains("changed:" + n.id + ":" + d.id), "CapitalChangedEvent still fires: " + SEEN);
            // Monarchy is in the "high" band (Historical Basis 21.14): 15 x 1.5 and 10 x 1.5 by default.
            check(Math.abs(n.gov.legitimacy - 47.5) < 1e-6 && Math.abs(n.gov.stability - 45.0) < 1e-6,
                "shock L " + n.gov.legitimacy + " S " + n.gov.stability);

            d.state = SettlementState.RUIN;
            svc.factions().post(Factions.checkCapitals(state, state.day));
            check(c.id.equals(n.capital), "same tier and population: connectivity 71 beats 62, got " + n.capital);
            c.state = SettlementState.RUIN;
            svc.factions().post(Factions.checkCapitals(state, state.day));
            check(b.id.equals(n.capital), "then the last full settlement, got " + n.capital);
            b.state = SettlementState.RUIN;
            svc.factions().post(Factions.checkCapitals(state, state.day));
            check(e.id.equals(n.capital), "the outpost only when no full settlement remains, got " + n.capital);
            final CapitalRecord r = state.capitals.get(n.id);
            check(r.settlement.equals(e.id) && Capitals.TRANSFERRED.equals(r.last().cause), "record follows the capital");
            check(!n.ended(), "the faction lives on in its outpost");
            note("test 4: " + capA.id + " -> " + d.id + " -> " + c.id + " -> " + b.id + " -> outpost " + e.id + "; L " + n.gov.legitimacy + " S "
                + n.gov.stability + "; PASSED");
        }
        finally
        {
            a.remove();
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------ test 5

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_capital")
    public static void noSettlementsLeftEndsTheFaction(final GameTestHelper helper)
    {
        listen();
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        final WorldState state = svc.state();
        final Added a = new Added(state);
        try
        {
            final Nation n = faction(a, "cnc_f5", NationKind.AI, "sapa_empire");
            final Settlement only = town(a, n, "cnc_5a", 12000, SettlementTier.TOWN, 20, 100);
            Capitals.ensure(state, n, state.day);
            only.state = SettlementState.RUIN;
            svc.factions().post(Factions.checkCapitals(state, state.day));
            check(n.ended(), "the faction ended");
            check(SEEN.contains("ended:" + n.id), "FactionEndedEvent: " + SEEN);
            check(SEEN.contains("lost:" + n.id + ":" + only.id + ":abandoned"), "CapitalLostEvent for the last capital: " + SEEN);
            check(NationsApi.get().orElseThrow().capital(n.id).isEmpty(), "an ended faction has no capital in the API");
            note("test 5: " + n.id + " lost its only settlement and ended; PASSED");
        }
        finally
        {
            a.remove();
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------ test 6 (Phase 1 part 2)

    /**
     * Design 9.1-9.2 and 3.2 in the Faction panel: the Sovereign sees "Make capital" for an eligible settlement and
     * "Confirm" while the window is open; another member sees no buttons; the panel action confirms through the same
     * checks as the command; the crown marks the capital in the overview and the settlements tab.
     */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_capital")
    public static void theFactionPanelOffersTheCapitalChoice(final GameTestHelper helper)
    {
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        final WorldState state = svc.state();
        final Added a = new Added(state);
        final String uuid = "00000000-0000-0000-0000-00000000c0a6";
        final String member = "00000000-0000-0000-0000-00000000c0a7";
        try
        {
            final Settlement first = new Settlement();
            first.id = "cnc_q1";
            first.name = "Crownholm";
            first.dimension = DIM;
            first.x = X + 4000;
            first.z = Z;
            first.playerOwned = true;
            first.ownerUuid = uuid;
            first.state = SettlementState.REAL; // no colony: never read from MineColonies
            first.foundedDay = state.day;
            state.settlements.put(first.id, first);
            a.settlements.add(first.id);
            final List<Factions.Change> changes = new ArrayList<>();
            final Nation n = Factions.newPlayerFaction(state, first, uuid, state.day, changes);
            a.nations.add(n.id);
            svc.factions().post(changes);
            n.members.put(member, com.aexm.colonynations.faction.FactionRank.MEMBER);
            final Settlement second = new Settlement();
            second.id = "cnc_q2";
            second.name = "Thronefield";
            second.dimension = DIM;
            second.x = X + 4400;
            second.z = Z;
            second.playerOwned = true;
            second.ownerUuid = uuid;
            second.state = SettlementState.REAL;
            second.nation = n.id;
            state.settlements.put(second.id, second);
            a.settlements.add(second.id);
            n.settlements.add(second.id);

            final List<NationsViewPayload.Row> rows = new ArrayList<>();
            CapitalService.selectionRows(svc, rows, uuid, n, true);
            check(rows.stream().anyMatch(r -> ("cap:select:" + second.id).equals(r.action())), "Make capital offered for the second settlement");
            check(rows.stream().noneMatch(r -> ("cap:select:" + first.id).equals(r.action())), "the capital itself is not offered");
            check(rows.stream().anyMatch(r -> "cap:confirm".equals(r.action())), "Confirm offered");
            final List<NationsViewPayload.Row> memberRows = new ArrayList<>();
            CapitalService.selectionRows(svc, memberRows, member, n, true);
            check(!memberRows.isEmpty() && memberRows.stream().allMatch(r -> r.action().isEmpty()), "a member sees the window but no buttons");

            final FactionDetailViewPayload view = svc.panel().detail(uuid, null, n.id, "cap:confirm");
            check("settlements".equals(view.tab()), "the panel stays on the settlements tab: " + view.tab());
            final CapitalRecord r = state.capitals.get(n.id);
            check(r != null && !r.open() && first.id.equals(n.capital), "Confirm closed the window and kept the capital");
            check(view.rows().stream().noneMatch(row -> row.action().startsWith("cap:")), "no choice once confirmed");
            check(view.rows().stream().anyMatch(row -> row.text().getString().contains("\uE000")), "the crown marks the capital's row");
            check(CapitalService.overviewLine(svc, n).getString().contains("\uE000"), "the crown in the overview");
            final FactionDetailViewPayload again = svc.panel().detail(uuid, null, n.id, "cap:select:" + second.id);
            check(first.id.equals(n.capital) && !again.status().getString().isEmpty(), "a change after Confirm is refused with a reason");
            note("test 6: the panel offered the choice to the Sovereign only, Confirm closed it, the crown shows; PASSED");
        }
        finally
        {
            a.remove();
        }
        helper.succeed();
    }
}
