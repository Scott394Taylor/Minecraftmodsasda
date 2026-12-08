package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Conquests;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.War;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spec 10 Phase 5's daily run (docs/overhaul/design.md 8.8), once per overhaul day ({@code OverhaulClock}), in this
 * order: Reliability recovers; the continuing transgressions are read (an occupied capital, a forced conversion) and add
 * their grievance when they start; grievances decay; the third parties' opinion modifiers are set; the casus belli
 * {@code grievances} is given and taken; denouncements ripen and end; running friendships are remembered; AI factions on
 * their review day denounce; then Part 2's visibility run and agenda drift (design 8.9) and promises (8.10). Days the clock skipped (a time jump) are caught up for decay and recovery, at most
 * {@link #MAX_CATCH_UP}. Pure.
 */
public final class DiplomacyDay
{
    /** The most overhaul days one run catches up for decay and recovery. */
    public static final int MAX_CATCH_UP = 30;
    /** AI factions denounce on every this many overhaul days, spread by id. */
    public static final int AI_REVIEW_DAYS = 10;

    /** What the run did (the command and tests). */
    public record Result(long steps, int grievances, int thirdParty, int claims, int denouncements, List<String> aiDenounced,
                         Visibility.Day visibility, int agendas, Promises.Day promises, int countersLapsed)
    {
    }

    private DiplomacyDay()
    {
    }

    /**
     * Runs overhaul day {@code overhaulDay} ({@code cnDay} is Colony Nations' day, which treaties, wars and denouncements
     * count). Nothing when the day already ran.
     */
    public static Result run(final WorldState state, final Content content, final long overhaulDay, final long cnDay, final int ledgerCap)
    {
        final DiplomacyRules.Settings s = DiplomacyRules.settings;
        final Visibility.Settings v = Visibility.settings;
        final Promises.Settings p = Promises.settings;
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        if (!s.any() && !v.any() && !p.any() && !Deals.settings.any() && !Alliances.settings.types() && !Pacts.settings.any()
            && !Confederation.settings.enabled() && !com.aexm.colonynations.overhaul.order.MinorEnvoys.settings.enabled()
            && !Crises.settings.enabled() || overhaulDay < 0
            || rec.day >= overhaulDay)
        {
            return new Result(0, rec.grievances.size(), 0, 0, rec.denouncements.size(), List.of(), new Visibility.Day(0, 0, 0, List.of()), 0,
                Promises.Day.NONE, 0);
        }
        final long steps = rec.day < 0 ? 1 : Math.min(MAX_CATCH_UP, overhaulDay - rec.day);
        rec.day = overhaulDay;
        rec.reliability.keySet().removeIf(id -> state.nation(id) == null);
        if (s.reliability())
        {
            // Every standing faction is rated from its first day under the rule (migration once, D-V78), so 01's
            // counters, which joint projects also move, are read only then.
            for (final com.aexm.colonynations.nation.Nation n : state.nations.values())
            {
                if (!n.ended())
                {
                    rec.reliability.computeIfAbsent(n.id, id -> Reliability.migrate(n));
                }
            }
            for (int i = 0; i < steps; i++)
            {
                rec.reliability.replaceAll((id, r) -> Reliability.recover(r));
            }
        }
        // Phase 5 part 3b: alliance types and their levels follow 01's alliances (design 8.12).
        Alliances.day(state, cnDay);
        Pacts.clients(state, cnDay);
        Pacts.payDue(state, cnDay, ledgerCap);
        Pacts.day(state, content, cnDay, ledgerCap);
        // Part 3c (design 8.14): AI factions that may confederate.
        Confederation.day(state, content, cnDay, ledgerCap);
        int third = 0;
        int claims = 0;
        if (s.grievances())
        {
            rec.grievances.values().removeIf(g -> state.nation(g.holder) == null || state.nation(g.target) == null);
            final Map<String, Set<String>> now = continuing(state, cnDay);
            for (int i = 0; i < steps; i++)
            {
                Grievances.decay(rec, now.keySet());
            }
            for (final Map.Entry<String, Set<String>> e : now.entrySet())
            {
                final String[] pair = e.getKey().split("<", 2);
                GrievanceScore g = rec.grievances.get(e.getKey());
                for (final String rule : e.getValue())
                {
                    if (g == null || !g.continuing.contains(rule))
                    {
                        Grievances.add(state, content, pair[0], pair[1], rule, false, cnDay);
                        g = rec.grievances.get(e.getKey());
                    }
                }
                if (g != null)
                {
                    g.continuing = new ArrayList<>(e.getValue());
                }
            }
            for (final Map.Entry<String, GrievanceScore> e : rec.grievances.entrySet())
            {
                if (!now.containsKey(e.getKey()))
                {
                    e.getValue().continuing.clear();
                }
            }
            final Map<String, Double> terms = Grievances.thirdParty(state, content, cnDay);
            Grievances.applyThirdParty(state, terms, cnDay);
            third = terms.size();
            Grievances.claims(state, content, cnDay);
            for (final com.aexm.colonynations.war.Grievance c : state.grievances)
            {
                if (Grievances.CASUS_BELLI.equals(c.casusBelli))
                {
                    claims++;
                }
            }
        }
        else
        {
            Grievances.clearThirdParty(state);
            Grievances.clearClaims(state);
        }
        final List<String> denounced = new ArrayList<>();
        if (s.friendship())
        {
            Denouncements.day(state, content, cnDay, ledgerCap);
            for (final Treaty t : state.treaties)
            {
                if (DiplomacyRules.FRIENDSHIP.equals(t.type) && Treaties.running(t, cnDay))
                {
                    rec.friendships.put(Relation.key(t.a, t.b), cnDay);
                }
            }
            rec.friendships.entrySet().removeIf(e -> cnDay - e.getValue() > DiplomacyRules.FRIENDSHIP_MEMORY_DAYS);
            if (s.aiDenounces() && s.grievances())
            {
                for (final Nation n : List.copyOf(state.nations.values()))
                {
                    if (!n.isAi() || n.ended() || Math.floorMod(n.id.hashCode(), AI_REVIEW_DAYS) != Math.floorMod(overhaulDay, AI_REVIEW_DAYS))
                    {
                        continue;
                    }
                    final String target = Denouncements.aiTarget(state, content, n, cnDay);
                    if (target != null && Denouncements.denounce(state, content, n.id, target, cnDay, ledgerCap) == Denouncements.Verdict.OK)
                    {
                        denounced.add(n.id + ">" + target);
                    }
                }
            }
        }
        // Part 2 (design 8.9): visibility (expulsions, embassies without a hall, gossip, AI exchanges), then agendas
        final Visibility.Day vis = Visibility.day(state, content, overhaulDay, cnDay, ledgerCap);
        final int agendas = Agendas.day(state, content, cnDay, steps);
        // Part 2b (design 8.10): promises (expired requests, breaches, kept, AI requests)
        final Promises.Day promises = Promises.day(state, content, overhaulDay, cnDay, ledgerCap);
        // Part 3a (design 8.11): counter-offers that lapsed or whose factions are gone.
        final int lapsed = Deals.prune(state, cnDay);
        // Phase 6 part 2 (design 9.6): envoy tokens, envoys with minor factions, suzerains, levies.
        com.aexm.colonynations.overhaul.order.MinorEnvoys.day(state, content, overhaulDay, cnDay);
        // Phase 6 part 4 (design 10.3): Coalition Crises start, gather and end.
        Crises.day(state, content, cnDay);
        return new Result(steps, rec.grievances.size(), third, claims, rec.denouncements.size(), denounced, vis, agendas, promises, lapsed);
    }

    /**
     * The continuing transgressions today by {@link Grievances#key} (victim &lt;- transgressor): {@code capital_occupied}
     * while an enemy holds a faction's capital in a running war (01's occupation, or 08's capital taken in a war that
     * still runs), {@code forced_conversion} while a faction under 07's conquest conversion policy holds a settlement it
     * took from another within 07's conquest window.
     */
    public static Map<String, Set<String>> continuing(final WorldState state, final long cnDay)
    {
        final Map<String, Set<String>> out = new LinkedHashMap<>();
        for (final Nation a : state.nations.values())
        {
            if (a.ended())
            {
                continue;
            }
            final String occupier = a.capital == null ? null : Conquests.occupier(state, a.capital);
            if (occupier != null && !occupier.equals(a.id))
            {
                put(out, a.id, occupier, Grievances.CAPITAL_OCCUPIED);
            }
            final CapitalRecord r = Capitals.record(state, a.id);
            if (r != null && r.takenCapital != null && warRunning(state, r.takenWar))
            {
                final Settlement s = state.settlement(r.takenCapital);
                if (s != null && s.nation != null && !s.nation.equals(a.id))
                {
                    put(out, a.id, s.nation, Grievances.CAPITAL_OCCUPIED);
                }
            }
        }
        if (Conquests.settings.enabled())
        {
            for (final ReligionRecord.Conquest c : state.religion.conquests.values())
            {
                if (c.from == null || c.holder == null || c.from.equals(c.holder) || !Conquests.recent(cnDay - c.day))
                {
                    continue;
                }
                final ReligionRecord.State st = state.religion.state(c.holder);
                if (st != null && Religion.CONQUEST_CONVERSION.equals(st.policy))
                {
                    put(out, c.from, c.holder, Grievances.FORCED_CONVERSION);
                }
            }
        }
        out.keySet().removeIf(k -> {
            final String[] p = k.split("<", 2);
            return Grievances.alive(state, p[0]) == null || Grievances.alive(state, p[1]) == null;
        });
        return out;
    }

    private static void put(final Map<String, Set<String>> out, final String victim, final String transgressor, final String rule)
    {
        out.computeIfAbsent(Grievances.key(victim, transgressor), k -> new LinkedHashSet<>()).add(rule);
    }

    private static boolean warRunning(final WorldState state, final String warId)
    {
        if (warId == null)
        {
            return false;
        }
        for (final War w : state.wars)
        {
            if (warId.equals(w.id))
            {
                return w.running();
            }
        }
        return false;
    }

    /** Everything Phase 5 put on relations and claims is taken away (the module switched off); saved scores stay. */
    public static void off(final WorldState state)
    {
        Grievances.clearThirdParty(state);
        Grievances.clearClaims(state);
        Agendas.clear(state);
        Pacts.clients(state, 0);
        com.aexm.colonynations.overhaul.order.MinorEnvoys.off(state);
    }
}
