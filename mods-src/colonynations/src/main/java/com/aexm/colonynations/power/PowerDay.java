package com.aexm.colonynations.power;

import com.aexm.colonynations.data.BopWeightsDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.persist.WorldState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Each dawn: gather, compute, store every faction's record, and report rank changes (docs/power/design.md section 5). */
public final class PowerDay
{
    private PowerDay()
    {
    }

    /** A faction's world rank changed (not reported on its first day). */
    public record RankChange(String faction, int oldRank, int newRank, double bop)
    {
    }

    public static List<RankChange> run(final WorldState state, final Content content, final PowerSources.Extras extras, final long day)
    {
        final BopWeightsDef w = content.bopWeights();
        final List<PowerInputs.Faction> inputs = PowerSources.gather(state, content, w, extras, day);
        final Map<String, PowerIndex.Result> results = PowerIndex.compute(inputs, PowerSources.links(state, w, day), PowerIndex.Params.of(w));
        final List<RankChange> changes = new ArrayList<>();
        for (final PowerIndex.Result r : results.values())
        {
            final PowerRecord rec = state.power.computeIfAbsent(r.id, k -> new PowerRecord());
            rec.repair();
            final int oldRank = rec.day < 0 ? 0 : rec.rank;
            rec.version = PowerRecord.VERSION;
            rec.day = day;
            rec.bop = round(r.bop);
            rec.rank = r.rank;
            rec.of = results.size();
            rec.military = round(r.pillar(Pillar.MILITARY));
            rec.militaryLatent = round(r.latent(Pillar.MILITARY));
            rec.militaryMobilized = round(r.mobilized(Pillar.MILITARY));
            rec.diplomacy = round(r.pillar(Pillar.DIPLOMACY));
            rec.diplomacyLatent = round(r.latent(Pillar.DIPLOMACY));
            rec.diplomacyMobilized = round(r.mobilized(Pillar.DIPLOMACY));
            rec.economics = round(r.pillar(Pillar.ECONOMICS));
            rec.economicsLatent = round(r.latent(Pillar.ECONOMICS));
            rec.economicsMobilized = round(r.mobilized(Pillar.ECONOMICS));
            rec.raw.clear();
            r.raw.forEach((k, v) -> rec.raw.put(k.name(), round(v)));
            rec.normalized.clear();
            r.normalized.forEach((k, v) -> rec.normalized.put(k.name(), round(v)));
            final com.aexm.colonynations.nation.Nation n = state.nation(r.id);
            rec.record(day, n == null ? 0 : Treasury.funds(state, n, day), w.trend.days);
            if (oldRank > 0 && oldRank != r.rank)
            {
                changes.add(new RankChange(r.id, oldRank, r.rank, rec.bop));
            }
        }
        // Factions that ended or lost every settlement leave the ranking.
        state.power.keySet().removeIf(id -> !results.containsKey(id));
        return changes;
    }

    /** Two decimals, NaN kept (an empty half). */
    static double round(final double v)
    {
        return Double.isFinite(v) ? Math.round(v * 100.0) / 100.0 : v;
    }
}
