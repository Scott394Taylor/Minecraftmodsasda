package com.aexm.colonynations.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Religion (spec 07; docs/religion/design.md section 2.3): one tradition, datapack folder {@code traditions/}, generated
 * by {@code tools/textgen/religion.py}. Every {@code basis} names an anchor of Historical Basis section 20
 * ({@code docs/religion/historical-basis.md}) and its F ids; {@code TraditionsContentTest} and {@code religion_checks}
 * in {@code tools/validate_data.py} check them. Missionary and apostle rows exist only for universalizing or mixed
 * traditions with a basis (design 2.3 rule 2; {@link #repair()} drops any other).
 */
public final class TraditionDef
{
    public static final String UNIVERSALIZING = "universalizing";
    public static final String ETHNIC = "ethnic";
    public static final String MIXED = "mixed";

    public String id;
    /** universalizing, ethnic or mixed (design 2.1). */
    public String type;
    /** Optional family id: traditions of one family convert more easily into each other (design 7.1 C). */
    public String family;
    public String basis;
    /** Government id -> basis of that government's state religion being this tradition (design 2.2). */
    public Map<String, String> governments = new LinkedHashMap<>();
    /** Clergy title by government id, with {@code default} as the fallback (design 4.2). */
    public Map<String, Role> clergy = new LinkedHashMap<>();
    /** Missionary title by government id; only governments with a row may send missionaries (design 6.1). */
    public Map<String, Role> missionary = new LinkedHashMap<>();
    /** Apostle title by government id (design 6.1). */
    public Map<String, Role> apostle = new LinkedHashMap<>();
    /** Building form of the clergy hut (parish_church, mosque, ...; design 4.3). */
    public String buildingForm;
    /** Tradition id -> conversion factor C between the two (design 7.1; 1.0 when missing). */
    public Map<String, Double> compatibility = new LinkedHashMap<>();
    /** Lang keys. */
    public String name;
    public String generic;
    public String codex;
    /** An imposed state cult over the people's own (the Inca, design 2.1). */
    public boolean imposed;
    /** Where its missionaries go: null = anywhere; own_and_conquered = only own or conquered settlements (Ottoman). */
    public String scope;
    /**
     * Phase 5a part 2 (design 8.3): government id -> the holy war its model documents. Only for universalizing or mixed
     * traditions and governments that follow this one; {@link #repair()} drops rows without a basis.
     */
    public Map<String, HolyWarRow> holyWar = new LinkedHashMap<>();
    /**
     * Phase 5a part 4 (design 23): rite id ({@code wedding}, {@code funeral}) -> the tradition's clergy officiate it, with
     * the basis. A tradition without a row leaves the rite to the household (no officiant). {@link #repair()} drops rows
     * without a basis.
     */
    public Map<String, RiteRow> rites = new LinkedHashMap<>();

    public static final class RiteRow
    {
        /** Historical Basis citation for the clergy officiating. */
        public String basis;
        /** Government id -> basis of that model's exception: its clergy do not officiate this rite. */
        public Map<String, String> except = new LinkedHashMap<>();
    }

    public static final class HolyWarRow
    {
        /** Extra condition: null, or {@code spiritual_seat} (a filled Spiritual council seat gives the ruling). */
        public String needs;
        /** Historical Basis citation. */
        public String basis;
    }

    public static final class Role
    {
        /** Lang key of the title. */
        public String title;
        /** Historical Basis citation. */
        public String basis;
    }

    public boolean spreads()
    {
        return UNIVERSALIZING.equals(type) || MIXED.equals(type);
    }

    public boolean ethnic()
    {
        return ETHNIC.equals(type);
    }

    /** Clergy title for a government (its own row, else {@code default}); null when the tradition has none. */
    public Role clergyFor(final String government)
    {
        final Role r = government == null ? null : clergy.get(government);
        return r != null ? r : clergy.get("default");
    }

    public double compatibilityWith(final String other)
    {
        if (other == null)
        {
            return 1.0;
        }
        final Double c = compatibility.get(other);
        return c == null || c <= 0 ? 1.0 : c;
    }

    /** Fills what a datapack left out and drops rows the rules forbid (design 2.3 rule 2). */
    public void repair()
    {
        if (governments == null) governments = new LinkedHashMap<>();
        if (clergy == null) clergy = new LinkedHashMap<>();
        if (missionary == null) missionary = new LinkedHashMap<>();
        if (apostle == null) apostle = new LinkedHashMap<>();
        if (compatibility == null) compatibility = new LinkedHashMap<>();
        if (holyWar == null) holyWar = new LinkedHashMap<>();
        if (rites == null) rites = new LinkedHashMap<>();
        rites.values().removeIf(r -> r == null || r.basis == null || r.basis.isBlank());
        rites.values().forEach(r -> {
            if (r.except == null) r.except = new LinkedHashMap<>();
        });
        if (type == null) type = ETHNIC;
        holyWar.entrySet().removeIf(e -> e.getValue() == null || e.getValue().basis == null || e.getValue().basis.isBlank()
            || !governments.containsKey(e.getKey()));
        governments.values().removeIf(v -> v == null || v.isBlank());
        clergy.values().removeIf(r -> r == null || r.title == null);
        missionary.values().removeIf(r -> r == null || r.title == null || r.basis == null || r.basis.isBlank());
        apostle.values().removeIf(r -> r == null || r.title == null || r.basis == null || r.basis.isBlank());
        if (!spreads())
        {
            missionary.clear();
            apostle.clear();
            holyWar.clear();
        }
        if (name == null && id != null) name = "colonynations.religion." + id;
    }
}
