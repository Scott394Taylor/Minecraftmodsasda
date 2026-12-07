package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.CongregationFoundedEvent;
import com.aexm.colonynations.api.event.ConversionEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.ReligionService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Missions;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionDay;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Spread;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Religion Phase 4a (docs/religion/design.md sections 6.1, 6.2 and 18): spec 07's two GameTests on the real server, with
 * the loaded tradition data, {@code ReligionService.run} (the dawn run) and the NeoForge bus.
 * <ol>
 *   <li>{@link #ethnicTraditionsNeverSendMissionaries}: one AI faction for every government whose state religion is
 *       ethnic, each with a level 5 temple, a faith-spreading goal, Influence and emeralds, on its review day next to a
 *       town of another religion; a Latin Monarchy with one missionary slot beside them is the control. Only the control
 *       sends; every ethnic faction is refused with {@code no_row}. The ConversionEvent hook is on the bus: a listener
 *       cancels a test conversion.</li>
 *   <li>{@link #apostlesFoundCongregationsOnlyForUniversalizingTraditions}: one AI faction for every government, each
 *       with a level 5 temple (two apostle slots) on its review day, around a host town where every tradition has at
 *       least 10%. Every congregation founded belongs to a universalizing tradition, at least one is founded, each one
 *       posts {@code CongregationFoundedEvent}, and every faction whose state religion is not universalizing is refused
 *       with {@code no_row}.</li>
 * </ol>
 * Abstract settlements only, far from other tests (X 292000). Each test runs the religion day twice: the first counts
 * its new towns with the AI review held back ({@code ReligionRecord.missionsDay} = today), the second clears it so the AI
 * reviews again although the dawn already ran today. Everything it made is removed in a {@code finally}.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MissionGameTests
{
    private static final int X = 292_000;
    private static final String TEST_TOWN = "msn_veto_probe";

    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private MissionGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(CongregationFoundedEvent.class,
            e -> SEEN.add("congregation:" + e.factionId() + ":" + e.settlementId() + ":" + e.tradition() + ":" + e.congregationId()));
        NeoForge.EVENT_BUS.addListener(ConversionEvent.class, e -> {
            if (TEST_TOWN.equals(e.settlementId()))
            {
                SEEN.add("conversion:" + e.settlementId() + ":" + e.people());
                e.setCanceled(true);
            }
        });
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] missions: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            note("FAILED " + what);
            throw new GameTestAssertException(what);
        }
    }

    /** An id starting with {@code base} whose review day is today (design 6.2: every reviewDays, offset by the id). */
    private static String reviewingId(final String base, final long day)
    {
        final int every = Math.max(1, Missions.settings.reviewDays());
        for (int i = 0; i < 1000; i++)
        {
            final String id = base + "_" + i;
            if (Math.floorMod(day + id.hashCode(), every) == 0)
            {
                return id;
            }
        }
        throw new GameTestAssertException("no id reviews today for " + base);
    }

    private static Nation faction(final WorldState state, final Content content, final String id, final String government, final long day)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "Ruler of " + id;
        final CultureDef c = content.cultures.get(n.culture);
        Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 23L, day, true);
        n.personalities = new ArrayList<>();
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.influence = 100;
        n.goal = "faith_propagation";
        n.goal2 = null;
        state.nations.put(n.id, n);
        return n;
    }

    private static Settlement town(final ServerLevel level, final WorldState state, final Nation n, final String id, final int x, final int z,
                                   final int population, final int temple)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.dimension = level.dimension().location().toString();
        s.x = x;
        s.z = z;
        s.population = population;
        s.state = SettlementState.ABSTRACT;
        s.buildings.add(new BuildingRecord("townhall", 1));
        if (temple > 0)
        {
            s.buildings.add(new BuildingRecord(Temples.TYPE, temple));
        }
        n.settlements.add(s.id);
        if (n.capital == null)
        {
            n.capital = s.id;
        }
        state.settlements.put(s.id, s);
        return s;
    }

    private static void cleanUp(final NationsService svc, final List<Nation> made, final long nextId)
    {
        final WorldState state = svc.state();
        final ReligionRecord rec = state.religion;
        for (final Nation n : made)
        {
            for (final String s : n.settlements)
            {
                state.settlements.remove(s);
                rec.towns.remove(s);
            }
            state.nations.remove(n.id);
            rec.states.remove(n.id);
            state.ledgers.remove(n.id);
            state.economy.books.remove(n.id);
            rec.missions.removeIf(m -> m.faction.equals(n.id) || n.settlements.contains(m.target));
            rec.congregations.removeIf(g -> g.faction.equals(n.id) || n.settlements.contains(g.settlement));
        }
        state.nextId = nextId;
        svc.markDirty();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_mission")
    public static void ethnicTraditionsNeverSendMissionaries(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.loaded() && NationsConfig.ENABLED.get() && Religion.settings.enabled(), "Colony Nations or religion.enabled is off");
        check(Spread.settings.enabled() && Missions.settings.missions(), "religion.conversion or religion.missions is off in the config");
        listen();
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long day = state.day;
        final long nextId = state.nextId;
        final List<Nation> made = new ArrayList<>();
        final int z = 50_000;
        try
        {
            // The ethnic traditions' governments, from the loaded data (design 2.1).
            final Map<String, String> ethnic = new LinkedHashMap<>();
            for (final Map.Entry<String, TraditionDef> t : content.traditions.entrySet())
            {
                if (t.getValue().ethnic())
                {
                    for (final String gov : t.getValue().governments.keySet())
                    {
                        ethnic.put(gov, t.getKey());
                    }
                }
            }
            check(ethnic.size() >= 4, "fewer ethnic governments than expected: " + ethnic);
            final List<Nation> senders = new ArrayList<>();
            int i = 0;
            for (final String gov : ethnic.keySet())
            {
                final Nation n = faction(state, content, reviewingId("msn_e_" + gov, day), gov, day);
                made.add(n);
                senders.add(n);
                Treasury.income(state, n, 100, day, Category.ADMIN);
                town(level, state, n, n.id + "_t", X + 150 * (i - ethnic.size() / 2), z + 250, 30, 5);
                i++;
            }
            final Nation latin = faction(state, content, reviewingId("msn_e_control", day), "monarchy", day);
            made.add(latin);
            town(level, state, latin, latin.id + "_t", X, z - 250, 30, 2);

            // A first run counts the new towns (a mission needs a counted target), then the AI reviews on the second.
            state.religion.missionsDay = day;
            check(ReligionService.run(svc).ran(), "the first religion day did not run");
            state.religion.missionsDay = -1;
            final ReligionDay.Result r = ReligionService.run(svc);
            check(r.ran(), "the religion day did not run");
            for (final Nation n : senders)
            {
                final ReligionRecord.State st = state.religion.state(n.id);
                check(st != null && ethnic.get(n.government).equals(st.religion), n.government + " got state religion "
                    + (st == null ? null : st.religion));
            }
            final List<ReligionRecord.Mission> ours = new ArrayList<>();
            for (final ReligionRecord.Mission m : r.missions().sent())
            {
                if (made.stream().anyMatch(n -> n.id.equals(m.faction)))
                {
                    ours.add(m);
                }
            }
            check(ours.stream().noneMatch(m -> senders.stream().anyMatch(n -> n.id.equals(m.faction))), "an ethnic faction sent " + ours);
            check(ours.size() == 1 && ours.get(0).faction.equals(latin.id) && "latin_christianity".equals(ours.get(0).tradition),
                "the Latin control should send one friar: " + ours);
            final ReligionRecord.Mission friar = ours.get(0);
            check(Missions.channels(state.religion, day).getOrDefault(friar.target, Map.of()).getOrDefault("latin_christianity", 0.0) == 0.5,
                "K_m of one mission in " + friar.target);
            for (final Nation n : senders)
            {
                final Missions.Check c = Missions.mission(state, content, n, state.settlement(latin.id + "_t"), ReligionService.temples(state), day);
                check(c.failure() == Missions.Failure.NO_ROW, n.government + " (" + ethnic.get(n.government) + ") answered " + c.failure());
                check(Missions.freeMissionaries(state, n, ReligionService.temples(state), day).size() == 1,
                    n.government + "'s level 5 temple has missionary slots, but no row to fill them");
            }
            note("ethnic " + ethnic + ": none sent, all refused no_row; the Latin control sent " + friar.id + " to " + friar.target + "; PASSED");

            // The ConversionEvent hook: the server's veto posts the event and a listener's cancel stops the move.
            check(Spread.veto != null, "ReligionService did not install the conversion hook");
            SEEN.removeIf(s -> s.startsWith("conversion:"));
            final boolean cancelled = Spread.veto.cancels(TEST_TOWN, null, Map.of("norse", Map.of("latin_christianity", 2)));
            check(cancelled && SEEN.contains("conversion:" + TEST_TOWN + ":2"), "ConversionEvent not posted or not cancelled: " + SEEN);
            check(!Spread.veto.cancels(friar.target, null, Map.of("norse", Map.of("latin_christianity", 1))), "a town nobody vetoes was cancelled");
            note("ConversionEvent posted and cancelled by a listener; PASSED");
        }
        finally
        {
            cleanUp(svc, made, nextId);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_mission")
    public static void apostlesFoundCongregationsOnlyForUniversalizingTraditions(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.loaded() && NationsConfig.ENABLED.get() && Religion.settings.enabled(), "Colony Nations or religion.enabled is off");
        check(Spread.settings.enabled() && Missions.settings.congregations(), "religion.conversion or religion.congregations is off in the config");
        listen();
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long day = state.day;
        final long nextId = state.nextId;
        final List<Nation> made = new ArrayList<>();
        final int z = 54_000;
        try
        {
            // The host: a Polis (toleration bans nothing) whose town holds every tradition at 10% or more.
            final Nation host = faction(state, content, "msn_a_host", "polis", day);
            made.add(host);
            final Settlement hub = town(level, state, host, "msn_a_host_t", X, z, 10 * content.traditions.size(), 0);
            final List<Nation> senders = new ArrayList<>();
            int i = 0;
            final List<String> govs = new ArrayList<>(content.governments.keySet());
            for (final String gov : govs)
            {
                final Nation n = faction(state, content, reviewingId("msn_a_" + gov, day), gov, day);
                made.add(n);
                senders.add(n);
                Treasury.income(state, n, 100, day, Category.ADMIN);
                final double a = 2 * Math.PI * i / govs.size();
                town(level, state, n, n.id + "_t", X + (int) Math.round(300 * Math.cos(a)), z + (int) Math.round(300 * Math.sin(a)), 30, 5);
                i++;
            }
            // A first run counts every new town and gives each faction its state religion; then the host's make-up is set.
            state.religion.missionsDay = day;
            check(ReligionService.run(svc).ran(), "the first religion day did not run");
            final ReligionRecord.Town ht = state.religion.town(hub.id);
            ht.counts = new LinkedHashMap<>();
            ht.devotion = new LinkedHashMap<>();
            for (final String t : content.traditions.keySet())
            {
                ht.counts.put(t, 10);
                ht.devotion.put(t, 50.0);
            }
            SEEN.removeIf(s -> s.startsWith("congregation:"));
            state.religion.missionsDay = -1;
            final ReligionDay.Result r = ReligionService.run(svc);
            check(r.ran(), "the religion day did not run");

            final List<ReligionRecord.Congregation> ours = new ArrayList<>();
            for (final ReligionRecord.Congregation g : r.missions().founded())
            {
                if (made.stream().anyMatch(n -> n.id.equals(g.faction)))
                {
                    ours.add(g);
                }
            }
            check(!ours.isEmpty(), "no apostle founded a congregation");
            for (final ReligionRecord.Congregation g : ours)
            {
                final TraditionDef t = content.traditions.get(g.tradition);
                check(t != null && TraditionDef.UNIVERSALIZING.equals(t.type), "a congregation of " + g.tradition + " (" + (t == null ? null : t.type) + ")");
                check(SEEN.contains("congregation:" + g.faction + ":" + g.settlement + ":" + g.tradition + ":" + g.id),
                    "no CongregationFoundedEvent for " + g.id + ": " + SEEN);
            }
            final List<String> refused = new ArrayList<>();
            for (final Nation n : senders)
            {
                final ReligionRecord.State st = state.religion.state(n.id);
                final TraditionDef t = st == null || st.religion == null ? null : content.traditions.get(st.religion);
                if (t != null && !TraditionDef.UNIVERSALIZING.equals(t.type))
                {
                    check(ours.stream().noneMatch(g -> g.faction.equals(n.id)), n.government + " (" + t.type + ") founded a congregation");
                    final Missions.Check c = Missions.congregation(state, content, n, hub, ReligionService.temples(state), day);
                    check(c.failure() == Missions.Failure.NO_ROW, n.government + " (" + st.religion + ") answered " + c.failure());
                    refused.add(n.government + "/" + st.religion);
                }
            }
            check(!refused.isEmpty(), "no faction with an ethnic or mixed state religion was tried");
            final List<String> founded = new ArrayList<>();
            for (final ReligionRecord.Congregation g : ours)
            {
                founded.add(state.nation(g.faction).government + "/" + g.tradition + " in " + g.settlement);
            }
            note("founded " + founded + "; refused no_row " + refused + "; PASSED");
        }
        finally
        {
            cleanUp(svc, made, nextId);
        }
        helper.succeed();
    }
}
