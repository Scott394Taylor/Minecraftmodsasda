package com.aexm.colonynations.war;

import com.aexm.colonynations.data.CasusBelliDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovTraitDef;
import com.aexm.colonynations.data.LeaderTraitDef;
import com.aexm.colonynations.data.PeaceTermDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.data.WarGoalDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.Strength;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

/**
 * War between factions (spec 01 section 3.4; Government Phase 4, docs/government/design.md section 18). Pure rules.
 * <pre>
 *   strength(n)  = sum over its settlements not occupied by an enemy of (Strength.of(s) + defence(s))
 *                  x (0.5 + Stability / 200) x E(Marshal) x (1 + guardStrength of its government traits)
 *   side(n)      = strength(n) + 0.5 x strength of each ally (alliance; defensive pact when defending)
 *   P            = side(attacker) / (side(attacker) + side(defender))
 *   declare      : D = V(goal) x P x J(casus belli) x War Support / 100 x A(leader) - G - W - penalties
 *                  G = 40 x max(0, (side(d) - side(a)) / (side(a) + side(d))), W = 0.5 x war weariness,
 *                  penalties = 0.5 x |break opinion| of every treaty it would break, + 15 without a casus belli
 *                  an AI faction reviews every 10 days and declares on its best D >= 8 (config war.declareThreshold)
 *   ultimatum    : before declaring, the target gives in (the goal's term, no war) when its own P is below 0.3
 *   campaign     : every 5 days an engagement: a siege when P >= 0.5 and a defender settlement is free, else a
 *                  field battle; occupation adds 0.5 a day per settlement held
 *   peace        : every 5 days the side ahead offers terms; the loser accepts when
 *                  |score| + 0.5 x its weariness + 0.5 x (50 - its War Support) - cost(term) >= 0
 * </pre>
 * Every number is game balance, not a historical claim. Worked examples: design section 18 and {@code WarsTest}.
 */
public final class Wars
{
    public static final int LOG_CAP = 12;
    public static final int KEEP_ENDED_DAYS = 120;
    public static final int REVIEW_DAYS = 10;
    public static final double NO_CB_JUSTIFICATION = 0.5;
    public static final double NO_CB_PENALTY = 15;
    public static final double TREATY_PENALTY = 0.5;
    public static final double GAP_WEIGHT = 40;
    public static final double WEARINESS_WEIGHT = 0.5;
    public static final double UNJUST_LEGITIMACY = -5;
    public static final double ULTIMATUM_YIELD = 0.3;
    public static final double ALLY_SHARE = 0.5;
    public static final double SIEGE_DEFENCE = 1.25;
    public static final double REINFORCE_SHARE = 0.5;
    public static final double CLIMATE_PENALTY = 0.1;
    public static final double OCCUPATION_PER_DAY = 0.5;
    public static final double BATTLE_BASE = 5;
    public static final double BATTLE_MARGIN = 10;
    public static final double SIEGE_WON = 15;
    public static final double CAPITAL_WON = 25;
    public static final double SIEGE_LOST = -8;
    public static final double LIBERATED = 5;
    public static final double LOSER_CASUALTIES = 0.05;
    public static final double WINNER_CASUALTIES = 0.02;
    public static final double WHITE_PEACE_BAND = 15;
    public static final double WANTS_OUT_WEARINESS = 30;
    public static final double WANTS_OUT_SUPPORT = 30;
    public static final double DEFENDER_REPARATIONS = 20;
    public static final double ACCEPT_WEARINESS = 0.5;
    public static final double ACCEPT_SUPPORT = 0.5;
    public static final double WEARINESS_PER_DAY = 0.5;
    public static final double WEARINESS_PER_CASUALTY = 0.2;
    public static final double WEARINESS_RECOVERY = 1.0;
    public static final double VICTORY_LEGITIMACY = 5;
    public static final double VICTORY_STABILITY = 3;
    public static final double DEFEAT_LEGITIMACY = -5;
    public static final double DEFEAT_STABILITY = -5;
    public static final double AT_WAR_OPINION = -40;
    public static final double WAR_OPINION = -25;
    public static final double AGGRESSION_OPINION = -10;
    public static final double ALLY_OPINION = -5;
    public static final int MODIFIER_DAYS = 120;
    /** Phase 5 (design 19): abstract raid won +8 / lost -5 for the raider; a real raid scores 4 per citizen lost - 1 per raider killed. */
    public static final double RAID_WON = 8;
    public static final double RAID_LOST = -5;
    public static final double RAID_PER_CITIZEN = 4;
    public static final double RAID_PER_RAIDER = 1;
    public static final double RAID_MIN = -10;
    public static final double RAID_MAX = 15;
    /** Interdiction: chance = 0.5 x the enemy's P against the player; +3 war score for the interceptor. */
    public static final double INTERDICT_SHARE = 0.5;
    public static final double INTERCEPT_SCORE = 3;
    public static final String AT_WAR_REASON = "colonynations.modifier.at_war";
    public static final String WAR_REASON = "colonynations.modifier.war";
    public static final String AGGRESSION_REASON = "colonynations.modifier.aggression";
    public static final String ALLY_REASON = "colonynations.modifier.war_on_ally";
    public static final String WHITE_PEACE = "white_peace";
    public static final String HUMILIATION = "humiliation";
    public static final String REPARATIONS = "reparations";
    /**
     * Goals a war without a casus belli may be fought for (design 18.2). Capitals D-C28, decided by Scott on 2026-12-07:
     * also the capture of the capital, as a war of conquest at the usual price of a war without a casus belli; only
     * between AI factions and only where a capital could change hands ({@link Cession#target}).
     */
    public static final List<String> NO_CB_GOALS = List.of("tribute", HUMILIATION, Cession.CAPTURE_CAPITAL);
    public static final String VASSALIZATION = "vassalization";
    public static final String RELEASE_VASSAL = "release_vassal";
    /**
     * Balance of Power Phase 3c (docs/power/design.md section 14.4): goals of submission, fought for with any casus belli
     * the attacker holds or none, within {@link #submissionRefused}.
     */
    public static final List<String> SUBMISSION_GOALS = List.of(VASSALIZATION, RELEASE_VASSAL);

    /**
     * Server config section {@code war}. Phase 5 (design 19): {@code againstPlayers} lets wars involve a player's faction
     * (off by default: spec 01 allows AI-vs-player war "only when enabled"),
     * {@code playerVsPlayer} lets two players' factions fight (never while a war addon is loaded, {@code addonLoaded}),
     * {@code raidsMayBreakBlocks} lets a war raid run even where MineColonies' raiders break blocks or doors,
     * {@code interdictRadius} is how close to an enemy settlement a caravan's road must pass to be at risk, and
     * {@code ultimatumDays} how long a player has to answer an ultimatum.
     */
    public record Settings(boolean enabled, int truceDays, double declareThreshold, int maxWarDays, int maxActiveWars, int warDistance,
                           int battleInterval, int ledgerCap, boolean againstPlayers, boolean playerVsPlayer, boolean raidsMayBreakBlocks,
                           boolean addonLoaded, int interdictRadius, int ultimatumDays)
    {
        /** Phase 4 settings with the Phase 5 defaults (no war involves a player's faction). */
        public Settings(final boolean enabled, final int truceDays, final double declareThreshold, final int maxWarDays, final int maxActiveWars,
                        final int warDistance, final int battleInterval, final int ledgerCap)
        {
            this(enabled, truceDays, declareThreshold, maxWarDays, maxActiveWars, warDistance, battleInterval, ledgerCap, false, false, false, false,
                600, 3);
        }

        public static Settings defaults()
        {
            return new Settings(true, 60, 8, 120, 4, 4000, 5, 50);
        }

        public Settings withPlayers(final boolean againstPlayers, final boolean playerVsPlayer, final boolean addonLoaded)
        {
            return new Settings(enabled, truceDays, declareThreshold, maxWarDays, maxActiveWars, warDistance, battleInterval, ledgerCap, againstPlayers,
                playerVsPlayer, raidsMayBreakBlocks, addonLoaded, interdictRadius, ultimatumDays);
        }

        public Settings withMaxActiveWars(final int max)
        {
            return new Settings(enabled, truceDays, declareThreshold, maxWarDays, max, warDistance, battleInterval, ledgerCap, againstPlayers,
                playerVsPlayer, raidsMayBreakBlocks, addonLoaded, interdictRadius, ultimatumDays);
        }
    }

    /**
     * Launches a raid on a player's colony through MineColonies' raid manager (Phase 5, design 19.3). Returns false when
     * no raid can run there (the raid is then resolved abstractly). The game supplies it; tests use {@link #ABSTRACT_RAIDS}.
     */
    @FunctionalInterface
    public interface Raider
    {
        boolean launch(War war, Nation ai, Nation player, Settlement colony);
    }

    public static final Raider ABSTRACT_RAIDS = (w, ai, player, colony) -> false;

    public enum Kind
    {
        DECLARED,
        ULTIMATUM_ACCEPTED,
        BATTLE,
        SIEGE_WON,
        SIEGE_LOST,
        LIBERATED,
        PEACE,
        /** Phase 5 (design 19): an AI faction's ultimatum to a player's faction, met or refused. */
        DEMANDED,
        DEMAND_MET,
        DEMAND_REFUSED,
        /** An abstract raid on a player's colony ({@code detail} "settlement|won" or "settlement|lost"). */
        RAID,
        /** MineColonies runs a raid for the war; it ends with RAID_ENDED ({@code detail} "settlement|citizens lost|raiders killed"). */
        RAID_STARTED,
        RAID_ENDED,
        /** A player's caravan was intercepted ({@code detail} the caravan id; {@code a} the interceptor, {@code b} the player). */
        INTERCEPTED,
        /** A peace offer waits for a player ({@code a} who offers, {@code b} who answers, {@code detail} the term). */
        OFFERED,
        /** A player turned an offer down ({@code a} who refused, {@code b} who offered, {@code detail} the term). */
        OFFER_REFUSED,
        /**
         * Phase 5 part 2 (design 20.2): a siege of a contested joint project; {@code a} the besieger, {@code b} the other
         * side, {@code detail} the project id. TAKEN: the besieger holds it now; HELD: the siege failed.
         */
        OBJECTIVE_TAKEN,
        OBJECTIVE_HELD,
        /** Design 20.3: a player's faction held an AI town's Town Hall area ({@code a} the player's faction, {@code detail} the town). */
        CAPTURED,
        /**
         * spec 10 Phase 7 part 3 (overhaul design 11.4): a player's colony gave in to an AI siege camp ({@code a} the AI,
         * {@code b} the player, {@code detail} "settlement|emeralds owed").
         */
        SURRENDERED
    }

    /** What became of a peace proposal (Phase 5): {@code refused} is a reason id, {@code peace} set when peace was made. */
    public record Proposal(String refused, boolean pending, News peace)
    {
    }

