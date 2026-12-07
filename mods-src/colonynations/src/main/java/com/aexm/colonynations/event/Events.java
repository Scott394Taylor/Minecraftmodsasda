package com.aexm.colonynations.event;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.EventDef;
import com.aexm.colonynations.data.ProjectDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.project.Projects;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.trade.Caravan;
import com.aexm.colonynations.trade.Contract;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.util.MathUtil;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Predicate;

/**
 * Diplomatic events (spec B5, Phase 6; docs/15-phase-6.md). Pure rules: when an event starts, which one, what each
 * choice does, and the default when nobody answers. {@code core/EventService} supplies the world (warehouse,
 * citizens, research) through {@link World}.
 * <pre>
 *   rate     : each day a player nation with fewer than maxOpenEvents open events gets one with chance
 *              p = min(0.9, eventFrequency / 7)        (frequency 1 = one event a week on average)
 *   which    : weighted by the event's weight among the events whose trigger fits a met AI nation today
 *              (same event with the same nation at most once in 30 days; one open event per nation)
 *   answer   : within responseDays; otherwise the default choice is applied on the due day
 *   amounts  : give/receive amounts are items of the resource's reference good (16 = one unit), by value
 * </pre>
 * Worked example (EventsTest): frequency 1, 700 days, every event answered on its first day: about 700/7 = 100
 * events (the test's seed gives the exact count; the binomial spread is +-9).
 */
public final class Events
{
    public static final int BASE_INTERVAL_DAYS = 7;
    public static final double MAX_DAILY_CHANCE = 0.9;
    public static final int REPEAT_DAYS = 30;
    public static final int KEEP_CLOSED = 30;
    public static final double BORDER_DISTANCE = 2000;
    /**
     * Territory Phase 4 (spec 03 section 4.1 "contested chunks generate Border Dispute events"): whether the player's
     * faction and an AI faction contest chunks of each other's land; set by the territory service, false without it.
     */
    public static volatile java.util.function.BiPredicate<String, String> contestedWith = (a, b) -> false;
    public static final int CARAVAN_DAYS = 14;
    public static final int REPUTATION_DAYS = 30;
    public static final int REPUTATION_STACK = 3;
    public static final double ITEMS_PER_UNIT = 16;
    public static final String CURRENCY = "currency";
    public static final String LEADER_CHANGE = "leader_change";
    public static final String REPUTATION_REASON = "colonynations.modifier.reputation";
    public static final String LINE = "colonynations.event.line.";

    public static final int GOOD = 1;
    public static final int NEUTRAL = 0;
    public static final int BAD = -1;

    /** What the rules need from the Minecraft world; {@code core/EventService} implements it, tests fake it. */
    public interface World
    {
        /** Reference items of {@code resource} (or currency items) the event's colony can give now. */
        int available(GameEvent e, String resource);

        /** Takes all of {@code items} (resource to reference items) or nothing; true when taken. */
        boolean take(GameEvent e, Map<String, Integer> items);

        /** Days goods take from the event's town to the colony (for the preview). */
        int travelDays(GameEvent e);

        /** Sends goods from the event's town to the colony; returns the days on the road, -1 when it cannot. */
        int send(GameEvent e, String resource, int items);

        /** Happiness of the colony's citizens, {@code amount} on the 0-100 morale scale, for {@code days}. */
        void morale(GameEvent e, double amount, int days);

        int freeBeds(GameEvent e);

        /** New citizens arrive; returns how many really joined. */
        int join(GameEvent e, int people);

        /** Research progress points for the colony (banked when nothing is being researched). */
        void research(GameEvent e, int points);
    }

    /** Settings the effects use. */
    public record Rules(double aggressiveness, Predicate<String> modLoaded, int ledgerCap)
    {
    }

    /** One line of a preview or an outcome: a translation key, ledger-style arguments and a tone (good, neutral, bad). */
    public record Line(String key, List<String> args, int tone)
    {
    }

    /** What a choice is missing: reference items needed and held. */
    public record Shortfall(String resource, int need, int have)
    {
    }

    /** An event that could start today. */
    public record Candidate(EventDef def, Nation nation, Settlement town, String third, String project, String treaty, double weight)
    {
    }

    /** Result of answering: the lines that happened, or the shortfall that stopped it; treaty changes to announce. */
    public record Result(boolean ok, List<Line> lines, List<Shortfall> shortfall, List<Treaties.Change> changes)
    {
    }

    private Events()
    {
    }

    // ------------------------------------------------------------------------------------------------ rate

    /** Chance that a player nation gets an event today. */
    public static double dailyChance(final double frequency)
    {
        return MathUtil.clamp(frequency / BASE_INTERVAL_DAYS, 0, MAX_DAILY_CHANCE);
    }

    public static int openFor(final WorldState state, final String playerNation)
    {
        int n = 0;
        for (final GameEvent e : state.events)
        {
            if (e.open() && playerNation.equals(e.playerNation))
            {
                n++;
            }
        }
        return n;
    }

