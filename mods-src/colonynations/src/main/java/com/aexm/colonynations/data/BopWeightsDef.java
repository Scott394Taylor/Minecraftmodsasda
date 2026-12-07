package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Balance of Power weights (data/.../bop_weights/default.json, spec 04 section 1 and "Datapack: bop_weights/";
 * docs/power/design.md). Every number is game balance unless the design cites a source. The file {@code default} is
 * the one used; {@link #defaults()} gives the same numbers when no file is loaded.
 */
public final class BopWeightsDef
{
    public String id;
    /** Composite weights by pillar id (military, diplomacy, economics); divided by their sum, so they need not add to 1. */
    public Map<String, Double> weights = new LinkedHashMap<>();
    /** Share of the latent half in each pillar: pillar = latentShare x latent + (1 - latentShare) x mobilized. */
    public double latentShare = 0.5;
    /** Treaty strength by treaty id for the allies input (Alliance > Defensive Pact > Non-Aggression > Trade, spec 04 1.1). */
    public Map<String, Double> treatyWeights = new LinkedHashMap<>();
    public Guard guard = new Guard();
    public WarRecord warRecord = new WarRecord();
    /** Host multiplier of a faction with naval capacity (spec 04 1.1 "naval capacity"). */
    public double naval = 1.1;
    public Trend trend = new Trend();

    /** One guard's rating (docs/power/design.md section 2.2). */
    public static final class Guard
    {
        public double armorStep = 0.1;
        public double weaponStep = 0.1;
        /** Reference guard: mean armour level, weapon level and combat skill level (iron armour, iron sword, level 20). */
        public double referenceArmor = 3;
        public double referenceWeapon = 2;
        public double referenceLevel = 20;
        public double researchStep = 0.02;
        public double qualityMin = 0.5;
        public double qualityMax = 2.0;
    }

    /** War record over recent wars (design section 2.3). */
    public static final class WarRecord
    {
        public int days = 100;
        public double perWin = 0.1;
        public double perLoss = 0.1;
        public double perOccupied = 0.05;
        public double min = 0.7;
        public double max = 1.3;
    }

    /** Trend over the stored history (spec 04 1.2 "30-day history"). */
    public static final class Trend
    {
        public int days = 30;
        public double threshold = 5.0;
    }

    public double weight(final String pillar)
    {
        final Double w = weights.get(pillar);
        return w == null ? defaults().weights.getOrDefault(pillar, 0.0) : w;
    }

    public double treatyWeight(final String treaty)
    {
        return treatyWeights.getOrDefault(treaty, 0.0);
    }

    /** The shipped numbers (spec 04 open decision: 0.40 military, 0.25 diplomacy, 0.35 economics). */
    public static BopWeightsDef defaults()
    {
        final BopWeightsDef d = new BopWeightsDef();
        d.id = "default";
        d.repair();
        return d;
    }

    /** Fills what a file left out. */
    public void repair()
    {
        if (weights == null) weights = new LinkedHashMap<>();
        weights.putIfAbsent("military", 0.40);
        weights.putIfAbsent("diplomacy", 0.25);
        weights.putIfAbsent("economics", 0.35);
        if (treatyWeights == null || treatyWeights.isEmpty())
        {
            treatyWeights = new LinkedHashMap<>();
            treatyWeights.put("alliance", 1.0);
            treatyWeights.put("defensive_pact", 0.7);
            treatyWeights.put("marriage_alliance", 0.5);
            treatyWeights.put("non_aggression", 0.3);
            treatyWeights.put("trade_agreement", 0.2);
            treatyWeights.put("research_exchange", 0.15);
            treatyWeights.put("open_borders", 0.1);
            treatyWeights.put("vassal_treaty", 1.0);
            treatyWeights.put("tribute_treaty", 0.2);
        }
        if (guard == null) guard = new Guard();
        if (warRecord == null) warRecord = new WarRecord();
        if (trend == null) trend = new Trend();
    }
}
