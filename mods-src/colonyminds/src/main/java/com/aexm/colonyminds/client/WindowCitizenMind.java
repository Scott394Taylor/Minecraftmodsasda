package com.aexm.colonyminds.client;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.network.DecideRequestPayload;
import com.aexm.colonyminds.network.MindSnapshotPayload;
import com.aexm.colonyminds.network.RequestMindPayload;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.core.client.gui.citizen.AbstractWindowCitizen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The Mind tab: why a citizen does what it does (traits, needs, recent decisions with reasons and scores),
 * who it knows, what it said lately, and its pending requests with Approve/Deny.
 * All content is built by the server ({@link MindSnapshotPayload}); this window only lays it out.
 */
public class WindowCitizenMind extends AbstractWindowCitizen
{
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "gui/citizen_mind.xml");

    /** One list row: a line of text, and the pending-request id when the row has Approve/Deny. */
    private record Row(Component text, int requestId)
    {
    }

    private final ICitizenDataView view;
    private final ScrollingList    rows;
    private final List<Row>        content = new ArrayList<>();
    private MindSnapshotPayload    snapshot;

    public WindowCitizenMind(final ICitizenDataView citizen)
    {
        super(citizen, LAYOUT);
        this.view = citizen;
        this.rows = findPaneOfTypeByID("rows", ScrollingList.class);

        MindTab.install(this, citizen);
        registerButton(MindTab.TAB_ID, () -> { });
        registerButton(MindTab.ICON_ID, () -> { });
        registerButton("approve", b -> decide(b, true));
        registerButton("deny", b -> decide(b, false));

        findPaneOfTypeByID("title", Text.class).setText(Component.translatable("colonyminds.gui.title", citizen.getName()));
        findPaneOfTypeByID("status", Text.class).setText(Component.translatable("colonyminds.gui.loading"));

        rows.setDataProvider(new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return content.size();
            }

            @Override
            public void updateElement(final int index, final Pane row)
            {
                final Row r = content.get(index);
                row.findPaneOfTypeByID("rowtext", Text.class).setText(r.text());
                final boolean decidable = r.requestId() > 0 && snapshot != null && snapshot.canDecide();
                row.findPaneOfTypeByID("approve", Button.class).setVisible(decidable);
                row.findPaneOfTypeByID("deny", Button.class).setVisible(decidable);
            }
        });

        PacketDistributor.sendToServer(new RequestMindPayload(colony.getID(), colony.getDimension().location(), citizen.getId()));
    }

    public int citizenId()
    {
        return view.getId();
    }

    /** Called by {@link ClientPayloads} when the server's answer arrives. */
    public void onSnapshot(final MindSnapshotPayload payload)
    {
        if (payload.citizenId() != view.getId())
        {
            return;
        }
        snapshot = payload;
        content.clear();
        section("colonyminds.gui.section.requests", payload.pendingText(), payload.pendingIds());
        section("colonyminds.gui.section.traits", payload.traits(), null);
        section("colonyminds.gui.section.needs", payload.needs(), null);
        section("colonyminds.gui.section.decisions", payload.decisions(), null);
        section("colonyminds.gui.section.relationships", payload.relationships(), null);
        section("colonyminds.gui.section.lines", payload.recentLines(), null);
        findPaneOfTypeByID("status", Text.class).setText(content.isEmpty()
            ? Component.translatable("colonyminds.gui.empty")
            : Component.empty());
        rows.refreshElementPanes();
    }

    private void section(final String headerKey, final List<Component> lines, final List<Integer> ids)
    {
        if (lines.isEmpty())
        {
            return;
        }
        content.add(new Row(Component.translatable(headerKey).withStyle(ChatFormatting.UNDERLINE), 0));
        for (int i = 0; i < lines.size(); i++)
        {
            content.add(new Row(lines.get(i), ids == null ? 0 : ids.get(i)));
        }
    }

    private void decide(final Button button, final boolean approve)
    {
        final int index = rows.getListElementIndexByPane(button);
        if (index < 0 || index >= content.size() || content.get(index).requestId() <= 0)
        {
            return;
        }
        PacketDistributor.sendToServer(new DecideRequestPayload(colony.getID(), colony.getDimension().location(), view.getId(),
            content.get(index).requestId(), approve));
    }
}
