package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.PersonalityDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.MathUtil;

import java.util.List;
import java.util.Map;

/**
 * How an AI nation judges a treaty proposal (spec B3). Transparent: every component is returned so the UI can
 * show a hint and the rejection reason. Formula (docs/03, "Proposal evaluation", worked example there):
 * <pre>
 *   U = V_terms + V_relation + V_needs - V_risk - threshold
 *   V_terms    = sum over factor tags t of  treaty.factors[t] * personalityWeight(t) * goalWeight(t)  +  V_goals
 *                  personalityWeight(t) = product of the two personalities' values[t] (default 1)
 *                  goalWeight(t) = primary goal's factors[t] x (1 + (secondary goal's factors[t] - 1) / 2) (Factions 02
 *                  Phase 4; 1 without goals); V_goals = the goal interaction value between the two factions
 *                  (docs/factions/design.md section 13.5)
 *   V_relation = 0.25 * opinion + 0.15 * (trust - 50)
 *   V_needs    = 8 * neediest share (0..1) if the treaty has a "trade" or "aid" factor, else 0
 *   V_risk     = treaty.risk * (100 - trust) / 100
 *   threshold  = government.acceptanceThreshold * aggressiveness
 * </pre>
 * Accept when U &gt;= 0. Hard requirements (standing, prerequisite treaties, government allows it, required mod)
 * are checked first and give their own reason.
 */
public final class ProposalEvaluator
{
    public enum Reason
    {
        ACCEPTED("colonynations.reason.accepted"),
        STANDING_TOO_LOW("colonynations.reason.standing"),
        MISSING_PREREQUISITE("colonynations.reason.prerequisite"),
        GOVERNMENT_FORBIDS("colonynations.reason.government"),
        /** Phase 7 part 3c: an AI Polis whose Popular Support is below 40; its Assembly votes treaties down. */
        ASSEMBLY("colonynations.reason.assembly"),
        MOD_MISSING("colonynations.reason.mod_missing"),
        ALREADY_ACTIVE("colonynations.reason.already_active"),
        EMBARGO("colonynations.reason.embargo"),
        LOW_VALUE("colonynations.reason.low_value"),
        DISLIKE("colonynations.reason.dislike"),
        DISTRUST("colonynations.reason.distrust"),
        WANT_BETTER_TERMS("colonynations.reason.better_terms"),
        /** Balance of Power Phase 3c: a treaty only a war or an ultimatum makes (the vassal treaty), or switched off. */
        NOT_OFFERED("colonynations.reason.not_offered"),
        /** Spec 10 Phase 5 (docs/overhaul/design.md 8.3): no alliance or defensive pact with an Oath-breaker. */
        UNRELIABLE("colonynations.reason.unreliable"),
        /** Spec 10 Phase 5 (design 8.5): an alliance or defensive pact needs a declared friendship held in the last 30 days. */
        NEEDS_FRIENDSHIP("colonynations.reason.needs_friendship"),
        /** Spec 10 Phase 5 (design 8.5): no open borders or friendship while either side denounces the other. */
        DENOUNCED("colonynations.reason.denounced");

        public final String key;

        Reason(final String key)
        {
            this.key = key;
        }
    }

    public record Result(boolean accepted, double utility, double terms, double relation, double needs, double risk,
                         double threshold, Reason reason)
    {
        /** Hint shown before sending: -1 refuse, 0 hesitant (within 3 of the threshold), +1 likely. */
        public int hint()
        {
            if (utility >= 3)
            {
                return 1;
            }
            return utility >= -3 ? 0 : -1;
        }
    }

    public interface Context
    {
        boolean hasTreaty(String type);

        boolean modLoaded(String modId);

        /** Neediest resource share of the evaluating nation's capital, 0..1. */
        double neediest();

        /**
         * Both sides balance against the same third faction (Balance of Power, D-P40): the treaties in
         * {@code threat_coefficients effects.coalition.relief} need one standing tier less.
         */
        default boolean commonBalance()
        {
            return false;
        }
    }

    private ProposalEvaluator()
    {
    }

    /** The standing a treaty needs: its own, one tier lower for a coalition treaty between factions balancing the same target (D-P40). */
    public static Standing required(final TreatyDef treaty, final Content content, final Context ctx)
    {
        final Standing need = Standing.byId(treaty.requiresStanding);
        if (need.ordinal() > 0 && content != null && content.threat().effects.coalition.relief.contains(treaty.id) && ctx.commonBalance())
        {
            return Standing.values()[need.ordinal() - 1];
        }
        return need;
    }

    public static Result evaluate(final Nation evaluator, final TreatyDef treaty, final Relation relation, final long day,
                                  final Content content, final double aggressiveness, final Context ctx)
    {
        return evaluate(evaluator, treaty, Relations.opinion(relation, day), relation.trust, relation.embargo, content, aggressiveness, ctx);
    }

    /**
     * Same formula with the opinion and trust given directly (Phase 3: toward a player nation they include what the
     * nation's towns think of the player, see {@link Diplomacy#view}).
     */
    public static Result evaluate(final Nation evaluator, final TreatyDef treaty, final double opinion, final double trust, final boolean embargo,
                                  final Content content, final double aggressiveness, final Context ctx)
    {
        return evaluate(evaluator, treaty, opinion, trust, embargo, content, aggressiveness, ctx, 0);
    }

