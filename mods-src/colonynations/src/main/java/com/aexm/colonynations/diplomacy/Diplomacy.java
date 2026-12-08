package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Phase 3 diplomacy between a player's nation and an AI nation (docs/12-phase-3.md). Pure rules, no Minecraft:
 * meeting and insight, the opinion an AI nation uses when it answers a proposal, gifts, embargo and the proposal
 * answer itself. {@code core/DiplomacyService} applies the results in the world.
 * <pre>
 *   towns    = 0.5 x mean over the AI nation's towns of what the town thinks of the player (Reputations.own)
 *   opinion  = clamp(relation.base + sum of relation modifiers + towns, -100, 100)
 *   trust    = clamp(relation.trust + 0.5 x (mean town trust - 50), 0, 100)   (relation.trust alone without towns)
 *   standing = Standing.of(opinion, trust)
 *   gift     = +clamp(5 x ln(1 + amount / 4), 0, 20) opinion, decaying to 0 over 30 days (8 emeralds +5.5, 24 +9.7, 64 +14.2)
 *   embargo  : the AI nation imposes one when the standing is Hostile, lifts it at Cold or better
 *              (Phase 6: not before {@code embargoUntil} when an event set one for a number of days)
 * </pre>
 * Worked example (DiplomacyCoreTest): base 0, an active open-borders treaty (+8), two towns that think 30 and 10 of
 * the player: towns = 0.5 x 20 = 10, opinion 18 (Cordial); town trust 60 and 55 make trust 50 + 0.5 x 7.5 = 53.75.
 */
public final class Diplomacy
{
    public static final double TOWN_WEIGHT = 0.5;
    public static final int GIFT_DAYS = 30;
    public static final double GIFT_MAX = 20;
    public static final String GIFT_REASON = "colonynations.modifier.gift";

    /** Insight levels (spec "revealed gradually"). */
    public static final int HEARD = 0;
    public static final int MET = 1;
    public static final int DEALT = 2;
    public static final int TRUSTED = 3;

    private Diplomacy()
    {
    }

    /** Opinion and trust as the AI nation sees the player nation, with every part kept for the UI. */
    public record View(double base, double modifiers, double towns, int townCount, double opinion, double relationTrust,
                       double trust, Standing standing)
    {
    }

    public record Answer(ProposalEvaluator.Result result, Treaty treaty)
    {
        public boolean accepted()
        {
            return treaty != null;
        }
    }

    /** What the hostility hook says (a war addon may cancel Colony Nations' own hostile step). */
    public interface Hostility
    {
        boolean allow(String kind, String nationId, String targetId);
    }

    // ------------------------------------------------------------------------------------------------ knowledge

    /** Insight of {@code who} (player UUID or nation id) about {@code n}; -1 when unknown. */
    public static int insight(final Nation n, final String who)
    {
        if (who == null || !n.knownBy.contains(who))
        {
            return -1;
        }
        return n.insight.getOrDefault(who, HEARD);
    }

    public static boolean knows(final Nation n, final String who)
    {
        return insight(n, who) >= 0;
    }

    /**
     * Called once whenever someone (a player UUID or a nation id) first learns of a faction: spec 02's "faction met"
     * event. Set by {@code core/FactionService}; a no-op in unit tests.
     */
    public static volatile java.util.function.BiConsumer<Nation, String> onFirstContact = (n, who) -> { };

    /** Raises {@code who}'s insight about {@code n} to at least {@code level}. Returns true when it went up. */
    public static boolean learn(final Nation n, final String who, final int level)
    {
        if (who == null)
        {
            return false;
        }
        final int before = insight(n, who);
        if (before >= level)
        {
            return false;
        }
        n.knownBy.add(who);
        n.insight.put(who, Math.max(HEARD, Math.min(TRUSTED, level)));
        if (before < 0)
        {
            onFirstContact.accept(n, who);
        }
        return true;
    }

    /**
     * Two nations meet: creates their relation (base from culture, government and personalities, 0 for a player
     * nation, which has none) and marks them as known to each other. Idempotent; updates the last contact day.
     */
    public static Relation meet(final WorldState state, final Content content, final Nation self, final Nation other, final long day)
    {
        final boolean fresh = state.relation(self.id, other.id) == null;
        final Relation r = state.relationOrCreate(self.id, other.id);
        if (fresh)
        {
            r.base = Relations.base(self, other, content);
        }
        r.lastContactDay = day;
        final boolean selfNew = self.knownBy.add(other.id);
        final boolean otherNew = other.knownBy.add(self.id);
        if (selfNew)
        {
            onFirstContact.accept(self, other.id);
        }
        if (otherNew)
        {
            onFirstContact.accept(other, self.id);
        }
        return r;
    }

