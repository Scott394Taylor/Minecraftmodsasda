package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.HutAction;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ledger Phase 3c part 2 (docs/ledger/design.md section 15, D-L2, D-L33): II. Settlements' Buildings page. Without an
 * entity it lists the faction's own colonies where the player has MineColonies' {@code ACCESS_HUTS}; with one
 * ({@code <colony id>:<dimension>}) it lists that colony's buildings with level and position, each with the book's hut
 * button ({@link HutAction}). The client turns the button into "Open" within 15 blocks of the hut, else "Locate"
 * (MineColonies drops a building window's actions from farther away, D-L2). The hut windows themselves stay
 * MineColonies' own (spec 09: "Hut windows stay native").
 */
public final class HutPages
{
    public static final String MODULE = "huts";
    public static final String PAGE = "buildings";
    /** Rows of buildings shown at most (the page holds at most 256 blocks). */
    static final int MAX_BUILDINGS = 200;

    private HutPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.SETTLEMENTS, PAGE, LinkId.COVER, MODULE, HutPages::page));
    }

    /** The entity of a colony's Buildings page. */
    public static String entity(final int colonyId, final String dimension)
    {
        return colonyId + ":" + dimension;
    }

    /** The link to the Buildings page (of one colony when {@code colony} is not null), or null when not registered. */
    public static String link(final IColony colony)
    {
        if (LedgerApi.page(new LinkId(Chapter.SETTLEMENTS, PAGE, "")) == null)
        {
            return null;
        }
        return FactionPages.link(Chapter.SETTLEMENTS, PAGE, colony == null ? "" : entity(colony.getID(), colony.getDimension().location().toString()));
    }

    /**
     * {@code page} with a last line linking to the Buildings page (of {@code colony}, or the list of colonies when null),
     * while this module's page is registered.
     */
    static PageSnapshot withLink(final PageSnapshot page, final IColony colony)
    {
        final String link = link(colony);
        if (link == null || page.blocks().size() >= PageSnapshot.MAX_BLOCKS)
        {
            return page;
        }
        final List<LedgerBlock> blocks = new ArrayList<>(page.blocks());
        blocks.add(LedgerBlock.link(colony == null ? Component.translatable("colonynations.ledger.huts.open_list")
            : Component.translatable("colonynations.ledger.huts.open_colony", colony.getName()), link));
        return new PageSnapshot(page.title(), blocks, page.status());
    }

    static PageSnapshot page(final LedgerContext c)
    {
        final Component title = Component.translatable("colonynations.ledger.huts.title");
        final String entity = c.link().entity();
        if (entity.isEmpty())
        {
            return new PageSnapshot(title, colonies(c));
        }
        final IColony colony = colony(entity);
        if (colony == null || !colony.getPermissions().hasPermission(c.player(), Action.ACCESS_HUTS))
        {
            // The same answer for a colony that does not exist and one the player may not enter: nothing is told.
            return new PageSnapshot(title, List.of(LedgerBlock.text(Component.translatable("colonynations.ledger.huts.no_access"))));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.huts.title_of", colony.getName()), buildings(colony));
    }

    /** The faction's own colonies the player may enter, as links. */
    static List<LedgerBlock> colonies(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.huts.intro", HutAction.RANGE)));
        final Nation own = c.own();
        int listed = 0;
        if (own != null)
        {
            for (final Settlement s : Factions.holdings(c.state(), own))
            {
                if (!s.playerOwned || s.colonyId < 0)
                {
                    continue;
                }
                final IColony colony = colony(entity(s.colonyId, s.dimension));
                if (colony == null || !colony.getPermissions().hasPermission(c.player(), Action.ACCESS_HUTS))
                {
                    continue;
                }
                final String link = FactionPages.link(Chapter.SETTLEMENTS, PAGE, entity(s.colonyId, s.dimension));
                final Component text = Component.translatable("colonynations.ledger.huts.colony", colony.getName(),
                    colony.getServerBuildingManager().getBuildings().size());
                out.add(link == null ? LedgerBlock.text(text) : LedgerBlock.link(text, link));
                listed++;
            }
        }
        if (listed == 0)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.huts.none"), LedgerBlock.MUTED));
        }
        return out;
    }

    /** One colony's buildings, sorted by name then position, each with the hut button. */
    static List<LedgerBlock> buildings(final IColony colony)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        final String dim = colony.getDimension().location().toString();
        final List<IBuilding> list = new ArrayList<>(colony.getServerBuildingManager().getBuildings().values());
        list.sort(Comparator.comparing((IBuilding b) -> b.getBuildingType().getTranslationKey()).thenComparing(IBuilding::getPosition));
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.huts.count", list.size())));
        int shown = 0;
        for (final IBuilding b : list)
        {
            if (shown >= MAX_BUILDINGS)
            {
                out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.huts.more", list.size() - shown), LedgerBlock.MUTED));
                break;
            }
            final BlockPos p = b.getPosition();
            final Component text = Component.translatable("colonynations.ledger.huts.row", name(b), b.getBuildingLevel(), p.getX(), p.getY(), p.getZ());
            out.add(LedgerBlock.action(text, new HutAction(colony.getID(), p.getX(), p.getY(), p.getZ(), dim).encode(),
                Component.translatable("colonynations.ledger.huts.button")));
            shown++;
        }
        return out;
    }

    /** A building's name: its custom name, else its type's (MineColonies' IBuilding#getBuildingDisplayName rule). */
    static Component name(final IBuilding b)
    {
        final String custom = b.getCustomName();
        return custom == null || custom.isEmpty() ? Component.translatable(b.getBuildingType().getTranslationKey()) : Component.literal(custom);
    }

    /** The colony an entity names ({@code <colony id>:<dimension>}), or null. */
    static IColony colony(final String entity)
    {
        final int cut = entity.indexOf(':');
        if (cut <= 0)
        {
            return null;
        }
        final ResourceLocation dim = ResourceLocation.tryParse(entity.substring(cut + 1));
        if (dim == null)
        {
            return null;
        }
        try
        {
            return IColonyManager.getInstance().getColonyByDimension(Integer.parseInt(entity.substring(0, cut)), ResourceKey.create(Registries.DIMENSION, dim));
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }
}