    /** Same, with {@code goalValue} (V_goals) added to the terms. */
    public static Result evaluate(final Nation evaluator, final TreatyDef treaty, final double opinion, final double trust, final boolean embargo,
                                  final Content content, final double aggressiveness, final Context ctx, final double goalValue)
    {
        final Standing standing = Standing.of(opinion, trust);
        final GovernmentDef gov = content.governments.get(evaluator.government);
        final double threshold = (gov == null ? 6.0 : gov.acceptanceThreshold) * aggressiveness;

        // Balance of Power Phase 3c (docs/power/design.md section 14.2): a treaty of submission is no trade, so an embargo
        // does not stop it, and no government's list of treaties forbids submitting (D-P35).
        final boolean submission = treaty.subordinate;
        if (submission && (!treaty.proposable || !Subordination.enabled) || !Treaties.offered(treaty))
        {
            return refuse(Reason.NOT_OFFERED, threshold);
        }
        if (embargo && !submission)
        {
            return refuse(Reason.EMBARGO, threshold);
        }
        if (ctx.hasTreaty(treaty.id))
        {
            return refuse(Reason.ALREADY_ACTIVE, threshold);
        }
        if (treaty.requiresMod != null && !ctx.modLoaded(treaty.requiresMod))
        {
            return refuse(Reason.MOD_MISSING, threshold);
        }
        // A module's own treaty (spec 10's declared friendship) is outside the governments' lists, which name 01's treaties.
        if (!submission && treaty.system == null && gov != null && !gov.allowedTreaties.isEmpty() && !gov.allowedTreaties.contains(treaty.id))
        {
            return refuse(Reason.GOVERNMENT_FORBIDS, threshold);
        }
        if (com.aexm.colonynations.government.Institutions.assemblyRefuses(content, evaluator))
        {
            return refuse(Reason.ASSEMBLY, threshold);
        }
        if (!standing.atLeast(required(treaty, content, ctx)))
        {
            return refuse(Reason.STANDING_TOO_LOW, threshold);
        }
        for (final String req : treaty.requiresTreaties)
        {
            if (!ctx.hasTreaty(req))
            {
                return refuse(Reason.MISSING_PREREQUISITE, threshold);
            }
        }

        final double terms = termsValue(evaluator, treaty.factors, content) + goalValue;
        final double rel = relationValue(opinion, trust);
        final boolean helpsNeeds = helpsNeeds(treaty.factors);
        final double needs = helpsNeeds ? 8 * MathUtil.clamp(ctx.neediest(), 0, 1) : 0;
        final double risk = treaty.risk * (100 - trust) / 100.0;
        final double u = terms + rel + needs - risk - threshold;

        if (u >= 0)
        {
            return new Result(true, MathUtil.round2(u), terms, rel, needs, risk, threshold, Reason.ACCEPTED);
        }
        // The largest negative contributor names the reason.
        Reason reason = Reason.LOW_VALUE;
        double worst = terms - threshold;
        if (rel < worst)
        {
            worst = rel;
            reason = Reason.DISLIKE;
        }
        if (-risk < worst)
        {
            reason = Reason.DISTRUST;
        }
        if (reason == Reason.LOW_VALUE && helpsNeeds)
        {
            reason = Reason.WANT_BETTER_TERMS;
        }
        return new Result(false, MathUtil.round2(u), terms, rel, needs, risk, threshold, reason);
    }

    /**
     * V_terms without V_goals: sum over factor tags of value x the product of the evaluator's personality weights for
     * that tag x its goal weight for that tag.
     */
    public static double termsValue(final Nation evaluator, final Map<String, Double> factors, final Content content)
    {
        final List<PersonalityDef> traits = evaluator.personalities.stream().map(content.personalities::get).filter(p -> p != null).toList();
        double terms = 0;
        for (final var e : factors.entrySet())
        {
            double w = Goals.factor(content, evaluator, e.getKey());
            for (final PersonalityDef p : traits)
            {
                w *= p.values.getOrDefault(e.getKey(), 1.0);
            }
            terms += e.getValue() * w;
        }
        return terms;
    }

    /** V_relation = 0.25 x opinion + 0.15 x (trust - 50). */
    public static double relationValue(final double opinion, final double trust)
    {
        return 0.25 * opinion + 0.15 * (trust - 50);
    }

    /** Proposals with a "trade" or "aid" factor also weigh the evaluator's neediest resource. */
    public static boolean helpsNeeds(final Map<String, Double> factors)
    {
        return factors.containsKey("trade") || factors.containsKey("aid");
    }

    /** A refusal that no value can change (standing, prerequisites, rules): not worth a button. */
    public static boolean hard(final Reason reason)
    {
        return switch (reason)
        {
            case ACCEPTED, LOW_VALUE, DISLIKE, DISTRUST, WANT_BETTER_TERMS -> false;
            default -> true;
        };
    }

    /**
     * {@code res}, unless another module's hard rule ({@code reason}, spec 10's {@code DiplomacyRules#refusal}) refuses
     * the treaty: then a refusal with that reason. 01's own hard refusals (already active, standing, ...) stay first.
     */
    public static Result overrule(final Result res, final Reason reason)
    {
        return reason == null || hard(res.reason()) ? res : refuse(reason, res.threshold());
    }

    private static Result refuse(final Reason reason, final double threshold)
    {
        return new Result(false, -100, 0, 0, 0, 0, threshold, reason);
    }
}
