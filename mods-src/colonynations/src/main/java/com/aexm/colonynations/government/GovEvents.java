package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovEventDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.war.Captives;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Government events (spec 01 deliverable 5, Phase 6; docs/government/design.md section 22). Pure. The events are
 * data ({@code government_events/}); which governments an event names is a historical claim sourced in the Historical
 * Basis, while every chance, number and AI weight here is game balance.
 * <pre>
 *   when      : on the faction's review day (every 10 days), at least MIN_GAP (30) days after its last event (or after
 *               its government began), with chance government.eventChance (0.25); an AI faction also on the day a
 *               new ruler took power (succession events), with chance SUCCESSION_CHANCE (0.5)
 *   which     : events available for the government whose trigger holds (famine, war, heir named, Divine Kingship
 *               below Stability 45, a succession or a contested one); weight x3 when the faction holds one of the
 *               event's policies; an event with "requires" needs one of those policies
 *   AI        : the ruler picks the choice of highest utility (below) + noise in [-2, 2]; it cannot pick a choice it
 *               cannot pay the Influence for
 *   player    : the event waits on the Government tab's Events page for responseDays (5); then the default choice
 *               applies. AI-only choices (a new ruler or heir) are never offered: the player is the sovereign
 *   effects   : stat with no days = a shock now; stat with days = the stat's target moves for that many days (it
 *               then drifts back, design section 12); production and morale = the faction's simulated towns for
 *               that many days; influence; repeal a policy; Holy Lordship council_rule; ruler (AI: a new ruler, by
 *               the outcome named); new_heir (the heir is set aside and a new one is named later)
 *   utility   : stat a x w(stat) (x days / 20 when timed), w = 1 + max(0, 50 - value) / 50 for Stability and
 *               Legitimacy, 0.5 for Authority and War Support; influence a x 0.4; production a x days x 2;
 *               morale a x days / 20; repeal -3; council_rule -3; new_heir -2; ruler -10, or +15 at Legitimacy below 30
 * </pre>
 */
public final class GovEvents
{
    public static final int MIN_GAP = 30;
    public static final double DEFAULT_CHANCE = 0.3;
    public static final double SUCCESSION_CHANCE = 0.5;
    public static final double POLICY_WEIGHT = 3;
    public static final double DIVINE_LOW = 45;
    public static final double NOISE = 2;
    public static final double STAT_DAYS = 20;
    public static final double MINOR_STAT_WEIGHT = 0.5;
    public static final double INFLUENCE_VALUE = 0.4;
    public static final double PRODUCTION_VALUE = 2;
    public static final double MORALE_DAYS = 20;
    public static final double REPEAL_VALUE = -3;
    public static final double COUNCIL_RULE_VALUE = -3;
    public static final double NEW_HEIR_VALUE = -2;
    public static final double RULER_VALUE = -10;
    public static final double RULER_LOW_LEGITIMACY_VALUE = 15;
    public static final double LOW_LEGITIMACY = 30;
    /** Phase 7: an AI values freeing its captives (labour lost) at -2 and a ransom (emeralds) at +3. */
    public static final double FREE_CAPTIVES_VALUE = -2;
    public static final double RANSOM_VALUE = 3;
    /** Phase 7 part 2: a jizya rate change, per unit of rate and day (+0.25 for 60 days = 3); skipping a levy. */
    public static final double JIZYA_VALUE = 0.2;
    public static final double SKIP_LEVY_VALUE = -2;
    /** Phase 7 part 3c: drainage works start ore depletion over (worth more the deeper the mines have sunk). */
    public static final double DRAIN_VALUE = 1;
    /** Outcomes of rulers brought in by force: their day is not a succession event's day. */
    public static final Set<String> FORCED = Set.of(Reforms.REVOLUTION_OUTCOME, Reforms.COUP_OUTCOME);
    public static final Set<String> CONTESTED = Set.of("contested", "princes");

