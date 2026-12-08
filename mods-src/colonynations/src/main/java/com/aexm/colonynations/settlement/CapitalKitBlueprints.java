package com.aexm.colonynations.settlement;

import com.aexm.colonynations.capital.CapitalKit;
import com.aexm.colonynations.nation.Nation;
import com.ldtteam.structurize.storage.StructurePacks;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The blueprint of a capital hut in an AI capital (Capitals design 15.25): the first of {@link CapitalKit#candidates}
 * that loads, read with Structurize's {@code StructurePacks#getBlueprintFuture(String, String, boolean,
 * HolderLookup.Provider)} as {@code Materializer.templeBlueprint} does. Completes with null when none loads, so the record
 * waits like any other unresolved building.
 */
final class CapitalKitBlueprints
{
    private CapitalKitBlueprints()
    {
    }

    static CompletableFuture<Materializer.Resolved> future(final Nation nation, final String stylePack, final String hut, final int lvl,
                                                          final ServerLevel level)
    {
        final List<CapitalKit.Candidate> candidates = CapitalKit.candidates(hut, nation == null ? null : nation.government, lvl, stylePack,
            StructurePacks::hasPack);
        return next(candidates, 0, level);
    }

    private static CompletableFuture<Materializer.Resolved> next(final List<CapitalKit.Candidate> candidates, final int i, final ServerLevel level)
    {
        if (i >= candidates.size())
        {
            return CompletableFuture.completedFuture(null);
        }
        final CapitalKit.Candidate c = candidates.get(i);
        return StructurePacks.getBlueprintFuture(c.pack(), c.path(), true, level.registryAccess())
            .handle((bp, err) -> err == null && bp != null ? new Materializer.Resolved(c.pack(), c.path(), bp) : null)
            .thenCompose(r -> r != null ? CompletableFuture.completedFuture(r) : next(candidates, i + 1, level));
    }
}
