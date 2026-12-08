package com.aexm.colonynations.capital;

import com.aexm.colonynations.capital.gen.GenPack;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The AI capital kit (docs/capitals/design.md section 15.25, Scott 2026-12-08: "I want first settlement of a faction to be
 * its capital settlement, with all capital buildings spawning at level one upon generation and 3 level 3 residences").
 * <p>
 * When an AI faction's capital is built in the world ({@code Materializer}), its building list gains the six capital huts
 * ({@link CapitalHuts#HUTS}) at level {@value #HUT_LEVEL} and at least {@value #RESIDENCES} residences at level
 * {@value #RESIDENCE_LEVEL} (the template's residences are raised first, then new ones are added), all ahead of the
 * template's other buildings so they take the first plots. Nothing else changes: the abstract simulation never sees the kit before the town is built,
 * the huts have no AI effects (R-C51), and a capital that moves later does not get a second kit (D-C84). Pure: no game
 * classes.
 */
public final class CapitalKit
{
    public static final int HUT_LEVEL = 1;
    public static final int RESIDENCES = 3;
    public static final int RESIDENCE_LEVEL = 3;
    public static final String RESIDENCE = "residence";
    public static final String TOWN_HALL = "townhall";
    public static final String DEFAULT_FORM = "default";

    /** Set by the server from {@code capitals.aiCapitalKit} (and Capitals and the capital huts being on); tests keep true. */
    public static volatile boolean enabled = true;
    /**
     * The GameTest server starts with the kit off (system property {@code colonynations.aiCapitalKit=false} in build.gradle),
     * so other tests' AI towns keep their template layouts; {@code CapitalKitGameTests} turns it on with {@link #testOn}.
     */
    public static final boolean DEFAULT_ON = !"false".equals(System.getProperty("colonynations.aiCapitalKit"));
    /** GameTest hook: when not null, overrides the config and {@link #DEFAULT_ON}. Null in play. */
    public static volatile Boolean testOn;

    private CapitalKit()
    {
    }

    /**
     * Does the kit apply to {@code s}: the capital of a living AI faction that is not a minor faction (spec 10's Free
     * Cities, overhaul design 9.1), not an outpost, not a ruin, kit on.
     */
    public static boolean applies(final Settlement s, final Nation n)
    {
        return enabled && s != null && n != null && n.isAi() && !n.ended() && !n.minor && s.id != null && s.id.equals(n.capital)
            && s.state != SettlementState.RUIN && !Outposts.isOutpost(s);
    }

    /**
     * Adds what the kit is missing to {@code s.buildings}: raises residences below level {@value #RESIDENCE_LEVEL} (highest
     * first) and adds new ones after the last residence (or the Town Hall) until {@value #RESIDENCES} stand at that level or
     * more, then each capital hut it has no record of (level {@value #HUT_LEVEL}, in {@link CapitalHuts#HUTS} order) right
     * after them, ahead of the template's other buildings, so the founding grid places them first (D-C84). Idempotent.
     * Returns the number of records added or raised (0 when the kit does not apply).
     */
    public static int apply(final Settlement s, final Nation n)
    {
        if (!applies(s, n))
        {
            return 0;
        }
        int changed = 0;
        int hall = -1;
        int standing = 0;
        int last = -1;
        final List<BuildingRecord> low = new ArrayList<>();
        for (int i = 0; i < s.buildings.size(); i++)
        {
            final BuildingRecord b = s.buildings.get(i);
            if (hall < 0 && TOWN_HALL.equals(b.type))
            {
                hall = i;
            }
            if (!RESIDENCE.equals(b.type))
            {
                continue;
            }
            last = i;
            if (b.level >= RESIDENCE_LEVEL)
            {
                standing++;
            }
            else
            {
                low.add(b);
            }
        }
        low.sort((a, b) -> Integer.compare(b.level, a.level));
        for (final BuildingRecord b : low)
        {
            if (standing >= RESIDENCES)
            {
                break;
            }
            b.level = RESIDENCE_LEVEL;
            standing++;
            changed++;
        }
        int at = Math.max(hall, last) + 1;
        while (standing < RESIDENCES)
        {
            s.buildings.add(at++, new BuildingRecord(RESIDENCE, RESIDENCE_LEVEL));
            standing++;
            changed++;
        }
        final Set<String> have = new LinkedHashSet<>();
        for (final BuildingRecord b : s.buildings)
        {
            have.add(b.type);
        }
        for (final String hut : CapitalHuts.HUTS)
        {
            final String type = CapitalHuts.type(hut);
            if (!have.contains(type))
            {
                s.buildings.add(at++, new BuildingRecord(type, HUT_LEVEL));
                changed++;
            }
        }
        return changed;
    }

    /** The blueprint form of {@code hut} for a faction with {@code government}: the government's own when the packs have one. */
    public static String form(final String hut, final String government)
    {
        final List<String> forms = CapitalHuts.FORMS.get(hut);
        return government != null && forms != null && forms.contains(government) ? government : DEFAULT_FORM;
    }

    /**
     * The capital packs to try for a town built in {@code stylePack}, in order: the shipped theme of that style pack
     * ({@link GenPack#SHIPPED}), else its generated runtime pack ({@link GenPack#packName}) when registered, then the
     * fallback theme ({@link GenPack#FALLBACK_THEME}). Only packs {@code hasPack} knows.
     */
    public static List<String> packs(final String stylePack, final Predicate<String> hasPack)
    {
        final Set<String> out = new LinkedHashSet<>();
        if (stylePack != null)
        {
            final String theme = GenPack.SHIPPED.get(stylePack);
            if (theme != null)
            {
                out.add(CapitalHuts.PACKS.get(theme));
            }
            else if (GenPack.refusal(stylePack) == null)
            {
                out.add(GenPack.packName(stylePack));
            }
        }
        out.add(CapitalHuts.PACKS.get(GenPack.FALLBACK_THEME));
        final List<String> list = new ArrayList<>();
        for (final String p : out)
        {
            if (p != null && hasPack.test(p))
            {
                list.add(p);
            }
        }
        return list;
    }

    /** A blueprint to try: the pack and its served path. */
    public record Candidate(String pack, String path)
    {
    }

    /**
     * The blueprints to try for {@code hut} at {@code level}, in order: per pack of {@link #packs}, the government's form
     * ({@link #form}), then the default form.
     */
    public static List<Candidate> candidates(final String hut, final String government, final int level, final String stylePack,
                                             final Predicate<String> hasPack)
    {
        final String form = form(hut, government);
        final int l = Math.max(1, Math.min(CapitalHuts.MAX_LEVEL, level));
        final List<Candidate> out = new ArrayList<>();
        for (final String pack : packs(stylePack, hasPack))
        {
            out.add(new Candidate(pack, CapitalHuts.path(hut, form, l)));
            if (!DEFAULT_FORM.equals(form))
            {
                out.add(new Candidate(pack, CapitalHuts.path(hut, DEFAULT_FORM, l)));
            }
        }
        return out;
    }
}
