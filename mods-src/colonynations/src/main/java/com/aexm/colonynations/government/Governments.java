package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovTraitDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.LeaderTraitDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.nation.Names;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.Rng;

import java.util.List;
import java.util.SplittableRandom;

/**
 * Sets up and changes a nation's government (spec 01 Phase 1). Every roll comes from a seed kept in
 * {@link GovState#seed} or from the nation's {@code leaderSeed}, never from a shared random stream, so adding
 * governments did not move any other founding roll (names, tiers, personalities stay what they were).
 * <p>
 * Starting stats (docs/government/design.md "Starting stats"):
 * <pre>
 *   stat = clamp(0, 100, government.stats[stat] + sum(government traits' effect) + sum(leader traits' effect))
 *   War Support starts from 50, Influence from 0.
 * </pre>
 */
public final class Governments
{
    public static final String FORM_PREFIX = "colonynations.nationform.";
    public static final String KINGDOM_FORM = FORM_PREFIX + "kingdom";
    public static final String JARLDOM_FORM = FORM_PREFIX + "jarldom";
    public static final String MONARCHY = "monarchy";
    public static final String JARLDOM = "jarldom";

    private static final long TRAIT_SALT = 0x6A09E667F3BCC909L;
    private static final long LEADER_SALT = 0xBB67AE8584CAA73BL;
    private static final long COUNCIL_SALT = 0x3C6EF372FE94F82BL;
    private static final long FORM_SALT = 0xA54FF53A5F1D36F1L;

    private Governments()
    {
    }

    /**
     * Gives a new AI nation its government, name form, traits, leader traits, stats and council names.
     *
     * @param seed      the nation's government seed (one draw of the founding stream).
     * @param climate   climate id of the capital.
     * @param stylePack the capital's planned style pack, or null if unknown.
     * @param names     the culture's name list (council names), or null.
     * @return the government state now stored in {@code n.gov}.
     */
    public static GovState found(final Nation n, final Content content, final CultureDef culture, final String climate, final String stylePack,
                                 final NameList names, final long seed, final long day)
    {
        final String gov = GovernmentSelector.choose(content, culture, climate, stylePack, n.personalities, new SplittableRandom(seed));
        n.government = gov;
        final GovernmentDef def = gov == null ? null : content.governments.get(gov);
        final String form = nameForm(def, seed);
        if (form != null)
        {
            n.nameForm = form;
        }
        return setUp(n, content, culture, climate, names, seed, day, true);
    }

    /**
     * (Re)creates {@code n.gov} for the government the nation already has: traits, leader traits (AI only), stats and
     * council names. Used at founding, when a player adopts a government and for nations from saves made before
     * Government v2.
     */
    public static GovState setUp(final Nation n, final Content content, final CultureDef culture, final String climate, final NameList names,
                                 final long seed, final long day, final boolean ai)
    {
        final GovState st = new GovState();
        st.seed = seed;
        st.climate = climate;
        st.since = day;
        final GovernmentDef def = n.government == null ? null : content.governments.get(n.government);
        st.traits = TraitRoller.governmentTraits(content, n.government, climate, culture, new SplittableRandom(Rng.mix(seed ^ TRAIT_SALT)),
            TraitRoller.COUNT);
        if (ai)
        {
            st.leaderTraits = rollLeaderTraits(content, n.leaderSeed);
            if (names != null)
            {
                final SplittableRandom r = new SplittableRandom(Rng.mix(seed ^ COUNCIL_SALT));
                for (final String ministry : Council.MINISTRIES)
                {
                    final String name = Names.leader(names, r);
                    if (name != null)
                    {
                        st.council.put(ministry, name);
                    }
                }
            }
        }
        applyStats(st, def, content);
        n.gov = st;
        return st;
    }

    /**
     * Phase 6 (design section 21.4): the faction changes to government {@code target} by reform or revolution. New
     * institutional traits (from a new seed: the old seed mixed with the day), Authority set to the new government's
     * resting value, the name form of the new government (AI factions; a player faction keeps its colony's name),
     * unique policies of the old government dropped, a new succession record (no heir under a rule without heirs,
     * Holy Lordship back in Divine Kingship, no Polis election held yet). Stability, Legitimacy, War Support,
     * Influence, war weariness, the council and the ruler stay. Callers apply the shocks.
     */
    public static void reform(final Nation n, final Content content, final String target, final long day)
    {
        final GovState st = n.gov;
        final GovernmentDef def = content.governments.get(target);
        if (st == null || def == null)
        {
            return;
        }
        n.government = target;
        st.seed = Rng.mix(st.seed ^ (day + 1) * 0x9E3779B97F4A7C15L);
        st.since = day;
        final CultureDef culture = n.culture == null ? null : content.cultures.get(n.culture);
        st.traits = TraitRoller.governmentTraits(content, target, st.climate, culture, new SplittableRandom(Rng.mix(st.seed ^ TRAIT_SALT)),
            TraitRoller.COUNT);
        set(st, "authority", resting(st, def, content, "authority"));
        if (n.isAi())
        {
            final String form = nameForm(def, st.seed);
            if (form != null)
            {
                n.nameForm = form;
            }
        }
        st.policies.removeIf(id -> {
            final com.aexm.colonynations.data.PolicyDef p = content.policies.get(id);
            return p == null || p.unique() && !target.equals(p.government);
        });
        st.rejectedUntil.clear();
        st.mode = null;
        st.electedDay = -1;
        if (!Successions.rule(content, n).heir())
        {
            st.heir = null;
            st.heirSince = -1;
        }
    }