    public static GameEvent openWith(final WorldState state, final String playerNation, final String nation)
    {
        for (final GameEvent e : state.events)
        {
            if (e.open() && playerNation.equals(e.playerNation) && nation.equals(e.nation))
            {
                return e;
            }
        }
        return null;
    }

    public static GameEvent find(final WorldState state, final String id)
    {
        for (final GameEvent e : state.events)
        {
            if (e.id.equals(id))
            {
                return e;
            }
        }
        return null;
    }

    /**
     * Today's roll for one player nation: null when it is at its open-event limit, the roll fails, or no event fits.
     * Uses one random number for the roll and one for the pick, so a fixed seed gives a fixed sequence.
     */
    public static GameEvent roll(final WorldState state, final Content content, final Nation player, final Settlement home, final long day,
                                 final double frequency, final int maxOpen, final SplittableRandom rng, final int ledgerCap)
    {
        if (openFor(state, player.id) >= maxOpen)
        {
            return null;
        }
        if (rng.nextDouble() >= dailyChance(frequency))
        {
            return null;
        }
        final List<Candidate> list = candidates(state, content, player, home, day);
        if (list.isEmpty())
        {
            return null;
        }
        final Map<Candidate, Double> weights = new LinkedHashMap<>();
        for (final Candidate c : list)
        {
            weights.put(c, c.weight());
        }
        final Candidate pick = com.aexm.colonynations.util.Rng.weighted(rng, weights);
        return pick == null ? null : fire(state, pick, player, home, day, ledgerCap);
    }

    /** Every event that fits today, for every met AI nation without an open event (leader changes are triggered, not rolled). */
    public static List<Candidate> candidates(final WorldState state, final Content content, final Nation player, final Settlement home,
                                             final long day)
    {
        final List<Candidate> out = new ArrayList<>();
        if (player.ownerUuid == null || home == null)
        {
            return out;
        }
        for (final Nation n : state.nations.values())
        {
            if (!n.isAi() || n.ended() || Diplomacy.insight(n, player.ownerUuid) < Diplomacy.MET || openWith(state, player.id, n.id) != null)
            {
                continue;
            }
            final Relation r = state.relation(player.id, n.id);
            if (r == null)
            {
                continue;
            }
            final Diplomacy.View v = Diplomacy.view(state, player, n, day);
            final Settlement nearest = nearestTown(state, n, home, s -> true);
            if (nearest == null)
            {
                continue;
            }
            for (final EventDef def : content.events.values())
            {
                if (def.weight <= 0 || LEADER_CHANGE.equals(def.trigger) || LEADER_CHANGE.equals(def.id))
                {
                    continue;
                }
                final Long last = r.events.get(def.id);
                if (last != null && day < last + REPEAT_DAYS)
                {
                    continue;
                }
                final Candidate c = fits(state, content, def, player, n, home, nearest, v, day);
                if (c != null)
                {
                    out.add(c);
                }
            }
        }
        return out;
    }

    /** Whether {@code def}'s trigger fits this nation today; a candidate with the town, third nation, project or treaty it is about. */
    static Candidate fits(final WorldState state, final Content content, final EventDef def, final Nation player, final Nation n,
                          final Settlement home, final Settlement nearest, final Diplomacy.View v, final long day)
    {
        final String trigger = def.trigger == null ? def.id : def.trigger;
        switch (trigger)
        {
            case "aid_request" -> {
                final Settlement t = nearestTown(state, n, home, s -> s.famineDays > 0 || s.need(Resource.FOOD) >= 0.3 || s.morale < 40);
                return t == null ? null : new Candidate(def, n, t, null, null, null, def.weight);
            }
            case "border_dispute" -> {
                final boolean near = home.dimension.equals(nearest.dimension) && distance(home, nearest) <= BORDER_DISTANCE
                    || contestedWith.test(player.id, n.id);
                return near && !v.standing().atLeast(Standing.FRIENDLY) ? new Candidate(def, n, nearest, null, null, null, def.weight) : null;
            }
            case "refugees" -> {
                final Settlement t = nearestTown(state, n, home, s -> s.population >= 4 && (s.famineDays > 0 || s.lowMoraleDays > 0 || s.morale < 35));
                return t == null ? null : new Candidate(def, n, t, null, null, null, def.weight);
            }
            case "caravan_attacked" -> {
                return tradesWith(state, player.id, n.id, day) ? new Candidate(def, n, nearest, null, null, null, def.weight) : null;
            }
            case "envoy_insulted" -> {
                return v.standing().atLeast(Standing.CORDIAL) ? null : new Candidate(def, n, nearest, null, null, null, def.weight);
            }
            case "festival", "scholar_exchange" -> {
                return v.standing().atLeast(Standing.CORDIAL) ? new Candidate(def, n, nearest, null, null, null, def.weight) : null;
            }
            case "project_overrun" -> {
                for (final JointProject p : Projects.between(state, player.id, n.id))
                {
                    final ProjectDef pd = content.projects.get(p.type);
                    if (p.stage == JointProject.Stage.BUILDING && pd != null && p.buildStartDay + pd.buildDays - day >= 2)
                    {
                        return new Candidate(def, n, nearest, null, p.id, null, def.weight);
                    }
                }
                return null;
            }
            case "third_party_dispute" -> {
                final Nation third = rival(state, n, player.ownerUuid, day);
                return third == null ? null : new Candidate(def, n, nearest, third.id, null, null, def.weight);
            }
            case "smuggling" -> {
                return Treaties.covers(state, content, player.id, n.id, "trade_agreement", day)
                    ? new Candidate(def, n, nearest, null, null, null, def.weight) : null;
            }
            case "treaty_renewal" -> {
                for (final Treaty t : Treaties.between(state, player.id, n.id, day))
                {
                    final TreatyDef td = content.treaties.get(t.type);
                    if (td != null && Treaties.canRenew(td, t, day) && t.expiresDay - day > def.responseDays)
                    {
                        return new Candidate(def, n, nearest, null, null, t.id, def.weight);
                    }
                }
                return null;
            }
            case "plague" -> {
                final Settlement t = nearestTown(state, n, home, s -> s.population >= 8);
                return t == null ? null : new Candidate(def, n, t, null, null, null, def.weight);
            }
            case "gift" -> {
                return v.opinion() >= 0 ? new Candidate(def, n, nearest, null, null, null, def.weight) : null;
            }
            default -> {
                // An event added by a datapack with a trigger this build does not know: it may come with any met nation.
                return new Candidate(def, n, nearest, null, null, null, def.weight);
            }
        }
    }

