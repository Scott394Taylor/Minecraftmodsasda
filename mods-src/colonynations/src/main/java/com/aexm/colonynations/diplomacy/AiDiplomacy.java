package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Predicate;

/**
 * AI-to-AI diplomacy (spec B6, Phase 6; docs/15-phase-6.md). AI nations use the same proposal evaluator, treaty
 * rules and embargo rule among themselves as with players, at a lower frequency, so the political map changes.
 * <pre>
 *   decision : every decisionIntervalDays x aiDecisionMultiplier days (monarchy 2 x 5 = every 10 days, council 25),
 *              at most one decision a day per 6 AI nations (most overdue first)
 *              1. withdraw from a treaty whose required standing is 2+ tiers above today's (as with players)
 *              2. an opportunistic ruler breaks a treaty it now values below -10 (full break penalties)
 *              3. renew a treaty in its last 10 days when both sides would sign it again
 *              4. with chance 0.5, propose the treaty it wants most (its own utility U >= 8, highest U) to a
 *                 partner without an embargo; the partner answers with its own U (accepts at U >= 0); a refused
 *                 type waits 20 days
 *   incident : daily, each AI pair has one with chance 1/40: bad or good, P(bad) = 0.5 + 0.08 x (proud,
 *              expansionist, opportunistic, isolationist traits of the two rulers) - 0.08 x (peaceful, mercantile,
 *              scholarly, pious traits), clamped 0.2..0.8; the opinion change (-20..+10) fades over 60 days
 *   embargo  : daily, Hostile pairs embargo each other (the hostility hook may cancel), lifted at Cold or better
 *   trade    : weekly, partners with a trade agreement (or an alliance) move up to 4 units of each resource from
 *              the capital that can spare it to the capital that needs it; the value counts as trade (Phase 4 rule)
 * </pre>
 * Worked example (AiDiplomacyTest): two Valeborn monarchies whose rulers are peaceful and mercantile start at base
 * 28 (culture +10, government +3, traits +15), Cordial. A trade agreement is worth U = 14.56 to each (terms 14.56,
 * relation 7, risk 2, threshold 5). With multiplier 3 a monarchy decides every 6 days: on day 6 n1 proposes the
 * trade agreement and n2 accepts; n2, now Friendly at opinion 40, then proposes non-aggression (17.16) and n1 accepts.
 */
public final class AiDiplomacy
{
    public static final int COOLDOWN_DAYS = 20;
    /** An AI nation only proposes a treaty it really wants: its own utility at least this much (accepting needs 0). */
    public static final double PROPOSE_MARGIN = 8;
    /** Chance that a decision looks for a new treaty at all (a court does not chase one every time it meets). */
    public static final double PROPOSE_CHANCE = 0.5;
    /** Decisions per day are spread out: at most one per this many AI nations (at least 2), most overdue first. */
    public static final int NATIONS_PER_DECISION_SLOT = 6;
    /** Chance per AI pair per day of an incident between them (one in 40 days on average). */
    public static final double INCIDENT_CHANCE = 1 / 40.0;
    public static final int INCIDENT_DAYS = 60;
    public static final int INCIDENT_STACK = 2;
    public static final double INCIDENT_SHIFT = 0.08;
    public static final double BREAK_UTILITY = -10;
    public static final int TRADE_INTERVAL = 7;
    public static final double TRADE_UNITS = 4;
    public static final String INCIDENT_REASON = "colonynations.modifier.incident.";
    public static final Set<String> RESTLESS = Set.of("proud", "expansionist", "opportunistic", "isolationist");
    public static final Set<String> CALM = Set.of("peaceful", "mercantile", "scholarly", "pious");

    /** Incidents: id and opinion change. */
    public record Incident(String id, double amount)
    {
    }

    public static final List<Incident> BAD = List.of(new Incident("border_skirmish", -20), new Incident("insult", -10),
        new Incident("trade_quarrel", -10), new Incident("raid_blamed", -12));
    public static final List<Incident> GOOD = List.of(new Incident("royal_visit", 10), new Incident("trade_fair", 8),
        new Incident("cultural_exchange", 8), new Incident("shared_harvest", 6));

    public record Settings(double aggressiveness, int decisionMultiplier, boolean incidents, int ledgerCap, Predicate<String> modLoaded)
    {
    }

