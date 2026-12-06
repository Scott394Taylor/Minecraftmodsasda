package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.api.event.GoalChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FactionPanelService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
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
import java.util.Objects;

/**
 * Factions module 02, Phase 4 in-game test (docs/factions/roadmap.md, Phase 4 exit criteria; spec 02 deliverable 7,
 * "Goal selection is deterministic for a given seed"). Abstract AI factions are put into the save (nothing is built),
 * then, in one server tick, through the same call the daily step makes ({@code FactionService#runGoals}):
 * <ol>
 *   <li>The capital terrain is probed from the generator's biome source, and two Jarldoms with the same seed, culture,
 *       climate and terrain choose the same goals with the same scores; each posts a goal event (reason founded).</li>
 *   <li>Run again the same day: no review is due, nothing changes.</li>
 *   <li>A new leader forces a new choice (reason leader) even though the review is not due.</li>
 *   <li>A Sultanate (Territorial Expansion) and a Clan Chiefdom (Homeland Defense) meet: the goal conflict puts a
 *       -0.3 Opinion "Goals" modifier on their relation, and lowers the value they give each other's treaties.</li>
 *   <li>The public API answers goals; the Faction panel shows the primary goal to a player who has dealt with the
 *       faction, both goals to one it trusts, and none to one it has only met.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] goals} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FactionGoalGameTests
{
    private static final int X = 140_000;
    private static final int Z = 20_000;
    private static final List<GoalChangedEvent> EVENTS = Collections.synchronizedList(new ArrayList<>());
    private static volatile boolean recording;
    private static boolean listening;

    private FactionGoalGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] goals: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static synchronized void listen()
    {
        if (!listening)
        {
            listening = true;
            NeoForge.EVENT_BUS.addListener((GoalChangedEvent e) -> {
                if (recording)
                {
                    EVENTS.add(e);
                }
            });
        }
    }

    private static Nation faction(final WorldState state, final String dim, final String id, final String government, final String culture,
                                  final String climate, final long seed, final int x, final List<String> nations, final List<String> settlements)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = "Goals " + id;
        n.leaderName = "Leader " + id;
        n.leaderSeed = 1;
        n.government = government;
        n.culture = culture;
        n.gov = new GovState();
        n.gov.climate = climate;
        n.gov.seed = seed;
        final Settlement s = new Settlement();
        s.id = id + "_cap";
        s.nation = id;
        s.name = "Capital " + id;
        s.dimension = dim;
        s.x = x;
        s.y = -60;
        s.z = Z;
        s.population = 20;
        s.morale = 60;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(s.id);
        n.capital = s.id;
        state.nations.put(id, n);
        state.settlements.put(s.id, s);
        nations.add(id);
        settlements.add(s.id);
        return n;
    }

    private static String plain(final FactionDetailViewPayload p)
    {
        final StringBuilder sb = new StringBuilder();
        for (final NationsViewPayload.Row r : p.rows())
        {
            final Component c = r.text();
            sb.append('|').append(c.getString()).append(' ').append(c);
        }
        return sb.toString();
    }

    /** Spec 02 Phase 4 exit criteria: goal selection is deterministic for a given seed; a new leader forces a new choice. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_factiongoals")
    public static void goalSelectionIsDeterministicForASeed(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.goals(), "the Factions module or its goals are off");
        check(svc.content().goals.size() >= 10, "only " + svc.content().goals.size() + " goals loaded");
        final WorldState state = svc.state();
        final String dim = level.dimension().location().toString();
        final List<String> nations = new ArrayList<>();
        final List<String> settlements = new ArrayList<>();
        final List<String> relations = new ArrayList<>();
        final ServerPlayer player = QuietPlayer.create(level, "CNGoals");
        final String uuid = player.getStringUUID();
        listen();
        EVENTS.clear();
        recording = true;
        try
        {
            final long day = state.day;
            final Nation a = faction(state, dim, "cngoal_a", "jarldom", "northfolk", "cold", 4242L, X, nations, settlements);
            final Nation b = faction(state, dim, "cngoal_b", "jarldom", "northfolk", "cold", 4242L, X + 50, nations, settlements);

            // 1. Same seed and inputs: same goals and scores, one event each.
            svc.factions().runGoals(day);
            final Settlement capA = state.settlement(a.capital);
            check(capA.terrain != null, "the capital's terrain was not probed");
            note("probed terrain " + capA.terrain + "; " + a.name + " scores " + a.goalScores);
            check(a.goal != null && a.goal2 != null, "no goals chosen: " + a.goal + ", " + a.goal2);
            check(a.goal.equals(b.goal) && Objects.equals(a.goal2, b.goal2), "same seed, different goals: " + a.goal + "/" + a.goal2 + " vs "
                + b.goal + "/" + b.goal2);
            check(a.goalScores.equals(b.goalScores), "same seed, different scores");
            final List<Goals.Score> expected = Goals.scores(svc.content(), a, capA.terrain);
            check(expected.get(0).goal().equals(a.goal) && expected.get(1).goal().equals(a.goal2), "chosen goals are not the top two scores");
            check(EVENTS.stream().filter(e -> Goals.FOUNDED.equals(e.reason()) && (a.id.equals(e.factionId()) || b.id.equals(e.factionId()))).count() == 2,
                "expected two goal events (founded): " + EVENTS.size());
            note("same seed, same goals: " + a.goal + " then " + a.goal2);

            // 2. Same day again: no review is due.
            final int before = EVENTS.size();
            a.goal = "civic_prestige";
            svc.factions().runGoals(day);
            check("civic_prestige".equals(a.goal) && EVENTS.size() == before, "goals changed before a review was due");

            // 3. A new leader forces a new choice.
            a.leaderName = "Sigrid";
            a.leaderSeed = 2;
            svc.factions().runGoals(day);
            check(expected.get(0).goal().equals(a.goal), "the new leader did not choose again: " + a.goal);
            check(EVENTS.stream().anyMatch(e -> a.id.equals(e.factionId()) && Goals.LEADER.equals(e.reason()) && "civic_prestige".equals(e.oldPrimary())),
                "no goal event with reason leader");
            check(Goals.LEADER.equals(a.goalReason), "goal reason is " + a.goalReason);
            note("new leader: goals chosen again (reason leader)");

            // 4. Conflicting goals drift Opinion and lower treaty value.
            final Nation sultan = faction(state, dim, "cngoal_s", "sultanate", "sunreach", "arid", 77L, X + 2000, nations, settlements);
            final Nation clan = faction(state, dim, "cngoal_c", "clan_chiefdom", "northfolk", "cold", 78L, X + 2600, nations, settlements);
            // Terrain fixed here (the probe was checked in step 1), so the expected goals do not depend on the test world.
            state.settlement(sultan.capital).terrain = new ArrayList<>(List.of("plains", "inland"));
            state.settlement(clan.capital).terrain = new ArrayList<>(List.of("plains", "inland"));
            final Relation r = state.relationOrCreate(sultan.id, clan.id);
            relations.add(r.key());
            svc.factions().runGoals(day);
            check("territorial_expansion".equals(sultan.goal), "the Sultanate's primary goal is " + sultan.goal);
            check("homeland_defense".equals(clan.goal), "the Clan Chiefdom's primary goal is " + clan.goal);
            final double drift = Goals.opinionPerDay(Goals.interactions(state, svc.content(), sultan, clan));
            check(drift <= -0.3 + 1e-9, "expansion vs defense should drift at least -0.3 a day, got " + drift);
            final OpinionModifier m = r.modifiers.stream().filter(o -> Goals.MODIFIER.equals(o.reason)).findFirst().orElse(null);
            check(m != null && Math.abs(m.amount - drift) < 1e-6, "no goals modifier of " + drift + " on the relation: " + r.modifiers);
            check(Goals.treatyValue(state, svc.content(), sultan, clan) <= -2.0 + 1e-9, "treaty value from goals is not lowered");
            note("Sultanate " + sultan.goal + " vs Clan " + clan.goal + ": Opinion " + m.amount + " a day, treaty value "
                + Goals.treatyValue(state, svc.content(), sultan, clan));

            // 5. API and panel.
            check(NationsApi.get().orElseThrow().goals(a.id).equals(List.of(a.goal, a.goal2)), "API goals differ");
            final FactionPanelService panel = svc.panel();
            Diplomacy.learn(a, uuid, Diplomacy.MET);
            final String met = plain(panel.detail(uuid, player, a.id, "overview"));
            check(met.contains("colonynations.panel.goals_hidden"), "goals shown before any dealings: " + met);
            Diplomacy.learn(a, uuid, Diplomacy.DEALT);
            final String dealt = plain(panel.detail(uuid, player, a.id, "overview"));
            check(dealt.contains("colonynations.panel.goals_primary") && dealt.contains("colonynations.goal." + a.goal),
                "the primary goal is not shown after dealings: " + dealt);
            Diplomacy.learn(a, uuid, Diplomacy.TRUSTED);
            final String trusted = plain(panel.detail(uuid, player, a.id, "overview"));
            check(trusted.contains("colonynations.panel.goals_both") && trusted.contains("colonynations.goal." + a.goal2),
                "both goals are not shown when trusted: " + trusted);
            note("API and panel: goals revealed by insight (met: none, dealt: primary, trusted: both)");
            note("PASSED");
        }
        finally
        {
            recording = false;
            for (final String id : nations)
            {
                state.nations.remove(id);
            }
            for (final String id : settlements)
            {
                state.settlements.remove(id);
            }
            for (final String k : relations)
            {
                state.relations.remove(k);
            }
            svc.markDirty();
        }
        helper.succeed();
    }
}
