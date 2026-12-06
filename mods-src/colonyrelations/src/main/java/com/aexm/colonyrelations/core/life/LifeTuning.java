package com.aexm.colonyrelations.core.life;

import java.util.Set;

/**
 * Every number the citizen life paths use (spec sections 5 and 12). Defaults are the spec's values where it gives
 * one; the rest are playtest starting points explained in docs/phase-2-report.md. The server config builds one of
 * these; tests use {@link #defaults()}.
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

    // Flirting (spec 12): P = clamp(0.20 + A/200 + R/250 + 0.10 h - T/200, 0.05, 0.90).
    public float flirtMinFamiliarity = 15f;
    public float flirtMinAffinity = 10f;
    public float flirtRomance = 4f;
    public float flirtFailTension = 10f;
    public float flirtFailAffinity = -3f;
    /** A citizen only flirts when the chance is at least this; below it they chat and do favors instead. */
    public float flirtAskAt = 0.35f;

    // Asking to court (spec 5): at Romance >= 40; P = 30% + targetAffinity/2 % + 10% per harmonizing pair, cap 90%.
    public float courtMinRomance = 40f;
    public float courtBase = 0.30f;
    public float courtCap = 0.90f;
    public float courtRefusedTension = 15f;
    public int courtCooldownDays = 3;
    public float courtAcceptedTrust = 8f;
    /** A citizen only asks to court when the chance is at least this. */
    public float courtAskAt = 0.50f;

    // Dates (spec 5): +4 Romance, +2 Trust if neither has Tension > 50.
    public float dateRomance = 4f;
    public float dateTrust = 2f;
    public float dateMaxTension = 50f;
    public int maxDatesPerDay = 5;

    // Proposal (spec 5 and 12): at Romance >= 70 and Trust >= 60.
    public float proposeMinRomance = 70f;
    public float proposeMinTrust = 60f;
    public int proposalCooldownDays = 5;
    /** Without a ring (none delivered in time) the proposal still happens, at this penalty to its chance. */
    public float ringlessPenalty = 0.15f;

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

    public static LifeTuning defaults()
    {
        return new LifeTuning();
    }
}
