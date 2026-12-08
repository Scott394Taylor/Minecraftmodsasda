package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.LeaderTraitDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Ministries drive the simulation (spec 01 sections 3.1 and 3.2, Phase 3; docs/government/design.md section 16). Pure.
 * <p>
 * <b>Seat effectiveness E</b> (section 6: {@code E = 0.5 + (2p + s) / 297}) now changes outcomes. An AI minister's
 * skills are rolled from the government seed and the minister's name (each 15 to 75), so the same minister always has
 * the same E; a Wise leader adds 0.1 to every seat (its {@code seatBonus}). A player's E comes from the citizen on the
 * seat; an open seat left vacant counts 0.5. A seat the Town Hall has not opened yet counts 1 (no effect).
 * <pre>
 *   always    production + 0.10 (E_steward - 1)   build + 0.20 (E_works - 1)        (simulated towns)
 *             morale + 4 (E_spiritual - 1)         Legitimacy target + 4 (E_spiritual - 1)
 *             War Support target + 6 (E_marshal - 1)   Influence + 0.3 (E_envoy - 1) a day
 *             AI proposal chance x (0.5 + 0.5 E_envoy)
 * </pre>
 * <b>The council</b> (AI factions, every {@link #COUNCIL_INTERVAL} days): each open ministry reports its need (0..1)
 * and the leader picks the plan with the best score:
 * <pre>
 *   score = need x government weight x leader weight x E - cost       (0 when need < 0.1: nothing pressing)
 *   government weight : from the faction's goals (steward: sqrt(food x production needs); works: sqrt(housing x
 *                       prestige needs); marshal: sqrt(defense need x raid action); envoy: propose_trade action;
 *                       spiritual: sqrt(faith x prestige factors)), so the government enters through the goals'
 *                       sourced weights and no new historical claim is made
 *   leader weight     : product of the leader traits' "ministries" entries (game design)
 *   cost              : {@link #FOCUS_COST} of the ministry x the steward's need (plans that cost food are worse
 *                       when stores are short)
 * </pre>
 * Ties go to the plan the leader's traits favour more, then to the ministries' order. The chosen ministry is the
 * council's focus until the next council, with these effects (times that ministry's E):
 * steward production +0.10 and food use -0.05; works build +0.25; marshal War Support target +8 and town defense
 * +0.5 a day; envoy Influence +0.3 a day and proposal chance x (1 + E); spiritual morale +6, Legitimacy target +4 and
 * food use +0.05 (feasts). All numbers are game balance.
 */
public final class Ministries
{
    public static final int SKILL_MIN = 15;
    public static final int SKILL_MAX = 75;
    public static final int COUNCIL_INTERVAL = 10;
    public static final double LOW_MORALE = 60;
    public static final double LOW_LEGITIMACY = 50;
    /** A need below this is not pressing: the ministry's plan scores 0. */
    public static final double MIN_NEED = 0.1;
    public static final Map<String, Double> FOCUS_COST = Map.of(Council.STEWARD, 0.0, Council.WORKS, 0.3, Council.MARSHAL, 0.3, Council.ENVOY,
        0.1, Council.SPIRITUAL, 0.4);
    /** Server config {@code government.ministries} (set by the server each tick): when false, E and the council have no effect. */
    public static volatile boolean active = true;
    private static final long SKILL_SALT = 0x5EA7L;

    /** What a ministry needs (0..1) and why: famine, food, housing, threat, treaties, morale, legitimacy. */
    public record Need(String ministry, double value, String reason)
    {
    }

    /** A ministry's plan as the leader scores it. */
    public record Plan(String ministry, Need need, double govWeight, double leaderWeight, double e, double cost, double score)
    {
    }

    private Ministries()
    {
    }

    // ------------------------------------------------------------------------------------------------ E

    /** An AI minister's E (see class comment); 1 for a ministry its capital's Town Hall has not opened. */
    public static double aiEffectiveness(final Content content, final Nation n, final String ministry, final int townHall)
    {
        final GovState st = n.gov;
        if (st == null || !Council.open(ministry, townHall))
        {
            return 1.0;
        }
        final String name = st.council.get(ministry);
        if (name == null)
        {
            return Council.VACANT;
        }
        // Phase 7 part 3c (design section 27): offices filled by lot get any citizen, the able and the unable alike.
        final int[] skills = Institutions.has(content, n, Institutions.SORTITION)
            ? aiSkills(st.seed, ministry, name, Institutions.MIN_SKILL_BY_LOT, Institutions.MAX_SKILL_BY_LOT)
            : aiSkills(st.seed, ministry, name);
        return MathUtil.clamp(Council.effectiveness(skills[0], skills[1]) + seatBonus(content, st), 0.5, 1.5);
    }

