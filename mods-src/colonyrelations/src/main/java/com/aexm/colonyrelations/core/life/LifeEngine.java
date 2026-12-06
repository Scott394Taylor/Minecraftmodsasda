package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.Compatibility;
import com.aexm.colonyrelations.core.life.LifeView.Person;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Citizen-to-citizen life paths (spec section 5) as plain rules over {@link Relations}: no Minecraft or MineColonies
 * types, so the same code runs in game and in the 40-citizen unit test. Each adult takes one weighted social action
 * per leisure hour; {@link #daily} handles the slow checks (strain, neglect, separation, grief). Children never act
 * here and every bond still goes through RomanceGate inside {@link Relations#setBond}.
 * <p>
 * Since Phase 3 every romantic step (flirt, date, courting, proposal) uses {@link RomanceRules}, the same rules and
 * numbers a player meets: what decides is how the one being asked feels about the one asking. Citizens only add
 * their own reasons to ask (a crush, and asking only when the odds look fair).
 */
public final class LifeEngine
{
    private enum Act
    {
        CHAT, FAVOR, WOO, FLIRT, COURT, DATE, ARGUE, PROPOSE
    }

    private record Option(Act act, int target, float weight)
    {
    }

    /** Ring states stored under {@link #directed}("ringok", proposer, partner). RING_WITHOUT only with ringlessProposals on. */
    public static final long RING_NONE = 0, RING_HELD = 1, RING_WITHOUT = 2;

    private final LifeView view;
    private final Relations rel;
    private final LifeTuning t;
    private final Random rnd;
    private final LifeSignal.Sink sink;
    private final Map<Integer, Person> byId = new HashMap<>();
    private final List<Person> adults = new ArrayList<>();
    private final Map<Integer, Integer> partners = new HashMap<>();

    public LifeEngine(final LifeView view, final Relations rel, final LifeTuning tuning, final Random rnd, final LifeSignal.Sink sink)
    {
        this.view = view;
        this.rel = rel;
        this.t = tuning;
        this.rnd = rnd;
        this.sink = sink;
        for (final Person p : view.people())
        {
            byId.put(p.id(), p);
            if (!p.child())
            {
                adults.add(p);
            }
        }
    }

    /** Key for a fact about an unordered pair. */
    public static String pair(final String what, final int a, final int b)
    {
        return what + "|" + Math.min(a, b) + "|" + Math.max(a, b);
    }

    /** Key for a fact about a toward b. */
    public static String directed(final String what, final int a, final int b)
    {
        return what + "|" + a + ">" + b;
    }

    public static String single(final String what, final int a)
    {
        return what + "|" + a;
    }

    // ---- hourly ------------------------------------------------------------------------------------------------------

    /** One leisure hour: every adult not already pulled into someone else's date takes one action. */
    public void hour(final long day, final int hour)
    {
        if (!t.leisureHours.contains(hour) || adults.size() < 2)
        {
            return;
        }
        final List<Person> order = new ArrayList<>(adults);
        Collections.shuffle(order, rnd);
        final Set<Integer> busy = new HashSet<>();
        for (final Person self : order)
        {
            if (!busy.contains(self.id()))
            {
                act(self, day, busy);
            }
        }
    }

    private void act(final Person self, final long day, final Set<Integer> busy)
    {
        final int me = self.id();
        final List<Option> options = new ArrayList<>();
        final int partner = partnerOf(me);
        final boolean grieving = rel.mark(single("widowed", me), -1) >= 0;
        // A citizen courting, engaged to or married to a player has no romance among citizens (one partner at a time).
        final boolean takenByPlayer = rel.bondedToPlayer(me);

        final int chatWith = chatTarget(self, partner, grieving || takenByPlayer);
        if (chatWith >= 0 && canAct(me, chatWith, day))
        {
            options.add(new Option(Act.CHAT, chatWith, 3f));
        }
        final int favorFor = favorTarget(me);
        if (favorFor >= 0 && canAct(me, favorFor, day))
        {
            options.add(new Option(Act.FAVOR, favorFor, 2f));
        }

        if (partner >= 0)
        {
            final RomanticState state = rel.state(me, partner);
            if (state != RomanticState.SEPARATED)
            {
                if (!busy.contains(partner) && canAct(me, partner, day) && rel.mark(directed("dcd", me, partner), -1) <= day)
                {
                    options.add(new Option(Act.DATE, partner, state == RomanticState.MARRIED ? 2f : 7f));
                }
                final int clash = Compatibility.clashingPairs(rel.traits(me), rel.traits(partner), sameWork(self, byId.get(partner)));
                final boolean jealous = rel.traits(me).contains(Trait.JEALOUS);
                final float tense = rel.get(me, partner, Stat.TENSION) > 50f ? 0.5f : 0f;
                options.add(new Option(Act.ARGUE, partner, 0.1f + 0.5f * clash + (jealous ? 0.2f : 0f) + tense));
                if (state == RomanticState.COURTING && t.enableMarriage && canAct(me, partner, day)
                    && rel.get(me, partner, Stat.ROMANCE) >= t.proposeMinRomance
                    && RomanceRules.lock(RomanceRules.Step.PROPOSE, feelings(partner, me), t) == null
                    && rel.mark(directed("cd", me, partner), -1) <= day)
                {
                    options.add(new Option(Act.PROPOSE, partner, 9f));
                }
            }
        }
        else if (t.enableRomance && !grieving && !takenByPlayer)
        {
            final int crush = crush(self, day);
            if (crush >= 0 && canAct(me, crush, day))
            {
                // Citizens read the room: they ask only when the odds are fair, and otherwise spend the hour winning the
                // other one over (a chat or a favor). Refusal stays a normal outcome of every roll.
                options.add(new Option(Act.WOO, crush, 4f));
                final List<Trait> mine = rel.traits(me);
                final RomanceRules.Feelings theirs = feelings(crush, me);
                if (rel.get(me, crush, Stat.ROMANCE) >= t.courtMinRomance
                    && RomanceRules.lock(RomanceRules.Step.COURT, theirs, t) == null
                    && RomanceRules.courtChance(theirs, t) >= t.courtAskAt)
                {
                    options.add(new Option(Act.COURT, crush, 9f));
                }
                if (RomanceRules.lock(RomanceRules.Step.DATE, theirs, t) == null && rel.mark(directed("dcd", me, crush), -1) <= day
                    && !busy.contains(crush) && RomanceRules.dateChance(theirs) >= t.dateAskAt)
                {
                    options.add(new Option(Act.DATE, crush, 6f));
                }
                if (RomanceRules.lock(RomanceRules.Step.FLIRT, theirs, t) == null && RomanceRules.flirtChance(theirs) >= t.flirtAskAt)
                {
                    options.add(new Option(Act.FLIRT, crush, 5f + (mine.contains(Trait.ROMANTIC) ? 2f : 0f) - (mine.contains(Trait.RESERVED) ? 1f : 0f)));
                }
            }
        }

        final Option chosen = pick(options);
        if (chosen == null)
        {
            return;
        }
        if (chosen.act() != Act.ARGUE)
        {
            spend(me, chosen.target(), day);
        }
        switch (chosen.act())
        {
            case CHAT -> chat(me, chosen.target());
            case FAVOR -> favor(me, chosen.target());
            case WOO ->
            {
                if (rnd.nextBoolean())
                {
                    chat(me, chosen.target());
                }
                else
                {
                    favor(me, chosen.target());
                }
            }
            case FLIRT -> flirt(me, chosen.target());
            case COURT -> court(me, chosen.target(), day);
            case DATE -> date(me, chosen.target(), day, busy);
            case ARGUE -> argue(me, chosen.target(), day);
            case PROPOSE -> propose(me, chosen.target(), day);
        }
    }

    private Option pick(final List<Option> options)
    {
        float total = 0f;
        for (final Option o : options)
        {
            total += Math.max(0f, o.weight());
        }
        if (total <= 0f)
        {
            return null;
        }
        float roll = rnd.nextFloat() * total;
        for (final Option o : options)
        {
            roll -= Math.max(0f, o.weight());
            if (roll < 0f)
            {
                return o;
            }
        }
        return options.get(options.size() - 1);
    }

    /** How {@code listener} feels about {@code asker}, for {@link RomanceRules}. */
    public RomanceRules.Feelings feelings(final int listener, final int asker)
    {
        return new RomanceRules.Feelings(rel.tier(listener, asker), rel.state(listener, asker), rel.get(listener, asker, Stat.AFFINITY),
            rel.get(listener, asker, Stat.TRUST), rel.get(listener, asker, Stat.ROMANCE), rel.get(listener, asker, Stat.TENSION),
            Compatibility.harmonizingPairs(rel.traits(asker), rel.traits(listener)));
    }

    /**
     * Social actions a spent on b today, saved as day * 16 + count under "acts|a>b". Like a player's daily actions, the
     * limit is on the one asking: each of two citizens has their own three a day toward the other.
     */
    private int actionsToday(final int a, final int b, final long day)
    {
        final long v = rel.mark(directed("acts", a, b), -1);
        return v >= 0 && v / 16 == day ? (int) (v % 16) : 0;
    }

    private boolean canAct(final int a, final int b, final long day)
    {
        return actionsToday(a, b, day) < t.actionsPerDay;
    }

    private void spend(final int a, final int b, final long day)
    {
        rel.setMark(directed("acts", a, b), day * 16 + Math.min(15, actionsToday(a, b, day) + 1));
    }

    // ---- who ---------------------------------------------------------------------------------------------------------

    /** The citizen this one is courting, engaged to, married to or separated from; -1 if none. */
    public int partnerOf(final int id)
    {
        final Integer cached = partners.get(id);
        if (cached != null)
        {
            return cached;
        }
        int found = -1;
        for (final int other : rel.known(id))
        {
            if (byId.containsKey(other) && rel.state(id, other).exclusive())
            {
                found = other;
                break;
            }
        }
        partners.put(id, found);
        return found;
    }

    private void bondChanged(final int a, final int b)
    {
        partners.remove(a);
        partners.remove(b);
    }

    private boolean pairingAllows(final Person a, final Person b)
    {
        return t.pairing == LifeTuning.Pairing.ANY || a.female() != b.female();
    }

    /** Could a start or continue a romance with b right now? (RomanceGate still has the last word in setBond.) */
    private boolean eligible(final Person a, final Person b, final long day)
    {
        return b != null && a.id() != b.id() && !a.child() && !b.child() && pairingAllows(a, b)
            && !view.related(a.id(), b.id())
            && partnerOf(b.id()) < 0
            && rel.mark(single("widowed", b.id()), -1) < 0
            && rel.mark(directed("cd", a.id(), b.id()), -1) <= day
            && rel.state(a.id(), b.id()) != RomanticState.DIVORCED;
    }

    private int crush(final Person self, final long day)
    {
        int best = -1;
        float bestScore = -1f;
        for (final int other : rel.known(self.id()))
        {
            final Person p = byId.get(other);
            if (!eligible(self, p, day)
                || rel.bondedToPlayer(other)
                || rel.get(self.id(), other, Stat.FAMILIARITY) < t.crushMinFamiliarity
                || rel.get(self.id(), other, Stat.AFFINITY) < t.crushMinAffinity)
            {
                continue;
            }
            final float score = rel.get(self.id(), other, Stat.ROMANCE) + 0.25f * rel.get(self.id(), other, Stat.AFFINITY)
                + 0.5f * rel.get(other, self.id(), Stat.ROMANCE);
            if (score > bestScore || (score == bestScore && other < best))
            {
                best = other;
                bestScore = score;
            }
        }
        return best;
    }

    private int chatTarget(final Person self, final int partner, final boolean grieving)
    {
        final int me = self.id();
        final float roll = rnd.nextFloat();
        if (partner < 0 && !grieving && t.enableRomance && roll < 0.5f)
        {
            // Singles mingle: half their chats are with someone they could one day court.
            final List<Person> pool = new ArrayList<>();
            for (final Person p : adults)
            {
                if (p.id() != me && pairingAllows(self, p) && !view.related(me, p.id()) && partnerOf(p.id()) < 0 && !rel.bondedToPlayer(p.id()))
                {
                    pool.add(p);
                }
            }
            if (!pool.isEmpty())
            {
                // Prefer people already known a little, so acquaintances deepen instead of staying shallow everywhere.
                Person choice = pool.get(rnd.nextInt(pool.size()));
                for (int i = 0; i < 2; i++)
                {
                    final Person alt = pool.get(rnd.nextInt(pool.size()));
                    if (rel.get(me, alt.id(), Stat.FAMILIARITY) > rel.get(me, choice.id(), Stat.FAMILIARITY))
                    {
                        choice = alt;
                    }
                }
                return choice.id();
            }
        }
        final List<Integer> known = new ArrayList<>();
        for (final int other : rel.known(me))
        {
            if (byId.containsKey(other) && !byId.get(other).child())
            {
                known.add(other);
            }
        }
        if (!known.isEmpty() && roll < 0.85f)
        {
            return known.get(rnd.nextInt(known.size()));
        }
        final Person stranger = adults.get(rnd.nextInt(adults.size()));
        return stranger.id() == me ? -1 : stranger.id();
    }

    private int favorTarget(final int me)
    {
        final List<Integer> pool = new ArrayList<>();
        for (final int other : rel.known(me))
        {
            if (byId.containsKey(other) && !byId.get(other).child()
                && rel.get(me, other, Stat.FAMILIARITY) >= 10f && rel.get(me, other, Stat.AFFINITY) >= 0f)
            {
                pool.add(other);
            }
        }
        return pool.isEmpty() ? -1 : pool.get(rnd.nextInt(pool.size()));
    }

    private static boolean sameWork(final Person a, final Person b)
    {
        return a != null && b != null && a.work() != null && a.work().equals(b.work());
    }

    private static float clamp(final float v, final float lo, final float hi)
    {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- actions -----------------------------------------------------------------------------------------------------

    private void both(final int a, final int b, final Stat stat, final float amount, final String reason)
    {
        rel.modify(a, b, stat, amount, reason);
        rel.modify(b, a, stat, amount, reason);
    }

    private void chat(final int a, final int b)
    {
        both(a, b, Stat.FAMILIARITY, t.chatFamiliarity, "colonyrelations:chat");
        final int h = Compatibility.harmonizingPairs(rel.traits(a), rel.traits(b));
        final int c = Compatibility.clashingPairs(rel.traits(a), rel.traits(b), sameWork(byId.get(a), byId.get(b)));
        if (h > c || (h == c && rnd.nextFloat() < 0.6f))
        {
            both(a, b, Stat.AFFINITY, t.chatAffinity, "colonyrelations:chat");
        }
        else if (c > h && rnd.nextFloat() < 0.5f)
        {
            both(a, b, Stat.AFFINITY, -t.chatAffinity, "colonyrelations:chat_clash");
        }
        if (rel.get(a, b, Stat.AFFINITY) >= 30f && rel.get(b, a, Stat.AFFINITY) >= 30f)
        {
            both(a, b, Stat.TRUST, 1f, "colonyrelations:confided");
        }
    }

    private void favor(final int a, final int b)
    {
        rel.modify(b, a, Stat.AFFINITY, t.favorAffinity, "colonyrelations:favor");
        rel.modify(b, a, Stat.TRUST, t.favorTrust, "colonyrelations:favor");
        rel.modify(a, b, Stat.AFFINITY, 1f, "colonyrelations:favor");
    }

    /** Spec 12 flirt chance, from b's side (RomanceRules#flirtChance). */
    public float flirtChance(final int a, final int b)
    {
        return RomanceRules.flirtChance(feelings(b, a));
    }

    private void flirt(final int a, final int b)
    {
        if (rnd.nextFloat() < flirtChance(a, b))
        {
            // Both enjoyed it: for a player only the citizen's side exists, between citizens both sides do.
            both(a, b, Stat.ROMANCE, t.flirtRomance, "colonyrelations:flirt");
        }
        else
        {
            rel.modify(b, a, Stat.TENSION, t.flirtFailTension, "colonyrelations:flirt_failed");
            rel.modify(b, a, Stat.AFFINITY, t.flirtFailAffinity, "colonyrelations:flirt_failed");
        }
    }

    /** Spec 5 courtship chance, from b's side (RomanceRules#courtChance). */
    public float courtChance(final int a, final int b)
    {
        return RomanceRules.courtChance(feelings(b, a), t);
    }

    private void court(final int a, final int b, final long day)
    {
        if (rnd.nextFloat() < courtChance(a, b) && rel.setBond(a, b, RomanticState.COURTING))
        {
            bondChanged(a, b);
            both(a, b, Stat.TRUST, t.courtAcceptedTrust, "colonyrelations:courting");
            rel.remember(a, b, "courting_began", 1, false);
            rel.remember(b, a, "courting_began", 1, false);
            sink.accept(LifeSignal.COURT_ACCEPTED, a, b);
            return;
        }
        // Spec 6: a refusal costs 5 Affinity (the awkwardness, on the side of the one who said no).
        rel.modify(b, a, Stat.AFFINITY, t.courtRefusedAffinity, "colonyrelations:court_refused");
        rel.remember(a, b, "turned_down", -1, false);
        rel.setMark(directed("cd", a, b), day + t.courtCooldownDays);
        sink.accept(LifeSignal.COURT_REFUSED, a, b);
    }

    /** Spec 6 date: an invitation that can be refused, then two topics chosen from four. */
    private void date(final int a, final int b, final long day, final Set<Integer> busy)
    {
        if (rnd.nextFloat() >= RomanceRules.dateChance(feelings(b, a)))
        {
            rel.setMark(directed("dcd", a, b), day + t.dateRefusedCooldownDays);
            sink.accept(LifeSignal.DATE_REFUSED, a, b);
            return;
        }
        busy.add(b);
        final List<RomanceRules.Prompt> offered = new ArrayList<>(RomanceRules.offer(rnd));
        final float familiarity = rel.get(a, b, Stat.FAMILIARITY);
        for (int i = 0; i < 2; i++)
        {
            final RomanceRules.Prompt topic = RomanceRules.npcPick(offered, rel.traits(b), familiarity, rnd);
            offered.remove(topic);
            final RomanceRules.Fit fit = topic.fit(rel.traits(b));
            both(a, b, Stat.ROMANCE, RomanceRules.promptRomance(fit, t), dateReason(fit));
            final float tension = RomanceRules.promptTension(fit, t);
            if (tension > 0f)
            {
                both(a, b, Stat.TENSION, tension, "colonyrelations:date_clash");
            }
        }
        dateEnded(a, b);
        sink.accept(LifeSignal.DATE, a, b);
    }

    /** The reason shown for Romance from one date topic. */
    public static String dateReason(final RomanceRules.Fit fit)
    {
        return switch (fit)
        {
            case MATCH -> "colonyrelations:date_match";
            case CLASH -> "colonyrelations:date_clash";
            case NEUTRAL -> "colonyrelations:date_neutral";
        };
    }

    /** The end of a date seen through, citizen or player alike: Trust if calm (spec 5) and for coming through (ours). */
    private void dateEnded(final int a, final int b)
    {
        final boolean calm = rel.get(a, b, Stat.TENSION) <= t.dateMaxTension && rel.get(b, a, Stat.TENSION) <= t.dateMaxTension;
        both(a, b, Stat.TRUST, t.dateCompletedTrust + (calm ? t.dateTrust : 0f), "colonyrelations:date");
        if (rel.mark(pair("dated", a, b), 0) == 0)
        {
            rel.setMark(pair("dated", a, b), 1);
            rel.remember(a, b, "first_date", 1, false);
            rel.remember(b, a, "first_date", 1, false);
        }
    }

    private void argue(final int a, final int b, final long day)
    {
        both(a, b, Stat.TENSION, t.argueTension, "colonyrelations:argument");
        both(a, b, Stat.AFFINITY, t.argueAffinity, "colonyrelations:argument");
        both(a, b, Stat.TRUST, t.argueTrust, "colonyrelations:argument");
        sink.accept(LifeSignal.ARGUMENT, a, b);
        if (t.enableBreakups && rel.state(a, b) == RomanticState.COURTING && breaksUp(rel.get(a, b, Stat.AFFINITY), rel.get(a, b, Stat.TENSION))
            && rel.setBond(a, b, RomanticState.NONE))
        {
            bondChanged(a, b);
            rel.remember(a, b, "broke_up", -1, false);
            rel.remember(b, a, "broke_up", -1, false);
            rel.setMark(directed("cd", a, b), day + 7);
            rel.setMark(directed("cd", b, a), day + 7);
            sink.accept(LifeSignal.BREAKUP, a, b);
        }
    }

    /** A courtship ends when Affinity has gone negative or Tension is above 80 (citizen or player alike). */
    public static boolean breaksUp(final float affinity, final float tension)
    {
        return affinity < 0f || tension > 80f;
    }

    /** Spec 12 proposal chance, from b's side (RomanceRules#proposalChance). */
    public float proposalChance(final int a, final int b, final boolean withRing)
    {
        return RomanceRules.proposalChance(feelings(b, a), withRing, t);
    }

    private void propose(final int a, final int b, final long day)
    {
        long ring = rel.mark(directed("ringok", a, b), RING_NONE);
        if (ring == RING_WITHOUT && !t.ringlessProposals)
        {
            ring = RING_NONE;
        }
        if (ring == RING_NONE)
        {
            if (rel.mark(directed("ring", a, b), -1) < 0)
            {
                rel.setMark(directed("ring", a, b), day);
                sink.accept(LifeSignal.RING_WANTED, a, b);
            }
            return;
        }
        if (rnd.nextFloat() < proposalChance(a, b, ring == RING_HELD) && rel.setBond(a, b, RomanticState.ENGAGED))
        {
            bondChanged(a, b);
            rel.clearMark(directed("ring", a, b));
            rel.clearMark(directed("ringok", a, b));
            rel.setMark(pair("engaged", a, b), day);
            rel.remember(a, b, "engaged", 1, true);
            rel.remember(b, a, "engaged", 1, true);
            sink.accept(ring == RING_HELD ? LifeSignal.ENGAGED : LifeSignal.ENGAGED_NO_RING, a, b);
            return;
        }
        // Spec 6: a refused proposal keeps the ring (the ringok mark stays) and blocks asking again for 5 days.
        rel.remember(a, b, "proposal_refused", -1, false);
        rel.setMark(directed("cd", a, b), day + t.proposalCooldownDays);
        sink.accept(LifeSignal.PROPOSAL_REFUSED, a, b);
    }

    // ---- daily -------------------------------------------------------------------------------------------------------

    /** Once per in-game day: strain and neglect in marriages, separations running out, divorces cooling off, grief ending. */
    public void daily(final long day)
    {
        pruneActions(day);
        for (final Person p : adults)
        {
            final int a = p.id();
            final long widowed = rel.mark(single("widowed", a), -1);
            if (widowed >= 0 && day - widowed >= t.griefDays)
            {
                rel.clearMark(single("widowed", a));
                sink.accept(LifeSignal.GRIEF_OVER, a, -1);
            }
            for (final int b : rel.known(a))
            {
                if (b <= a || !byId.containsKey(b))
                {
                    continue;
                }
                final RomanticState state = rel.state(a, b);
                if (state == RomanticState.MARRIED)
                {
                    strain(a, b, day);
                    neglect(a, b, day);
                }
                else if (state == RomanticState.SEPARATED)
                {
                    separation(a, b, day);
                }
                else if (state == RomanticState.DIVORCED)
                {
                    final long since = rel.mark(pair("divorced", a, b), -1);
                    if (since < 0)
                    {
                        rel.setMark(pair("divorced", a, b), day);
                    }
                    else if (day - since >= t.divorceCooldownDays)
                    {
                        // Spec 3: divorced citizens may become Interested again after 14 days.
                        rel.clearMark(pair("divorced", a, b));
                        rel.setBond(a, b, RomanticState.NONE);
                    }
                }
            }
        }
    }

    /** Drops the action counts of past days, except a married couple's (neglect reads the day of their last one). */
    private void pruneActions(final long day)
    {
        for (final String key : rel.markKeys("acts|"))
        {
            final long v = rel.mark(key, -1);
            if (v >= 0 && v / 16 >= day)
            {
                continue;
            }
            final String[] ids = key.substring(5).split(">");
            try
            {
                if (ids.length == 2 && rel.state(Integer.parseInt(ids[0]), Integer.parseInt(ids[1])) == RomanticState.MARRIED)
                {
                    continue;
                }
            }
            catch (final NumberFormatException ignored)
            {
                // A malformed key is dropped below.
            }
            rel.clearMark(key);
        }
    }

    /** Spec 6, now for citizen spouses too: no social action between them for neglectDays, Romance -3 a day. */
    private void neglect(final int a, final int b, final long day)
    {
        final long v = Math.max(rel.mark(directed("acts", a, b), -1), rel.mark(directed("acts", b, a), -1));
        if (v < 0)
        {
            rel.setMark(directed("acts", a, b), day * 16);
            return;
        }
        if (day - v / 16 >= t.neglectDays)
        {
            both(a, b, Stat.ROMANCE, t.neglectRomance, "colonyrelations:neglected");
        }
    }

    private void strain(final int a, final int b, final long day)
    {
        final boolean tense = Math.max(rel.get(a, b, Stat.TENSION), rel.get(b, a, Stat.TENSION)) > t.disputeTension;
        final long streak = tense ? rel.mark(pair("tens", a, b), 0) + 1 : 0;
        if (tense)
        {
            rel.setMark(pair("tens", a, b), streak);
        }
        else
        {
            rel.clearMark(pair("tens", a, b));
        }
        final boolean distrust = Math.min(rel.get(a, b, Stat.TRUST), rel.get(b, a, Stat.TRUST)) < t.disputeTrust;
        if ((streak >= t.disputeTensionDays || distrust) && rel.mark(pair("dispute", a, b), -1) <= day)
        {
            rel.setMark(pair("dispute", a, b), day + t.disputeCooldownDays);
            rel.clearMark(pair("tens", a, b));
            sink.accept(LifeSignal.DISPUTE, a, b);
        }
    }

    /** P(reconcile) = clamp(0.25 + avgAffinity/200 + avgTrust/200 - avgTension/100, 0.05, 0.90). */
    public float reconcileChance(final int a, final int b)
    {
        final float aff = (rel.get(a, b, Stat.AFFINITY) + rel.get(b, a, Stat.AFFINITY)) / 2f;
        final float trust = (rel.get(a, b, Stat.TRUST) + rel.get(b, a, Stat.TRUST)) / 2f;
        final float tension = (rel.get(a, b, Stat.TENSION) + rel.get(b, a, Stat.TENSION)) / 2f;
        return clamp(0.25f + aff / 200f + trust / 200f - tension / 100f, 0.05f, 0.90f);
    }

    private void separation(final int a, final int b, final long day)
    {
        final long since = rel.mark(pair("sep", a, b), -1);
        if (since < 0)
        {
            rel.setMark(pair("sep", a, b), day);
            return;
        }
        if (day - since < t.separationDays)
        {
            return;
        }
        rel.clearMark(pair("sep", a, b));
        if (rnd.nextFloat() < reconcileChance(a, b) && rel.setBond(a, b, RomanticState.MARRIED))
        {
            both(a, b, Stat.TENSION, -30f, "colonyrelations:reconciled");
            rel.remember(a, b, "reconciled", 1, false);
            rel.remember(b, a, "reconciled", 1, false);
            sink.accept(LifeSignal.RECONCILED, a, b);
        }
        else if (rel.setBond(a, b, RomanticState.DIVORCED))
        {
            bondChanged(a, b);
            rel.setMark(pair("divorced", a, b), day);
            rel.remember(a, b, "divorced", -1, true);
            rel.remember(b, a, "divorced", -1, true);
            sink.accept(LifeSignal.DIVORCED, a, b);
        }
    }
}
