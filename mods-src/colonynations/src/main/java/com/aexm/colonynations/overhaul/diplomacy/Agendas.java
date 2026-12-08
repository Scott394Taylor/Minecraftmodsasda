package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.AgendaDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.perception.Perception;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Leader agendas (spec 10 section 6.2; docs/overhaul/design.md 8.2 and 8.9), Phase 5 part 2. Pure.
 * <ul>
 *   <li>Public agenda: the agenda ({@code agendas/}, kind public) of the AI faction's primary goal (02). 02's goals
 *       data already weighs each goal by government, so the agenda
 *       follows them; the conditions themselves are this project's game rules.</li>
 *   <li>Hidden agenda: drawn once per leader from the pool (kind hidden) with weight 1 + the leader's traits' weights,
 *       from the leader's seed (a new leader draws again). Game mechanics, no historical claim. Known to a faction at an
 *       embassy or better ({@link Visibility}), and passed on to its allies by gossip.</li>
 *   <li>Effect: per agenda and faction, the leader's opinion moves {@value #STEP} a day toward liking when more of the
 *       agenda's likes than dislikes hold, toward disliking when more dislikes hold, and fades {@value #STEP} a day
 *       toward 0 otherwise, within +-{@value #CAP} (one opinion modifier per agenda and leader on the pair's relation,
 *       reason {@link #MODIFIER} + agenda id + "|" + the leader's faction id).</li>
 * </ul>
 * Only AI factions have agendas (a player judges for themselves). With the rule off every agenda modifier is taken away.
 */
public final class Agendas
{
    /** Reason prefix of an agenda's opinion modifier: {@code MODIFIER + agendaId + "|" + holderId}. */
    public static final String MODIFIER = "colonynations.overhaul.agenda.modifier.";
    public static final double STEP = 0.5;
    public static final double CAP = 15;
    /** "near": a settlement of the other within this many blocks of one of the leader's (32 chunks, as promises). */
    public static final int NEAR_BLOCKS = 512;
    /** "stronger"/"weaker": Balance of Power (04) at least this many points apart. */
    public static final double POWER_GAP = 10;
    /** "richer": wealth at least this many times the leader's faction's and at least {@link #RICHER_MIN}. */
    public static final double RICHER_FACTOR = 1.5;
    public static final double RICHER_MIN = 50;
    /** "many_treaties": at least this many treaties in force with anyone. */
    public static final int MANY_TREATIES = 3;
    /** "trade_partner": 01's trade volume between them (halving every 15 days) at least this. */
    public static final double TRADE_VOLUME = 1;
    public static final double RELIABLE_AT = 60;
    public static final double UNRELIABLE_BELOW = 40;

    public static final String TREATY = "treaty:";
    public static final String EMBARGO = "embargo";
    public static final String TRADE_PARTNER = "trade_partner";
    public static final String GIFT = "gift";
    public static final String AT_WAR = "at_war";
    public static final String SHARED_ENEMY = "shared_enemy";
    public static final String STRONGER = "stronger";
    public static final String WEAKER = "weaker";
    public static final String RICHER = "richer";
    public static final String LARGER = "larger";
    public static final String NEAR = "near";
    public static final String SAME_FAITH = "same_faith";
    public static final String OTHER_FAITH = "other_faith";
    public static final String MISSIONARIES = "missionaries";
    public static final String RELIABLE = "reliable";
    public static final String UNRELIABLE = "unreliable";
    public static final String MANY = "many_treaties";
    public static final String DELEGATION = "delegation";
    public static final String EMBASSY = "embassy";
    /** Every condition but {@link #TREATY}{@code <type>} (the validator and the tests read this list). */
    public static final List<String> CONDITIONS = List.of(EMBARGO, TRADE_PARTNER, GIFT, AT_WAR, SHARED_ENEMY, STRONGER, WEAKER, RICHER,
        LARGER, NEAR, SAME_FAITH, OTHER_FAITH, MISSIONARIES, RELIABLE, UNRELIABLE, MANY, DELEGATION, EMBASSY);

    private static final String SALT = "hidden_agenda";

    private Agendas()
    {
    }

    /** One condition of an agenda and whether it holds now ({@code like} false: a dislike). */
    public record Check(String condition, boolean like, boolean holds)
    {
    }

    /** The AI leader's public agenda: its primary goal's, or null (a player's faction, no goal, no such agenda). */
    public static AgendaDef publicOf(final Content content, final Nation n)
    {
        if (n == null || !n.isAi() || n.ended() || n.goal == null)
        {
            return null;
        }
        for (final AgendaDef a : content.agendas.values())
        {
            if (!a.hidden() && n.goal.equals(a.goal))
            {
                return a;
            }
        }
        return null;
    }

    /** The AI leader's hidden agenda, drawn from its seed and weighted by its traits, or null. */
    public static AgendaDef hiddenOf(final Content content, final Nation n)
    {
        if (n == null || !n.isAi() || n.ended())
        {
            return null;
        }
        final Map<String, Double> weights = new LinkedHashMap<>();
        for (final AgendaDef a : content.agendas.values())
        {
            if (!a.hidden())
            {
                continue;
            }
            double w = 1;
            if (n.gov != null)
            {
                for (final String t : n.gov.leaderTraits)
                {
                    w += a.traits.getOrDefault(t, 0.0);
                }
            }
            weights.put(a.id, w);
        }
        final String id = Rng.weighted(Rng.forKey(n.leaderSeed, 0, 0, SALT), weights);
        return id == null ? null : content.agendas.get(id);
    }

    /** The leader's agendas: public first, then hidden (each only if it has one). */
    public static List<AgendaDef> of(final Content content, final Nation n)
    {
        final List<AgendaDef> out = new ArrayList<>(2);
        final AgendaDef p = publicOf(content, n);
        if (p != null)
        {
            out.add(p);
        }
        final AgendaDef h = hiddenOf(content, n);
        if (h != null)
        {
            out.add(h);
        }
        return out;
    }

    /**
     * {@code observer} knows {@code target}'s hidden agenda: its own, at an embassy or better (or with visibility off),
     * or told by an ally (gossip) or an earlier embassy while the same leader rules.
     */
    public static boolean knows(final WorldState state, final String observer, final String target, final long day)
    {
        if (observer == null || target == null)
        {
            return false;
        }
        if (observer.equals(target) || Visibility.shows(state, observer, target, day, Visibility.EMBASSY))
        {
            return true;
        }
        final Nation t = state.nation(target);
        final Long seed = state.overhaul.diplomacy.revealed.get(observer + ">" + target);
        return t != null && seed != null && seed == t.leaderSeed;
    }

    /** Whether {@code condition} holds for leader {@code holder} looking at {@code target} today. */
    public static boolean holds(final WorldState state, final Content content, final String condition, final Nation holder,
                                final Nation target, final long day)
    {
        if (condition == null || holder == null || target == null || holder.id.equals(target.id))
        {
            return false;
        }
        if (condition.startsWith(TREATY))
        {
            return Treaties.covers(state, content, holder.id, target.id, condition.substring(TREATY.length()), day);
        }
        final Relation r = state.relation(holder.id, target.id);
        return switch (condition)
        {
            case EMBARGO -> r != null && (r.embargo || r.embargoUntil > day);
            case TRADE_PARTNER -> r != null && r.tradeVolume >= TRADE_VOLUME;
            case GIFT -> r != null && r.modifiers.stream().anyMatch(m -> Diplomacy.GIFT_REASON.equals(m.reason) && m.valueAt(day) > 0);
            case AT_WAR -> Wars.atWar(state, target.id);
            case SHARED_ENEMY -> sharedEnemy(state, holder.id, target.id);
            case STRONGER -> power(state, target.id) - power(state, holder.id) >= POWER_GAP && known(state, holder.id, target.id);
            case WEAKER -> power(state, holder.id) - power(state, target.id) >= POWER_GAP && known(state, holder.id, target.id);
            case RICHER -> Treasury.wealth(state, target, day) >= Math.max(RICHER_MIN, RICHER_FACTOR * Treasury.wealth(state, holder, day));
            case LARGER -> standing(state, target) > standing(state, holder);
            case NEAR -> near(state, holder, target);
            case SAME_FAITH -> faith(state, holder.id) != null && faith(state, holder.id).equals(faith(state, target.id));
            case OTHER_FAITH -> faith(state, holder.id) != null && faith(state, target.id) != null
                && !faith(state, holder.id).equals(faith(state, target.id));
            // a religious ally's missionaries are welcome (Phase 5 part 3b, design 8.12)
            case MISSIONARIES -> missionaries(state, holder.id, target.id, day)
                && Alliances.level(state, holder.id, target.id, Alliances.Type.RELIGIOUS, day) == 0;
            case RELIABLE -> DiplomacyRules.settings.reliability() && Reliability.of(state, target.id) >= RELIABLE_AT;
            case UNRELIABLE -> DiplomacyRules.settings.reliability() && Reliability.of(state, target.id) < UNRELIABLE_BELOW;
            case MANY -> treaties(state, target.id, day) >= MANY_TREATIES;
            case DELEGATION -> Visibility.settings.visibility() && Visibility.level(state, holder.id, target.id, day) >= Visibility.DELEGATION;
            case EMBASSY -> Visibility.settings.visibility() && Visibility.level(state, holder.id, target.id, day) >= Visibility.EMBASSY;
            default -> false;
        };
    }

    /** Every condition of {@code a}, likes first, and whether it holds. */
    public static List<Check> checks(final WorldState state, final Content content, final AgendaDef a, final Nation holder, final Nation target,
                                     final long day)
    {
        final List<Check> out = new ArrayList<>();
        for (final String c : a.likes)
        {
            out.add(new Check(c, true, holds(state, content, c, holder, target, day)));
        }
        for (final String c : a.dislikes)
        {
            out.add(new Check(c, false, holds(state, content, c, holder, target, day)));
        }
        return out;
    }

    /** +1 when more likes than dislikes hold, -1 when more dislikes, else 0. */
    public static int sign(final WorldState state, final Content content, final AgendaDef a, final Nation holder, final Nation target,
                           final long day)
    {
        int n = 0;
        for (final Check c : checks(state, content, a, holder, target, day))
        {
            if (c.holds())
            {
                n += c.like() ? 1 : -1;
            }
        }
        return Integer.signum(n);
    }

    /** The modifier reason of {@code holder}'s agenda {@code agendaId}. */
    public static String reason(final String agendaId, final String holder)
    {
        return MODIFIER + agendaId + "|" + holder;
    }

    /** The current value of {@code holder}'s agenda opinion toward the other side of {@code r} (0 if none). */
    public static double value(final Relation r, final String agendaId, final String holder)
    {
        if (r == null)
        {
            return 0;
        }
        final String key = reason(agendaId, holder);
        for (final OpinionModifier m : r.modifiers)
        {
            if (key.equals(m.reason))
            {
                return m.amount;
            }
        }
        return 0;
    }

    /**
     * The day's agenda drift, {@code steps} days of it (catch-up), on every relation between two standing factions:
     * each AI side's agendas move their modifier; modifiers of agendas a leader no longer has (a new leader, a new goal)
     * are taken away. Returns the number of agenda modifiers now on relations.
     */
    public static int day(final WorldState state, final Content content, final long day, final long steps)
    {
        if (!Visibility.settings.agendas())
        {
            clear(state);
            return 0;
        }
        int count = 0;
        for (final Relation r : state.relations.values())
        {
            final Nation a = Grievances.alive(state, r.a);
            final Nation b = Grievances.alive(state, r.b);
            final Set<String> wanted = new java.util.HashSet<>();
            if (a != null && b != null)
            {
                count += drift(state, content, r, a, b, day, steps, wanted);
                count += drift(state, content, r, b, a, day, steps, wanted);
            }
            r.modifiers.removeIf(m -> m.reason != null && m.reason.startsWith(MODIFIER) && !wanted.contains(m.reason));
        }
        return count;
    }

    private static int drift(final WorldState state, final Content content, final Relation r, final Nation holder, final Nation target,
                             final long day, final long steps, final Set<String> wanted)
    {
        int count = 0;
        for (final AgendaDef a : of(content, holder))
        {
            final String key = reason(a.id, holder.id);
            final int sign = sign(state, content, a, holder, target, day);
            OpinionModifier m = null;
            for (final OpinionModifier o : r.modifiers)
            {
                if (key.equals(o.reason))
                {
                    m = o;
                    break;
                }
            }
            if (m == null)
            {
                if (sign == 0)
                {
                    continue;
                }
                m = new OpinionModifier(key, 0, day, -1, OpinionModifier.Mode.FIXED);
                r.modifiers.add(m);
            }
            for (long i = 0; i < Math.max(1, steps); i++)
            {
                m.amount = sign != 0 ? MathUtil.clamp(m.amount + STEP * sign, -CAP, CAP)
                    : Math.signum(m.amount) * Math.max(0, Math.abs(m.amount) - STEP);
            }
            m.amount = MathUtil.round2(m.amount);
            if (m.amount == 0 && sign == 0)
            {
                r.modifiers.remove(m);
                continue;
            }
            wanted.add(key);
            count++;
        }
        return count;
    }

    /** Takes every agenda modifier away (agendas switched off). */
    public static void clear(final WorldState state)
    {
        for (final Relation r : state.relations.values())
        {
            r.modifiers.removeIf(m -> m.reason != null && m.reason.startsWith(MODIFIER));
        }
    }

    /**
     * Gossip (design 8.1): first every faction at an embassy or better with an AI faction remembers that leader's hidden
     * agenda; then each faction that knows one passes it to each of its allies (04's {@link Perception#ALLIED} treaties)
     * that does not, with chance {@code chance} a day per ally and agenda (a fixed draw per overhaul day, ally and
     * target). Memories of a leader who no longer rules are forgotten. Returns the number passed on today.
     */
    public static int gossip(final WorldState state, final Content content, final long overhaulDay, final long cnDay, final double chance)
    {
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        rec.revealed.entrySet().removeIf(e -> {
            final String[] p = e.getKey().split(">", 2);
            final Nation t = p.length < 2 ? null : Grievances.alive(state, p[1]);
            return t == null || Grievances.alive(state, p[0]) == null || e.getValue() == null || e.getValue() != t.leaderSeed;
        });
        for (final Relation r : state.relations.values())
        {
            final Nation a = Grievances.alive(state, r.a);
            final Nation b = Grievances.alive(state, r.b);
            if (a != null && b != null && Visibility.level(state, a.id, b.id, cnDay) >= Visibility.EMBASSY)
            {
                remember(rec, a, b);
                remember(rec, b, a);
            }
        }
        int told = 0;
        for (final Map.Entry<String, Long> e : List.copyOf(rec.revealed.entrySet()))
        {
            final String[] p = e.getKey().split(">", 2);
            final Nation target = state.nation(p[1]);
            for (final Relation r : state.relations.values())
            {
                if (!r.a.equals(p[0]) && !r.b.equals(p[0]))
                {
                    continue;
                }
                final String ally = r.other(p[0]);
                if (ally.equals(target.id) || Grievances.alive(state, ally) == null || knows(state, ally, target.id, cnDay)
                    || !Perception.allied(Treaties.between(state, p[0], ally, cnDay)))
                {
                    continue;
                }
                final long h = Rng.hash(overhaulDay, ally.hashCode(), target.id.hashCode(), "gossip");
                if ((h >>> 11) * 0x1.0p-53 < chance)
                {
                    rec.revealed.put(ally + ">" + target.id, target.leaderSeed);
                    told++;
                }
            }
        }
        return told;
    }

    /** {@code observer} now knows {@code target}'s hidden agenda (an AI leader's), while that leader rules. */
    static void remember(final DiplomacyRecord rec, final Nation observer, final Nation target)
    {
        if (target.isAi())
        {
            rec.revealed.put(observer.id + ">" + target.id, target.leaderSeed);
        }
    }

    // ------------------------------------------------------------------------------------------------ conditions

    private static boolean sharedEnemy(final WorldState state, final String holder, final String target)
    {
        for (final War w : state.wars)
        {
            if (!w.running() || !w.involves(target))
            {
                continue;
            }
            final String enemy = w.enemyOf(target);
            if (!enemy.equals(holder) && Wars.atWar(state, holder, enemy))
            {
                return true;
            }
        }
        return false;
    }

    private static double power(final WorldState state, final String id)
    {
        final PowerRecord p = state.power.get(id);
        return p == null || p.day < 0 ? Double.NaN : p.bop;
    }

    private static boolean known(final WorldState state, final String a, final String b)
    {
        return !Double.isNaN(power(state, a)) && !Double.isNaN(power(state, b));
    }

    private static int standing(final WorldState state, final Nation n)
    {
        int count = 0;
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s != null && s.state != SettlementState.RUIN)
            {
                count++;
            }
        }
        return count;
    }

    private static boolean near(final WorldState state, final Nation holder, final Nation target)
    {
        final long max = (long) NEAR_BLOCKS * NEAR_BLOCKS;
        for (final String hid : holder.settlements)
        {
            final Settlement h = state.settlement(hid);
            if (h == null || h.state == SettlementState.RUIN)
            {
                continue;
            }
            for (final String tid : target.settlements)
            {
                final Settlement t = state.settlement(tid);
                if (t == null || t.state == SettlementState.RUIN || !java.util.Objects.equals(h.dimension, t.dimension))
                {
                    continue;
                }
                final long dx = h.x - t.x;
                final long dz = h.z - t.z;
                if (dx * dx + dz * dz <= max)
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static String faith(final WorldState state, final String id)
    {
        final ReligionRecord.State st = state.religion == null ? null : state.religion.state(id);
        return st == null ? null : st.religion;
    }

    private static boolean missionaries(final WorldState state, final String holder, final String target, final long day)
    {
        if (state.religion == null)
        {
            return false;
        }
        for (final ReligionRecord.Mission m : state.religion.missions)
        {
            if (target.equals(m.faction) && m.start <= day && day < m.end)
            {
                final Settlement s = state.settlement(m.target);
                if (s != null && holder.equals(s.nation))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static int treaties(final WorldState state, final String id, final long day)
    {
        int n = 0;
        for (final Treaty t : state.treaties)
        {
            if (t.involves(id) && Treaties.running(t, day))
            {
                n++;
            }
        }
        return n;
    }
}
