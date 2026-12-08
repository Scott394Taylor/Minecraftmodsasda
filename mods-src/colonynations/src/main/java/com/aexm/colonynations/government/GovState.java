package com.aexm.colonynations.government;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A nation's government state (spec 01 section 2), saved with the nation (schema 2). Plain public fields, like the
 * rest of the saved state. Treasury is not here: emeralds come with the Emerald Economy module (06) and the resource
 * stockpile is the nation's existing treasury.
 */
public final class GovState
{
    /** Climate id of the capital when the government was set up. */
    public String climate;
    /** Seed of this government's rolls (traits, council names), so they can be explained and repeated. */
    public long seed;
    /** Day this government began. */
    public long since = -1;
    /** Institutional trait ids (two at founding). */
    public List<String> traits = new ArrayList<>();
    /** The current leader's personal trait ids (two; empty for player nations, where the player is the sovereign). */
    public List<String> leaderTraits = new ArrayList<>();
    public double stability = 50;
    public double legitimacy = 50;
    public double authority = 50;
    /** Accumulating points (0 to {@code GovStats.INFLUENCE_CAP}), earned daily and spent on policies (Phase 2). */
    public double influence;
    public double warSupport = 50;
    /** AI nations: ministry id -> councillor name. Player colonies staff the seats with citizens (council jobs). */
    public Map<String, String> council = new LinkedHashMap<>();
    /** Player nations: true once the player chose the government (Phase 1 allows one choice). */
    public boolean chosen;

    // Phase 2 (docs/government/design.md sections 11 to 13). All additive: older saves get the defaults.
    /** Adopted policy ids, at most {@code Policies.slots(nation, townHallLevel)} (a level-5 capital Palace adds one). */
    public List<String> policies = new ArrayList<>();
    /** Policy id -> day until which the council will not hear it again (it was rejected). */
    public Map<String, Long> rejectedUntil = new LinkedHashMap<>();
    /** Designated heir (hereditary, tanistry, Divine Kingship); null until the ruler names one. */
    public String heir;
    public long heirSince = -1;
    /** Holy Lordship: "divine_kingship" or "council_rule" (null = divine_kingship). */
    public String mode;
    /** Polis: day of the last election of generals; -1 before the first. */
    public long electedDay = -1;
    /** Outcome id of the last succession or election (colonynations.succession_outcome.&lt;id&gt;). */
    public String lastSuccession;
    /** Popular Support (0-100) used at the last daily update; -1 before the first. */
    public double support = -1;
    /** Player factions: ministry id -> delegation level (advisory, delegated, autonomous; missing = advisory). */
    public Map<String, String> delegation = new LinkedHashMap<>();
    /** Player factions: Influence a Delegated ministry must leave unspent. */
    public double reserve = Delegation.DEFAULT_RESERVE;
    /** Player factions: the advisor feed, oldest first, at most {@code Delegation.ADVICE_KEEP} entries. */
    public List<Delegation.Advice> advice = new ArrayList<>();