    public enum Kind
    {
        SIGNED,
        RENEWED,
        REFUSED,
        BROKEN,
        WITHDRAWN,
        EXPIRED,
        LAPSED,
        EMBARGO,
        EMBARGO_LIFTED,
        INCIDENT,
        TRADE
    }

    /** Something that happened between two AI nations; {@code notable} ones are announced to players who know both. */
    public record News(Kind kind, String a, String b, String treaty, String detail)
    {
        public boolean notable()
        {
            return switch (kind)
            {
                case SIGNED, BROKEN, WITHDRAWN, EMBARGO, EMBARGO_LIFTED -> true;
                case EXPIRED -> "alliance".equals(treaty) || "defensive_pact".equals(treaty);
                default -> false;
            };
        }
    }

    private AiDiplomacy()
    {
    }

    public static boolean bothAi(final WorldState state, final Relation r)
    {
        final Nation x = state.nation(r.a);
        final Nation y = state.nation(r.b);
        return x != null && y != null && x.isAi() && y.isAi();
    }

    /** Days between two decisions of a nation. */
    public static int interval(final Content content, final Nation n, final int multiplier)
    {
        final GovernmentDef gov = content.governments.get(n.government);
        return Math.max(1, (gov == null ? 3 : gov.decisionIntervalDays) * Math.max(1, multiplier));
    }

    /** One day of AI-to-AI diplomacy. Returns what happened, in order. */
    public static List<News> day(final WorldState state, final Content content, final long day, final Settings s, final SplittableRandom rng,
                                 final Diplomacy.Hostility hostility)
    {
        final List<News> out = new ArrayList<>();
        final Index index = new Index(state);
        embargoes(state, day, s, hostility, out);
        if (s.incidents())
        {
            incidents(state, content, day, s, rng, out);
        }
        final List<Nation> due = new ArrayList<>();
        int ai = 0;
        for (final Nation n : state.nations.values())
        {
            if (n.isAi() && !n.ended())
            {
                ai++;
                if (day - n.lastDecisionDay >= interval(content, n, s.decisionMultiplier()))
                {
                    due.add(n);
                }
            }
        }
        // Most overdue first; at most one decision per NATIONS_PER_DECISION_SLOT nations a day, so a world founded in
        // one go spreads its decisions over the following days instead of deciding all at once.
        due.sort(java.util.Comparator.comparingLong((Nation n) -> n.lastDecisionDay).thenComparing(n -> n.id));
        final int cap = Math.max(2, (ai + NATIONS_PER_DECISION_SLOT - 1) / NATIONS_PER_DECISION_SLOT);
        for (final Nation n : due.subList(0, Math.min(cap, due.size())))
        {
            n.lastDecisionDay = day;
            decide(state, content, n, day, s, rng, out, index);
        }
        if (day % TRADE_INTERVAL == 0)
        {
            trade(state, content, day, out, index);
        }
        return out;
    }

    /** Running treaties by pair, built once a day and refreshed for a pair when its treaties change (keeps a day linear). */
    public static final class Index
    {
        private final WorldState state;
        private final java.util.Map<String, List<Treaty>> byPair = new java.util.HashMap<>();

        public Index(final WorldState state)
        {
            this.state = state;
            for (final Treaty t : state.treaties)
            {
                byPair.computeIfAbsent(Relation.key(t.a, t.b), k -> new ArrayList<>()).add(t);
            }
        }

        public List<Treaty> between(final String x, final String y, final long day)
        {
            final List<Treaty> out = new ArrayList<>();
            for (final Treaty t : byPair.getOrDefault(Relation.key(x, y), List.of()))
            {
                if (Treaties.running(t, day) && state.treaties.contains(t))
                {
                    out.add(t);
                }
            }
            return out;
        }

        public boolean covers(final Content content, final String x, final String y, final String type, final long day)
        {
            for (final Treaty t : between(x, y, day))
            {
                if (t.type.equals(type))
                {
                    return true;
                }
                final TreatyDef def = content.treaties.get(t.type);
                if (def != null && def.includes.contains(type))
                {
                    return true;
                }
            }
            return false;
        }

