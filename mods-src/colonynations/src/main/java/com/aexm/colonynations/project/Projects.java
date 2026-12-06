package com.aexm.colonynations.project;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.ProjectDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.trade.Caravans;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Joint projects between a player nation and an AI nation (spec Workstream C; Phase 5, docs/14-phase-5.md with the
 * worked examples). Pure rules: no Minecraft classes, so everything here is unit tested ({@code ProjectsTest}).
 * <pre>
 *   proposal   U = V_terms + V_relation + V_needs - V_risk - V_burden - threshold      (B3 plus the cost split)
 *              V_burden = 20 x (their share - 0.5)        their share = 1 - your share (40, 50, 60 or 70 percent)
 *              refused before scoring: embargo, same type already there, 2 projects open, standing, required treaty,
 *              they cannot pay half their share from their towns' spare stock today
 *   counter    refused on value: they offer the smallest larger share of yours that makes U &gt;= 0 (open 10 days)
 *   funding    owed = cost x share (x 0.8 between allies); you deliver goods from your warehouse by caravan; they pay
 *              from their towns' spare stock (above a week's use) every day; deadline fundingDays (28)
 *   renege     at the deadline a side below 100%: you: trust -15, opinion -20 fading over 60 days, they keep what
 *              was delivered; they: your delivered goods come back
 *   building   buildDays after it is fully funded (simulated); completion is a kept agreement
 *   upkeep     every 7 days, split like the cost; a missed week: condition -0.25, benefits paused; at 0 abandoned
 * </pre>
 * Goods count by value: an item is worth {@code basePrice / (16 x reference price of its resource)} units, so 16
 * cobblestone are one unit of stone and 16 bricks five ({@link #unitsOf}).
 */
public final class Projects
{
    /** Your share of the cost, in percent, that you can offer. */
    public static final int[] SHARES = {40, 50, 60, 70};
    public static final int OFFER_DAYS = 10;
    /** Projects between one pair that are not finished yet (negotiating, funding, building). */
    public static final int MAX_OPEN = 2;
    public static final double BURDEN_WEIGHT = 20;
    /** They must be able to pay this part of their share from today's spare stock to agree. */
    public static final double AFFORD_SHARE = 0.5;
    public static final int UPKEEP_DAYS = 7;
    public static final double DECAY_PER_MISS = 0.25;
    public static final int RENEGE_DAYS = 60;
    public static final double LEAVE_OPINION = -10;
    public static final int LEAVE_DAYS = 30;
    public static final double NEGLECT_OPINION = -5;
    public static final int NEGLECT_DAYS = 30;
    public static final double PRESTIGE_MAX = 10;
    /** Food units the AI puts into a shared granary each week, if it has them spare. */
    public static final double GRANARY_TOPUP = 10;
    /** Distance multiplier of a bridge or harbor without its own. */
    public static final double DEFAULT_CROSSING = 0.75;
    public static final String RENEGE_REASON = "colonynations.modifier.reneged_project";
    public static final String LEAVE_REASON = "colonynations.modifier.left_project";
    public static final String NEGLECT_REASON = "colonynations.modifier.neglected_project";
    public static final String PRESTIGE_REASON = "colonynations.modifier.prestige";
    public static final String CANNOT_AFFORD = "colonynations.reason.cannot_afford";
    public static final String TOO_MANY = "colonynations.reason.too_many_projects";
    public static final String EXISTS = "colonynations.reason.project_exists";

    /** Price per item of the good one unit is made of (16 items): wheat, log, cobblestone, coal, wool, pumpkin pie. */
    private static final Map<Resource, Double> REFERENCE_PRICE = new EnumMap<>(Resource.class);

    static
    {
        REFERENCE_PRICE.put(Resource.FOOD, 0.05);
        REFERENCE_PRICE.put(Resource.WOOD, 0.10);
        REFERENCE_PRICE.put(Resource.STONE, 0.02);
        REFERENCE_PRICE.put(Resource.ORE, 0.07);
        REFERENCE_PRICE.put(Resource.GOODS, 0.10);
        REFERENCE_PRICE.put(Resource.LUXURY, 0.25);
    }

    private Projects()
    {
    }

    // ------------------------------------------------------------------------------------------------ queries

    public static JointProject find(final WorldState state, final String id)
    {
        for (final JointProject p : state.projects)
        {
            if (p.id.equals(id))
            {
                return p;
            }
        }
        return null;
    }

    /** Projects between two nations (either order). */
    public static List<JointProject> between(final WorldState state, final String x, final String y)
    {
        final List<JointProject> out = new ArrayList<>();
        for (final JointProject p : state.projects)
        {
            if ((p.a.equals(x) && p.b.equals(y)) || (p.a.equals(y) && p.b.equals(x)))
            {
                out.add(p);
            }
        }
        return out;
    }

    /** Projects a nation takes part in. */
    public static List<JointProject> of(final WorldState state, final String nation)
    {
        final List<JointProject> out = new ArrayList<>();
        for (final JointProject p : state.projects)
        {
            if (p.a.equals(nation) || p.b.equals(nation))
            {
                out.add(p);
            }
        }
        return out;
    }

    public static boolean active(final JointProject p)
    {
        return p.stage == JointProject.Stage.COMPLETE;
    }

    /**
     * Government Phase 5 part 2 (design 20.1): whether {@code p}'s benefits work for {@code nation} now. A complete
     * project serves both sides, except while its two nations are at war: then only the side that holds it, and a
     * benefit between the two sides ({@code nation} null: caravan route, market fair, opinion) pauses.
     */
    public static boolean serves(final WorldState state, final JointProject p, final String nation)
    {
        return active(p) && (!com.aexm.colonynations.war.Sieges.contested(state, p) || nation != null && nation.equals(p.heldBy));
    }

    public static boolean open(final JointProject p)
    {
        return p.stage == JointProject.Stage.NEGOTIATING || p.stage == JointProject.Stage.FUNDING || p.stage == JointProject.Stage.BUILDING;
    }

    public static boolean alliance(final WorldState state, final Content content, final JointProject p, final long day)
    {
        return Treaties.covers(state, content, p.a, p.b, "alliance", day);
    }

    // ------------------------------------------------------------------------------------------------ value of goods

    public static double referencePrice(final Resource r)
    {
        return REFERENCE_PRICE.getOrDefault(r, 0.1);
    }

    /** Resource units that {@code items} of a good are worth to a project. */
    public static double unitsOf(final TradeGoodDef good, final int items)
    {
        final Resource r = Resource.byId(good.resource);
        if (r == null || items <= 0)
        {
            return 0;
        }
        return items * good.basePrice / (16.0 * referencePrice(r));
    }

    /** Items of a good needed to deliver {@code units} (rounded up). */
    public static int itemsFor(final TradeGoodDef good, final double units)
    {
        final Resource r = Resource.byId(good.resource);
        if (r == null || units <= 0 || good.basePrice <= 0)
        {
            return 0;
        }
        return (int) Math.ceil(units * 16.0 * referencePrice(r) / good.basePrice - 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ proposal

    /**
     * Territory Phase 4 (spec 03 section 4.1 "adjacency makes joint projects (roads, bridges, border markets) more
     * valuable"; docs/territory/design.md section 10.3): the extra value, in utility points, of a border project between
     * two factions. Set by the territory service; 0 while territory is off.
     */
    public static volatile java.util.function.ToDoubleBiFunction<String, String> borderValue = (a, b) -> 0;

    /** What the evaluation needs to know about the world (built by {@link #context}). */
    public interface Context
    {
        /** Extra value of a border project with this partner (shared border); 0 by default. */
        default double borderValue()
        {
            return 0;
        }

        boolean hasTreaty(String type);

        double neediest();

        /** Spare units of a resource over all the AI nation's towns. */
        double spare(Resource r);

        /** Unfinished projects between the pair. */
        int open();

        /** A project of this type between the pair (any stage). */
        boolean hasType(String type);

        boolean alliance();
    }

    public record Evaluation(boolean accepted, double utility, double terms, double relation, double needs, double risk, double burden,
                             double threshold, String reason, int counterShare)
    {
        /** -1 refuse, 0 hesitant (within 3 of the threshold), +1 likely, as for treaties. */
        public int hint()
        {
            if (utility >= 3)
            {
                return 1;
            }
            return utility >= -3 ? 0 : -1;
        }
    }

    public static Context context(final WorldState state, final Content content, final Nation self, final Nation ai, final long day)
    {
        final List<JointProject> pair = between(state, self.id, ai.id);
        return new Context()
        {
            @Override
            public boolean hasTreaty(final String type)
            {
                return Treaties.covers(state, content, self.id, ai.id, type, day);
            }

            @Override
            public double neediest()
            {
                return com.aexm.colonynations.diplomacy.Diplomacy.neediest(state, ai);
            }

            @Override
            public double spare(final Resource r)
            {
                double sum = 0;
                for (final Settlement s : towns(state, ai.id))
                {
                    sum += Projects.spare(s, r);
                }
                return sum;
            }

            @Override
            public int open()
            {
                return (int) pair.stream().filter(Projects::open).count();
            }

            @Override
            public boolean hasType(final String type)
            {
                return pair.stream().anyMatch(p -> p.type.equals(type));
            }

            @Override
            public boolean alliance()
            {
                return Treaties.covers(state, content, self.id, ai.id, "alliance", day);
            }

            @Override
            public double borderValue()
            {
                return borderValue.applyAsDouble(self.id, ai.id);
            }
        };
    }

    /**
     * How {@code ai} judges a project of type {@code def} when the player offers to pay {@code sharePct} percent.
     * {@code opinion} and {@code trust} are its view of the player's nation (Diplomacy.view).
     */
    public static Evaluation evaluate(final Nation ai, final ProjectDef def, final int sharePct, final double opinion, final double trust,
                                      final boolean embargo, final Content content, final double aggressiveness, final Context ctx)
    {
        final GovernmentDef gov = content.governments.get(ai.government);
        final double threshold = (gov == null ? 6.0 : gov.acceptanceThreshold) * aggressiveness;
        if (embargo)
        {
            return refuse(ProposalEvaluator.Reason.EMBARGO.key, threshold);
        }
        if (ctx.hasType(def.id))
        {
            return refuse(EXISTS, threshold);
        }
        if (ctx.open() >= MAX_OPEN)
        {
            return refuse(TOO_MANY, threshold);
        }
        final Standing standing = Standing.of(opinion, trust);
        final Standing needed = Standing.byId(def.requiresStanding);
        if (needed != null && !standing.atLeast(needed))
        {
            return refuse(ProposalEvaluator.Reason.STANDING_TOO_LOW.key, threshold);
        }
        if (def.requiresTreaty != null && !ctx.hasTreaty(def.requiresTreaty))
        {
            return refuse(ProposalEvaluator.Reason.MISSING_PREREQUISITE.key, threshold);
        }
        final double theirShare = 1 - sharePct / 100.0;
        if (!affordable(def, theirShare, ctx))
        {
            return refuse(CANNOT_AFFORD, threshold);
        }
        // terms include a border project's value between neighbours (territory Phase 4)
        final double terms = ProposalEvaluator.termsValue(ai, def.factors, content) + (def.border ? ctx.borderValue() : 0);
        final double rel = ProposalEvaluator.relationValue(opinion, trust);
        final boolean helps = ProposalEvaluator.helpsNeeds(def.factors);
        final double needs = helps ? 8 * MathUtil.clamp(ctx.neediest(), 0, 1) : 0;
        final double risk = def.risk * (100 - trust) / 100.0;
        final double burden = BURDEN_WEIGHT * (theirShare - 0.5);
        final double u = terms + rel + needs - risk - burden - threshold;
        if (u >= 0)
        {
            return new Evaluation(true, MathUtil.round2(u), terms, rel, needs, risk, burden, threshold, ProposalEvaluator.Reason.ACCEPTED.key, 0);
        }
        String reason = ProposalEvaluator.Reason.LOW_VALUE.key;
        double worst = terms - threshold;
        if (rel < worst)
        {
            worst = rel;
            reason = ProposalEvaluator.Reason.DISLIKE.key;
        }
        if (-risk < worst)
        {
            worst = -risk;
            reason = ProposalEvaluator.Reason.DISTRUST.key;
        }
        if (-burden < worst)
        {
            reason = ProposalEvaluator.Reason.WANT_BETTER_TERMS.key;
        }
        int counter = 0;
        for (final int s : SHARES)
        {
            if (s > sharePct && u + BURDEN_WEIGHT * (s - sharePct) / 100.0 >= 0 && affordable(def, 1 - s / 100.0, ctx))
            {
                counter = s;
                break;
            }
        }
        return new Evaluation(false, MathUtil.round2(u), terms, rel, needs, risk, burden, threshold, reason, counter);
    }

    private static boolean affordable(final ProjectDef def, final double theirShare, final Context ctx)
    {
        for (final var e : def.cost.entrySet())
        {
            final Resource r = Resource.byId(e.getKey());
            final double owed = e.getValue() * theirShare * (ctx.alliance() ? Funding.ALLIANCE_DISCOUNT : 1.0);
            if (r != null && ctx.spare(r) + 1e-9 < AFFORD_SHARE * owed)
            {
                return false;
            }
        }
        return true;
    }

    private static Evaluation refuse(final String reason, final double threshold)
    {
        return new Evaluation(false, -100, 0, 0, 0, 0, 0, threshold, reason, 0);
    }

    // ------------------------------------------------------------------------------------------------ site

    /** Where it is built: the AI town for "either", otherwise the midpoint of the colony and the town. */
    public static int[] site(final ProjectDef def, final Settlement home, final Settlement town)
    {
        final String rule = def.sites.isEmpty() ? "midpoint" : def.sites.get(0);
        if ("either".equals(rule) || home == null || !java.util.Objects.equals(home.dimension, town.dimension))
        {
            return new int[] {town.x, town.z};
        }
        return new int[] {(home.x + town.x) / 2, (home.z + town.z) / 2};
    }

    // ------------------------------------------------------------------------------------------------ lifecycle

    /** Both agreed: funding starts today. */
    public static JointProject agree(final WorldState state, final ProjectDef def, final String playerNation, final String aiNation, final String town,
                                     final int colonyId, final String dimension, final String player, final String playerName, final int sharePct,
                                     final int[] site, final long day, final int ledgerCap)
    {
        final JointProject p = create(state, def, playerNation, aiNation, town, colonyId, dimension, player, playerName, sharePct, site, day);
        startFunding(state, def, p, day, ledgerCap);
        return p;
    }

    /** They answered with another split: the offer stands for {@link #OFFER_DAYS} days. */
    public static JointProject counter(final WorldState state, final ProjectDef def, final String playerNation, final String aiNation, final String town,
                                       final int colonyId, final String dimension, final String player, final String playerName,
                                       final int counterShare, final int[] site, final long day, final int ledgerCap)
    {
        final JointProject p = create(state, def, playerNation, aiNation, town, colonyId, dimension, player, playerName, counterShare, site, day);
        p.stage = JointProject.Stage.NEGOTIATING;
        p.offerUntilDay = day + OFFER_DAYS;
        log(state, p, day, "colonynations.ledger.project_counter", List.of(Ledger.nation(p.b), Ledger.project(p.type), String.valueOf(counterShare)),
            ledgerCap);
        return p;
    }

    public static void acceptOffer(final WorldState state, final ProjectDef def, final JointProject p, final long day, final int ledgerCap)
    {
        if (p.stage == JointProject.Stage.NEGOTIATING)
        {
            startFunding(state, def, p, day, ledgerCap);
        }
    }

    public static void decline(final WorldState state, final JointProject p, final long day, final int ledgerCap)
    {
        if (state.projects.remove(p))
        {
            log(state, p, day, "colonynations.ledger.project_declined", List.of(Ledger.project(p.type), Ledger.nation(p.b)), ledgerCap);
        }
    }

    private static JointProject create(final WorldState state, final ProjectDef def, final String playerNation, final String aiNation,
                                       final String town, final int colonyId, final String dimension, final String player,
                                       final String playerName, final int sharePct, final int[] site, final long day)
    {
        final JointProject p = new JointProject();
        p.id = state.newId("p");
        p.type = def.id;
        p.a = playerNation;
        p.b = aiNation;
        p.town = town;
        p.colonyId = colonyId;
        p.dimension = dimension;
        p.siteDimension = dimension;
        p.siteX = site[0];
        p.siteZ = site[1];
        p.player = player;
        p.playerName = playerName;
        p.shareA = sharePct / 100.0;
        p.proposedDay = day;
        state.projects.add(p);
        return p;
    }

    private static void startFunding(final WorldState state, final ProjectDef def, final JointProject p, final long day, final int ledgerCap)
    {
        p.stage = JointProject.Stage.FUNDING;
        p.offerUntilDay = -1;
        p.fundingDeadlineDay = day + Math.max(1, def.fundingDays);
        log(state, p, day, "colonynations.ledger.project_agreed", List.of(Ledger.project(p.type), Ledger.nation(p.b),
            String.valueOf(Math.round(p.shareA * 100)), String.valueOf(p.fundingDeadlineDay - day)), ledgerCap);
    }

    /** Units a party still owes of a resource. */
    public static double remaining(final ProjectDef def, final JointProject p, final String party, final String resource, final boolean alliance)
    {
        final double paid = p.paid.getOrDefault(party, Map.of()).getOrDefault(resource, 0.0);
        return Math.max(0, Funding.owed(def, p, party, resource, alliance) - paid);
    }

    public static double paid(final JointProject p, final String party, final String resource)
    {
        return p.paid.getOrDefault(party, Map.of()).getOrDefault(resource, 0.0);
    }

    /** Adds a delivery to a party's account. */
    public static void credit(final JointProject p, final String party, final String resource, final double units)
    {
        p.paid.computeIfAbsent(party, k -> new LinkedHashMap<>()).merge(resource, units, Double::sum);
    }

    /** Spare units a town has of a resource: stock above a week of its own use. */
    public static double spare(final Settlement s, final Resource r)
    {
        return Math.max(0, s.stock(r) - Market.keep(s, r));
    }

    /** The AI nation's towns that can pay, the project's town first. */
    static List<Settlement> towns(final WorldState state, final String nation, final String first)
    {
        final List<Settlement> out = new ArrayList<>();
        final Settlement f = first == null ? null : state.settlement(first);
        if (f != null && nation.equals(f.nation) && f.state != SettlementState.RUIN && !f.playerOwned)
        {
            out.add(f);
        }
        for (final Settlement s : state.settlements.values())
        {
            if (s != f && nation.equals(s.nation) && s.state != SettlementState.RUIN && !s.playerOwned)
            {
                out.add(s);
            }
        }
        return out;
    }

    static List<Settlement> towns(final WorldState state, final String nation)
    {
        return towns(state, nation, null);
    }

    /** Takes up to {@code units} of spare stock from the AI nation's towns. Returns what was taken. */
    static double takeFromTowns(final WorldState state, final JointProject p, final Resource r, final double units)
    {
        double left = units;
        for (final Settlement s : towns(state, p.b, p.town))
        {
            if (left <= 1e-9)
            {
                break;
            }
            final double x = Math.min(left, spare(s, r));
            if (x > 0)
            {
                s.setStock(r, s.stock(r) - x);
                Market.refresh(s, r);
                left -= x;
            }
        }
        return units - Math.max(0, left);
    }

    /** The AI pays what it can of what it still owes, from its towns' spare stock. Returns units paid by resource. */
    public static Map<String, Double> aiPays(final WorldState state, final ProjectDef def, final JointProject p, final boolean alliance)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final String res : def.cost.keySet())
        {
            final Resource r = Resource.byId(res);
            final double owe = remaining(def, p, p.b, res, alliance);
            if (r == null || owe <= 1e-9)
            {
                continue;
            }
            final double got = takeFromTowns(state, p, r, owe);
            if (got > 0)
            {
                credit(p, p.b, res, got);
                out.put(res, got);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ the day

    public enum Event
    {
        OFFER_EXPIRED,
        FUNDED,
        RENEGED_PLAYER,
        RENEGED_AI,
        COMPLETED,
        UPKEEP_DUE
    }

    public record Change(JointProject project, Event event)
    {
    }

    /**
     * One day for every project. {@code fundsOnTheRoad} tells whether the player still has deliveries on the way to a
     * project (its deadline waits for them). Upkeep is only reported (UPKEEP_DUE): the caller takes the player's part
     * from the warehouse and calls {@link #settleUpkeep}. Then call {@link #syncModifiers}.
     */
    public static List<Change> onNewDay(final WorldState state, final Content content, final long day, final Predicate<JointProject> fundsOnTheRoad,
                                        final int ledgerCap)
    {
        final List<Change> out = new ArrayList<>();
        for (final JointProject p : List.copyOf(state.projects))
        {
            final ProjectDef def = content.projects.get(p.type);
            if (def == null)
            {
                continue;
            }
            final boolean alliance = alliance(state, content, p, day);
            switch (p.stage)
            {
                case NEGOTIATING -> {
                    if (day >= p.offerUntilDay)
                    {
                        state.projects.remove(p);
                        log(state, p, day, "colonynations.ledger.project_offer_expired", List.of(Ledger.project(p.type), Ledger.nation(p.b)), ledgerCap);
                        out.add(new Change(p, Event.OFFER_EXPIRED));
                    }
                }
                case FUNDING -> {
                    aiPays(state, def, p, alliance);
                    if (Funding.fullyFunded(def, p, alliance))
                    {
                        p.stage = JointProject.Stage.BUILDING;
                        p.buildStartDay = day;
                        p.buildProgress = 0;
                        log(state, p, day, "colonynations.ledger.project_funded", List.of(Ledger.project(p.type), Ledger.nation(p.b),
                            String.valueOf(def.buildDays)), ledgerCap);
                        out.add(new Change(p, Event.FUNDED));
                    }
                    else if (day >= p.fundingDeadlineDay && !fundsOnTheRoad.test(p))
                    {
                        final String who = Funding.reneged(def, p, day, alliance);
                        if (p.a.equals(who))
                        {
                            renegePlayer(state, p, day, ledgerCap);
                            out.add(new Change(p, Event.RENEGED_PLAYER));
                        }
                        else if (p.b.equals(who))
                        {
                            state.projects.remove(p);
                            final Nation n = state.nation(p.b);
                            if (n != null)
                            {
                                n.treatiesBroken++;
                            }
                            log(state, p, day, "colonynations.ledger.project_reneged_ai", List.of(Ledger.nation(p.b), Ledger.project(p.type)), ledgerCap);
                            out.add(new Change(p, Event.RENEGED_AI));
                        }
                    }
                }
                case BUILDING -> {
                    p.buildProgress = MathUtil.clamp((day - p.buildStartDay) / (double) Math.max(1, def.buildDays), 0, 1);
                    if (p.buildProgress >= 1 - 1e-9)
                    {
                        complete(state, content, def, p, day, ledgerCap);
                        out.add(new Change(p, Event.COMPLETED));
                    }
                }
                case COMPLETE, DECAYING -> {
                    granaryDay(state, def, p);
                    if (day >= p.nextUpkeepDay)
                    {
                        out.add(new Change(p, Event.UPKEEP_DUE));
                    }
                }
                default -> {
                }
            }
        }
        return out;
    }

    private static void complete(final WorldState state, final Content content, final ProjectDef def, final JointProject p, final long day,
                                 final int ledgerCap)
    {
        p.stage = JointProject.Stage.COMPLETE;
        p.buildProgress = 1;
        p.completeDay = day;
        p.nextUpkeepDay = day + UPKEEP_DAYS;
        p.condition = 1;
        final JsonObject granary = benefit(def, "famine_reserve");
        if (granary != null)
        {
            final double food = paid(p, p.a, "food") + paid(p, p.b, "food");
            p.reserve = Math.min(number(granary, "amount", 200), food);
        }
        final Relation r = state.relationOrCreate(p.a, p.b);
        Relations.agreementKept(r);
        for (final String id : List.of(p.a, p.b))
        {
            final Nation n = state.nation(id);
            if (n != null)
            {
                n.treatiesKept++;
            }
        }
        log(state, p, day, "colonynations.ledger.project_complete", List.of(Ledger.project(p.type), Ledger.nation(p.b)), ledgerCap);
    }

    /** The player failed to fund in time (or left during funding): a broken agreement. */
    public static void renegePlayer(final WorldState state, final JointProject p, final long day, final int ledgerCap)
    {
        state.projects.remove(p);
        final Relation r = state.relationOrCreate(p.a, p.b);
        Relations.stackModifier(r, new OpinionModifier(RENEGE_REASON, Funding.RENEGE_OPINION, day, day + RENEGE_DAYS, OpinionModifier.Mode.DECAY), 3);
        Relations.agreementBroken(r, Funding.RENEGE_TRUST);
        final Nation n = state.nation(p.a);
        if (n != null)
        {
            n.treatiesBroken++;
        }
        log(state, p, day, "colonynations.ledger.project_reneged", List.of(Ledger.project(p.type), Ledger.nation(p.b)), ledgerCap);
    }

    /**
     * The player leaves a project. Negotiating: declined. Funding: reneging. Building or done: opinion -10 fading
     * over 30 days; what was built is left to them.
     */
    public static void leave(final WorldState state, final JointProject p, final long day, final int ledgerCap)
    {
        switch (p.stage)
        {
            case NEGOTIATING -> decline(state, p, day, ledgerCap);
            case FUNDING -> renegePlayer(state, p, day, ledgerCap);
            default -> {
                state.projects.remove(p);
                final Relation r = state.relationOrCreate(p.a, p.b);
                Relations.addModifier(r, new OpinionModifier(LEAVE_REASON, LEAVE_OPINION, day, day + LEAVE_DAYS, OpinionModifier.Mode.DECAY));
                log(state, p, day, "colonynations.ledger.project_left", List.of(Ledger.project(p.type), Ledger.nation(p.b)), ledgerCap);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ upkeep

    /** Units per resource a party owes each week. */
    public static Map<String, Double> upkeepShare(final ProjectDef def, final JointProject p, final String party)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        final double share = Funding.share(p, party);
        for (final var e : def.upkeepPerWeek.entrySet())
        {
            out.put(e.getKey(), e.getValue() * share);
        }
        return out;
    }

    public enum Upkeep
    {
        PAID,
        PLAYER_MISSED,
        AI_MISSED,
        BOTH_MISSED,
        ABANDONED
    }

    /** Settles a week's upkeep: the AI pays its part from spare stock, or misses it as a whole. */
    public static Upkeep settleUpkeep(final WorldState state, final Content content, final JointProject p, final boolean playerPaid, final long day,
                                      final int ledgerCap)
    {
        final ProjectDef def = content.projects.get(p.type);
        p.nextUpkeepDay = day + UPKEEP_DAYS;
        boolean aiPaid = true;
        final Map<String, Double> due = def == null ? Map.of() : upkeepShare(def, p, p.b);
        for (final var e : due.entrySet())
        {
            final Resource r = Resource.byId(e.getKey());
            double spare = 0;
            for (final Settlement s : towns(state, p.b, p.town))
            {
                spare += r == null ? 0 : spare(s, r);
            }
            if (r != null && spare + 1e-9 < e.getValue())
            {
                aiPaid = false;
            }
        }
        if (aiPaid)
        {
            for (final var e : due.entrySet())
            {
                final Resource r = Resource.byId(e.getKey());
                if (r != null)
                {
                    takeFromTowns(state, p, r, e.getValue());
                }
            }
            final JsonObject granary = def == null ? null : benefit(def, "famine_reserve");
            if (granary != null && p.town != null && state.settlement(p.town) != null)
            {
                final Settlement t = state.settlement(p.town);
                final double room = Math.max(0, number(granary, "amount", 200) - p.reserve);
                final double add = Math.min(Math.min(GRANARY_TOPUP, room), spare(t, Resource.FOOD));
                if (add > 0)
                {
                    t.setStock(Resource.FOOD, t.stock(Resource.FOOD) - add);
                    Market.refresh(t, Resource.FOOD);
                    p.reserve += add;
                }
            }
        }
        if (playerPaid && aiPaid)
        {
            p.condition = Math.min(1, p.condition + DECAY_PER_MISS);
            p.stage = JointProject.Stage.COMPLETE;
            return Upkeep.PAID;
        }
        p.condition = MathUtil.round2(p.condition - DECAY_PER_MISS);
        p.stage = JointProject.Stage.DECAYING;
        if (!playerPaid)
        {
            Relations.addModifier(state.relationOrCreate(p.a, p.b),
                new OpinionModifier(NEGLECT_REASON, NEGLECT_OPINION, day, day + NEGLECT_DAYS, OpinionModifier.Mode.DECAY));
        }
        final String who = !playerPaid && !aiPaid ? "both" : !playerPaid ? "player" : "ai";
        log(state, p, day, "colonynations.ledger.project_upkeep_missed_" + who, List.of(Ledger.project(p.type), Ledger.nation(p.b)), ledgerCap);
        if (p.condition <= 1e-9)
        {
            state.projects.remove(p);
            p.stage = JointProject.Stage.ABANDONED;
            log(state, p, day, "colonynations.ledger.project_abandoned", List.of(Ledger.project(p.type), Ledger.nation(p.b)), ledgerCap);
            return Upkeep.ABANDONED;
        }
        return !playerPaid && !aiPaid ? Upkeep.BOTH_MISSED : !playerPaid ? Upkeep.PLAYER_MISSED : Upkeep.AI_MISSED;
    }

    // ------------------------------------------------------------------------------------------------ benefits

    public static JsonObject benefit(final ProjectDef def, final String type)
    {
        for (final JsonObject b : def.benefits)
        {
            if (b.has("type") && type.equals(b.get("type").getAsString()))
            {
                return b;
            }
        }
        return null;
    }

    public static double number(final JsonObject o, final String key, final double fallback)
    {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() && o.get(key).getAsJsonPrimitive().isNumber() ? o.get(key).getAsDouble() : fallback;
    }

    /** Active projects between two nations with a benefit of this type, with the benefit. */
    private static List<JsonObject> activeBenefits(final WorldState state, final Content content, final List<JointProject> projects, final String type)
    {
        final List<JsonObject> out = new ArrayList<>();
        for (final JointProject p : projects)
        {
            final ProjectDef def = content.projects.get(p.type);
            final JsonObject b = def == null || !serves(state, p, null) ? null : benefit(def, type);
            if (b != null)
            {
                out.add(b);
            }
        }
        return out;
    }

    /** What finished projects between two nations do to caravans and envoys between them. */
    public static Caravans.Route route(final WorldState state, final Content content, final String x, final String y)
    {
        final List<JointProject> pair = between(state, x, y);
        double speed = 1;
        double risk = 1;
        double distance = 1;
        for (final JsonObject b : activeBenefits(state, content, pair, "caravan_speed"))
        {
            speed = Math.max(speed, number(b, "multiplier", 1));
        }
        for (final JsonObject b : activeBenefits(state, content, pair, "caravan_risk"))
        {
            risk = Math.min(risk, number(b, "multiplier", 1));
        }
        for (final JsonObject b : activeBenefits(state, content, pair, "route_water"))
        {
            distance = Math.min(distance, number(b, "multiplier", DEFAULT_CROSSING));
        }
        return new Caravans.Route(speed, risk, distance);
    }

    /** Market fair: the price multiplier on its fair days (every periodDays, for durationDays, from completion), else 1. */
    public static double fair(final WorldState state, final Content content, final String x, final String y, final long day)
    {
        double out = 1;
        for (final JointProject p : between(state, x, y))
        {
            final ProjectDef def = content.projects.get(p.type);
            final JsonObject b = def == null || !serves(state, p, null) ? null : benefit(def, "price_multiplier");
            if (b == null)
            {
                continue;
            }
            final long period = Math.max(1, (long) number(b, "periodDays", 14));
            final long duration = Math.max(1, (long) number(b, "durationDays", 3));
            if (Math.floorMod(day - p.completeDay, period) < duration)
            {
                out = Math.min(out, number(b, "multiplier", 1));
            }
        }
        return out;
    }

    /** Days until the next fair day of the pair (0 = today), or -1 without a market fair. */
    public static long nextFair(final WorldState state, final Content content, final String x, final String y, final long day)
    {
        long best = -1;
        for (final JointProject p : between(state, x, y))
        {
            final ProjectDef def = content.projects.get(p.type);
            final JsonObject b = def == null || !serves(state, p, null) ? null : benefit(def, "price_multiplier");
            if (b == null)
            {
                continue;
            }
            final long period = Math.max(1, (long) number(b, "periodDays", 14));
            final long duration = Math.max(1, (long) number(b, "durationDays", 3));
            final long into = Math.floorMod(day - p.completeDay, period);
            final long wait = into < duration ? 0 : period - into;
            best = best < 0 ? wait : Math.min(best, wait);
        }
        return best;
    }

    /** Sum of an amount benefit over active projects built with an AI town (morale, defense). */
    public static double townBonus(final WorldState state, final Content content, final String settlementId, final String type)
    {
        double sum = 0;
        for (final JointProject p : state.projects)
        {
            if (settlementId.equals(p.town))
            {
                final ProjectDef def = content.projects.get(p.type);
                final JsonObject b = def == null || !serves(state, p, p.b) ? null : benefit(def, type);
                sum += number(b, "amount", 0);
            }
        }
        return sum;
    }

    /** Prestige of a player nation: sum over its active projects, at most {@link #PRESTIGE_MAX}. */
    public static double prestige(final WorldState state, final Content content, final String playerNation)
    {
        double sum = 0;
        for (final JointProject p : state.projects)
        {
            if (playerNation.equals(p.a))
            {
                final ProjectDef def = content.projects.get(p.type);
                final JsonObject b = def == null || !serves(state, p, p.a) ? null : benefit(def, "prestige");
                sum += number(b, "amount", 0);
            }
        }
        return Math.min(PRESTIGE_MAX, sum);
    }

    /** Research speed multiplier for a player nation's colonies (the best academy). */
    public static double research(final WorldState state, final Content content, final String playerNation)
    {
        double best = 1;
        for (final JointProject p : state.projects)
        {
            if (playerNation.equals(p.a))
            {
                final ProjectDef def = content.projects.get(p.type);
                final JsonObject b = def == null || !serves(state, p, p.a) ? null : benefit(def, "research_speed");
                best = Math.max(best, number(b, "multiplier", 1));
            }
        }
        return best;
    }

    /** True when a player colony has an active project with a raid warning (watchtower line). */
    public static boolean raidWarning(final WorldState state, final Content content, final String playerNation, final int colonyId)
    {
        for (final JointProject p : state.projects)
        {
            if (playerNation.equals(p.a) && p.colonyId == colonyId)
            {
                final ProjectDef def = content.projects.get(p.type);
                if (def != null && serves(state, p, p.a) && benefit(def, "raid_warning") != null)
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** Shared granary: the AI town takes food from the store when it has less than a week's use. */
    static void granaryDay(final WorldState state, final ProjectDef def, final JointProject p)
    {
        if (!serves(state, p, p.b) || benefit(def, "famine_reserve") == null || p.reserve <= 0 || p.town == null)
        {
            return;
        }
        final Settlement t = state.settlement(p.town);
        if (t == null || t.state == SettlementState.RUIN)
        {
            return;
        }
        final double lack = Market.keep(t, Resource.FOOD) - t.stock(Resource.FOOD);
        if (lack > 0)
        {
            final double x = Math.min(lack, p.reserve);
            t.setStock(Resource.FOOD, t.stock(Resource.FOOD) + x);
            Market.refresh(t, Resource.FOOD);
            p.reserve -= x;
        }
    }

    /** The player takes food from a shared granary. Returns the units taken. */
    public static double draw(final JointProject p, final double units)
    {
        final double x = Math.max(0, Math.min(units, p.reserve));
        p.reserve -= x;
        return x;
    }

    /** Opinion reasons that projects give (data) plus prestige: the modifiers {@link #syncModifiers} owns. */
    static Set<String> projectReasons(final Content content)
    {
        final Set<String> out = new HashSet<>();
        out.add(PRESTIGE_REASON);
        for (final ProjectDef def : content.projects.values())
        {
            for (final JsonObject b : def.benefits)
            {
                if (b.has("type") && "opinion".equals(b.get("type").getAsString()) && b.has("reason"))
                {
                    out.add(b.get("reason").getAsString());
                }
            }
        }
        return out;
    }

    /**
     * Keeps the opinion modifiers of finished projects in step with their stage: present (fixed, no end) while a
     * project is COMPLETE, gone while it decays or once it is gone. Prestige is added toward every AI nation that has
     * a relation with the player nation.
     */
    public static void syncModifiers(final WorldState state, final Content content, final long day)
    {
        final Set<String> owned = projectReasons(content);
        for (final Relation r : state.relations.values())
        {
            final Map<String, Double> want = new LinkedHashMap<>();
            for (final JointProject p : between(state, r.a, r.b))
            {
                final ProjectDef def = content.projects.get(p.type);
                if (def == null || !serves(state, p, null))
                {
                    continue;
                }
                for (final JsonObject b : def.benefits)
                {
                    if (b.has("type") && "opinion".equals(b.get("type").getAsString()) && b.has("reason"))
                    {
                        want.merge(b.get("reason").getAsString(), number(b, "amount", 0), Double::sum);
                    }
                }
            }
            final Nation x = state.nation(r.a);
            final Nation y = state.nation(r.b);
            if (x != null && y != null && x.isAi() != y.isAi())
            {
                final double prestige = prestige(state, content, x.isAi() ? y.id : x.id);
                if (prestige > 0)
                {
                    want.put(PRESTIGE_REASON, prestige);
                }
            }
            r.modifiers.removeIf(m -> owned.contains(m.reason) && (!want.containsKey(m.reason) || want.get(m.reason) != m.amount));
            for (final var e : want.entrySet())
            {
                if (r.modifiers.stream().noneMatch(m -> m.reason.equals(e.getKey())))
                {
                    r.modifiers.add(new OpinionModifier(e.getKey(), e.getValue(), day, -1, OpinionModifier.Mode.FIXED));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ ledger

    static void log(final WorldState state, final JointProject p, final long day, final String key, final List<String> args, final int cap)
    {
        state.log(new LedgerEntry(day, p.a, p.b, key, args), cap);
    }
}
