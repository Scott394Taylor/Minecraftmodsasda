package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Fates;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.Pressure;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.perception.Perception;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Promises (spec 10 section 6.4; docs/overhaul/design.md 8.6 and 8.10), Phase 5 part 2b. Pure.
 * <ul>
 *   <li>{@link Kind#BORDER} "stop settling near our border": no new settlement or outpost of the promiser within
 *       {@value #NEAR_CHUNKS} chunks of the asker's border (its territory; without the territory module, of its
 *       settlements) while it runs ({@code promiseDays}).</li>
 *   <li>{@link Kind#MISSIONARIES} "stop sending missionaries": the promiser's missions in the asker's towns are recalled
 *       at once, and no new one is sent while it runs (07's missions).</li>
 *   <li>{@link Kind#OUTPOST} "move your outpost": the named outpost is abandoned (or lost) within {@value #OUTPOST_DAYS}
 *       days; an AI promiser abandons it at once.</li>
 * </ul>
 * An AI asked answers at once ({@link #accepts}); a player's faction answers on the leader page within
 * {@value #ANSWER_DAYS} days, silence being a refusal. A refusal gives the asker grievance {@code refused_promise} (10);
 * a broken promise gives it grievance {@code broken_promise} (25) and 01's casus belli {@code broken_promise}, and costs
 * the promiser Reliability 10; a promise kept to its end gives the promiser Reliability +2 (as a treaty kept). AI
 * factions keep their promises (their founding and missions skip what they promised: {@link #forbids},
 * {@link #withholds}) and ask on their review day. At most one request per pair (each way) in {@value #ASK_DAYS} days.
 */
public final class Promises
{
    /** Server config {@code overhaul.diplomacy}: promises on, how long a border or missionary promise runs, AI requests. */
    public record Settings(boolean promises, int days, boolean aiAsks)
    {
        public static Settings off()
        {
            return new Settings(false, 60, true);
        }

        public static Settings defaults()
        {
            return new Settings(true, 60, true);
        }

        public boolean any()
        {
            return promises;
        }
    }

    public static volatile Settings settings = Settings.off();

    /** "Near our border": within this many chunks of the asker's territory. */
    public static final int NEAR_CHUNKS = 32;
    /** An outpost promise is due after this many days. */
    public static final int OUTPOST_DAYS = 20;
    /** A player's faction answers a request within this many days. */
    public static final int ANSWER_DAYS = 5;
    /** One request per pair (each way) in this many days. */
    public static final int ASK_DAYS = 30;
    /** A border request names a settlement founded in the last this many days. */
    public static final int RECENT_DAYS = 30;
    /** Ended promises stay on the record (the leader page) this many days. */
    public static final int MEMORY_DAYS = 30;
    /** An AI promises a border or missionary request at this opinion or more ... */
    public static final double AI_ACCEPTS = 25;
    /** ... or when the asker's Balance of Power is this much higher. */
    public static final double AI_FEARS = 10;
    /** An outpost request: opinion. */
    public static final double AI_ACCEPTS_OUTPOST = 40;
    /** An outpost request: the asker's power lead. */
    public static final double AI_FEARS_OUTPOST = 20;
    /** An AI never promises a faction it holds this much grievance against. */
    public static final double AI_GRUDGE = 40;
    /** 01's casus belli a broken promise gives (data {@code casus_belli/broken_promise.json}). */
    public static final String CASUS_BELLI = "broken_promise";
    /** The abandonment reason of an outpost given up for a promise. */
    public static final String ABANDON_REASON = "promise";

    public enum Kind
    {
        BORDER,
        MISSIONARIES,
        OUTPOST;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind byId(final String id)
        {
            for (final Kind k : values())
            {
                if (k.id().equals(id))
                {
                    return k;
                }
            }
            return null;
        }
    }

    public enum Verdict
    {
        /** Promised (an AI answered yes, or a player's faction pressed "Promise"). */
        OK,
        /** The request waits for a player's faction to answer. */
        PENDING,
        REFUSED,
        OFF,
        INVALID,
        UNMET,
        AT_WAR,
        ALREADY,
        COOLDOWN,
        NO_OUTPOST,
        NO_REQUEST;

        public String key()
        {
            return "colonynations.overhaul.promise.verdict." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** What the server tells players: {@code kind} of news about a promise of {@code what}. */
    public enum NewsKind
    {
        ASKED,
        PROMISED,
        REFUSED,
        KEPT,
        BROKEN
    }

    public record News(NewsKind kind, String asker, String promiser, String what, String target)
    {
    }

    /** What the daily run did. */
    public record Day(int asked, int promised, int refused, int kept, int broken, int lapsed)
    {
        public static final Day NONE = new Day(0, 0, 0, 0, 0, 0);
    }

    private Promises()
    {
    }

    // ------------------------------------------------------------------------------------------------ asking

    /** Whether {@code asker} may ask {@code promiser} for {@code kind} today; {@code target} names the outpost. */
    public static Verdict check(final WorldState state, final Kind kind, final String asker, final String promiser, final String target,
                                final long day)
    {
        if (!settings.promises())
        {
            return Verdict.OFF;
        }
        if (kind == null || asker == null || promiser == null || asker.equals(promiser) || Grievances.alive(state, asker) == null
            || Grievances.alive(state, promiser) == null)
        {
            return Verdict.INVALID;
        }
        if (state.relation(asker, promiser) == null)
        {
            return Verdict.UNMET;
        }
        if (Wars.atWar(state, asker, promiser))
        {
            return Verdict.AT_WAR;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        for (final Promise p : rec.promises)
        {
            if (p.running() && asker.equals(p.asker) && promiser.equals(p.promiser) && kind.id().equals(p.kind)
                && (kind != Kind.OUTPOST || p.target.equals(target)))
            {
                return Verdict.ALREADY;
            }
        }
        for (final Promise p : rec.requests)
        {
            if (asker.equals(p.asker) && promiser.equals(p.promiser))
            {
                return Verdict.ALREADY;
            }
        }
        final Long last = rec.asked.get(asker + ">" + promiser);
        if (last != null && day - last < ASK_DAYS)
        {
            return Verdict.COOLDOWN;
        }
        if (kind == Kind.OUTPOST)
        {
            final Settlement o = target == null ? null : state.settlement(target);
            if (o == null || !promiser.equals(o.nation) || !Outposts.isOutpost(o) || o.state == SettlementState.RUIN
                || !near(state, asker, o.dimension, o.x, o.z))
            {
                return Verdict.NO_OUTPOST;
            }
        }
        return Verdict.OK;
    }

    /**
     * {@code asker} asks {@code promiser} for {@code kind}: {@link #check}, then an AI promiser answers at once
     * ({@link #accepts}: {@link Verdict#OK} or {@link Verdict#REFUSED}), a player's faction gets a request to answer
     * within {@value #ANSWER_DAYS} days ({@link Verdict#PENDING}).
     */
    public static Verdict ask(final WorldState state, final Content content, final Kind kind, final String asker, final String promiser,
                              final String target, final long day, final int ledgerCap)
    {
        final Verdict v = check(state, kind, asker, promiser, target, day);
        if (v != Verdict.OK)
        {
            return v;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        rec.asked.put(asker + ">" + promiser, day);
        final Nation p = state.nation(promiser);
        if (!p.isAi())
        {
            rec.requests.add(new Promise(kind, asker, promiser, kind == Kind.OUTPOST ? target : null, day, day + ANSWER_DAYS, Promise.ASKED));
            rec.promiseNews.add(new News(NewsKind.ASKED, asker, promiser, kind.id(), target));
            state.log(new LedgerEntry(day, asker, promiser, "colonynations.overhaul.log.promise_asked",
                List.of(Ledger.nation(asker), Ledger.nation(promiser), Ledger.key("colonynations.overhaul.promise.kind." + kind.id()))), ledgerCap);
            return Verdict.PENDING;
        }
        if (accepts(state, kind, asker, promiser, day))
        {
            promise(state, content, kind, asker, promiser, target, day, ledgerCap);
            return Verdict.OK;
        }
        refuse(state, content, kind, asker, promiser, target, day, ledgerCap);
        return Verdict.REFUSED;
    }

    /**
     * A player's faction answers the request {@code asker} made of it ({@code yes}: promise, else refuse). The request is
     * checked again (a war since, a side gone: {@link Verdict#INVALID} or {@link Verdict#AT_WAR}; the outpost gone:
     * the request is dropped as kept).
     */
    public static Verdict answer(final WorldState state, final Content content, final String promiser, final String asker, final boolean yes,
                                 final long day, final int ledgerCap)
    {
        if (!settings.promises())
        {
            return Verdict.OFF;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        Promise req = null;
        for (final Promise p : rec.requests)
        {
            if (promiser.equals(p.promiser) && asker.equals(p.asker))
            {
                req = p;
                break;
            }
        }
        if (req == null)
        {
            return Verdict.NO_REQUEST;
        }
        rec.requests.remove(req);
        if (Grievances.alive(state, asker) == null || Grievances.alive(state, promiser) == null)
        {
            return Verdict.INVALID;
        }
        if (Wars.atWar(state, asker, promiser))
        {
            return Verdict.AT_WAR;
        }
        final Kind kind = req.kindOf();
        if (yes)
        {
            promise(state, content, kind, asker, promiser, req.target, day, ledgerCap);
            return Verdict.OK;
        }
        refuse(state, content, kind, asker, promiser, req.target, day, ledgerCap);
        return Verdict.REFUSED;
    }

    /**
     * An AI promiser's answer: never to a faction it holds grievance {@value #AI_GRUDGE}+ against; otherwise yes at
     * opinion {@value #AI_ACCEPTS}+ (an outpost {@value #AI_ACCEPTS_OUTPOST}+) or when the asker's Balance of Power is
     * {@value #AI_FEARS} (an outpost {@value #AI_FEARS_OUTPOST}) or more above its own (both rated by 04).
     */
    public static boolean accepts(final WorldState state, final Kind kind, final String asker, final String promiser, final long day)
    {
        if (Grievances.value(state, promiser, asker) >= AI_GRUDGE)
        {
            return false;
        }
        final Relation r = state.relation(asker, promiser);
        final double opinion = r == null ? 0 : Relations.opinion(r, day);
        final boolean outpost = kind == Kind.OUTPOST;
        if (opinion >= (outpost ? AI_ACCEPTS_OUTPOST : AI_ACCEPTS))
        {
            return true;
        }
        final double a = power(state, asker);
        final double p = power(state, promiser);
        return !Double.isNaN(a) && !Double.isNaN(p) && a - p >= (outpost ? AI_FEARS_OUTPOST : AI_FEARS);
    }

    // ------------------------------------------------------------------------------------------------ outcomes

    /** The promise is made: what it starts at once (missions recalled, an AI's outpost abandoned), log and news. */
    static Promise promise(final WorldState state, final Content content, final Kind kind, final String asker, final String promiser,
                           final String target, final long day, final int ledgerCap)
    {
        final long until = day + (kind == Kind.OUTPOST ? OUTPOST_DAYS : Math.max(1, settings.days()));
        final Promise p = new Promise(kind, asker, promiser, kind == Kind.OUTPOST ? target : null, day, until, Promise.RUNNING);
        final Nation n = state.nation(promiser);
        switch (kind)
        {
            case BORDER -> p.had = new ArrayList<>(n.settlements);
            case MISSIONARIES -> recall(state, promiser, asker, day);
            case OUTPOST -> {
                final Settlement o = state.settlement(target);
                if (n.isAi() && o != null)
                {
                    Fates.abandon(state, o, ABANDON_REASON, day);
                }
            }
        }
        state.overhaul.diplomacy.promises.add(p);
        state.overhaul.diplomacy.promiseNews.add(new News(NewsKind.PROMISED, asker, promiser, kind.id(), p.target));
        state.log(new LedgerEntry(day, promiser, asker, "colonynations.overhaul.log.promised",
            List.of(Ledger.nation(promiser), Ledger.nation(asker), Ledger.key("colonynations.overhaul.promise.kind." + kind.id()))), ledgerCap);
        return p;
    }

    /** A refusal: the asker holds grievance {@code refused_promise} against the promiser (while grievances run). */
    static void refuse(final WorldState state, final Content content, final Kind kind, final String asker, final String promiser,
                       final String target, final long day, final int ledgerCap)
    {
        if (DiplomacyRules.settings.grievances())
        {
            Grievances.add(state, content, asker, promiser, Grievances.REFUSED_PROMISE, false, day);
        }
        state.overhaul.diplomacy.promiseNews.add(new News(NewsKind.REFUSED, asker, promiser, kind.id(), target));
        state.log(new LedgerEntry(day, promiser, asker, "colonynations.overhaul.log.promise_refused",
            List.of(Ledger.nation(promiser), Ledger.nation(asker), Ledger.key("colonynations.overhaul.promise.kind." + kind.id()))), ledgerCap);
    }

    /** A broken promise: grievance {@code broken_promise}, 01's casus belli, Reliability -10, news and the API event. */
    static void broken(final WorldState state, final Content content, final Promise p, final long day, final int ledgerCap)
    {
        p.state = Promise.BROKEN;
        p.ended = day;
        if (DiplomacyRules.settings.grievances())
        {
            Grievances.add(state, content, p.asker, p.promiser, Grievances.BROKEN_PROMISE, false, day);
        }
        if (DiplomacyRules.settings.reliability())
        {
            Reliability.change(state, p.promiser, -Reliability.BROKEN_PROMISE);
        }
        if (content.casusBelli.containsKey(CASUS_BELLI))
        {
            Wars.addGrievance(state, content, p.asker, p.promiser, CASUS_BELLI, day);
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        rec.promiseNews.add(new News(NewsKind.BROKEN, p.asker, p.promiser, p.kind, p.target));
        rec.brokenNow.add(p);
        state.log(new LedgerEntry(day, p.promiser, p.asker, "colonynations.overhaul.log.promise_broken",
            List.of(Ledger.nation(p.promiser), Ledger.nation(p.asker), Ledger.key("colonynations.overhaul.promise.kind." + p.kind))), ledgerCap);
    }

    private static void kept(final WorldState state, final Promise p, final long day, final int ledgerCap)
    {
        p.state = Promise.KEPT;
        p.ended = day;
        if (DiplomacyRules.settings.reliability())
        {
            Reliability.change(state, p.promiser, Reliability.KEPT);
        }
        state.overhaul.diplomacy.promiseNews.add(new News(NewsKind.KEPT, p.asker, p.promiser, p.kind, p.target));
        state.log(new LedgerEntry(day, p.promiser, p.asker, "colonynations.overhaul.log.promise_kept",
            List.of(Ledger.nation(p.promiser), Ledger.nation(p.asker), Ledger.key("colonynations.overhaul.promise.kind." + p.kind))), ledgerCap);
    }

    /** Ends the promiser's running missions in the asker's towns today (07's missions count while day &lt; end). */
    static int recall(final WorldState state, final String promiser, final String asker, final long day)
    {
        if (state.religion == null)
        {
            return 0;
        }
        int n = 0;
        for (final ReligionRecord.Mission m : state.religion.missions)
        {
            final Settlement s = state.settlement(m.target);
            if (promiser.equals(m.faction) && s != null && asker.equals(s.nation) && m.end > day)
            {
                m.end = Math.max(m.start, day);
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * The day's promises: expired requests are refused; running promises lapse (war, a side gone), break or are kept;
     * an AI that promised an outpost tries again to abandon it; ended promises are forgotten after
     * {@value #MEMORY_DAYS} days; AI factions on their review day ask (one request each).
     */
    public static Day day(final WorldState state, final Content content, final long overhaulDay, final long cnDay, final int ledgerCap)
    {
        if (!settings.promises())
        {
            return Day.NONE;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        int refused = 0;
        for (final Iterator<Promise> it = rec.requests.iterator(); it.hasNext(); )
        {
            final Promise q = it.next();
            if (Grievances.alive(state, q.asker) == null || Grievances.alive(state, q.promiser) == null || Wars.atWar(state, q.asker, q.promiser))
            {
                it.remove();
            }
            else if (cnDay > q.until)
            {
                it.remove();
                refuse(state, content, q.kindOf(), q.asker, q.promiser, q.target, cnDay, ledgerCap);
                refused++;
            }
        }
        int kept = 0;
        int broken = 0;
        int lapsed = 0;
        for (final Promise p : List.copyOf(rec.promises))
        {
            if (!p.running())
            {
                continue;
            }
            if (Grievances.alive(state, p.asker) == null || Grievances.alive(state, p.promiser) == null || Wars.atWar(state, p.asker, p.promiser))
            {
                p.state = Promise.LAPSED;
                p.ended = cnDay;
                lapsed++;
                continue;
            }
            if (breached(state, p, cnDay))
            {
                broken(state, content, p, cnDay, ledgerCap);
                broken++;
                continue;
            }
            if (p.kindOf() == Kind.OUTPOST)
            {
                final Settlement o = state.settlement(p.target);
                if (gone(o, p.promiser))
                {
                    kept(state, p, cnDay, ledgerCap);
                    kept++;
                }
                else if (state.nation(p.promiser).isAi())
                {
                    Fates.abandon(state, o, ABANDON_REASON, cnDay);
                }
                continue;
            }
            if (cnDay >= p.until)
            {
                kept(state, p, cnDay, ledgerCap);
                kept++;
            }
        }
        rec.promises.removeIf(p -> !p.running() && cnDay - p.ended > MEMORY_DAYS);
        rec.asked.entrySet().removeIf(e -> cnDay - e.getValue() >= ASK_DAYS);
        int asked = 0;
        int promised = 0;
        if (settings.aiAsks())
        {
            for (final Nation n : new TreeMap<>(state.nations).values())
            {
                if (!n.isAi() || n.ended() || Math.floorMod(n.id.hashCode() + 7, DiplomacyDay.AI_REVIEW_DAYS)
                    != Math.floorMod(overhaulDay, DiplomacyDay.AI_REVIEW_DAYS))
                {
                    continue;
                }
                final Verdict v = aiAsk(state, content, n, cnDay, ledgerCap);
                if (v != null)
                {
                    asked++;
                    if (v == Verdict.OK)
                    {
                        promised++;
                    }
                    else if (v == Verdict.REFUSED)
                    {
                        refused++;
                    }
                }
            }
        }
        return new Day(asked, promised, refused, kept, broken, lapsed);
    }

    /** Whether the running promise {@code p} is broken today. */
    static boolean breached(final WorldState state, final Promise p, final long day)
    {
        final Nation n = state.nation(p.promiser);
        switch (p.kindOf())
        {
            case BORDER -> {
                for (final String id : n.settlements)
                {
                    final Settlement s = state.settlement(id);
                    if (s != null && s.state != SettlementState.RUIN && s.foundedDay >= p.day && !p.had.contains(id)
                        && near(state, p.asker, s.dimension, s.x, s.z))
                    {
                        return true;
                    }
                }
                return false;
            }
            case MISSIONARIES -> {
                if (state.religion == null)
                {
                    return false;
                }
                for (final ReligionRecord.Mission m : state.religion.missions)
                {
                    final Settlement s = state.settlement(m.target);
                    if (p.promiser.equals(m.faction) && s != null && p.asker.equals(s.nation) && m.start >= p.day && m.end > p.day)
                    {
                        return true;
                    }
                }
                return false;
            }
            case OUTPOST -> {
                return day >= p.until && !gone(state.settlement(p.target), p.promiser);
            }
            default -> {
                return false;
            }
        }
    }

    /** The outpost is no longer the promiser's standing settlement: abandoned (a ruin), lost or gone. */
    private static boolean gone(final Settlement o, final String promiser)
    {
        return o == null || o.state == SettlementState.RUIN || !promiser.equals(o.nation);
    }

    /**
     * An AI faction's request on its review day: to the first faction (by id) it has met, is not at war, friends or allied
     * with, and may ask, the first that fits of: give up an outpost near its border, stop settling near its border (a
     * settlement founded there in the last {@value #RECENT_DAYS} days), stop sending missionaries (one in its towns now).
     * Returns the verdict, or null when it asked nothing.
     */
    public static Verdict aiAsk(final WorldState state, final Content content, final Nation n, final long day, final int ledgerCap)
    {
        for (final Nation o : new TreeMap<>(state.nations).values())
        {
            if (o.id.equals(n.id) || o.ended() || state.relation(n.id, o.id) == null || Wars.atWar(state, n.id, o.id)
                || DiplomacyRules.friends(state, content, n.id, o.id, day) || Perception.allied(state, n.id, o.id, day))
            {
                continue;
            }
            final Settlement outpost = nearestOutpost(state, n.id, o);
            if (outpost != null && check(state, Kind.OUTPOST, n.id, o.id, outpost.id, day) == Verdict.OK)
            {
                return ask(state, content, Kind.OUTPOST, n.id, o.id, outpost.id, day, ledgerCap);
            }
            if (settledNear(state, n.id, o, day) && check(state, Kind.BORDER, n.id, o.id, null, day) == Verdict.OK)
            {
                return ask(state, content, Kind.BORDER, n.id, o.id, null, day, ledgerCap);
            }
            if (missions(state, o.id, n.id, day) && Alliances.level(state, n.id, o.id, Alliances.Type.RELIGIOUS, day) == 0
                && check(state, Kind.MISSIONARIES, n.id, o.id, null, day) == Verdict.OK)
            {
                return ask(state, content, Kind.MISSIONARIES, n.id, o.id, null, day, ledgerCap);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ rules for others

    /**
     * True when {@code faction} promised not to settle near the border of a faction whose border lies within
     * {@value #NEAR_CHUNKS} chunks of the spot: AI founding (01's {@code Founding.joinable}, 05's {@code Outposts.check})
     * skips it, so AI factions keep their promises.
     */
    public static boolean forbids(final WorldState state, final String faction, final String dimension, final int x, final int z)
    {
        if (!settings.promises() || faction == null)
        {
            return false;
        }
        for (final Promise p : state.overhaul.diplomacy.promises)
        {
            if (p.running() && p.kindOf() == Kind.BORDER && faction.equals(p.promiser) && near(state, p.asker, dimension, x, z))
            {
                return true;
            }
        }
        return false;
    }

    /** True when {@code sender} promised {@code host} to send no missionaries (07's AI missions skip its towns). */
    public static boolean withholds(final WorldState state, final String sender, final String host)
    {
        if (!settings.promises() || sender == null || host == null)
        {
            return false;
        }
        for (final Promise p : state.overhaul.diplomacy.promises)
        {
            if (p.running() && p.kindOf() == Kind.MISSIONARIES && sender.equals(p.promiser) && host.equals(p.asker))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * True when the spot lies within {@value #NEAR_CHUNKS} chunks of {@code faction}'s border: a chunk it owns within that
     * many chunks (03's map, {@link Pressure#owners}, while the territory module runs), else one of its standing
     * settlements within that many chunks plus its radius.
     */
    public static boolean near(final WorldState state, final String faction, final String dimension, final int x, final int z)
    {
        final Nation n = state.nation(faction);
        if (n == null || dimension == null)
        {
            return false;
        }
        final Pressure.Owners owners = Pressure.owners;
        if (owners != null)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            final int r2 = NEAR_CHUNKS * NEAR_CHUNKS;
            for (int dx = -NEAR_CHUNKS; dx <= NEAR_CHUNKS; dx++)
            {
                for (int dz = -NEAR_CHUNKS; dz <= NEAR_CHUNKS; dz++)
                {
                    if (dx * dx + dz * dz <= r2 && faction.equals(owners.at(dimension, cx + dx, cz + dz)))
                    {
                        return true;
                    }
                }
            }
            return false;
        }
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s != null && s.state != SettlementState.RUIN && dimension.equals(s.dimension)
                && Math.hypot(s.x - x, s.z - z) <= NEAR_CHUNKS * 16.0 + s.radius)
            {
                return true;
            }
        }
        return false;
    }

    /** {@code other}'s standing outpost nearest {@code asker}'s settlements among those near its border, or null. */
    public static Settlement nearestOutpost(final WorldState state, final String asker, final Nation other)
    {
        final Nation a = state.nation(asker);
        if (a == null || other == null)
        {
            return null;
        }
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final String id : other.settlements)
        {
            final Settlement o = state.settlement(id);
            if (o == null || !Outposts.isOutpost(o) || o.state == SettlementState.RUIN || !near(state, asker, o.dimension, o.x, o.z))
            {
                continue;
            }
            for (final String aid : a.settlements)
            {
                final Settlement s = state.settlement(aid);
                if (s != null && s.state != SettlementState.RUIN && o.dimension.equals(s.dimension))
                {
                    final double d = Math.hypot(s.x - o.x, s.z - o.z);
                    if (d < bestD || d == bestD && best != null && o.id.compareTo(best.id) < 0)
                    {
                        best = o;
                        bestD = d;
                    }
                }
            }
        }
        return best;
    }

    /** {@code other} founded a settlement or outpost near {@code asker}'s border in the last {@value #RECENT_DAYS} days. */
    static boolean settledNear(final WorldState state, final String asker, final Nation other, final long day)
    {
        for (final String id : other.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s != null && s.state != SettlementState.RUIN && day - s.foundedDay <= RECENT_DAYS && near(state, asker, s.dimension, s.x, s.z))
            {
                return true;
            }
        }
        return false;
    }

    /** {@code sender} has a running mission in one of {@code host}'s towns. */
    static boolean missions(final WorldState state, final String sender, final String host, final long day)
    {
        if (state.religion == null)
        {
            return false;
        }
        for (final ReligionRecord.Mission m : state.religion.missions)
        {
            final Settlement s = state.settlement(m.target);
            if (sender.equals(m.faction) && s != null && host.equals(s.nation) && m.start <= day && day < m.end)
            {
                return true;
            }
        }
        return false;
    }

    /** Running promises and open requests between the two, either way (the leader page). */
    public static List<Promise> between(final WorldState state, final String a, final String b)
    {
        final List<Promise> out = new ArrayList<>();
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        for (final List<Promise> list : List.of(rec.requests, rec.promises))
        {
            for (final Promise p : list)
            {
                if (a.equals(p.asker) && b.equals(p.promiser) || b.equals(p.asker) && a.equals(p.promiser))
                {
                    out.add(p);
                }
            }
        }
        return out;
    }

    private static double power(final WorldState state, final String id)
    {
        final PowerRecord p = state.power.get(id);
        return p == null || p.day < 0 ? Double.NaN : p.bop;
    }
}
