package com.aexm.colonynations.overhaul.order;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.MinorFactionDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.nation.Names;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.util.Rng;
import com.aexm.colonynations.worldgen.SitePlanner;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Spec 10 Phase 6 part 1 (docs/overhaul/design.md 9.1 and 9.5): minor factions. The templates ({@code minor_factions/})
 * give the governments a minor faction (placed at world generation, or a Free City) may take; about one region in
 * {@link Settings#perRegions()} whose site is a minor settlement site (never a province capital site) gets a minor
 * faction's town, planned lazily by 01's site watcher like any AI town (explored check, site screen). A minor faction
 * placed at world generation never joins another faction by itself (only conquest, Phase 7). Pure.
 */
public final class MinorFactions
{
    /** {@code overhaul.minors.worldMinors} and {@code minorPerRegions}. */
    public record Settings(boolean enabled, int perRegions)
    {
        public static Settings off()
        {
            return new Settings(false, PER_REGIONS);
        }

        public static Settings defaults()
        {
            return new Settings(true, PER_REGIONS);
        }
    }

    public static final int PER_REGIONS = 6;
    /** Site watcher keys of minor-faction sites start with this, so their planned and rejected marks stay apart. */
    public static final String KEY = "minor|";
    private static final long SALT = 0x4D494E4F_52464143L;

    public static volatile Settings settings = Settings.off();

    private MinorFactions()
    {
    }

    /** Templates whose government the content has, in id order. */
    public static List<MinorFactionDef> templates(final Content content)
    {
        final List<MinorFactionDef> out = new ArrayList<>();
        for (final MinorFactionDef d : content.minorFactions.values())
        {
            if (d.government != null && content.governments.containsKey(d.government))
            {
                out.add(d);
            }
        }
        return out;
    }

    /** The governments a minor faction may take: the templates', else Phase 3's list (no templates loaded). */
    public static List<String> governments(final Content content)
    {
        final List<String> out = new ArrayList<>();
        for (final MinorFactionDef d : templates(content))
        {
            if (!out.contains(d.government))
            {
                out.add(d.government);
            }
        }
        return out.isEmpty() ? FreeCities.GOVERNMENTS : out;
    }

    /** The template of a government, or null. */
    public static MinorFactionDef template(final Content content, final String government)
    {
        for (final MinorFactionDef d : templates(content))
        {
            if (d.government.equals(government))
            {
                return d;
            }
        }
        return null;
    }

    /** The region's fixed roll from the world seed (design 9.1: {@code hash(seed, region)}). */
    public static long roll(final long seed, final String region)
    {
        return Rng.mix(seed ^ SALT ^ (long) region.hashCode() * 0x9E3779B97F4A7C15L);
    }

    /** Whether the region is one of the chosen: {@code hash(seed, region) mod perRegions == 0}. */
    public static boolean chosen(final long seed, final String region, final int perRegions)
    {
        return Math.floorMod(roll(seed, region), Math.max(1, perRegions)) == 0;
    }

    /** A minor settlement site: in a province, not its capital site, and still neutral. */
    public static boolean minorSite(final RegionStore store, final RegionRecord r)
    {
        if (r == null || r.settlement != null || r.province == null)
        {
            return false;
        }
        final ProvinceRecord p = store.province(r.province);
        return p != null && !r.id.equals(p.genCapital) && !r.id.equals(p.capital);
    }

    /** A chosen neutral minor site with these settings. */
    public static boolean candidate(final long seed, final RegionStore store, final RegionRecord r, final Settings set)
    {
        return set.enabled() && minorSite(store, r) && chosen(seed, r.id, set.perRegions());
    }

    /** The planner's site for a region: the middle of its site chunk, rolled from the seed. */
    public static SitePlanner.Site site(final long seed, final RegionRecord r)
    {
        return new SitePlanner.Site(r.genX, r.genZ, r.siteX * 16 + 8, r.siteZ * 16 + 8, roll(seed, r.id));
    }

    /** One template drawn by weight, or null. */
    public static MinorFactionDef draw(final Content content, final SplittableRandom rng)
    {
        final List<MinorFactionDef> all = templates(content);
        double total = 0;
        for (final MinorFactionDef d : all)
        {
            total += d.weight;
        }
        if (total <= 0)
        {
            return null;
        }
        double u = rng.nextDouble() * total;
        for (final MinorFactionDef d : all)
        {
            u -= d.weight;
            if (u < 0 && d.weight > 0)
            {
                return d;
            }
        }
        for (int i = all.size() - 1; i >= 0; i--)
        {
            if (all.get(i).weight > 0)
            {
                return all.get(i);
            }
        }
        return null;
    }

    /**
     * Plans a minor faction's town at {@code site} (design 9.1): culture from the biome (as 01's {@code Founding}),
     * government from a template, a HAMLET or VILLAGE (the template's tiers) ABSTRACT settlement that is its capital,
     * AI neighbours within {@code relationRadius} known (as a new AI faction), a {@link MinorRecord} of origin
     * {@link MinorRecord#WORLD}. Null (nothing changed) when no culture fits or no template is loaded.
     */
    public static Settlement found(final WorldState state, final Content content, final SitePlanner.Site site, final String dimension,
                                   final int y, final Set<String> biomeTags, final int relationRadius, final long overhaulDay)
    {
        final SplittableRandom rng = new SplittableRandom(site.roll());
        final CultureDef culture = Founding.chooseCulture(content, biomeTags, rng);
        final MinorFactionDef template = culture == null ? null : draw(content, rng);
        if (template == null)
        {
            return null;
        }
        final NameList names = culture.names == null ? null : content.nameLists.get(culture.names);
        final Settlement s = new Settlement();
        s.id = state.newId("s");
        s.name = names == null ? "Free Town" : Names.settlement(names, rng);
        s.dimension = dimension;
        s.x = site.x();
        s.y = y;
        s.z = site.z();
        s.foundedDay = state.day;
        s.lastSimDay = state.day;
        s.state = SettlementState.ABSTRACT;
        s.leaderName = names == null ? null : Names.leader(names, rng);
        s.climate = com.aexm.colonynations.government.Climates.classify(content, biomeTags);
        final SettlementTier tier = SettlementTier.byId(template.tiers.get(rng.nextInt(template.tiers.size())));
        Founding.applyTemplate(s, content, tier == null ? SettlementTier.HAMLET : tier);

        final Nation n = new Nation();
        n.id = state.newId("n");
        n.kind = NationKind.AI;
        n.minor = true;
        n.culture = culture.id;
        n.name = s.name;
        n.personalities = Founding.twoPersonalities(content, culture, rng);
        n.capital = s.id;
        n.leaderName = s.leaderName;
        n.leaderSeed = rng.nextLong();
        n.foundedDay = state.day;
        n.lastDecisionDay = state.day;
        final long govSeed = rng.nextLong();
        n.government = template.government;
        final GovernmentDef def = content.governments.get(n.government);
        final String form = Governments.nameForm(def, govSeed);
        if (form != null)
        {
            n.nameForm = form;
        }
        Governments.setUp(n, content, culture, s.climate, names, govSeed, state.day, true);
        s.plannedStyle = Governments.plannedStylePack(culture, def, s.id);
        s.nation = n.id;
        n.settlements.add(s.id);
        state.settlements.put(s.id, s);
        state.nations.put(n.id, n);
        n.color = Factions.colorAvoiding(state, n);
        Factions.record(n, state.day, FactionEvent.FOUNDED, n.name, null);
        final long r2 = (long) relationRadius * relationRadius;
        for (final Nation other : state.nations.values())
        {
            final Settlement cap = other == n || !other.isAi() || other.ended() ? null : state.settlement(other.capital);
            if (cap == null || !dimension.equals(cap.dimension))
            {
                continue;
            }
            final long dx = cap.x - s.x;
            final long dz = cap.z - s.z;
            if (dx * dx + dz * dz <= r2)
            {
                final Relation r = state.relationOrCreate(n.id, other.id);
                r.base = Relations.base(n, other, content);
                n.knownBy.add(other.id);
                other.knownBy.add(n.id);
            }
        }
        final MinorRecord rec = new MinorRecord(n.id, s.id, null, overhaulDay);
        rec.origin = MinorRecord.WORLD;
        state.overhaul.minors.put(n.id, rec);
        return s;
    }
}
