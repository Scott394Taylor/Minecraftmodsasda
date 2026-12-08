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

    public void repair()
    {
        if (version < 1) version = VERSION;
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
    }
}