    /**
     * For {@code /colonynations events fire}: {@code def}'s event with nation {@code n} now, even when its trigger's
     * conditions are not met today. It still needs what the event is about: a joint project being built
     * (project_overrun), a running treaty (treaty_renewal) or another AI nation the player has heard of
     * (third_party_dispute); null when that is missing or the player has no colony.
     */
    public static Candidate forced(final WorldState state, final Content content, final EventDef def, final Nation player, final Nation n,
                                   final Settlement home, final long day)
    {
        if (player.ownerUuid == null || home == null)
        {
            return null;
        }
        final Settlement nearest = nearestTown(state, n, home, s -> true);
        if (nearest == null)
        {
            return null;
        }
        final String trigger = def.trigger == null ? def.id : def.trigger;
        if (!LEADER_CHANGE.equals(trigger))
        {
            final Candidate c = fits(state, content, def, player, n, home, nearest, Diplomacy.view(state, player, n, day), day);
            if (c != null)
            {
                return c;
            }
        }
        switch (trigger)
        {
            case "project_overrun" -> {
                for (final JointProject p : Projects.between(state, player.id, n.id))
                {
                    if (p.stage == JointProject.Stage.BUILDING)
                    {
                        return new Candidate(def, n, nearest, null, p.id, null, def.weight);
                    }
                }
                return null;
            }
            case "treaty_renewal" -> {
                final List<Treaty> ts = Treaties.between(state, player.id, n.id, day);
                return ts.isEmpty() ? null : new Candidate(def, n, nearest, null, null, ts.get(0).id, def.weight);
            }
            case "third_party_dispute" -> {
                Nation third = null;
                double worst = Double.MAX_VALUE;
                for (final Nation o : state.nations.values())
                {
                    if (o == n || !o.isAi() || o.ended() || !Diplomacy.knows(o, player.ownerUuid))
                    {
                        continue;
                    }
                    final Relation r = state.relation(n.id, o.id);
                    final double op = r == null ? 0 : Relations.opinion(r, day);
                    if (op < worst)
                    {
                        worst = op;
                        third = o;
                    }
                }
                return third == null ? null : new Candidate(def, n, nearest, third.id, null, null, def.weight);
            }
            default -> {
                return new Candidate(def, n, nearest, null, null, null, def.weight);
            }
        }
    }

    /** True when the two traded lately: a caravan sent in the last 14 days or still on the road, or a contract in force. */
    static boolean tradesWith(final WorldState state, final String playerNation, final String nation, final long day)
    {
        for (final Caravan c : state.caravans)
        {
            if (playerNation.equals(c.playerNation) && nation.equals(c.nation) && (c.sentDay >= day - CARAVAN_DAYS || c.arriveDay >= day))
            {
                return true;
            }
        }
        for (final Contract c : state.contracts)
        {
            if (playerNation.equals(c.playerNation) && nation.equals(c.nation))
            {
                return true;
            }
        }
        return false;
    }

    /** The AI nation {@code n} is most at odds with (Unfriendly or worse) that the player has heard of; null if none. */
    public static Nation rival(final WorldState state, final Nation n, final String player, final long day)
    {
        Nation best = null;
        double worst = Double.MAX_VALUE;
        for (final Relation r : state.relations.values())
        {
            if (!r.a.equals(n.id) && !r.b.equals(n.id))
            {
                continue;
            }
            final Nation o = state.nation(r.other(n.id));
            if (o == null || !o.isAi() || !Diplomacy.knows(o, player))
            {
                continue;
            }
            final double op = Relations.opinion(r, day);
            if (!Relations.standing(r, day).atLeast(Standing.COLD) && op < worst)
            {
                worst = op;
                best = o;
            }
        }
        return best;
    }