    /** The current leader's traits follow from the leader seed, so a succession re-rolls them without other rolls. */
    public static List<String> rollLeaderTraits(final Content content, final long leaderSeed)
    {
        return TraitRoller.leaderTraits(content, new SplittableRandom(Rng.mix(leaderSeed ^ LEADER_SALT)), TraitRoller.COUNT);
    }

    /** A new ruler: new personal traits; the stats move by the difference between the old and the new traits' effects. */
    public static void newLeader(final Nation n, final Content content)
    {
        final GovState st = n.gov;
        if (st == null)
        {
            return;
        }
        final List<String> old = st.leaderTraits;
        final List<String> now = rollLeaderTraits(content, n.leaderSeed);
        for (final String stat : STATS)
        {
            final double delta = leaderEffect(content, now, stat) - leaderEffect(content, old, stat);
            set(st, stat, get(st, stat) + delta);
        }
        st.leaderTraits = now;
    }

    private static final List<String> STATS = List.of("stability", "legitimacy", "authority", "warSupport");

    /**
     * The resting point of a stat (Phase 2, design section 12): the starting value of section 5, recomputed for the
     * current traits and leader. Stats drift towards it plus policy effects and Popular Support.
     */
    public static double resting(final GovState st, final GovernmentDef def, final Content content, final String stat)
    {
        double v = "warSupport".equals(stat) ? 50 : def == null ? 50 : def.stat(stat, 50);
        for (final String t : st.traits)
        {
            final GovTraitDef d = content.govTraits.get(t);
            v += d == null ? 0 : d.effect(stat);
        }
        return v + leaderEffect(content, st.leaderTraits, stat);
    }

    static void applyStats(final GovState st, final GovernmentDef def, final Content content)
    {
        for (final String stat : STATS)
        {
            double v = "warSupport".equals(stat) ? 50 : def == null ? 50 : def.stat(stat, 50);
            for (final String t : st.traits)
            {
                final GovTraitDef d = content.govTraits.get(t);
                v += d == null ? 0 : d.effect(stat);
            }
            v += leaderEffect(content, st.leaderTraits, stat);
            set(st, stat, v);
        }
    }

    private static double leaderEffect(final Content content, final List<String> traits, final String stat)
    {
        double v = 0;
        for (final String t : traits)
        {
            final LeaderTraitDef d = content.leaderTraits.get(t);
            v += d == null ? 0 : d.effect(stat);
        }
        return v;
    }

    private static double get(final GovState st, final String stat)
    {
        return switch (stat)
        {
            case "stability" -> st.stability;
            case "legitimacy" -> st.legitimacy;
            case "authority" -> st.authority;
            default -> st.warSupport;
        };
    }

    private static void set(final GovState st, final String stat, final double value)
    {
        final double v = Math.max(0, Math.min(100, value));
        switch (stat)
        {
            case "stability" -> st.stability = v;
            case "legitimacy" -> st.legitimacy = v;
            case "authority" -> st.authority = v;
            default -> st.warSupport = v;
        }
    }

    /** Translation key of the nation form this government gives (Monarchy: "Kingdom of %s"); null if it has none. */
    public static String nameForm(final GovernmentDef def, final long seed)
    {
        if (def == null || def.nameForms.isEmpty())
        {
            return null;
        }
        final int i = (int) Math.floorMod(Rng.mix(seed ^ FORM_SALT), (long) def.nameForms.size());
        return FORM_PREFIX + def.nameForms.get(i);
    }

    /**
     * The style pack a new settlement plans to build in: one of the culture's packs, picked by the settlement id (the
     * same rotation the materializer uses). When the nation already has a government, packs that suit it come first.
     * Null when the culture lists none. The materializer still checks what is installed.
     */
    public static String plannedStylePack(final CultureDef culture, final GovernmentDef government, final String settlementId)
    {
        if (culture == null || culture.stylePacks.isEmpty())
        {
            return null;
        }
        List<String> pool = culture.stylePacks;
        if (government != null)
        {
            final List<String> suited = culture.stylePacks.stream().filter(government.stylePacks::contains).toList();
            if (!suited.isEmpty())
            {
                pool = suited;
            }
        }
        return pool.get(Math.floorMod(settlementId.hashCode(), pool.size()));
    }

    /** Seed for a nation that has no stored government seed (saves from before Government v2). */
    public static long legacySeed(final Nation n)
    {
        return Rng.mix((n.id == null ? 0 : n.id.hashCode()) * 0x9E3779B97F4A7C15L ^ n.foundedDay);
    }
}
