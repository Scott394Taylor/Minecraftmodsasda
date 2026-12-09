package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.GovernmentService;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Rank;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ledger Phase 3a (docs/ledger/design.md section 12): III. Government, V. War and II. Settlements. The Government pages
 * are the Town Hall's Government bookmark, asked through the same server entry and checks as that window
 * ({@link DiplomacyService#view}: a player colony of the faction where the player is a colony manager); the book picks
 * the faction's capital when the player manages it, else the first such colony. Buttons that open another page of the
 * bookmark become links to the matching Ledger page; every other button is a "gov:" action run and re-checked by the
 * Government code. War's cover lists the faction's running wars, Settlements' cover is the Faction panel's own
 * Settlements tab.
 */
public final class TownHallPages
{
    public static final String MODULE = "townhall";
    /** II. Settlements' capital page: the Faction panel's capital page (Capitals: the capital, its Core Buildings, Demolish). */
    public static final String CAPITAL = "capital";

    /** Ledger page (chapter/page) -> the Government bookmark's page id. Entity pages: appoint (seat) and confirm (government). */
    static final Map<String, String> GOV = new LinkedHashMap<>();

    static
    {
        GOV.put("government/cover", "overview");
        for (final String p : List.of("council", "traits", "institutions", "basis", "policies", "delegation", "reform", "events", "choose",
            "appoint", "confirm"))
        {
            GOV.put("government/" + p, p);
        }
        GOV.put("war/captives", "captives");
        GOV.put("settlements/outposts", "outposts");
        GOV.put("economy/treasury", "treasury");
        GOV.put("economy/markets", "markets");
    }

    private TownHallPages()
    {
    }

    public static void register()
    {
        for (final Map.Entry<String, String> e : GOV.entrySet())
        {
            final String[] k = e.getKey().split("/");
            final Chapter chapter = Chapter.byId(k[0]);
            LedgerApi.registerPage(new LedgerApi.PageDef(chapter, k[1], LinkId.COVER.equals(k[1]) ? null : LinkId.COVER, MODULE,
                c -> government(c, e.getValue())));
        }
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.WAR, LinkId.COVER, null, MODULE, TownHallPages::war));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.SETTLEMENTS, LinkId.COVER, null, MODULE,
            c -> HutPages.withLink(FactionPages.realm(c, "settlements"), null)));
        // Phase 3a part 2: the capital page, reached from the capital's row on the Settlements pages. Phase 3c part 2:
        // it ends with a link to the Buildings page of the colony the book speaks through.
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.SETTLEMENTS, CAPITAL, LinkId.COVER, MODULE,
            c -> HutPages.withLink(FactionPages.realm(c, com.aexm.colonynations.core.CoreViews.TAB), colony(c))));
    }

    // ------------------------------------------------------------------------------------------------ Government

    /** The Government bookmark's request for a page and its entity ("gov:appoint:<seat>"). */
    static String request(final String page, final String entity)
    {
        return "gov:" + page + (entity == null || entity.isEmpty() ? "" : ":" + entity);
    }

    /** The Ledger link a bookmark button opens, or null when the button is an action. */
    static String linkFor(final String action)
    {
        if (action == null || !action.startsWith("gov:"))
        {
            return null;
        }
        final String[] q = action.split(":");
        if (q.length < 2)
        {
            return null;
        }
        final String page = q[1];
        final boolean entityPage = "appoint".equals(page) || "confirm".equals(page);
        if (entityPage ? q.length != 3 : q.length != 2)
        {
            return null;
        }
        for (final Map.Entry<String, String> e : GOV.entrySet())
        {
            if (e.getValue().equals(page))
            {
                final String[] k = e.getKey().split("/");
                return FactionPages.link(Chapter.byId(k[0]), k[1], entityPage ? q[2] : "");
            }
        }
        return null;
    }

    /** The colony whose Town Hall the book speaks through: the capital if the player manages it, else the first such. */
    static IColony colony(final LedgerContext c)
    {
        final Nation own = c.own();
        if (own == null)
        {
            return null;
        }
        final List<Settlement> order = new ArrayList<>(Factions.holdings(c.state(), own));
        order.sort((a, b) -> Boolean.compare(!a.id.equals(own.capital), !b.id.equals(own.capital)));
        for (final Settlement s : order)
        {
            if (!s.playerOwned || s.colonyId < 0)
            {
                continue;
            }
            final ResourceLocation dim = ResourceLocation.tryParse(s.dimension);
            if (dim == null)
            {
                continue;
            }
            final IColony colony = IColonyManager.getInstance().getColonyByDimension(s.colonyId, ResourceKey.create(Registries.DIMENSION, dim));
            final Rank rank = colony == null ? null : colony.getPermissions().getRank(c.player());
            if (rank != null && rank.isColonyManager())
            {
                return colony;
            }
        }
        return null;
    }

    static PageSnapshot government(final LedgerContext c, final String page)
    {
        final Component chapterTitle = Component.translatable("colonynations.ledger.chapter." + c.link().chapter().id());
        final IColony colony = colony(c);
        if (colony == null)
        {
            return new PageSnapshot(chapterTitle, List.of(LedgerBlock.text(Component.translatable(c.own() == null
                ? "colonynations.ledger.realm.no_faction" : "colonynations.ledger.townhall.no_colony"))));
        }
        final String request = c.acting() && GovernmentService.isAction(c.action()) ? c.action() : request(page, c.link().entity());
        final NationsViewPayload v = c.service().diplomacy().view(c.player(), colony.getID(), colony.getDimension().location(), request);
        if (v == null)
        {
            return new PageSnapshot(chapterTitle, List.of(LedgerBlock.text(Component.translatable("colonynations.ledger.townhall.no_colony"))));
        }
        final List<LedgerBlock> out = new ArrayList<>();
        if (LinkId.COVER.equals(c.link().page()) && c.link().chapter() == Chapter.GOVERNMENT)
        {
            // The bookmark's menu, as links, on the chapter's cover.
            FactionPages.rows(out, v.left(), TownHallPages::linkFor);
        }
        FactionPages.rows(out, v.right(), TownHallPages::linkFor);
        return new PageSnapshot(v.rightTitle(), out, v.status());
    }

    // ------------------------------------------------------------------------------------------------ V. War

    /** The faction's running wars, each linking to the enemy's Diplomacy page (the War Room); captives below. */
    static PageSnapshot war(final LedgerContext c)
    {
        final Nation own = c.own();
        final List<LedgerBlock> out = new ArrayList<>();
        if (own == null)
        {
            out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.realm.no_faction")));
            return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.war"), out);
        }
        final List<War> wars = Wars.wars(c.state(), own.id);
        out.add(LedgerBlock.styled(Component.translatable(wars.isEmpty() ? "colonynations.ledger.today.peace" : "colonynations.ledger.today.wars",
            String.valueOf(wars.size())), wars.isEmpty() ? LedgerBlock.GOOD : LedgerBlock.WARN));
        for (final War w : wars)
        {
            final String enemyId = own.id.equals(w.attacker) || w.attackerAllies.contains(own.id) ? w.defender : w.attacker;
            final Nation enemy = c.state().nation(enemyId);
            final boolean known = enemy != null && FactionDirectory.mayView(c.state(), enemy, c.uuid());
            final Component name = known ? DiplomacyService.name(enemy) : Component.translatable("colonynations.panel.unknown_faction");
            final Component text = Component.translatable("colonynations.ledger.war.row", name,
                Component.translatable("colonynations.war_goal." + w.goal), String.valueOf(Math.max(0, c.day() - w.startDay)),
                String.format(java.util.Locale.ROOT, "%+.1f", w.scoreFor(own.id)));
            final String link = known ? FactionPages.link(Chapter.DIPLOMACY, "talks", enemy.id) : null;
            out.add(link == null ? LedgerBlock.text(text) : LedgerBlock.link(text, link));
        }
        out.add(LedgerBlock.link(Component.translatable("colonynations.gov.title.captives"), new LinkId(Chapter.WAR, "captives", "").toString()));
        // spec 10 Phase 7 part 3 (overhaul design 11.4, 12.4): siege camps and capture choices.
        // Wrapped (Ledger's ask): a failure there must not break the War cover.
        try
        {
            com.aexm.colonynations.overhaul.ledger.SiegePage.coverLines(c, out);
        }
        catch (final RuntimeException e)
        {
            com.aexm.colonynations.ColonyNations.LOGGER.warn("[colonynations] ledger: siege cover lines skipped: {}", e.toString());
        }
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.war.room"), LedgerBlock.MUTED));
        return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.war"), out);
    }
}