    static Settlement nearestTown(final WorldState state, final Nation n, final Settlement home, final Predicate<Settlement> filter)
    {
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s == null || s.playerOwned || s.state == SettlementState.RUIN || !filter.test(s))
            {
                continue;
            }
            final double d = home.dimension.equals(s.dimension) ? distance(home, s) : 1e9 + distance(home, s);
            if (d < bestD)
            {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    static double distance(final Settlement a, final Settlement b)
    {
        final double dx = a.x - b.x;
        final double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Starts {@code c}'s event for the player nation (also used by commands and leader changes). */
    public static GameEvent fire(final WorldState state, final Candidate c, final Nation player, final Settlement home, final long day,
                                 final int ledgerCap)
    {
        final GameEvent e = new GameEvent();
        e.id = state.newId("e");
        e.type = c.def().id;
        e.nation = c.nation().id;
        e.third = c.third();
        e.playerNation = player.id;
        e.player = player.ownerUuid;
        e.colonyId = home.colonyId;
        e.dimension = home.dimension;
        e.town = c.town() == null ? null : c.town().id;
        e.project = c.project();
        e.treaty = c.treaty();
        e.startDay = day;
        e.dueDay = day + Math.max(1, c.def().responseDays);
        state.events.add(e);
        state.relationOrCreate(player.id, c.nation().id).events.put(c.def().id, day);
        state.log(new LedgerEntry(day, c.nation().id, player.id, "colonynations.ledger.event",
            List.of(Ledger.key(titleKey(e.type)), Ledger.nation(c.nation().id))), ledgerCap);
        return e;
    }

    /** A leader change in {@code n} (spec B5 #12): the leader_change event for this player, outside the daily roll. */
    public static GameEvent leaderChanged(final WorldState state, final Content content, final Nation n, final Nation player, final Settlement home,
                                          final long day, final int ledgerCap)
    {
        EventDef def = content.events.get(LEADER_CHANGE);
        if (def == null)
        {
            for (final EventDef d : content.events.values())
            {
                if (LEADER_CHANGE.equals(d.trigger))
                {
                    def = d;
                    break;
                }
            }
        }
        if (def == null || home == null || player.ownerUuid == null)
        {
            return null;
        }
        final Settlement town = nearestTown(state, n, home, s -> true);
        return fire(state, new Candidate(def, n, town, null, null, null, def.weight), player, home, day, ledgerCap);
    }

    public static String titleKey(final String type)
    {
        return "colonynations.event." + type + ".title";
    }

    public static String choiceKey(final String type, final String choice)
    {
        return "colonynations.event." + type + ".choice." + choice;
    }

    /** Open events whose answer time is up. */
    public static List<GameEvent> due(final WorldState state, final long day)
    {
        final List<GameEvent> out = new ArrayList<>();
        for (final GameEvent e : state.events)
        {
            if (e.open() && day >= e.dueDay)
            {
                out.add(e);
            }
        }
        return out;
    }

    /** True when what the event is about is gone (its nation, project or treaty): it is cancelled without effects. */
    public static boolean stale(final WorldState state, final Content content, final GameEvent e, final long day)
    {
        if (state.nation(e.nation) == null || state.nation(e.playerNation) == null || !content.events.containsKey(e.type))
        {
            return true;
        }
        if (e.third != null && state.nation(e.third) == null)
        {
            return true;
        }
        if (e.project != null)
        {
            final JointProject p = Projects.find(state, e.project);
            if (p == null || p.stage != JointProject.Stage.BUILDING)
            {
                return true;
            }
        }
        if (e.treaty != null)
        {
            final Treaty t = Treaties.find(state, e.treaty);
            return t == null || !Treaties.running(t, day);
        }
        return false;
    }

    public static void cancel(final GameEvent e, final long day)
    {
        e.state = GameEvent.State.CANCELLED;
        e.closedDay = day;
    }

    /** Keeps every open event and the newest {@link #KEEP_CLOSED} closed ones per player nation. */
    public static void prune(final WorldState state)
    {
        final Map<String, Integer> closed = new LinkedHashMap<>();
        for (int i = state.events.size() - 1; i >= 0; i--)
        {
            final GameEvent e = state.events.get(i);
            if (e.open())
            {
                continue;
            }
            final int n = closed.merge(e.playerNation == null ? "" : e.playerNation, 1, Integer::sum);
            if (n > KEEP_CLOSED)
            {
                state.events.remove(i);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ choices

    public static EventDef.Choice choice(final EventDef def, final String id)
    {
        if (def == null || id == null)
        {
            return null;
        }
        for (final EventDef.Choice c : def.choices)
        {
            if (id.equals(c.id))
            {
                return c;
            }
        }
        return null;
    }

    /** Reference items per resource a choice takes from the player (give, and the player's part of project_extra). */
    public static Map<String, Integer> gives(final WorldState state, final Content content, final GameEvent e, final EventDef.Choice choice)
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        for (final JsonObject eff : choice.effects)
        {
            final String type = str(eff, "type", "");
            if (type.equals("give"))
            {
                out.merge(str(eff, "resource", CURRENCY), (int) Math.round(num(eff, "amount", 0)), Integer::sum);
            }
            else if (type.equals("project_extra"))
            {
                projectExtra(state, content, e, eff).forEach((r, units) -> out.merge(r, items(units), Integer::sum));
            }
        }
        out.values().removeIf(v -> v <= 0);
        return out;
    }

    /** Units per resource the player pays for a project_extra effect: fraction of the cost, times the player's share unless "all". */
    static Map<String, Double> projectExtra(final WorldState state, final Content content, final GameEvent e, final JsonObject eff)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        final JointProject p = e.project == null ? null : Projects.find(state, e.project);
        final ProjectDef def = p == null ? null : content.projects.get(p.type);
        if (def == null)
        {
            return out;
        }
        final double fraction = num(eff, "fraction", 0.2);
        final double share = "all".equals(str(eff, "side", "share")) ? 1.0 : p.shareA;
        def.cost.forEach((r, units) -> out.put(r, units * fraction * share));
        return out;
    }

    public static int items(final double units)
    {
        return (int) Math.ceil(units * ITEMS_PER_UNIT - 1e-9);
    }

    /** What the player lacks for a choice (empty: it can be chosen). */
    public static List<Shortfall> shortfall(final WorldState state, final Content content, final GameEvent e, final EventDef.Choice choice,
                                            final World world)
    {
        final List<Shortfall> out = new ArrayList<>();
        for (final var g : gives(state, content, e, choice).entrySet())
        {
            final int have = world.available(e, g.getKey());
            if (have < g.getValue())
            {
                out.add(new Shortfall(g.getKey(), g.getValue(), have));
            }
        }
        return out;
    }

    /** What a choice would do, without doing it. */
    public static List<Line> preview(final WorldState state, final Content content, final GameEvent e, final EventDef.Choice choice,
                                     final World world, final Rules rules, final long day)
    {
        return run(state, content, e, choice, world, rules, day, false, new ArrayList<>());
    }

    /**
     * The player (or the default, {@code byDefault}) answers. Gives are all-or-nothing: if the warehouse lacks any of
     * them the answer is refused with the shortfall (a default choice never gives, tools/validate_data.py checks it).
     */
    public static Result answer(final WorldState state, final Content content, final GameEvent e, final String choiceId, final boolean byDefault,
                                final World world, final Rules rules, final long day)
    {
        final EventDef def = content.events.get(e.type);
        final EventDef.Choice choice = choice(def, choiceId);
        if (!e.open() || choice == null)
        {
            return new Result(false, List.of(), List.of(), List.of());
        }
        final Map<String, Integer> gives = gives(state, content, e, choice);
        if (!gives.isEmpty())
        {
            final List<Shortfall> lack = shortfall(state, content, e, choice, world);
            if (!lack.isEmpty() || !world.take(e, gives))
            {
                if (!byDefault)
                {
                    return new Result(false, List.of(), lack.isEmpty() ? List.of(new Shortfall(gives.keySet().iterator().next(), 0, 0)) : lack, List.of());
                }
                gives.clear(); // a default never fails: it just does not give
            }
        }
        final List<Treaties.Change> changes = new ArrayList<>();
        final List<Line> lines = run(state, content, e, choice, world, rules, day, true, changes);
        e.state = byDefault ? GameEvent.State.DEFAULTED : GameEvent.State.ANSWERED;
        e.choice = choice.id;
        e.closedDay = day;
        e.outcome.clear();
        for (final Line l : lines)
        {
            e.outcome.add(new LedgerEntry(day, e.playerNation, e.nation, l.key(), l.args()));
        }
        state.log(new LedgerEntry(day, e.playerNation, e.nation, byDefault ? "colonynations.ledger.event_default" : "colonynations.ledger.event_answered",
            List.of(Ledger.key(titleKey(e.type)), Ledger.key(choiceKey(e.type, choice.id)), Ledger.nation(e.nation))), rules.ledgerCap());
        prune(state);
        return new Result(true, lines, List.of(), changes);
    }

    /** Effects in order: describes each, and applies it when {@code commit}. Gives were already taken by {@link #answer}. */
    private static List<Line> run(final WorldState state, final Content content, final GameEvent e, final EventDef.Choice choice, final World world,
                                  final Rules rules, final long day, final boolean commit, final List<Treaties.Change> changes)
    {
        final List<Line> out = new ArrayList<>();
        final Nation us = state.nation(e.playerNation);
        final Nation them = state.nation(e.nation);
        final Settlement town = state.settlement(e.town);
        if (us == null || them == null)
        {
            return out;
        }
        for (final JsonObject eff : choice.effects)
        {
            final String type = str(eff, "type", "");
            final Nation target = "third".equals(str(eff, "with", "them")) ? state.nation(e.third) : them;
            switch (type)
            {
                case "opinion" -> {
                    final double amount = num(eff, "amount", 0);
                    final int days = (int) num(eff, "days", 30);
                    if (target == null || amount == 0)
                    {
                        continue;
                    }
                    if (commit)
                    {
                        Relations.addModifier(state.relationOrCreate(us.id, target.id),
                            new OpinionModifier(str(eff, "reason", "colonynations.modifier.none"), amount, day, day + Math.max(1, days), OpinionModifier.Mode.DECAY));
                    }
                    out.add(new Line(LINE + "opinion", List.of(Ledger.nation(target.id), signed(amount), String.valueOf(days)), tone(amount)));
                }
                case "trust" -> {
                    final double amount = num(eff, "amount", 0);
                    if (target == null || amount == 0)
                    {
                        continue;
                    }
                    if (commit)
                    {
                        final Relation r = state.relationOrCreate(us.id, target.id);
                        r.trust = MathUtil.clamp(r.trust + amount, 0, 100);
                    }
                    out.add(new Line(LINE + "trust", List.of(Ledger.nation(target.id), signed(amount)), tone(amount)));
                }
                case "give" -> {
                    final String res = str(eff, "resource", CURRENCY);
                    final int items = (int) Math.round(num(eff, "amount", 0));
                    if (commit && town != null)
                    {
                        townGets(state, town, res, items, day);
                    }
                    out.add(new Line(LINE + "give", List.of(String.valueOf(items), res(res), String.valueOf(world.available(e, res))), BAD));
                }
                case "receive" -> {
                    final String res = str(eff, "resource", CURRENCY);
                    final int items = (int) Math.round(num(eff, "amount", 0));
                    if (commit)
                    {
                        if (town != null)
                        {
                            townPays(state, town, res, items, day);
                        }
                        final int days = world.send(e, res, items);
                        out.add(days < 0 ? new Line(LINE + "receive_failed", List.of(String.valueOf(items), res(res)), BAD)
                            : new Line(LINE + "receive", List.of(String.valueOf(items), res(res), String.valueOf(days)), GOOD));
                    }
                    else
                    {
                        out.add(new Line(LINE + "receive", List.of(String.valueOf(items), res(res), String.valueOf(world.travelDays(e))), GOOD));
                    }
                }
                case "morale" -> {
                    final double amount = num(eff, "amount", 0);
                    final int days = (int) num(eff, "days", 7);
                    if ("us".equals(str(eff, "target", "us")))
                    {
                        if (commit)
                        {
                            world.morale(e, amount, days);
                        }
                        out.add(new Line(LINE + "morale_us", List.of(signed(amount), String.valueOf(days)), tone(amount)));
                    }
                    else if (town != null)
                    {
                        if (commit)
                        {
                            town.morale = MathUtil.clamp(town.morale + amount, 0, 100);
                        }
                        out.add(new Line(LINE + "morale_them", List.of(Ledger.town(town.id), signed(amount)), NEUTRAL));
                    }
                }
                case "population" -> {
                    final int amount = (int) num(eff, "amount", 0);
                    if ("us".equals(str(eff, "target", "us")))
                    {
                        final int beds = Math.max(0, world.freeBeds(e));
                        final int can = Math.min(amount, beds);
                        if (commit)
                        {
                            final int joined = can > 0 ? world.join(e, can) : 0;
                            if (town != null && joined > 0)
                            {
                                town.population = Math.max(1, town.population - joined);
                            }
                            out.add(new Line(LINE + "population_us_done", List.of(String.valueOf(joined), String.valueOf(amount)), joined > 0 ? GOOD : NEUTRAL));
                        }
                        else
                        {
                            out.add(new Line(LINE + "population_us", List.of(String.valueOf(amount), String.valueOf(beds)), can > 0 ? GOOD : NEUTRAL));
                        }
                    }
                    else if (town != null)
                    {
                        if (commit)
                        {
                            town.population = Math.max(0, town.population + amount);
                        }
                        out.add(new Line(LINE + "population_them", List.of(Ledger.town(town.id), signed(amount)), NEUTRAL));
                    }
                }
                case "insight" -> {
                    final int amount = (int) num(eff, "amount", 1);
                    if (commit)
                    {
                        Diplomacy.learn(them, e.player, Math.max(Diplomacy.HEARD, Diplomacy.insight(them, e.player)) + amount);
                    }
                    out.add(new Line(LINE + "insight", List.of(Ledger.nation(them.id)), GOOD));
                }
                case "treaty_review" -> {
                    final List<Treaty> ending = reviewing(state, content, us, them, day);
                    if (ending.isEmpty())
                    {
                        out.add(new Line(LINE + "review_kept", List.of(Ledger.nation(them.id)), NEUTRAL));
                    }
                    for (final Treaty t : ending)
                    {
                        if (commit)
                        {
                            changes.addAll(Treaties.withdraw(state, content, t, them.id, day, rules.ledgerCap()));
                        }
                        out.add(new Line(LINE + "review_ends", List.of(Ledger.treaty(t.type), Ledger.nation(them.id)), BAD));
                    }
                }
                case "treaty_renew" -> renew(state, content, e, eff, us, them, world, rules, day, commit, changes, out);
                case "project_extra" -> {
                    final JointProject p = e.project == null ? null : Projects.find(state, e.project);
                    if (p == null)
                    {
                        continue;
                    }
                    final Map<String, Double> units = projectExtra(state, content, e, eff);
                    final StringBuilder sb = new StringBuilder();
                    for (final var u : units.entrySet())
                    {
                        sb.append(sb.isEmpty() ? "" : ", ").append(items(u.getValue())).append(' ').append(u.getKey());
                    }
                    if (commit && town != null && !"all".equals(str(eff, "side", "share")))
                    {
                        // Their part comes out of their town's stores.
                        final ProjectDef pd = content.projects.get(p.type);
                        if (pd != null)
                        {
                            final double frac = num(eff, "fraction", 0.2);
                            pd.cost.forEach((r, c) -> {
                                final Resource res = Resource.byId(r);
                                if (res != null)
                                {
                                    town.setStock(res, MathUtil.round2(Math.max(0, town.stock(res) - c * frac * (1 - p.shareA))));
                                }
                            });
                        }
                    }
                    out.add(new Line(LINE + ("all".equals(str(eff, "side", "share")) ? "project_extra_all" : "project_extra"),
                        List.of(Ledger.project(p.type), String.valueOf(Math.round(num(eff, "fraction", 0.2) * 100)), sb.toString()), BAD));
                }
                case "project_delay" -> {
                    final JointProject p = e.project == null ? null : Projects.find(state, e.project);
                    final int days = (int) num(eff, "days", 10);
                    if (p == null)
                    {
                        continue;
                    }
                    if (commit)
                    {
                        p.buildStartDay += days;
                    }
                    out.add(new Line(LINE + "project_delay", List.of(Ledger.project(p.type), String.valueOf(days)), BAD));
                }
                case "project_cancel" -> {
                    final JointProject p = e.project == null ? null : Projects.find(state, e.project);
                    if (p == null)
                    {
                        continue;
                    }
                    if (commit)
                    {
                        state.projects.remove(p);
                        p.stage = JointProject.Stage.ABANDONED;
                        state.log(new LedgerEntry(day, p.a, p.b, "colonynations.ledger.project_cancelled", List.of(Ledger.project(p.type), Ledger.nation(p.b))),
                            rules.ledgerCap());
                    }
                    out.add(new Line(LINE + "project_cancel", List.of(Ledger.project(p.type)), BAD));
                }
                case "embargo" -> {
                    final int days = (int) num(eff, "days", 10);
                    if (target == null)
                    {
                        continue;
                    }
                    if (commit)
                    {
                        final Relation r = state.relationOrCreate(us.id, target.id);
                        if (!r.embargo)
                        {
                            state.log(new LedgerEntry(day, us.id, target.id, "colonynations.ledger.embargo_player", List.of(Ledger.nation(target.id),
                                String.valueOf(days))), rules.ledgerCap());
                        }
                        r.embargo = true;
                        r.embargoUntil = Math.max(r.embargoUntil, day + days);
                    }
                    out.add(new Line(LINE + "embargo", List.of(Ledger.nation(target.id), String.valueOf(days)), BAD));
                }
                case "research_progress" -> {
                    final int amount = (int) num(eff, "amount", 0);
                    if (commit)
                    {
                        world.research(e, amount);
                    }
                    out.add(new Line(LINE + "research", List.of(String.valueOf(amount)), GOOD));
                }
                case "reputation" -> {
                    final double amount = num(eff, "amount", 0);
                    final List<Nation> others = witnesses(state, us, them, e.third);
                    if (commit)
                    {
                        for (final Nation x : others)
                        {
                            Relations.stackModifier(state.relationOrCreate(us.id, x.id),
                                new OpinionModifier(REPUTATION_REASON, amount, day, day + REPUTATION_DAYS, OpinionModifier.Mode.DECAY), REPUTATION_STACK);
                        }
                    }
                    out.add(new Line(LINE + "reputation", List.of(signed(amount), String.valueOf(others.size())), tone(amount)));
                }
                default -> {
                }
            }
        }
        return out;
    }

    private static void renew(final WorldState state, final Content content, final GameEvent e, final JsonObject eff, final Nation us, final Nation them,
                              final World world, final Rules rules, final long day, final boolean commit, final List<Treaties.Change> changes,
                              final List<Line> out)
    {
        final Treaty t = e.treaty == null ? null : Treaties.find(state, e.treaty);
        final TreatyDef def = t == null ? null : content.treaties.get(t.type);
        if (t == null || def == null || !Treaties.running(t, day))
        {
            out.add(new Line(LINE + "treaty_gone", List.of(), NEUTRAL));
            return;
        }
        boolean yes = true;
        ProposalEvaluator.Result res = null;
        if (bool(eff, "check"))
        {
            res = Diplomacy.evaluate(state, content, us, them, def, day, rules.aggressiveness(), rules.modLoaded(), t);
            yes = res.utility() + num(eff, "bonus", 0) >= 0;
        }
        if (yes)
        {
            if (commit)
            {
                Treaties.renew(state, content, t, day, rules.ledgerCap());
            }
            out.add(new Line(LINE + (bool(eff, "check") && !commit ? "treaty_renew_likely" : "treaty_renew"),
                List.of(Ledger.treaty(t.type), String.valueOf(Math.max(1, def.durationDays))), GOOD));
        }
        else
        {
            out.add(new Line(LINE + (commit ? "treaty_renew_refused" : "treaty_renew_unlikely"),
                List.of(Ledger.treaty(t.type), Ledger.key(res.reason().key)), BAD));
        }
    }

    /**
     * Treaties a nation ends when it reviews them (treaty_review): those whose required standing is above the
     * standing it has with the player today (one tier is enough here; the daily check waits for two). Permanent
     * treaties are never reviewed.
     */
    public static List<Treaty> reviewing(final WorldState state, final Content content, final Nation us, final Nation them, final long day)
    {
        final List<Treaty> out = new ArrayList<>();
        final Standing now = Diplomacy.view(state, us, them, day).standing();
        for (final Treaty t : Treaties.between(state, us.id, them.id, day))
        {
            final TreatyDef def = content.treaties.get(t.type);
            if (def != null && !def.permanent && !now.atLeast(Standing.byId(def.requiresStanding)))
            {
                out.add(t);
            }
        }
        return out;
    }

    /** AI nations other than the event's that know both the player's nation and theirs (reputation effects). */
    static List<Nation> witnesses(final WorldState state, final Nation us, final Nation them, final String third)
    {
        final List<Nation> out = new ArrayList<>();
        for (final Nation x : state.nations.values())
        {
            if (!x.isAi() || x.ended() || x == them || x.id.equals(third) || state.relation(us.id, x.id) == null)
            {
                continue;
            }
            if (state.relation(x.id, them.id) != null || x.knownBy.contains(them.id))
            {
                out.add(x);
            }
        }
        return out;
    }

    /** What the player gives reaches their town: goods into its stores (by value), currency into its purse. */
    static void townGets(final WorldState state, final Settlement town, final String resource, final int items, final long day)
    {
        final Resource r = Resource.byId(resource);
        if (r != null)
        {
            Market.received(town, r, items / ITEMS_PER_UNIT);
        }
        else if (CURRENCY.equals(resource))
        {
            // Emerald Economy: logged as event money from the world; no longer clipped at the purse's cap (the
            // refill simply stops above it), so what the player gave is not lost
            com.aexm.colonynations.economy.treasury.MoneyLedger.credit(state, com.aexm.colonynations.economy.treasury.Account.town(town.id),
                items, com.aexm.colonynations.economy.treasury.Category.EVENT, day, null);
        }
    }

    /** What the player receives leaves their town's stores or purse (never below zero). */
    static void townPays(final WorldState state, final Settlement town, final String resource, final int items, final long day)
    {
        final Resource r = Resource.byId(resource);
        if (r != null)
        {
            town.setStock(r, MathUtil.round2(Math.max(0, town.stock(r) - items / ITEMS_PER_UNIT)));
            Market.refresh(town, r);
        }
        else if (CURRENCY.equals(resource))
        {
            // Emerald Economy (design 3.3): the purse first, then the faction's treasury; any rest is created as town
            // income and leaves at once, so the soak sees it
            final com.aexm.colonynations.economy.treasury.Account world = com.aexm.colonynations.economy.treasury.Account.WORLD;
            final com.aexm.colonynations.economy.treasury.Category cat = com.aexm.colonynations.economy.treasury.Category.EVENT;
            double paid = com.aexm.colonynations.economy.treasury.MoneyLedger.transferUpTo(state,
                com.aexm.colonynations.economy.treasury.Account.town(town.id), world, items, cat, day, null);
            final com.aexm.colonynations.nation.Nation n = state.nation(town.nation);
            if (paid + 1e-9 < items && n != null)
            {
                paid += com.aexm.colonynations.economy.treasury.MoneyLedger.transferUpTo(state,
                    com.aexm.colonynations.economy.treasury.Account.faction(n.id), world, items - paid, cat, day, null);
            }
            if (paid + 1e-9 < items)
            {
                com.aexm.colonynations.economy.treasury.MoneyLedger.passThrough(state, items - paid, com.aexm.colonynations.economy.treasury.Category.TOWN_INCOME, cat, day, town.id);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ json helpers

    static String res(final String resource)
    {
        return "res:" + resource;
    }

    static String signed(final double v)
    {
        final double r = MathUtil.round2(v);
        final String s = r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
        return r > 0 ? "+" + s : s;
    }

    static int tone(final double v)
    {
        return v > 0 ? GOOD : v < 0 ? BAD : NEUTRAL;
    }

    static String str(final JsonObject o, final String key, final String fallback)
    {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : fallback;
    }

    static double num(final JsonObject o, final String key, final double fallback)
    {
        try
        {
            return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsDouble() : fallback;
        }
        catch (final NumberFormatException ex)
        {
            return fallback;
        }
    }

    static boolean bool(final JsonObject o, final String key)
    {
        return o.has(key) && o.get(key).isJsonPrimitive() && o.get(key).getAsBoolean();
    }
}