    /** The primary and secondary skill (15..75) of an AI minister. */
    public static int[] aiSkills(final long seed, final String ministry, final String name)
    {
        return aiSkills(seed, ministry, name, SKILL_MIN, SKILL_MAX);
    }

    /** The same two skills drawn from {@code min..max} (sortition: 5..95). */
    public static int[] aiSkills(final long seed, final String ministry, final String name, final int min, final int max)
    {
        final SplittableRandom r = new SplittableRandom(Rng.mix(seed ^ ministry.hashCode() * 0x9E3779B97F4A7C15L ^ name.hashCode() ^ SKILL_SALT));
        return new int[] {min + r.nextInt(max - min + 1), min + r.nextInt(max - min + 1)};
    }

    /** Sum of the leader traits' seatBonus (Wise: +0.1). */
    public static double seatBonus(final Content content, final GovState st)
    {
        double b = 0;
        for (final String t : st.leaderTraits)
        {
            final LeaderTraitDef d = content.leaderTraits.get(t);
            b += d == null ? 0 : d.effect("seatBonus");
        }
        return b;
    }

    /** Writes every ministry's E for an AI faction into its state. */
    public static void updateAi(final Content content, final Nation n, final int townHall)
    {
        if (n.gov == null)
        {
            return;
        }
        for (final String m : Council.MINISTRIES)
        {
            n.gov.effectiveness.put(m, MathUtil.round2(aiEffectiveness(content, n, m, townHall)));
        }
    }

    /** Writes a player faction's E: the seat holder's, 0.5 for an open vacant seat, 1 for a closed one. */
    public static void updatePlayer(final Nation n, final Delegation.Context ctx)
    {
        if (n.gov == null || ctx.townHall() < 0)
        {
            return;
        }
        for (final String m : Council.MINISTRIES)
        {
            final double e = !Council.open(m, ctx.townHall()) ? 1.0
                : ctx.staffed().contains(m) ? ctx.effectiveness().getOrDefault(m, 1.0) : Council.VACANT;
            n.gov.effectiveness.put(m, MathUtil.round2(MathUtil.clamp(e, 0.5, 1.5)));
        }
    }

    /** The stored E of a ministry; 1 (no effect) before the first update. */
    public static double e(final GovState st, final String ministry)
    {
        return st == null ? 1.0 : st.effectiveness.getOrDefault(ministry, 1.0)
            // Capitals Phase 5 (docs/capitals/design.md 7.3): the Monastery and School's and the Observatory's council bonus.
            + (st.capital == null ? 0 : st.capital.getOrDefault("council", 0.0));
    }

    // ------------------------------------------------------------------------------------------------ needs

