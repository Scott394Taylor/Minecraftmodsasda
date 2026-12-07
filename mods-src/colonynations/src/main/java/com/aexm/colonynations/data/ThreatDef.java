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
    /** Phase 3b: what a chosen strategy does, and what it costs (docs/power/design.md section 13). */
    public Effects effects = new Effects();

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
        /** Phase 3b: B follows Opportunist or Hegemonic toward the observer (design 13.7). */
        public double predatory = 0.3;
        /** Phase 3b: per other faction B follows Opportunist or Hegemonic toward, capped. */
        public double predatoryOthers = 0.1;
        public double predatoryOthersMax = 0.2;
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
        /**
         * Runaway leader (spec 04 section 4: "A runaway leader (BoP far above others): Balancing coalition forms against
         * it"; Scott's decision D-P40, docs/power/design.md section 12.6): a faction whose estimated BoP is at least
         * runawayFrom times the strongest other faction the observer knows (the observer included) draws Balance even when
         * it is distant and peaceful; the pull grows to full at runawayFull times. runawayFrom 0 switches the rule off.
         */
        public double runawayFrom = 1.5;
        public double runawayFull = 2.5;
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
        /**
         * Phase 3b (spec 04 section 3 "typical drivers": Raiding goal for Opportunist, Hegemony goal for Hegemonic): goal
         * id to strategy multipliers; a secondary goal counts half (design 12.3).
         */
        public Map<String, Map<String, Double>> goals = new LinkedHashMap<>();
    }

    /** Phase 3b (spec 04 section 4 "Effects" and Rule 9 costs; design section 13). Every number is game balance. */
    public static final class Effects
    {
        /** Added to the war declaration value D toward the target, by the attacker's strategy toward it (x its score for Opportunist/Hegemonic). */
        public Map<String, Double> war = new LinkedHashMap<>();
        /** Power transition (spec 04 section 4): added to D when the target was ahead, falls, and the attacker rises to within this band. */
        public double transition = 5;
        public double transitionLow = 0.8;
        public double transitionHigh = 1.25;
        /**
         * The war review also weighs a faction the reviewer follows Opportunist or Hegemonic toward while their standing is
         * at most this (a standing id); without such a strategy only Unfriendly and Hostile rivals are reviewed.
         */
        public String preyStanding = "neutral";
        public Treaty treaty = new Treaty();
        public Opinion opinion = new Opinion();
        public Armament armament = new Armament();
        public Drive drive = new Drive();
        public Bandwagon bandwagon = new Bandwagon();
        public Coalition coalition = new Coalition();

        public double war(final String strategy)
        {
            return war.getOrDefault(strategy, 0.0);
        }
    }

    /** Treaty value (spec 04 section 4: "the value of allies against a common threat"), times the treaty's factors. */
    public static final class Treaty
    {
        /** Times the treaty's security factor and the shared threat. */
        public double shared = 1.0;
        /** Times the treaty's peace and trade factors toward a faction the evaluator bandwagons with or accommodates. */
        public double aligned = 0.5;
        /** Times security and the threat for a faction seeking a protector, toward a stronger faction. */
        public double protector = 0.5;
        /** Times security, subtracted toward a faction the evaluator balances against or preys on. */
        public double opposed = 1.0;
    }

    /** Opinion drift (spec 04 section 4: "Former rivals become friendlier"): a "Common enemy" modifier per pair. */
    public static final class Opinion
    {
        /** The modifier heads for cap x shared threat ... */
        public double cap = 20;
        /** ... by at most this a day (and fades by the same once nothing is shared). */
        public double rate = 0.5;
    }

    /** Armament (spec 04 section 4: "Armament policy (guard targets)") and its upkeep (Rule 9: "Balancing costs upkeep"). */
    public static final class Armament
    {
        /** Armament 0..1 = max over targets of threat x this, by strategy (balance; balance while seeking a protector; seclusion). */
        public double balance = 1.0;
        public double protector = 0.5;
        public double seclusion = 0.5;
        /** The war system's strength factor x (1 + strength x armament). */
        public double strength = 0.10;
        /** Simulated towns' defence need weight x (1 + need x armament). */
        public double need = 1.0;
        /** Emeralds a day per settlement at armament 1. */
        public double upkeep = 0.2;
        /** Stability target while the upkeep goes unpaid, x armament. */
        public double unpaidStability = -3;
    }

    /** The territory module's drive hook ({@code TerritoryInputs.balanceOfPower}). */
    public static final class Drive
    {
        /** x the best Opportunist or Hegemonic score (at most 1). */
        public double offensive = 0.15;
        public double seclusion = -0.15;
        /** Bandwagon or Accommodate toward anyone. */
        public double aligned = -0.05;
        public double min = 0.8;
        public double max = 1.2;
    }

    /** Rule 9: "Bandwagoning costs tribute and Legitimacy". */
    public static final class Bandwagon
    {
        /** Legitimacy target while bandwagoning with anyone. */
        public double legitimacy = -5;
        /** Every this many days, the faction pays each faction it bandwagons with ... */
        public int tributeDays = 30;
        /** ... this share of its funds, at most tributeMax emeralds. */
        public double tributeShare = 0.05;
        public double tributeMax = 20;
    }

    /** Coalitions (spec 04 section 4: "Balancing coalition forms against it"; event "Coalition formed"). */
    public static final class Coalition
    {
        /** Factions balancing against the same target, linked by alliances or defensive pacts. */
        public int minMembers = 2;
        /**
         * D-P40 (spec 04 section 4: "more Defensive Pacts and Alliances among others"): treaties whose required standing is
         * one tier lower between two factions that balance against the same third faction. Empty: off.
         */
        public java.util.List<String> relief = new java.util.ArrayList<>(java.util.List.of("defensive_pact", "alliance"));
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
            treatyIntelligence.put("vassal_treaty", "alliance");
            treatyIntelligence.put("tribute_treaty", "trade");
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
        if (strategy.runawayFrom > 0 && strategy.runawayFull <= strategy.runawayFrom) strategy.runawayFull = strategy.runawayFrom + 1.0;
        if (strategy.leaderMax < strategy.leaderMin) strategy.leaderMax = strategy.leaderMin;
        if (strategy.goals == null) strategy.goals = new LinkedHashMap<>();
        if (effects == null) effects = new Effects();
        if (effects.war == null || effects.war.isEmpty())
        {
            effects.war = new LinkedHashMap<>();
            effects.war.put("opportunist", 10.0);
            effects.war.put("hegemonic", 8.0);
            effects.war.put("bandwagon", -15.0);
            effects.war.put("accommodate", -15.0);
            effects.war.put("seclusion", -5.0);
            effects.war.put("buck_pass", -5.0);
        }
        if (effects.treaty == null) effects.treaty = new Treaty();
        if (effects.opinion == null) effects.opinion = new Opinion();
        if (effects.armament == null) effects.armament = new Armament();
        if (effects.drive == null) effects.drive = new Drive();
        if (effects.bandwagon == null) effects.bandwagon = new Bandwagon();
        if (effects.coalition == null) effects.coalition = new Coalition();
        if (effects.coalition.minMembers < 2) effects.coalition.minMembers = 2;
        if (effects.coalition.relief == null) effects.coalition.relief = new java.util.ArrayList<>();
        if (effects.bandwagon.tributeDays < 1) effects.bandwagon.tributeDays = 30;
        if (effects.drive.max < effects.drive.min) effects.drive.max = effects.drive.min;
    }
}
