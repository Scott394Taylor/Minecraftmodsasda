package com.aexm.colonynations.overhaul.diplomacy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Spec 10 Phase 5's saved state (docs/overhaul/design.md 8.8), the field {@code OverhaulRecord.diplomacy}: additive, so
 * the overhaul record stays version 1 and the save schema 2.
 */
public final class DiplomacyRecord
{
    /** Reliability (design 8.3) by faction id, 0 to 100; a faction not listed yet gets its migration value on first use. */
    public Map<String, Double> reliability = new LinkedHashMap<>();
    /** Grievance scores (design 8.4) by {@link Grievances#key} ("holder&lt;target"). */
    public Map<String, GrievanceScore> grievances = new LinkedHashMap<>();
    /** Running denouncements (design 8.5) by {@link Denouncements#key} ("from&gt;to"). */
    public Map<String, Denouncement> denouncements = new LinkedHashMap<>();
    /** Last Colony Nations day a denouncement "from&gt;to" was made (the AI's cooldown, design 8.8). */
    public Map<String, Long> lastDenounced = new LinkedHashMap<>();
    /** Last Colony Nations day a declared friendship ran between a pair ({@code Relation.key}): "held in the last 30 days". */
    public Map<String, Long> friendships = new LinkedHashMap<>();
    /** Part 2 (design 8.1, 8.9): delegations exchanged, by {@code Relation.key}, to the Colony Nations day of the exchange. */
    public Map<String, Long> delegations = new LinkedHashMap<>();
    /** Part 2: embassies exchanged, by {@code Relation.key}, to the Colony Nations day of the exchange. */
    public Map<String, Long> embassies = new LinkedHashMap<>();
    /** Part 2: the factions whose capital has an Envoy Hall (08), as the server last counted them. */
    public List<String> envoyHalls = new ArrayList<>();
    /** Part 2 (design 8.1): "observer&gt;target" to the target leader's seed whose hidden agenda the observer knows. */
    public Map<String, Long> revealed = new LinkedHashMap<>();
    /** Part 2b (design 8.6, 8.10): promises running and those ended in the last 30 days. */
    public List<Promise> promises = new ArrayList<>();
    /** Part 2b: requests a player's faction has not answered yet (state {@code asked}). */
    public List<Promise> requests = new ArrayList<>();
    /** Part 2b: the Colony Nations day "asker&gt;promiser" last asked for a promise (one request in 30 days). */
    public Map<String, Long> asked = new LinkedHashMap<>();
    /** Part 3a (design 8.7, 8.11): counter-offers AI factions made that still hold (dropped when they lapse). */
    public List<Deals.Counter> counters = new ArrayList<>();
    /** Military Alliances' types and the day their level began, by {@code Relation.key} (Phase 5 part 3b). */
    public Map<String, Alliances.Bond> bonds = new LinkedHashMap<>();
    /** Part 3b2: recurring payments of signed deals. */
    public List<Pacts.Plan> plans = new ArrayList<>();
    /** Part 3b2: open requests for help in a war (War Coordination). */
    public List<Pacts.Request> help = new ArrayList<>();
    /** Part 3d (design 8.15): towns a player's faction absorbed that wait for a real colony to become the player's. */
    public List<String> absorbed = new ArrayList<>();
    /** The last overhaul day whose daily run ran (-1: never). */
    public long day = -1;
    /** Phase 6 part 4 (design 10.3): Coalition Crises, running and the last resolved ones. Additive. */
    public List<Crisis> crises = new ArrayList<>();
    /** The crisis conditions that held at the last check ("capital|town|target" ...): a new one starts a crisis. Additive. */
    public List<String> crisisWatch = new ArrayList<>();
    /** The last crisis number given out. */
    public int crisisSeq;
    /** Crises started or resolved since the last call (the server posts them). */
    public transient List<Crises.News> crisisNews = new ArrayList<>();
    /** Grievances added since the server last posted them as events (memory only, not saved). */
    public transient List<Added> added = new ArrayList<>();
    /** The Colony Nations day each "breaker&gt;victim" pair last cost Reliability for a broken treaty (one a day; memory only). */
    public transient Map<String, Long> breaks = new LinkedHashMap<>();
    /** Denouncements made, ripened or ended since the server last told the players (memory only). */
    public transient List<Denouncements.News> news = new ArrayList<>();
    /** Part 2b: promise news since the server last told the players (memory only). */
    public transient List<Promises.News> promiseNews = new ArrayList<>();
    /** Part 2b: promises broken since the server last posted them as events (memory only). */
    public transient List<Promise> brokenNow = new ArrayList<>();

    /** One grievance added: {@code amount} by {@code rule}, the score now {@code value}. */
    public record Added(String holder, String target, String rule, double amount, double value)
    {
    }

