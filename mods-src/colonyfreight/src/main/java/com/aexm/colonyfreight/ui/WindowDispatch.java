package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.dispatch.BoardFilter;
import com.aexm.colonyfreight.net.DispatchActionPayload;
import com.aexm.colonyfreight.net.DispatchViewPayload;
import com.aexm.colonyfreight.net.RequestDispatchViewPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractModuleWindow;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The Warehouse window's Dispatch tab: status, Dispatcher, backlog and lead time, then eight pages: task board
 * (filter, pin, reassign, cancel, ETA), couriers with their roles and today's utilization, Dispatcher candidates,
 * Stock, and (Phase 6) KPIs with 7-day trends, Rules (priority and Depot stock rules), Zones and slotting, and the
 * Network Map. Every value comes from the server; buttons send {@link DispatchActionPayload} and the server answers
 * with a fresh view. While open it refreshes every 2 s.
 */
public class WindowDispatch extends AbstractModuleWindow<DispatchModuleView>
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "gui/dispatch.xml");
    private static final int REFRESH_TICKS = 40;
    /** A cancel needs a second click within this many ticks. */
    private static final int CANCEL_CONFIRM_TICKS = 60;

    private static final String PAGE_BOARD = "board";
    private static final String PAGE_COURIERS = "couriers";
    private static final String PAGE_DISPATCHER = "candidates";
    private static final String PAGE_STOCK = "stock";
    private static final String PAGE_KPIS = "kpis";
    private static final String PAGE_RULES = "rules";
    private static final String PAGE_ZONES = "zones";
    private static final String PAGE_MAP = "map";
    private static final String[] LISTS = {PAGE_BOARD, PAGE_COURIERS, PAGE_DISPATCHER, PAGE_STOCK, PAGE_KPIS, PAGE_RULES, PAGE_ZONES};

    private final List<DispatchViewPayload.BoardLine> allBoard = new ArrayList<>();
    private final List<DispatchViewPayload.BoardLine> board = new ArrayList<>();
    private final List<DispatchViewPayload.CourierLine> couriers = new ArrayList<>();
    private final List<DispatchViewPayload.CandidateLine> candidates = new ArrayList<>();
    private final List<Component> stock = new ArrayList<>();
    private final List<Component> kpis = new ArrayList<>();
    private final List<DispatchViewPayload.RuleLine> rules = new ArrayList<>();
    private final List<DispatchViewPayload.ZoneLine> zones = new ArrayList<>();
    private final NetworkMapPane map = new NetworkMapPane();

    private String page = PAGE_BOARD;
    private BoardFilter filter = BoardFilter.ALL;
    private boolean canManage;
    private boolean dispatchOn = true;
    private boolean loaded;
    private int ticks;
    private String cancelArmed;
    private int cancelArmedAt;
    private int clock;

    public WindowDispatch(final DispatchModuleView module)
    {
        super(module, LAYOUT);

        registerButton("page_board", () -> showPage(PAGE_BOARD));
        registerButton("page_couriers", () -> showPage(PAGE_COURIERS));
        registerButton("page_dispatcher", () -> showPage(PAGE_DISPATCHER));
        registerButton("page_stock", () -> showPage(PAGE_STOCK));
        registerButton("page_kpis", () -> showPage(PAGE_KPIS));
        registerButton("page_rules", () -> showPage(PAGE_RULES));
        registerButton("page_zones", () -> showPage(PAGE_ZONES));
        registerButton("page_map", () -> showPage(PAGE_MAP));
        registerButton("mode", () -> send(dispatchOn ? DispatchActionPayload.MODE_VANILLA : DispatchActionPayload.MODE_DISPATCH, 0, ""));
        registerButton("clear_seat", () -> send(DispatchActionPayload.CLEAR_SEAT, 0, ""));
        registerButton("filter", () -> {
            filter = filter.next();
            applyFilter();
            showPage(PAGE_BOARD);
        });
        registerButton("rule_add", () -> send(DispatchActionPayload.RULE_ADD_HELD, 0, ""));
        registerButton("role", this::roleClicked);
        registerButton("seat", this::seatClicked);
        registerButton("pin", b -> boardAction(b, DispatchActionPayload.PIN));
        registerButton("reassign", b -> boardAction(b, DispatchActionPayload.REASSIGN));
        registerButton("cancel", this::cancelClicked);
        registerButton("rb1", b -> ruleAction(b, DispatchActionPayload.RULE_B1));
        registerButton("rb2", b -> ruleAction(b, DispatchActionPayload.RULE_B2));
        registerButton("rremove", b -> ruleAction(b, DispatchActionPayload.RULE_REMOVE));
        registerButton("zclear", this::zoneClicked);

        map.setID(PAGE_MAP);
        map.setPosition(13, 115);
        map.setSize(164, 88);
        addChild(map);

        list(PAGE_BOARD).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return board.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final DispatchViewPayload.BoardLine line = board.get(index);
                row.findPaneOfTypeByID("cls", Text.class).setText(Component.translatable("colonyfreight.class." + line.classKey())
                    .withStyle(s -> s.withColor(TextColor.fromRgb(classColor(line.classKey())))));
                row.findPaneOfTypeByID("main", Text.class).setText(line.main());
                row.findPaneOfTypeByID("detail", Text.class).setText(line.detail());
                final Button pin = row.findPaneOfTypeByID("pin", Button.class);
                pin.setText(Component.literal(line.pinned() ? "*" : "+"));
                pin.setEnabled(canManage);
                row.findPaneOfTypeByID("reassign", Button.class).setEnabled(canManage && dispatchOn);
                final Button cancel = row.findPaneOfTypeByID("cancel", Button.class);
                cancel.setText(Component.literal(line.taskId().equals(cancelArmed) ? "?" : "x"));
                cancel.setEnabled(canManage);
            }
        });

        list(PAGE_COURIERS).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return couriers.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final DispatchViewPayload.CourierLine line = couriers.get(index);
                row.findPaneOfTypeByID("name", Text.class).setText(Component.literal(line.name()));
                final Button role = row.findPaneOfTypeByID("role", Button.class);
                role.setText(Component.translatable("colonyfreight.spec." + line.role()));
                role.setEnabled(canManage);
                row.findPaneOfTypeByID("cdetail", Text.class).setText(line.detail());
            }
        });

        list(PAGE_DISPATCHER).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return candidates.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final DispatchViewPayload.CandidateLine line = candidates.get(index);
                row.findPaneOfTypeByID("cname", Text.class).setText(Component.literal(line.name()));
                final Button seat = row.findPaneOfTypeByID("seat", Button.class);
                seat.setText(Component.translatable(line.seated() ? "colonyfreight.gui.seated" : "colonyfreight.gui.seat"));
                seat.setEnabled(canManage && !line.seated());
                row.findPaneOfTypeByID("kdetail", Text.class).setText(line.detail());
            }
        });

        list(PAGE_STOCK).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return stock.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                row.findPaneOfTypeByID("sline", Text.class).setText(stock.get(index));
            }
        });

        list(PAGE_KPIS).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return kpis.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                row.findPaneOfTypeByID("kline", Text.class).setText(kpis.get(index));
            }
        });

        list(PAGE_RULES).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return rules.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final DispatchViewPayload.RuleLine line = rules.get(index);
                row.findPaneOfTypeByID("rtext", Text.class).setText(line.text());
                final boolean editable = !line.key().isEmpty();
                rowButton(row, "rb1", editable ? line.b1() : Component.empty());
                rowButton(row, "rb2", editable ? line.b2() : Component.empty());
                final Button remove = row.findPaneOfTypeByID("rremove", Button.class);
                remove.setVisible(editable);
                remove.setEnabled(canManage);
            }
        });

        list(PAGE_ZONES).setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return zones.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final DispatchViewPayload.ZoneLine line = zones.get(index);
                row.findPaneOfTypeByID("ztext", Text.class).setText(line.text());
                final Button clear = row.findPaneOfTypeByID("zclear", Button.class);
                clear.setVisible(line.rack() != 0L);
                clear.setEnabled(canManage);
            }
        });

        text("status", Component.translatable("colonyfreight.gui.loading"));
        text("dispatcher", Component.empty());
        text("summary", Component.empty());
        findPaneOfTypeByID("mode", Button.class).disable();
        findPaneOfTypeByID("clear_seat", Button.class).disable();
        showPage(PAGE_BOARD);
    }

    @Override
    public void onOpened()
    {
        super.onOpened();
        requestView();
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        clock++;
        if (cancelArmed != null && clock - cancelArmedAt > CANCEL_CONFIRM_TICKS)
        {
            cancelArmed = null;
            list(PAGE_BOARD).refreshElementPanes();
        }
        if (++ticks >= REFRESH_TICKS)
        {
            ticks = 0;
            requestView();
        }
    }

    /** Called by {@link ClientPayloads} with the server's answer. */
    public void onView(final DispatchViewPayload p)
    {
        if (!p.warehouse().equals(buildingView.getPosition()))
        {
            return;
        }
        loaded = true;
        canManage = p.canManage();
        dispatchOn = p.dispatchOn();
        text("status", p.status());
        text("dispatcher", p.dispatcher());
        text("summary", p.summary());

        final Button mode = findPaneOfTypeByID("mode", Button.class);
        mode.setText(Component.translatable(dispatchOn ? "colonyfreight.gui.mode.to_vanilla" : "colonyfreight.gui.mode.to_dispatch"));
        mode.setEnabled(canManage);
        findPaneOfTypeByID("clear_seat", Button.class).setEnabled(canManage && p.candidates().stream().anyMatch(DispatchViewPayload.CandidateLine::seated));
        findPaneOfTypeByID("rule_add", Button.class).setEnabled(canManage);

        allBoard.clear();
        allBoard.addAll(p.board());
        applyFilter();
        couriers.clear();
        couriers.addAll(p.couriers());
        candidates.clear();
        candidates.addAll(p.candidates());
        stock.clear();
        stock.addAll(p.stock());
        kpis.clear();
        kpis.addAll(p.kpis());
        rules.clear();
        rules.addAll(p.rules());
        zones.clear();
        zones.addAll(p.zones());
        map.setData(p.map());
        text("map_legend", p.map().legend());
        showPage(page);
    }

    private void applyFilter()
    {
        board.clear();
        for (final DispatchViewPayload.BoardLine l : allBoard)
        {
            if (filter.matches(l.classKey(), l.kindKey()))
            {
                board.add(l);
            }
        }
        findPaneOfTypeByID("filter", Button.class).setText(Component.translatable("colonyfreight.gui.filter",
            Component.translatable("colonyfreight.gui.filter." + filter.key())));
    }

    private void showPage(final String which)
    {
        page = which;
        for (final String id : LISTS)
        {
            final ScrollingList list = list(id);
            list.setVisible(id.equals(which));
            list.refreshElementPanes();
        }
        map.setVisible(PAGE_MAP.equals(which));
        findPaneByID("map_legend").setVisible(PAGE_MAP.equals(which));
        findPaneByID("filter").setVisible(PAGE_BOARD.equals(which));
        findPaneByID("rule_add").setVisible(PAGE_RULES.equals(which));
        text("page_hint", switch (which)
        {
            case PAGE_BOARD -> Component.translatable("colonyfreight.gui.hint.board");
            case PAGE_KPIS -> Component.translatable("colonyfreight.gui.hint.kpis");
            default -> Component.empty();
        });
        final int count = switch (which)
        {
            case PAGE_COURIERS -> couriers.size();
            case PAGE_DISPATCHER -> candidates.size();
            case PAGE_STOCK -> stock.size();
            case PAGE_KPIS -> kpis.size();
            case PAGE_RULES -> rules.size();
            case PAGE_ZONES -> zones.size();
            case PAGE_MAP -> 1;
            default -> board.size();
        };
        final Pane empty = findPaneByID("empty");
        empty.setVisible(loaded && count == 0);
        text("empty", Component.translatable(switch (which)
        {
            case PAGE_COURIERS -> "colonyfreight.gui.empty.couriers";
            case PAGE_DISPATCHER -> "colonyfreight.gui.empty.candidates";
            case PAGE_STOCK -> "colonyfreight.command.stock.pending";
            default -> allBoard.isEmpty() ? "colonyfreight.gui.empty.board" : "colonyfreight.gui.empty.filtered";
        }));
    }

    private ScrollingList list(final String id)
    {
        return findPaneOfTypeByID(id, ScrollingList.class);
    }

    private void rowButton(final Pane row, final String id, final Component label)
    {
        final Button b = row.findPaneOfTypeByID(id, Button.class);
        final boolean show = !label.getString().isEmpty();
        b.setVisible(show);
        b.setText(label);
        b.setEnabled(canManage);
    }

    private DispatchViewPayload.BoardLine boardRow(final Button button)
    {
        final int row = list(PAGE_BOARD).getListElementIndexByPane(button);
        return row < 0 || row >= board.size() ? null : board.get(row);
    }

    private void boardAction(final Button button, final String action)
    {
        final DispatchViewPayload.BoardLine line = boardRow(button);
        if (line != null)
        {
            send(action, 0, line.taskId());
        }
    }

    private void cancelClicked(final Button button)
    {
        final DispatchViewPayload.BoardLine line = boardRow(button);
        if (line == null)
        {
            return;
        }
        if (line.taskId().equals(cancelArmed))
        {
            cancelArmed = null;
            send(DispatchActionPayload.CANCEL, 0, line.taskId());
        }
        else
        {
            // First click only arms it: cancelling removes the hut's whole request, as in MineColonies' clipboard.
            cancelArmed = line.taskId();
            cancelArmedAt = clock;
            list(PAGE_BOARD).refreshElementPanes();
        }
    }

    private void ruleAction(final Button button, final String action)
    {
        final int row = list(PAGE_RULES).getListElementIndexByPane(button);
        if (row >= 0 && row < rules.size() && !rules.get(row).key().isEmpty())
        {
            send(action, 0, rules.get(row).key());
        }
    }

    private void zoneClicked(final Button button)
    {
        final int row = list(PAGE_ZONES).getListElementIndexByPane(button);
        if (row >= 0 && row < zones.size() && zones.get(row).rack() != 0L)
        {
            send(DispatchActionPayload.ZONE_CLEAR, 0, Long.toString(zones.get(row).rack()));
        }
    }

    private void roleClicked(final Button button)
    {
        final int row = list(PAGE_COURIERS).getListElementIndexByPane(button);
        if (row < 0 || row >= couriers.size())
        {
            return;
        }
        final DispatchViewPayload.CourierLine line = couriers.get(row);
        final Specialization current = Specialization.parse(line.role());
        final Specialization next = (current == null ? Specialization.GENERALIST : current).nextSelectable();
        send(DispatchActionPayload.ROLE, line.citizenId(), next.key());
    }

    private void seatClicked(final Button button)
    {
        final int row = list(PAGE_DISPATCHER).getListElementIndexByPane(button);
        if (row < 0 || row >= candidates.size())
        {
            return;
        }
        send(DispatchActionPayload.SEAT, candidates.get(row).citizenId(), "");
    }

    private void requestView()
    {
        PacketDistributor.sendToServer(new RequestDispatchViewPayload(buildingView.getColony().getID(),
            buildingView.getColony().getDimension().location(), buildingView.getPosition()));
    }

    private void send(final String action, final int citizenId, final String value)
    {
        if (!canManage)
        {
            return;
        }
        PacketDistributor.sendToServer(new DispatchActionPayload(buildingView.getColony().getID(),
            buildingView.getColony().getDimension().location(), buildingView.getPosition(), action, citizenId, value));
    }

    private void text(final String id, final Component value)
    {
        final Pane pane = findPaneByID(id);
        if (pane instanceof Text t)
        {
            t.setText(value);
        }
    }

    private static int classColor(final String key)
    {
        return switch (key)
        {
            case "critical" -> 0xB02020;
            case "high" -> 0xB06000;
            case "low" -> 0x707070;
            default -> 0x303030;
        };
    }
}