    private static final long PICK_SALT = 0x6E7E71L;
    private static final long SUCCESSION_SALT = 0x6E75CCL;
    private static final long CHOICE_SALT = 0x6E7C40L;
    private static final long RULER_SALT = 0x6E7A11L;

    /** A lasting effect: {@code key} is a stat (its target moves), "production" or "morale"; it ends on day {@code until}. */
    public static final class Mod
    {
        public String key;
        public double amount;
        public long until;
        /** The event it came from. */
        public String source;

        public Mod()
        {
        }

        public Mod(final String key, final double amount, final long until, final String source)
        {
            this.key = key;
            this.amount = amount;
            this.until = until;
            this.source = source;
        }
    }

    /** {@code events} switches the module; {@code chance} is the review-day chance; {@code ai} is needed for new rulers. */
    public record Settings(boolean events, double chance, AiDiplomacy.Settings ai)
    {
        public static Settings off()
        {
            return new Settings(false, 0, null);
        }
    }

    public enum Kind
    {
        /** An AI ruler chose at once. */
        CHOSEN,
        /** A player faction must answer (on the Events page). */
        PENDING,
        /** The player answered. */
        ANSWERED,
        /** The player gave no answer in time: the default choice applied. */
        DEFAULTED
    }

    /** One event: what happened, the choice (null while pending) and the new ruler a choice brought in (else null). */
    public record Fired(Nation nation, String event, String choice, Kind kind, Succession.Change succession)
    {
    }

    /** Why a player's answer was refused ({@link #CHOSEN} when it was taken). */
    public enum Answer
    {
        CHOSEN,
        NONE,
        UNKNOWN,
        NO_INFLUENCE
    }

    private GovEvents()
    {
    }

    // ------------------------------------------------------------------------------------------------ lasting effects

    /** Ends lasting effects whose day has come. */
    public static void expire(final GovState st, final long day)
    {
        if (st != null && st.mods != null)
        {
            st.mods.removeIf(m -> m.until <= day);
        }
    }

    /** Sum of the faction's lasting event effects on {@code key} (a stat's target, "production" or "morale"). */
    public static double effect(final GovState st, final String key)
    {
        if (st == null || st.mods == null)
        {
            return 0;
        }
        double v = 0;
        for (final Mod m : st.mods)
        {
            if (key.equals(m.key))
            {
                v += m.amount;
            }
        }
        return v;
    }

    // ------------------------------------------------------------------------------------------------ the day

    /**
     * One day for one faction: lasting effects end, a player's unanswered event takes its default, and an event may
     * happen (succession events on the day of a new ruler, others on review days). Returns what happened.
     */
    public static List<Fired> day(final WorldState state, final Content content, final Nation n, final long day, final Settings cfg)
    {
        final List<Fired> out = new ArrayList<>();
        final GovState st = n.gov;
        if (st == null || n.government == null)
        {
            return out;
        }
        expire(st, day);
        if (!cfg.events())
        {
            return out;
        }
        if (st.event != null)
        {
            if (day >= st.eventUntil)
            {
                final GovEventDef def = content.govEvents.get(st.event);
                if (def == null)
                {
                    clearPending(st);
                }
                else
                {
                    out.add(resolve(state, content, n, def, def.defaultChoice, day, cfg, Kind.DEFAULTED));
                }
            }
            return out;
        }
        if (n.isAi() && n.successions > 0 && n.leaderSince == day && !FORCED.contains(st.lastSuccession))
        {
            final Map<String, Double> c = candidates(state, content, n, true);
            final SplittableRandom r = GovernmentDay.rng(n, day, SUCCESSION_SALT);
            if (!c.isEmpty() && r.nextDouble() < SUCCESSION_CHANCE)
            {
                out.add(fire(state, content, n, content.govEvents.get(Rng.weighted(r, c)), day, cfg));
                return out;
            }
        }
        final long last = st.lastEventDay >= 0 ? st.lastEventDay : st.since;
        if (GovernmentDay.reviewDay(n, day) && day - last >= MIN_GAP)
        {
            final SplittableRandom r = GovernmentDay.rng(n, day, PICK_SALT);
            if (r.nextDouble() < cfg.chance())
            {
                final Map<String, Double> c = candidates(state, content, n, false);
                if (!c.isEmpty())
                {
                    out.add(fire(state, content, n, content.govEvents.get(Rng.weighted(r, c)), day, cfg));
                }
            }
        }
        return out;
    }

