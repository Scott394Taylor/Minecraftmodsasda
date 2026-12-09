package com.aexm.colonynations.overhaul.border;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Spec 10's part of Colony Nations' saved state (docs/overhaul/design.md section 14.1 "Module state"), the field
 * {@code WorldState.overhaul}: additive, so the save schema stays 2. Record version 1. Later phases add their records
 * here (site tiers, Allegiance, Public Order, diplomacy).
 */
public final class OverhaulRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    /** Culture borders by settlement id (Phase 2 part 2). */
    public Map<String, BorderRecord> borders = new LinkedHashMap<>();
    /** Migration from 03 by dimension id (Phase 2 part 2). */
    public Map<String, MigrationRecord> migrations = new LinkedHashMap<>();
    /**
     * Phase 3 part 1 (design 3.3): ranks Colony Nations switched MineColonies' {@code PLACE_HUTS} off for at a site tier's
     * hut cap, by settlement id, so exactly those come back below the cap or when the cap goes.
     */
    public Map<String, List<Integer>> placeHutsOff = new LinkedHashMap<>();
    /** Phase 3 part 2 (design 4.3): Allegiance by settlement id. */
    public Map<String, com.aexm.colonynations.overhaul.order.OrderRecord> orders = new LinkedHashMap<>();
    /** Phase 3 part 2 (design 4.3, D-V39): minor factions (Free Cities) by nation id. */
    public Map<String, com.aexm.colonynations.overhaul.order.MinorRecord> minors = new LinkedHashMap<>();
    /** The last overhaul day whose Allegiance update ran (-1: never). */
    public long orderDay = -1;
    /** Public Order (design 5.3): province key (dimension, province, faction) -> overhaul day of its last rebellion. */
    public Map<String, Long> orderRebellions = new LinkedHashMap<>();
    /** Phase 3 part 4 (design 6.2): governors by target key ({@code province:<province key>} or {@code settlement:<id>}). */
    public Map<String, com.aexm.colonynations.overhaul.order.GovernorRecord> governors = new LinkedHashMap<>();
    /** Phase 3 part 5 (design 3.4): walls of walled AI capitals by settlement id. */
    public Map<String, com.aexm.colonynations.overhaul.tier.CapitalWallRecord> walls = new LinkedHashMap<>();
    /** Phase 4 (design 7.1): Provincial Decrees in force by {@code Decrees.key} ("province key#decree"). */
    public Map<String, com.aexm.colonynations.overhaul.decree.DecreeRecord> decrees = new LinkedHashMap<>();
    /** Phase 4 (design 7.1): a revoked decree's key -> the overhaul day from which it may be issued there again. */
    public Map<String, Long> decreeCooldowns = new LinkedHashMap<>();
    /** Phase 6 part 2 (design 9.6): unplaced envoy tokens by faction id. */
    public Map<String, Integer> envoyTokens = new LinkedHashMap<>();
    /** The overhaul day of the last token grant (-1: never) and the last overhaul day the envoy step ran. */
    public long envoyDay = -1;
    public long envoyRunDay = -1;
    /**
     * Phase 6 part 3 (design 9.7): culture a day each settlement gets from its faction's envoys (+1 for each minor faction
     * where the faction has 3 envoys or more, in its settlement nearest that town), rewritten each overhaul day. Additive.
     */
    public Map<String, Double> envoyCulture = new LinkedHashMap<>();
    /** Phase 7 part 1 (design 11.3): siege camps by besieged settlement id. Additive. */
    public Map<String, com.aexm.colonynations.overhaul.siege.SiegeRecord> sieges = new LinkedHashMap<>();
    /** Phase 7 part 2a (design 12.1): razed settlement id to the razing faction's id, for 08's loss cause. Additive. */
    public Map<String, String> razedBy = new LinkedHashMap<>();
    /** Phase 7 part 2b (design 12.2): each settlement's first owner seen, for Liberate. Additive. */
    public Map<String, String> origins = new LinkedHashMap<>();
    /** Phase 7 part 2b: wars a Subjugate ended (war id to the captor, the lord), waiting for {@code Wars.day}'s peace. Additive. */
    public Map<String, String> subjugations = new LinkedHashMap<>();
    /** Phase 7 part 3 (design 12.4): capture choices waiting for a player's faction, by settlement id. */
    public Map<String, com.aexm.colonynations.overhaul.capture.CaptureChoice> choices = new LinkedHashMap<>();
    /** Phase 5 (design 8.8): Reliability, grievances, denouncements and friendships seen. Additive. */
    public com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord diplomacy = new com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord();

    public void repair()
    {
        if (version < 1) version = VERSION;
        if (envoyCulture == null) envoyCulture = new LinkedHashMap<>();
        if (borders == null) borders = new LinkedHashMap<>();
        if (migrations == null) migrations = new LinkedHashMap<>();
        if (placeHutsOff == null) placeHutsOff = new LinkedHashMap<>();
        placeHutsOff.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().isEmpty());
        placeHutsOff.replaceAll((id, ranks) -> new ArrayList<>(ranks.stream().filter(java.util.Objects::nonNull).toList()));
        borders.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().dimension == null);
        borders.forEach((id, b) -> {
            b.settlement = id;
            b.repair();
        });
        migrations.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        migrations.forEach((id, m) -> {
            m.dimension = id;
            m.repair();
        });
        if (orders == null) orders = new LinkedHashMap<>();
        orders.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        orders.values().forEach(com.aexm.colonynations.overhaul.order.OrderRecord::repair);
        if (minors == null) minors = new LinkedHashMap<>();
        minors.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().settlement == null);
        minors.forEach((id, m) -> {
            m.nation = id;
            m.repair();
        });
        if (orderDay < -1) orderDay = -1;
        if (orderRebellions == null) orderRebellions = new LinkedHashMap<>();
        orderRebellions.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (governors == null) governors = new LinkedHashMap<>();
        governors.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getKey().equals(e.getValue().target)
            || !e.getValue().valid());
        governors.values().forEach(com.aexm.colonynations.overhaul.order.GovernorRecord::repair);
        if (walls == null) walls = new LinkedHashMap<>();
        walls.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        walls.values().forEach(com.aexm.colonynations.overhaul.tier.CapitalWallRecord::repair);
        if (decrees == null) decrees = new LinkedHashMap<>();
        decrees.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getValue().valid()
            || !e.getKey().equals(com.aexm.colonynations.overhaul.decree.Decrees.key(e.getValue().province, e.getValue().decree)));
        decrees.values().forEach(com.aexm.colonynations.overhaul.decree.DecreeRecord::repair);
        if (decreeCooldowns == null) decreeCooldowns = new LinkedHashMap<>();
        decreeCooldowns.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (envoyTokens == null) envoyTokens = new LinkedHashMap<>();
        envoyTokens.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue() <= 0);
        if (sieges == null) sieges = new LinkedHashMap<>();
        sieges.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getKey().equals(e.getValue().settlement)
            || !e.getValue().valid());
        sieges.values().forEach(com.aexm.colonynations.overhaul.siege.SiegeRecord::repair);
        if (razedBy == null) razedBy = new LinkedHashMap<>();
        razedBy.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (origins == null) origins = new LinkedHashMap<>();
        origins.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (subjugations == null) subjugations = new LinkedHashMap<>();
        subjugations.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (choices == null) choices = new LinkedHashMap<>();
        choices.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getValue().valid() || !e.getKey().equals(e.getValue().settlement));
        if (diplomacy == null) diplomacy = new com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord();
        diplomacy.repair();
    }
}