        /** After a change between x and y: their list is read again from the world. */
        public void refresh(final String x, final String y)
        {
            final List<Treaty> list = new ArrayList<>();
            for (final Treaty t : state.treaties)
            {
                if (t.between(x, y))
                {
                    list.add(t);
                }
            }
            byPair.put(Relation.key(x, y), list);
        }
    }

    /** A treaty of submission between x and y is worth putting forward: the weaker side bandwagons toward the stronger (D-P39). */
    static boolean tributeFits(final WorldState state, final Content content, final String x, final String y)
    {
        final String lord = Subordination.stronger(state, content, x, y);
        // Emerald Economy Phase 4b part 3 (economy design 5.3): an emerald-poor proposer that is the stronger asks for tribute
        return Subordination.enabled && (Subordination.bandwagons(state, lord.equals(x) ? y : x, lord)
            || com.aexm.colonynations.economy.geo.EmeraldPolitics.asksTribute(state, x, lord));
    }

    /** Command: {@code n} takes a decision today, as on its normal decision day. */
    public static List<News> decideNow(final WorldState state, final Content content, final Nation n, final long day, final Settings s,
                                       final SplittableRandom rng)
    {
        final List<News> out = new ArrayList<>();
        n.lastDecisionDay = day;
        decide(state, content, n, day, s, rng, out, new Index(state));
        return out;
    }

    static void embargoes(final WorldState state, final long day, final Settings s, final Diplomacy.Hostility hostility, final List<News> out)
    {
        for (final Relation r : state.relations.values())
        {
            if (!bothAi(state, r))
            {
                continue;
            }
            final Standing st = Relations.standing(r, day);
            if (!r.embargo && st == Standing.HOSTILE && hostility.allow("embargo", r.a, r.b))
            {
                r.embargo = true;
                state.log(new LedgerEntry(day, r.a, r.b, "colonynations.ledger.ai_embargo", List.of(Ledger.nation(r.a), Ledger.nation(r.b))), s.ledgerCap());
                out.add(new News(Kind.EMBARGO, r.a, r.b, null, null));
            }
            else if (r.embargo && st.atLeast(Standing.COLD) && day >= r.embargoUntil)
            {
                r.embargo = false;
                r.embargoUntil = -1;
                state.log(new LedgerEntry(day, r.a, r.b, "colonynations.ledger.ai_embargo_lifted", List.of(Ledger.nation(r.a), Ledger.nation(r.b))),
                    s.ledgerCap());
                out.add(new News(Kind.EMBARGO_LIFTED, r.a, r.b, null, null));
            }
        }
    }

    /** AI partners of {@code n}: AI nations it has a relation with. */
    public static List<Relation> partners(final WorldState state, final Nation n)
    {
        final List<Relation> out = new ArrayList<>();
        for (final Relation r : state.relations.values())
        {
            if ((r.a.equals(n.id) || r.b.equals(n.id)) && bothAi(state, r))
            {
                out.add(r);
            }
        }
        return out;
    }

    /** How {@code evaluator} values {@code def} with {@code other} today (renewing {@code t} when not null). */
    public static ProposalEvaluator.Result value(final WorldState state, final Content content, final Nation evaluator, final Nation other,
                                                 final TreatyDef def, final Treaty renewing, final long day, final Settings s)
    {
        return value(state, content, evaluator, other, def, renewing, day, s, null);
    }

