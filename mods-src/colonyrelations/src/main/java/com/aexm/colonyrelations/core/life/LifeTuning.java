package com.aexm.colonyrelations.core.life;

import java.util.Set;

/**
 * Every number the life paths and the shared romance rules use (spec sections 5, 6 and 12). Defaults are the spec's
 * values where it gives one; the rest are playtest starting points explained in docs/phase-2-report.md and
 * docs/phase-3-report.md. The server config builds one of these; tests use {@link #defaults()}.
 */
public final class LifeTuning
{
    /** Who citizens court on their own. The adults-only rule is not here: RomanceGate enforces it and has no switch. */
    public enum Pairing
    {
        OPPOSITE, ANY
    }

    public boolean enableRomance = true;
    public boolean enableMarriage = true;
    public boolean enableBreakups = true;
    public Pairing pairing = Pairing.OPPOSITE;
    /** Clock hours (0-23) in which each adult takes one social action. */
    public Set<Integer> leisureHours = Set.of(6, 7, 12, 13, 17, 18, 19, 20);

    // Getting to know each other.
    public float chatFamiliarity = 2f;
    public float chatAffinity = 1f;
    public float favorAffinity = 3f;
    public float favorTrust = 1f;

    // ---- The shared romance rules (Phase 3): a player asking a citizen and a citizen asking another citizen use the same
    // numbers (RomanceRules). Defaults are spec section 6's player numbers where it gives one.

    // Flirt (spec 6): needs the other to see you as a Friend; success +4 Romance, failure +10 Tension and -3 Affinity.
    // Chance (spec 12): P = clamp(0.20 + A/200 + R/250 + 0.10 h - T/200, 0.05, 0.90).
    public float flirtRomance = 4f;
    public float flirtFailTension = 10f;
    public float flirtFailAffinity = -3f;

    // Ask on a date (spec 6): needs the other Interested; a refusal blocks asking again for 2 days.
    public int dateRefusedCooldownDays = 2;
    // A date (spec 6): two topics; match +6 Romance, clash +1 Romance and +5 Tension, neither +3 (ours); loved gift +5.
    public float promptMatchRomance = 6f;
    public float promptClashRomance = 1f;
    public float promptClashTension = 5f;
    public float promptNeutralRomance = 3f;
    public float dateLovedGiftRomance = 5f;
    // Spec 5's citizen date: +2 Trust if neither has Tension above 50. Ours: +3 Trust for a date seen through to the end.
    public float dateTrust = 2f;
    public float dateMaxTension = 50f;
    public float dateCompletedTrust = 3f;

    // Ask to court (spec 6): needs Romance 40; refusal -5 Affinity. Chance (spec 5): 30% + A/2 % + 10% per pair, cap 90%.
    public float courtMinRomance = 40f;
    public float courtBase = 0.30f;
    public float courtCap = 0.90f;
    public float courtRefusedAffinity = -5f;
    /** Ours (Phase 2): a refused courtship cannot be asked again for 3 days. */
    public int courtCooldownDays = 3;
    /** Spec 5: an accepted courtship adds 8 Trust. */
    public float courtAcceptedTrust = 8f;

    // Propose (spec 6): needs Romance 75, Trust 65 and a Wedding Ring; refusal keeps the ring and blocks for 5 days.
    public float proposeMinRomance = 75f;
    public float proposeMinTrust = 65f;
    public int proposalCooldownDays = 5;
    /** Off (the shared rule): a citizen waits for a real ring. On: after ringWaitDays they propose without one. */
    public boolean ringlessProposals = false;
    public float ringlessPenalty = 0.15f;

    /** Social actions one may spend on one person per day: the player's dailySocialActions, now for citizen pairs too. */
    public int actionsPerDay = 3;
    /** Spec 6: a spouse with no social action for 5 days loses 3 Romance a day. Now for citizen spouses too. */
    public int neglectDays = 5;
    public float neglectRomance = -3f;

    // ---- How citizens read the room (citizens only: a player decides for themselves).
    /** A citizen only flirts when the chance is at least this; below it they chat and do favors instead. */
    public float flirtAskAt = 0.35f;
    /** A citizen only asks for a date when the chance is at least this. */
    public float dateAskAt = 0.50f;
    /** A citizen only asks to court when the chance is at least this. */
    public float courtAskAt = 0.50f;
    /** What makes a citizen want someone: their own Familiarity and Affinity toward them. */
    public float crushMinFamiliarity = 15f;
    public float crushMinAffinity = 10f;

    // Strain (spec 5).
    public float argueTension = 12f;
    public float argueAffinity = -2f;
    public float argueTrust = -1f;
    public float disputeTension = 70f;
    public int disputeTensionDays = 3;
    public float disputeTrust = 30f;
    public int disputeCooldownDays = 5;
    public int separationDays = 7;
    public int divorceCooldownDays = 14;
    public int griefDays = 10;

    // ---- Phase 4 event triggers (spec 7). Conditions are the spec's; the waits before the same people raise the same
    // event again are ours.
    /** Love Triangle: two suitors at Romance 40 or more toward the same free adult. */
    public int triangleCooldownDays = 10;
    /** Secret Admirer: a Reserved citizen at Romance 40 or more who knows the leader (Familiarity 10, ours). */
    public int admirerCooldownDays = 14;
    /** Workplace Feud: Rivals or Enemies at the same workplace. */
    public int feudCooldownDays = 7;
    /** Broken Engagement: an engaged couple where either's Trust in the other is below 40 (spec). */
    public float brokenEngagementTrust = 40f;
    public int brokenEngagementCooldownDays = 7;
    /** Adoption Request: a married couple and a child who is orphaned or has no home. */
    public int adoptionCooldownDays = 10;
    /** Multiplier on how often these come up (server config eventFrequency); 0 switches them off. */
    public double eventFrequency = 1.0;

    /** A cooldown scaled by eventFrequency: twice as frequent means half the wait (at least a day). */
    public int cooldown(final int days)
    {
        return eventFrequency <= 0 ? Integer.MAX_VALUE / 4 : (int) Math.max(1, Math.round(days / eventFrequency));
    }

    public static LifeTuning defaults()
    {
        return new LifeTuning();
    }
}
