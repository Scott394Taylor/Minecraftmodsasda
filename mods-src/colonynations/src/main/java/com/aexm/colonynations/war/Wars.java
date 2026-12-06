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
    public static final String AT_WAR_REASON = "colonynations.modifier.at_war";
    public static final String WAR_REASON = "colonynations.modifier.war";
    public static final String AGGRESSION_REASON = "colonynations.modifier.aggression";
    public static final String ALLY_REASON = "colonynations.modifier.war_on_ally";
    public static final String WHITE_PEACE = "white_peace";
    public static final String HUMILIATION = "humiliation";
    public static final String REPARATIONS = "reparations";
    /** Goals a war without a casus belli may be fought for (design 18.2). */
    public static final List<String> NO_CB_GOALS = List.of("tribute", HUMILIATION);

    /** Server config section {@code war}. */
    public record Settings(boolean enabled, int truceDays, double declareThreshold, int maxWarDays, int maxActiveWars, int warDistance,
                           int battleInterval, int ledgerCap)
    {
        public static Settings defaults()
        {
            return new Settings(true, 60, 8, 120, 4, 4000, 5, 50);
        }
    }

    public enum Kind
    {
        DECLARED,
        ULTIMATUM_ACCEPTED,
        BATTLE,
        SIEGE_WON,
        SIEGE_LOST,
        LIBERATED,
        PEACE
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
                       double warSupport, double aggression, double gap, double weariness, double penalties, double score)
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
        return (0.5 + MathUtil.clamp(stability, 0, 100) / 200.0) * Ministries.e(n.gov, Council.MARSHAL) * Math.max(0.1, 1 + guard);
    }

    /** {@code n}'s own strength: its settlements that no enemy occupies. */
    public static double strength(final WorldState state, final Content content, final Nation n)
    {
        double total = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (!occupied(state, s.id))
            {
                total += power(s);
            }
        }
        return total * factor(content, n);
    }

    public static boolean occupied(final WorldState state, final String settlementId)
    {
        for (final War w : state.wars)
        {
            if (w.running() && w.occupied.contains(settlementId))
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
                total += ALLY_SHARE * strength(state, content, o);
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
        if (!attacker.isAi() || !defender.isAi())
        {
            return "player";
        }
        if (atWar(state, attacker.id, defender.id))
        {
            return "at_war";
        }
        if (truce(state, attacker.id, defender.id, day))
        {
            return "truce";
        }
        final WarGoalDef g = goal == null ? null : content.warGoals.get(goal);
        final CasusBelliDef c = cb == null ? null : content.casusBelli.get(cb);
        if (g == null || !g.available || (cb == null ? !NO_CB_GOALS.contains(goal) : c == null || !c.goals.contains(goal)
            || !hasCasusBelli(state, attacker.id, defender.id, cb, day)))
        {
            return "goal";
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
        final double v = g == null ? 0 : g.value;
        final double score = v * p * j * (ws / 100.0) * agg - gap - wear - pen;
        return new Plan(a.id, d.id, cb, goal, v, j, MathUtil.round2(p), ws, agg, MathUtil.round2(gap), wear, pen, MathUtil.round2(score));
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
            final List<String> goals = cb == null ? NO_CB_GOALS : content.casusBelli.containsKey(cb) ? content.casusBelli.get(cb).goals : List.of();
            for (final String goal : goals)
            {
                final WarGoalDef g = content.warGoals.get(goal);
                if (g == null || !g.available)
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
        final List<News> out = new ArrayList<>();
        state.grievances.removeIf(g -> g.until < day || state.nation(g.holder) == null || state.nation(g.target) == null);
        state.wars.removeIf(w -> !w.running() && day - w.endDay > KEEP_ENDED_DAYS);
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
            w.score = clampScore(w.score + OCCUPATION_PER_DAY * w.occupied.size());
            final long age = day - w.startDay;
            if (age > 0 && age % s.battleInterval() == 0)
            {
                out.add(engage(state, content, w, a, d, day, rng));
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
     * An AI faction's war review: its best plan against each rival (Unfriendly or Hostile, capitals in the same
     * dimension within {@code warDistance}); the best one with D at the threshold goes ahead, first as an ultimatum.
     */
    public static News review(final WorldState state, final Content content, final Nation n, final long day, final Settings s,
                              final Diplomacy.Hostility hostility)
    {
        final Settlement home = state.settlement(n.capital);
        if (home == null)
        {
            return null;
        }
        Plan best = null;
        for (final Relation r : state.relations.values())
        {
            if (!r.a.equals(n.id) && !r.b.equals(n.id) || Relations.standing(r, day).ordinal() > Standing.UNFRIENDLY.ordinal())
            {
                continue;
            }
            final Nation d = state.nation(r.other(n.id));
            final Settlement there = d == null ? null : state.settlement(d.capital);
            if (there == null || !d.isAi() || d.ended() || !home.dimension.equals(there.dimension)
                || Math.hypot(home.x - there.x, home.z - there.z) > s.warDistance())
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
        final String term = g == null ? WHITE_PEACE : g.term;
        applyTerm(state, content, term, a, d);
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

    /** One engagement (design 18.5): a siege when the attacker is ahead and a defender settlement is free, else a battle. */
    static News engage(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final long day,
                       final SplittableRandom rng)
    {
        final double sa = side(state, content, a, w.attackerAllies);
        final double sd = side(state, content, d, w.defenderAllies);
        final double p = chance(sa, sd);
        final double u = rng.nextDouble();
        final Settlement target = p >= 0.5 ? siegeTarget(state, content, d) : null;
        if (target != null)
        {
            w.sieges++;
            final double local = power(target) * factor(content, d);
            final double held = SIEGE_DEFENCE * local + REINFORCE_SHARE * Math.max(0, sd - local);
            final double ps = chance(sa * climate(state, content, a, target), held);
            if (u < ps)
            {
                w.occupied.add(target.id);
                final double delta = target.id.equals(d.capital) ? CAPITAL_WON : SIEGE_WON;
                w.score = clampScore(w.score + delta);
                w.casualtiesDefender += casualties(state, d, target, LOSER_CASUALTIES);
                log(w, day, "siege_won", target.id, delta);
                return new News(Kind.SIEGE_WON, w, a.id, d.id, target.id, delta);
            }
            w.score = clampScore(w.score + SIEGE_LOST);
            w.casualtiesAttacker += casualties(state, a, largest(state, a), LOSER_CASUALTIES);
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
        w.score = clampScore(w.score + delta);
        log(w, day, "battle", winner.id, delta);
        return new News(Kind.BATTLE, w, a.id, d.id, winner.id, MathUtil.round2(delta));
    }

    /** The defender's settlement a siege goes for: the weakest free one, the capital last. */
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

    static Settlement largest(final WorldState state, final Nation n)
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

    /** The loser's acceptance: |score| + 0.5 x weariness + 0.5 x (50 - War Support) - cost(term); it accepts at 0 or more. */
    public static double acceptance(final Content content, final War w, final Nation loser, final String term)
    {
        final PeaceTermDef def = content.peaceTerms.get(term);
        final double wear = loser.gov == null ? 0 : loser.gov.warWeariness;
        final double ws = loser.gov == null ? 50 : loser.gov.warSupport;
        return MathUtil.round2(Math.abs(w.score) + ACCEPT_WEARINESS * wear + ACCEPT_SUPPORT * (50 - ws) - (def == null ? 0 : def.cost));
    }

    /** Peace talks: the side ahead (the attacker at 0) offers terms; a white peace only when it wants out itself. */
    static News talks(final WorldState state, final Content content, final War w, final Nation a, final Nation d, final long day, final Settings s)
    {
        final Nation ahead = w.score >= 0 ? a : d;
        final Nation behind = ahead == a ? d : a;
        final String term = terms(content, w);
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
        final Nation a = state.nation(w.attacker);
        final Nation d = state.nation(w.defender);
        final Relation r = state.relationOrCreate(w.attacker, w.defender);
        r.modifiers.removeIf(m -> AT_WAR_REASON.equals(m.reason));
        Relations.addModifier(r, new OpinionModifier(WAR_REASON, WAR_OPINION, day, day + MODIFIER_DAYS, OpinionModifier.Mode.DECAY));
        r.truceUntil = day + s.truceDays();
        if (winner != null && a != null && d != null)
        {
            final Nation loser = winner == a ? d : a;
            applyTerm(state, content, term, winner, loser);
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
        w.occupied.clear();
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
    public static void applyTerm(final WorldState state, final Content content, final String term, final Nation winner, final Nation loser)
    {
        final PeaceTermDef def = content.peaceTerms.get(term);
        if (def == null || !def.available || winner == null || loser == null)
        {
            return;
        }
        final double share = def.effect("treasuryShare");
        if (share > 0)
        {
            for (final var e : List.copyOf(loser.treasury.entrySet()))
            {
                final double moved = MathUtil.round2(Math.max(0, e.getValue()) * share);
                if (moved > 0)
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
    }

    private static void spend(final WorldState state, final String holder, final String target, final String cb)
    {
        state.grievances.removeIf(g -> g.holder.equals(holder) && g.target.equals(target) && g.casusBelli.equals(cb));
    }

    static double clampScore(final double v)
    {
        return MathUtil.round2(MathUtil.clamp(v, -100, 100));
    }

    private static void log(final War w, final long day, final String kind, final String detail, final double delta)
    {
        w.log.add(day + " " + kind + " " + detail + " " + String.format(Locale.ROOT, "%+.2f", delta));
        while (w.log.size() > LOG_CAP)
        {
            w.log.remove(0);
        }
    }
}
