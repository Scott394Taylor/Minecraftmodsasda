package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;

import java.util.ArrayList;
import java.util.List;

/** Test factions with a government state set up the normal way (Governments.setUp). */
final class GovTestNations
{
    private GovTestNations()
    {
    }

    static Nation ai(final Content content, final String government)
    {
        final Nation n = new Nation();
        n.id = "t_" + government;
        n.name = government;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "First Ruler";
        n.leaderSeed = 11;
        n.personalities = new ArrayList<>(List.of("peaceful", "mercantile"));
        final CultureDef c = content.cultures.get(n.culture);
        Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 5L, 0, true);
        return n;
    }

    static Nation player(final Content content, final String government)
    {
        final Nation n = ai(content, government);
        n.kind = NationKind.PLAYER;
        n.gov.leaderTraits.clear();
        return n;
    }

    /** Sets the four drifting stats and Influence. */
    static void stats(final Nation n, final double stability, final double legitimacy, final double authority, final double influence)
    {
        n.gov.stability = stability;
        n.gov.legitimacy = legitimacy;
        n.gov.authority = authority;
        n.gov.influence = influence;
    }
}
