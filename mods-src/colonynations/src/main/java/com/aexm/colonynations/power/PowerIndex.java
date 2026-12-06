package com.aexm.colonynations.power;

import com.aexm.colonynations.data.BopWeightsDef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Power Index (spec 04 section 1; docs/power/design.md sections 3 and 4):
 * <pre>
 *   norm(x)      = 100 x (x - lo) / (hi - lo),  lo = min(0, smallest value), hi = largest value, over all factions
 *                  (an input that is 0 for every faction says nothing and is left out)
 *   latent       = mean of the pillar's latent inputs, normalized;  mobilized = mean of its mobilized inputs
 *   pillar       = s x latent + (1 - s) x mobilized               (s = latentShare; one half alone if the other is empty)
 *   hard(p)      = (wM x Military(p) + wE x Economics(p)) / (wM + wE)          (pass 1, before allies)
 *   allies(n)    = sum over factions p linked to n of link weight x hard(p)   (pass 2, a diplomacy mobilized input)
 *   BoP          = (wM x Military + wD x Diplomacy + wE x Economics) / (wM + wD + wE)        (0..100)
 *   rank         = 1 for the highest BoP; ties go to the lower faction id
 * </pre>
 */
public final class PowerIndex
{
    private PowerIndex()
    {
    }

    public record Params(double wM, double wD, double wE, double latentShare)
    {
        public static Params of(final BopWeightsDef w)
        {
            return new Params(Math.max(0, w.weight("military")), Math.max(0, w.weight("diplomacy")), Math.max(0, w.weight("economics")),
                Math.max(0, Math.min(1, w.latentShare)));
        }

        public static Params defaults()
        {
            return of(BopWeightsDef.defaults());
        }

        double weight(final Pillar p)
        {
            return switch (p)
            {
                case MILITARY -> wM;
                case DIPLOMACY -> wD;
                case ECONOMICS -> wE;
            };
        }
    }

    /** One faction's result. {@code pillars} holds {value, latent, mobilized} per pillar (latent/mobilized NaN if empty). */
    public static final class Result
    {
        public final String id;
        public double bop;
        public int rank;
        public final EnumMap<Pillar, double[]> pillars = new EnumMap<>(Pillar.class);
        public final Map<PowerInputs.Key, Double> raw = new LinkedHashMap<>();
        public final Map<PowerInputs.Key, Double> normalized = new LinkedHashMap<>();

        Result(final String id)
        {
            this.id = id;
        }

        public double pillar(final Pillar p)
        {
            final double[] v = pillars.get(p);
            return v == null ? 0 : v[0];
        }

        public double latent(final Pillar p)
        {
            final double[] v = pillars.get(p);
            return v == null ? Double.NaN : v[1];
        }

        public double mobilized(final Pillar p)
        {
            final double[] v = pillars.get(p);
            return v == null ? Double.NaN : v[2];
        }
    }

    /** Computes every faction's index. Factions keep the order given; ranks follow BoP. */
    public static Map<String, Result> compute(final List<PowerInputs.Faction> factions, final List<PowerInputs.Link> links, final Params p)
    {
        final Map<String, Result> out = new LinkedHashMap<>();
        for (final PowerInputs.Faction f : factions)
        {
            final Result r = new Result(f.id);
            f.values.forEach((k, v) -> {
                if (!k.equals(PowerInputs.ALLIES))
                {
                    r.raw.put(k, v);
                }
            });
            out.put(f.id, r);
        }
        final Set<PowerInputs.Key> keys = new LinkedHashSet<>();
        factions.forEach(f -> keys.addAll(f.values.keySet()));
        keys.remove(PowerInputs.ALLIES);
        for (final PowerInputs.Key k : keys)
        {
            normalize(out.values(), k, r -> r.raw.getOrDefault(k, 0.0));
        }
        // Pass 1: pillars without allies, then each faction's hard power.
        out.values().forEach(r -> pillars(r, p));
        final Map<String, Double> hard = new LinkedHashMap<>();
        final double hw = p.wM() + p.wE();
        out.values().forEach(r -> hard.put(r.id, hw <= 0 ? 0 : (p.wM() * r.pillar(Pillar.MILITARY) + p.wE() * r.pillar(Pillar.ECONOMICS)) / hw));
        // Pass 2: the allies input, normalized like the others, then the pillars again.
        final Map<String, Double> allies = new LinkedHashMap<>();
        out.keySet().forEach(id -> allies.put(id, 0.0));
        for (final PowerInputs.Link l : links)
        {
            if (l.weight() <= 0 || l.a().equals(l.b()) || !out.containsKey(l.a()) || !out.containsKey(l.b()))
            {
                continue;
            }
            allies.merge(l.a(), l.weight() * hard.get(l.b()), Double::sum);
            allies.merge(l.b(), l.weight() * hard.get(l.a()), Double::sum);
        }
        out.values().forEach(r -> r.raw.put(PowerInputs.ALLIES, allies.get(r.id)));
        normalize(out.values(), PowerInputs.ALLIES, r -> allies.get(r.id));
        final double sum = p.wM() + p.wD() + p.wE();
        for (final Result r : out.values())
        {
            pillars(r, p);
            r.bop = sum <= 0 ? 0 : (p.wM() * r.pillar(Pillar.MILITARY) + p.wD() * r.pillar(Pillar.DIPLOMACY) + p.wE() * r.pillar(Pillar.ECONOMICS)) / sum;
        }
        final List<Result> order = new ArrayList<>(out.values());
        order.sort(Comparator.comparingDouble((Result r) -> -r.bop).thenComparing(r -> r.id));
        for (int i = 0; i < order.size(); i++)
        {
            order.get(i).rank = i + 1;
        }
        return out;
    }

    private static void normalize(final java.util.Collection<Result> rs, final PowerInputs.Key k, final java.util.function.ToDoubleFunction<Result> value)
    {
        double lo = 0;
        double hi = Double.NEGATIVE_INFINITY;
        for (final Result r : rs)
        {
            final double v = value.applyAsDouble(r);
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        if (!(hi - lo > 1e-9))
        {
            rs.forEach(r -> r.normalized.remove(k)); // says nothing: no spread above the floor (every faction 0)
            return;
        }
        for (final Result r : rs)
        {
            r.normalized.put(k, 100.0 * (value.applyAsDouble(r) - lo) / (hi - lo));
        }
    }

    private static void pillars(final Result r, final Params p)
    {
        for (final Pillar pillar : Pillar.values())
        {
            double ls = 0;
            int ln = 0;
            double ms = 0;
            int mn = 0;
            for (final Map.Entry<PowerInputs.Key, Double> e : r.normalized.entrySet())
            {
                if (e.getKey().pillar() != pillar)
                {
                    continue;
                }
                if (e.getKey().latent())
                {
                    ls += e.getValue();
                    ln++;
                }
                else
                {
                    ms += e.getValue();
                    mn++;
                }
            }
            final double latent = ln == 0 ? Double.NaN : ls / ln;
            final double mobilized = mn == 0 ? Double.NaN : ms / mn;
            final double value;
            if (ln == 0 && mn == 0)
            {
                value = 0;
            }
            else if (ln == 0)
            {
                value = mobilized;
            }
            else if (mn == 0)
            {
                value = latent;
            }
            else
            {
                value = p.latentShare() * latent + (1 - p.latentShare()) * mobilized;
            }
            r.pillars.put(pillar, new double[] {value, latent, mobilized});
        }
    }
}