    /**
     * Events that could happen to the faction now with their weights: available, for its government, trigger holding,
     * required policy held. {@code succession}: only succession events (else only the others).
     */
    public static Map<String, Double> candidates(final WorldState state, final Content content, final Nation n, final boolean succession)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final GovEventDef def : content.govEvents.values())
        {
            if (!def.available || def.weight <= 0 || !def.appliesTo(n.government) || succession != successionTrigger(def.trigger))
            {
                continue;
            }
            if (!def.requires.isEmpty() && def.requires.stream().noneMatch(n.gov.policies::contains))
            {
                continue;
            }
            if (!triggered(state, content, n, def))
            {
                continue;
            }
            // Phase 7 part 3c (design section 27): inspectors make a corruption scandal half as likely.
            final double inspected = Institutions.CORRUPTION_EVENT.equals(def.id) && Institutions.has(content, n, Institutions.INSPECTORS)
                ? Institutions.CORRUPTION_WEIGHT : 1;
            out.put(def.id, def.weight * inspected * (def.policies.stream().anyMatch(n.gov.policies::contains) ? POLICY_WEIGHT : 1));
        }
        return out;
    }

    public static boolean successionTrigger(final String trigger)
    {
        return "succession".equals(trigger) || "succession_contested".equals(trigger);
    }

    /** Whether the event's trigger holds for the faction (the day itself is checked by {@link #day}). */
    public static boolean triggered(final WorldState state, final Content content, final Nation n, final GovEventDef def)
    {
        final GovState st = n.gov;
        return switch (def.trigger)
        {
            case "review", "succession" -> true;
            case "famine" -> GovernmentDay.famine(state, n);
            case "war" -> Wars.atWar(state, n.id);
            case "heir" -> st.heir != null;
            case "divine_low" -> Successions.DIVINE.equals(Successions.ruleId(content, n))
                && "dual_mode".equals(content.governments.get(n.government).succession) && st.stability < DIVINE_LOW;
            case "succession_contested" -> CONTESTED.contains(st.lastSuccession);
            // Phase 7 (design section 23.6): captives at work; captives whose own faction can pay a ransom.
            case "captives" -> Captives.labours(content, n) && Captives.held(state, n.id) > 0;
            case "ransom" -> Captives.ransomable(state, content, n, state.day);
            // Phase 7 part 2 (design section 24.5): the jizya is collected; a devshirme levy is due within 10 days.
            case "jizya" -> Sultanate.applies(content, n) && st.jizyaToday > 0;
            case "levy_due" -> Sultanate.applies(content, n) && Sultanate.levyDue(state, content, n, state.day);
            default -> false;
        };
    }

    /**
     * The event happens: its own effects apply; an AI ruler chooses at once, a player faction gets it on the Events
     * page until {@code responseDays} have passed.
     */
    public static Fired fire(final WorldState state, final Content content, final Nation n, final GovEventDef def, final long day,
                             final Settings cfg)
    {
        final GovState st = n.gov;
        st.lastEvent = def.id;
        st.lastEventDay = day;
        apply(state, content, n, def, def.effects, day, cfg, null);
        if (n.isAi())
        {
            return resolve(state, content, n, def, aiChoice(n, def, GovernmentDay.rng(n, day, CHOICE_SALT)), day, cfg, Kind.CHOSEN);
        }
        st.event = def.id;
        st.eventDay = day;
        st.eventUntil = day + Math.max(1, def.responseDays);
        return new Fired(n, def.id, null, Kind.PENDING, null);
    }

    /** The player answers the pending event (Events page). */
    public static Answer answer(final WorldState state, final Content content, final Nation n, final String choiceId, final long day,
                                final Settings cfg)
    {
        final GovState st = n.gov;
        final GovEventDef def = st == null || st.event == null ? null : content.govEvents.get(st.event);
        if (def == null)
        {
            return Answer.NONE;
        }
        final GovEventDef.Choice c = def.choice(choiceId);
        if (c == null || c.aiOnly)
        {
            return Answer.UNKNOWN;
        }
        if (!affordable(st, c))
        {
            return Answer.NO_INFLUENCE;
        }
        resolve(state, content, n, def, c.id, day, cfg, Kind.ANSWERED);
        return Answer.CHOSEN;
    }

    /**
     * Admin command and tests: the event happens to the faction now if it applies to its government and is
     * available, whatever the trigger (a player's pending event must be answered first). Null when it cannot.
     */
    public static Fired force(final WorldState state, final Content content, final Nation n, final String eventId, final long day,
                              final Settings cfg)
    {
        final GovEventDef def = eventId == null ? null : content.govEvents.get(eventId);
        if (def == null || !def.available || n.gov == null || n.government == null || !def.appliesTo(n.government) || n.gov.event != null)
        {
            return null;
        }
        return fire(state, content, n, def, day, cfg);
    }

    /** Choices a player may make (AI-only ones hidden). */
    public static List<GovEventDef.Choice> playerChoices(final GovEventDef def)
    {
        return def.choices.stream().filter(c -> !c.aiOnly).toList();
    }

    /** The Influence a choice costs (0 when it costs none). */
    public static double cost(final GovEventDef.Choice c)
    {
        double cost = 0;
        for (final GovEventDef.Effect e : c.effects)
        {
            if ("influence".equals(e.type) && e.amount < 0)
            {
                cost -= e.amount;
            }
        }
        return cost;
    }

    public static boolean affordable(final GovState st, final GovEventDef.Choice c)
    {
        return st.influence + 1e-9 >= cost(c);
    }

    /** The AI ruler's choice: highest utility plus noise among the choices it can pay for (the default when none). */
    public static String aiChoice(final Nation n, final GovEventDef def, final SplittableRandom rng)
    {
        String best = def.defaultChoice;
        double bestU = Double.NEGATIVE_INFINITY;
        for (final GovEventDef.Choice c : def.choices)
        {
            final double noise = (rng.nextDouble() * 2 - 1) * NOISE;
            if (!affordable(n.gov, c))
            {
                continue;
            }
            final double u = utility(n.gov, c) + noise;
            if (u > bestU)
            {
                bestU = u;
                best = c.id;
            }
        }
        return best;
    }

    /** How much an AI ruler values a choice (see the class comment). */
    public static double utility(final GovState st, final GovEventDef.Choice c)
    {
        double u = 0;
        for (final GovEventDef.Effect e : c.effects)
        {
            u += switch (e.type)
            {
                case "stat" -> e.amount * statWeight(st, e.stat) * (e.days > 0 ? e.days / STAT_DAYS : 1);
                case "influence" -> e.amount * INFLUENCE_VALUE;
                case "production" -> e.amount * e.days * PRODUCTION_VALUE;
                case "morale" -> e.amount * e.days / MORALE_DAYS;
                case "repeal" -> st.policies.contains(e.policy) ? REPEAL_VALUE : 0;
                case "council_rule" -> COUNCIL_RULE_VALUE;
                case "new_heir" -> NEW_HEIR_VALUE;
                case "ruler" -> st.legitimacy < LOW_LEGITIMACY ? RULER_LOW_LEGITIMACY_VALUE : RULER_VALUE;
                case "free_captives" -> FREE_CAPTIVES_VALUE;
                case "ransom" -> RANSOM_VALUE;
                case "jizya" -> e.amount * e.days * JIZYA_VALUE;
                case "skip_levy" -> SKIP_LEVY_VALUE;
                case "drain" -> DRAIN_VALUE;
                default -> 0;
            };
        }
        return u;
    }

    private static double statWeight(final GovState st, final String stat)
    {
        if ("stability".equals(stat) || "legitimacy".equals(stat))
        {
            return 1 + Math.max(0, 50 - GovStats.get(st, stat)) / 50.0;
        }
        return MINOR_STAT_WEIGHT;
    }

    // ------------------------------------------------------------------------------------------------ effects

    private static Fired resolve(final WorldState state, final Content content, final Nation n, final GovEventDef def, final String choiceId,
                                 final long day, final Settings cfg, final Kind kind)
    {
        final GovState st = n.gov;
        clearPending(st);
        final GovEventDef.Choice c = def.choice(choiceId) != null ? def.choice(choiceId) : def.choice(def.defaultChoice);
        Succession.Change succession = null;
        if (c != null)
        {
            succession = apply(state, content, n, def, c.effects, day, cfg, c);
        }
        final String chosen = c == null ? null : c.id;
        Factions.record(n, day, FactionEvent.GOV_EVENT, def.id, chosen);
        return new Fired(n, def.id, chosen, kind, succession);
    }

    private static void clearPending(final GovState st)
    {
        st.event = null;
        st.eventDay = -1;
        st.eventUntil = -1;
    }

    /** Applies effects; returns the new ruler a {@code ruler} effect brought in (AI factions only), else null. */
    private static Succession.Change apply(final WorldState state, final Content content, final Nation n, final GovEventDef def,
                                           final List<GovEventDef.Effect> effects, final long day, final Settings cfg, final GovEventDef.Choice c)
    {
        final GovState st = n.gov;
        Succession.Change out = null;
        for (final GovEventDef.Effect e : effects)
        {
            switch (e.type)
            {
                case "stat" -> {
                    if (e.stat == null || !GovStats.DRIFTING.contains(e.stat))
                    {
                        continue;
                    }
                    if (e.days > 0)
                    {
                        st.mods.add(new Mod(e.stat, e.amount, day + e.days, def.id));
                    }
                    else
                    {
                        GovStats.shock(st, e.stat, e.amount);
                    }
                }
                case "influence" -> st.influence = MathUtil.round2(MathUtil.clamp(st.influence + e.amount, 0, GovStats.INFLUENCE_CAP));
                case "production", "morale" -> {
                    if (e.days > 0)
                    {
                        st.mods.add(new Mod(e.type, e.amount, day + e.days, def.id));
                    }
                }
                case "repeal" -> Policies.repeal(n, e.policy, day);
                case "council_rule" -> {
                    if ("dual_mode".equals(content.governments.get(n.government).succession) && !Successions.COUNCIL.equals(st.mode))
                    {
                        st.mode = Successions.COUNCIL;
                        st.heir = null;
                        st.heirSince = -1;
                    }
                }
                case "new_heir" -> {
                    st.heir = null;
                    st.heirSince = -1;
                }
                // Phase 7 (design section 23.6).
                case "captives_flee" -> Captives.flee(state, n, e.amount, day);
                case "free_captives" -> Captives.freeAll(state, content, n, day);
                case "ransom" -> Captives.ransomLargest(state, content, n, day);
                // Phase 7 part 2 (design section 24.5): the jizya rate for some days; the coming levy is skipped.
                case "jizya" -> {
                    if (e.days > 0)
                    {
                        st.mods.add(new Mod(Sultanate.JIZYA, e.amount, day + e.days, def.id));
                    }
                }
                case "skip_levy" -> st.mods.add(new Mod("levy", -1, Sultanate.nextLevyDay(n, day) + 1, def.id));
                // Phase 7 part 3c (design section 27): drainage works; ore depletion counts again from today.
                case "drain" -> st.drainedDay = day;
                case "ruler" -> {
                    // A player is the sovereign and is never replaced (D-G1, D-G19); AI-only choices are never offered to them.
                    if (n.isAi() && cfg.ai() != null && out == null)
                    {
                        out = Succession.succeed(state, content, n, day, GovernmentDay.rng(n, day, RULER_SALT), cfg.ai(),
                            new Successions.Outcome(e.outcome, null, 0, 0));
                    }
                }
                default -> {
                }
            }
        }
        return out;
    }
}