    static ProposalEvaluator.Result value(final WorldState state, final Content content, final Nation evaluator, final Nation other,
                                          final TreatyDef def, final Treaty renewing, final long day, final Settings s, final Index index)
    {
        final Relation r = state.relationOrCreate(evaluator.id, other.id);
        final double neediest = Diplomacy.neediest(state, evaluator);
        final String ignore = renewing == null ? null : renewing.type;
        final ProposalEvaluator.Context ctx = index == null
            ? Treaties.context(state, content, evaluator.id, other.id, day, s.modLoaded(), neediest, ignore)
            : new ProposalEvaluator.Context()
            {
                @Override
                public boolean hasTreaty(final String type)
                {
                    return !type.equals(ignore) && index.covers(content, evaluator.id, other.id, type, day);
                }

                @Override
                public boolean modLoaded(final String modId)
                {
                    return s.modLoaded().test(modId);
                }

                @Override
                public double neediest()
                {
                    return neediest;
                }

                @Override
                public boolean commonBalance()
                {
                    return com.aexm.colonynations.power.strategy.StrategyEffects.commonBalance(state, evaluator.id, other.id);
                }
            };
        // Balance of Power Phase 3b (docs/power/design.md section 13.3): shared threats and strategies change a treaty's value.
        final ProposalEvaluator.Result res = ProposalEvaluator.evaluate(evaluator, def, Relations.opinion(r, day), r.trust, r.embargo, content,
            s.aggressiveness(), ctx,
            Goals.treatyValue(state, content, evaluator, other)
                + com.aexm.colonynations.power.strategy.StrategyEffects.treatyValue(state, content, evaluator, other, def)
                + Subordination.value(state, content, evaluator, other, def)
                // Religion Phase 5a (design 8.1): +5 between factions of one state religion.
                + com.aexm.colonynations.religion.FaithRelations.treatyValue(state, evaluator, other)
                // Spec 10 Phase 5 (docs/overhaul/design.md 8.7): V_rel - V_griev; 0 while the module is off.
                + com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.treatyValue(state, evaluator, other));
        // Spec 10 Phase 5 (design 8.3, 8.5): Oath-breakers, alliances without a friendship, denounced pairs.
        return ProposalEvaluator.overrule(res,
            com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.refusal(state, content, evaluator, other, def, day, renewing != null));
    }

    static void decide(final WorldState state, final Content content, final Nation n, final long day, final Settings s, final SplittableRandom rng,
                       final List<News> out, final Index index)
    {
        final List<Relation> partners = partners(state, n);
        if (partners.isEmpty())
        {
            return;
        }
        // 1-3: treaties it has with AI nations.
        for (final Relation r : partners)
        {
            final Nation other = state.nation(r.other(n.id));
            for (final Treaty t : index.between(n.id, other.id, day))
            {
                final TreatyDef def = content.treaties.get(t.type);
                if (def == null || def.permanent || !state.treaties.contains(t))
                {
                    continue;
                }
                final Standing st = Relations.standing(r, day);
                if (st.ordinal() <= Standing.byId(def.requiresStanding).ordinal() - 2)
                {
                    for (final Treaties.Change c : Treaties.withdraw(state, content, t, n.id, day, s.ledgerCap()))
                    {
                        out.add(news(c, n.id));
                    }
                    index.refresh(n.id, other.id);
                    continue;
                }
                // Balance of Power Phase 3c: a faction that keeps its word (Honor-bound, Honorable) never breaks a treaty
                if (n.personalities.contains("opportunistic") && !com.aexm.colonynations.war.Wars.keepsWord(content, n)
                    && value(state, content, n, other, def, t, day, s, index).utility() < BREAK_UTILITY)
                {
                    for (final Treaties.Change c : Treaties.breakTreaty(state, content, t, n.id, day, s.ledgerCap()))
                    {
                        out.add(news(c, n.id));
                    }
                    index.refresh(n.id, other.id);
                    continue;
                }
                if (Treaties.canRenew(def, t, day) && value(state, content, n, other, def, t, day, s, index).accepted()
                    && value(state, content, other, n, def, t, day, s, index).accepted())
                {
                    Treaties.renew(state, content, t, day, s.ledgerCap());
                    out.add(new News(Kind.RENEWED, t.a, t.b, t.type, null));
                }
            }
        }
        // 5: the proposal it wants most; goals that favour trade propose more often (seclusion less).
        if (rng.nextDouble() >= proposeChance(content, n))
        {
            return;
        }
        Relation bestR = null;
        TreatyDef bestDef = null;
        double bestU = 0;
        for (final Relation r : partners)
        {
            if (com.aexm.colonynations.war.Wars.atWar(state, r.a, r.b))
            {
                continue;
            }
            final Nation other = state.nation(r.other(n.id));
            for (final TreatyDef def : content.treaties.values())
            {
                // Balance of Power Phase 3c: an embargo stops every treaty but tribute; the vassal treaty is never proposed;
                // tribute is put forward only between a bandwagoner and the power it sides with (design 14.2: demands
                // backed by force go through ultimatums and war goals)
                if (!def.proposable || !Treaties.offered(def) || r.embargo && !def.subordinate
                    || def.subordinate && !tributeFits(state, content, n.id, other.id))
                {
                    continue;
                }
                final Long last = r.proposals.get(def.id);
                if (last != null && day < last + COOLDOWN_DAYS)
                {
                    continue;
                }
                final ProposalEvaluator.Result own = value(state, content, n, other, def, null, day, s, index);
                if (own.accepted() && own.utility() >= PROPOSE_MARGIN && (bestDef == null || own.utility() > bestU))
                {
                    bestR = r;
                    bestDef = def;
                    bestU = own.utility();
                }
            }
        }
        if (bestDef != null)
        {
            final Nation other = state.nation(bestR.other(n.id));
            final ProposalEvaluator.Result answer = value(state, content, other, n, bestDef, null, day, s, index);
            // Spec 10 Phase 5 part 3a (docs/overhaul/design.md 8.11): a refused AI proposer may pay the counter-offer.
            final int pay = answer.accepted() ? 0 : com.aexm.colonynations.overhaul.diplomacy.Deals.aiOffer(state, n, answer, bestU, day);
            if (answer.accepted() || pay > 0)
            {
                final Treaty t = Treaties.sign(state, content, bestDef, n.id, other.id, day, s.ledgerCap());
                if (pay > 0)
                {
                    com.aexm.colonynations.overhaul.diplomacy.Deals.signed(state, n, other, bestDef.id, pay, day, s.ledgerCap());
                }
                index.refresh(n.id, other.id);
                out.add(new News(Kind.SIGNED, t.a, t.b, t.type, null));
            }
            else
            {
                Treaties.refused(bestR, bestDef.id, day);
                state.log(new LedgerEntry(day, n.id, other.id, "colonynations.ledger.refused",
                    List.of(Ledger.nation(other.id), Ledger.treaty(bestDef.id), Ledger.key(answer.reason().key))), s.ledgerCap());
                out.add(new News(Kind.REFUSED, n.id, other.id, bestDef.id, answer.reason().key));
            }
        }
    }

