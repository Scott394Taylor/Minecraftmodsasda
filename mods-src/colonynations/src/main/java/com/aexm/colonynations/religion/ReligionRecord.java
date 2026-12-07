package com.aexm.colonynations.religion;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Religion's saved state (spec 07; docs/religion/design.md section 3.1), {@code WorldState.religion}. Record version 1;
 * the save schema stays 2 (an additive field, as {@code WorldState.outposts}). Plain data so it saves as JSON with the
 * rest of the world state; an older save loads it as null and {@code WorldStateJson.repair} puts in an empty one.
 * Phase 2b part 1 added the customs fields of {@link State}, Phase 4a (design 18) the missions and congregations; an
 * older save loads them as null and {@link #repair()} fills them.
 */
public final class ReligionRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    /** Day of the last daily run (-1: never). */
    public long day = -1;
    /** Real citizens by UUID (MineColonies reuses citizen ids, so the UUID is the key, as {@code captiveCitizens}). */
    public Map<String, Faith> faiths = new LinkedHashMap<>();
    /** Every standing settlement by id: counts for simulated towns, a summary of {@link #faiths} for real ones. */
    public Map<String, Town> towns = new LinkedHashMap<>();
    /** Every faction by id: its state religion and policy. */
    public Map<String, State> states = new LinkedHashMap<>();
    /** Phase 4a (design 18): missions still out; the daily run drops ended ones. */
    public java.util.List<Mission> missions = new java.util.ArrayList<>();
    /** Phase 4a: standing congregations abroad (and Ottoman lodges at home). */
    public java.util.List<Congregation> congregations = new java.util.ArrayList<>();
    /** Next number for a mission or congregation id ("rm" / "rc" + number). */
    public long nextId = 1;
    /** Day the AI factions last reviewed missions (-1: never), so a second run on the same day sends nobody twice. */
    public long missionsDay = -1;
    /** Phase 4b (design 6.4, 19): settlement id -> who took it, when, and the risings since. */
    public Map<String, Conquest> conquests = new LinkedHashMap<>();
    /** Phase 5a (design 8.2, 20): today's friction f per pair of factions in contact (relation key), for the threat intent. */
    public Map<String, Double> friction = new LinkedHashMap<>();
    /** Phase 5a (design 8.4, 20): religious incidents of the last 120 days, oldest first. */
    public java.util.List<Incident> incidents = new java.util.ArrayList<>();

    public static final class Faith
    {
        public String tradition;
        /** 0-100 (design 3.2). */
        public double devotion;
        public long sinceDay;
        /** Settlement the citizen was last counted in, and the day. */
        public String settlement;
        public long seenDay;
        /** Held as a captive (design 3.1: keeps the home tradition, not counted in the holder's share). */
        public boolean captive;
    }

    public static final class Town
    {
        /** Tradition id (or {@link Religion#OTHER}) -> people. */
        public Map<String, Integer> counts = new LinkedHashMap<>();
        /** Tradition id -> mean devotion. */
        public Map<String, Double> devotion = new LinkedHashMap<>();
        /** Free people counted (captives excluded). */
        public int people;
        /** Counted from real citizens on the last run. */
        public boolean real;
        /** Phase 3 (design 17): conversions at the last run, "from>to" -> people. */
        public Map<String, Integer> converts = new LinkedHashMap<>();
        /** Phase 5a part 3 (design 22): the highest level of the settlement's built temples at the last run (0: none). */
        public int temple;
    }

    public static final class State
    {
        /** Tradition id, or null for a faction without one. */
        public String religion;
        /** Policy toward other religions (design 6.3). */
        public String policy;
        /** Government the state religion was last set for: a reform or revolution moves it (design 2.2). */
        public String government;
        /** Set by a command or (Phase 5a) the player's own choice: no longer follows the government. */
        public boolean chosen;
        public long changedDay = -1;
        /** Share of the faction's free people who follow the state religion (design 3.3 sigma). */
        public double share = 1.0;
        /** Today's Stability term (design 3.3 Delta S), 0 when the term is off. */
        public double stability;
        /** Phase 2b (design 15): mean devotion of the state religion's adherents over the faction's holdings. */
        public double devotion = Devotion.START;
        /** Phase 2b: today's faction-wide effects of the customs (design 15.1), for the panel, the command and the API. */
        public Map<String, Double> customs = new LinkedHashMap<>();
        /** Phase 2b: ids of the customs kept today. */
        public java.util.List<String> today = new java.util.ArrayList<>();
        /** Phase 2b (design 15.2): custom id -> share of its money cost paid when it last fell due (missing = 1). */
        public Map<String, Double> paid = new LinkedHashMap<>();
        /** Phase 4b (design 19.4): the council turned a policy change down; none is heard again before this day. */
        public long policyCooldown = -1;
        /** Phase 5a (design 21.2): the state religion a passed player reform moves to, or null. */
        public String reformTo;
        /** Phase 5a: first and end day of that reform's transition (-1 without one). */
        public long reformStart = -1;
        public long reformEnd = -1;
        /** Phase 5a: the leader or council turned a state-religion reform down; none is heard again before this day. */
        public long reformCooldown = -1;
        /** Phase 5a part 3 (design 22): the settlement this faction's pilgrims go to, or null. */
        public String pilgrimageTo;
    }

    /**
     * Phase 4b (design 6.4, 19.1): {@code holder} took {@code settlement} from {@code from} on {@code day}, by occupation
     * in a war ({@code occupied}) or by a peace term or ultimatum (the settlement is the holder's).
     */
    public static final class Conquest
    {
        public String settlement;
        public String holder;
        public String from;
        public long day;
        public boolean occupied;
        /** Risings rolled under {@code conquest_conversion} (design 6.4). */
        public int risings;
    }

    /** Phase 4a (design 6.2, 18): one missionary sent from {@code from} to {@code target} for days start to end - 1. */
    public static final class Mission
    {
        public String id;
        public String tradition;
        public String faction;
        /** Home settlement whose temple gave the missionary slot. */
        public String from;
        public String target;
        public long start;
        /** First day it no longer counts. */
        public long end;
    }

    /** Phase 4a (design 6.2, 18): a congregation an apostle of {@code faction} founded in {@code settlement}. */
    public static final class Congregation
    {
        public String id;
        public String tradition;
        public String faction;
        public String settlement;
        public long day;
    }

    /** Phase 5a (design 8.4): a religious incident between factions {@code a} and {@code b}. */
    public static final class Incident
    {
        /** mission_refused, congregation_closed or festival_dispute. */
        public String kind;
        public String a;
        public String b;
        /** The settlement concerned, or null. */
        public String settlement;
        public long day;
    }

    public State state(final String faction)
    {
        return faction == null ? null : states.get(faction);
    }

    public Town town(final String settlement)
    {
        return settlement == null ? null : towns.get(settlement);
    }

    /** Fills collections a save left out and drops entries a damaged save broke. */
    public void repair()
    {
        if (faiths == null) faiths = new LinkedHashMap<>();
        if (towns == null) towns = new LinkedHashMap<>();
        if (states == null) states = new LinkedHashMap<>();
        if (missions == null) missions = new java.util.ArrayList<>();
        if (congregations == null) congregations = new java.util.ArrayList<>();
        if (conquests == null) conquests = new LinkedHashMap<>();
        if (friction == null) friction = new LinkedHashMap<>();
        if (incidents == null) incidents = new java.util.ArrayList<>();
        friction.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !Double.isFinite(e.getValue()));
        incidents.removeIf(i -> i == null || i.kind == null || i.a == null || i.b == null);
        conquests.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().holder == null);
        conquests.forEach((k, c) -> c.settlement = k);
        missions.removeIf(m -> m == null || m.id == null || m.tradition == null || m.faction == null || m.target == null);
        congregations.removeIf(g -> g == null || g.id == null || g.tradition == null || g.faction == null || g.settlement == null);
        if (nextId < 1) nextId = 1;
        faiths.values().removeIf(f -> f == null || f.tradition == null);
        towns.values().removeIf(t -> t == null);
        for (final Town t : towns.values())
        {
            if (t.counts == null) t.counts = new LinkedHashMap<>();
            if (t.devotion == null) t.devotion = new LinkedHashMap<>();
            if (t.converts == null) t.converts = new LinkedHashMap<>();
            t.counts.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue() <= 0);
            t.devotion.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().isNaN());
        }
        states.values().removeIf(s -> s == null);
        for (final State s : states.values())
        {
            if (s.customs == null) s.customs = new LinkedHashMap<>();
            if (s.today == null) s.today = new java.util.ArrayList<>();
            if (s.paid == null) s.paid = new LinkedHashMap<>();
            s.paid.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !Double.isFinite(e.getValue()));
            if (!Double.isFinite(s.devotion)) s.devotion = Devotion.START;
            if (s.reformTo != null && (s.reformStart < 0 || s.reformEnd < s.reformStart))
            {
                s.reformTo = null;
                s.reformStart = -1;
                s.reformEnd = -1;
            }
        }
        if (version <= 0) version = VERSION;
    }
}