    // Phase 3 (design section 16). Additive.
    /** Ministry id -> seat effectiveness E used by the simulation (missing = 1, no effect). Updated daily. */
    public Map<String, Double> effectiveness = new LinkedHashMap<>();
    /** AI factions: the ministry the council follows until its next meeting (null = none), and why. */
    public String focus;
    public String focusReason;
    public double focusNeed;
    public long focusDay = -1;
    // Phase 4 (design section 18). Additive.
    /** War weariness 0..100: rises each day at war and with casualties, falls in peace; lowers War Support's target. */
    public double warWeariness;
    // Phase 6 (design section 21, Reforms). Additive: older saves get the defaults (no unrest, nothing under way).
    /** Days in a row with Stability below {@code Reforms.UNREST}. */
    public int lowDays;
    /** The reform or rising under way: {@code Reforms.DEBATE}, {@code TRANSITION} or {@code RISING}; null when none. */
    public String reformStage;
    /** Government the reform (or the rising, when it wins) brings in; null for a rising that would keep the government. */
    public String reformTo;
    /** Day the current stage ends. */
    public long reformEnds = -1;
    /** True when the player started the reform (Influence was paid; abandoning it is allowed). */
    public boolean reformByPlayer;
    // Phase 7 (design section 23, war captives). Additive.
    /** Captives held / free population, updated daily by {@code war/Captives#day}; feeds the Stability target. */
    public double captiveRatio;
    /** Player factions: ransom emeralds owed to the faction, delivered to its capital colony by the server. */
    public double ransomDue;
    /** Influence paid for a player's reform (half comes back when the council rejects it). */
    public double reformPaid;
    /** No new reform or rising before this day (after a rejected or abandoned reform, a coup or a change). */
    public long reformCooldown = -1;
    /** Until this day a revolution's disorder lowers the output of the faction's simulated towns. */
    public long disorderUntil = -1;
    // Phase 6 part 2 (design section 22, government events). Additive.
    /** Player factions: the event waiting for an answer (null = none), the day it happened and the answer deadline. */
    public String event;
    public long eventDay = -1;
    public long eventUntil = -1;
    /** The last event and the day it happened (-1 = none yet). */
    public String lastEvent;
    public long lastEventDay = -1;
    /**
     * Phase 7 part 2 (design section 24, Sultanate institutions; AI factions only): Janissaries in the corps (-1 = not
     * founded yet), their Loyalty and unpaid pay, the fractions of the ruler's fifth, the levy and retirements carried
     * to the next day, the last levy, today's jizya, the ruler whose accession donative was settled and revolts so far.
     */
    public int janissaries = -1;
    public double janissaryLoyalty = Sultanate.START_LOYALTY;
    public double janissaryArrears;
    public double fifthCarry;
    public double levyCarry;
    public double retireCarry;
    public long lastLevyDay = -1;
    public int lastLevy;
    public double jizyaToday;
    public long donativeFor = -1;
    public int janissaryRevolts;
    // Phase 7 part 3c (design section 27, institutions). Additive.
    /** Hired companies (AI): the last day their pay was met in full (-1 = never). */
    public long companiesPaidDay = -1;
    /** Ore depletion: the day of the last drainage works (-1 = none; depletion then counts from {@link #since}). */
    public long drainedDay = -1;
    /** Lasting effects of events: stat targets, town output and morale, each until its day. */
    public List<GovEvents.Mod> mods = new ArrayList<>();
    // Balance of Power Phase 3b (docs/power/design.md section 13). Additive.
    /**
     * What the faction's response strategies do to it today, rewritten each dawn: "armament" (0..1), and stat-target
     * shifts "legitimacy" (bandwagoning) and "stability" (unpaid armament upkeep). Empty for player factions.
     */
    public Map<String, Double> stance = new LinkedHashMap<>();
    /** Last day the faction paid tribute to the factions it bandwagons with (-1 = never). */
    public long tributeDay = -1;
    /** Balance of Power Phase 3c: player factions' tribute owed to them under a treaty, delivered like ransom. Additive. */
    public double tributeDue;
    /** Emerald Economy Phase 1a (docs/economy/design.md 2.7): bankrupt since the last dawn. Additive. */
    public boolean bankrupt;
    /** Emerald Economy Phase 2a (docs/economy/design.md 7.4): the exchange mode is changing after a reform. Additive. */
    public boolean modeTransition;
    /**
     * Religion (spec 07; docs/religion/design.md section 3.3): stat-target shifts from the faction's religious make-up,
     * rewritten each dawn by {@code religion/ReligionDay} ("stability"). Additive.
     */
    public Map<String, Double> religion = new LinkedHashMap<>();
    /**
     * Capitals (spec 08; docs/capitals/design.md 6.1 and 15.9): what the capital huts of a player faction's capital give,
     * rewritten each dawn by {@code core/CapitalHutDay} (keys of {@code capital/HutEffects}: "authority", "legitimacy" as
     * stat-target shifts, "influence" per day, "envoyHaste", "policySlots"). Additive.
     */
    public Map<String, Double> capital = new LinkedHashMap<>();
    /**
     * Spec 10 Phase 6 part 3 (docs/overhaul/design.md 9.7): what the faction's envoys with minor factions give, rewritten
     * each overhaul day by {@code overhaul/order/MinorEnvoys}: "stability" and "legitimacy" as stat-target shifts,
     * "influence" per day, "warStrength" (x (1 + v) in {@code Wars.factor}), "defense" (x (1 + v) of its side when it
     * defends in an engagement), "emeralds" (paid every 10 overhaul days). Additive.
     */
    public Map<String, Double> envoys = new LinkedHashMap<>();

    /** Fills collections a save left out. */
    public void repair()
    {
        if (traits == null) traits = new ArrayList<>();
        if (leaderTraits == null) leaderTraits = new ArrayList<>();
        if (council == null) council = new LinkedHashMap<>();
        if (policies == null) policies = new ArrayList<>();
        if (rejectedUntil == null) rejectedUntil = new LinkedHashMap<>();
        if (delegation == null) delegation = new LinkedHashMap<>();
        if (advice == null) advice = new ArrayList<>();
        if (effectiveness == null) effectiveness = new LinkedHashMap<>();
        if (mods == null) mods = new ArrayList<>();
        if (stance == null) stance = new LinkedHashMap<>();
        if (religion == null) religion = new LinkedHashMap<>();
        if (capital == null) capital = new LinkedHashMap<>();
        if (envoys == null) envoys = new LinkedHashMap<>();
        mods.removeIf(m -> m == null || m.key == null);
    }
}
