package com.aexm.colonynations.overhaul.capture;

import com.aexm.colonynations.data.CaptureOptionDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Subordination;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.faction.Factions;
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
 * Part 2b (design 12.2):
 * <ul>
 *   <li><b>Liberate</b>: open when the town's original owner ({@link #origin}) has ended; that faction is restored (its
 *       record, ended, keeps its id, name and government) with the town as its capital; captives of it held by the
 *       captor or the owner go free; it starts with +40 opinion of the liberator.</li>
 *   <li><b>Subjugate</b>: open when the town is its owner's last settlement and 04's vassal rules allow it; the town stays
 *       with its owner, and {@code Wars.day} ends the war at once with 01's vassal treaty peace term
 *       ({@link #takeSubjugation}).</li>
 * </ul>
 * Part 2c (design 12.3): on a server, Sack, Raze and Liberate also apply to a real AI colony: the jobs in
 * {@link #drainReal()} remove the killed citizens or move refugees and empty the colony (it stays, as ruins, with every
 * container), and a liberated colony goes to the restored faction's FakePlayer. Off (the default, and on GameTest servers):
 * every taken town is occupied, as before.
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

    /**
     * {@code decideDays}: Colony Nations days a player's faction has to pick its capture choice before Occupy applies
     * (part 3, design 12.4).
     */
    public record Settings(boolean enabled, RazeOutcome razeOutcome, boolean razePlayerColonies, int decideDays)
    {
        public Settings(final boolean enabled, final RazeOutcome razeOutcome, final boolean razePlayerColonies)
        {
            this(enabled, razeOutcome, razePlayerColonies, DECIDE_DAYS);
        }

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
    /** Days a player's faction has to choose (part 3): the default of {@code [overhaul.capture] decideDays}. */
    public static final int DECIDE_DAYS = 3;
    public static final String OCCUPY = "occupy";
    public static final String LIBERATE = "liberate";
    public static final String SUBJUGATE = "subjugate";
    public static final String MODIFIER = "colonynations.overhaul.capture.modifier.";

    public static volatile Settings settings = Settings.off();
    /**
     * Part 2c: true while a server runs the real-colony side ({@code DiplomacyService.postCaptures}); false in pure tests,
     * where Sack, Raze and Liberate stay closed for real colonies.
     */
    public static volatile boolean realHands;

    private Captures()
    {
    }

    /** What a capture choice did. */
    public record Result(String option, Map<Resource, Double> goods, double emeralds, int killed, int levels, Map<String, Integer> refugees,
                         boolean ruined, boolean left, int captivesFreed, int captivesKilled, String restored, boolean subjugated)
    {
    }

    /** Faction changes of liberations since the last {@link #drain()} (the server posts them, as {@code Cession.drain}). */
    private static final List<Factions.Change> PENDING = new ArrayList<>();

    /**
     * Part 2c (design 12.3): what the server does to a real colony after a capture choice: {@code kill} removes
     * {@code count} citizens (Sack), {@code raze} moves {@code refugees} (settlement id to people) to real receivers and
     * empties the rest of the colony, which stays as ruins.
     */
    public record RealJob(String settlement, String kind, int count, Map<String, Integer> refugees)
    {
    }

    private static final List<RealJob> REAL = new ArrayList<>();

    /**
     * Phase 8 part 3 (design 14.4): a capture choice applied to {@code settlement}, which {@code captor} took from
     * {@code owner}, with {@code option} (occupy, loot, sack, raze, liberate or subjugate); the server posts
     * {@code SettlementCapturedEvent} for each ({@code DiplomacyService.postCaptures}).
     */
    public record Captured(String settlement, String captor, String owner, String option)
    {
    }

    /** At most this many captures wait for the server (a pure soak never drains them). */
    public static final int CAPTURED_MAX = 256;

    private static final List<Captured> CAPTURED = new ArrayList<>();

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
        final boolean real = s.state == SettlementState.REAL || s.state == SettlementState.MATERIALIZING;
        // Part 2c (design 12.3): Sack, Raze and Liberate change a real colony's citizens or owner, which only the server
        // does (realHands), and never while the colony is still being built.
        if (real && (o.simulatedOnly || changesColony(o) && (!realHands || s.state == SettlementState.MATERIALIZING)))
        {
            return "real";
        }
        return switch (o.when)
        {
            case "all" -> null;
            case "sack" -> o.sackGovernments.contains(captor.government) || o.sackGoals.contains(captor.goal)
                || captor.goal2 != null && o.sackGoals.contains(captor.goal2) ? null : "sack";
            case "liberate" -> liberator(state, captor, owner, s) != null ? null : "liberate";
            case "subjugate" -> subjugateRefusal(state, content, captor, owner, s);
            default -> "later";
        };
    }

    /** Whether {@code o} changes a real colony itself: it kills, burns, or hands the colony to another faction. */
    public static boolean changesColony(final CaptureOptionDef o)
    {
        return o.killShare > 0 || "ruin".equals(o.holds) || "liberate".equals(o.holds);
    }

    /** The ended original owner {@code captor} may restore with {@code s}, or null. */
    public static Nation liberator(final WorldState state, final Nation captor, final Nation owner, final Settlement s)
    {
        final String o = origin(state, s.id);
        final Nation n = o == null ? null : state.nation(o);
        return n == null || !n.ended() || !n.isAi() || n.id.equals(owner.id) || n.id.equals(captor.id) ? null : n;
    }

    /**
     * Why {@code captor} may not make {@code owner} its vassal with {@code s}, or null: {@code s} must be the owner's last
     * settlement, and 04's rules hold (the vassal treaty exists and is on; a vassal takes no vassals; the owner is not
     * the captor's lord; a lord holds at most {@code maxPerLord}). An AI never subjugates a player's faction (as 04).
     */
    static String subjugateRefusal(final WorldState state, final Content content, final Nation captor, final Nation owner, final Settlement s)
    {
        if (owner.settlements.size() != 1 || !owner.settlements.contains(s.id))
        {
            return "subjugate";
        }
        final TreatyDef def = content.treaties.get(Subordination.VASSAL);
        final long day = state.day;
        if (!Subordination.enabled || def == null || !def.subordinate || captor.isAi() && !owner.isAi()
            || Subordination.lordOf(state, captor.id, day) != null || captor.id.equals(Subordination.lordOf(state, owner.id, day))
            || def.maxPerLord > 0 && Subordination.vassals(state, captor.id, day).size() >= def.maxPerLord)
        {
            return "vassal";
        }
        return null;
    }

    /** The faction that first held {@code settlementId} as far as the overhaul saw ({@link #noteOrigins}), or null. */
    public static String origin(final WorldState state, final String settlementId)
    {
        return settlementId == null ? null : state.overhaul.origins.get(settlementId);
    }

    /**
     * Records each settlement's first owner seen (design 12.2; run every day by {@code Wars.day}, before any capture) and
     * forgets settlements that are gone. A town that changed hands before 0.150 has its owner of that day (R-V95).
     */
    public static void noteOrigins(final WorldState state)
    {
        final Map<String, String> origins = state.overhaul.origins;
        origins.keySet().removeIf(id -> state.settlement(id) == null);
        for (final Settlement s : state.settlements.values())
        {
            if (s.nation != null && !origins.containsKey(s.id))
            {
                origins.put(s.id, s.nation);
            }
        }
    }

    /** Once: the captor (the lord) when {@code w} ended in Subjugate and {@code Wars.day} now makes the vassal peace; else null. */
    public static String takeSubjugation(final WorldState state, final War w)
    {
        return state.overhaul.subjugations.remove(w.id);
    }

    /** The real-colony jobs since the last call (the server runs them, {@code DiplomacyService.postCaptures}). */
    public static List<RealJob> drainReal()
    {
        synchronized (REAL)
        {
            final List<RealJob> out = new ArrayList<>(REAL);
            REAL.clear();
            return out;
        }
    }

    /** The capture choices applied since the last call, oldest first (the server posts their events). */
    public static List<Captured> drainCaptured()
    {
        synchronized (CAPTURED)
        {
            final List<Captured> out = new ArrayList<>(CAPTURED);
            CAPTURED.clear();
            return out;
        }
    }

    /** The faction changes of liberations since the last call (the server posts them). */
    public static List<Factions.Change> drain()
    {
        synchronized (PENDING)
        {
            final List<Factions.Change> out = new ArrayList<>(PENDING);
            PENDING.clear();
            return out;
        }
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

    // ------------------------------------------------------------------------------------------------ a player's choice (part 3)

    /** What a player's pick did: {@code refused} (a refusal key, or null) or the effects. */
    public record Decision(String refused, Result result)
    {
    }

    /**
     * Part 3 (design 12.4): a player's faction {@code captor} took AI {@code owner}'s town {@code s} in {@code w} (01's
     * capture clock); its choice waits {@code decideDays} Colony Nations days in the Ledger, the town occupied meanwhile.
     * Null while off, or when the town is not held (an outpost that changed hands at once, 05).
     */
    public static CaptureChoice offer(final WorldState state, final War w, final Nation captor, final Nation owner, final Settlement s, final long day)
    {
        if (!settings.enabled() || w == null || captor == null || owner == null || s == null || captor.isAi() || !owner.isAi()
            || !owner.id.equals(s.nation) || !w.heldBy(captor.id).contains(s.id))
        {
            return null;
        }
        final CaptureChoice c = new CaptureChoice();
        c.settlement = s.id;
        c.war = w.id;
        c.captor = captor.id;
        c.owner = owner.id;
        c.day = day;
        c.until = day + Math.max(0, settings.decideDays());
        state.overhaul.choices.put(s.id, c);
        return c;
    }

    /** The choices waiting for {@code faction}, oldest first. */
    public static List<CaptureChoice> waiting(final WorldState state, final String faction)
    {
        final List<CaptureChoice> out = new ArrayList<>();
        for (final CaptureChoice c : state.overhaul.choices.values())
        {
            if (c.captor.equals(faction) && stale(state, c) == null)
            {
                out.add(c);
            }
        }
        out.sort(Comparator.comparingLong((CaptureChoice c) -> c.day).thenComparing(c -> c.settlement));
        return out;
    }

    /** "gone" when {@code c} can no longer be chosen (the war ended, the town is no longer held or changed owner), else null. */
    public static String stale(final WorldState state, final CaptureChoice c)
    {
        final War w = war(state, c.war);
        final Nation captor = state.nation(c.captor);
        final Nation owner = state.nation(c.owner);
        final Settlement s = state.settlement(c.settlement);
        if (w == null || !w.running() || captor == null || owner == null || captor.ended() || owner.ended() || s == null
            || s.state == SettlementState.RUIN || !owner.id.equals(s.nation) || !w.heldBy(captor.id).contains(s.id))
        {
            return "gone";
        }
        return null;
    }

    /** Why option {@code o} is not open for the waiting choice {@code c}, or null (see {@link #refusal}). */
    public static String refusal(final WorldState state, final Content content, final CaptureChoice c, final CaptureOptionDef o)
    {
        final String gone = stale(state, c);
        return gone != null ? gone : refusal(state, content, state.nation(c.captor), state.nation(c.owner), state.settlement(c.settlement), o);
    }

    /**
     * The player's faction picks {@code optionId} for the choice waiting at {@code settlementId}: the option's effects
     * apply as an AI captor's do ({@link #apply}), logged in the war as {@code capture_<id>}. A player's capture takes no
     * captives (a real colony loses nobody to 01's siege casualties; D-V158).
     */
    public static Decision decide(final WorldState state, final Content content, final String settlementId, final String optionId, final long day)
    {
        final CaptureChoice c = settlementId == null ? null : state.overhaul.choices.get(settlementId);
        if (c == null)
        {
            return new Decision("gone", null);
        }
        final CaptureOptionDef o = optionId == null ? null : content.captureOptions.get(optionId);
        final String refused = refusal(state, content, c, o);
        if ("gone".equals(refused))
        {
            state.overhaul.choices.remove(settlementId);
        }
        if (refused != null)
        {
            return new Decision(refused, null);
        }
        state.overhaul.choices.remove(settlementId);
        final War w = war(state, c.war);
        final Result r = apply(state, content, w, state.nation(c.captor), state.nation(c.owner), state.settlement(c.settlement), o, day);
        com.aexm.colonynations.war.Wars.log(w, day, "capture_" + o.id, c.settlement, 0);
        return new Decision(null, r);
    }

    /**
     * Day hook ({@code Wars.day}): a choice past its last day gets Occupy (the town stays occupied; Occupy's order
     * penalty and captive release apply); choices that went stale are dropped. Returns the settlements given Occupy.
     */
    public static List<String> expire(final WorldState state, final Content content, final long day)
    {
        final List<String> out = new ArrayList<>();
        for (final CaptureChoice c : List.copyOf(state.overhaul.choices.values()))
        {
            if (stale(state, c) != null)
            {
                state.overhaul.choices.remove(c.settlement);
            }
            else if (day > c.until && decide(state, content, c.settlement, OCCUPY, day).refused() == null)
            {
                out.add(c.settlement);
            }
            else if (day > c.until)
            {
                state.overhaul.choices.remove(c.settlement);
            }
        }
        return out;
    }

    private static War war(final WorldState state, final String id)
    {
        for (final War w : state.wars)
        {
            if (w.id.equals(id))
            {
                return w;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ effects

    /**
     * Applies {@code o} after {@code captor} took {@code s} from {@code owner} in {@code w} (Colony Nations day
     * {@code day}); {@code s} is in {@code w.heldBy(captor)} already. 01's captives of the losses are the caller's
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
        final boolean realColony = s.state == SettlementState.REAL;
        if (o.killShare > 0)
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
            if (realColony)
            {
                synchronized (REAL)
                {
                    REAL.add(ruin ? new RealJob(s.id, "raze", 0, Map.copyOf(refugees)) : new RealJob(s.id, "kill", killed, Map.of()));
                }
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
        final Nation restored = "liberate".equals(o.holds) ? liberator(state, captor, owner, s) : null;
        if (o.opinion != 0)
        {
            final Relation r = state.relationOrCreate(restored != null ? restored.id : owner.id, captor.id);
            Relations.addModifier(r, new OpinionModifier(MODIFIER + o.id, o.opinion, day, day + o.opinionDays, OpinionModifier.Mode.FIXED));
        }
        boolean left = false;
        if ("leave".equals(o.holds) || ruin || "client".equals(o.holds) || restored != null)
        {
            left = w.heldBy(captor.id).remove(s.id);
        }
        if ("free".equals(o.captives) && restored != null)
        {
            for (final Nation holder : List.of(captor, owner))
            {
                final int n = Captives.held(state, holder.id, restored.id);
                if (n > 0 && Captives.release(state, holder, restored.id, day) != null)
                {
                    freed += n;
                }
            }
        }
        if (restored != null)
        {
            restore(state, restored, owner, s, captor.id, day);
        }
        final boolean subjugated = "client".equals(o.holds);
        if (subjugated)
        {
            state.overhaul.subjugations.put(w.id, captor.id);
        }
        if (ruin)
        {
            s.state = SettlementState.RUIN;
            s.population = 0;
            state.overhaul.razedBy.put(s.id, captor.id);
            Crises.razed(state, content, captor.id, owner.id, s.id, day);
        }
        synchronized (CAPTURED)
        {
            if (CAPTURED.size() >= CAPTURED_MAX)
            {
                CAPTURED.remove(0);
            }
            CAPTURED.add(new Captured(s.id, captor.id, owner.id, o.id));
        }
        return new Result(o.id, goods, MathUtil.round2(emeralds), killed, levels, refugees, ruin, left, freed, dead,
            restored == null ? null : restored.id, subjugated);
    }

    /**
     * Liberate: {@code n} (ended) is restored with {@code s} as its capital; the town leaves {@code owner}, whose capital
     * moves on or who ends when it was its last town (spec 08 section 1.3, {@code Factions.checkCapitals}). 08's capital
     * record notes the restoration by {@code liberator} ({@code Capitals.restored}) before the changes are posted.
     */
    static void restore(final WorldState state, final Nation n, final Nation owner, final Settlement s, final String liberator, final long day)
    {
        final List<Factions.Change> changes = new ArrayList<>();
        n.endedDay = -1;
        Factions.moveSettlement(state, owner, n, s.id, day, changes);
        final String was = n.capital;
        n.capital = s.id;
        // 08 (capitals design 15.29): the CAPITAL_CHANGED below is the restoration, not a loss.
        com.aexm.colonynations.capital.Capitals.restored(state, n, s.id, liberator, day);
        Factions.record(n, day, com.aexm.colonynations.faction.FactionEvent.CAPITAL, s.name, null);
        changes.add(new Factions.Change(Factions.Type.FOUNDED, n.id, null, null));
        changes.add(new Factions.Change(Factions.Type.CAPITAL_CHANGED, n.id, s.id, was));
        changes.addAll(Factions.checkCapitals(state, day));
        synchronized (PENDING)
        {
            PENDING.addAll(changes);
        }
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
