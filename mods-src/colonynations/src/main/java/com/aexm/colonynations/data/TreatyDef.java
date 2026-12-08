package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A treaty type (data/.../treaties). Terms, duration, renewal and break penalties. */
public final class TreatyDef
{
    public String id;
    /** Minimum standing id: hostile, cold, neutral, cordial, friendly, allied. */
    public String requiresStanding = "neutral";
    /** Treaty ids both sides must already have with each other. */
    public List<String> requiresTreaties = new ArrayList<>();
    /** Mod id that must be loaded (e.g. colonyrelations for the marriage alliance). */
    public String requiresMod;
    public int durationDays = 60;
    public boolean renewable = true;
    /** Value of the treaty per factor tag, before personality weights (docs/03). */
    public Map<String, Double> factors = new LinkedHashMap<>();
    /** Risk a low-trust partner brings (scaled by (100 - trust) / 100). */
    public double risk = 0;
    public double signOpinion = 10;
    public double breakOpinion = -30;
    public double breakTrust = -25;
    /** Treaty ids this one includes (alliance includes open borders, etc.). */
    public List<String> includes = new ArrayList<>();
    /** True for permanent effects (marriage alliance) that do not expire. */
    public boolean permanent = false;

    // Balance of Power Phase 3c (docs/power/design.md section 14): treaties of submission. Game balance (D-P33).

    /** A treaty of submission: the side with the lower Balance of Power at signing pays its lord ({@code Treaty.lord}). */
    public boolean subordinate = false;
    /** False: never proposed at the table (by players or AI factions); only a war or an ultimatum makes it. */
    public boolean proposable = true;
    /** Every {@code tributeDays} the subordinate side pays this share of its funds, at most {@code tributeMax} emeralds. */
    public double tributeShare = 0;
    public double tributeMax = 0;
    public int tributeDays = 30;
    /** V_goals of the treaty to its lord, to the payer, and in addition to a payer that bandwagons with the lord. */
    public double lordValue = 0;
    public double payerValue = 0;
    public double bandwagonValue = 0;
    /** An AI subordinate breaks the treaty once its Balance of Power reaches this share of its lord's (0 = never). */
    public double revoltRatio = 0;
    /** At most this many running treaties of the type per lord (0 = no limit). */
    public int maxPerLord = 0;

    /**
     * Spec 10 Phase 5 (docs/overhaul/design.md 8.5 and 8.8): the module system the treaty belongs to ({@code friendship}
     * for declared friendship), null for every treaty of 01. Such a treaty is offered only while its system runs
     * ({@code diplomacy/Treaties#offered}) and is outside the governments' {@code allowedTreaties} lists, which name 01's
     * treaties.
     */
    public String system;
}
