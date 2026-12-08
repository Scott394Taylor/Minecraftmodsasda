package com.aexm.colonynations.overhaul.ledger;

import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.overhaul.border.BorderMap;
import com.aexm.colonynations.overhaul.border.BorderRecord;
import com.aexm.colonynations.overhaul.border.Culture;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.server.BorderService;
import com.aexm.colonynations.overhaul.server.RegionService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The Realm Ledger's settlement page, {@code settlements/settlement[/<settlement id>]} (spec 10 design 16; spec 09's
 * registry), Phase 2 part 3: a settlement's region and culture border, and buying the chunk the reader stands in
 * (design 2.3). Without an entity it lists the reader's settlements and offers the chunk they stand in to the settlement
 * next to it. Only the reader's own faction's settlements are shown (spec 09 S09-1: nothing of another faction).
 * The action {@code buy:<chunkX>:<chunkZ>} is checked again on the server ({@link BorderService#buy}).
 */
public final class SettlementPage
{
    public static final String PAGE = "settlement";
    private static final String MODULE = "overhaul";
    private static final String BUY = "buy:";
    /** Phase 4 (design 7.1): issue or revoke a decree in the page's settlement's province. */
    private static final String DECREE_ISSUE = "decree_issue:";
    private static final String DECREE_REVOKE = "decree_revoke:";
    private static final String KEY = "colonynations.overhaul.ledger.";

    private SettlementPage()
    {
    }

    /** Registers the page (mod construction, after the Ledger's own pages). */
    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.SETTLEMENTS, PAGE, LinkId.COVER, MODULE, SettlementPage::build));
    }

    /** The link of one settlement's page. */
    public static String link(final String settlementId)
    {
        return new LinkId(Chapter.SETTLEMENTS, PAGE, settlementId).toString();
    }

    static PageSnapshot build(final LedgerContext c)
    {
        final WorldState state = c.state();
        final Nation own = c.own();
        final List<LedgerBlock> out = new ArrayList<>();
        if (own == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "no_faction"), LedgerBlock.MUTED));
            return new PageSnapshot(Component.translatable(KEY + "title"), out);
        }
        final String dim = c.player() == null ? "" : c.player().level().dimension().location().toString();
        final int cx = c.player() == null ? 0 : c.player().blockPosition().getX() >> 4;
        final int cz = c.player() == null ? 0 : c.player().blockPosition().getZ() >> 4;
        final String entity = c.link() == null ? "" : c.link().entity();
        final Settlement st = entity.isEmpty() ? null : state.settlement(entity);
        if (!entity.isEmpty() && (st == null || st.state == SettlementState.RUIN || !own.id.equals(st.nation)))
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "not_yours"), LedgerBlock.MUTED));
            return new PageSnapshot(Component.translatable(KEY + "title"), out);
        }
        Component status = Component.empty();
        if (c.acting() && c.action().startsWith(BUY) && c.player() != null)
        {
            final int[] at = chunk(c.action());
            if (at != null)
            {
                final String buyer = st != null ? st.id : BorderService.buyerFor(state, own, dim, at[0], at[1]);
                status = BorderService.buy(c.service(), c.player(), own, buyer, dim, at[0], at[1]);
            }
        }
        if (st == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "yours"), LedgerBlock.HEADER));
            final List<Settlement> mine = new ArrayList<>();
            for (final Settlement s : state.settlements.values())
            {
                if (own.id.equals(s.nation) && s.state != SettlementState.RUIN)
                {
                    mine.add(s);
                }
            }
            mine.sort(Comparator.comparing((Settlement s) -> s.name == null ? "" : s.name).thenComparing(s -> s.id));
            for (final Settlement s : mine)
            {
                final BorderMap map = BorderService.map(s.dimension);
                final BorderRecord r = map == null ? null : map.record(s.id);
                out.add(LedgerBlock.link(r == null ? Component.literal(s.name)
                    : Component.translatable(KEY + "row", s.name, String.valueOf(r.size())), link(s.id)));
            }
            if (mine.isEmpty())
            {
                out.add(LedgerBlock.styled(Component.translatable(KEY + "none"), LedgerBlock.MUTED));
            }
            here(c, out, own, BorderService.buyerFor(state, own, dim, cx, cz), dim, cx, cz);
            return new PageSnapshot(Component.translatable(KEY + "title"), out, status);
        }
        if (c.acting() && c.player() != null && (c.action().startsWith(DECREE_ISSUE) || c.action().startsWith(DECREE_REVOKE)))
        {
            status = decreeAction(c, state, own, st);
        }
        out.add(LedgerBlock.styled(Component.literal(st.name), LedgerBlock.HEADER));
        final RegionStore store = RegionService.store(st.dimension);
        final RegionRecord region = store == null ? null : store.regionAt(st.x >> 4, st.z >> 4);
        out.add(LedgerBlock.text(region == null ? Component.translatable(KEY + "region_none")
            : Component.translatable(KEY + "region", region.name == null ? region.id : region.name)));
        // Phase 3 part 1 (design 3.3): the site tier and its hut cap.
        final com.aexm.colonynations.overhaul.tier.SiteTiers.Tier tier = com.aexm.colonynations.overhaul.tier.SiteTiers.of(state, st, store);
        if (tier != null)
        {
            final int cap = com.aexm.colonynations.overhaul.tier.SiteTiers.cap(c.service().content(), state, st, tier,
                com.aexm.colonynations.overhaul.tier.SiteTiers.settings);
            final Component name = Component.translatable("colonynations.overhaul.tier." + tier.id());
            final int huts = com.aexm.colonynations.overhaul.server.TierCapService.huts(st);
            out.add(LedgerBlock.text(tier == com.aexm.colonynations.overhaul.tier.SiteTiers.Tier.OUTPOST
                ? Component.translatable(KEY + "tier_outpost", name)
                : cap >= 0 ? Component.translatable(KEY + "tier_cap", name, String.valueOf(huts), String.valueOf(cap))
                : Component.translatable(KEY + "tier", name, String.valueOf(huts))));
        }
        // Phase 3 part 5 (design 3.4): an AI capital's wall.
        final Component wall = wallLine(c.service().content(), state, st);
        if (wall != null)
        {
            out.add(LedgerBlock.text(wall));
        }
        // Phase 3 part 2 (design 4.3): Allegiance, a Free City, a rebellion.
        if (com.aexm.colonynations.overhaul.order.Allegiance.settings.enabled() && com.aexm.colonynations.overhaul.order.OrderDay.counts(state, st))
        {
            final com.aexm.colonynations.overhaul.order.OrderRecord ar = state.overhaul.orders.get(st.id);
            final double a = ar == null ? com.aexm.colonynations.overhaul.order.Allegiance.START : ar.allegiance;
            out.add(LedgerBlock.text(ar == null || ar.target < 0
                ? Component.translatable(KEY + "allegiance_new", String.format(java.util.Locale.ROOT, "%.0f", a))
                : Component.translatable(KEY + "allegiance", String.format(java.util.Locale.ROOT, "%.0f", a),
                    String.format(java.util.Locale.ROOT, "%.0f", ar.target))));
            // Phase 3 part 3 (design 5.3): Public Order and the output it leaves.
            if (ar != null && ar.target >= 0 && com.aexm.colonynations.overhaul.order.PublicOrder.settings.enabled())
            {
                out.add(LedgerBlock.text(Component.translatable(KEY + "order", String.format(java.util.Locale.ROOT, "%.0f", ar.order),
                    String.format(java.util.Locale.ROOT, "%.0f", ar.orderTarget), String.format(java.util.Locale.ROOT, "%.0f", ar.po),
                    String.format(java.util.Locale.ROOT, "%.2f", com.aexm.colonynations.overhaul.order.PublicOrder.outputFactor(state, st)))));
            }
            // Phase 3 part 4 (design 6.2): the governor whose rule reaches it.
            if (com.aexm.colonynations.overhaul.order.Governors.settings.enabled())
            {
                final com.aexm.colonynations.overhaul.order.GovernorRecord g = com.aexm.colonynations.overhaul.order.Governors.of(state, st);
                out.add(g == null ? LedgerBlock.styled(Component.translatable(KEY + "governor_none"), LedgerBlock.MUTED)
                    : LedgerBlock.text(Component.translatable(KEY + "governor", g.name,
                        com.aexm.colonynations.overhaul.server.OrderService.office(c.service().content(), state.nation(g.faction)),
                        Component.translatable("colonynations.overhaul.governor.spec." + g.spec),
                        com.aexm.colonynations.overhaul.server.OrderService.targetName(state, g.target))));
            }
            // Phase 4 (design 7.1): the Provincial Decrees of its province.
            if (com.aexm.colonynations.overhaul.decree.Decrees.settings.enabled() && ar != null && ar.province != null)
            {
                decreeLines(c, state, st, ar.province, out,
                    c.player() != null && com.aexm.colonynations.overhaul.order.Governors.mayAppoint(own, c.player().getStringUUID()));
            }
            final com.aexm.colonynations.overhaul.order.MinorRecord minor = state.overhaul.minors.get(st.nation);
            if (minor != null)
            {
                // Phase 6 (design 9.5): a minor faction placed at world generation is no Free City.
                out.add(LedgerBlock.text(Component.translatable(KEY + (com.aexm.colonynations.overhaul.order.MinorRecord.WORLD.equals(minor.origin)
                    ? "minor_world" : "free_city"), String.valueOf(minor.formedDay))));
            }
            if (ar != null && ar.rebelUntil > com.aexm.colonynations.overhaul.OverhaulClock.day())
            {
                out.add(LedgerBlock.text(Component.translatable(KEY + "rebel", String.valueOf(ar.rebelUntil))));
            }
        }
        final BorderMap map = BorderService.map(st.dimension);
        final BorderRecord r = map == null ? null : map.record(st.id);
        if (r == null)
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "no_border"), LedgerBlock.MUTED));
        }
        else
        {
            final Culture.Params p = com.aexm.colonynations.data.RegionGenDef.culture(c.service().content().regionGen.values());
            out.add(LedgerBlock.text(Component.translatable(KEY + "border", String.valueOf(r.inside().size()), String.valueOf(r.outside().size()))));
            out.add(LedgerBlock.text(Component.translatable(KEY + "culture", n2(r.lastCulture), n2(r.points), n2(Culture.threshold(p, r.acquired)),
                String.valueOf(r.acquired), String.valueOf(r.bought))));
            if (r.surplus > 0)
            {
                out.add(LedgerBlock.text(Component.translatable(KEY + "surplus", n2(r.surplus))));
            }
        }
        if (dim.equals(st.dimension))
        {
            here(c, out, own, st.id, dim, cx, cz);
        }
        else
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "elsewhere"), LedgerBlock.MUTED));
        }
        return new PageSnapshot(Component.literal(st.name), out, status);
    }

    /** The chunk the reader stands in: who holds it, or its price for {@code buyer} with a Buy button, or why not. */
    private static void here(final LedgerContext c, final List<LedgerBlock> out, final Nation own, final String buyer, final String dim,
                             final int cx, final int cz)
    {
        out.add(LedgerBlock.styled(Component.translatable(KEY + "here", String.valueOf(cx), String.valueOf(cz)), LedgerBlock.HEADER));
        final BorderMap map = BorderService.map(dim);
        final String holder = map == null ? null : map.settlementAt(cx, cz);
        if (holder != null)
        {
            final BorderRecord hr = map.record(holder);
            final Settlement hs = c.state().settlement(holder);
            final boolean mine = hr != null && own.id.equals(hr.faction);
            out.add(LedgerBlock.text(mine && hs != null ? Component.translatable(KEY + "held_own", hs.name)
                : Component.translatable(KEY + "held_other")));
            return;
        }
        if (buyer == null)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.overhaul.buy.no.not_yours", String.valueOf(cx), String.valueOf(cz)),
                LedgerBlock.MUTED));
            return;
        }
        final BorderService.Quote q = BorderService.quote(c.service(), own, buyer, dim, cx, cz);
        if (!q.ok())
        {
            out.add(LedgerBlock.styled(BorderService.refusal(q, cx, cz), LedgerBlock.MUTED));
            return;
        }
        final Settlement b = c.state().settlement(buyer);
        final Component line = Component.translatable(KEY + "price", b == null ? buyer : b.name, String.valueOf(q.price()));
        if (c.player() != null && Outposts.mayCharter(own, c.player().getStringUUID()))
        {
            out.add(LedgerBlock.action(line, BUY + cx + ":" + cz, Component.translatable(KEY + "buy")));
        }
        else
        {
            out.add(LedgerBlock.text(line));
            out.add(LedgerBlock.styled(Component.translatable("colonynations.overhaul.buy.rank"), LedgerBlock.MUTED));
        }
    }

    /** Chunk x and z of a {@code buy:<x>:<z>} action, or null. */
    static int[] chunk(final String action)
    {
        final String[] parts = action.substring(BUY.length()).split(":");
        if (parts.length != 2)
        {
            return null;
        }
        try
        {
            return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }

    private static String n2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }
    /**
     * Phase 3 part 5 (design 3.4): the wall line of a settlement with a capital wall record, or null: being raised (level,
     * pieces of that level standing, rating), standing (level, rating), or planned with nothing built. Also used by
     * {@code /colonynations overhaul tier}.
     */
    public static Component wallLine(final com.aexm.colonynations.data.Content content, final WorldState state, final Settlement st)
    {
        final com.aexm.colonynations.overhaul.tier.CapitalWallRecord r = state.overhaul == null ? null : state.overhaul.walls.get(st.id);
        if (r == null || r.wall == null)
        {
            return null;
        }
        final Nation n = st.nation == null ? null : state.nation(st.nation);
        final com.aexm.colonynations.data.WallStyleDef style = com.aexm.colonynations.overhaul.tier.CapitalWalls.style(content, n, r);
        final int level = com.aexm.colonynations.outpost.wall.WallBuild.level(r.wall);
        final String rating = String.format(Locale.ROOT, "%.2f", r.defense);
        if (r.target > level)
        {
            final int[] p = com.aexm.colonynations.overhaul.tier.CapitalWalls.pieces(r.wall, r.target);
            return Component.translatable("colonynations.overhaul.wall.raising",
                Component.translatable(com.aexm.colonynations.data.WallStyleDef.levelKey(style, r.target)), String.valueOf(p[1]),
                String.valueOf(p[0]), rating);
        }
        if (level > 0)
        {
            return Component.translatable("colonynations.overhaul.wall.standing",
                Component.translatable(com.aexm.colonynations.data.WallStyleDef.levelKey(style, level)), rating);
        }
        return Component.translatable("colonynations.overhaul.wall.planned", String.valueOf(r.wall.loop.size()));
    }

    /** Design 7.1: slots and the decrees in force in the province of key {@code province}, or why none may be issued. */
    private static void decreeLines(final LedgerContext c, final com.aexm.colonynations.persist.WorldState state, final Settlement st,
                                    final String province, final List<LedgerBlock> out, final boolean may)
    {
        final com.aexm.colonynations.nation.Nation n = state.nation(st.nation);
        final List<com.aexm.colonynations.overhaul.decree.DecreeRecord> in = com.aexm.colonynations.overhaul.decree.Decrees.in(state, province);
        final boolean whole = n != null && com.aexm.colonynations.overhaul.decree.Decrees.whole(
            com.aexm.colonynations.overhaul.server.OrderService.owners(c.service()), province, n.id);
        if (!whole && in.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable(KEY + "decrees_locked"), LedgerBlock.MUTED));
            return;
        }
        out.add(LedgerBlock.text(Component.translatable(KEY + "decrees", String.valueOf(in.size()),
            String.valueOf(com.aexm.colonynations.overhaul.decree.Decrees.slots(n)))));
        for (final com.aexm.colonynations.overhaul.decree.DecreeRecord d : in)
        {
            final com.aexm.colonynations.data.DecreeDef def = c.service().content().decrees.get(d.decree);
            out.add(LedgerBlock.text(Component.translatable(KEY + "decree_row",
                Component.translatable("colonynations.overhaul.decree.name." + d.decree), String.valueOf(d.issued),
                d.until >= 0 ? Component.translatable(KEY + "decree_until", String.valueOf(d.until)) : Component.empty(),
                com.aexm.colonynations.overhaul.server.OrderService.decreeTerms(d.terms, def == null ? null : def.target),
                def == null ? Component.literal("?") : com.aexm.colonynations.overhaul.server.OrderService.decreeUpkeep(def))));
            if (may)
            {
                out.add(LedgerBlock.action(Component.translatable("colonynations.overhaul.decree.name." + d.decree), DECREE_REVOKE + d.decree,
                    Component.translatable(KEY + "decree_revoke")));
            }
        }
        if (!may || !whole)
        {
            return;
        }
        final long day = Math.max(0, com.aexm.colonynations.overhaul.OverhaulClock.day());
        final com.aexm.colonynations.overhaul.decree.Decrees.Owners owners = com.aexm.colonynations.overhaul.server.OrderService.owners(c.service());
        for (final com.aexm.colonynations.data.DecreeDef def : c.service().content().decrees.values())
        {
            if (com.aexm.colonynations.overhaul.decree.Decrees.check(state, c.service().content(), owners, n, province, def.id, day)
                == com.aexm.colonynations.overhaul.decree.Decrees.Verdict.OK)
            {
                out.add(LedgerBlock.action(Component.translatable(KEY + "decree_offer",
                    Component.translatable("colonynations.overhaul.decree.name." + def.id),
                    com.aexm.colonynations.overhaul.server.OrderService.decreeTerms(def.terms(), def.target),
                    com.aexm.colonynations.overhaul.server.OrderService.decreeUpkeep(def)), DECREE_ISSUE + def.id,
                    Component.translatable(KEY + "decree_issue")));
            }
        }
    }

    /** Runs a decree button (design 7.1), re-checked here: the Sovereign or a Lord, then the decree's own rules. */
    private static Component decreeAction(final LedgerContext c, final WorldState state, final Nation own, final Settlement st)
    {
        final String action = c.action();
        if (!com.aexm.colonynations.overhaul.decree.Decrees.settings.enabled())
        {
            return Component.translatable("colonynations.command.overhaul.decree_off");
        }
        if (!com.aexm.colonynations.overhaul.order.Governors.mayAppoint(own, c.player().getStringUUID()))
        {
            return Component.translatable("colonynations.command.overhaul.decree_not_yours");
        }
        final com.aexm.colonynations.overhaul.order.OrderRecord rec = state.overhaul.orders.get(st.id);
        final String province = rec == null ? null : rec.province;
        final boolean issue = action.startsWith(DECREE_ISSUE);
        final String id = action.substring((issue ? DECREE_ISSUE : DECREE_REVOKE).length());
        final long day = Math.max(0, com.aexm.colonynations.overhaul.OverhaulClock.day());
        final Component decree = Component.translatable("colonynations.overhaul.decree.name." + id);
        final Component name = province == null ? Component.literal(st.name)
            : com.aexm.colonynations.overhaul.server.OrderService.targetName(state, com.aexm.colonynations.overhaul.order.Governors.PROVINCE + province);
        if (issue)
        {
            final com.aexm.colonynations.overhaul.decree.Decrees.Issued is = com.aexm.colonynations.overhaul.decree.Decrees.issue(state,
                c.service().content(), com.aexm.colonynations.overhaul.server.OrderService.owners(c.service()), own, province, id, day);
            if (is.verdict() != com.aexm.colonynations.overhaul.decree.Decrees.Verdict.OK)
            {
                return Component.translatable("colonynations.command.overhaul.decree_no", Component.translatable(is.verdict().key()));
            }
            c.service().markDirty();
            com.aexm.colonynations.overhaul.server.OrderService.decreeNews(c.service(),
                new com.aexm.colonynations.overhaul.decree.Decrees.News(is.decree(), null, is.dismissed()));
            return Component.translatable("colonynations.command.overhaul.decree_ok", decree, name,
                com.aexm.colonynations.overhaul.server.OrderService.decreeUpkeep(c.service().content().decrees.get(id)));
        }
        if (province == null || com.aexm.colonynations.overhaul.decree.Decrees.revoke(state, own, province, id, day) == null)
        {
            return Component.translatable("colonynations.command.overhaul.decree_none_here", decree, name);
        }
        c.service().markDirty();
        return Component.translatable("colonynations.command.overhaul.decree_revoked", decree, name);
    }
}
