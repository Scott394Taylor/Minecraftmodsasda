package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.network.FamilyTreePayload;
import com.aexm.colonyrelations.network.SocialRequestPayload;
import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * The family tree (Phase 4, spec 10): parents above, the person and their spouse in the middle, brothers and sisters to
 * the side, children below. People who died or left are greyed out with the day; clicking anyone the colony knows
 * centres the tree on them, and "Back" returns to the one before. The tree is built by the server (core/SocialViews).
 */
public class WindowFamilyTree extends AbstractWindowSkeleton
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "gui/family_tree.xml");
    private static final int GREY = 0x707070;
    private static final int LEADER = 0x7A3B00;
    private static final int NORMAL = 0x000000;
    /** One window at a time; a new tree for the same colony replaces the shown one. */
    private static WindowFamilyTree open;

    private final int colonyId;
    private final ResourceLocation dimension;
    private final Deque<FamilyTreePayload.Node> history = new ArrayDeque<>();
    private FamilyTreePayload tree;

    public WindowFamilyTree(final FamilyTreePayload tree)
    {
        super(LAYOUT);
        this.colonyId = tree.colonyId();
        this.dimension = tree.dimension();
        registerButton("close", this::close);
        registerButton("back", this::back);
        registerButton("centre", () -> { });
        registerButton("parent0", () -> go(this.tree.parents(), 0));
        registerButton("parent1", () -> go(this.tree.parents(), 1));
        registerButton("spouse", () -> go(this.tree.spouse(), 0));
        final ScrollingList siblings = findPaneOfTypeByID("siblings", ScrollingList.class);
        final ScrollingList children = findPaneOfTypeByID("children", ScrollingList.class);
        registerButton("sibling", b -> go(this.tree.siblings(), siblings.getListElementIndexByPane(b)));
        registerButton("child", b -> go(this.tree.children(), children.getListElementIndexByPane(b)));
        siblings.setDataProvider(provider(true));
        children.setDataProvider(provider(false));
        label("parentsLabel", "colonyrelations.family.parents");
        label("siblingsLabel", "colonyrelations.family.siblings");
        label("spouseLabel", "colonyrelations.family.spouse");
        label("childrenLabel", "colonyrelations.family.children");
        show(tree);
    }

    /** Shows a tree: in the open window when it is this colony's, else in a new one. */
    public static void receive(final FamilyTreePayload tree)
    {
        if (open != null && open.colonyId == tree.colonyId() && Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() == open)
        {
            open.show(tree);
            return;
        }
        open = new WindowFamilyTree(tree);
        open.open();
    }

    private void label(final String id, final String key)
    {
        findPaneOfTypeByID(id, Text.class).setText(Component.translatable(key));
    }

    private void show(final FamilyTreePayload next)
    {
        if (tree != null && !tree.centre().ref().equals(next.centre().ref()) && !history.isEmpty()
            && history.peek().ref().equals(next.centre().ref()))
        {
            history.pop();
        }
        else if (tree != null && !tree.centre().ref().equals(next.centre().ref()))
        {
            history.push(tree.centre());
        }
        this.tree = next;
        findPaneOfTypeByID("title", Text.class).setText(Component.translatable("colonyrelations.family.title", next.centre().name())
            .withStyle(ChatFormatting.BOLD));
        final Button back = findPaneOfTypeByID("back", Button.class);
        if (history.isEmpty())
        {
            back.hide();
        }
        else
        {
            back.setText(Component.translatable("colonyrelations.family.back", history.peek().name()));
            back.show();
        }
        node(findPaneOfTypeByID("centre", Button.class), next.centre());
        for (int i = 0; i < 2; i++)
        {
            final Button button = findPaneOfTypeByID("parent" + i, Button.class);
            if (i < next.parents().size())
            {
                node(button, next.parents().get(i));
                button.show();
            }
            else
            {
                button.hide();
            }
        }
        final Button spouse = findPaneOfTypeByID("spouse", Button.class);
        if (next.spouse().isEmpty())
        {
            spouse.hide();
        }
        else
        {
            node(spouse, next.spouse().get(0));
            spouse.show();
        }
        if (next.parents().isEmpty())
        {
            findPaneOfTypeByID("parentsLabel", Text.class).setText(Component.translatable("colonyrelations.family.parents")
                .append(": ").append(Component.translatable("colonyrelations.family.none")));
        }
        else
        {
            label("parentsLabel", "colonyrelations.family.parents");
        }
        findPaneOfTypeByID("siblings", ScrollingList.class).refreshElementPanes();
        findPaneOfTypeByID("children", ScrollingList.class).refreshElementPanes();
    }

    private static void node(final Button button, final FamilyTreePayload.Node node)
    {
        final MutableComponent text = node.name().copy();
        if (!node.line().getString().isEmpty())
        {
            text.append("\n").append(node.line().copy().withStyle(ChatFormatting.ITALIC));
        }
        button.setText(text);
        final int color = switch (node.kind())
        {
            case FamilyTreePayload.DIED, FamilyTreePayload.LEFT, FamilyTreePayload.UNKNOWN -> GREY;
            case FamilyTreePayload.PLAYER -> LEADER;
            default -> NORMAL;
        };
        button.setColors(color, GREY, color);
        button.setEnabled(!node.ref().isEmpty());
    }

    private ScrollingList.DataProvider provider(final boolean siblings)
    {
        return new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return tree == null ? 0 : (siblings ? tree.siblings() : tree.children()).size();
            }

            @Override
            public void updateElement(final int index, final Pane pane)
            {
                final List<FamilyTreePayload.Node> nodes = siblings ? tree.siblings() : tree.children();
                if (index >= 0 && index < nodes.size())
                {
                    node(pane.findPaneOfTypeByID(siblings ? "sibling" : "child", Button.class), nodes.get(index));
                }
            }
        };
    }

    private void go(final List<FamilyTreePayload.Node> nodes, final int index)
    {
        if (index >= 0 && index < nodes.size() && !nodes.get(index).ref().isEmpty())
        {
            PacketDistributor.sendToServer(new SocialRequestPayload(colonyId, dimension, "family:" + nodes.get(index).ref()));
        }
    }

    private void back()
    {
        if (!history.isEmpty())
        {
            PacketDistributor.sendToServer(new SocialRequestPayload(colonyId, dimension, "family:" + history.peek().ref()));
        }
    }

    @Override
    public void onClosed()
    {
        super.onClosed();
        if (open == this)
        {
            open = null;
        }
    }
}
