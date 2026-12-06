package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The one set of romance rules (Phase 3, Scott's note: "apply player romance rules to NPCs for their romance rules").
 * A player asking a citizen and a citizen asking another citizen go through the same gates, chances, refusal costs,
 * cooldowns and date maths, all with the numbers in {@link LifeTuning}. What decides is always how the one being
 * asked feels about the one asking ({@link Feelings}). Plain Java, so it is unit-tested directly.
 * <p>
 * Not here, and still checked by the callers: RomanceGate (adults only, never configurable, runs last), the daily
 * action limit, cooldowns, rings, and "one partner at a time".
 */
public final class RomanceRules
{
    public enum Step
    {
        FLIRT, DATE, COURT, PROPOSE
    }

    /** How the one being asked feels about the one asking: their record toward the asker. */
    public record Feelings(Tier tier, RomanticState state, float affinity, float trust, float romance, float tension, int harmonizing)
    {
    }

    /** Why a step is not open yet: a translation key suffix ({@code colonyrelations.lock.<key>}) and the number it needs. */
    public record Lock(String key, int need)
    {
    }

    /** How a date topic sits with the one being asked. */
    public enum Fit
    {
        MATCH, CLASH, NEUTRAL
    }

    /** A date topic. Matches and clashes name traits of the one being asked. */
    public record Prompt(String id, Set<Trait> match, Set<Trait> clash)
    {
        public Fit fit(final List<Trait> traits)
        {
            int m = 0;
            int c = 0;
            for (final Trait t : traits)
            {
                m += match.contains(t) ? 1 : 0;
                c += clash.contains(t) ? 1 : 0;
            }
            return m > c ? Fit.MATCH : c > m ? Fit.CLASH : Fit.NEUTRAL;
        }
    }

    /** Eight topics; every trait is matched by at least one. Four are offered on each date (spec 6). */
    public static final List<Prompt> PROMPTS = List.of(
        new Prompt("stars", Set.of(Trait.ROMANTIC, Trait.GENTLE), Set.of(Trait.PRACTICAL)),
        new Prompt("shop", Set.of(Trait.PRACTICAL, Trait.AMBITIOUS), Set.of(Trait.ROMANTIC)),
        new Prompt("travel", Set.of(Trait.ADVENTUROUS, Trait.CHEERFUL), Set.of(Trait.RESERVED)),
        new Prompt("joke", Set.of(Trait.CHEERFUL, Trait.WARM), Set.of(Trait.PROUD)),
        new Prompt("future", Set.of(Trait.LOYAL, Trait.JEALOUS), Set.of(Trait.ADVENTUROUS)),
        new Prompt("praise", Set.of(Trait.PROUD, Trait.AMBITIOUS), Set.of(Trait.STUBBORN)),
        new Prompt("quiet", Set.of(Trait.RESERVED, Trait.GENTLE), Set.of(Trait.CHEERFUL)),
        new Prompt("debate", Set.of(Trait.STUBBORN, Trait.PROUD), Set.of(Trait.GENTLE)));

    private RomanceRules()
    {
    }

    public static Prompt prompt(final String id)
    {
        for (final Prompt p : PROMPTS)
        {
            if (p.id().equals(id))
            {
                return p;
            }
        }
        return null;
    }

    // ---- gates -------------------------------------------------------------------------------------------------------

    /**
     * Spec 6 requirements, read from the side of the one being asked: flirt needs them to see the asker as a Friend
     * or closer; a date needs them Interested (or already courting, engaged or married); courting needs Romance 40;
     * a proposal needs a courtship, Romance 75 and Trust 65.
     *
     * @return null when the step is open.
     */
    public static Lock lock(final Step step, final Feelings f, final LifeTuning t)
    {
        return switch (step)
        {
            case FLIRT -> f.tier().atLeast(Tier.FRIEND) ? null : new Lock("need_friend", 0);
            case DATE -> datable(f.state()) ? null : new Lock("need_interested", 20);
            case COURT ->
            {
                if (f.state().exclusive())
                {
                    yield new Lock("already_courting", 0);
                }
                yield f.romance() >= t.courtMinRomance ? null : new Lock("need_romance", Math.round(t.courtMinRomance));
            }
            case PROPOSE ->
            {
                if (f.state() != RomanticState.COURTING)
                {
                    yield new Lock("need_courting", 0);
                }
                if (f.romance() < t.proposeMinRomance)
                {
                    yield new Lock("need_romance", Math.round(t.proposeMinRomance));
                }
                yield f.trust() >= t.proposeMinTrust ? null : new Lock("need_trust", Math.round(t.proposeMinTrust));
            }
        };
    }

    /** States in which a date invitation can be made. */
    public static boolean datable(final RomanticState state)
    {
        return state == RomanticState.INTERESTED || state == RomanticState.COURTING || state == RomanticState.ENGAGED
            || state == RomanticState.MARRIED;
    }

    // ---- chances -----------------------------------------------------------------------------------------------------

    private static float clamp(final float v, final float lo, final float hi)
    {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Spec 12: P = clamp(0.20 + A/200 + R/250 + 0.10 h - T/200, 0.05, 0.90). */
    public static float flirtChance(final Feelings f)
    {
        return clamp(0.20f + f.affinity() / 200f + f.romance() / 250f + 0.10f * f.harmonizing() - f.tension() / 200f, 0.05f, 0.90f);
    }

    /**
     * Saying yes to a date. The spec gives refusal a cost (2-day cooldown) but no formula; this one is ours:
     * P = clamp(0.35 + R/100 + A/200 - T/100, 0.10, 0.95). Someone just Interested (R 20, A 30) says yes 70% of the time;
     * a courting partner (R 40+) nearly always.
     */
    public static float dateChance(final Feelings f)
    {
        return clamp(0.35f + f.romance() / 100f + f.affinity() / 200f - f.tension() / 100f, 0.10f, 0.95f);
    }

    /** Spec 5: 30% + (Affinity / 2)% + 10% per harmonizing trait pair, cap 90%. */
    public static float courtChance(final Feelings f, final LifeTuning t)
    {
        return clamp(t.courtBase + f.affinity() / 200f + 0.10f * f.harmonizing(), 0f, t.courtCap);
    }

    /** Spec 12: P = clamp(0.30 + 0.5 (R - 70)/30 + 0.3 (Trust - 60)/40, 0.10, 0.95); without a ring, ringlessPenalty less. */
    public static float proposalChance(final Feelings f, final boolean withRing, final LifeTuning t)
    {
        final float base = 0.30f + 0.5f * (f.romance() - 70f) / 30f + 0.3f * (f.trust() - 60f) / 40f;
        return clamp(base - (withRing ? 0f : t.ringlessPenalty), 0.10f, 0.95f);
    }

    // ---- dates -------------------------------------------------------------------------------------------------------

    /** Four different topics for one date, in random order. */
    public static List<Prompt> offer(final Random rnd)
    {
        final List<Prompt> all = new ArrayList<>(PROMPTS);
        Collections.shuffle(all, rnd);
        return List.copyOf(all.subList(0, 4));
    }

    /** Romance from one topic (spec 6): match +6, clash +1, neither +3 (the spec has no number for "neither"; ours). */
    public static float promptRomance(final Fit fit, final LifeTuning t)
    {
        return switch (fit)
        {
            case MATCH -> t.promptMatchRomance;
            case CLASH -> t.promptClashRomance;
            case NEUTRAL -> t.promptNeutralRomance;
        };
    }

    /** Tension from one topic (spec 6): clash +5. */
    public static float promptTension(final Fit fit, final LifeTuning t)
    {
        return fit == Fit.CLASH ? t.promptClashTension : 0f;
    }

    /**
     * How a citizen picks a topic for a date: with chance Familiarity/100 they know what the other likes and take the
     * best fit on offer, otherwise any of the four. A player picks for themselves.
     */
    public static Prompt npcPick(final List<Prompt> offered, final List<Trait> partnerTraits, final float familiarity, final Random rnd)
    {
        if (rnd.nextFloat() < familiarity / 100f)
        {
            Prompt best = offered.get(0);
            for (final Prompt p : offered)
            {
                if (rank(p.fit(partnerTraits)) > rank(best.fit(partnerTraits)))
                {
                    best = p;
                }
            }
            return best;
        }
        return offered.get(rnd.nextInt(offered.size()));
    }

    private static int rank(final Fit fit)
    {
        return fit == Fit.MATCH ? 2 : fit == Fit.NEUTRAL ? 1 : 0;
    }
}