    /**
     * A treaty partner tells the player about the AI nations it knows (spec B1, "learns of it through an ally").
     * Returns the nations the player had not heard of before.
     */
    public static List<Nation> hearFrom(final WorldState state, final Nation partner, final String player)
    {
        final List<Nation> heard = new ArrayList<>();
        for (final String id : List.copyOf(partner.knownBy))
        {
            final Nation n = state.nation(id);
            if (n != null && n.isAi() && n != partner && !knows(n, player))
            {
                learn(n, player, HEARD);
                heard.add(n);
            }
        }
        return heard;
    }

    /** The player nations led by this player (owner UUID). */
    public static List<Nation> nationsOf(final WorldState state, final String player)
    {
        final List<Nation> out = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (!n.isAi() && !n.ended() && player != null && player.equals(n.ownerUuid))
            {
                out.add(n);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ opinion

    public static View view(final WorldState state, final Nation self, final Nation ai, final long day)
    {
        final Relation r = state.relation(self.id, ai.id);
        final double base = r == null ? 0 : r.base;
        double mods = 0;
        if (r != null)
        {
            for (final OpinionModifier m : r.modifiers)
            {
                mods += m.valueAt(day);
            }
        }
        double ownSum = 0;
        double trustSum = 0;
        int count = 0;
        if (self.ownerUuid != null)
        {
            for (final Reputation rep : state.reputations.values())
            {
                if (ai.id.equals(rep.nation) && self.ownerUuid.equals(rep.player))
                {
                    ownSum += Reputations.own(rep, day);
                    trustSum += rep.trust;
                    count++;
                }
            }
        }
        final double towns = count == 0 ? 0 : MathUtil.round2(TOWN_WEIGHT * ownSum / count);
        final double relTrust = r == null ? 50 : r.trust;
        final double trust = count == 0 ? relTrust : MathUtil.round2(MathUtil.clamp(relTrust + TOWN_WEIGHT * (trustSum / count - 50), 0, 100));
        final double opinion = MathUtil.round2(MathUtil.clamp(base + mods + towns, -100, 100));
        return new View(MathUtil.round2(base), MathUtil.round2(mods), towns, count, opinion, MathUtil.round2(relTrust), trust,
            Standing.of(opinion, trust));
    }

    /** Neediest resource share (0..1) of the nation's capital, for the evaluator's V_needs. */
    public static double neediest(final WorldState state, final Nation n)
    {
        final Settlement cap = state.settlement(n.capital);
        if (cap == null)
        {
            return 0;
        }
        double best = 0;
        for (final Resource res : Resource.values())
        {
            best = Math.max(best, cap.need(res));
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------ proposals

    /**
     * The AI nation {@code ai} answers {@code self}'s proposal of {@code def} (in person or when an envoy arrives).
     * Accepted: the treaty is signed. Refused: the type goes on cooldown for {@link Treaties#PROPOSAL_COOLDOWN_DAYS}.
     * Both are written to the ledger.
     */
    public static Answer propose(final WorldState state, final Content content, final Nation self, final Nation ai, final TreatyDef def,
                                 final long day, final double aggressiveness, final Predicate<String> modLoaded, final int ledgerCap)
    {
        return propose(state, content, self, ai, def, day, aggressiveness, modLoaded, ledgerCap, 0);
    }

    /**
     * Same, with {@code payment} emeralds offered (spec 10 Phase 5 part 3a, docs/overhaul/design.md 8.11). While the
     * overhaul's deal rules are on, the payment counts toward the answer and is paid at signing, and a soft refusal
     * becomes a counter-offer (saved, no cooldown) when the AI would sign for emeralds the proposer can pay; off, the
     * payment is ignored and 01 answers alone.
     */
    public static Answer propose(final WorldState state, final Content content, final Nation self, final Nation ai, final TreatyDef def,
                                 final long day, final double aggressiveness, final Predicate<String> modLoaded, final int ledgerCap,
                                 final int payment)
    {
        return propose(state, content, self, ai, def, day, aggressiveness, modLoaded, ledgerCap, payment, 1);
    }

    /**
     * Same, with {@code payment} emeralds paid {@code installments} times (spec 10 Phase 5 part 3b2, design 8.13): at a
     * signing a recurring plan starts instead of one payment.
     */
    public static Answer propose(final WorldState state, final Content content, final Nation self, final Nation ai, final TreatyDef def,
                                 final long day, final double aggressiveness, final Predicate<String> modLoaded, final int ledgerCap,
                                 final int payment, final int installments)
    {
        final Relation r = meet(state, content, self, ai, day);
        final ProposalEvaluator.Result result = evaluate(state, content, self, ai, def, day, aggressiveness, modLoaded, null);
        final com.aexm.colonynations.overhaul.diplomacy.Deals.Deal deal =
            com.aexm.colonynations.overhaul.diplomacy.Deals.judge(state, content, ai, self, result, payment, installments, day);
        if (deal == null ? result.accepted() : deal.accepted())
        {
            final Treaty t = Treaties.sign(state, content, def, self.id, ai.id, day, ledgerCap);
            if (deal != null)
            {
                final boolean recurring = com.aexm.colonynations.overhaul.diplomacy.Deals.installments(payment, installments) > 1;
                com.aexm.colonynations.overhaul.diplomacy.Deals.signed(state, self, ai, def.id, recurring ? 0 : deal.ask(), day, ledgerCap);
                if (recurring)
                {
                    com.aexm.colonynations.overhaul.diplomacy.Pacts.start(state, self, ai, def.id, payment, day);
                }
            }
            return new Answer(result, t);
        }
        if (deal != null && deal.verdict() == com.aexm.colonynations.overhaul.diplomacy.Deals.Verdict.COUNTER)
        {
            com.aexm.colonynations.overhaul.diplomacy.Deals.counter(state, self.id, ai.id, def.id, deal.ask(), day, ledgerCap);
            return new Answer(result, null);
        }
        Treaties.refused(r, def.id, day);
        state.log(new LedgerEntry(day, self.id, ai.id, "colonynations.ledger.refused",
            List.of(Ledger.nation(ai.id), Ledger.treaty(def.id), Ledger.key(result.reason().key))), ledgerCap);
        return new Answer(result, null);
    }

    /** How {@code ai} would judge {@code def} from {@code self} today. {@code renewing} is the treaty being extended, if any. */
    public static ProposalEvaluator.Result evaluate(final WorldState state, final Content content, final Nation self, final Nation ai,
                                                    final TreatyDef def, final long day, final double aggressiveness,
                                                    final Predicate<String> modLoaded, final Treaty renewing)
    {
        final View v = view(state, self, ai, day);
        final Relation r = state.relation(self.id, ai.id);
        final ProposalEvaluator.Context ctx = Treaties.context(state, content, self.id, ai.id, day, modLoaded, neediest(state, ai),
            renewing == null ? null : renewing.type);
        // Balance of Power Phase 3b (docs/power/design.md section 13.3): shared threats and strategies change a treaty's value.
        final ProposalEvaluator.Result res = ProposalEvaluator.evaluate(ai, def, v.opinion(), v.trust(), r != null && r.embargo, content,
            aggressiveness, ctx,
            com.aexm.colonynations.faction.Goals.treatyValue(state, content, ai, self)
                + com.aexm.colonynations.power.strategy.StrategyEffects.treatyValue(state, content, ai, self, def)
                + Subordination.value(state, content, ai, self, def)
                // Religion Phase 5a (design 8.1): +5 between factions of one state religion.
                + com.aexm.colonynations.religion.FaithRelations.treatyValue(state, ai, self)
                // Spec 10 Phase 5 (docs/overhaul/design.md 8.7): V_rel - V_griev; 0 while the module is off.
                + com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.treatyValue(state, ai, self));
        // Spec 10 Phase 5 (design 8.3, 8.5): Oath-breakers, alliances without a friendship, denounced pairs.
        return ProposalEvaluator.overrule(res,
            com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.refusal(state, content, ai, self, def, day, renewing != null));
    }

    /** The AI answers a renewal request for an active treaty. Accepted: extended by its duration. */
    public static Answer renew(final WorldState state, final Content content, final Nation self, final Nation ai, final Treaty t,
                               final long day, final double aggressiveness, final Predicate<String> modLoaded, final int ledgerCap)
    {
        final TreatyDef def = content.treaties.get(t.type);
        if (def == null || !Treaties.canRenew(def, t, day))
        {
            return new Answer(new ProposalEvaluator.Result(false, -100, 0, 0, 0, 0, 0, ProposalEvaluator.Reason.ALREADY_ACTIVE), null);
        }
        final ProposalEvaluator.Result result = evaluate(state, content, self, ai, def, day, aggressiveness, modLoaded, t);
        if (result.accepted())
        {
            Treaties.renew(state, content, t, day, ledgerCap);
            return new Answer(result, t);
        }
        state.log(new LedgerEntry(day, self.id, ai.id, "colonynations.ledger.renew_refused",
            List.of(Ledger.nation(ai.id), Ledger.treaty(def.id), Ledger.key(result.reason().key))), ledgerCap);
        return new Answer(result, null);
    }

    // ------------------------------------------------------------------------------------------------ gifts

    public static double giftOpinion(final int amount)
    {
        if (amount <= 0)
        {
            return 0;
        }
        return MathUtil.round2(MathUtil.clamp(5 * Math.log(1 + amount / 4.0), 0, GIFT_MAX));
    }

    /** A gift arrives: a decaying opinion bonus that replaces an older gift's (whichever is worth more today wins). */
    public static double gift(final WorldState state, final Nation from, final Nation to, final int amount, final long day, final int ledgerCap)
    {
        final Relation r = state.relationOrCreate(from.id, to.id);
        final double value = giftOpinion(amount);
        double current = 0;
        for (final OpinionModifier m : r.modifiers)
        {
            if (GIFT_REASON.equals(m.reason))
            {
                current = Math.max(current, m.valueAt(day));
            }
        }
        final double applied = Math.max(value, current);
        Relations.addModifier(r, new OpinionModifier(GIFT_REASON, applied, day, day + GIFT_DAYS, OpinionModifier.Mode.DECAY));
        // Emerald Economy (design 3.3): the emeralds a player gave reach the recipient's treasury instead of vanishing.
        if (amount > 0)
        {
            com.aexm.colonynations.economy.treasury.MoneyLedger.credit(state, com.aexm.colonynations.economy.treasury.Account.faction(to.id),
                amount, com.aexm.colonynations.economy.treasury.Category.GIFT, day, from.id);
        }
        state.log(new LedgerEntry(day, from.id, to.id, "colonynations.ledger.gift",
            List.of(Ledger.nation(from.id), Ledger.nation(to.id), String.valueOf(amount), fmt(value))), ledgerCap);
        return value;
    }

    // ------------------------------------------------------------------------------------------------ daily

    /**
     * Once per day, for every pair of a player nation and an AI nation that have a relation: the AI withdraws from a
     * treaty whose required standing is two or more tiers above the current one, and imposes or lifts an embargo.
     * Returns the treaty changes; embargo changes are in the ledger.
     */
    public static List<Treaties.Change> daily(final WorldState state, final Content content, final long day, final Hostility hostility,
                                              final int ledgerCap)
    {
        final List<Treaties.Change> changes = new ArrayList<>();
        for (final Relation r : List.copyOf(state.relations.values()))
        {
            final Nation x = state.nation(r.a);
            final Nation y = state.nation(r.b);
            if (x == null || y == null || x.isAi() == y.isAi())
            {
                continue;
            }
            final Nation ai = x.isAi() ? x : y;
            final Nation player = x.isAi() ? y : x;
            final View v = view(state, player, ai, day);
            for (final Treaty t : Treaties.between(state, player.id, ai.id, day))
            {
                final TreatyDef def = content.treaties.get(t.type);
                if (def != null && !def.permanent && v.standing().ordinal() <= Standing.byId(def.requiresStanding).ordinal() - 2)
                {
                    changes.addAll(Treaties.withdraw(state, content, t, ai.id, day, ledgerCap));
                }
            }
            if (!r.embargo && v.standing() == Standing.HOSTILE && hostility.allow("embargo", ai.id, player.id))
            {
                r.embargo = true;
                state.log(new LedgerEntry(day, ai.id, player.id, "colonynations.ledger.embargo", List.of(Ledger.nation(ai.id))), ledgerCap);
            }
            else if (r.embargo && v.standing().atLeast(Standing.COLD) && day >= r.embargoUntil)
            {
                r.embargo = false;
                r.embargoUntil = -1;
                state.log(new LedgerEntry(day, ai.id, player.id, "colonynations.ledger.embargo_lifted", List.of(Ledger.nation(ai.id))), ledgerCap);
            }
        }
        return changes;
    }

    public static String fmt(final double v)
    {
        final double r = MathUtil.round2(v);
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }
}
