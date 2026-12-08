package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.network.FactionListViewPayload;
import com.aexm.colonynations.network.FactionPortrait;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.RequestFactionDetailPayload;
import com.aexm.colonynations.network.RequestFactionListPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.ButtonHandler;
import com.ldtteam.blockui.controls.EntityIcon;
import com.ldtteam.blockui.controls.ItemIcon;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.controls.TextField;
import com.ldtteam.blockui.views.BOWindow;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.api.entity.ModEntities;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Faction panel (Factions spec 02 section 5, Phase 2). Opened with its key (ui/FactionKeys, default comma).
 * Left page: a card per faction the player has met, their own first, with a search box and a sort button. Right page:
 * the selected faction's tabs (Overview, Settlements, Statistics, Economy, Relations, and Diplomacy for others or Members for
 * the player's own). Everything shown comes from the server (core/FactionPanelService), which never sends a faction
 * the player has not met. While open, the panel asks for fresh data every five seconds.
 */
public class WindowFactions extends BOWindow implements ButtonHandler
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/factions.xml");
    private static final int REFRESH_TICKS = 100;
    private static final int TAB_BUTTONS = 6;

    /** How the cards are ordered after the own faction and pinned factions. */
    enum Sort
    {
        NAME, POWER, RELATION, DISTANCE;

        Sort next()
        {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** Set by the key press; the next list from the server opens the panel. */
    private static boolean openRequested;
    private static Sort lastSort = Sort.NAME;

    private final ScrollingList cardList;
    private final ScrollingList rowList;
    private final TextField search;
    private final Map<String, Entity> portraits = new HashMap<>();
    private List<FactionListViewPayload.Card> cards = List.of();
    private List<FactionListViewPayload.Card> shown = List.of();
    private List<NationsViewPayload.Row> rows = List.of();
    private List<String> tabs = List.of();
    private String ownId = "";
    private String selected = "";
    private String tab = "overview";
    private Sort sort = lastSort;
    private int ticks;

    public WindowFactions()
    {
        super(LAYOUT);
        cardList = findPaneOfTypeByID("cards", ScrollingList.class);
        rowList = findPaneOfTypeByID("rows", ScrollingList.class);
        search = findPaneOfTypeByID("search", TextField.class);
        search.setHandler(input -> applyFilter());
        cardList.setDataProvider(cardProvider());
        rowList.setDataProvider(rowProvider());
        showSort();
        showTabs();
        setText("status", Component.translatable("colonynations.gui.loading"));
        setText("dstatus", Component.empty());
        setText("dtitle", Component.empty());
        findPaneByID("pin").hide();
    }

    // ------------------------------------------------------------------------------------------------ opening

    static void requestOpen()
    {
        openRequested = true;
    }

    /**
     * Realm Ledger (spec 09, D-L14): opens the Faction panel as its key did before the Ledger. Used when the world has
     * the Ledger off, and by the Ledger's Realm and Diplomacy covers until their own pages exist.
     */
    public static void openFromLedger()
    {
        openRequested = true;
        PacketDistributor.sendToServer(RequestFactionListPayload.INSTANCE);
    }

    /** Capitals (spec 08, design 9.4): the faction and tab the next opening selects (from a clicked news line). */
    private static String focusFaction = "";
    private static String focusTab = "overview";

    /**
     * Server asked to open the panel on {@code factionId}'s {@code tab} (a clicked capital news line). Asks for the list
     * like the panel key does; the panel may open over the chat screen the click came from.
     */
    static void openOn(final String factionId, final String tab)
    {
        focusFaction = factionId == null ? "" : factionId;
        focusTab = tab == null || tab.isEmpty() ? "overview" : tab;
        final Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.ldtteam.blockui.BOScreen screen && screen.getWindow() instanceof WindowFactions window)
        {
            window.focus();
            return;
        }
        openRequested = true;
        PacketDistributor.sendToServer(RequestFactionListPayload.INSTANCE);
    }

    /** Selects the faction asked for by {@link #openOn}, if the list has it. */
    private void focus()
    {
        final String id = focusFaction;
        focusFaction = "";
        if (!id.isEmpty() && cards.stream().anyMatch(c -> c.id().equals(id)))
        {
            select(id, focusTab);
        }
    }

    /** A list arrived: update the open panel, or open it when the key asked for it. */
    static void onList(final FactionListViewPayload payload)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.ldtteam.blockui.BOScreen screen && screen.getWindow() instanceof WindowFactions window)
        {
            window.list(payload);
            return;
        }
        final boolean fromChat = !focusFaction.isEmpty() && mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen;
        if (openRequested && (mc.screen == null || fromChat))
        {
            openRequested = false;
            final WindowFactions window = new WindowFactions();
            window.open();
            window.list(payload);
            window.focus();
        }
        openRequested = false;
    }

    static void onDetail(final FactionDetailViewPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof com.ldtteam.blockui.BOScreen screen && screen.getWindow() instanceof WindowFactions window)
        {
            window.detail(payload);
        }
    }

    // ------------------------------------------------------------------------------------------------ data

    private void list(final FactionListViewPayload payload)
    {
        this.cards = payload.cards();
        this.ownId = payload.ownId();
        setText("status", payload.status());
        applyFilter();
        if (selected.isEmpty() || cards.stream().noneMatch(c -> c.id().equals(selected)))
        {
            if (!cards.isEmpty())
            {
                select(cards.get(0).id(), "overview");
            }
            else
            {
                selected = "";
                rows = List.of();
                tabs = List.of();
                showTabs();
                findPaneByID("pin").hide();
                setText("dtitle", Component.empty());
                rowList.refreshElementPanes();
            }
        }
    }

    private void detail(final FactionDetailViewPayload payload)
    {
        if (!payload.factionId().equals(selected))
        {
            return;
        }
        this.tab = payload.tab();
        this.tabs = payload.tabs();
        this.rows = WindowNations.fit(payload.rows());
        setText("dtitle", payload.title().copy().withStyle(ChatFormatting.BOLD));
        setText("dstatus", payload.status());
        if (tabs.isEmpty())
        {
            findPaneByID("pin").hide();
        }
        else
        {
            findPaneByID("pin").show();
        }
        showTabs();
        rowList.refreshElementPanes();
    }

    private void select(final String factionId, final String newTab)
    {
        selected = factionId;
        tab = newTab;
        setText("dstatus", Component.translatable("colonynations.gui.loading"));
        send(newTab);
    }

    private void send(final String action)
    {
        if (!selected.isEmpty())
        {
            PacketDistributor.sendToServer(new RequestFactionDetailPayload(selected, action));
        }
    }

    // ------------------------------------------------------------------------------------------------ list, filter, sort

    private void applyFilter()
    {
        final String q = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);
        final List<FactionListViewPayload.Card> out = new ArrayList<>();
        for (final FactionListViewPayload.Card c : cards)
        {
            if (q.isEmpty() || c.name().getString().toLowerCase(Locale.ROOT).contains(q) || c.leader().getString().toLowerCase(Locale.ROOT).contains(q)
                || c.identity().getString().toLowerCase(Locale.ROOT).contains(q))
            {
                out.add(c);
            }
        }
        out.sort(order(sort, ownId));
        this.shown = out;
        cardList.refreshElementPanes();
    }

    /** Own faction first, then pinned ones, then the chosen key; unknown values (NaN, -1) go last; ties by name. */
    static Comparator<FactionListViewPayload.Card> order(final Sort sort, final String ownId)
    {
        final Comparator<FactionListViewPayload.Card> byName = Comparator.comparing(c -> c.name().getString().replace("★ ", "").toLowerCase(Locale.ROOT));
        final Comparator<FactionListViewPayload.Card> key = switch (sort)
        {
            case POWER -> Comparator.comparingDouble(c -> c.power() < 0 ? Double.MAX_VALUE : -c.power());
            case RELATION -> Comparator.comparingDouble(c -> Double.isNaN(c.opinion()) ? Double.MAX_VALUE : -c.opinion());
            case DISTANCE -> Comparator.comparingDouble(c -> c.distance() < 0 ? Double.MAX_VALUE : c.distance());
            default -> (a, b) -> 0;
        };
        return Comparator.<FactionListViewPayload.Card>comparingInt(c -> c.id().equals(ownId) ? 0 : 1)
            .thenComparingInt(c -> c.pinned() ? 0 : 1)
            .thenComparing(key)
            .thenComparing(byName);
    }

    private void showSort()
    {
        findPaneOfTypeByID("sort", Button.class).setText(Component.translatable("colonynations.panel.sort." + sort.name().toLowerCase(Locale.ROOT)));
    }

    private void showTabs()
    {
        for (int i = 0; i < TAB_BUTTONS; i++)
        {
            final Button b = findPaneOfTypeByID("tab" + i, Button.class);
            if (i < tabs.size())
            {
                final String id = tabs.get(i);
                b.setText(id.equals(tab) ? Component.translatable("colonynations.panel.tab." + id).withStyle(ChatFormatting.UNDERLINE)
                    : Component.translatable("colonynations.panel.tab." + id));
                b.show();
            }
            else
            {
                b.hide();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ panes

    private ScrollingList.DataProvider cardProvider()
    {
        return new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return shown.size();
            }

            @Override
            public void updateElement(final int index, final Pane pane)
            {
                if (index < 0 || index >= shown.size())
                {
                    return;
                }
                final FactionListViewPayload.Card c = shown.get(index);
                pane.findPaneOfTypeByID("name", Text.class).setText(c.name().copy());
                pane.findPaneOfTypeByID("leader", Text.class).setText(c.leader().copy());
                pane.findPaneOfTypeByID("identity", Text.class).setText(c.identity().copy());
                pane.findPaneOfTypeByID("relation", Text.class).setText(c.relation().copy());
                final Button open = pane.findPaneOfTypeByID("open", Button.class);
                open.setText(Component.literal(c.id().equals(selected) ? "•" : ">"));
                showPortrait(pane, c);
            }
        };
    }

    private ScrollingList.DataProvider rowProvider()
    {
        return new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return rows.size();
            }

            @Override
            public void updateElement(final int index, final Pane pane)
            {
                if (index < 0 || index >= rows.size())
                {
                    return;
                }
                final NationsViewPayload.Row row = rows.get(index);
                final Text text = pane.findPaneOfTypeByID("text", Text.class);
                final Button button = pane.findPaneOfTypeByID("ract", Button.class);
                if (row.hasButton())
                {
                    button.show();
                    button.setText(row.label().copy());
                    text.setSize(116, 20);
                }
                else
                {
                    button.hide();
                    text.setSize(156, 20);
                }
                text.setText(WindowNations.styled(row));
            }
        };
    }

    /**
     * The leader as a MineColonies citizen model of the look the server chose; the faction's banner when the leader is
     * not known or the model cannot be made. Spec 02 asks for a rendered head or layered sprite; a whole citizen model
     * is the closest thing BlockUI and MineColonies offer without new art (docs/factions/design.md section 11).
     */
    private void showPortrait(final Pane pane, final FactionListViewPayload.Card c)
    {
        final EntityIcon icon = pane.findPaneOfTypeByID("portrait", EntityIcon.class);
        final ItemIcon banner = pane.findPaneOfTypeByID("banner", ItemIcon.class);
        final Entity entity = c.portrait().known() ? portrait(c.id(), c.portrait()) : null;
        if (entity != null)
        {
            icon.setEntity(entity);
            icon.show();
            banner.hide();
        }
        else
        {
            icon.resetEntity();
            icon.hide();
            banner.setItem(new ItemStack(bannerFor(c.portrait().color())));
            banner.show();
        }
    }

    private Entity portrait(final String id, final FactionPortrait look)
    {
        final String key = id + "|" + look.female() + "|" + look.textureId();
        if (portraits.containsKey(key))
        {
            return portraits.get(key);
        }
        Entity out = null;
        try
        {
            final Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && ModEntities.CITIZEN != null)
            {
                final AbstractEntityCitizen citizen = ModEntities.CITIZEN.create(mc.level);
                if (citizen != null)
                {
                    citizen.setFemale(look.female());
                    citizen.setTextureId(look.textureId());
                    citizen.setTextureDirty();
                    out = citizen;
                }
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.debug("[colonynations] faction portrait fell back to the banner", e);
        }
        portraits.put(key, out);
        return out;
    }

    /** The vanilla banner whose dye is nearest to {@code rgb} (squared RGB distance to each dye's text colour). */
    static Item bannerFor(final int rgb)
    {
        DyeColor best = DyeColor.WHITE;
        long bestDist = Long.MAX_VALUE;
        for (final DyeColor dye : DyeColor.values())
        {
            final int c = dye.getTextColor();
            final long dr = ((rgb >> 16) & 0xff) - ((c >> 16) & 0xff);
            final long dg = ((rgb >> 8) & 0xff) - ((c >> 8) & 0xff);
            final long db = (rgb & 0xff) - (c & 0xff);
            final long dist = dr * dr + dg * dg + db * db;
            if (dist < bestDist)
            {
                bestDist = dist;
                best = dye;
            }
        }
        return switch (best)
        {
            case ORANGE -> Items.ORANGE_BANNER;
            case MAGENTA -> Items.MAGENTA_BANNER;
            case LIGHT_BLUE -> Items.LIGHT_BLUE_BANNER;
            case YELLOW -> Items.YELLOW_BANNER;
            case LIME -> Items.LIME_BANNER;
            case PINK -> Items.PINK_BANNER;
            case GRAY -> Items.GRAY_BANNER;
            case LIGHT_GRAY -> Items.LIGHT_GRAY_BANNER;
            case CYAN -> Items.CYAN_BANNER;
            case PURPLE -> Items.PURPLE_BANNER;
            case BLUE -> Items.BLUE_BANNER;
            case BROWN -> Items.BROWN_BANNER;
            case GREEN -> Items.GREEN_BANNER;
            case RED -> Items.RED_BANNER;
            case BLACK -> Items.BLACK_BANNER;
            default -> Items.WHITE_BANNER;
        };
    }

    private void setText(final String id, final Component text)
    {
        // BlockUI's text panes take MutableComponent, so always hand them a copy.
        findPaneOfTypeByID(id, Text.class).setText(text.copy());
    }

    // ------------------------------------------------------------------------------------------------ input

    @Override
    public void onButtonClicked(@NotNull final Button button)
    {
        final String id = button.getID();
        switch (id)
        {
            case "open" ->
            {
                final int index = cardList.getListElementIndexByPane(button);
                if (index >= 0 && index < shown.size())
                {
                    select(shown.get(index).id(), "overview");
                    cardList.refreshElementPanes();
                }
            }
            case "sort" ->
            {
                sort = sort.next();
                lastSort = sort;
                showSort();
                applyFilter();
            }
            case "pin" -> send("pin");
            case "ract" ->
            {
                final int index = rowList.getListElementIndexByPane(button);
                if (index >= 0 && index < rows.size() && rows.get(index).hasButton())
                {
                    send(rows.get(index).action());
                }
            }
            default ->
            {
                if (id.startsWith("tab"))
                {
                    final int i = Integer.parseInt(id.substring(3));
                    if (i < tabs.size())
                    {
                        tab = tabs.get(i);
                        showTabs();
                        send(tab);
                    }
                }
            }
        }
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        if (++ticks % REFRESH_TICKS == 0)
        {
            PacketDistributor.sendToServer(RequestFactionListPayload.INSTANCE);
            send(tab);
        }
    }

    @Override
    public void onClosed()
    {
        super.onClosed();
        portraits.clear();
    }
}