    public static Need need(final WorldState state, final Content content, final Nation n, final String ministry, final long day)
    {
        final List<Settlement> towns = Factions.holdings(state, n);
        return switch (ministry)
        {
            case Council.STEWARD -> {
                double food = 0;
                int famine = 0;
                for (final Settlement s : towns)
                {
                    food += s.need(Resource.FOOD);
                    famine += s.famineDays > 0 ? 1 : 0;
                }
                final double famineShare = towns.isEmpty() ? 0 : famine / (double) towns.size();
                final double meanFood = towns.isEmpty() ? 0 : food / towns.size();
                yield famineShare > 0 && famineShare >= meanFood ? new Need(ministry, famineShare, "famine") : new Need(ministry, meanFood, "food");
            }
            case Council.WORKS -> {
                int crowded = 0;
                for (final Settlement s : towns)
                {
                    crowded += s.population >= Economy.housing(s, content) ? 1 : 0;
                }
                yield new Need(ministry, towns.isEmpty() ? 0 : crowded / (double) towns.size(), "housing");
            }
            case Council.MARSHAL -> {
                final double own = Math.max(1, FactionDirectory.strength(state, n));
                double threat = 0;
                for (final Relation r : state.relations.values())
                {
                    if (!r.a.equals(n.id) && !r.b.equals(n.id))
                    {
                        continue;
                    }
                    final Nation other = state.nation(r.other(n.id));
                    if (other == null || other.ended() || Relations.standing(r, day).ordinal() > Standing.UNFRIENDLY.ordinal())
                    {
                        continue;
                    }
                    threat = Math.max(threat, MathUtil.clamp(FactionDirectory.strength(state, other) / own - 0.5, 0, 1));
                }
                // Government Phase 4: a faction at war needs its Marshal above all.
                yield com.aexm.colonynations.war.Wars.atWar(state, n.id) ? new Need(ministry, 1.0, "war") : new Need(ministry, threat, "threat");
            }
            case Council.ENVOY -> {
                int partners = 0;
                int without = 0;
                for (final Relation r : state.relations.values())
                {
                    if (!r.a.equals(n.id) && !r.b.equals(n.id))
                    {
                        continue;
                    }
                    final Nation other = state.nation(r.other(n.id));
                    if (other == null || other.ended())
                    {
                        continue;
                    }
                    partners++;
                    boolean any = false;
                    for (final Treaty t : state.treaties)
                    {
                        if (t.between(n.id, other.id))
                        {
                            any = true;
                            break;
                        }
                    }
                    without += any ? 0 : 1;
                }
                yield new Need(ministry, partners == 0 ? 0 : without / (double) partners, "treaties");
            }
            default -> {
                double morale = 0;
                for (final Settlement s : towns)
                {
                    morale += s.morale;
                }
                final double mean = towns.isEmpty() ? LOW_MORALE : morale / towns.size();
                final double m = MathUtil.clamp((LOW_MORALE - mean) / 40, 0, 1);
                final double l = n.gov == null ? 0 : MathUtil.clamp((LOW_LEGITIMACY - n.gov.legitimacy) / LOW_LEGITIMACY, 0, 1);
                yield m >= l ? new Need(ministry, m, "morale") : new Need(ministry, l, "legitimacy");
            }
        };
    }

    // ------------------------------------------------------------------------------------------------ weights

    /** The government's weight on a ministry, through the faction's goals (see class comment). */
    public static double govWeight(final Content content, final Nation n, final String ministry)
    {
        final Map<String, Double> needs = Goals.needWeights(content, n);
        return switch (ministry)
        {
            case Council.STEWARD -> Math.sqrt(needs.getOrDefault("food", 1.0) * needs.getOrDefault("production", 1.0));
            case Council.WORKS -> Math.sqrt(needs.getOrDefault("housing", 1.0) * needs.getOrDefault("prestige", 1.0));
            case Council.MARSHAL -> Math.sqrt(needs.getOrDefault("defense", 1.0) * Goals.action(content, n, "raid"));
            case Council.ENVOY -> Goals.action(content, n, "propose_trade");
            default -> Math.sqrt(Goals.factor(content, n, "faith") * Goals.factor(content, n, "prestige"));
        };
    }

    /** Product of the leader traits' weights for a ministry. */
    public static double leaderWeight(final Content content, final GovState st, final String ministry)
    {
        double w = 1;
        if (st != null)
        {
            for (final String t : st.leaderTraits)
            {
                final LeaderTraitDef d = content.leaderTraits.get(t);
                w *= d == null ? 1.0 : d.ministries.getOrDefault(ministry, 1.0);
            }
        }
        return w;
    }

    // ------------------------------------------------------------------------------------------------ council

    /** Every open ministry's plan, in the ministries' order. */
    public static List<Plan> plans(final WorldState state, final Content content, final Nation n, final int townHall, final long day)
    {
        final List<Plan> out = new ArrayList<>();
        final double stewardNeed = need(state, content, n, Council.STEWARD, day).value();
        for (final String m : Council.MINISTRIES)
        {
            if (!Council.open(m, townHall))
            {
                continue;
            }
            final Need need = need(state, content, n, m, day);
            final double gw = govWeight(content, n, m);
            final double lw = leaderWeight(content, n.gov, m);
            final double e = aiEffectiveness(content, n, m, townHall);
            final double cost = FOCUS_COST.getOrDefault(m, 0.0) * stewardNeed;
            out.add(new Plan(m, need, gw, lw, e, cost, need.value() < MIN_NEED ? 0 : need.value() * gw * lw * e - cost));
        }
        return out;
    }

