package com.aexm.colonynations.overhaul.capture;

import com.aexm.colonynations.data.CaptureOptionDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.diplomacy.Crises;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.CaptiveGroup;
import com.aexm.colonynations.war.Captives;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Capture choices (spec 10 section 7.2; docs/overhaul/design.md 12 and 12.1), pure. When an AI faction takes an AI
 * faction's town in a siege (01's assault or Phase 7 part 1's surrender, {@code Wars.siegeWon}) it picks one of the
 * options in {@code capture_options/} that is open to it, by the options' AI weights, and its effects apply:
 * <ul>
 *   <li><b>Occupy</b>: 01's occupation as before (the town changes hands at the peace, D-V145); captives held there go
 *       free and none are taken.</li>
 *   <li><b>Loot and Occupy</b>: occupied; 30% of the town's stock goes to the captor's capital and 30% of its purse to the
 *       captor's treasury (06's ledger, {@code PLUNDER}); a simulated town's buildings lose a level (at least 1); order
 *       harm, grievance, opinion; 01's captives taken.</li>
 *   <li><b>Sack</b>: loot, kill 30% of the people, then leave: the town is no longer occupied and stays with its owner.
 *       Open to captors with 02's Raiding and Tribute goal or a government flagged {@code canSack}.</li>
 *   <li><b>Raze</b>: the town becomes a ruin; its people die ({@code razeOutcome} casualties, the default) or flee
 *       ({@code refugees}: {@link #refugees}); captives its owner held there die; grievance; a Coalition Crisis
 *       ({@code Crises.razed}).</li>
 * </ul>
 * Raze and Sack are not offered for a real MineColonies colony (part 2b brings the server side). Liberate and Subjugate
 * come in part 2b. Off (the default, and on GameTest servers): every taken town is occupied, as before.
 */
public final class Captures
{
    public enum RazeOutcome
    {
        CASUALTIES,
        REFUGEES;

        public static RazeOutcome of(final String s)
        {
            return "refugees".equalsIgnoreCase(s) ? REFUGEES : CASUALTIES;
        }
    }

    public record Settings(boolean enabled, RazeOutcome razeOutcome, boolean razePlayerColonies)
    {
        public static Settings off()
        {
            return new Settings(false, RazeOutcome.CASUALTIES, false);
        }

        public static Settings defaults()
        {
            return new Settings(true, RazeOutcome.CASUALTIES, false);
        }
    }

    /** Refugees go to towns within this many chunks of the razed one (design 12). */
    public static final int REFUGEE_CHUNKS = 128;
    /** A receiving town takes at most this share of its own people. */
    public static final double REFUGEE_CAP = 0.25;
    public static final double REFUGEE_HARM = -10;
    public static final int REFUGEE_DAYS = 20;
    public static final String OCCUPY = "occupy";
    public static final String MODIFIER = "colonynations.overhaul.capture.modifier.";

    public static volatile Settings settings = Settings.off();

    private Captures()
    {
    }

    /** What a capture choice did. */
    public record Result(String option, Map<Resource, Double> goods, double emeralds, int killed, int levels, Map<String, Integer> refugees,
                         boolean ruined, boolean left, int captivesFreed, int captivesKilled)
    {
    }

    // ------------------------------------------------------------------------------------------------ choosing

    /** The options in their order. */
    public static List<CaptureOptionDef> options(final Content content)
    {
        final List<CaptureOptionDef> out = new ArrayList<>(content.captureOptions.values());
        out.sort(Comparator.comparingInt((CaptureOptionDef o) -> o.order).thenComparing(o -> o.id));
        return out;
    }

    /**
     * Why {@code o} is not open to {@code captor} taking {@code s} from {@code owner}, or null when it is: {@code real}
     * (a real colony; not for raze and sack until part 2b), {@code player} (raze of a player's colony while
     * {@code razePlayerColonies} is off), {@code sack} (no Raiding and Tribute goal, no canSack government), {@code later}
     * (Liberate and Subjugate: part 2b), {@code invalid}.
     */
    public static String refusal(final WorldState state, final Content content, final Nation captor, final Nation owner, final Settlement s,
                                 final CaptureOptionDef o)
    {
        if (o == null || !o.valid())
        {
            return "invalid";
        }
        if ("ruin".equals(o.holds) && (s.playerOwned || owner != null && !owner.isAi()) && !settings.razePlayerColonies())
        {
            return "player";
        }
        if (o.simulatedOnly && s.state == SettlementState.REAL)
        {
            return "real";
        }
        return switch (o.when)
        {
            case "all" -> null;
            case "sack" -> o.sackGovernments.contains(captor.government) || o.sackGoals.contains(captor.goal)
                || captor.goal2 != null && o.sackGoals.contains(captor.goal2) ? null : "sack";
            default -> "later";
        };
    }

    /** The AI's weight for {@code o}: base + its goals + per grievance point against the owner + capital. */
    public static double weight(final WorldState state, final Nation captor, final Nation owner, final Settlement s, final CaptureOptionDef o)
    {
        double w = o.aiBase;
        if (captor.goal != null)
        {
            w += o.aiGoals.getOrDefault(captor.goal, 0.0);
        }
        if (captor.goal2 != null && !captor.goal2.equals(captor.goal))
        {
            w += 0.5 * o.aiGoals.getOrDefault(captor.goal2, 0.0);
        }
        if (o.aiGrievance != 0 && owner != null)
        {
            w += o.aiGrievance * Grievances.value(state, captor.id, owner.id);
        }
        if (owner != null && s.id.equals(owner.capital))
        {
            w += o.aiCapital;
        }
        return MathUtil.round2(w);
    }

    /** The AI's choice: the open option with the highest weight, ties by order; null while off or with no option open. */
    public static CaptureOptionDef choose(final WorldState state, final Content content, final Nation captor, final Nation owner, final Settlement s)
    {
        if (!settings.enabled() || captor == null || owner == null || s == null)
        {
            return null;
        }
        CaptureOptionDef best = null;
        double bestW = Double.NEGATIVE_INFINITY;
        for (final CaptureOptionDef o : options(content))
        {
            if (refusal(state, content, captor, owner, s, o) != null)
            {
                continue;
            }
            final double w = weight(state, captor, owner, s, o);
            if (w > bestW)
            {
                best = o;
                bestW = w;
            }
        }
        return best;
    }

    /** Whether 01's share of the losses is taken captive with {@code o} (null: the old rule, yes). */
    public static boolean takesCaptives(final CaptureOptionDef o)
    {
        return o == null || "take".equals(o.captives);
    }

    // ------------------------------------------------------------------------------------------------ effects

    /**
     * Applies {@code o} after {@code captor} took {@code s} from {@code owner} in {@code w} (Colony Nations day
     * {@code day}); {@code s} is in {@code w.occupied} already. 01's captives of the losses are the caller's
     * ({@link #takesCaptives}).
     */
    public static Result apply(final WorldState state, final Content content, final War w, final Nation captor, final Nation owner, final Settlement s,
                               final CaptureOptionDef o, final long day)
    {
        final long od = OverhaulClock.day() >= 0 ? OverhaulClock.day() : day;
        final Map<Resource, Double> goods = new LinkedHashMap<>();
        double emeralds = 0;
        int levels = 0;
        int killed = 0;
        if (o.lootShare > 0)
        {
            final Settlement home = state.settlement(captor.capital);
            for (final Resource r : Resource.values())
            {
                final double v = MathUtil.round2(Math.max(0, s.stock(r)) * o.lootShare);
                if (v > 0)
                {
                    s.setStock(r, MathUtil.round2(s.stock(r) - v));
                    if (home != null && home != s)
                    {
                        home.setStock(r, MathUtil.round2(home.stock(r) + v));
                    }
                    goods.put(r, v);
                }
            }
            if (s.purse > 0)
            {
                emeralds = MoneyLedger.transferUpTo(state, Account.town(s.id), Account.faction(captor.id), MathUtil.round2(s.purse * o.lootShare),
                    Category.PLUNDER, day, "capture " + o.id);
            }
        }
        if (o.levelLoss > 0 && s.state != SettlementState.REAL)
        {
            for (final BuildingRecord b : s.buildings)
            {
                final int to = Math.max(1, b.level - o.levelLoss);
                levels += Math.max(0, b.level - to);
                b.level = Math.min(b.level, to);
            }
        }
        Map<String, Integer> refugees = Map.of();
        final boolean ruin = "ruin".equals(o.holds);
        if (o.killShare > 0 && s.state != SettlementState.REAL)
        {
            if (ruin && settings.razeOutcome() == RazeOutcome.REFUGEES)
            {
                refugees = refugees(state, captor, owner, s, s.population);
                for (final Map.Entry<String, Integer> e : refugees.entrySet())
                {
                    final Settlement to = state.settlement(e.getKey());
                    to.population += e.getValue();
                    PublicOrder.harm(state, to.id, REFUGEE_HARM, REFUGEE_DAYS, od);
                }
                s.population = 0;
            }
            else
            {
                final int k = ruin ? s.population : (int) Math.min(Math.max(0, s.population - 1), Math.round(s.population * o.killShare));
                killed = k;
                s.population -= k;
            }
        }
        int freed = 0;
        int dead = 0;
        if (s.id.equals(owner.capital))
        {
            // 01 keeps a faction's captives in its capital (design 23): released with Occupy, killed with Raze.
            if ("release".equals(o.captives))
            {
                for (final String home : Captives.homes(state, owner.id))
                {
                    final int n = Captives.held(state, owner.id, home);
                    if (Captives.release(state, owner, home, day) != null)
                    {
                        freed += n;
                    }
                }
            }
            else if ("kill".equals(o.captives))
            {
                for (final CaptiveGroup g : List.copyOf(state.captives))
                {
                    if (owner.id.equals(g.holder))
                    {
                        dead += g.count;
                        state.captives.remove(g);
                    }
                }
            }
        }
        if (o.orderHarm < 0 && !ruin)
        {
            PublicOrder.harm(state, s.id, o.orderHarm, o.orderDays, od);
        }
        if (o.grievance != null && !o.grievance.isEmpty())
        {
            Grievances.add(state, content, owner.id, captor.id, o.grievance, false, day);
        }
        if (o.opinion != 0)
        {
            final Relation r = state.relationOrCreate(owner.id, captor.id);
            Relations.addModifier(r, new OpinionModifier(MODIFIER + o.id, o.opinion, day, day + o.opinionDays, OpinionModifier.Mode.FIXED));
        }
        boolean left = false;
        if ("leave".equals(o.holds) || ruin)
        {
            left = w.occupied.remove(s.id);
        }
        if (ruin)
        {
            s.state = SettlementState.RUIN;
            s.population = 0;
            state.overhaul.razedBy.put(s.id, captor.id);
            Crises.razed(state, content, captor.id, owner.id, s.id, day);
        }
        return new Result(o.id, goods, MathUtil.round2(emeralds), killed, levels, refugees, ruin, left, freed, dead);
    }

    /** The id of the faction that razed settlement {@code settlementId} (design 12.1), or null if it was not razed. */
    public static String razedBy(final WorldState state, final String settlementId)
    {
        return settlementId == null || state.overhaul == null ? null : state.overhaul.razedBy.get(settlementId);
    }

    // ------------------------------------------------------------------------------------------------ refugees

    /** A town that may take refugees and its distance in chunks. */
    public record Receiver(String id, int population, double chunks)
    {
    }

    /**
     * Design 12's refugees: standing towns in the same dimension within {@link #REFUGEE_CHUNKS} chunks, of factions that are
     * not the razer and not at war with the razed town's owner (the owner's own towns included).
     */
    public static Map<String, Integer> refugees(final WorldState state, final Nation razer, final Nation owner, final Settlement s, final int people)
    {
        final List<Receiver> receivers = new ArrayList<>();
        for (final Settlement t : state.settlements.values())
        {
            if (t == s || t.state == SettlementState.RUIN || t.nation == null || t.nation.equals(razer.id) || t.dimension == null
                || !t.dimension.equals(s.dimension))
            {
                continue;
            }
            if (!t.nation.equals(owner.id) && Wars.atWar(state, t.nation, owner.id))
            {
                continue;
            }
            final Nation n = state.nation(t.nation);
            if (n == null || n.ended())
            {
                continue;
            }
            final double chunks = Math.sqrt((double) (t.x - s.x) * (t.x - s.x) + (double) (t.z - s.z) * (t.z - s.z)) / 16.0;
            if (chunks <= REFUGEE_CHUNKS)
            {
                receivers.add(new Receiver(t.id, t.population, chunks));
            }
        }
        return share(people, receivers);
    }

    /**
     * Shares {@code people} among {@code receivers}: weight 1 / (1 + chunks / 16), at most 25% of a receiver's own people
     * (rounded down), the rest to the nearest (design 12's worked example: 40 to A (60, 10 chunks) and B (20, 40 chunks)
     * gives A 35 and B 5). With no receiver nobody survives the flight (an empty map).
     */
    public static Map<String, Integer> share(final int people, final List<Receiver> receivers)
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        if (people <= 0 || receivers.isEmpty())
        {
            return out;
        }
        double sum = 0;
        for (final Receiver r : receivers)
        {
            sum += 1 / (1 + r.chunks() / 16.0);
        }
        int given = 0;
        for (final Receiver r : receivers)
        {
            final double raw = people * (1 / (1 + r.chunks() / 16.0)) / sum;
            final int n = (int) Math.min(Math.floor(raw), Math.floor(r.population() * REFUGEE_CAP));
            if (n > 0)
            {
                out.put(r.id(), n);
                given += n;
            }
        }
        final Receiver nearest = receivers.stream().min(Comparator.comparingDouble(Receiver::chunks).thenComparing(Receiver::id)).orElseThrow();
        if (people > given)
        {
            out.merge(nearest.id(), people - given, Integer::sum);
        }
        return out;
    }
}
