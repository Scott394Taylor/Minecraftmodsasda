package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.api.event.FactionRoadEvent;
import com.aexm.colonynations.api.event.SettlementCutOffEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FactionPanelService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Factions module 02, Phase 3 in-game test (docs/factions/roadmap.md, Phase 3 exit criteria; spec 02 deliverable 7,
 * "Connectivity recomputes when a road is cut"). An AI faction with four abstract settlements is put into the save
 * (nothing is built): capital A, B 800 blocks east with an open road to A, C 2000 east, D 3000 south. Then, in one
 * server tick, through the same calls the daily step makes:
 * <ol>
 *   <li>The network runs: B 71.43, C 33.33, D 25 (design section 12.2).</li>
 *   <li>The road A-B is cut: B falls to 55.56 and a road event is posted.</li>
 *   <li>A Hostile faction's camp near D: D is cut off, a cut-off event is posted, D loses 1 morale and the faction
 *       0.25 Stability, and the faction history records it.</li>
 *   <li>The camp is gone: D is reconnected (event and history).</li>
 *   <li>The public API answers connectivity; a player's own faction shows the network view in the Faction panel,
 *       a foreign faction's panel never shows its connectivity.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] network} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FactionNetworkGameTests
{
    private static final int X = 120_000;
    private static final int Z = 20_000;
    private static final List<Object> EVENTS = Collections.synchronizedList(new ArrayList<>());
    private static volatile boolean recording;
    private static boolean listening;

    private FactionNetworkGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] network: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static void near(final double expected, final double actual, final String what)
    {
        check(Math.abs(expected - actual) < 0.011, what + ": expected " + expected + ", got " + actual);
    }

    /** Listeners are added once per server; they only record while a test runs. */
    private static synchronized void listen()
    {
        if (!listening)
        {
            listening = true;
            NeoForge.EVENT_BUS.addListener((SettlementCutOffEvent e) -> {
                if (recording)
                {
                    EVENTS.add(e);
                }
            });
            NeoForge.EVENT_BUS.addListener((FactionRoadEvent e) -> {
                if (recording)
                {
                    EVENTS.add(e);
                }
            });
        }
    }

    private static Settlement settlement(final WorldState state, final Nation n, final String dim, final String id, final String name, final int x,
                                         final int z)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = name;
        s.dimension = dim;
        s.x = x;
        s.z = z;
        s.population = 10;
        s.morale = 60;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(id);
        state.settlements.put(id, s);
        return s;
    }

    private static Nation nation(final WorldState state, final String id, final String name)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        n.leaderName = "Konrad";
        n.government = "polis";
        n.gov = new GovState();
        state.nations.put(id, n);
        return n;
    }

    private static String plain(final FactionDetailViewPayload p)
    {
        final StringBuilder sb = new StringBuilder();
        for (final NationsViewPayload.Row r : p.rows())
        {
            sb.append('|').append(describe(r.text()));
        }
        return sb.toString();
    }

    private static String describe(final Component c)
    {
        return c.getString() + " " + c;
    }

    /** Spec 02 Phase 3 exit criteria: connectivity recomputes when a road is cut; hostile land cuts a settlement off. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_factionnetwork")
    public static void connectivityRecomputesWhenARoadIsCut(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.network(), "the Factions module or its network is off");
        final WorldState state = svc.state();
        final String dim = level.dimension().location().toString();
        final List<String> addedNations = new ArrayList<>();
        final List<String> addedSettlements = new ArrayList<>();
        final List<String> addedRelations = new ArrayList<>();
        final ServerPlayer player = QuietPlayer.create(level, "CNNetwork");
        final String uuid = player.getStringUUID();
        listen();
        EVENTS.clear();
        recording = true;
        try
        {
            final Nation f = nation(state, "cnnet_f", "Ostmark");
            addedNations.add(f.id);
            final Settlement a = settlement(state, f, dim, "cnnet_a", "Arden", X, Z);
            final Settlement b = settlement(state, f, dim, "cnnet_b", "Brook", X + 800, Z);
            final Settlement c = settlement(state, f, dim, "cnnet_c", "Crag", X + 2000, Z);
            final Settlement d = settlement(state, f, dim, "cnnet_d", "Dun", X, Z + 3000);
            addedSettlements.addAll(List.of(a.id, b.id, c.id, d.id));
            f.capital = a.id;
            f.roads.add(new FactionRoad(a.id, b.id, 0, 0));
            final long day = state.day;

            // 1. The network runs (design 12.2): B = 1000 / (1000 + 400), C = 1000 / 3000, D = 1000 / 4000.
            svc.factions().runNetwork(day);
            near(100.0, a.connectivity, "capital");
            near(71.43, b.connectivity, "B on the road");
            near(33.33, c.connectivity, "C direct");
            near(25.0, d.connectivity, "D direct");
            check("capital".equals(a.role), "the capital's role is " + a.role);
            check(f.network != null && f.network.day == day && f.network.roads == 1, "faction network stats not stored");
            note("connectivity A 100, B " + b.connectivity + ", C " + c.connectivity + ", D " + d.connectivity);

            // 2. The road is cut: B recomputes at once.
            check(svc.factions().cutRoad(f.id, a.id, b.id), "cutRoad found no road");
            near(55.56, b.connectivity, "B after the road was cut");
            check(f.roads.isEmpty(), "the road is still listed");
            check(EVENTS.stream().anyMatch(e -> e instanceof FactionRoadEvent r && "cut".equals(r.stage()) && f.id.equals(r.factionId())),
                "no road-cut event: " + EVENTS);
            check(f.history.stream().anyMatch(h -> FactionEvent.ROAD_CUT.equals(h.type)), "no road-cut history entry");
            near(55.56, NationsApi.get().orElseThrow().connectivity(b.id).orElse(-1.0), "API connectivity of B");
            note("road A-B cut: B " + b.connectivity + " (API agrees), event and history recorded");

            // 3. A Hostile camp next to D blocks every route to it.
            final Nation y = nation(state, "cnnet_y", "Raiders");
            addedNations.add(y.id);
            final Settlement camp = settlement(state, y, dim, "cnnet_camp", "Raider Camp", X + 100, Z + 2850);
            addedSettlements.add(camp.id);
            y.capital = camp.id;
            final Relation hostile = state.relationOrCreate(f.id, y.id);
            hostile.base = -80;
            addedRelations.add(hostile.key());
            final double stabilityBefore = f.gov.stability;
            final double moraleBefore = d.morale;
            svc.factions().runNetwork(day);
            check(d.cutOff && d.connectivity == 0, "D is not cut off: " + d.connectivity);
            check(EVENTS.stream().anyMatch(e -> e instanceof SettlementCutOffEvent s && s.cutOff() && d.id.equals(s.settlementId())),
                "no cut-off event: " + EVENTS);
            near(moraleBefore - 1.0, d.morale, "morale of the cut-off settlement");
            near(stabilityBefore - 0.25, f.gov.stability, "faction Stability");
            check(NationsApi.get().orElseThrow().cutOff(d.id), "the API does not report D cut off");
            check(f.history.stream().anyMatch(h -> FactionEvent.CUT_OFF.equals(h.type)), "no cut-off history entry");
            note("hostile camp: D cut off, morale " + moraleBefore + " -> " + d.morale + ", Stability " + stabilityBefore + " -> " + f.gov.stability);

            // 4. The camp is gone: D is reconnected.
            camp.state = SettlementState.RUIN;
            svc.factions().runNetwork(day);
            check(!d.cutOff && d.connectivity > 0, "D is still cut off");
            check(EVENTS.stream().anyMatch(e -> e instanceof SettlementCutOffEvent s && !s.cutOff() && d.id.equals(s.settlementId())),
                "no reconnected event: " + EVENTS);
            note("camp gone: D reconnected at " + d.connectivity);

            // 5. The panel: own faction shows the network view; a met foreign faction never shows its connectivity.
            final Settlement home = PlayerNations.register(state, dim, 990_101, "Netholm", X + 40_000, 64, Z, uuid, true);
            final Settlement second = PlayerNations.register(state, dim, 990_102, "Netby", X + 41_000, 64, Z, uuid, true);
            final Nation own = state.nation(home.nation);
            addedNations.add(own.id);
            addedSettlements.addAll(List.of(home.id, second.id));
            check(own.id.equals(second.nation), "the player's two colonies are in different factions");
            svc.factions().runNetwork(day);
            near(50.0, second.connectivity, "player colony 1000 blocks from the capital");
            final FactionPanelService panel = svc.panel();
            final String ownSettlements = plain(panel.detail(uuid, player, own.id, "settlements"));
            check(ownSettlements.contains("colonynations.panel.network_row") && ownSettlements.contains("colonynations.panel.routes_header"),
                "the own faction's settlements tab has no network view: " + ownSettlements);
            final String ownStats = plain(panel.detail(uuid, player, own.id, "statistics"));
            check(ownStats.contains("colonynations.panel.stat_roads"), "the own faction's statistics have no network numbers: " + ownStats);
            Diplomacy.learn(f, uuid, Diplomacy.MET);
            a.visitedBy.add(uuid);
            final String foreign = plain(panel.detail(uuid, player, f.id, "settlements")) + plain(panel.detail(uuid, player, f.id, "statistics"));
            check(!foreign.contains("network_row") && !foreign.contains("stat_roads") && !foreign.contains("routes_header"),
                "a foreign faction's connectivity reached the panel: " + foreign);
            check(foreign.contains("colonynations.panel.role_row"), "the visited capital's role is not shown: " + foreign);
            note("panel: own network view shown, foreign connectivity hidden");
            note("PASSED");
        }
        finally
        {
            recording = false;
            for (final String id : addedNations)
            {
                state.nations.remove(id);
            }
            for (final String id : addedSettlements)
            {
                state.settlements.remove(id);
            }
            for (final String k : addedRelations)
            {
                state.relations.remove(k);
            }
            svc.markDirty();
        }
        helper.succeed();
    }
}
