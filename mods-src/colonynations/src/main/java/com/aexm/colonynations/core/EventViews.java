package com.aexm.colonynations.core;

import com.aexm.colonynations.data.EventDef;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * The event window of the spec's UI ("Event window for diplomatic events with choice previews"), as pages of the
 * Town Hall's Nations tab (Phase 6): "events" lists open and answered events, "event:&lt;id&gt;" shows one with every
 * choice, what it would do, and a Choose button ("evchoose:&lt;id&gt;:&lt;choice&gt;", handled by {@link EventService}).
 */
final class EventViews
{
    private static final int RECENT = 12;

    private final NationsService service;

    EventViews(final NationsService service)
    {
        this.service = service;
    }

    static boolean enabled()
    {
        return EventService.enabled();
    }

    static boolean isPage(final String page)
    {
        return page.equals("events") || page.startsWith("event:");
    }

    private WorldState state()
    {
        return service.state();
    }

    /** Open events of a nation (for the left column's counter). */
    static int open(final WorldState state, final Nation self)
    {
        return Events.openFor(state, self.id);
    }

    /** Fills the right page; returns its title, or null when the page does not exist for this player. */
    Component page(final List<Row> rows, final ServerPlayer player, final Nation self, final String page)
    {
        if (page.equals("events"))
        {
            list(rows, self);
            return Component.translatable("colonynations.gui.events_title");
        }
        final GameEvent e = Events.find(state(), page.substring("event:".length()));
        if (e == null || !self.id.equals(e.playerNation))
        {
            list(rows, self);
            return Component.translatable("colonynations.gui.events_title");
        }
        event(rows, player, e);
        return Component.translatable(Events.titleKey(e.type));
    }

    private void list(final List<Row> rows, final Nation self)
    {
        final long day = state().day;
        rows.add(Row.line(Component.translatable("colonynations.gui.events_open"), NationsViewPayload.HEADER));
        boolean any = false;
        for (final GameEvent e : state().events)
        {
            if (e.open() && self.id.equals(e.playerNation))
            {
                any = true;
                rows.add(new Row(Component.translatable("colonynations.gui.event_line", Component.translatable(Events.titleKey(e.type)),
                    DiplomacyService.name(state().nation(e.nation)), String.valueOf(Math.max(0, e.dueDay - day))), "event:" + e.id,
                    Component.translatable("colonynations.gui.open"), NationsViewPayload.WARN));
            }
        }
        if (!any)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.events_none")));
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.events_closed"), NationsViewPayload.HEADER));
        final List<GameEvent> closed = new ArrayList<>();
        for (int i = state().events.size() - 1; i >= 0 && closed.size() < RECENT; i--)
        {
            final GameEvent e = state().events.get(i);
            if (!e.open() && self.id.equals(e.playerNation))
            {
                closed.add(e);
            }
        }
        if (closed.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.events_none")));
        }
        for (final GameEvent e : closed)
        {
            rows.add(new Row(Component.translatable("colonynations.gui.event_closed_line", String.valueOf(e.closedDay),
                Component.translatable(Events.titleKey(e.type)), DiplomacyService.name(state().nation(e.nation)), outcomeName(e)), "event:" + e.id,
                Component.translatable("colonynations.gui.open"), NationsViewPayload.PLAIN));
        }
    }

    private Component outcomeName(final GameEvent e)
    {
        return switch (e.state)
        {
            case CANCELLED -> Component.translatable("colonynations.gui.event_cancelled");
            case DEFAULTED -> Component.translatable("colonynations.gui.event_defaulted", choiceText(e, e.choice));
            default -> choiceText(e, e.choice);
        };
    }

    private Component choiceText(final GameEvent e, final String choice)
    {
        return choice == null ? Component.literal("-") : Component.translatable(Events.choiceKey(e.type, choice), service.events().names(e));
    }

    private void event(final List<Row> rows, final ServerPlayer player, final GameEvent e)
    {
        final long day = state().day;
        final EventDef def = service.content().events.get(e.type);
        rows.add(Row.line(Component.translatable("colonynations.gui.event_from", DiplomacyService.name(state().nation(e.nation)),
            String.valueOf(e.startDay)), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.event." + e.type + ".text", service.events().names(e))));
        if (!e.open() || def == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gui.event_outcome", outcomeName(e)), NationsViewPayload.HEADER));
            for (final LedgerEntry l : e.outcome)
            {
                rows.add(Row.line(service.events().line(new Events.Line(l.key, l.args, 0))));
            }
            rows.add(new Row(Component.translatable("colonynations.gui.events_back"), "events", Component.translatable("colonynations.gui.open"),
                NationsViewPayload.PLAIN));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gui.event_days", String.valueOf(Math.max(0, e.dueDay - day)),
            choiceText(e, def.defaultChoice)), NationsViewPayload.WARN));
        final EventService.EventWorld world = service.events().new EventWorld(player);
        for (final EventDef.Choice c : def.choices)
        {
            final List<Events.Shortfall> lack = Events.shortfall(state(), service.content(), e, c, world);
            if (lack.isEmpty())
            {
                rows.add(new Row(choiceText(e, c.id), "evchoose:" + e.id + ":" + c.id, Component.translatable("colonynations.gui.event_choose"),
                    NationsViewPayload.HEADER));
            }
            else
            {
                final Events.Shortfall s = lack.get(0);
                rows.add(Row.line(Component.translatable("colonynations.gui.event_cannot", choiceText(e, c.id), EventService.resName(s.resource()),
                    String.valueOf(s.need()), String.valueOf(s.have())), NationsViewPayload.WARN));
            }
            for (final Events.Line l : Events.preview(state(), service.content(), e, c, world, EventService.rules(), day))
            {
                rows.add(Row.line(Component.literal("   ").append(service.events().line(l)),
                    l.tone() > 0 ? NationsViewPayload.GOOD : l.tone() < 0 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            }
        }
    }
}
