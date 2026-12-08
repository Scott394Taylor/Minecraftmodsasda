package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.data.AgendaDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CrisisDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Subordination;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.War;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Spec 10 section 6.7, Phase 6 part 4 (docs/overhaul/design.md 10.1 and 10.3): Coalition Crises. Pure.
 * <ul>
 *   <li><b>Triggers</b> (data {@code crises/}, one type per trigger), checked once a day as conditions; a condition that
 *       was not there the day before starts a crisis: an enemy holds a faction's capital in a running war (08's
 *       {@code CapitalRecord.takenCapital}); a holy city (a settlement with 08's Great Temple core building) held by an
 *       enemy in a running war, or by another faction than its builder; a runaway power (04, D-P40: R &gt;= 0.5 in the
 *       eyes of at least half the AI factions that know it, and at least 2 of them). A razed settlement starts one at
 *       once ({@link #razed}, called by Phase 7).</li>
 *   <li>At most one running crisis per target and {@link Settings#maxCrises} in the world.</li>
 *   <li><b>Joining</b>: each AI faction F that knows the target T scores
 *       J = 0.5 Threat(F &lt;- T) + 0.3 G(F &lt;- T) / 100 - 0.3 opinion(F, T) / 100 + 0.2 agendaFit - 0.4 [bound to T];
 *       J &gt;= 0.25 and not bound: the coalition; J &lt;= -0.25 and bound (allied with or a client of T): T's side. The
 *       victim is in the coalition at once. A player faction chooses on the Ledger's crisis page ({@link #choose}).
 *       Members join a running war against T on the enemy's side as allies (and supporters on T's).</li>
 *   <li><b>Resolution</b>: the coalition wins when its goal is met (free the settlement, take one of T's settlements, or
 *       that or a peace won against T) or T ends; T wins when the days run out or the coalition is gone.</li>
 *   <li><b>Rewards</b> (design 10.1): each winner +Influence, +opinion with each other winner for 100 days, +Reliability;
 *       each loser -Influence and -opinion with every winner; a losing T gets grievance {@code crisis_lost} from each
 *       winner.</li>
 * </ul>
 */
public final class Crises
{
    /** {@code overhaul.crises.enabled} and {@code maxCrises}. */
    public record Settings(boolean enabled, int maxCrises)
    {
        public static Settings off()
        {
            return new Settings(false, 0);
        }

        public static Settings defaults()
        {
            return new Settings(true, 2);
        }
    }

    public static final double JOIN_AT = 0.25;
    public static final double W_THREAT = 0.5;
    public static final double W_GRIEVANCE = 0.3;
    public static final double W_OPINION = 0.3;
    public static final double W_AGENDA = 0.2;
    public static final double W_BOUND = 0.4;
    /** D-P40: a runaway factor from this in an observer's eyes. */
    public static final double RUNAWAY_AT = 0.5;
    /** At least this many AI factions must know a runaway power. */
    public static final int RUNAWAY_OBSERVERS = 2;
    /** Resolved crises kept for the Ledger. */
    public static final int HISTORY = 10;
    public static final String WON = "colonynations.overhaul.crisis.modifier.won";
    public static final String LOST = "colonynations.overhaul.crisis.modifier.lost";

    public static volatile Settings settings = Settings.off();

    /** Why a player faction's choice was refused (lang {@code colonynations.overhaul.crisis.verdict.*}). */
    public enum Verdict
    {
        OK, OFF, UNKNOWN, INVOLVED, NOT_BOUND, CHOSEN;

        public String key()
        {
            return "colonynations.overhaul.crisis.verdict." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** A crisis started ({@code resolved} false) or resolved. */
    public record News(String crisis, boolean resolved)
    {
    }

    /** What one day did. */
    public record Day(List<String> started, List<String> resolved)
    {
        public static final Day NONE = new Day(List.of(), List.of());
    }

    private Crises()
    {
    }

    // ------------------------------------------------------------------------------------------------ queries

    /** The crisis type of {@code trigger} (one per trigger), or null. */
    public static CrisisDef type(final Content content, final String trigger)
    {
        for (final CrisisDef d : content.crises.values())
        {
            if (d.valid() && d.trigger.equals(trigger))
            {
                return d;
            }
        }
        return null;
    }

    public static Crisis get(final WorldState state, final String id)
    {
        for (final Crisis c : state.overhaul.diplomacy.crises)
        {
            if (c.id.equals(id))
            {
                return c;
            }
        }
        return null;
    }

    public static List<Crisis> running(final WorldState state)
    {
        final List<Crisis> out = new ArrayList<>();
        for (final Crisis c : state.overhaul.diplomacy.crises)
        {
            if (c.running())
            {
                out.add(c);
            }
        }
        return out;
    }

    /** The running crisis against {@code target}, or null. */
    public static Crisis against(final WorldState state, final String target)
    {
        for (final Crisis c : state.overhaul.diplomacy.crises)
        {
            if (c.running() && c.target.equals(target))
            {
                return c;
            }
        }
        return null;
    }

    /** The joining score of design 10.1 (rounded to 2 places). */
    public static double score(final double threat, final double grievance, final double opinion, final double agendaFit, final boolean bound)
    {
        return MathUtil.round2(W_THREAT * threat + W_GRIEVANCE * grievance / 100 - W_OPINION * opinion / 100 + W_AGENDA * agendaFit
            - (bound ? W_BOUND : 0));
    }

    /** J of faction {@code f} toward target {@code t} for crisis type {@code def}. */
    public static double score(final WorldState state, final Content content, final CrisisDef def, final Nation f, final String t, final long day)
    {
        final ThreatRecord tr = state.threats.get(ThreatRecord.key(f.id, t));
        final Relation r = state.relation(f.id, t);
        return score(tr == null ? 0 : MathUtil.clamp(tr.threat, 0, 1), Grievances.value(state, f.id, t), r == null ? 0 : Relations.opinion(r, day),
            fits(content, def, f) ? 1 : 0, bound(state, f.id, t, day));
    }

    /** agendaFit: one of {@code f}'s agendas (public or hidden) is named by the crisis type. */
    public static boolean fits(final Content content, final CrisisDef def, final Nation f)
    {
        for (final AgendaDef a : Agendas.of(content, f))
        {
            if (a != null && def.agendas.contains(a.id))
            {
                return true;
            }
        }
        return false;
    }

    /** {@code f} is allied with {@code t} or a client of it (a vassal treaty with {@code t} its lord). */
    public static boolean bound(final WorldState state, final String f, final String t, final long day)
    {
        if (Alliances.allied(state, f, t, day))
        {
            return true;
        }
        final Treaty v = Subordination.vassalTreaty(state, f, t, day);
        return v != null && t.equals(v.lord);
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * One day (Colony Nations day {@code day}): new trigger conditions start crises, running ones are resolved. Nothing
     * while switched off (running crises wait).
     */
    public static Day day(final WorldState state, final Content content, final long day)
    {
        if (!settings.enabled())
        {
            return Day.NONE;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final List<String> started = new ArrayList<>();
        final Set<String> now = conditions(state, content, day);
        for (final String key : now)
        {
            if (rec.crisisWatch.contains(key))
            {
                continue;
            }
            final String[] p = key.split("\\|", -1);
            final Crisis c = start(state, content, p[0], p[3], p[2].isEmpty() ? null : p[2], p[1].isEmpty() ? null : p[1], day);
            if (c != null)
            {
                started.add(c.id);
            }
        }
        rec.crisisWatch = new ArrayList<>(now);
        final List<String> resolved = new ArrayList<>();
        for (final Crisis c : List.copyOf(rec.crises))
        {
            if (c.running() && resolve(state, content, c, day))
            {
                resolved.add(c.id);
            }
        }
        prune(rec);
        return new Day(started, resolved);
    }

    /**
     * Today's trigger conditions as "trigger|settlement|victim|target" (settlement and victim empty for a runaway power).
     */
    public static Set<String> conditions(final WorldState state, final Content content, final long day)
    {
        final Set<String> out = new LinkedHashSet<>();
        for (final java.util.Map.Entry<String, CapitalRecord> e : state.capitals.entrySet())
        {
            final CapitalRecord r = e.getValue();
            final Nation victim = state.nation(e.getKey());
            if (r == null || victim == null || victim.ended())
            {
                continue;
            }
            // 08's capital taken by an enemy in a running war
            final Settlement cap = r.takenCapital == null ? null : state.settlement(r.takenCapital);
            final String occupier = cap == null || !victim.id.equals(cap.nation) ? null : Capitals.occupier(state, cap);
            if (occupier != null)
            {
                out.add("capital|" + cap.id + "|" + victim.id + "|" + occupier);
            }
            // a holy city: 08's Great Temple core building, held by an enemy or by another faction than its builder
            for (final CapitalRecord.Core core : r.core)
            {
                if (core == null || !CoreHuts.GREAT_TEMPLE.equals(core.type) || core.level <= 0)
                {
                    continue;
                }
                final Settlement s = state.settlement(core.settlement);
                if (s == null || s.nation == null)
                {
                    continue;
                }
                final String holder = victim.id.equals(s.nation) ? Capitals.occupier(state, s) : s.nation;
                if (holder != null && !holder.equals(victim.id) && state.nation(holder) != null)
                {
                    out.add("holy_city|" + s.id + "|" + victim.id + "|" + holder);
                }
            }
        }
        // 04's runaway power (D-P40)
        for (final Nation t : state.nations.values())
        {
            if (t.ended() || t.minor)
            {
                continue;
            }
            int known = 0;
            int marks = 0;
            for (final Nation f : state.nations.values())
            {
                if (f == t || f.ended() || !f.isAi() || state.relation(f.id, t.id) == null)
                {
                    continue;
                }
                known++;
                final StrategyRecord sr = state.strategies.get(StrategyRecord.key(f.id, t.id));
                if (sr != null && sr.runaway >= RUNAWAY_AT)
                {
                    marks++;
                }
            }
            if (known >= RUNAWAY_OBSERVERS && marks > 0 && 2 * marks >= known)
            {
                out.add("runaway|||" + t.id);
            }
        }
        return out;
    }

    /** Phase 7's raze calls this: {@code razer} razed {@code settlement} of {@code victim}. Returns the crisis, or null. */
    public static Crisis razed(final WorldState state, final Content content, final String razer, final String victim, final String settlement,
                               final long day)
    {
        return settings.enabled() ? start(state, content, "raze", razer, victim, settlement, day) : null;
    }

    /**
     * Starts a crisis of trigger {@code trigger} against {@code target}; null when refused (switched off, no such type, the
     * target gone, a crisis against it running, or {@link Settings#maxCrises} running).
     */
    public static Crisis start(final WorldState state, final Content content, final String trigger, final String target, final String victim,
                               final String settlement, final long day)
    {
        final CrisisDef def = type(content, trigger);
        final Nation t = target == null ? null : state.nation(target);
        if (!settings.enabled() || def == null || t == null || t.ended() || against(state, target) != null
            || running(state).size() >= settings.maxCrises())
        {
            return null;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final Crisis c = new Crisis();
        c.id = "crisis" + (++rec.crisisSeq);
        c.type = def.id;
        c.target = target;
        c.victim = victim;
        c.settlement = settlement;
        c.startDay = day;
        c.endDay = day + def.days;
        c.holdings.addAll(t.settlements);
        final Nation v = victim == null ? null : state.nation(victim);
        if (v != null && !v.ended() && !v.id.equals(target))
        {
            c.coalition.add(v.id);
            if (!v.isAi())
            {
                c.chosen.put(v.id, Crisis.COALITION);
            }
        }
        for (final Nation f : state.nations.values())
        {
            if (f == t || f.ended() || !f.isAi() || c.coalition.contains(f.id) || state.relation(f.id, target) == null)
            {
                continue;
            }
            final double j = score(state, content, def, f, target, day);
            final boolean b = bound(state, f.id, target, day);
            if (j >= JOIN_AT && !b)
            {
                c.coalition.add(f.id);
            }
            else if (j <= -JOIN_AT && b)
            {
                c.supporters.add(f.id);
            }
        }
        rec.crises.add(c);
        joinWars(state, c, day);
        rec.crisisNews.add(new News(c.id, false));
        return c;
    }

    /**
     * Coalition members join each running war against the target on its enemy's side as allies, supporters on the
     * target's; nobody who already fights in it.
     */
    static void joinWars(final WorldState state, final Crisis c, final long day)
    {
        for (final War w : state.wars)
        {
            if (!w.running() || !w.involves(c.target))
            {
                continue;
            }
            final String enemy = w.enemyOf(c.target);
            if (!c.coalition.contains(enemy))
            {
                continue;
            }
            final List<String> theirs = enemy.equals(w.attacker) ? w.attackerAllies : w.defenderAllies;
            final List<String> ours = enemy.equals(w.attacker) ? w.defenderAllies : w.attackerAllies;
            for (final String m : c.coalition)
            {
                if (!w.involves(m) && !theirs.contains(m) && !ours.contains(m) && !bound(state, m, c.target, day))
                {
                    theirs.add(m);
                }
            }
            for (final String m : c.supporters)
            {
                if (!w.involves(m) && !theirs.contains(m) && !ours.contains(m))
                {
                    ours.add(m);
                }
            }
        }
    }

    /** Whether the coalition's goal is met today. */
    public static boolean goalMet(final WorldState state, final Content content, final Crisis c)
    {
        final CrisisDef def = content.crises.get(c.type);
        final String goal = def == null ? "take" : def.goal;
        if ("free".equals(goal))
        {
            final Settlement s = c.settlement == null ? null : state.settlement(c.settlement);
            return s != null && !c.target.equals(s.nation) && !c.target.equals(Capitals.occupier(state, s));
        }
        if (took(state, c))
        {
            return true;
        }
        if ("take_or_peace".equals(goal))
        {
            for (final War w : state.wars)
            {
                if (!w.running() && w.endDay >= c.startDay && w.involves(c.target) && w.winner != null && !w.winner.equals(c.target)
                    && c.coalition.contains(w.winner) && w.involves(w.winner))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** A coalition member holds (owns or occupies) one of the settlements the target had at the start. */
    static boolean took(final WorldState state, final Crisis c)
    {
        for (final String id : c.holdings)
        {
            final Settlement s = state.settlement(id);
            if (s == null || s.nation == null)
            {
                continue;
            }
            if (!c.target.equals(s.nation) && c.coalition.contains(s.nation))
            {
                return true;
            }
            final String occupier = Capitals.occupier(state, s);
            if (occupier != null && c.coalition.contains(occupier))
            {
                return true;
            }
        }
        return false;
    }

    /** Resolves {@code c} when it is decided today; true when it was. */
    static boolean resolve(final WorldState state, final Content content, final Crisis c, final long day)
    {
        c.coalition.removeIf(id -> state.nation(id) == null || state.nation(id).ended());
        c.supporters.removeIf(id -> state.nation(id) == null || state.nation(id).ended());
        final Nation t = state.nation(c.target);
        final String winner;
        if (t == null || t.ended() || goalMet(state, content, c))
        {
            winner = Crisis.COALITION;
        }
        else if (day >= c.endDay || c.coalition.isEmpty())
        {
            winner = Crisis.TARGET;
        }
        else
        {
            return false;
        }
        c.winner = winner;
        c.resolvedDay = day;
        reward(state, content, c, day);
        state.overhaul.diplomacy.crisisNews.add(new News(c.id, true));
        return true;
    }

    /** The factions on the winning side ({@code c.winner}). */
    public static List<String> winners(final Crisis c)
    {
        if (Crisis.COALITION.equals(c.winner))
        {
            return List.copyOf(c.coalition);
        }
        final List<String> out = new ArrayList<>();
        out.add(c.target);
        out.addAll(c.supporters);
        return out;
    }

    /** The factions on the losing side. */
    public static List<String> losers(final Crisis c)
    {
        if (Crisis.TARGET.equals(c.winner))
        {
            return List.copyOf(c.coalition);
        }
        final List<String> out = new ArrayList<>();
        out.add(c.target);
        out.addAll(c.supporters);
        return out;
    }

    /** Design 10.1's rewards and penalties. */
    static void reward(final WorldState state, final Content content, final Crisis c, final long day)
    {
        final CrisisDef def = content.crises.get(c.type);
        if (def == null)
        {
            return;
        }
        final List<String> won = winners(c);
        final List<String> lost = losers(c);
        final long until = day + def.opinionDays;
        for (final String w : won)
        {
            final Nation n = state.nation(w);
            if (n == null || n.ended())
            {
                continue;
            }
            influence(n, def.winInfluence);
            Reliability.change(state, w, def.winReliability);
            for (final String o : won)
            {
                if (w.compareTo(o) < 0)
                {
                    modifier(state, w, o, WON, def.winOpinion, day, until);
                }
            }
        }
        for (final String l : lost)
        {
            final Nation n = state.nation(l);
            if (n == null || n.ended())
            {
                continue;
            }
            influence(n, -def.loseInfluence);
            for (final String w : won)
            {
                modifier(state, l, w, LOST, def.loseOpinion, day, until);
            }
        }
        if (Crisis.COALITION.equals(c.winner) && state.nation(c.target) != null)
        {
            for (final String w : won)
            {
                Grievances.add(state, content, w, c.target, Grievances.CRISIS_LOST, false, day);
            }
        }
    }

    private static void influence(final Nation n, final double delta)
    {
        if (n.gov != null && delta != 0)
        {
            n.gov.influence = MathUtil.round2(MathUtil.clamp(n.gov.influence + delta, 0, GovStats.INFLUENCE_CAP));
        }
    }

    /** An opinion modifier on the relation between {@code a} and {@code b}, when they have met. */
    private static void modifier(final WorldState state, final String a, final String b, final String reason, final double amount, final long day,
                                 final long until)
    {
        final Relation r = a.equals(b) ? null : state.relation(a, b);
        if (r != null && amount != 0)
        {
            Relations.addModifier(r, new OpinionModifier(reason, amount, day, until, OpinionModifier.Mode.FIXED));
        }
    }

    /** Keeps every running crisis and the last {@link #HISTORY} resolved ones. */
    static void prune(final DiplomacyRecord rec)
    {
        int resolved = 0;
        for (int i = rec.crises.size() - 1; i >= 0; i--)
        {
            final Crisis c = rec.crises.get(i);
            if (!c.running() && ++resolved > HISTORY)
            {
                rec.crises.remove(i);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ a player's side

    /** Whether player faction {@code faction} may take {@code side} in crisis {@code id}. */
    public static Verdict check(final WorldState state, final String faction, final String id, final String side, final long day)
    {
        if (!settings.enabled())
        {
            return Verdict.OFF;
        }
        final Crisis c = get(state, id);
        if (c == null || !c.running() || faction == null || state.nation(faction) == null)
        {
            return Verdict.UNKNOWN;
        }
        if (faction.equals(c.target) || faction.equals(c.victim))
        {
            return Verdict.INVOLVED;
        }
        if (c.chosen.containsKey(faction) || c.coalition.contains(faction) || c.supporters.contains(faction))
        {
            return Verdict.CHOSEN;
        }
        if (Crisis.TARGET.equals(side) && !bound(state, faction, c.target, day))
        {
            return Verdict.NOT_BOUND;
        }
        return Verdict.OK;
    }

    /** A player faction takes a side ({@link Crisis#COALITION}, {@link Crisis#TARGET} or {@link Crisis#NONE}); final. */
    public static Verdict choose(final WorldState state, final String faction, final String id, final String side, final long day)
    {
        final String s = Crisis.COALITION.equals(side) || Crisis.TARGET.equals(side) ? side : Crisis.NONE;
        final Verdict v = check(state, faction, id, s, day);
        if (v != Verdict.OK)
        {
            return v;
        }
        final Crisis c = get(state, id);
        c.chosen.put(faction, s);
        if (Crisis.COALITION.equals(s))
        {
            c.coalition.add(faction);
        }
        else if (Crisis.TARGET.equals(s))
        {
            c.supporters.add(faction);
        }
        joinWars(state, c, day);
        return Verdict.OK;
    }
}
