package com.aexm.colonytrade.client;

import com.aexm.colonytrade.network.ExecuteTradePayload;
import com.aexm.colonytrade.network.PartnerColony;
import com.aexm.colonytrade.network.RequestTradeDataPayload;
import com.aexm.colonytrade.network.StockEntry;
import com.aexm.colonytrade.network.TradeDataPayload;
import com.aexm.colonytrade.network.TradeResultPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.ItemIcon;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.controls.TextField;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.townhall.AbstractWindowTownHall;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The town hall's Trade page. Left page: pick a partner colony and what this colony sends.
 * Right page: what the partner sends back, then confirm. Either side may be left empty.
 */
public class WindowTradePage extends AbstractWindowTownHall implements TradeDataListener
{
    private final BuildingTownHall.View townHall;

    private final ScrollingList partnerList;
    private final ScrollingList giveList;
    private final ScrollingList recvList;
    private final TextField     giveSearch;
    private final TextField     recvSearch;
    private final TextField     giveAmount;
    private final TextField     recvAmount;

    private TradeDataPayload  data;
    private PartnerColony     partner;
    private StockEntry        give;
    private StockEntry        recv;
    private List<StockEntry>  giveShown = List.of();
    private List<StockEntry>  recvShown = List.of();

    public WindowTradePage(final BuildingTownHall.View townHall)
    {
        super(townHall, "colonytrade_layouttrade.xml");
        this.townHall = townHall;
        ClientEvents.rememberTownHall(townHall);

        partnerList = findPaneOfTypeByID("partnerlist", ScrollingList.class);
        giveList = findPaneOfTypeByID("givelist", ScrollingList.class);
        recvList = findPaneOfTypeByID("recvlist", ScrollingList.class);
        giveSearch = findPaneOfTypeByID("givesearch", TextField.class);
        recvSearch = findPaneOfTypeByID("recvsearch", TextField.class);
        giveAmount = findPaneOfTypeByID("giveamount", TextField.class);
        recvAmount = findPaneOfTypeByID("recvamount", TextField.class);

        registerButton("selectpartner", this::selectPartner);
        registerButton("pickgive", b -> pick(true, b));
        registerButton("pickrecv", b -> pick(false, b));
        registerButton("givemax", () -> setMax(true));
        registerButton("recvmax", () -> setMax(false));
        registerButton("giveclear", () -> clear(true));
        registerButton("recvclear", () -> clear(false));
        registerButton("confirmtrade", this::confirm);
        registerButton("openroutes", () -> new WindowSupplyRoutes(townHall).open());

        giveSearch.setHandler(input -> refreshItemLists());
        recvSearch.setHandler(input -> refreshItemLists());
        giveAmount.setHandler(input -> updateSummary());
        recvAmount.setHandler(input -> updateSummary());

        partnerList.setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return data == null ? 0 : data.partners().size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final PartnerColony p = data.partners().get(index);
                final boolean selected = partner != null && partner.id() == p.id() && partner.dimension().equals(p.dimension());
                final MutableComponent name = Component.literal(p.name());
                row.findPaneOfTypeByID("pname", Text.class).setText(selected ? name.withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD) : name);
                row.findPaneOfTypeByID("pinfo", Text.class).setText(describe(p));
            }
        });
        giveList.setDataProvider(itemProvider(true));
        recvList.setDataProvider(itemProvider(false));

        setStatus(Component.translatable("colonytrade.gui.loading"), false);
        updateSelection();
        PacketDistributor.sendToServer(new RequestTradeDataPayload(townHall.getColony().getID(), townHall.getColony().getDimension().location()));
    }

    @Override
    public BuildingTownHall.View getTownHall()
    {
        return townHall;
    }

    @Override
    protected String getWindowId()
    {
        return TownHallTabs.TAB_ID;
    }

    // ------------------------------------------------------------------ server data

    @Override
    public void onTradeData(final TradeDataPayload payload)
    {
        if (payload.colonyId() != townHall.getColony().getID())
        {
            return;
        }
        this.data = payload;

        // keep the selected partner if it still exists, else pick the first one that can trade
        PartnerColony keep = null;
        for (final PartnerColony p : payload.partners())
        {
            if (partner != null && p.id() == partner.id() && p.dimension().equals(partner.dimension()))
            {
                keep = p;
            }
        }
        if (keep == null)
        {
            keep = payload.partners().stream().filter(p -> p.tradeBlocked().isEmpty()).findFirst()
                .orElse(payload.partners().isEmpty() ? null : payload.partners().get(0));
        }
        partner = keep;

        give = refresh(give, payload.ownStock());
        recv = partner == null ? null : refresh(recv, partner.stock());

        if (!payload.tradeBlocked().isEmpty())
        {
            setStatus(Component.translatable(payload.tradeBlocked()), true);
        }
        else if (payload.partners().isEmpty())
        {
            setStatus(Component.translatable("colonytrade.gui.no_partners"), true);
        }
        else if (findPaneOfTypeByID("status", Text.class).getText().getString().equals(Component.translatable("colonytrade.gui.loading").getString()))
        {
            setStatus(Component.translatable("colonytrade.gui.loss", payload.lossPercent()), false);
        }

        partnerList.refreshElementPanes();
        refreshItemLists();
        updateSelection();
    }

    @Override
    public void onTradeResult(final TradeResultPayload payload)
    {
        setStatus(payload.message(), !payload.success());
        if (payload.success())
        {
            giveAmount.setText("");
            recvAmount.setText("");
        }
        updateSummary();
    }

    // ------------------------------------------------------------------ buttons

    private void selectPartner(final Button button)
    {
        final int index = partnerList.getListElementIndexByPane(button);
        if (data == null || index < 0 || index >= data.partners().size())
        {
            return;
        }
        partner = data.partners().get(index);
        recv = null;
        recvAmount.setText("");
        if (!partner.tradeBlocked().isEmpty())
        {
            setStatus(Component.translatable(partner.tradeBlocked()), true);
        }
        partnerList.refreshElementPanes();
        refreshItemLists();
        updateSelection();
    }

    private void pick(final boolean giveSide, final Button button)
    {
        final ScrollingList list = giveSide ? giveList : recvList;
        final List<StockEntry> shown = giveSide ? giveShown : recvShown;
        final int index = list.getListElementIndexByPane(button);
        if (index < 0 || index >= shown.size())
        {
            return;
        }
        final StockEntry entry = shown.get(index);
        if (giveSide)
        {
            give = entry;
            giveAmount.setText(String.valueOf(Math.min(entry.count(), entry.item().getMaxStackSize())));
        }
        else
        {
            recv = entry;
            recvAmount.setText(String.valueOf(Math.min(entry.count(), entry.item().getMaxStackSize())));
        }
        updateSelection();
    }

    private void setMax(final boolean giveSide)
    {
        final StockEntry entry = giveSide ? give : recv;
        if (entry != null)
        {
            (giveSide ? giveAmount : recvAmount).setText(String.valueOf(entry.count()));
            updateSummary();
        }
    }

    private void clear(final boolean giveSide)
    {
        if (giveSide)
        {
            give = null;
            giveAmount.setText("");
        }
        else
        {
            recv = null;
            recvAmount.setText("");
        }
        updateSelection();
    }

    private void confirm()
    {
        if (data == null || partner == null)
        {
            setStatus(Component.translatable("colonytrade.gui.no_partner_selected"), true);
            return;
        }
        final int g = give == null ? 0 : parse(giveAmount);
        final int r = recv == null ? 0 : parse(recvAmount);
        if (g <= 0 && r <= 0)
        {
            setStatus(Component.translatable("colonytrade.trade.nothing_selected"), true);
            return;
        }
        setStatus(Component.translatable("colonytrade.gui.working"), false);
        PacketDistributor.sendToServer(new ExecuteTradePayload(
            data.colonyId(), data.dimension(), partner.id(), partner.dimension(),
            g > 0 ? give.item() : ItemStack.EMPTY, Math.max(g, 0),
            r > 0 ? recv.item() : ItemStack.EMPTY, Math.max(r, 0)));
    }

    // ------------------------------------------------------------------ view helpers

    private ScrollingList.DataProvider itemProvider(final boolean giveSide)
    {
        return new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return (giveSide ? giveShown : recvShown).size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final StockEntry entry = (giveSide ? giveShown : recvShown).get(index);
                row.findPaneOfTypeByID("icon", ItemIcon.class).setItem(entry.item());
                row.findPaneOfTypeByID("name", Text.class).setText(entry.item().getHoverName().copy());
                row.findPaneOfTypeByID("count", Text.class).setText(Component.translatable("colonytrade.gui.in_stock", entry.count()));
            }
        };
    }

    private void refreshItemLists()
    {
        giveShown = filter(data == null ? List.of() : data.ownStock(), giveSearch.getText());
        recvShown = filter(partner == null || !partner.tradeBlocked().isEmpty() ? List.of() : partner.stock(), recvSearch.getText());
        giveList.refreshElementPanes();
        recvList.refreshElementPanes();
    }

    private void updateSelection()
    {
        findPaneOfTypeByID("giveicon", ItemIcon.class).setItem(give == null ? ItemStack.EMPTY : give.item());
        findPaneOfTypeByID("recvicon", ItemIcon.class).setItem(recv == null ? ItemStack.EMPTY : recv.item());
        findPaneOfTypeByID("recvheader", Text.class).setText(partner == null
            ? Component.translatable("colonytrade.gui.receive")
            : Component.translatable("colonytrade.gui.receive_from", partner.name()));
        findPaneOfTypeByID("giveheader", Text.class).setText(Component.translatable("colonytrade.gui.give_from", townHall.getColony().getName()));
        updateSummary();
    }

    private void updateSummary()
    {
        final Text summary = findPaneOfTypeByID("summary", Text.class);
        if (partner == null)
        {
            summary.setText(Component.empty());
            return;
        }
        final int g = give == null ? 0 : parse(giveAmount);
        final int r = recv == null ? 0 : parse(recvAmount);
        final Component sends = g > 0 ? Component.translatable("colonytrade.trade.amount", g, give.item().getHoverName())
            : Component.translatable("colonytrade.trade.nothing");
        final Component gets = r > 0 ? Component.translatable("colonytrade.trade.amount", r, recv.item().getHoverName())
            : Component.translatable("colonytrade.trade.nothing");
        summary.setText(Component.translatable("colonytrade.gui.summary", sends, partner.name(), gets));
    }

    private void setStatus(final Component message, final boolean error)
    {
        findPaneOfTypeByID("status", Text.class).setText(message.copy().withStyle(error ? ChatFormatting.DARK_RED : ChatFormatting.DARK_GREEN));
    }

    private static Component describe(final PartnerColony p)
    {
        if (!p.tradeBlocked().isEmpty())
        {
            return Component.translatable(p.tradeBlocked());
        }
        if (p.distance() < 0)
        {
            return Component.translatable("colonytrade.gui.other_dimension", p.dimension().toString());
        }
        return Component.translatable("colonytrade.gui.distance", p.distance(), p.stock().size());
    }

    private static StockEntry refresh(final StockEntry selected, final List<StockEntry> stock)
    {
        if (selected == null)
        {
            return null;
        }
        for (final StockEntry e : stock)
        {
            if (ItemStack.isSameItemSameComponents(e.item(), selected.item()))
            {
                return e;
            }
        }
        return null;
    }

    private static List<StockEntry> filter(final List<StockEntry> stock, final String query)
    {
        final String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty())
        {
            return stock;
        }
        final List<StockEntry> out = new ArrayList<>();
        for (final StockEntry e : stock)
        {
            if (e.item().getHoverName().getString().toLowerCase(Locale.ROOT).contains(q))
            {
                out.add(e);
            }
        }
        return out;
    }

    private static int parse(final TextField field)
    {
        try
        {
            return Integer.parseInt(field.getText().trim());
        }
        catch (final NumberFormatException e)
        {
            return 0;
        }
    }
}
