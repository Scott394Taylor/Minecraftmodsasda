package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Reforms and revolutions (spec 01 section 2.2, Phase 6; docs/government/design.md section 21). Pure. These are game
 * mechanics, not claims about any historical government: every number here is game balance.
 * <pre>
 *   unrest        : Stability below UNREST (35) for UNREST_DAYS (20) days in a row
 *   AI crisis     : on the faction's review day (every 10 days), in unrest, the government at least MIN_TENURE (120)
 *                   days old and no cooldown running; chance clamp(0.25 + (35 - Stability) / 50, 0.25, 0.75)
 *                   Legitimacy >= 40: the ruler leads a reform to a culturally eligible government (none: nothing)
 *                   Legitimacy <  40: a rising (config government.revolutions)
 *   reform        : debate 10 days, then the council votes (Policies#approval; Authority 60+ decrees);
 *                   rejected: AI Legitimacy -5 and 60 days' cooldown; player half the Influence back, 30 days
 *                   passed: transition 20 days (Stability -10 at once), then the new government (Legitimacy -10)
 *   rising        : Stability -5 at once; after 10 days it fades if Stability is back at 35 or more, otherwise a
 *                   revolution: the rising's government (picked like a reform's) or, when none is eligible, a coup
 *                   that keeps the government. Either way a new ruler, Stability 20, Legitimacy 30, no policies,
 *                   half the Influence, and 30 days of disorder (simulated towns' output x 0.75)
 *   player        : a reform project from the Government tab (Influence cost, config government.reformCost);
 *                   player factions are never overthrown: the player is the sovereign (spec section 4, D-G1, D-G19)
 * </pre>
 * Random draws use their own seeds (faction, leader seed, day), so they do not disturb other systems' rolls.
 */
public final class Reforms
{
    public static final double UNREST = 35;
    public static final int UNREST_DAYS = 20;
    public static final int MIN_TENURE = 120;
    public static final double CRISIS_BASE = 0.25;
    public static final double CRISIS_SLOPE = 50;
    public static final double CRISIS_MAX = 0.75;
    public static final double REFORM_LEGITIMACY = 40;
    public static final int DEBATE_DAYS = 10;
    public static final int TRANSITION_DAYS = 20;
    public static final int RISING_DAYS = 10;
    public static final double TRANSITION_SHOCK = -10;
    public static final double RISING_SHOCK = -5;
    public static final double NEW_ORDER_LEGITIMACY = -10;
    public static final double REJECTED_LEGITIMACY = -5;
    public static final double ABANDON_LEGITIMACY = -5;
    public static final int AI_COOLDOWN = 60;
    public static final int PLAYER_COOLDOWN = 30;
    public static final double DEFAULT_COST = 40;
    public static final double REVOLUTION_STABILITY = 20;
    public static final double REVOLUTION_LEGITIMACY = 30;
    public static final int DISORDER_DAYS = 30;
    /** Added to the production modifier of a faction's simulated towns during disorder (output x 0.75). */
    public static final double DISORDER_OUTPUT = -0.25;

    public static final String DEBATE = "debate";
    public static final String TRANSITION = "transition";
    public static final String RISING = "rising";
    /** Succession outcome ids of a ruler brought in by force (colonynations.succession_outcome.&lt;id&gt;). */
    public static final String REVOLUTION_OUTCOME = "revolution";
    public static final String COUP_OUTCOME = "coup";

    private static final long CRISIS_SALT = 0xC4151L;
    private static final long VOTE_SALT = 0x4EF0E7L;
    private static final long REVOLUTION_SALT = 0x4E7017L;

    /**
     * What happened. {@code BELOW} and {@code ABOVE} are Stability crossing {@link #UNREST} (API event only); the
     * others are news and faction history ({@code colonynations.faction.history.government}).
     */
    public enum Kind
    {
        BELOW,
        ABOVE,
        UNREST,
        PROPOSED,
        REJECTED,
        TRANSITION,
        REFORMED,
        ABANDONED,
        RISING,
        FADED,
        REVOLUTION,
        COUP;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One change. {@code from} is the government before, {@code to} the government the reform or rising brings
     * (null for a coup or when nothing changes), {@code decreed} whether the ruler decreed a reform rather than the
     * council voting it, {@code succession} the new ruler of a revolution or coup (else null).
     */
    public record Change(Nation nation, Kind kind, String from, String to, boolean decreed, Succession.Change succession)
    {
    }

    /** {@code reforms} switches the whole module (unrest included); {@code revolutions} lets AI risings start. */
    public record Settings(boolean reforms, boolean revolutions, AiDiplomacy.Settings ai)
    {
        public static Settings off()
        {
            return new Settings(false, false, null);
        }
    }

    /** Why a player's reform cannot start ({@link #STARTED} when it did). */
    public enum Start
    {
        STARTED,
        NO_GOVERNMENT,
        SAME,
        NOT_ELIGIBLE,
        RUNNING,
        COOLDOWN,
        NO_INFLUENCE
    }

    private Reforms()
    {
    }

    /** Chance an AI faction in unrest has a crisis on its review day. */
    public static double crisisChance(final GovState st)
    {
        return MathUtil.clamp(CRISIS_BASE + (UNREST - st.stability) / CRISIS_SLOPE, CRISIS_BASE, CRISIS_MAX);
    }

    /** The production modifier of disorder for a faction's simulated towns today (0 when none). */
    public static double output(final GovState st, final long day)
    {
        return st != null && day < st.disorderUntil ? DISORDER_OUTPUT : 0;
    }

    public static boolean running(final GovState st)
    {
        return st != null && st.reformStage != null;
    }

    /**
     * Governments an AI faction may change to: the selection weights of section 3 (culture, the capital's climate and
     * style pack, the ruler's personalities) without the current government. A style pack with a fixed pairing keeps
     * only that pairing, so a Nordic Spruce Jarldom has nothing to change to (a rising there ends in a coup).
     */
    public static Map<String, Double> candidates(final WorldState state, final Content content, final Nation n)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        final CultureDef culture = n.culture == null ? null : content.cultures.get(n.culture);
        final Settlement cap = state.settlement(n.capital);
        final String climate = cap != null && cap.climate != null ? cap.climate : n.gov == null ? null : n.gov.climate;
        final String style = cap == null ? null : cap.stylePack != null ? cap.stylePack : cap.plannedStyle;
        for (final GovernmentSelector.Weight w : GovernmentSelector.weights(content, culture, climate, style, n.personalities))
        {
            if (!w.government().equals(n.government) && w.total() > 0)
            {
                out.put(w.government(), w.total());
            }
        }
        return out;
    }

    /**
     * One day for one faction (after its stats moved). Counts unrest, ends a stage whose time is up and, for an AI
     * faction on its review day, rolls for a crisis. Returns what happened.
     */
    public static List<Change> day(final WorldState state, final Content content, final Nation n, final long day, final Settings cfg)
    {
        final List<Change> out = new ArrayList<>();
        final GovState st = n.gov;
        if (st == null || n.government == null || !cfg.reforms())
        {
            return out;
        }
        if (st.stability < UNREST)
        {
            if (st.lowDays == 0)
            {
                out.add(new Change(n, Kind.BELOW, n.government, null, false, null));
            }
            st.lowDays++;
            if (st.lowDays == UNREST_DAYS)
            {
                record(n, day, n.government, Kind.UNREST);
                out.add(new Change(n, Kind.UNREST, n.government, null, false, null));
            }
        }
        else if (st.lowDays > 0)
        {
            st.lowDays = 0;
            out.add(new Change(n, Kind.ABOVE, n.government, null, false, null));
        }
        if (st.reformStage != null)
        {
            if (day >= st.reformEnds)
            {
                switch (st.reformStage)
                {
                    case DEBATE -> vote(content, n, day, out);
                    case TRANSITION -> complete(state, content, n, day, out);
                    case RISING -> {
                        if (st.stability >= UNREST)
                        {
                            final String to = st.reformTo;
                            clear(st);
                            st.reformCooldown = day + AI_COOLDOWN;
                            record(n, day, n.government, Kind.FADED);
                            out.add(new Change(n, Kind.FADED, n.government, to, false, null));
                        }
                        else if (cfg.ai() != null)
                        {
                            revolution(state, content, n, day, cfg.ai(), out);
                        }
                    }
                    default -> clear(st);
                }
            }
            return out;
        }
        if (n.isAi() && st.lowDays >= UNREST_DAYS && GovernmentDay.reviewDay(n, day) && day - st.since >= MIN_TENURE && day >= st.reformCooldown)
        {
            final SplittableRandom r = GovernmentDay.rng(n, day, CRISIS_SALT);
            if (r.nextDouble() < crisisChance(st))
            {
                final String target = Rng.weighted(r, candidates(state, content, n));
                if (st.legitimacy >= REFORM_LEGITIMACY)
                {
                    if (target != null)
                    {
                        begin(st, target, DEBATE, day + DEBATE_DAYS, false, 0);
                        record(n, day, target, Kind.PROPOSED);
                        out.add(new Change(n, Kind.PROPOSED, n.government, target, false, null));
                    }
                }
                else if (cfg.revolutions() && cfg.ai() != null && Institutions.has(content, n, Institutions.COUNCIL_OF_TEN)
                    && r.nextDouble() < Institutions.PLOT_UNCOVERED)
                {
                    // Phase 7 part 3c (design section 27): the Council of Ten uncovers the plot before it starts.
                    st.reformCooldown = day + AI_COOLDOWN;
                    Factions.record(n, day, FactionEvent.INSTITUTION, Institutions.COUNCIL_OF_TEN, null);
                }
                else if (cfg.revolutions() && cfg.ai() != null)
                {
                    begin(st, target, RISING, day + RISING_DAYS, false, 0);
                    GovStats.shock(st, "stability", RISING_SHOCK);
                    record(n, day, target == null ? n.government : target, Kind.RISING);
                    out.add(new Change(n, Kind.RISING, n.government, target, false, null));
                }
            }
        }
        return out;
    }

    /** Whether a player faction may start a reform to {@code target} now ({@code eligible}: the colony's eligible governments). */
    public static Start check(final Content content, final Nation n, final String target, final List<String> eligible, final long day,
                              final double cost)
    {
        final GovState st = n.gov;
        if (st == null || n.government == null || !st.chosen)
        {
            return Start.NO_GOVERNMENT;
        }
        if (target == null || target.equals(n.government))
        {
            return Start.SAME;
        }
        if (!content.governments.containsKey(target) || !eligible.contains(target))
        {
            return Start.NOT_ELIGIBLE;
        }
        if (st.reformStage != null)
        {
            return Start.RUNNING;
        }
        if (day < st.reformCooldown)
        {
            return Start.COOLDOWN;
        }
        if (st.influence < cost)
        {
            return Start.NO_INFLUENCE;
        }
        return Start.STARTED;
    }

    /** A player faction starts a reform project: pays {@code cost} Influence; the debate takes {@link #DEBATE_DAYS} days. */
    public static Start start(final Content content, final Nation n, final String target, final List<String> eligible, final long day,
                              final double cost)
    {
        final Start s = check(content, n, target, eligible, day, cost);
        if (s != Start.STARTED)
        {
            return s;
        }
        final GovState st = n.gov;
        st.influence = MathUtil.round2(st.influence - cost);
        begin(st, target, DEBATE, day + DEBATE_DAYS, true, cost);
        record(n, day, target, Kind.PROPOSED);
        return s;
    }

    /**
     * A player abandons the reform: during the debate half the Influence comes back; during the transition Legitimacy
     * falls by 5. Either way no new reform for {@link #PLAYER_COOLDOWN} days. False when no player reform is running.
     */
    public static boolean abandon(final Nation n, final long day)
    {
        final GovState st = n.gov;
        if (st == null || !st.reformByPlayer || (!DEBATE.equals(st.reformStage) && !TRANSITION.equals(st.reformStage)))
        {
            return false;
        }
        if (DEBATE.equals(st.reformStage))
        {
            st.influence = MathUtil.round2(Math.min(GovStats.INFLUENCE_CAP, st.influence + st.reformPaid / 2));
        }
        else
        {
            GovStats.shock(st, "legitimacy", ABANDON_LEGITIMACY);
        }
        final String to = st.reformTo;
        clear(st);
        st.reformCooldown = day + PLAYER_COOLDOWN;
        record(n, day, to == null ? n.government : to, Kind.ABANDONED);
        return true;
    }

    /**
     * Admin command and GameTest: an AI faction rises now (as if the rising's time were up with Stability still low).
     * Returns the changes (a revolution or a coup).
     */
    public static List<Change> forceRevolution(final WorldState state, final Content content, final Nation n, final long day,
                                               final AiDiplomacy.Settings ai)
    {
        final List<Change> out = new ArrayList<>();
        if (n.gov == null || n.government == null || !n.isAi())
        {
            return out;
        }
        if (!RISING.equals(n.gov.reformStage))
        {
            begin(n.gov, Rng.weighted(GovernmentDay.rng(n, day, CRISIS_SALT), candidates(state, content, n)), RISING, day, false, 0);
        }
        revolution(state, content, n, day, ai, out);
        return out;
    }

    // ------------------------------------------------------------------------------------------------ stages

    private static void begin(final GovState st, final String target, final String stage, final long ends, final boolean player, final double paid)
    {
        st.reformStage = stage;
        st.reformTo = target;
        st.reformEnds = ends;
        st.reformByPlayer = player;
        st.reformPaid = paid;
    }

    private static void clear(final GovState st)
    {
        st.reformStage = null;
        st.reformTo = null;
        st.reformEnds = -1;
        st.reformByPlayer = false;
        st.reformPaid = 0;
    }

    /** The debate is over: the council votes (or the ruler decrees with Authority 60+). */
    private static void vote(final Content content, final Nation n, final long day, final List<Change> out)
    {
        final GovState st = n.gov;
        final String target = st.reformTo;
        if (target == null || !content.governments.containsKey(target) || target.equals(n.government))
        {
            // The government left the datapack (or the faction already has it): the reform lapses, Influence comes back.
            if (st.reformByPlayer)
            {
                st.influence = MathUtil.round2(Math.min(GovStats.INFLUENCE_CAP, st.influence + st.reformPaid));
            }
            clear(st);
            record(n, day, n.government, Kind.ABANDONED);
            out.add(new Change(n, Kind.ABANDONED, n.government, target, false, null));
            return;
        }
        final double approval = Policies.approval(content, n, null);
        if (approval < 1 && GovernmentDay.rng(n, day, VOTE_SALT).nextDouble() >= approval)
        {
            if (st.reformByPlayer)
            {
                st.influence = MathUtil.round2(Math.min(GovStats.INFLUENCE_CAP, st.influence + st.reformPaid / 2));
                st.reformCooldown = day + PLAYER_COOLDOWN;
            }
            else
            {
                GovStats.shock(st, "legitimacy", REJECTED_LEGITIMACY);
                st.reformCooldown = day + AI_COOLDOWN;
            }
            clear(st);
            record(n, day, target, Kind.REJECTED);
            out.add(new Change(n, Kind.REJECTED, n.government, target, false, null));
            return;
        }
        st.reformStage = TRANSITION;
        st.reformEnds = day + TRANSITION_DAYS;
        GovStats.shock(st, "stability", TRANSITION_SHOCK);
        record(n, day, target, Kind.TRANSITION);
        out.add(new Change(n, Kind.TRANSITION, n.government, target, approval >= 1, null));
    }

    /** The transition is over: the faction has its new government. */
    private static void complete(final WorldState state, final Content content, final Nation n, final long day, final List<Change> out)
    {
        final GovState st = n.gov;
        final String before = n.government;
        final String target = st.reformTo;
        if (target == null || !content.governments.containsKey(target) || target.equals(before))
        {
            clear(st);
            record(n, day, before, Kind.ABANDONED);
            out.add(new Change(n, Kind.ABANDONED, before, target, false, null));
            return;
        }
        clear(st);
        Governments.reform(n, content, target, day);
        GovStats.shock(st, "legitimacy", NEW_ORDER_LEGITIMACY);
        sameGovernment(state, n, before);
        st.reformCooldown = day + PLAYER_COOLDOWN;
        record(n, day, target, Kind.REFORMED);
        out.add(new Change(n, Kind.REFORMED, before, target, false, null));
    }

    /** The rising wins: a new government (or, when none is eligible, a coup) and a new ruler brought in by force. */
    private static void revolution(final WorldState state, final Content content, final Nation n, final long day, final AiDiplomacy.Settings ai,
                                   final List<Change> out)
    {
        final GovState st = n.gov;
        final String before = n.government;
        String target = st.reformTo;
        if (target != null && (!content.governments.containsKey(target) || target.equals(before)))
        {
            target = null;
        }
        clear(st);
        if (target != null)
        {
            Governments.reform(n, content, target, day);
        }
        else
        {
            // A coup in a Holy Lordship under Divine Kingship is a severe crisis like a succession below Stability 25 (section 13).
            final GovernmentDef def = content.governments.get(before);
            if (def != null && "dual_mode".equals(def.succession) && Successions.DIVINE.equals(Successions.ruleId(content, n))
                && st.stability < Successions.CRISIS_STABILITY)
            {
                st.mode = Successions.COUNCIL;
            }
        }
        st.heir = null;
        st.heirSince = -1;
        final String outcome = target == null ? COUP_OUTCOME : REVOLUTION_OUTCOME;
        // The new ruler; this also works out every relation's base opinion again (so the new government counts there).
        final Succession.Change c = Succession.succeed(state, content, n, day, GovernmentDay.rng(n, day, REVOLUTION_SALT), ai,
            new Successions.Outcome(outcome, null, 0, 0));
        GovStats.shock(st, "stability", REVOLUTION_STABILITY - st.stability);
        GovStats.shock(st, "legitimacy", REVOLUTION_LEGITIMACY - st.legitimacy);
        st.policies.clear();
        st.rejectedUntil.clear();
        st.influence = MathUtil.round2(st.influence / 2);
        st.disorderUntil = day + DISORDER_DAYS;
        st.lowDays = 0;
        st.reformCooldown = day + MIN_TENURE;
        final Kind kind = target == null ? Kind.COUP : Kind.REVOLUTION;
        record(n, day, n.government, kind);
        out.add(new Change(n, kind, before, target, false, c));
    }

    /** Opinion bases with the faction's partners after a reform: same government +{@code Relations.SAME_GOVERNMENT}. */
    private static void sameGovernment(final WorldState state, final Nation n, final String before)
    {
        for (final Relation r : state.relations.values())
        {
            if (!r.a.equals(n.id) && !r.b.equals(n.id))
            {
                continue;
            }
            final Nation other = state.nation(r.other(n.id));
            if (other == null || other.government == null)
            {
                continue;
            }
            final int now = other.government.equals(n.government) ? 1 : 0;
            final int was = other.government.equals(before) ? 1 : 0;
            r.base += (now - was) * Relations.SAME_GOVERNMENT;
        }
    }

    private static void record(final Nation n, final long day, final String government, final Kind kind)
    {
        Factions.record(n, day, FactionEvent.GOVERNMENT, government, kind.id());
    }
}
