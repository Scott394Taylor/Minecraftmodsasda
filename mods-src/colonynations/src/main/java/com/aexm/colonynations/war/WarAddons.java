package com.aexm.colonynations.war;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * War addons Colony Nations knows about (spec 01: "Detect it; when present, let it own player-vs-player war and
 * taxation"; risk R-G6). Detection only: Colony Nations' own wars are AI against AI in Phase 4, and player wars stay
 * off while one of these is loaded (Phase 5).
 * <ul>
 *   <li>War 'N Taxes (CurseForge project 1129258, NeoForge 1.21.1 builds exist): mod id {@value #WAR_N_TAXES}, read
 *       from {@code META-INF/neoforge.mods.toml} of file 8532793 (WarNTaxes-NeoForge-5.0.3) by the CI step "War 'N
 *       Taxes mod id" (PR 36, run 47659708905), which fails if the jar says otherwise.</li>
 *   <li>Fyrd 'N Fealty (a rework of War 'N Taxes by another author): no download or mod id could be confirmed
 *       (UNVERIFIED). Server owners can name further mod ids in config {@code government.war.addonModIds}.</li>
 * </ul>
 */
public final class WarAddons
{
    public static final String WAR_N_TAXES = "minecolonytax";

    private WarAddons()
    {
    }

    /** The known and configured war addon mod ids that are loaded. */
    public static List<String> loaded(final Predicate<String> modLoaded, final List<String> extra)
    {
        final List<String> out = new ArrayList<>();
        final List<String> ids = new ArrayList<>(List.of(WAR_N_TAXES));
        if (extra != null)
        {
            ids.addAll(extra);
        }
        for (final String id : ids)
        {
            if (id != null && !id.isBlank() && !out.contains(id) && modLoaded.test(id))
            {
                out.add(id);
            }
        }
        return out;
    }
}
