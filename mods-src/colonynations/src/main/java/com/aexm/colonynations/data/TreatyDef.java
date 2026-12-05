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
}
