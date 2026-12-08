package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.TerritoryAdjacency;
import com.aexm.colonynations.core.TerritoryService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ledger Phase 3b (docs/ledger/design.md section 13): VI. Territory's cover. The faction's own land per dimension (chunks
 * of the Territory map), its neighbours with the pair's border counts (Territory Phase 4 adjacency), and the button
 * that opens the schematic territory map (a client action, D-L25). Discovery as the map layer (Territory D-T8): a
 * neighbour is named, linked and counted only when the player or their faction has met it; borders with factions not
 * met are only counted together, as the map shows unmet land without a name.
 */
public final class TerritoryPages
{
    public static final String MODULE = "territory";
    /** Xaero's World Map mod id (as in this mod's neoforge.mods.toml). */
    static final String XAERO_WORLD_MAP = "xaeroworldmap";

    private TerritoryPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.TERRITORY, LinkId.COVER, null, MODULE, TerritoryPages::cover));
    }

    static PageSnapshot cover(final LedgerContext c)
    {
        final Component title = Component.translatable("colonynations.ledger.chapter.territory");
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(new LedgerBlock(Component.translatable("colonynations.ledger.territory.map", Component.keybind("key.colonynations.territory_map")), LedgerBlock.PLAIN, LedgerBlock.TERRITORY_MAP, "",
            Component.translatable("colonynations.ledger.button.open")));
        if (net.neoforged.fml.ModList.get() != null && net.neoforged.fml.ModList.get().isLoaded(XAERO_WORLD_MAP))
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.territory.xaero"), LedgerBlock.MUTED));
        }
        final Nation own = c.own();
        if (own == null)
        {
            out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.realm.no_faction")));
            return new PageSnapshot(title, out);
        }
        final TerritoryService territory = c.service().territory();
        if (!NationsConfig.territory() || territory == null)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.territory.off"), LedgerBlock.MUTED));
            return new PageSnapshot(title, out);
        }
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.territory.own", DiplomacyService.name(own)), LedgerBlock.HEADER));
        int total = 0;
        for (final Map.Entry<String, TerritoryService.Dim> e : territory.dims().entrySet())
        {
            final TerritoryService.Dim d = e.getValue();
            final int n = d == null || d.engine == null || d.engine.map == null ? 0 : d.engine.map.chunksOf(own.id).size();
            if (n > 0)
            {
                total += n;
                out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.territory.dimension", Component.literal(e.getKey()),
                    String.valueOf(n))));
            }
        }
        if (total == 0)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.territory.none"), LedgerBlock.MUTED));
        }
        neighbours(c, own, territory, out);
        return new PageSnapshot(title, out);
    }

    /** The faction's neighbours: met ones by name with the pair's counts and a link, the rest counted together. */
    static void neighbours(final LedgerContext c, final Nation own, final TerritoryService territory, final List<LedgerBlock> out)
    {
        final Map<String, TerritoryAdjacency.View> all = territory.adjacency() == null ? Map.of() : territory.adjacency().neighbours(own.id);
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.territory.neighbours", String.valueOf(all.size())), LedgerBlock.HEADER));
        int unmet = 0;
        for (final Map.Entry<String, TerritoryAdjacency.View> e : all.entrySet())
        {
            final Nation other = c.state().nation(e.getKey());
            if (other == null || other.ended() || FactionDirectory.insight(c.state(), other, c.uuid()) < Diplomacy.MET)
            {
                unmet++;
                continue;
            }
            final TerritoryAdjacency.View v = e.getValue();
            final Component text = Component.translatable("colonynations.ledger.territory.neighbour", DiplomacyService.name(other),
                String.valueOf(v.counts().border()), String.valueOf(v.counts().aContested()), String.valueOf(v.counts().bContested()),
                String.format(Locale.ROOT, "%.1f", v.crossingsPerDay()), String.format(Locale.ROOT, "%.2f", v.proximity()));
            final String link = FactionPages.link(Chapter.DIPLOMACY, "faction", other.id);
            out.add(link == null ? LedgerBlock.text(text) : LedgerBlock.link(text, link));
        }
        if (unmet > 0)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.territory.unmet", String.valueOf(unmet)), LedgerBlock.MUTED));
        }
        if (all.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.territory.alone"), LedgerBlock.MUTED));
        }
    }
}