    /** The plan the leader picks: best score; ties to the higher leader weight, then the ministries' order. Null if none scores above 0. */
    public static Plan arbitrate(final List<Plan> plans)
    {
        Plan best = null;
        for (final Plan p : plans)
        {
            if (p.score() <= 0)
            {
                continue;
            }
            if (best == null || p.score() > best.score() + 1e-9 || (Math.abs(p.score() - best.score()) <= 1e-9 && p.leaderWeight() > best.leaderWeight()))
            {
                best = p;
            }
        }
        return best;
    }

    /** Due every {@link #COUNCIL_INTERVAL} days, staggered by faction id and 5 days apart from the policy review. */
    public static boolean councilDay(final Nation n, final long day)
    {
        return Math.floorMod(day + 5 + (n.id == null ? 0 : n.id.hashCode()), COUNCIL_INTERVAL) == 0;
    }

    /** An AI faction's council: picks the focus and records it in the faction history when it changes. */
    public static Plan council(final WorldState state, final Content content, final Nation n, final long day, final int townHall)
    {
        final GovState st = n.gov;
        if (st == null || n.government == null)
        {
            return null;
        }
        final Plan p = arbitrate(plans(state, content, n, townHall, day));
        final String before = st.focus;
        final String beforeReason = st.focusReason;
        st.focus = p == null ? null : p.ministry();
        st.focusReason = p == null ? null : p.need().reason();
        st.focusNeed = p == null ? 0 : MathUtil.round2(p.need().value());
        st.focusDay = day;
        if (p != null && (!p.ministry().equals(before) || !p.need().reason().equals(beforeReason)) && !lastRecorded(n, p))
        {
            Factions.record(n, day, FactionEvent.COUNCIL, p.ministry(), p.need().reason());
        }
        return p;
    }

    /** True when the faction's last recorded council focus is already this plan (a pause with no focus is not news). */
    private static boolean lastRecorded(final Nation n, final Plan p)
    {
        for (int i = n.history.size() - 1; i >= 0; i--)
        {
            final FactionEvent e = n.history.get(i);
            if (FactionEvent.COUNCIL.equals(e.type))
            {
                return p.ministry().equals(e.a) && p.need().reason().equals(e.b);
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ effects

    /**
     * The ministries' effect on {@code key}: production, build, consumption (fractions), morale, defense (points per
     * day), legitimacy, warSupport (target points), influence (points a day). See the class comment.
     */
    public static double effect(final GovState st, final String key)
    {
        if (!active || st == null)
        {
            return 0;
        }
        double v = switch (key)
        {
            case "production" -> 0.10 * (e(st, Council.STEWARD) - 1);
            case "build" -> 0.20 * (e(st, Council.WORKS) - 1);
            case "morale", "legitimacy" -> 4 * (e(st, Council.SPIRITUAL) - 1);
            case "warSupport" -> 6 * (e(st, Council.MARSHAL) - 1);
            case "influence" -> 0.3 * (e(st, Council.ENVOY) - 1);
            default -> 0;
        };
        if (st.focus != null)
        {
            final double e = e(st, st.focus);
            v += e * switch (st.focus + ":" + key)
            {
                case "steward:production" -> 0.10;
                case "steward:consumption" -> -0.05;
                case "works:build" -> 0.25;
                case "marshal:warSupport" -> 8;
                case "marshal:defense" -> 0.5;
                case "envoy:influence" -> 0.3;
                case "spiritual:morale" -> 6;
                case "spiritual:legitimacy" -> 4;
                case "spiritual:consumption" -> 0.05 / e; // feasts cost the same whoever holds the seat
                default -> 0;
            };
        }
        return v;
    }

    /** Multiplier on an AI faction's chance to make a proposal: (0.5 + 0.5 E_envoy), x (1 + E_envoy) under an envoy focus. */
    public static double proposeMultiplier(final GovState st)
    {
        if (!active || st == null)
        {
            return 1;
        }
        final double e = e(st, Council.ENVOY);
        return (0.5 + 0.5 * e) * (Council.ENVOY.equals(st.focus) ? 1 + e : 1);
    }
}