    /**
     * Something that happened in a war. {@code a} attacker, {@code b} defender; {@code detail} the casus belli and goal
     * ("cb|goal"), the settlement id of a siege, the winner of a battle, or the peace term; {@code delta} the war score change;
     * {@code broken} the treaties a declaration broke.
     */
    public record News(Kind kind, War war, String a, String b, String detail, double delta, List<Treaties.Change> broken)
    {
        public News(final Kind kind, final War war, final String a, final String b, final String detail, final double delta)
        {
            this(kind, war, a, b, detail, delta, List.of());
        }
    }

    /** Why the attacker values a war: every input of the declaration formula, for the log and the tests. */
    public record Plan(String attacker, String target, String casusBelli, String goal, double value, double justification, double p,
                       double warSupport, double aggression, double gap, double weariness, double penalties, double strategy, double emerald,
                       double score)
    {
    }

    /** What a declaration did: {@code refused} is a reason id (null when the war began). */
    public record Declaration(String refused, War war, List<Treaties.Change> broken)
    {
    }

    private Wars()
    {
    }

    // ------------------------------------------------------------------------------------------------ queries

    public static War war(final WorldState state, final String x, final String y)
    {
        for (final War w : state.wars)
        {
            if (w.running() && w.between(x, y))
            {
                return w;
            }
        }
        return null;
    }

    public static boolean atWar(final WorldState state, final String x, final String y)
    {
        return war(state, x, y) != null;
    }

    public static boolean atWar(final WorldState state, final String x)
    {
        for (final War w : state.wars)
        {
            if (w.running() && w.involves(x))
            {
                return true;
            }
        }
        return false;
    }

    public static List<War> running(final WorldState state)
    {
        final List<War> out = new ArrayList<>();
        for (final War w : state.wars)
        {
            if (w.running())
            {
                out.add(w);
            }
        }
        return out;
    }

    public static List<War> wars(final WorldState state, final String nation)
    {
        final List<War> out = new ArrayList<>();
        for (final War w : state.wars)
        {
            if (w.running() && w.involves(nation))
            {
                out.add(w);
            }
        }
        return out;
    }

    public static boolean truce(final WorldState state, final String x, final String y, final long day)
    {
        final Relation r = state.relation(x, y);
        return r != null && r.truceUntil > day;
    }

    // ------------------------------------------------------------------------------------------------ grievances

    /** Gives {@code holder} the casus belli {@code cb} against {@code target}; an existing one is renewed. */
    public static Grievance addGrievance(final WorldState state, final Content content, final String holder, final String target, final String cb,
                                         final long day)
    {
        final CasusBelliDef def = content.casusBelli.get(cb);
        if (def == null || holder == null || target == null || holder.equals(target))
        {
            return null;
        }
        for (final Grievance g : state.grievances)
        {
            if (g.holder.equals(holder) && g.target.equals(target) && g.casusBelli.equals(cb))
            {
                g.day = day;
                g.until = Math.max(g.until, day + def.days);
                return g;
            }
        }
        final Grievance g = new Grievance(holder, target, cb, day, day + def.days);
        state.grievances.add(g);
        return g;
    }

    /** Valid grievances {@code holder} has against {@code target} today. */
    public static List<Grievance> grievances(final WorldState state, final String holder, final String target, final long day)
    {
        final List<Grievance> out = new ArrayList<>();
        for (final Grievance g : state.grievances)
        {
            if (g.holder.equals(holder) && g.target.equals(target) && g.until >= day)
            {
                out.add(g);
            }
        }
        return out;
    }

    public static boolean hasCasusBelli(final WorldState state, final String holder, final String target, final String cb, final long day)
    {
        return grievances(state, holder, target, day).stream().anyMatch(g -> g.casusBelli.equals(cb));
    }

    /** Every casus belli whose source is {@code source} goes to {@code holder} against {@code target}. */
    public static void fromSource(final WorldState state, final Content content, final String source, final String holder, final String target,
                                  final long day)
    {
        for (final CasusBelliDef def : content.casusBelli.values())
        {
            if (def.sources.contains(source))
            {
                addGrievance(state, content, holder, target, def.id, day);
            }
        }
    }

    /** AI incident {@code incident} caused by {@code actor} against {@code victim} (AiDiplomacy incidents). */
    public static void onIncident(final WorldState state, final Content content, final String actor, final String victim, final String incident,
                                  final long day)
    {
        fromSource(state, content, "incident:" + incident, victim, actor, day);
    }

    /** {@code breaker} broke a treaty with {@code victim} (Treaties#breakTreaty). */
    public static void onTreatyBroken(final WorldState state, final Content content, final String breaker, final String victim, final long day)
    {
        fromSource(state, content, "treaty_broken", victim, breaker, day);
    }

    // ------------------------------------------------------------------------------------------------ strength

    /** Military power of one settlement before faction factors: Strength.of + its defence. */
    public static double power(final Settlement s)
    {
        return Strength.of(s) + Math.max(0, s.defense);
    }

    /** Faction factor: morale from Stability, the Marshal's effectiveness and the guardStrength of its government traits. */
    public static double factor(final Content content, final Nation n)
    {
        final double stability = n.gov == null ? 50 : n.gov.stability;
        double guard = 0;
        if (n.gov != null)
        {
            for (final String t : n.gov.traits)
            {
                final GovTraitDef d = content.govTraits.get(t);
                guard += d == null ? 0 : d.effect("guardStrength");
            }
        }
        // Balance of Power Phase 3b (docs/power/design.md section 13.4): a faction that balances or secludes arms up.
        return (0.5 + MathUtil.clamp(stability, 0, 100) / 200.0) * Ministries.e(n.gov, Council.MARSHAL) * Math.max(0.1, 1 + guard)
            * com.aexm.colonynations.power.strategy.StrategyEffects.strengthFactor(content, n)
            // Capitals Phase 5 (docs/capitals/design.md 7.3): the Arsenal's and the Garrison Fortress's war strength.
            * (1 + (n.gov == null || n.gov.capital == null ? 0 : Math.max(0, n.gov.capital.getOrDefault("warStrength", 0.0))))
            // Spec 10 Phase 6 part 3 (docs/overhaul/design.md 9.7): a minor faction's strength bonus to its envoys.
            * (1 + (n.gov == null || n.gov.envoys == null ? 0 : Math.max(0, n.gov.envoys.getOrDefault("warStrength", 0.0))));
    }