    /** Each AI pair may have an incident today (good or bad, see {@link #badChance}); it fades over 60 days. */
    static void incidents(final WorldState state, final long day, final Settings s, final SplittableRandom rng, final List<News> out)
    {
        incidents(state, Content.empty(), day, s, rng, out);
    }

    /**
     * Same, with goals: a faction whose goals favour raiding (raid weight w &gt; 1) facing a weaker one (strength at most
     * 0.75 of its own) turns incidents bad more often: chance = clamp(badChance x w, 0.2, 0.9). Raids are abstract hostile
     * incidents until war rules exist (design section 13.4, simplification).
     */
    static void incidents(final WorldState state, final Content content, final long day, final Settings s, final SplittableRandom rng,
                          final List<News> out)
    {
        for (final Relation r : state.relations.values())
        {
            if (!bothAi(state, r) || rng.nextDouble() >= INCIDENT_CHANCE)
            {
                continue;
            }
            final boolean aFirst = rng.nextBoolean();
            final Nation n = state.nation(aFirst ? r.a : r.b);
            final Nation other = state.nation(aFirst ? r.b : r.a);
            final double raid = raidChance(state, content, n, other);
            final List<Incident> pool = rng.nextDouble() < raid ? BAD : GOOD;
            final Incident inc = pool.get(rng.nextInt(pool.size()));
            if (pool == BAD && raid > badChance(n, other))
            {
                // Spec 02 section 4.1: the decision is logged in goal terms.
                Factions.record(n, day, FactionEvent.RAIDED, other.name, Goals.driver(content, n, "raid"));
            }
            Relations.stackModifier(r, new OpinionModifier(INCIDENT_REASON + inc.id(), inc.amount(), day, day + INCIDENT_DAYS, OpinionModifier.Mode.DECAY),
                INCIDENT_STACK);
            if (pool == BAD)
            {
                // Government Phase 4 (design 18.1): a bad incident gives the victim a casus belli against n.
                com.aexm.colonynations.war.Wars.onIncident(state, content, n.id, other.id, inc.id(), day);
            }
            state.log(new LedgerEntry(day, n.id, other.id, "colonynations.ledger.incident",
                List.of(Ledger.nation(n.id), Ledger.nation(other.id), Ledger.key("colonynations.incident." + inc.id()), signed(inc.amount()))), s.ledgerCap());
            out.add(new News(Kind.INCIDENT, n.id, other.id, null, inc.id()));
        }
    }

