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
            final com.aexm.colonynations.overhaul.order.MinorRecord minor = state.overhaul.minors.get(st.nation);
            if (minor != null)
            {
                out.add(LedgerBlock.text(Component.translatable(KEY + "free_city", String.valueOf(minor.formedDay))));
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
}
