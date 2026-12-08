package com.aexm.colonynations.overhaul.tier;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.SettlementTierDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.Locale;

/**
 * Site tiers and their hut caps (spec 10 section 3.1; docs/overhaul/design.md 3.1 and 3.3). A settlement's site tier
 * comes from where it stands, not from its size (today's {@code SettlementTier} stays): the faction's capital, the holder
 * of its province's capital region, an outpost (05), or any other settlement (minor). Pure.
 */
public final class SiteTiers
{
    /** The four site tiers of spec 10 section 3.1. */
    public enum Tier
    {
        FACTION_CAPITAL,
        PROVINCE_CAPITAL,
        MINOR,
        OUTPOST;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * {@code enabled}: config {@code overhaul.tiers.enabled}; {@code playerCaps}: world setting {@code playerSettlementCaps}
     * (spec 10's open decision, default true: the player's later settlements are capped too; his capital never is).
     */
    public record Settings(boolean enabled, boolean playerCaps)
    {
        public static Settings defaults()
        {
            return new Settings(true, true);
        }
    }

    /** Set by the server each tick from the config; the defaults in pure tests. */
    public static volatile Settings settings = Settings.defaults();

    /**
     * GameTest hook (null in play): tiers by settlement id, so a test's real colonies get a tier without generating
     * regions where they stand ({@code TierGameTests}).
     */
    public static volatile java.util.Map<String, Tier> testTiers;

    /** Fallback caps when a tier file is missing (design 3.1's starting values). */
    public static final int MINOR_CAP = 15;

    private SiteTiers()
    {
    }

    /**
     * The site tier of {@code s}, or null when tiers do not reach it: a settlement with no faction, a ruin, or one that
     * stands outside every region of {@code store} (regions off, a cell not generated, open sea).
     */
    public static Tier of(final WorldState state, final Settlement s, final RegionStore store)
    {
        if (s == null || s.nation == null || s.state == SettlementState.RUIN || store == null)
        {
            return null;
        }
        final RegionRecord r = store.regionAt(s.x >> 4, s.z >> 4);
        if (r == null)
        {
            return null;
        }
        if (Outposts.isOutpost(s))
        {
            return Tier.OUTPOST;
        }
        final Nation n = state.nation(s.nation);
        // A minor faction's town takes the tier of its site (design 9.1), not FACTION_CAPITAL.
        if (n != null && !n.minor && s.id.equals(n.capital))
        {
            return Tier.FACTION_CAPITAL;
        }
        final ProvinceRecord p = r.province == null ? null : store.province(r.province);
        if (p != null && r.id.equals(p.capital))
        {
            final Settlement holder = RegionRules.holder(store, state, s.dimension, r, null);
            if (holder != null && holder.id.equals(s.id))
            {
                return Tier.PROVINCE_CAPITAL;
            }
        }
        return Tier.MINOR;
    }

    /** The tier's file, or null. */
    public static SettlementTierDef def(final Content content, final Tier tier)
    {
        return content == null || tier == null ? null : content.settlementTiers.get(tier.id());
    }

    /**
     * Counted huts {@code s} may hold, or -1 for no cap from this module: tiers off or not reaching it, a capital of
     * either kind, an outpost (05 keeps its own cap), or a player's faction's settlement while {@code playerCaps} is
     * off. Huts are counted as Outposts count them ({@code Outposts.counts}).
     */
    public static int cap(final Content content, final WorldState state, final Settlement s, final Tier tier, final Settings set)
    {
        if (set == null || !set.enabled() || tier == null || tier == Tier.OUTPOST)
        {
            return -1;
        }
        final Nation n = s == null || s.nation == null ? null : state.nation(s.nation);
        if (n == null)
        {
            return -1;
        }
        if (!n.isAi() && !set.playerCaps())
        {
            return -1;
        }
        final SettlementTierDef d = def(content, tier);
        if (d == null)
        {
            return tier == Tier.MINOR ? MINOR_CAP : -1;
        }
        return d.hutCap;
    }

    /**
     * The cap of {@code s} from the region stores the server keeps ({@link RegionRules#stores}): -1 while regions are off,
     * in pure tests, and wherever {@link #cap} gives none. The simulated build planner asks this ({@code WorldSim}).
     */
    public static int capNow(final Content content, final WorldState state, final Settlement s)
    {
        final Settings set = settings;
        if (s == null || !set.enabled())
        {
            return -1;
        }
        return cap(content, state, s, tierNow(state, s), set);
    }

    /**
     * The tier from the server's stores ({@link #of} with the dimension's store), or null while regions are off; a
     * settlement named in {@link #testTiers} gets that tier.
     */
    public static Tier tierNow(final WorldState state, final Settlement s)
    {
        if (s == null)
        {
            return null;
        }
        final java.util.Map<String, Tier> test = testTiers;
        if (test != null && test.containsKey(s.id))
        {
            return s.nation == null || s.state == SettlementState.RUIN ? null : test.get(s.id);
        }
        final RegionRules.Stores stores = RegionRules.stores;
        return stores == null || s.dimension == null ? null : of(state, s, stores.store(s.dimension));
    }

    /**
     * Spec 10 section 3.1 (design 3.4): a lost faction capital passes preferably to a held province capital; this is the
     * test {@code Factions.preferredCapital} gets while tiers are on (in-memory stores only).
     */
    public static boolean provinceCapital(final WorldState state, final Settlement s)
    {
        return tierNow(state, s) == Tier.PROVINCE_CAPITAL;
    }

    /** True when no further counted hut may enter (the count is at or above the cap). */
    public static boolean full(final int counted, final int cap)
    {
        return cap >= 0 && counted >= cap;
    }

    /**
     * Whether a hut that just entered stays: it does unless the count with it is above the cap (design 3.1: existing
     * towns over the cap keep every hut; a new hut waits until the count is under the cap).
     */
    public static boolean overCap(final int countedWithNew, final int cap)
    {
        return cap >= 0 && countedWithNew > cap;
    }
}
