package com.aexm.colonynations.capital;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Cession;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Capitals Phase 2 part 2 (docs/capitals/design.md 15.4, D-C18): the Sapa Empire's resettlement institution
 * {@code mitma} (Historical Basis section 5 {@code basis-sapa_empire} S4: Davidson, Fehren-Schmitz and Llamas, Genes
 * 12(2):215, 2021, sections 3.1 to 3.3). When an AI faction whose government has the institution gains a simulated town
 * through a peace treaty ({@link Cession}):
 * <ol>
 *   <li>a share of the town's people ({@code capitals.mitmaShare}, 0.25) leaves it for good (S4 3.1: "permanently
 *       resettled"; 3.2: "between a quarter and a third" of the Andean population was moved, a total the game reads as
 *       a share per conquest). They go to the faction's other simulated towns of the same climate as the town, or to any
 *       of them when none shares it (S4 3.3: relocated "in a climate similar"; "it is not known to what extent"), the
 *       farthest first, one at a time in turn (S4 3.3: "distant regions");</li>
 *   <li>as many settlers come into the town from the faction's most populous simulated towns, one at a time from the
 *       one with the most people, each keeping at least {@link #DONOR_FLOOR} (S4 3.2: replaced "with a similar number
 *       ... so that the provincial population remained constant"; 3.3: from "more populous" to "less densely populated"
 *       areas). With too few to spare, fewer come.</li>
 * </ol>
 * Nobody returns (no exit: S4 3.1). Labeled simplifications: the documented aims (breaking up groups likely to rebel,
 * settlers as an upper class, local competition) have no town-level rule in the game, so only the moves are modelled;
 * the share is game balance. A player's faction gains no towns by treaty (D-C29), so mitma is AI-only.
 */
public final class Mitma
{
    public static final String ID = "mitma";
    /** A donor town keeps at least this many people (game balance). */
    public static final int DONOR_FLOOR = 5;

    /** Config {@code capitals.mitma} and {@code capitals.mitmaShare}; set by the server each tick, tests keep the defaults. */
    public record Settings(boolean enabled, double share)
    {
        public static Settings defaults()
        {
            return new Settings(true, 0.25);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** What one resettlement moved: {@code out} people left {@code settlement}, {@code in} settlers came. */
    public record Moved(String faction, String settlement, int out, int in, List<String> destinations, List<String> donors)
    {
    }

    private Mitma()
    {
    }

    /** The cession listener the server registers (it supplies the live content). */
    public static Cession.Listener listener(final java.util.function.Supplier<Content> content)
    {
        return (state, r) -> apply(state, content.get(), r);
    }

    /** Runs the institution for one cession; null when it does not apply. */
    public static Moved apply(final WorldState state, final Content content, final Cession.Result r)
    {
        final Settings set = settings;
        if (r == null || !set.enabled() || !Capitals.settings.enabled())
        {
            return null;
        }
        final Nation n = state.nation(r.to());
        final Settlement town = state.settlement(r.settlement());
        if (n == null || !n.isAi() || n.ended() || town == null || !n.id.equals(town.nation) || town.state != SettlementState.ABSTRACT
            || !Institutions.has(content, n, ID))
        {
            return null;
        }
        final List<Settlement> others = new ArrayList<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            if (s != town && s.state == SettlementState.ABSTRACT && !s.playerOwned && !Outposts.isOutpost(s))
            {
                others.add(s);
            }
        }
        final int k = (int) Math.floor(Math.max(0, town.population) * Math.max(0, Math.min(1, set.share())));
        if (others.isEmpty() || k <= 0)
        {
            return null;
        }
        // 1. Out: the same climate first (any town when none shares it), the farthest first, in turn.
        List<Settlement> dest = others.stream().filter(s -> town.climate != null && Objects.equals(town.climate, s.climate)).toList();
        if (dest.isEmpty())
        {
            dest = others;
        }
        dest = new ArrayList<>(dest);
        dest.sort(Comparator.comparingLong((Settlement s) -> -distanceSq(town, s)).thenComparing(s -> s.id));
        final List<String> to = new ArrayList<>();
        for (int i = 0; i < k; i++)
        {
            final Settlement d = dest.get(i % dest.size());
            d.population++;
            if (!to.contains(d.id))
            {
                to.add(d.id);
            }
        }
        town.population -= k;
        // 2. In: settlers from the most populous towns, one at a time, each keeping DONOR_FLOOR.
        final List<String> from = new ArrayList<>();
        int in = 0;
        while (in < k)
        {
            final Settlement donor = others.stream().filter(s -> s.population > DONOR_FLOOR)
                .max(Comparator.comparingInt((Settlement s) -> s.population).thenComparing(s -> s.id, Comparator.reverseOrder())).orElse(null);
            if (donor == null)
            {
                break;
            }
            donor.population--;
            town.population++;
            in++;
            if (!from.contains(donor.id))
            {
                from.add(donor.id);
            }
        }
        Factions.record(n, r.day(), FactionEvent.INSTITUTION, ID, town.name);
        return new Moved(n.id, town.id, k, in, to, from);
    }

    private static long distanceSq(final Settlement a, final Settlement b)
    {
        final long dx = (long) a.x - b.x;
        final long dz = (long) a.z - b.z;
        return dx * dx + dz * dz;
    }
}