    /** Chance to make a proposal on a day: {@link #PROPOSE_CHANCE} x the propose_trade goal weight, within 0.05 to 0.95. */
    public static double proposeChance(final Content content, final Nation n)
    {
        // Government Phase 3: the Envoy's effectiveness and an envoy focus (government/Ministries).
        return MathUtil.clamp(PROPOSE_CHANCE * Goals.action(content, n, "propose_trade") * com.aexm.colonynations.government.Ministries.proposeMultiplier(
            n == null ? null : n.gov), 0.05, 0.95);
    }

    /** {@link #badChance}, raised by {@code n}'s raid weight when {@code other} is the weaker faction. */
    public static double raidChance(final WorldState state, final Content content, final Nation n, final Nation other)
    {
        final double base = badChance(n, other);
        final double w = Goals.action(content, n, "raid");
        if (w <= 1)
        {
            return base;
        }
        final int sn = FactionDirectory.strength(state, n);
        final int so = FactionDirectory.strength(state, other);
        return sn > 0 && so <= 0.75 * sn ? MathUtil.clamp(base * w, 0.2, 0.9) : base;
    }

    /** Chance that an incident between two rulers is a bad one. */
    public static double badChance(final Nation x, final Nation y)
    {
        int restless = 0;
        int calm = 0;
        for (final Nation n : new Nation[] {x, y})
        {
            for (final String p : n.personalities)
            {
                if (RESTLESS.contains(p))
                {
                    restless++;
                }
                if (CALM.contains(p))
                {
                    calm++;
                }
            }
        }
        return MathUtil.clamp(0.5 + INCIDENT_SHIFT * restless - INCIDENT_SHIFT * calm, 0.2, 0.8);
    }

    /** Weekly trade between the capitals of AI partners with a trade agreement (or an alliance), without an embargo. */
    static void trade(final WorldState state, final Content content, final long day, final List<News> out, final Index index)
    {
        for (final Relation r : state.relations.values())
        {
            if (!bothAi(state, r) || r.embargo || !index.covers(content, r.a, r.b, "trade_agreement", day))
            {
                continue;
            }
            final Settlement x = state.settlement(state.nation(r.a).capital);
            final Settlement y = state.settlement(state.nation(r.b).capital);
            if (x == null || y == null)
            {
                continue;
            }
            final double value = exchange(x, y) + exchange(y, x);
            if (value > 0)
            {
                Market.recordTrade(r, value, day);
                out.add(new News(Kind.TRADE, r.a, r.b, null, String.valueOf(MathUtil.round2(value))));
            }
        }
    }

    /** Moves what {@code from} can spare to {@code to} where it is needed; returns the value in currency. */
    static double exchange(final Settlement from, final Settlement to)
    {
        double value = 0;
        for (final Resource res : Resource.values())
        {
            if (to.need(res) <= 0)
            {
                continue;
            }
            final double units = Math.min(TRADE_UNITS, Math.min(Market.available(from, res), Market.room(to, res)));
            if (units <= 0)
            {
                continue;
            }
            from.setStock(res, MathUtil.round2(from.stock(res) - units));
            Market.refresh(from, res);
            Market.received(to, res, units);
            value += units * 16 * Projects.referencePrice(res);
        }
        return value;
    }

    static News news(final Treaties.Change c, final String by)
    {
        final Kind k = switch (c.kind())
        {
            case SIGNED -> Kind.SIGNED;
            case RENEWED -> Kind.RENEWED;
            case BROKEN -> Kind.BROKEN;
            case EXPIRED -> Kind.EXPIRED;
            case LAPSED -> Kind.LAPSED;
            case WITHDRAWN -> Kind.WITHDRAWN;
        };
        return new News(k, c.treaty().a, c.treaty().b, c.treaty().type, c.by() == null ? by : c.by());
    }

    /** Treaty changes from the shared daily expiry (Treaties.expire) between two AI nations, as news. */
    public static News news(final Treaties.Change c)
    {
        return news(c, c.by());
    }

    static String signed(final double v)
    {
        final long r = Math.round(v);
        return r > 0 ? "+" + r : String.valueOf(r);
    }
}
