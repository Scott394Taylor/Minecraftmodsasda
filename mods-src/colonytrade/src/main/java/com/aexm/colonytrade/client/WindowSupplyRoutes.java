package com.aexm.colonytrade.client;

import com.aexm.colonytrade.network.CaravanInfo;
import com.aexm.colonytrade.network.PartnerColony;
import com.aexm.colonytrade.network.RequestTradeDataPayload;
import com.aexm.colonytrade.network.SetSupplyRoutePayload;
import com.aexm.colonytrade.network.TradeDataPayload;
import com.aexm.colonytrade.network.TradeResultPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.townhall.AbstractWindowTownHall;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;

/**
 * Supply Routes page: choose which of your colonies keep this one supplied, and see caravans on the road.
 */
public class WindowSupplyRoutes extends AbstractWindowTownHall implements TradeDataListener
{
    /** Same bits as SupplyCategory (kept client-side so this class doesn't load server code). */
    private static final int MATERIALS = 1;
    private static final int GEAR      = 2;
    private static final int FOOD      = 4;

    private final BuildingTownHall.View townHall;
    private final ScrollingList          routeList;
    private final ScrollingList          caravanList;

    private TradeDataPayload data;
    private int              refreshTimer;

    public WindowSupplyRoutes(final BuildingTownHall.View townHall)
    {
        super(townHall, "colonytrade_layoutroutes.xml");
        this.townHall = townHall;
        ClientEvents.rememberTownHall(townHall);

        routeList = findPaneOfTypeByID("routelist", ScrollingList.class);
        caravanList = findPaneOfTypeByID("caravanlist", ScrollingList.class);

        registerButton("rtoggle", b -> change(b, -1));
        registerButton("rmat", b -> change(b, MATERIALS));
        registerButton("rgear", b -> change(b, GEAR));
        registerButton("rfood", b -> change(b, FOOD));
        registerButton("backtotrade", () -> new WindowTradePage(townHall).open());

        findPaneOfTypeByID("routesheader", Text.class).setText(Component.translatable("colonytrade.gui.routes_into_named", townHall.getColony().getName()));

        routeList.setDataProvider(new ScrollingList.DataProvider()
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
                row.findPaneOfTypeByID("rname", Text.class).setText(Component.translatable("colonytrade.gui.route_from", p.name()));
                row.findPaneOfTypeByID("rinfo", Text.class).setText(routeInfo(p));
                final boolean sameDim = p.distance() >= 0;
                setToggle(row, "rtoggle", p.supplyEnabled(), Component.translatable(p.supplyEnabled() ? "colonytrade.gui.on" : "colonytrade.gui.off"), sameDim);
                setToggle(row, "rmat", (p.supplyCategories() & MATERIALS) != 0, Component.translatable("colonytrade.gui.cat_materials"), sameDim);
                setToggle(row, "rgear", (p.supplyCategories() & GEAR) != 0, Component.translatable("colonytrade.gui.cat_gear"), sameDim);
                setToggle(row, "rfood", (p.supplyCategories() & FOOD) != 0, Component.translatable("colonytrade.gui.cat_food"), sameDim);
            }
        });

        caravanList.setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return data == null ? 0 : data.caravans().size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final CaravanInfo c = data.caravans().get(index);
                row.findPaneOfTypeByID("croute", Text.class).setText(Component.translatable("colonytrade.gui.caravan_route", c.from(), c.to()));
                row.findPaneOfTypeByID("citems", Text.class).setText(Component.translatable("colonytrade.gui.caravan_items", c.items(),
                    Component.translatable("colonytrade.route." + c.routeType().toLowerCase(Locale.ROOT))));
                row.findPaneOfTypeByID("ceta", Text.class).setText(Component.translatable("colonytrade.gui.caravan_eta", days(c.remainingTicks()), days(c.totalTicks())));
            }
        });

        setStatus(Component.translatable("colonytrade.gui.loading"), false);
        requestData();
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

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        // Refresh caravan progress every 5 seconds while open.
        if (++refreshTimer >= 100)
        {
            refreshTimer = 0;
            requestData();
        }
    }

    @Override
    public void onTradeData(final TradeDataPayload payload)
    {
        if (payload.colonyId() != townHall.getColony().getID())
        {
            return;
        }
        final boolean first = data == null;
        data = payload;
        if (!payload.routesEnabled())
        {
            setStatus(Component.translatable("colonytrade.route.disabled"), true);
        }
        else if (payload.partners().isEmpty())
        {
            setStatus(Component.translatable("colonytrade.gui.no_partners"), true);
        }
        else if (first)
        {
            setStatus(Component.empty(), false);
        }
        routeList.refreshElementPanes();
        caravanList.refreshElementPanes();
    }

    @Override
    public void onTradeResult(final TradeResultPayload payload)
    {
        setStatus(payload.message(), !payload.success());
    }

    private void change(final Button button, final int categoryBit)
    {
        final int index = routeList.getListElementIndexByPane(button);
        if (data == null || index < 0 || index >= data.partners().size())
        {
            return;
        }
        final PartnerColony p = data.partners().get(index);
        boolean enabled = p.supplyEnabled();
        int categories = p.supplyCategories();
        if (categoryBit < 0)
        {
            enabled = !enabled;
        }
        else
        {
            categories ^= categoryBit;
        }
        PacketDistributor.sendToServer(new SetSupplyRoutePayload(townHall.getColony().getID(), townHall.getColony().getDimension().location(),
            p.id(), p.dimension(), enabled, categories));
    }

    private void requestData()
    {
        PacketDistributor.sendToServer(new RequestTradeDataPayload(townHall.getColony().getID(), townHall.getColony().getDimension().location()));
    }

    private static void setToggle(final Pane row, final String id, final boolean on, final MutableComponent label, final boolean enabled)
    {
        final Button button = row.findPaneOfTypeByID(id, Button.class);
        button.setText(label.withStyle(on ? ChatFormatting.DARK_GREEN : ChatFormatting.GRAY));
        button.setEnabled(enabled);
    }

    private static Component routeInfo(final PartnerColony p)
    {
        if (p.distance() < 0)
        {
            return Component.translatable("colonytrade.route.other_dimension");
        }
        final Component type = p.routeType().isEmpty()
            ? Component.translatable("colonytrade.route.unplanned")
            : Component.translatable("colonytrade.route." + p.routeType().toLowerCase(Locale.ROOT));
        return Component.translatable("colonytrade.gui.route_info", type, p.distance(), days(p.travelTicks()));
    }

    private static String days(final int ticks)
    {
        return String.format(Locale.ROOT, "%.1f", ticks / 24000.0);
    }

    private void setStatus(final Component message, final boolean error)
    {
        findPaneOfTypeByID("status", Text.class).setText(message.copy().withStyle(error ? ChatFormatting.DARK_RED : ChatFormatting.DARK_GREEN));
    }
}
