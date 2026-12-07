package com.aexm.colonynations.power;

import com.aexm.colonynations.data.BopWeightsDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Gathers the raw inputs of the Power Index from the world state (docs/power/design.md section 2). Pure; what only the
 * server can read (MineColonies guards, territory chunk counts, other mods' providers) comes in {@link Extras}.
 */
public final class PowerSources
{
    private PowerSources()
    {
    }

    /**
     * What the server adds: guard quality per settlement id (real colonies only; 1 when absent), territory chunks per
     * faction, other mods' providers, and where to report a provider that failed (provider id, exception).
     */
    public record Extras(Map<String, Double> guardQuality, Map<String, Double> territory, List<PowerInputs.Provider> providers,
                         BiConsumer<String, RuntimeException> onProviderError)
    {
        public static Extras none()
        {
            return new Extras(Map.of(), Map.of(), List.of(), (id, e) -> { });
        }
    }

    /** Factions that take part: not ended, with at least one standing settlement. */
    public static List<Nation> live(final WorldState state)
    {
        final List<Nation> out = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (!n.ended() && !Factions.holdings(state, n).isEmpty())
            {
                out.add(n);
            }
        }
        return out;
    }

    public static List<PowerInputs.Faction> gather(final WorldState state, final Content content, final BopWeightsDef w, final Extras extras,
                                                   final long day)
    {
        final List<Nation> live = live(state);
        final java.util.Set<String> ids = new java.util.HashSet<>();
        live.forEach(n -> ids.add(n.id));
        final List<PowerInputs.Faction> out = new ArrayList<>();
        for (final Nation n : live)
        {
            final PowerInputs.Faction f = new PowerInputs.Faction(n.id);
            final List<Settlement> holdings = Factions.holdings(state, n);
            final int population = FactionDirectory.population(state, n);
            // Military
            f.put(PowerInputs.LEVY, population);
            f.put(PowerInputs.HOST, host(state, content, w, extras, n, day));
            // Diplomacy (allies are computed by PowerIndex from links)
            f.put(PowerInputs.INFLUENCE, n.gov == null ? 0 : n.gov.influence);
            double trust = 0;
            int met = 0;
            double trade = 0;
            for (final Relation r : state.relations.values())
            {
                final String other = n.id.equals(r.a) ? r.b : n.id.equals(r.b) ? r.a : null;
                if (other == null || !ids.contains(other))
                {
                    continue;
                }
                trust += r.trust;
                met++;
                trade += Math.max(0, r.tradeVolume);
            }
            f.put(PowerInputs.TRUST, met == 0 ? 50 : trust / met);
            // Economics
            f.put(PowerInputs.POPULATION, population);
            f.put(PowerInputs.TERRITORY, extras.territory().getOrDefault(n.id, 0.0));
            double conn = 0;
            int connN = 0;
            double production = 0;
            final CultureDef culture = content.cultures.get(n.culture);
            for (final Settlement s : holdings)
            {
                if (s.connectivity >= 0)
                {
                    conn += s.connectivity;
                    connN++;
                }
                for (final double v : Economy.production(s, content, culture).values())
                {
                    production += v;
                }
            }
            f.put(PowerInputs.CONNECTIVITY, connN == 0 ? 0 : conn / connN);
            final double funds = Treasury.funds(state, n, day);
            f.put(PowerInputs.FUNDS, funds);
            // Emerald Economy (docs/economy/design.md 2.8, retires D-P9): income from the ledger once it has a day of books
            final double ledgerIncome = com.aexm.colonynations.economy.EconomySettings.get().ledgerIncome()
                ? com.aexm.colonynations.economy.EconomyDay.income(state, n, day) : Double.NaN;
            f.put(PowerInputs.INCOME, Double.isNaN(ledgerIncome) ? PowerRecord.income(state.power.get(n.id), day, w.trend.days, funds) : ledgerIncome);
            f.put(PowerInputs.PRODUCTION, production);
            f.put(PowerInputs.TRADE, trade);
            for (final PowerInputs.Provider p : extras.providers())
            {
                double v;
                try
                {
                    v = p.value(n.id);
                }
                catch (final RuntimeException e)
                {
                    extras.onProviderError().accept(p.id(), e);
                    v = 0;
                }
                f.put(new PowerInputs.Key(p.pillar(), p.latent(), "ext_" + p.id()), v);
            }
            out.add(f);
        }
        return out;
    }

    /**
     * Mobilized military (design section 2.1): the war system's host x guard quality x war record x naval.
     * <pre>
     *   host = Wars.strength(n) x Q x R x (naval ? w.naval : 1)
     *   Q    = sum over unoccupied holdings of power(s) x q(s) / sum of power(s)    (q = 1 for simulated towns)
     * </pre>
     */
    public static double host(final WorldState state, final Content content, final BopWeightsDef w, final Extras extras, final Nation n,
                              final long day)
    {
        final double strength = Wars.strength(state, content, n);
        double weighted = 0;
        double total = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (Wars.occupied(state, s.id))
            {
                continue;
            }
            final double p = Math.max(0, Wars.power(s));
            total += p;
            weighted += p * extras.guardQuality().getOrDefault(s.id, 1.0);
        }
        final double q = total <= 0 ? 1 : weighted / total;
        final boolean naval = TerritoryInputs.naval(TerritoryInputs.drive(content, n), n) || TerritoryInputs.harbour(state, n);
        return strength * q * warRecord(state, n.id, w.warRecord, day) * (naval ? w.naval : 1);
    }

    /**
     * War record (design section 2.3): wars that ended in the last {@code days} days, and enemy settlements held now.
     * <pre>  R = clamp(1 + perWin x wins - perLoss x losses + perOccupied x occupied, min, max)</pre>
     * A white peace counts neither way. Allies count on their side.
     */
    public static double warRecord(final WorldState state, final String id, final BopWeightsDef.WarRecord wr, final long day)
    {
        int wins = 0;
        int losses = 0;
        int occupied = 0;
        for (final War war : state.wars)
        {
            final boolean attackerSide = id.equals(war.attacker) || war.attackerAllies.contains(id);
            final boolean defenderSide = id.equals(war.defender) || war.defenderAllies.contains(id);
            if (!attackerSide && !defenderSide)
            {
                continue;
            }
            if (war.running())
            {
                occupied += attackerSide ? war.occupied.size() : war.occupiedByDefender.size();
                continue;
            }
            if (war.endDay < day - wr.days || war.winner == null)
            {
                continue;
            }
            final boolean attackerWon = war.winner.equals(war.attacker);
            if (attackerSide == attackerWon)
            {
                wins++;
            }
            else
            {
                losses++;
            }
        }
        return Math.max(wr.min, Math.min(wr.max, 1 + wr.perWin * wins - wr.perLoss * losses + wr.perOccupied * occupied));
    }

    /**
     * One guard's rating (design section 2.2):
     * <pre>  r = (1 + armorStep x armour + weaponStep x weapon) x (1 + level / 99) x (1 + researchStep x research)</pre>
     * {@code armour} = mean MineColonies armour level of the four slots (0 empty .. 5 netherite), {@code weapon} = the
     * best weapon's MineColonies item level, {@code level} = the guard's primary combat skill (0..99), {@code research}
     * = how many of the colony's military research effects are unlocked.
     */
    public static double guardRating(final double armour, final double weapon, final double level, final int research, final BopWeightsDef.Guard g)
    {
        return (1 + g.armorStep * armour + g.weaponStep * weapon) * (1 + Math.max(0, level) / 99.0) * (1 + g.researchStep * research);
    }

    /** The reference guard's rating: iron armour, iron sword, level 20, no research (quality 1). */
    public static double referenceRating(final BopWeightsDef.Guard g)
    {
        return guardRating(g.referenceArmor, g.referenceWeapon, g.referenceLevel, 0, g);
    }

    /** Guard quality of a real colony: mean rating over the reference, clamped; a colony without guards gets the minimum. */
    public static double quality(final List<Double> ratings, final BopWeightsDef.Guard g)
    {
        if (ratings.isEmpty())
        {
            return g.qualityMin;
        }
        double sum = 0;
        for (final double r : ratings)
        {
            sum += r;
        }
        return Math.max(g.qualityMin, Math.min(g.qualityMax, sum / ratings.size() / referenceRating(g)));
    }

    /** Treaty links between live factions: the strongest treaty in force between each pair (spec 04 1.1). */
    public static List<PowerInputs.Link> links(final WorldState state, final BopWeightsDef w, final long day)
    {
        final Map<String, PowerInputs.Link> best = new LinkedHashMap<>();
        for (final Treaty t : state.treaties)
        {
            if (!Treaties.running(t, day) || t.a == null || t.b == null || t.a.equals(t.b))
            {
                continue;
            }
            final double weight = w.treatyWeight(t.type);
            if (weight <= 0)
            {
                continue;
            }
            final String key = t.a.compareTo(t.b) <= 0 ? t.a + "|" + t.b : t.b + "|" + t.a;
            final PowerInputs.Link old = best.get(key);
            if (old == null || old.weight() < weight)
            {
                best.put(key, new PowerInputs.Link(t.a, t.b, weight));
            }
        }
        return new ArrayList<>(best.values());
    }
}