    /** {@code n}'s own strength: its settlements that no enemy occupies. */
    public static double strength(final WorldState state, final Content content, final Nation n)
    {
        double total = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (!occupied(state, s.id))
            {
                // Phase 7 part 3c (design section 27): the rice assessment and timar levies change a town's share.
                total += power(s) * com.aexm.colonynations.government.Institutions.power(content, n, s);
            }
        }
        // Phase 7 part 2 (design 24.3): the Sultanate's Janissary corps fights wherever the faction does.
        // Phase 7 part 3c: retinue, ship levy, status order and hired companies act on the whole host.
        return (total + com.aexm.colonynations.government.Sultanate.power(n)) * factor(content, n)
            * com.aexm.colonynations.government.Institutions.war(state, content, n, state.day);
    }

    public static boolean occupied(final WorldState state, final String settlementId)
    {
        for (final War w : state.wars)
        {
            if (w.running() && (w.occupied.contains(settlementId) || w.occupiedByDefender.contains(settlementId)))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Factions that join {@code n} against {@code enemy}: AI factions with a running alliance with {@code n}, or a
     * defensive pact when {@code n} defends, that have no such treaty with {@code enemy} (they would stay out).
     */
    public static List<String> allies(final WorldState state, final Content content, final Nation n, final Nation enemy, final boolean defending,
                                      final long day)
    {
        final List<String> out = new ArrayList<>();
        for (final Nation o : state.nations.values())
        {
            if (o == n || o == enemy || !o.isAi() || o.ended())
            {
                continue;
            }
            if (bound(state, content, o, n, defending, day) && !bound(state, content, o, enemy, true, day))
            {
                out.add(o.id);
            }
        }
        return out;
    }

    private static boolean bound(final WorldState state, final Content content, final Nation o, final Nation n, final boolean defending, final long day)
    {
        return Treaties.covers(state, content, o.id, n.id, "alliance", day) || defending && Treaties.covers(state, content, o.id, n.id, "defensive_pact", day);
    }

    /** {@code n}'s strength plus half of each ally's. */
    public static double side(final WorldState state, final Content content, final Nation n, final List<String> allies)
    {
        double total = strength(state, content, n);
        for (final String id : allies)
        {
            final Nation o = state.nation(id);
            if (o != null && !o.ended())
            {
                // spec 10 Phase 5 part 3b: a military alliance adds 5 % a level to the ally's share (overhaul design 8.12)
                total += ALLY_SHARE * strength(state, content, o)
                    * com.aexm.colonynations.overhaul.diplomacy.Alliances.warFactor(state, n.id, o.id, state.day);
            }
        }
        return total;
    }

    /** P = a / (a + d); 0.5 when both are 0. */
    public static double chance(final double a, final double d)
    {
        return a + d <= 0 ? 0.5 : a / (a + d);
    }

    // ------------------------------------------------------------------------------------------------ rulers

    private static double govTraits(final Content content, final Nation n, final String key)
    {
        double v = 0;
        if (n.gov != null)
        {
            for (final String t : n.gov.traits)
            {
                final GovTraitDef d = content.govTraits.get(t);
                v += d == null ? 0 : d.effect(key);
            }
        }
        return v;
    }

    private static double leaderTraits(final Content content, final Nation n, final String key)
    {
        double v = 0;
        if (n.gov != null)
        {
            for (final String t : n.gov.leaderTraits)
            {
                final LeaderTraitDef d = content.leaderTraits.get(t);
                v += d == null ? 0 : d.effect(key);
            }
        }
        return v;
    }

    /** Spec 01 section 3.4: an honor-bound government (a trait with canBreakTreaties below 0) needs a casus belli. */
    public static boolean honourBound(final Content content, final Nation n)
    {
        return govTraits(content, n, "canBreakTreaties") < 0;
    }

    /** The government or the ruler cannot break treaties (Honor-bound, Honorable): no war while a treaty binds them. */
    public static boolean keepsWord(final Content content, final Nation n)
    {
        return govTraits(content, n, "canBreakTreaties") + leaderTraits(content, n, "canBreakTreaties") < 0;
    }

    /** Leader aggression A = clamp(1 + riskTaking + 0.1 x restless - 0.1 x calm personalities, 0.5, 1.5). */
    public static double aggression(final Content content, final Nation n)
    {
        double a = 1 + leaderTraits(content, n, "riskTaking");
        for (final String p : n.personalities)
        {
            a += AiDiplomacy.RESTLESS.contains(p) ? 0.1 : AiDiplomacy.CALM.contains(p) ? -0.1 : 0;
        }
        return MathUtil.clamp(a, 0.5, 1.5);
    }

    // ------------------------------------------------------------------------------------------------ declaring

    /**
     * The hard rules of a declaration (design 18.4). Returns a reason id ({@code colonynations.war.refused.<id>}) or
     * null when {@code attacker} may declare on {@code defender} with {@code cb} (null = none) for {@code goal}.
     */
    public static String check(final WorldState state, final Content content, final Nation attacker, final Nation defender, final String cb,
                               final String goal, final long day, final Settings s, final Diplomacy.Hostility hostility)
    {
        if (!s.enabled())
        {
            return "disabled";
        }
        if (attacker == null || defender == null || attacker == defender || attacker.ended() || defender.ended())
        {
            return "invalid";
        }
        final boolean pa = !attacker.isAi();
        final boolean pd = !defender.isAi();
        if ((pa || pd) && !s.againstPlayers())
        {
            return "players_off";
        }
        if (pa && pd && (s.addonLoaded() || !s.playerVsPlayer()))
        {
            return s.addonLoaded() ? "pvp_addon" : "pvp_off";
        }
        if (atWar(state, attacker.id, defender.id))
        {
            return "at_war";
        }
        if (truce(state, attacker.id, defender.id, day))
        {
            return "truce";
        }
        // Spec 10 Phase 5 (docs/overhaul/design.md 8.5): declared friends never declare war on each other.
        if (com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.friends(state, content, attacker.id, defender.id, day))
        {
            return "friends";
        }
        final WarGoalDef g = goal == null ? null : content.warGoals.get(goal);
        final CasusBelliDef c = cb == null ? null : content.casusBelli.get(cb);
        if (g == null || !g.available || !goalsFor(content, cb).contains(goal)
            || cb != null && (c == null || !hasCasusBelli(state, attacker.id, defender.id, cb, day)))
        {
            return "goal";
        }
        // Capitals Phase 2 (docs/capitals/design.md 15.3): a capital is fought for only where it could change hands.
        if (Cession.cedes(goal) && Cession.target(state, goal, day, attacker, defender) == null)
        {
            return "goal";
        }
        // Balance of Power Phase 3c (design section 14.4): no war between a lord and its vassal while the treaty binds
        // them (a vassal breaks it first: a revolt); goals of submission have their own rules.
        if (com.aexm.colonynations.diplomacy.Subordination.vassalTreaty(state, attacker.id, defender.id, day) != null)
        {
            return "vassal";
        }
        if (SUBMISSION_GOALS.contains(goal))
        {
            final String why = submissionRefused(state, content, attacker, defender, goal, day);
            if (why != null)
            {
                return why;
            }
        }
        if (keepsWord(content, attacker) && !Treaties.between(state, attacker.id, defender.id, day).isEmpty())
        {
            return "honour_treaty";
        }
        if (cb == null && honourBound(content, attacker))
        {
            return "honour_no_cb";
        }
        int count = 0;
        for (final War w : state.wars)
        {
            if (w.running())
            {
                count++;
                if (w.attacker.equals(attacker.id))
                {
                    return "busy";
                }
            }
        }
        if (count >= s.maxActiveWars())
        {
            return "limit";
        }
        if (hostility != null && !hostility.allow("war", attacker.id, defender.id))
        {
            return "cancelled";
        }
        return null;
    }

    /** The declaration value D of one casus belli and goal (design 18.4). */
    public static Plan plan(final WorldState state, final Content content, final Nation a, final Nation d, final String cb, final String goal,
                            final long day)
    {
        final WarGoalDef g = content.warGoals.get(goal);
        final CasusBelliDef c = cb == null ? null : content.casusBelli.get(cb);
        final double sa = side(state, content, a, allies(state, content, a, d, false, day));
        final double sd = side(state, content, d, allies(state, content, d, a, true, day));
        final double p = chance(sa, sd);
        final double j = c == null ? NO_CB_JUSTIFICATION : c.justification;
        final double ws = a.gov == null ? 50 : a.gov.warSupport;
        final double agg = aggression(content, a);
        final double gap = sa + sd <= 0 ? 0 : GAP_WEIGHT * Math.max(0, (sd - sa) / (sa + sd));
        final double wear = WEARINESS_WEIGHT * (a.gov == null ? 0 : a.gov.warWeariness);
        double pen = cb == null ? NO_CB_PENALTY : 0;
        for (final Treaty t : Treaties.between(state, a.id, d.id, day))
        {
            final TreatyDef def = content.treaties.get(t.type);
            pen += TREATY_PENALTY * Math.abs(def == null ? -30 : def.breakOpinion);
        }
        // Emerald Economy Phase 4b part 3 (economy design 5.3): an emerald-poor attacker values conquest x 1.15
        final double v = (g == null ? 0 : g.value) * com.aexm.colonynations.economy.geo.EmeraldPolitics.conquestFactor(state, a, goal);
        // Balance of Power Phase 3b (docs/power/design.md section 13.2): the attacker's strategy toward the target and power transition.
        final double strat = com.aexm.colonynations.power.strategy.StrategyEffects.warTerm(state, content, a, d);
        // Emerald Economy Phase 4b part 3: conquest of emerald country the attacker lacks, + 2
        final double emerald = com.aexm.colonynations.economy.geo.EmeraldPolitics.contestedBonus(state, a, d, goal);
        final double score = v * p * j * (ws / 100.0) * agg - gap - wear - pen + strat + emerald;
        return new Plan(a.id, d.id, cb, goal, v, j, MathUtil.round2(p), ws, agg, MathUtil.round2(gap), wear, pen, strat, emerald,
            MathUtil.round2(score));
    }

    /** {@code a}'s best plan against {@code d}: every casus belli it holds (and none) with every goal it allows. */
    public static Plan best(final WorldState state, final Content content, final Nation a, final Nation d, final long day)
    {
        Plan best = null;
        final List<String> cbs = new ArrayList<>();
        for (final Grievance g : grievances(state, a.id, d.id, day))
        {
            if (!cbs.contains(g.casusBelli))
            {
                cbs.add(g.casusBelli);
            }
        }
        cbs.add(null);
        for (final String cb : cbs)
        {
            for (final String goal : goalsFor(content, cb))
            {
                final WarGoalDef g = content.warGoals.get(goal);
                if (g == null || !g.available || SUBMISSION_GOALS.contains(goal) && submissionRefused(state, content, a, d, goal, day) != null
                    || Cession.cedes(goal) && Cession.target(state, goal, day, a, d) == null)
                {
                    continue;
                }
                final Plan p = plan(state, content, a, d, cb, goal, day);
                if (best == null || p.score() > best.score())
                {
                    best = p;
                }
            }
        }
        return best;
    }

    /** Declares war (after {@link #check}): breaks the treaties between them, records the war and its first effects. */
    public static Declaration declare(final WorldState state, final Content content, final Nation a, final Nation d, final String cb, final String goal,
                                      final long day, final Settings s, final Diplomacy.Hostility hostility)
    {
        final String refused = check(state, content, a, d, cb, goal, day, s, hostility);
        if (refused != null)
        {
            return new Declaration(refused, null, List.of());
        }
        final List<Treaties.Change> broken = new ArrayList<>();
        for (final Treaty t : Treaties.between(state, a.id, d.id, day))
        {
            broken.addAll(Treaties.breakTreaty(state, content, t, a.id, day, s.ledgerCap()));
        }
        final War w = new War();
        w.id = state.newId("w");
        w.attacker = a.id;
        w.defender = d.id;
        w.casusBelli = cb;
        w.goal = goal;
        w.startDay = day;
        w.attackerAllies.addAll(allies(state, content, a, d, false, day));
        w.defenderAllies.addAll(allies(state, content, d, a, true, day));
        state.wars.add(w);
        Relations.addModifier(state.relationOrCreate(a.id, d.id), new OpinionModifier(AT_WAR_REASON, AT_WAR_OPINION, day, -1, OpinionModifier.Mode.FIXED));
        if (cb == null)
        {
            GovStats.shock(a.gov, "legitimacy", UNJUST_LEGITIMACY);
            for (final Relation r : state.relations.values())
            {
                if ((r.a.equals(a.id) || r.b.equals(a.id)) && !r.other(a.id).equals(d.id))
                {
                    Relations.addModifier(r, new OpinionModifier(AGGRESSION_REASON, AGGRESSION_OPINION, day, day + MODIFIER_DAYS, OpinionModifier.Mode.DECAY));
                }
            }
        }
        final String why = cb == null ? "none" : cb;
        Factions.record(a, day, FactionEvent.WAR, d.name, why);
        Factions.record(d, day, FactionEvent.WAR, a.name, why);
        state.log(new LedgerEntry(day, a.id, d.id, "colonynations.ledger.news.war_declared", List.of(Ledger.nation(a.id), Ledger.nation(d.id))),
            s.ledgerCap());
        log(w, day, "declared", why + "|" + goal, 0);
        // Spec 10 Phase 5 (design 8.3, 8.4): Reliability for a war soon after peace or by surprise, the defender's grievance.
        com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.warDeclared(state, content, a.id, d.id, cb, day);
        return new Declaration(null, w, broken);
    }

    // ------------------------------------------------------------------------------------------------ the day

    /** Is today {@code n}'s war review day (every {@value #REVIEW_DAYS} days, spread by id)? */
    public static boolean reviewDay(final Nation n, final long day)
    {
        return Math.floorMod(n.id.hashCode(), REVIEW_DAYS) == Math.floorMod(day, REVIEW_DAYS);
    }

    /** One day of war: weariness, every running war's campaign and peace talks, then the AI factions' reviews. */
    public static List<News> day(final WorldState state, final Content content, final long day, final Settings s, final SplittableRandom rng,
                                 final Diplomacy.Hostility hostility)
    {
        return day(state, content, day, s, rng, hostility, ABSTRACT_RAIDS);
    }

    /**
     * One day of war with the game's raider (Phase 5): ultimatums that ran out, wars a switch ended, weariness, every
     * running war's campaign and peace talks, caravan interdiction, then the AI factions' reviews.
     */
    public static List<News> day(final WorldState state, final Content content, final long day, final Settings s, final SplittableRandom rng,
                                 final Diplomacy.Hostility hostility, final Raider raider)
    {
        final List<News> out = new ArrayList<>();
        state.grievances.removeIf(g -> g.until < day || state.nation(g.holder) == null || state.nation(g.target) == null);
        for (final Demand x : List.copyOf(state.demands))
        {
            final Nation from = state.nation(x.from);
            final Nation to = state.nation(x.to);
            if (from == null || to == null || from.ended() || to.ended() || !s.againstPlayers())
            {
                state.demands.remove(x);
            }
            else if (x.until < day)
            {
                state.demands.remove(x);
                final News n = enforce(state, content, x, from, to, day, s, hostility);
                if (n != null)
                {
                    out.add(n);
                }
            }
        }
        out.addAll(endSwitchedOff(state, content, day, s));
        state.wars.removeIf(w -> !w.running() && day - w.endDay > KEEP_ENDED_DAYS);
        com.aexm.colonynations.overhaul.siege.SiegeCamps.prune(state);
        // spec 10 Phase 7 part 2b (overhaul design 12.2): each town's first owner, for Liberate.
        com.aexm.colonynations.overhaul.capture.Captures.noteOrigins(state);
        // spec 10 Phase 7 part 3 (overhaul design 12.4): a player's capture choice not made in time is Occupy.
        com.aexm.colonynations.overhaul.capture.Captures.expire(state, content, day);
        for (final Nation n : state.nations.values())
        {
            if (n.gov == null)
            {
                continue;
            }
            n.gov.warWeariness = MathUtil.round2(atWar(state, n.id) ? Math.min(100, n.gov.warWeariness + WEARINESS_PER_DAY)
                : Math.max(0, n.gov.warWeariness - WEARINESS_RECOVERY));
        }
        for (final War w : List.copyOf(state.wars))
        {
            if (!w.running())
            {
                continue;
            }
            final Nation a = state.nation(w.attacker);
            final Nation d = state.nation(w.defender);
            if (a == null || d == null || a.ended() || d.ended())
            {
                out.add(makePeace(state, content, w, WHITE_PEACE, null, day, s));
                continue;
            }
            if (subjugated(state, content, w, day, s, out))
            {
                continue;
            }
            w.score = clampScore(w.score + OCCUPATION_PER_DAY * (w.occupied.size() - w.occupiedByDefender.size()
                + Sieges.held(state, w, w.attacker) - Sieges.held(state, w, w.defender)));
            final long age = day - w.startDay;
            // Outposts Phase 3b (docs/outposts/design.md 10.3): an outpost near the defender stages the campaign.
            final int every = com.aexm.colonynations.outpost.Staging.interval(state, content, w, s.battleInterval());
            // spec 10 Phase 7 part 1 (overhaul design 11.3): siege camps count a day; a town whose timer ran out surrenders.
            for (final String gone : com.aexm.colonynations.overhaul.siege.SiegeCamps.day(state, content, w, day, every))
            {
                final Settlement town = state.settlement(gone);
                if (town == null)
                {
                    continue;
                }
                // spec 10 Phase 7 part 3 (overhaul design 11.4): a player's colony pays the surrender term instead.
                final Nation owner = state.nation(town.nation);
                if (owner != null && !owner.isAi() && (owner == a || owner == d))
                {
                    out.add(surrendered(state, w, owner == a ? d : a, owner, town, day));
                }
                else if (d.id.equals(town.nation))
                {
                    w.sieges++;
                    out.add(siegeWon(state, content, w, a, d, town, day, "siege_surrendered"));
                }
            }
            if (age > 0 && age % every == 0)
            {
                out.add(engage(state, content, w, a, d, day, rng, raider));
            }
            if (subjugated(state, content, w, day, s, out))
            {
                continue;
            }
            if (age >= s.maxWarDays())
            {
                out.add(makePeace(state, content, w, WHITE_PEACE, null, day, s));
            }
            else if (age > 0 && age % s.battleInterval() == s.battleInterval() / 2)
            {
                final News peace = talks(state, content, w, a, d, day, s);
                if (peace != null)
                {
                    out.add(peace);
                }
            }
        }
        out.addAll(interdict(state, content, day, s, rng));
        if (s.enabled())
        {
            for (final Nation n : List.copyOf(state.nations.values()))
            {
                if (n.isAi() && !n.ended() && n.gov != null && reviewDay(n, day))
                {
                    final News news = review(state, content, n, day, s, hostility);
                    if (news != null)
                    {
                        out.add(news);
                    }
                }
            }
        }
        return out;
    }

    /**
     * An AI faction's war review: its best plan against each rival (Unfriendly or Hostile, or up to Neutral when it
     * follows Opportunist or Hegemonic toward it; capitals in the same dimension within {@code warDistance}, measured
     * from the capital or, Outposts 10.3, one of its standing outposts); the best one with D at the threshold goes ahead,
     * first as an ultimatum.
     */
    public static News review(final WorldState state, final Content content, final Nation n, final long day, final Settings s,
                              final Diplomacy.Hostility hostility)
    {
        final Settlement home = state.settlement(n.capital);
        // Phase 7 part 3c (design section 27): a Polis whose Assembly has turned against its leaders votes war down.
        if (home == null || com.aexm.colonynations.government.Institutions.assemblyRefuses(content, n))
        {
            return null;
        }
        Plan best = null;
        for (final Relation r : state.relations.values())
        {
            if (!r.a.equals(n.id) && !r.b.equals(n.id))
            {
                continue;
            }
            // Balance of Power Phase 3b (docs/power/design.md section 13.2): a faction it follows Opportunist or Hegemonic
            // toward is weighed up to Neutral standing; everyone else only when Unfriendly or Hostile.
            final Standing standing = Relations.standing(r, day);
            if (standing.ordinal() > Standing.UNFRIENDLY.ordinal()
                && !com.aexm.colonynations.power.strategy.StrategyEffects.preysOn(state, content, n.id, r.other(n.id), standing))
            {
                continue;
            }
            final Nation d = state.nation(r.other(n.id));
            final Settlement there = d == null ? null : state.settlement(d.capital);
            if (there == null || d.ended() || !d.isAi() && !s.againstPlayers() || demand(state, n.id, d.id) != null
                || !home.dimension.equals(there.dimension) || com.aexm.colonynations.outpost.Staging.reach(state, n, home, there) > s.warDistance())
            {
                continue;
            }
            final Plan p = best(state, content, n, d, day);
            if (p != null && p.score() >= s.declareThreshold() && (best == null || p.score() > best.score())
                && check(state, content, n, d, p.casusBelli(), p.goal(), day, s, null) == null)
            {
                best = p;
            }
        }
        if (best == null)
        {
            return null;
        }
        final Nation d = state.nation(best.target());
        if (check(state, content, n, d, best.casusBelli(), best.goal(), day, s, hostility) != null)
        {
            return null;
        }
        // Spec 10 Phase 5 (design 8.8): without a casus belli the AI first denounces the target and waits 10 days.
        if (com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.aiHoldsBack(state, content, n, d, best.casusBelli(), day, s.ledgerCap()))
        {
            return null;
        }
        if (!d.isAi())
        {
            return demandOf(state, content, n, d, best, day, s);
        }
        if (1 - best.p() < ULTIMATUM_YIELD)
        {
            return ultimatum(state, content, n, d, best, day, s);
        }
        final Declaration dec = declare(state, content, n, d, best.casusBelli(), best.goal(), day, s, hostility);
        return dec.war() == null ? null : new News(Kind.DECLARED, dec.war(), n.id, d.id, (best.casusBelli() == null ? "none" : best.casusBelli()) + "|"
            + best.goal(), 0, dec.broken());
    }

    /** The target gives in before any war: the goal's term is applied, a truce follows, the grievance is spent. */
    static News ultimatum(final WorldState state, final Content content, final Nation a, final Nation d, final Plan p, final long day, final Settings s)
    {
        final WarGoalDef g = content.warGoals.get(p.goal());
        String term = g == null ? WHITE_PEACE : g.term;
        if (Cession.TERM.equals(term) && Cession.target(state, p.goal(), day, a, d) == null)
        {
            term = HUMILIATION; // Capitals Phase 2: nothing can change hands, so giving in is a humiliation
        }
        applyTerm(state, content, term, a, d, day, s.ledgerCap());
        if (Cession.TERM.equals(term))
        {
            Cession.atUltimatum(state, p.goal(), a, d, day); // Capitals Phase 2: the capital is handed over without a war
        }
        // Spec 10 Phase 5 (design 8.3): a threat costs the one who makes it Reliability.
        com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.threat(state, a.id);
        final Relation r = state.relationOrCreate(a.id, d.id);
        r.truceUntil = day + s.truceDays();
        spend(state, a.id, d.id, p.casusBelli());
        Factions.record(a, day, FactionEvent.ULTIMATUM, d.name, term);
        Factions.record(d, day, FactionEvent.ULTIMATUM, a.name, term);
        state.log(new LedgerEntry(day, a.id, d.id, "colonynations.ledger.news.ultimatum_accepted", List.of(Ledger.nation(a.id), Ledger.nation(d.id))),
            s.ledgerCap());
        return new News(Kind.ULTIMATUM_ACCEPTED, null, a.id, d.id, term, 0);
    }

    // ------------------------------------------------------------------------------------------------ campaign

    static News engage(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final long day,
                       final SplittableRandom rng)
    {
        return engage(state, content, w, a, d, day, rng, ABSTRACT_RAIDS);
    }

    /**
     * One engagement (design 18.5): a siege when the attacker is ahead and a defender settlement is free, else a battle.
     * Phase 5 (design 19.3): in a war between an AI faction and a player's, every other engagement is the AI's raid on
     * the player's colony nearest its capital (while no raid runs); no settlement is besieged. Phase 5 part 2 (design
     * 20.2): the others are sieges of contested joint projects by the side ahead while it does not hold them all, else
     * field battles. A field battle the attacker loses frees one defender settlement it holds; one it wins frees one of
     * its own the defender holds (20.3).
     */
    public static News engage(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final long day,
                              final SplittableRandom rng, final Raider raider)
    {
        final Nation player = !d.isAi() ? d : !a.isAi() ? a : null;
        final Nation ai = player == d ? a : d;
        if (player != null && ai.isAi() && w.raidSettlement == null && (w.battles + w.raids + w.sieges) % 2 == 0)
        {
            final Settlement colony = raidTarget(state, player, ai);
            if (colony != null)
            {
                // spec 10 Phase 7 part 3 (overhaul design 11.4): a raid keeps the AI's camp around the colony standing.
                com.aexm.colonynations.overhaul.siege.SiegeCamps.engaged(state, w, ai, colony.id, day);
                return raid(state, content, w, a, d, ai, player, colony, day, rng, raider);
            }
        }
        // spec 10 Phase 5 part 3b2 (overhaul design 8.13): War Coordination; Boost.NONE while its switch is off
        final com.aexm.colonynations.overhaul.diplomacy.Pacts.Boost boost = com.aexm.colonynations.overhaul.diplomacy.Pacts.engagement(state, content, w, a, d, day);
        // spec 10 Phase 6 part 2 (overhaul design 9.6): a suzerain's levied minor-faction guards fight in its next engagement.
        final double la = com.aexm.colonynations.overhaul.order.MinorEnvoys.levyStrength(state, content, a.id, day);
        final double ld = com.aexm.colonynations.overhaul.order.MinorEnvoys.levyStrength(state, content, d.id, day);
        if (la > 0)
        {
            com.aexm.colonynations.overhaul.order.MinorEnvoys.levyUsed(state, a.id, day);
        }
        if (ld > 0)
        {
            com.aexm.colonynations.overhaul.order.MinorEnvoys.levyUsed(state, d.id, day);
        }
        final double sa = side(state, content, a, w.attackerAllies) + boost.attacker() + la;
        // spec 10 Phase 6 part 3 (overhaul design 9.7): a minor faction's defense bonus to the defender's envoys.
        final double sd = (side(state, content, d, w.defenderAllies) + boost.defender() + ld)
            * (1 + com.aexm.colonynations.overhaul.order.MinorEnvoys.defense(d));
        final double p = chance(sa, sd);
        final double u = rng.nextDouble();
        if (player != null)
        {
            final Nation besieger = p >= 0.5 ? a : d;
            final JointProject objective = Sieges.target(state, w, besieger.id);
            if (objective != null)
            {
                return Sieges.besiege(state, content, w, besieger, besieger == a ? d : a, objective, besieger == a ? sa : sd, besieger == a ? sd : sa, u,
                    day);
            }
            // Outposts Phase 5a part 2 (docs/outposts/design.md 9.1): an AI ahead besieges a player's outpost next.
            final Settlement outpost = besieger.isAi() ? Sieges.outpostTarget(state, besieger, besieger == a ? d : a) : null;
            if (outpost != null)
            {
                return Sieges.besiegeOutpost(state, content, w, besieger, besieger == a ? d : a, outpost, besieger == a ? sa : sd,
                    besieger == a ? sd : sa, u, day);
            }
            // spec 10 Phase 7 part 3 (overhaul design 11.4): an AI ahead camps around the player's colony (no assault, no
            // block damage: the camp's timer ends in the surrender term); the engagement itself is a field battle.
            if (besieger.isAi())
            {
                Settlement colony = com.aexm.colonynations.overhaul.siege.SiegeCamps.camp(state, w, besieger, player);
                colony = colony != null ? colony : campTarget(state, player, besieger);
                if (colony != null)
                {
                    com.aexm.colonynations.overhaul.siege.SiegeCamps.besiegeColony(state, w, besieger, colony, day);
                }
            }
        }
        Settlement target = p >= 0.5 && player == null
            ? com.aexm.colonynations.overhaul.diplomacy.Pacts.target(state, w, d, boost, campOrTarget(state, content, w, a, d)) : null;
        // spec 10 Phase 7 part 1 (overhaul design 11.3): a siege camp builds its works before an assault; until then the
        // engagement is a field battle. Always true while overhaul.sieges is off.
        if (target != null && !com.aexm.colonynations.overhaul.siege.SiegeCamps.assault(state, content, w, a, target, day))
        {
            target = null;
        }
        if (target != null)
        {
            w.sieges++;
            final double local = power(target) * factor(content, d);
            final double held = SIEGE_DEFENCE * local + REINFORCE_SHARE * Math.max(0, sd - local);
            final double ps = chance(sa * climate(state, content, a, target), held);
            if (u < ps)
            {
                return siegeWon(state, content, w, a, d, target, day, "siege_won");
            }
            w.score = clampScore(w.score + SIEGE_LOST);
            final int lost = casualties(state, a, largest(state, a), LOSER_CASUALTIES);
            w.casualtiesAttacker += lost;
            Captives.take(state, content, w, d, a, lost, day);
            log(w, day, "siege_lost", target.id, SIEGE_LOST);
            return new News(Kind.SIEGE_LOST, w, a.id, d.id, target.id, SIEGE_LOST);
        }
        w.battles++;
        final boolean attackerWins = u < p;
        final double share = attackerWins ? p : 1 - p;
        double delta = BATTLE_BASE + BATTLE_MARGIN * share;
        final Nation winner = attackerWins ? a : d;
        final Nation loser = attackerWins ? d : a;
        final int lost = casualties(state, loser, largest(state, loser), LOSER_CASUALTIES);
        final int won = casualties(state, winner, largest(state, winner), WINNER_CASUALTIES);
        w.casualtiesAttacker += attackerWins ? won : lost;
        w.casualtiesDefender += attackerWins ? lost : won;
        Captives.take(state, content, w, winner, loser, lost, day);
        // Phase 7 part 3c (design section 27): a divine king's Legitimacy rides on the battle.
        com.aexm.colonynations.government.Institutions.battle(content, winner, loser);
        if (!attackerWins)
        {
            delta = -delta;
            if (!w.occupied.isEmpty())
            {
                final String freed = w.occupied.remove(w.occupied.size() - 1);
                delta -= LIBERATED;
                w.score = clampScore(w.score + delta);
                log(w, day, "liberated", freed, delta);
                return new News(Kind.LIBERATED, w, a.id, d.id, freed, MathUtil.round2(delta));
            }
        }
        else if (!w.occupiedByDefender.isEmpty())
        {
            final String freed = w.occupiedByDefender.remove(w.occupiedByDefender.size() - 1);
            delta += LIBERATED;
            w.score = clampScore(w.score + delta);
            log(w, day, "liberated", freed, delta);
            return new News(Kind.LIBERATED, w, d.id, a.id, freed, MathUtil.round2(delta));
        }
        w.score = clampScore(w.score + delta);
        log(w, day, "battle", winner.id, delta);
        return new News(Kind.BATTLE, w, a.id, d.id, winner.id, MathUtil.round2(delta));
    }

    /** The defender's settlement a siege goes for: the weakest free one, the capital last. */
    /** spec 10 Phase 7 part 1 (overhaul design 11.3): the town {@code a} already camps around, else {@link #siegeTarget}. */
    static Settlement campOrTarget(final WorldState state, final Content content, final War w, final Nation a, final Nation d)
    {
        final Settlement camp = com.aexm.colonynations.overhaul.siege.SiegeCamps.camp(state, w, a, d);
        return camp != null ? camp : siegeTarget(state, content, d);
    }

    static Settlement siegeTarget(final WorldState state, final Content content, final Nation d)
    {
        return Factions.holdings(state, d).stream().filter(s -> !occupied(state, s.id))
            .min(Comparator.comparing((Settlement s) -> s.id.equals(d.capital)).thenComparingDouble(Wars::power).thenComparing(s -> s.id))
            .orElse(null);
    }

    /** Attacking a settlement in another climate than one's capital: x0.9, less with climate strain resistance (Hardy). */
    static double climate(final WorldState state, final Content content, final Nation a, final Settlement target)
    {
        final Settlement home = state.settlement(a.capital);
        if (home == null || home.climate == null || target.climate == null || home.climate.equals(target.climate))
        {
            return 1;
        }
        return 1 - CLIMATE_PENALTY * Math.max(0, 1 + govTraits(content, a, "climateStrain"));
    }

    public static Settlement largest(final WorldState state, final Nation n)
    {
        return Factions.holdings(state, n).stream().filter(s -> s.state != SettlementState.REAL)
            .max(Comparator.comparingInt((Settlement s) -> s.population).thenComparing(s -> s.id)).orElse(null);
    }

    /**
     * Casualties of a battle or siege at {@code s}: {@code rate} of its people (at least one, never the last one).
     * Only towns Colony Nations simulates lose people; a real MineColonies colony's citizens are never touched (18.5).
     */
    static int casualties(final WorldState state, final Nation n, final Settlement s, final double rate)
    {
        if (s == null || s.state == SettlementState.REAL || s.population <= 1)
        {
            return 0;
        }
        final int lost = (int) Math.min(s.population - 1, Math.max(rate >= LOSER_CASUALTIES ? 1 : 0, Math.round(s.population * rate)));
        s.population -= lost;
        if (n.gov != null)
        {
            n.gov.warWeariness = MathUtil.round2(Math.min(100, n.gov.warWeariness + WEARINESS_PER_CASUALTY * lost));
        }
        return lost;
    }

    /**
     * {@code a} takes {@code target} from {@code d}: by assault ({@code siege_won}) or, spec 10 Phase 7 part 1 (overhaul
     * design 11.3, D-V143), by surrender when the siege timer ran out ({@code siege_surrendered}); the same capture, score,
     * losses and captives either way.
     */
    /**
     * spec 10 Phase 7 part 2b (overhaul design 12.2): a Subjugate capture ends the war at once with the vassal treaty
     * peace term, the captor the winner. True when {@code w} ended here.
     */
    private static boolean subjugated(final WorldState state, final Content content, final War w, final long day, final Settings s,
                                      final List<News> out)
    {
        final String lord = w.running() ? com.aexm.colonynations.overhaul.capture.Captures.takeSubjugation(state, w) : null;
        final Nation winner = lord == null ? null : state.nation(lord);
        if (winner == null)
        {
            return false;
        }
        out.add(makePeace(state, content, w, com.aexm.colonynations.diplomacy.Subordination.VASSAL, winner, day, s));
        return true;
    }

    /**
     * spec 10 Phase 7 part 3 (overhaul design 11.4): an AI faction's siege camp around a player's colony ran out its timer.
     * The colony does not change hands (it stays the player's, MineColonies protection on): the player's faction owes
     * the AI {@code SiegeCamps.Settings#indemnity} (20 %) of its last 30 days' income (06's books; a due paid by action,
     * Economy design 2.5) and the colony counts as occupied by the AI in the war score until the peace. News
     * {@link Kind#SURRENDERED}, detail "settlement|owed".
     */
    public static News surrendered(final WorldState state, final War w, final Nation ai, final Nation player, final Settlement town, final long day)
    {
        // EconomyDay.income is a day's income averaged over the books' last 30 days; x 30 is the 30-day income (D-V157).
        final double income = com.aexm.colonynations.economy.EconomyDay.income(state, player, day);
        final double owed = MathUtil.round2(Double.isNaN(income) ? 0 : Math.max(0, income)
            * com.aexm.colonynations.economy.treasury.FactionBook.DAYS * com.aexm.colonynations.overhaul.siege.SiegeCamps.settings.indemnity());
        if (owed > 0)
        {
            com.aexm.colonynations.government.Treasury.pay(state, player, com.aexm.colonynations.economy.treasury.Account.faction(ai.id), owed, day,
                com.aexm.colonynations.economy.treasury.Category.REPARATIONS);
        }
        if (!w.heldBy(ai.id).contains(town.id))
        {
            w.heldBy(ai.id).add(town.id);
        }
        final double delta = town.id.equals(player.capital) ? CAPITAL_WON : SIEGE_WON;
        final double signed = ai.id.equals(w.attacker) ? delta : -delta;
        w.score = clampScore(w.score + signed);
        log(w, day, "siege_surrender_term", town.id, signed);
        return new News(Kind.SURRENDERED, w, ai.id, player.id, town.id + "|" + owed, MathUtil.round2(signed));
    }

    public static News siegeWon(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final Settlement target,
                         final long day, final String key)
    {
        // Outposts Phase 5a (docs/outposts/design.md 9.1): an outpost changes hands instead of being occupied.
        final boolean ceded = Cession.capture(state, a, d, target, day);
        if (!ceded)
        {
            w.occupied.add(target.id);
        }
        com.aexm.colonynations.overhaul.siege.SiegeCamps.end(state, target.id);
        final double delta = target.id.equals(d.capital) ? CAPITAL_WON : SIEGE_WON;
        w.score = clampScore(w.score + delta);
        final int lost = casualties(state, d, target, LOSER_CASUALTIES);
        w.casualtiesDefender += lost;
        // spec 10 Phase 7 part 2 (overhaul design 12.1): the captor's capture choice (null while off: occupied as before).
        final com.aexm.colonynations.data.CaptureOptionDef choice = ceded || !a.isAi() || !d.isAi() ? null
            : com.aexm.colonynations.overhaul.capture.Captures.choose(state, content, a, d, target);
        if (com.aexm.colonynations.overhaul.capture.Captures.takesCaptives(choice))
        {
            Captives.take(state, content, w, a, d, lost, day);
        }
        log(w, day, key, target.id, delta);
        if (choice != null)
        {
            com.aexm.colonynations.overhaul.capture.Captures.apply(state, content, w, a, d, target, choice, day);
            log(w, day, "capture_" + choice.id, target.id, 0);
        }
        return new News(Kind.SIEGE_WON, w, a.id, d.id, target.id, delta);
    }

    // ------------------------------------------------------------------------------------------------ peace

    /** The terms the side ahead offers (design 18.6); white peace when nobody is far enough ahead. */
    public static String terms(final Content content, final War w)
    {
        final double lead = Math.abs(w.score);
        if (lead < WHITE_PEACE_BAND)
        {
            return WHITE_PEACE;
        }
        if (w.score > 0)
        {
            final WarGoalDef g = content.warGoals.get(w.goal);
            if (g != null && g.available && lead >= g.minScore && content.peaceTerms.containsKey(g.term))
            {
                return g.term;
            }
            final WarGoalDef h = content.warGoals.get(HUMILIATION);
            return h != null && lead >= h.minScore ? HUMILIATION : WHITE_PEACE;
        }
        return lead >= DEFENDER_REPARATIONS ? REPARATIONS : WHITE_PEACE;
    }

    /**
     * {@link #terms} with what can really change hands (Capitals Phase 2, docs/capitals/design.md 15.3): a
     * {@code cede_settlement} with nothing {@link Cession#target cedable} (a player faction on either side, the loser's last
     * settlement, a materialized colony, an outpost before Outposts Phase 5a) falls back to humiliation where the lead
     * reaches it, else a white peace.
     */
    public static String feasible(final WorldState state, final Content content, final War w, final Nation ahead, final Nation behind)
    {
        final String term = terms(content, w);
        if (!Cession.TERM.equals(term) || Cession.target(state, w, ahead, behind) != null)
        {
            return term;
        }
        final WarGoalDef h = content.warGoals.get(HUMILIATION);
        return h != null && Math.abs(w.score) >= h.minScore ? HUMILIATION : WHITE_PEACE;
    }

    /** The loser's acceptance: |score| + 0.5 x weariness + 0.5 x (50 - War Support) - cost(term); it accepts at 0 or more. */
    public static double acceptance(final Content content, final War w, final Nation loser, final String term)
    {
        final PeaceTermDef def = content.peaceTerms.get(term);
        final double wear = loser.gov == null ? 0 : loser.gov.warWeariness;
        final double ws = loser.gov == null ? 50 : loser.gov.warSupport;
        return MathUtil.round2(Math.abs(w.score) + ACCEPT_WEARINESS * wear + ACCEPT_SUPPORT * (50 - ws) - (def == null ? 0 : def.cost));
    }

    /**
     * Peace talks: the side ahead (the attacker at 0) offers terms; a white peace only when it wants out itself. Phase 5
     * (design 19.5): a player answers for their faction, so an AI's terms, or its offer to give in, wait for them.
     */
    static News talks(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final long day, final Settings s)
    {
        final Nation ahead = w.score >= 0 ? a : d;
        final Nation behind = ahead == a ? d : a;
        final String term = feasible(state, content, w, ahead, behind);
        if (!a.isAi() || !d.isAi())
        {
            return playerTalks(content, w, ahead, behind, term, day, s);
        }
        if (WHITE_PEACE.equals(term))
        {
            final double wear = ahead.gov == null ? 0 : ahead.gov.warWeariness;
            final double ws = ahead.gov == null ? 50 : ahead.gov.warSupport;
            if (wear < WANTS_OUT_WEARINESS && ws >= WANTS_OUT_SUPPORT)
            {
                return null;
            }
        }
        if (acceptance(content, w, behind, term) < 0)
        {
            return null;
        }
        return makePeace(state, content, w, term, WHITE_PEACE.equals(term) ? null : ahead, day, s);
    }

    /** Ends {@code w} with {@code term}; {@code winner} null for a white peace (design 18.7, consequences). */
    public static News makePeace(final WorldState state, final Content content, final War w, final String term, final Nation winner, final long day,
                                 final Settings s)
    {
        w.endDay = day;
        w.term = term;
        w.winner = winner == null ? null : winner.id;
        w.clearOffer();
        w.clearRaid();
        final Nation a = state.nation(w.attacker);
        final Nation d = state.nation(w.defender);
        final Relation r = state.relationOrCreate(w.attacker, w.defender);
        r.modifiers.removeIf(m -> AT_WAR_REASON.equals(m.reason));
        Relations.addModifier(r, new OpinionModifier(WAR_REASON, WAR_OPINION, day, day + MODIFIER_DAYS, OpinionModifier.Mode.DECAY));
        r.truceUntil = day + s.truceDays();
        if (winner != null && a != null && d != null)
        {
            final Nation loser = winner == a ? d : a;
            applyTerm(state, content, term, winner, loser, day, s.ledgerCap());
            if (Cession.TERM.equals(term))
            {
                // Capitals Phase 2 (docs/capitals/design.md 15.3): the settlement's faction record changes hands.
                Cession.atPeace(state, w, winner, loser, day);
            }
            final double k = MathUtil.clamp(Math.abs(w.score) / 50.0, 0, 2);
            GovStats.shock(winner.gov, "legitimacy", VICTORY_LEGITIMACY * k);
            GovStats.shock(winner.gov, "stability", VICTORY_STABILITY * k);
            GovStats.shock(loser.gov, "legitimacy", DEFEAT_LEGITIMACY * k);
            GovStats.shock(loser.gov, "stability", DEFEAT_STABILITY * k);
            for (final String ally : winner == a ? w.defenderAllies : w.attackerAllies)
            {
                if (state.nation(ally) != null)
                {
                    Relations.addModifier(state.relationOrCreate(ally, winner.id),
                        new OpinionModifier(ALLY_REASON, ALLY_OPINION, day, day + MODIFIER_DAYS, OpinionModifier.Mode.DECAY));
                }
            }
        }
        if (w.casusBelli != null)
        {
            spend(state, w.attacker, w.defender, w.casusBelli);
        }
        // Government Phase 7 (design section 23.5): prisoner exchange and ransom clauses of every peace.
        Captives.atPeace(state, content, w, winner, day);
        w.occupied.clear();
        w.occupiedByDefender.clear();
        Sieges.release(state, w);
        if (a != null && d != null)
        {
            Factions.record(a, day, FactionEvent.PEACE, d.name, term);
            Factions.record(d, day, FactionEvent.PEACE, a.name, term);
        }
        state.log(new LedgerEntry(day, w.attacker, w.defender, "colonynations.ledger.news.peace", List.of(Ledger.nation(w.attacker),
            Ledger.nation(w.defender), Ledger.key("colonynations.peace_term." + term))), s.ledgerCap());
        log(w, day, "peace", term, 0);
        return new News(Kind.PEACE, w, w.attacker, w.defender, term, 0);
    }

    /** Applies a peace term's effects from {@code loser} to {@code winner}. Unknown or unavailable terms do nothing. */
    public static void applyTerm(final WorldState state, final Content content, final String term, final Nation winner, final Nation loser,
                                 final long day, final int ledgerCap)
    {
        final PeaceTermDef def = content.peaceTerms.get(term);
        if (def == null || !def.available || winner == null || loser == null)
        {
            return;
        }
        final double share = def.effect("treasuryShare");
        if (share > 0)
        {
            // Emerald Economy (design 3.3): the currency share is a logged transfer of that share of the loser's funds
            // (treasury, then its capital's purse).
            final double money = MathUtil.round2(com.aexm.colonynations.government.Treasury.wealth(state, loser, day) * share);
            com.aexm.colonynations.government.Treasury.pay(state, loser, com.aexm.colonynations.economy.treasury.Account.faction(winner.id),
                money, day, com.aexm.colonynations.economy.treasury.Category.REPARATIONS);
            for (final var e : List.copyOf(loser.treasury.entrySet()))
            {
                final double moved = MathUtil.round2(Math.max(0, e.getValue()) * share);
                if (moved > 0 && !com.aexm.colonynations.event.Events.CURRENCY.equals(e.getKey()))
                {
                    loser.treasury.put(e.getKey(), MathUtil.round2(e.getValue() - moved));
                    winner.treasury.merge(e.getKey(), moved, Double::sum);
                }
            }
        }
        final double stock = def.effect("stockShare");
        final Settlement from = state.settlement(loser.capital);
        final Settlement to = state.settlement(winner.capital);
        if (stock > 0 && from != null && to != null)
        {
            for (final var e : List.copyOf(from.stock.entrySet()))
            {
                final double moved = MathUtil.round2(Math.max(0, e.getValue()) * stock);
                if (moved > 0)
                {
                    from.stock.put(e.getKey(), MathUtil.round2(e.getValue() - moved));
                    to.stock.merge(e.getKey(), moved, Double::sum);
                }
            }
        }
        GovStats.shock(loser.gov, "legitimacy", def.effect("loserLegitimacy"));
        GovStats.shock(winner.gov, "legitimacy", def.effect("winnerLegitimacy"));
        if (loser.gov != null && def.effect("loserInfluence") != 0)
        {
            loser.gov.influence = MathUtil.round2(MathUtil.clamp(loser.gov.influence + def.effect("loserInfluence"), 0, GovStats.INFLUENCE_CAP));
        }
        // Balance of Power Phase 3c (docs/power/design.md section 14.4): the loser swears fealty, or frees a vassal
        if (com.aexm.colonynations.diplomacy.Subordination.VASSAL.equals(term))
        {
            com.aexm.colonynations.diplomacy.Subordination.submit(state, content, content.treaties.get(term), winner, loser, day, ledgerCap);
        }
        else if (RELEASE_VASSAL.equals(term))
        {
            com.aexm.colonynations.diplomacy.Subordination.release(state, content, winner, loser, day, ledgerCap);
        }
    }

    /** Goals {@code cb} (null = none) justifies: its own list (or {@link #NO_CB_GOALS}), then the goals of submission. */
    public static List<String> goalsFor(final Content content, final String cb)
    {
        final CasusBelliDef c = cb == null ? null : content.casusBelli.get(cb);
        final List<String> out = new ArrayList<>(cb == null ? NO_CB_GOALS : c == null ? List.of() : c.goals);
        for (final String g : SUBMISSION_GOALS)
        {
            if (!out.contains(g))
            {
                out.add(g);
            }
        }
        return out;
    }

    /**
     * Balance of Power Phase 3c (docs/power/design.md section 14.4): why {@code attacker} may not fight {@code defender}
     * for a goal of submission, or null. Vassalization: never by an AI faction against a player's (spec 02 open question,
     * default "only by treaty the player accepts"); a vassal takes no vassals; a lord holds at most {@code maxPerLord};
     * an AI attacker must follow Hegemonic toward the defender (spec 04: Hegemonic "uses superiority to demand
     * vassalage"). Release of a vassal: the defender must hold a vassal other than the attacker.
     */
    public static String submissionRefused(final WorldState state, final Content content, final Nation attacker, final Nation defender,
                                           final String goal, final long day)
    {
        if (!com.aexm.colonynations.diplomacy.Subordination.enabled)
        {
            return "goal";
        }
        if (VASSALIZATION.equals(goal))
        {
            final TreatyDef def = content.treaties.get(com.aexm.colonynations.diplomacy.Subordination.VASSAL);
            if (def == null || !def.subordinate)
            {
                return "goal";
            }
            if (attacker.isAi() && !defender.isAi())
            {
                return "vassal_player";
            }
            if (com.aexm.colonynations.diplomacy.Subordination.lordOf(state, attacker.id, day) != null
                || attacker.id.equals(com.aexm.colonynations.diplomacy.Subordination.lordOf(state, defender.id, day))
                || def.maxPerLord > 0 && com.aexm.colonynations.diplomacy.Subordination.vassals(state, attacker.id, day).size() >= def.maxPerLord)
            {
                return "vassal_goal";
            }
            if (attacker.isAi() && !com.aexm.colonynations.power.strategy.StrategyEffects.hegemonicToward(state, attacker.id, defender.id))
            {
                return "vassal_goal";
            }
            return null;
        }
        if (RELEASE_VASSAL.equals(goal))
        {
            for (final String v : com.aexm.colonynations.diplomacy.Subordination.vassals(state, defender.id, day))
            {
                if (!v.equals(attacker.id))
                {
                    return null;
                }
            }
            return "vassal_goal";
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ players (Phase 5)

    /** A war a switch now forbids: one with a player while war against players is off, two players without PvP. */
    static boolean switchedOff(final WorldState state, final War w, final Settings s)
    {
        final Nation a = state.nation(w.attacker);
        final Nation d = state.nation(w.defender);
        if (a == null || d == null)
        {
            return false;
        }
        final boolean pa = !a.isAi();
        final boolean pd = !d.isAi();
        return (pa || pd) && !s.againstPlayers() || pa && pd && (!s.playerVsPlayer() || s.addonLoaded());
    }

    /**
     * Design 19.1: wars a switch now forbids (war against players off, or player against player off or left to a war
     * addon) end in a white peace; with war against players off, waiting ultimatums are dropped.
     */
    public static List<News> endSwitchedOff(final WorldState state, final Content content, final long day, final Settings s)
    {
        final List<News> out = new ArrayList<>();
        if (!s.againstPlayers())
        {
            state.demands.clear();
        }
        for (final War w : List.copyOf(state.wars))
        {
            if (w.running() && switchedOff(state, w, s))
            {
                out.add(makePeace(state, content, w, WHITE_PEACE, null, day, s));
            }
        }
        return out;
    }

    /** The ultimatum {@code from} has sent {@code to}, if one waits. */
    public static Demand demand(final WorldState state, final String from, final String to)
    {
        for (final Demand x : state.demands)
        {
            if (x.from.equals(from) && x.to.equals(to))
            {
                return x;
            }
        }
        return null;
    }

    public static Demand demandById(final WorldState state, final String id)
    {
        for (final Demand x : state.demands)
        {
            if (x.id.equals(id))
            {
                return x;
            }
        }
        return null;
    }

    /** Ultimatums waiting for {@code nation}'s answer. */
    public static List<Demand> demandsOn(final WorldState state, final String nation)
    {
        final List<Demand> out = new ArrayList<>();
        for (final Demand x : state.demands)
        {
            if (x.to.equals(nation))
            {
                out.add(x);
            }
        }
        return out;
    }

    /** Design 19.2: an AI faction that would declare on a player's faction first demands the goal's term. */
    static News demandOf(final WorldState state, final Content content, final Nation n, final Nation d, final Plan p, final long day, final Settings s)
    {
        final WarGoalDef g = content.warGoals.get(p.goal());
        final Demand x = new Demand(state.newId("u"), n.id, d.id, p.casusBelli(), p.goal(), g == null ? WHITE_PEACE : g.term, day,
            day + Math.max(1, s.ultimatumDays()));
        state.demands.add(x);
        // Spec 10 Phase 5 (design 8.3): a threat costs the one who makes it Reliability.
        com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.threat(state, n.id);
        state.log(new LedgerEntry(day, n.id, d.id, "colonynations.ledger.news.demand", List.of(Ledger.nation(n.id), Ledger.nation(d.id),
            Ledger.key("colonynations.peace_term." + x.term))), s.ledgerCap());
        return new News(Kind.DEMANDED, null, n.id, d.id, x.id, 0);
    }

    /** An ultimatum was refused or ran out: the AI declares if it still may (its casus belli may have run out meanwhile). */
    static News enforce(final WorldState state, final Content content, final Demand x, final Nation from, final Nation to, final long day,
                        final Settings s, final Diplomacy.Hostility hostility)
    {
        final Declaration dec = declare(state, content, from, to, x.casusBelli, x.goal, day, s, hostility);
        return dec.war() == null ? null : new News(Kind.DECLARED, dec.war(), from.id, to.id, (x.casusBelli == null ? "none" : x.casusBelli) + "|"
            + x.goal, 0, dec.broken());
    }

    /** The player meets the ultimatum: the term is applied as after a lost war, a truce starts, the grievance is spent. */
    public static News meetDemand(final WorldState state, final Content content, final Demand x, final long day, final Settings s)
    {
        final Nation from = state.nation(x.from);
        final Nation to = state.nation(x.to);
        state.demands.remove(x);
        if (from == null || to == null)
        {
            return null;
        }
        applyTerm(state, content, x.term, from, to, day, s.ledgerCap());
        state.relationOrCreate(from.id, to.id).truceUntil = day + s.truceDays();
        if (x.casusBelli != null)
        {
            spend(state, from.id, to.id, x.casusBelli);
        }
        Factions.record(from, day, FactionEvent.ULTIMATUM, to.name, x.term);
        Factions.record(to, day, FactionEvent.ULTIMATUM, from.name, x.term);
        state.log(new LedgerEntry(day, from.id, to.id, "colonynations.ledger.news.ultimatum_accepted", List.of(Ledger.nation(from.id),
            Ledger.nation(to.id))), s.ledgerCap());
        return new News(Kind.DEMAND_MET, null, from.id, to.id, x.term, 0);
    }

    /** The player refuses: the AI declares at once if it may. */
    public static List<News> refuseDemand(final WorldState state, final Content content, final Demand x, final long day, final Settings s,
                                          final Diplomacy.Hostility hostility)
    {
        final List<News> out = new ArrayList<>();
        final Nation from = state.nation(x.from);
        final Nation to = state.nation(x.to);
        state.demands.remove(x);
        if (from == null || to == null)
        {
            return out;
        }
        out.add(new News(Kind.DEMAND_REFUSED, null, from.id, to.id, x.term, 0));
        final News war = enforce(state, content, x, from, to, day, s, hostility);
        if (war != null)
        {
            out.add(war);
        }
        return out;
    }

    /** The colony an AI raids: the player's real colony nearest the AI's capital, in its dimension. */
    /** Part 3 (overhaul design 11.4): the player's real colony nearest {@code ai}'s capital that is not an outpost (outposts follow Fates). */
    static Settlement campTarget(final WorldState state, final Nation player, final Nation ai)
    {
        final Settlement home = state.settlement(ai.capital);
        if (home == null)
        {
            return null;
        }
        return Factions.holdings(state, player).stream()
            .filter(x -> x.state == SettlementState.REAL && x.colonyId >= 0 && home.dimension.equals(x.dimension)
                && !com.aexm.colonynations.outpost.Outposts.isOutpost(x))
            .min(Comparator.comparingDouble((Settlement x) -> Math.hypot(x.x - home.x, x.z - home.z)).thenComparing(x -> x.id)).orElse(null);
    }

    static Settlement raidTarget(final WorldState state, final Nation player, final Nation ai)
    {
        final Settlement home = state.settlement(ai.capital);
        if (home == null)
        {
            return null;
        }
        return Factions.holdings(state, player).stream().filter(x -> x.state == SettlementState.REAL && x.colonyId >= 0 && home.dimension.equals(x.dimension))
            .min(Comparator.comparingDouble((Settlement x) -> Math.hypot(x.x - home.x, x.z - home.z)).thenComparing(x -> x.id)).orElse(null);
    }

    /**
     * Design 19.3: a raid on a player's colony. MineColonies runs it when the raider can launch one (its outcome comes
     * later, {@link #raidEnded}); otherwise it is resolved like a siege that cannot take the colony: the colony holds with
     * 1.25 x its own strength + half the rest of its side; won +8 for the raider, lost -5 and 5 % casualties at the
     * raider's largest simulated town. The player's colony never loses anyone to an abstract raid.
     */
    static News raid(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final Nation ai, final Nation player,
                     final Settlement colony, final long day, final SplittableRandom rng, final Raider raider)
    {
        w.raids++;
        if (raider.launch(w, ai, player, colony))
        {
            w.raidSettlement = colony.id;
            w.raidColonyId = colony.colonyId;
            w.raidDimension = colony.dimension;
            w.raidDay = day;
            w.raidKilled = 0;
            w.raidLost = 0;
            log(w, day, "raid_started", colony.id, 0);
            return new News(Kind.RAID_STARTED, w, a.id, d.id, colony.id, 0);
        }
        final double sAi = side(state, content, ai, ai == a ? w.attackerAllies : w.defenderAllies);
        final double sPl = side(state, content, player, player == a ? w.attackerAllies : w.defenderAllies);
        final double local = power(colony) * factor(content, player);
        final double held = SIEGE_DEFENCE * local + REINFORCE_SHARE * Math.max(0, sPl - local);
        final boolean won = rng.nextDouble() < chance(sAi * climate(state, content, ai, colony), held);
        if (!won)
        {
            final int lost = casualties(state, ai, largest(state, ai), LOSER_CASUALTIES);
            if (ai == a)
            {
                w.casualtiesAttacker += lost;
            }
            else
            {
                w.casualtiesDefender += lost;
            }
            Captives.take(state, content, w, player, ai, lost, day);
        }
        final double delta = (won ? RAID_WON : RAID_LOST) * (ai == a ? 1 : -1);
        w.score = clampScore(w.score + delta);
        log(w, day, won ? "raid_won" : "raid_lost", colony.id, delta);
        return new News(Kind.RAID, w, a.id, d.id, colony.id + "|" + (won ? "won" : "lost"), delta);
    }

    /**
     * A raid MineColonies ran for {@code w} is over: the raider scores 4 per citizen lost - 1 per raider killed, from -10
     * to +15; each citizen lost adds 0.2 to the player's war weariness.
     */
    public static News raidEnded(final WorldState state, final War w, final long day)
    {
        final Nation a = state.nation(w.attacker);
        final Nation d = state.nation(w.defender);
        final String where = w.raidSettlement;
        final int lost = w.raidLost;
        final int killed = w.raidKilled;
        w.clearRaid();
        if (a == null || d == null || where == null || !w.running())
        {
            return null;
        }
        final Nation ai = a.isAi() ? a : d;
        final Nation player = ai == a ? d : a;
        if (player.gov != null)
        {
            player.gov.warWeariness = MathUtil.round2(Math.min(100, player.gov.warWeariness + WEARINESS_PER_CASUALTY * lost));
        }
        final double forAi = MathUtil.clamp(RAID_PER_CITIZEN * lost - RAID_PER_RAIDER * killed, RAID_MIN, RAID_MAX);
        final double delta = ai == a ? forAi : -forAi;
        w.score = clampScore(w.score + delta);
        if (player == a)
        {
            w.casualtiesAttacker += lost;
        }
        else
        {
            w.casualtiesDefender += lost;
        }
        log(w, day, "raid_ended", where + "|" + lost + "|" + killed, delta);
        return new News(Kind.RAID_ENDED, w, a.id, d.id, where + "|" + lost + "|" + killed, MathUtil.round2(delta));
    }

    /**
     * Design 19.4: caravans of a player's faction at war. One already on its way to the enemy is seized; one whose road
     * (a straight line from the player's colony to the town) passes within {@code interdictRadius} blocks of an enemy
     * settlement is intercepted with chance 0.5 x the enemy's P against the player. An intercepted caravan is lost
     * (reported on its arrival day) and the interceptor gains 3 war score. Each caravan is rolled once per war it meets.
     */
    static List<News> interdict(final WorldState state, final Content content, final long day, final Settings s, final SplittableRandom rng)
    {
        final List<News> out = new ArrayList<>();
        for (final com.aexm.colonynations.trade.Caravan c : state.caravans)
        {
            if (c.lost || c.interdictionChecked || c.playerNation == null)
            {
                continue;
            }
            final Nation p = state.nation(c.playerNation);
            final List<War> wars = p == null ? List.of() : wars(state, p.id);
            if (wars.isEmpty())
            {
                continue;
            }
            c.interdictionChecked = true;
            final Settlement home = com.aexm.colonynations.nation.PlayerNations.find(state, c.dimension == null ? "minecraft:overworld" : c.dimension,
                c.colonyId);
            final Settlement town = state.settlement(c.town);
            for (final War w : wars)
            {
                final Nation e = state.nation(w.enemyOf(p.id));
                if (e == null || !e.isAi())
                {
                    continue;
                }
                final boolean seized = e.id.equals(c.nation);
                if (!seized && (home == null || town == null || !contested(state, e, home, town, s.interdictRadius())))
                {
                    continue;
                }
                final double pe = chance(side(state, content, e, w.attacker.equals(e.id) ? w.attackerAllies : w.defenderAllies),
                    side(state, content, p, w.attacker.equals(p.id) ? w.attackerAllies : w.defenderAllies));
                if (seized || rng.nextDouble() < INTERDICT_SHARE * pe)
                {
                    c.lost = true;
                    c.interceptedBy = e.id;
                    final double delta = INTERCEPT_SCORE * (w.attacker.equals(e.id) ? 1 : -1);
                    w.score = clampScore(w.score + delta);
                    log(w, day, "intercepted", c.id, delta);
                    out.add(new News(Kind.INTERCEPTED, w, e.id, p.id, c.id, delta));
                    break;
                }
            }
        }
        return out;
    }

    /** Does the straight road from {@code home} to {@code town} pass within {@code radius} blocks of one of {@code e}'s settlements? */
    static boolean contested(final WorldState state, final Nation e, final Settlement home, final Settlement town, final double radius)
    {
        for (final Settlement x : Factions.holdings(state, e))
        {
            if (home.dimension.equals(x.dimension) && segmentDistance(x.x, x.z, home.x, home.z, town.x, town.z) <= radius)
            {
                return true;
            }
        }
        return false;
    }

    /** Distance from point (px, pz) to the segment (ax, az)-(bx, bz). */
    static double segmentDistance(final double px, final double pz, final double ax, final double az, final double bx, final double bz)
    {
        final double dx = bx - ax;
        final double dz = bz - az;
        final double len = dx * dx + dz * dz;
        final double t = len <= 0 ? 0 : MathUtil.clamp(((px - ax) * dx + (pz - az) * dz) / len, 0, 1);
        return Math.hypot(px - (ax + t * dx), pz - (az + t * dz));
    }

    /** Does {@code n} want this war over (weariness 30 or more, or War Support below 30)? */
    static boolean wantsOut(final Nation n)
    {
        final double wear = n.gov == null ? 0 : n.gov.warWeariness;
        final double ws = n.gov == null ? 50 : n.gov.warSupport;
        return wear >= WANTS_OUT_WEARINESS || ws < WANTS_OUT_SUPPORT;
    }

    /** Talks in a war with a player's faction: the AI's terms (it is ahead) or its offer to give in (it is behind) wait for the player. */
    static News playerTalks(final Content content, final War w, final Nation ahead, final Nation behind, final String term, final long day,
                            final Settings s)
    {
        if (!ahead.isAi() && !behind.isAi())
        {
            return null; // two players negotiate themselves
        }
        final boolean white = WHITE_PEACE.equals(term);
        final Nation ai = ahead.isAi() ? ahead : behind;
        if (white ? !wantsOut(ai) : !ahead.isAi() && acceptanceFor(content, w, behind, ahead.id, term) < 0)
        {
            return null;
        }
        w.offerTerm = term;
        w.offerWinner = white ? null : ahead.id;
        w.offerFrom = ai.id;
        w.offerUntil = day + Math.max(1, s.battleInterval() - 1);
        log(w, day, "offer", term, 0);
        return new News(Kind.OFFERED, w, ai.id, w.enemyOf(ai.id), term, 0);
    }

    /**
     * The loser's acceptance of {@code term} in {@code winner}'s favour (Phase 5 generalises 18.6):
     * score from the winner's side + 0.5 x the loser's weariness + 0.5 x (50 - its War Support) - cost(term).
     */
    public static double acceptanceFor(final Content content, final War w, final Nation loser, final String winner, final String term)
    {
        final PeaceTermDef def = content.peaceTerms.get(term);
        final double wear = loser.gov == null ? 0 : loser.gov.warWeariness;
        final double ws = loser.gov == null ? 50 : loser.gov.warSupport;
        return MathUtil.round2(w.scoreFor(winner) + ACCEPT_WEARINESS * wear + ACCEPT_SUPPORT * (50 - ws) - (def == null ? 0 : def.cost));
    }

    /**
     * Does an AI faction accept a player's proposal? A white peace when it wants out or is not 15 ahead; a term in its
     * own favour always; a term it pays when {@link #acceptanceFor} is 0 or more.
     */
    public static boolean aiAccepts(final Content content, final War w, final Nation ai, final String term, final String winner)
    {
        if (winner == null)
        {
            return wantsOut(ai) || w.scoreFor(ai.id) < WHITE_PEACE_BAND;
        }
        return winner.equals(ai.id) || acceptanceFor(content, w, ai, winner, term) >= 0;
    }

    /** A war a player's Sovereign may declare: casus belli (null = none) and goal. */
    public record Option(String casusBelli, String goal)
    {
    }

    /**
     * The War Room's declarations for {@code own} against {@code target} (design 19.6): every casus belli it holds with
     * each goal it justifies, then the goals that need none, as far as {@link #check} allows; at most {@code max}.
     */
    public static List<Option> declarable(final WorldState state, final Content content, final Nation own, final Nation target, final long day,
                                          final Settings s, final int max)
    {
        final List<Option> out = new ArrayList<>();
        final java.util.Set<String> held = new java.util.LinkedHashSet<>();
        for (final Grievance g : grievances(state, own.id, target.id, day))
        {
            held.add(g.casusBelli);
        }
        for (final String cb : held)
        {
            final CasusBelliDef c = content.casusBelli.get(cb);
            for (final String goal : c == null ? List.<String>of() : goalsFor(content, cb))
            {
                if (out.size() < max && check(state, content, own, target, cb, goal, day, s, null) == null)
                {
                    out.add(new Option(cb, goal));
                }
            }
        }
        for (final String goal : goalsFor(content, null))
        {
            if (out.size() < max && check(state, content, own, target, null, goal, day, s, null) == null)
            {
                out.add(new Option(null, goal));
            }
        }
        return out;
    }

    /** Peace terms a player may propose (available ones in the data). */
    public static List<String> proposable(final Content content)
    {
        final List<String> out = new ArrayList<>();
        for (final String t : List.of(WHITE_PEACE, HUMILIATION, "tribute", REPARATIONS, com.aexm.colonynations.diplomacy.Subordination.VASSAL,
            RELEASE_VASSAL))
        {
            final PeaceTermDef def = content.peaceTerms.get(t);
            if (def != null && def.available)
            {
                out.add(t);
            }
        }
        return out;
    }

    /**
     * A peace proposal from {@code from} (Phase 5, design 19.5): {@code winner} is who gains by {@code term} (null for a
     * white peace). An AI answers at once; another player's faction gets an offer to answer.
     */
    public static Proposal propose(final WorldState state, final Content content, final War w, final Nation from, final String term, final String winner,
                                   final long day, final Settings s)
    {
        if (!w.running() || !w.involves(from.id) || !proposable(content).contains(term) || WHITE_PEACE.equals(term) != (winner == null)
            || winner != null && !w.involves(winner))
        {
            return new Proposal("invalid", false, null);
        }
        final Nation other = state.nation(w.enemyOf(from.id));
        if (other == null)
        {
            return new Proposal("invalid", false, null);
        }
        if (!other.isAi())
        {
            w.offerTerm = term;
            w.offerWinner = winner;
            w.offerFrom = from.id;
            w.offerUntil = day + Math.max(1, s.battleInterval());
            return new Proposal(null, true, null);
        }
        if (!aiAccepts(content, w, other, term, winner))
        {
            return new Proposal("refused", false, null);
        }
        return new Proposal(null, false, makePeace(state, content, w, term, winner == null ? null : state.nation(winner), day, s));
    }

    /** {@code by} accepts the offer waiting on {@code w}; null when there is none for them. */
    public static News acceptOffer(final WorldState state, final Content content, final War w, final Nation by, final long day, final Settings s)
    {
        if (!w.running() || !w.hasOffer(day) || !w.involves(by.id) || by.id.equals(w.offerFrom))
        {
            return null;
        }
        final String winner = w.offerWinner;
        return makePeace(state, content, w, w.offerTerm, winner == null ? null : state.nation(winner), day, s);
    }

    /** {@code by} turns the offer down; the war goes on. */
    public static News refuseOffer(final War w, final Nation by, final long day)
    {
        if (!w.running() || !w.hasOffer(day) || !w.involves(by.id) || by.id.equals(w.offerFrom))
        {
            return null;
        }
        final String term = w.offerTerm;
        final String from = w.offerFrom;
        w.clearOffer();
        log(w, day, "offer_refused", term, 0);
        return new News(Kind.OFFER_REFUSED, w, by.id, from, term, 0);
    }

    private static void spend(final WorldState state, final String holder, final String target, final String cb)
    {
        state.grievances.removeIf(g -> g.holder.equals(holder) && g.target.equals(target) && g.casusBelli.equals(cb));
    }

    static double clampScore(final double v)
    {
        return MathUtil.round2(MathUtil.clamp(v, -100, 100));
    }

    public static void log(final War w, final long day, final String kind, final String detail, final double delta)
    {
        w.log.add(day + " " + kind + " " + detail + " " + String.format(Locale.ROOT, "%+.2f", delta));
        while (w.log.size() > LOG_CAP)
        {
            w.log.remove(0);
        }
    }
}