    public void repair()
    {
        if (crises == null) crises = new ArrayList<>();
        crises.removeIf(c -> c == null || c.id == null || c.type == null || c.target == null);
        crises.forEach(Crisis::repair);
        if (crisisWatch == null) crisisWatch = new ArrayList<>();
        if (crisisNews == null) crisisNews = new ArrayList<>();
        if (reliability == null) reliability = new LinkedHashMap<>();
        reliability.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().isNaN());
        reliability.replaceAll((k, v) -> Reliability.clamp(v));
        if (grievances == null) grievances = new LinkedHashMap<>();
        grievances.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().holder == null
            || e.getValue().target == null || !e.getKey().equals(Grievances.key(e.getValue().holder, e.getValue().target)));
        grievances.values().forEach(GrievanceScore::repair);
        if (denouncements == null) denouncements = new LinkedHashMap<>();
        denouncements.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getValue().valid()
            || !e.getKey().equals(Denouncements.key(e.getValue().from, e.getValue().to)));
        if (lastDenounced == null) lastDenounced = new LinkedHashMap<>();
        lastDenounced.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (friendships == null) friendships = new LinkedHashMap<>();
        friendships.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (delegations == null) delegations = new LinkedHashMap<>();
        delegations.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getKey().contains("|"));
        if (embassies == null) embassies = new LinkedHashMap<>();
        embassies.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getKey().contains("|"));
        if (envoyHalls == null) envoyHalls = new ArrayList<>();
        envoyHalls.removeIf(java.util.Objects::isNull);
        if (revealed == null) revealed = new LinkedHashMap<>();
        revealed.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getKey().contains(">"));
        if (promises == null) promises = new ArrayList<>();
        promises.removeIf(p -> p == null || !p.valid());
        promises.forEach(Promise::repair);
        if (requests == null) requests = new ArrayList<>();
        requests.removeIf(p -> p == null || !p.valid());
        requests.forEach(Promise::repair);
        if (asked == null) asked = new LinkedHashMap<>();
        asked.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getKey().contains(">"));
        if (counters == null) counters = new ArrayList<>();
        counters.removeIf(c -> c == null || c.proposer == null || c.ai == null || c.treaty == null || c.ask < 0);
        if (bonds == null) bonds = new LinkedHashMap<>();
        bonds.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || !e.getValue().valid()
            || !e.getKey().equals(com.aexm.colonynations.diplomacy.Relation.key(e.getValue().a, e.getValue().b)));
        if (plans == null) plans = new ArrayList<>();
        plans.removeIf(x -> x == null || !x.valid());
        if (help == null) help = new ArrayList<>();
        help.removeIf(x -> x == null || !x.valid());
        if (absorbed == null) absorbed = new ArrayList<>();
        absorbed.removeIf(java.util.Objects::isNull);
        help.forEach(Pacts.Request::repair);
        if (day < -1) day = -1;
        if (added == null) added = new ArrayList<>();
        if (breaks == null) breaks = new LinkedHashMap<>();
        if (news == null) news = new ArrayList<>();
        if (promiseNews == null) promiseNews = new ArrayList<>();
        if (brokenNow == null) brokenNow = new ArrayList<>();
    }

    /** Hands over and forgets the promise news since the last call (the server tells the players). */
    public List<Promises.News> drainPromiseNews()
    {
        if (promiseNews == null || promiseNews.isEmpty())
        {
            return List.of();
        }
        final List<Promises.News> out = List.copyOf(promiseNews);
        promiseNews.clear();
        return out;
    }

    /** Hands over and forgets the promises broken since the last call (the server posts them as events). */
    public List<Promise> drainBroken()
    {
        if (brokenNow == null || brokenNow.isEmpty())
        {
            return List.of();
        }
        final List<Promise> out = List.copyOf(brokenNow);
        brokenNow.clear();
        return out;
    }

    /** Hands over and forgets the denouncement news since the last call (the server tells the players). */
    public List<Denouncements.News> drainNews()
    {
        if (news == null || news.isEmpty())
        {
            return List.of();
        }
        final List<Denouncements.News> out = List.copyOf(news);
        news.clear();
        return out;
    }

    /** Hands over and forgets the crisis news since the last call (the server posts them). */
    public List<Crises.News> drainCrisisNews()
    {
        if (crisisNews == null || crisisNews.isEmpty())
        {
            return List.of();
        }
        final List<Crises.News> out = List.copyOf(crisisNews);
        crisisNews.clear();
        return out;
    }

    /** Hands over and forgets the grievances added since the last call (the server posts them). */
    public List<Added> drainAdded()
    {
        if (added == null || added.isEmpty())
        {
            return List.of();
        }
        final List<Added> out = List.copyOf(added);
        added.clear();
        return out;
    }
}
