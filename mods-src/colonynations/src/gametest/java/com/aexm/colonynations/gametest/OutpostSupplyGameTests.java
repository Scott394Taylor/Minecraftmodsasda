package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.OutpostCutOffEvent;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Outposts Phase 3a in-game test, spec 05's "the supply cut-off triggers decline" (docs/outposts/design.md 8.1 to 8.3, 18):
 * an AI faction's simulated outpost with 6 days of food, morale 65 and full readiness, 400 blocks from its simulated
 * capital. In one server tick (every rule is synchronous; each day passes with {@code NationsService#advanceDays(1)}, the
 * whole dawn including the faction network):
 * <ol>
 *   <li>The outpost is cut off ({@code OutpostService.testCutOff}, standing in for enemy land on the road): one
 *       {@link OutpostCutOffEvent}; days 1 to 6 it eats its stores (5 .. 0) and its morale falls by 1 a day (64 .. 59);
 *       the capital pays nothing.</li>
 *   <li>Days 7 to 10 it starves: morale 54 .. 39, readiness 0.9 .. 0.6.</li>
 *   <li>The road is restored: a second event (reconnected); day 11 the capital sends food (its stock falls), the outpost
 *       is not starving: stores above 0, morale 41, readiness 0.7.</li>
 * </ol>
 * Everything added is removed again and the id counter restored. Lines starting with {@code [colonynations-test] supply}
 * in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutpostSupplyGameTests
{
    private static final int X = 340_000;
    private static final int Z = 80_000;
    private static final String AI = "cns_ai";
    private static final String OUTPOST = AI + "_o";
    private static final String CAPITAL = AI + "_s";
    /** Cut-off events for the test outpost, as "cut" or "reconnected". */
    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private OutpostSupplyGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(OutpostCutOffEvent.class, e -> {
            if (OUTPOST.equals(e.settlementId()))
            {
                SEEN.add(e.cutOff() ? "cut" : "reconnected");
            }
        });
    }

    private enum Stage
    {
        RUN,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        Stage stage = Stage.RUN;
        String failure;
        long nextId = -1;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] supply: {}", line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        static void near(final double want, final double got, final String what)
        {
            check(Math.abs(want - got) < 1e-6, what + ": expected " + want + ", got " + got);
        }

        @Override
        public void run()
        {
            if (stage != Stage.RUN)
            {
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                scenario(svc);
                stage = Stage.DONE;
                note("PASSED");
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] supply threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            finally
            {
                cleanUp(svc);
            }
        }

        private void scenario(final NationsService svc)
        {
            check(Outposts.settings.enabled(), "outposts are switched off");
            final WorldState state = svc.state();
            nextId = state.nextId;
            SEEN.clear();
            final Nation ai = ai(state, svc.content());
            final Settlement capital = state.settlements.get(CAPITAL);
            final Settlement o = new Settlement();
            o.id = OUTPOST;
            o.nation = ai.id;
            o.name = "Supply Test Outpost";
            o.kind = Outposts.KIND;
            o.role = Outposts.ROLE;
            o.tier = SettlementTier.HAMLET;
            o.dimension = level.dimension().location().toString();
            o.x = X;
            o.z = Z;
            o.population = 4;
            o.state = SettlementState.ABSTRACT;
            o.buildings.add(new BuildingRecord("townhall", 1));
            // A full granary of its own, so the faction network's freight (to settlements short of a 7-day buffer) never
            // moves the capital's food: the only food the capital loses is what the supply rule sends.
            o.setStock(Resource.FOOD, 1000);
            state.settlements.put(o.id, o);
            ai.settlements.add(o.id);
            final OutpostRecord r = new OutpostRecord();
            r.parent = CAPITAL;
            r.foundedDay = state.day;
            r.heldSince = state.day;
            r.purpose = "defense";
            r.supplyDays = 6;
            r.morale = 65;
            r.readiness = 1;
            state.outposts.put(o.id, r);
            // The outpost's upkeep (design 3.4, 0.5 a day) is paid, so unpaid days never lower the garrison's morale here.
            Treasury.income(state, ai, 100, state.day, Category.ADMIN);

            // 1. Cut off: stores 5 .. 0, morale 64 .. 59, the capital pays nothing.
            OutpostService.testCutOff = Set.of(OUTPOST);
            for (int day = 1; day <= 6; day++)
            {
                svc.advanceDays(1);
                check(r.cutOff, "day " + day + ": not cut off");
                near(6 - day, r.supplyDays, "stores on day " + day);
                near(65 - day, r.morale, "morale on day " + day);
                near(1, r.readiness, "readiness on day " + day);
            }
            check(SEEN.equals(List.of("cut")), "events after 6 days: " + SEEN);
            note("cut off: stores 0 after 6 days, morale " + r.morale + ", one OutpostCutOffEvent");

            // 2. Starving: morale 54 .. 39, readiness 0.9 .. 0.6.
            for (int day = 7; day <= 10; day++)
            {
                svc.advanceDays(1);
                near(54 - 5 * (day - 7), r.morale, "morale on day " + day);
                near(Math.round((0.9 - 0.1 * (day - 7)) * 100) / 100.0, r.readiness, "readiness on day " + day);
            }
            check(r.cutOffDays == 10, "cut off for " + r.cutOffDays + " days, expected 10");
            note("starving: morale " + r.morale + ", readiness " + r.readiness + " on day 10");

            // 3. Restored: the capital sends food, the outpost recovers.
            OutpostService.testCutOff = null;
            final double before = capital.stock(Resource.FOOD);
            svc.advanceDays(1);
            check(!r.cutOff, "still cut off after the road was restored (network cut " + o.cutOff + ", connectivity " + o.connectivity + ")");
            check(SEEN.equals(List.of("cut", "reconnected")), "events after the restore: " + SEEN);
            final double c = o.connectivity < 0 ? 100 : o.connectivity;
            final double sent = Math.round(3 * c) / 100.0;
            check(sent >= 1, "connectivity " + c + " sends less than a day's food; the scenario needs at least 33.4");
            near(Math.round((sent - 1) * 100) / 100.0, r.supplyDays, "stores on day 11 (sendCap 3 x C / 100 arrived, one day eaten)");
            near(41, r.morale, "morale on day 11 (not starving, +2)");
            near(0.7, r.readiness, "readiness on day 11");
            check(before - capital.stock(Resource.FOOD) >= sent * o.population - 1e-6, "the simulated capital paid "
                + (before - capital.stock(Resource.FOOD)) + " food, expected at least " + sent * o.population);
            check(r.unpaidDays == 0, "upkeep unpaid on " + r.unpaidDays + " days");
            note("reconnected: connectivity " + o.connectivity + ", stores " + r.supplyDays + ", morale " + r.morale + ", capital food "
                + before + " -> " + capital.stock(Resource.FOOD));
        }

        private Nation ai(final WorldState state, final Content content)
        {
            final Nation n = new Nation();
            n.id = AI;
            n.name = "Supply Test Realm";
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + AI;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 13L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            final Settlement s = new Settlement();
            s.id = CAPITAL;
            s.nation = AI;
            s.name = "Supply Test Hall";
            s.dimension = level.dimension().location().toString();
            s.x = X + 400;
            s.z = Z;
            s.population = 20;
            s.state = SettlementState.ABSTRACT;
            s.setStock(Resource.FOOD, 1000);
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(n.id, n);
            state.settlements.put(s.id, s);
            return n;
        }

        private void cleanUp(final NationsService svc)
        {
            OutpostService.testCutOff = null;
            final WorldState state = svc.state();
            state.outposts.remove(OUTPOST);
            state.settlements.remove(OUTPOST);
            state.settlements.remove(CAPITAL);
            state.settlements.values().removeIf(x -> AI.equals(x.nation));
            state.outposts.keySet().removeIf(id -> !state.settlements.containsKey(id));
            state.wars.removeIf(w -> AI.equals(w.attacker) || AI.equals(w.defender));
            state.nations.remove(AI);
            state.relations.values().removeIf(r -> AI.equals(r.a) || AI.equals(r.b));
            state.treaties.removeIf(t -> AI.equals(t.a) || AI.equals(t.b));
            state.ledgers.remove(AI);
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            svc.markDirty();
            NationsGameTests.undrive(this);
        }
    }

    /** Spec 05 deliverable 6: "the supply cut-off triggers decline" (design 8.3, 18). */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_outpostsupply")
    public static void theSupplyCutOffTriggersDecline(final GameTestHelper helper)
    {
        listen();
        final Scenario sc = new Scenario(helper.getLevel());
        NationsGameTests.drive(sc);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
