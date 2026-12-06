package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Balance of Power, Phase 2 (spec 04 section 2, "Datapack: threat_coefficients/"; docs/power/design.md sections 10 and
 * 11): how intelligence sets the error band of an estimate, and the coefficients and terms of the threat score. The file
 * {@code default} is the one used; {@link #defaults()} gives the same numbers when no file is loaded. Every number is
 * game balance except the four bands, which are spec 04 section 2.1's.
 */
public final class ThreatDef
{
    public String id;
    /** Threat(A from B) = sum of coefficient x term (power, proximity, offense, intent); divided by their sum. */
    public Map<String, Double> coefficients = new LinkedHashMap<>();
    /** Error band (a share, 0.2 = plus or minus 20%) by intelligence level id: none, envoys, trade, alliance. */
    public Map<String, Double> intelligence = new LinkedHashMap<>();
    /** Treaty id to the intelligence level it gives (spec 04 2.1: trade agreement, alliance); other treaties give none. */
    public Map<String, String> treatyIntelligence = new LinkedHashMap<>();
    /** Days an estimate stays the same before the observer's next report redraws its error. */
    public int revisionDays = 10;
    public Offense offense = new Offense();
    public ProximityFallback proximityFallback = new ProximityFallback();
    public Intent intent = new Intent();
    public Levels levels = new Levels();
    public Store store = new Store();
    /** Phase 3: how a faction chooses its response strategy (docs/power/design.md section 12). */
    public StrategySettings strategy = new StrategySettings();

    /** Offensive capability (spec 04 2.2): B's mobilized military and outposts near A (spec 05; 0 until it exists). */
    public static final class Offense
    {
        public double mobilized = 0.9;
        public double outposts = 0.1;
        public int outpostsFull = 4;
    }

    /** Proximity when the territory module is off: the capital term alone, from the straight distance in chunks. */
    public static final class ProximityFallback
    {
        public double capitalWeight = 0.30;
        public double capitalScale = 40;
    }

    /** Hostile intention (spec 04 2.2): each part adds to a sum capped at 1. */
    public static final class Intent
    {
        /** At war with the observer: intent is this (the cap) whatever else holds. */
        public double atWar = 1.0;
        /** By B's goal id (primary counts in full, secondary half). */
        public Map<String, Double> goals = new LinkedHashMap<>();
        /** By B's goal id when the observer is the weaker side by the goal interaction's rule (raiding, hegemony). */
        public Map<String, Double> goalsAgainstWeaker = new LinkedHashMap<>();
        public double warsOnYou = 0.3;
        public double warsOnYouMax = 0.6;
        public double warsOnOthers = 0.1;
        public double warsOnOthersMax = 0.2;
        /** Window for past aggression (wars B started), days. */
        public int aggressionDays = 100;
        public double grievance = 0.1;
        public double grievanceMax = 0.3;
        /** Times (50 - trust) / 50 when the pair's trust is below 50 (broken treaties lower trust). */
        public double distrust = 0.3;
        /** Times max(0, -opinion) / 100. */
        public double hostileOpinion = 0.3;
        /** An ultimatum from B to the observer that is still open. */
        public double ultimatum = 0.4;
        /** Religious friction (spec 07; 0 until the Religion module exists). */
        public double religion = 0.0;
    }

    /** Threat levels for events and the panel; a level is left only below its threshold minus the hysteresis. */
    public static final class Levels
    {
        public double significant = 0.45;
        public double severe = 0.65;
        public double hysteresis = 0.03;
    }

    /** Which pairs are saved: threat at least {@code min}, or among an observer's {@code top} highest. */
    public static final class Store
    {
        public double min = 0.40;
        public int top = 5;
    }

    /** Phase 3 (design section 12): the situational fit of each strategy and the hysteresis of the choice. */
    public static final class StrategySettings
    {
        /** A strategy is kept at least this many days unless the threat changes sharply (spec 04 3.1 "Hysteresis"). */
        public int holdDays = 30;
        /** A change of the threat score by at least this since the choice counts as sharp. */
        public double sharpChange = 0.15;
        /** After the hold, another strategy takes over only when its score is at least this times the current one's. */
        public double switchMargin = 1.10;
        /** Power ratio P / (P + own) from which the observer is "very weak" (0.75: the source is 3x as strong) ... */
        public double weakFrom = 0.75;
        /** ... and at which weakness is full (0.90: 9x as strong). */
        public double weakFull = 0.90;
        /** Own Balance of Power below this counts as low (bandwagon fit), scaled 1 at 0 to 0 at this. */
        public double lowBop = 40;
        /** Own BoP over the source's estimate from which superiority starts (hegemonic fit) ... */
        public double hegemonyFrom = 1.5;
        /** ... and at which it is full. */
        public double hegemonyFull = 3.0;
        /** Proximity from which a weaker or distracted faction that is no threat is still a target (opportunity). */
        public double neighbour = 0.30;
        /** Score an opportunity (Opportunist or Hegemonic toward a faction that is no threat) needs to be chosen. */
        public double opportunityMin = 0.25;
        /** Balance fit x ((1 - partnerShare) + partnerShare x partners available). */
        public double partnerShare = 0.4;
        /** A falling 30-day trend counts as this much distraction (a war elsewhere counts 1). */
        public double falling = 0.5;
        /** Bounds of the product of leader-trait multipliers (spec 04 3.1: "Leader traits shift weights within bounds"). */
        public double leaderMin = 0.6;
        public double leaderMax = 1.6;
    }

    public double coefficient(final String term)
    {
        return coefficients.getOrDefault(term, 0.0);
    }

    /** The band of a level id; unknown ids count as no contact. */
    public double band(final String level)
    {
        final Double b = intelligence.get(level);
        return b != null ? b : intelligence.getOrDefault("none", 0.40);
    }

    public static ThreatDef defaults()
    {
        final ThreatDef d = new ThreatDef();
        d.id = "default";
        d.repair();
        return d;
    }

    /** Fills what a file left out. */
    public void repair()
    {
        if (coefficients == null) coefficients = new LinkedHashMap<>();
        coefficients.putIfAbsent("power", 0.30);
        coefficients.putIfAbsent("proximity", 0.25);
        coefficients.putIfAbsent("offense", 0.20);
        coefficients.putIfAbsent("intent", 0.25);
        if (intelligence == null) intelligence = new LinkedHashMap<>();
        intelligence.putIfAbsent("none", 0.40);
        intelligence.putIfAbsent("envoys", 0.20);
        intelligence.putIfAbsent("trade", 0.15);
        intelligence.putIfAbsent("alliance", 0.05);
        if (treatyIntelligence == null || treatyIntelligence.isEmpty())
        {
            treatyIntelligence = new LinkedHashMap<>();
            treatyIntelligence.put("alliance", "alliance");
            treatyIntelligence.put("trade_agreement", "trade");
        }
        if (revisionDays < 1) revisionDays = 10;
        if (offense == null) offense = new Offense();
        if (proximityFallback == null) proximityFallback = new ProximityFallback();
        if (intent == null) intent = new Intent();
        if (intent.goals == null || intent.goals.isEmpty())
        {
            intent.goals = new LinkedHashMap<>();
            intent.goals.put("territorial_expansion", 0.5);
            intent.goals.put("raiding_and_tribute", 0.2);
            intent.goals.put("hegemony", 0.2);
        }
        if (intent.goalsAgainstWeaker == null || intent.goalsAgainstWeaker.isEmpty())
        {
            intent.goalsAgainstWeaker = new LinkedHashMap<>();
            intent.goalsAgainstWeaker.put("raiding_and_tribute", 0.6);
            intent.goalsAgainstWeaker.put("hegemony", 0.5);
        }
        if (levels == null) levels = new Levels();
        if (store == null) store = new Store();
        if (strategy == null) strategy = new StrategySettings();
        if (strategy.holdDays < 0) strategy.holdDays = 30;
        if (strategy.weakFull <= strategy.weakFrom) strategy.weakFull = strategy.weakFrom + 0.15;
        if (strategy.hegemonyFull <= strategy.hegemonyFrom) strategy.hegemonyFull = strategy.hegemonyFrom + 1.5;
        if (strategy.leaderMax < strategy.leaderMin) strategy.leaderMax = strategy.leaderMin;
    }
}
