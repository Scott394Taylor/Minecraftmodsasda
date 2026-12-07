package com.aexm.colonynations.core;

import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.CoreBuildings;
import com.aexm.colonynations.capital.CoreView;
import com.aexm.colonynations.data.CoreUnlockDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Capitals Phase 5 part 3 (docs/capitals/design.md 9.2 and 15.15): the Core Buildings view as rows, from the pure
 * {@link CoreView}. Shown on the own faction's capital page of the Faction panel (with the Sovereign's "Demolish") and,
 * read-only, on the Core Buildings tab of the Palace and of every core hut ({@code capitalhut/CoreInfoModule}).
 * Demolishing takes two presses: "Demolish" asks, "Confirm" on the next page does it ({@link #ASKING}).
 */
public final class CoreViews
{
    /** The Faction panel page (not one of the tab buttons; reached from the capital's row in the Settlements tab). */
    public static final String TAB = "capital";
    /** Actions of the page, after {@link CapitalService#ACTION}: {@code core:ask:<slot>:<type>}, {@code core:demolish:<slot>:<type>}, {@code core:cancel}. */
    public static final String SUB = "core:";

    /** Viewer UUID -> "slot:type" they pressed "Demolish" on (memory only; any other page action clears it). */
    private static final Map<String, String> ASKING = new ConcurrentHashMap<>();

    private CoreViews()
    {
    }

    static void clear()
    {
        ASKING.clear();
    }

    /**
     * The view's rows for {@code n}. {@code uuid} is the viewer (null on a hut's tab); {@code actions} adds the buttons
     * (the Faction panel only). Nothing is added while core buildings are off.
     */
    public static void rows(final NationsService svc, final List<Row> rows, final String uuid, final Nation n, final boolean actions)
    {
        final WorldState state = svc.state();
        final CoreView.View v = CoreView.of(state, svc.content(), n, uuid, state.day, CoreBuildingKeeper.modulesOff());
        if (v == null)
        {
            rows.add(Row.line(Component.translatable(CoreBuildings.settings.enabled() ? "colonynations.core.view.no_capital"
                : CoreBuildings.Check.DISABLED.key()), NationsViewPayload.WARN));
            return;
        }
        final Settlement cap = state.settlement(v.capital());
        rows.add(Row.line(Component.translatable("colonynations.core.view.header", cap == null ? v.capital() : cap.name, String.valueOf(v.used()),
            String.valueOf(v.slots())), NationsViewPayload.HEADER));
        final String asked = uuid == null ? null : ASKING.get(uuid);
        for (final CoreView.Slot s : v.slotList())
        {
            slot(rows, svc, v, s, state.day, actions && v.mayDemolish(), asked);
        }
        if (!v.others().isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.core.view.others_header"), NationsViewPayload.HEADER));
            for (final CapitalRecord.Core c : v.others())
            {
                final Settlement where = state.settlement(c.settlement);
                final String use = c.use == null || c.use.isEmpty() || CoreBuildings.SLOT.equals(c.use) ? "" : c.use;
                rows.add(Row.line(Component.translatable("colonynations.core.view.other", name(c.type), where == null ? c.settlement : where.name,
                    String.valueOf(c.level), use.isEmpty() ? Component.empty() : Component.translatable("colonynations.core.info." + use))));
            }
        }
        if (n.government == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.core.view.no_government")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.core.view.unlocks_header", Component.translatable("colonynations.government." + n.government),
            String.valueOf(v.unlocks().size())), NationsViewPayload.HEADER));
        if (v.unlocks().isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.core.view.none_unlocked")));
        }
        for (final CoreView.Unlock u : v.unlocks())
        {
            final CoreUnlockDef.Entry e = u.entry();
            rows.add(Row.line(Component.translatable("colonynations.core.view.unlock", Component.translatable(e.name == null ? "colonynations.core." + u.type() : e.name),
                Component.translatable("colonynations.core." + u.type() + ".desc")), u.check() == CoreBuildings.Check.OK ? NationsViewPayload.GOOD
                : NationsViewPayload.PLAIN));
            rows.add(Row.line(Component.translatable("colonynations.core.view.unlock_cost", fmt(u.def() == null ? 0 : u.def().fee), fmt(u.firstFee()),
                fmt(u.upkeepPerLevel()), Component.translatable(u.check().key()))));
            if (e.note != null && !e.note.isEmpty())
            {
                rows.add(Row.line(Component.translatable("colonynations.core.view.unlock_note", Component.translatable(e.note),
                    Component.translatable("colonynations.core.view.status." + (e.status == null ? "supported" : e.status)))));
            }
        }
    }

    private static void slot(final List<Row> rows, final NationsService svc, final CoreView.View v, final CoreView.Slot s, final long day,
                             final boolean demolish, final String asked)
    {
        final String no = String.valueOf(s.slot() + 1);
        if (s.empty())
        {
            rows.add(Row.line(s.cooling(day) ? Component.translatable("colonynations.core.view.slot_cooling", no, String.valueOf(s.freeDay()))
                : Component.translatable("colonynations.core.view.slot_free", no), s.cooling(day) ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            return;
        }
        final CapitalRecord.Core c = s.core();
        final Component text = c.level <= 0
            ? Component.translatable("colonynations.core.view.slot_unbuilt", no, name(c.type))
            : Component.translatable("colonynations.core.view.slot_built", no, name(c.type), String.valueOf(c.level), String.valueOf(c.workers),
                String.valueOf(s.staff()), fmt(c.k), fmt(s.upkeep()));
        final String key = s.slot() + ":" + c.type;
        rows.add(demolish && !key.equals(asked)
            ? new Row(text, CapitalService.ACTION + SUB + "ask:" + key, Component.translatable("colonynations.core.view.demolish"), NationsViewPayload.GOOD)
            : Row.line(text, NationsViewPayload.GOOD));
        rows.add(Row.line(s.effects().isEmpty() ? Component.translatable("colonynations.core.view.effects_none")
            : Component.translatable("colonynations.core.view.effects", effects(s.effects()))));
        if (demolish && key.equals(asked))
        {
            final boolean built = c.level > 0;
            rows.add(new Row(built
                ? Component.translatable("colonynations.core.view.demolish_ask", name(c.type), fmt(v.replaceCost()), no, String.valueOf(day + v.cooldownDays()))
                : Component.translatable("colonynations.core.view.demolish_ask_unbuilt", name(c.type)),
                CapitalService.ACTION + SUB + "demolish:" + key, Component.translatable("colonynations.core.view.confirm"), NationsViewPayload.WARN));
            rows.add(new Row(Component.translatable("colonynations.core.view.keep", name(c.type)), CapitalService.ACTION + SUB + "cancel",
                Component.translatable("colonynations.core.view.cancel"), NationsViewPayload.PLAIN));
        }
    }

    /**
     * A page action of viewer {@code uuid} after {@code core:} (design 9.2): "ask" remembers the slot, "demolish" needs
     * that ask and goes through {@link CoreHutKeeper#demolish}, "cancel" forgets it. Returns the status line.
     */
    static Component action(final NationsService svc, final net.minecraft.server.level.ServerPlayer player, final String uuid, final Nation n,
                            final String sub)
    {
        final String asked = ASKING.remove(uuid);
        final String[] p = sub.split(":", 3);
        if (p.length == 3 && ("ask".equals(p[0]) || "demolish".equals(p[0])))
        {
            final int slot;
            try
            {
                slot = Integer.parseInt(p[1]);
            }
            catch (final NumberFormatException e)
            {
                return Component.translatable("colonynations.core.demolish.empty");
            }
            final CoreView.Demolish d = CoreView.demolish(svc.state(), n, uuid, slot, p[2]);
            if (d != CoreView.Demolish.OK)
            {
                return Component.translatable("colonynations.core.demolish." + d.name().toLowerCase(java.util.Locale.ROOT));
            }
            if ("ask".equals(p[0]))
            {
                ASKING.put(uuid, slot + ":" + p[2]);
                return Component.translatable("colonynations.core.demolish.asked", name(p[2]));
            }
            if (!(slot + ":" + p[2]).equals(asked))
            {
                return Component.translatable("colonynations.core.demolish.not_asked");
            }
            return CoreHutKeeper.demolish(svc, player, n, slot);
        }
        return Component.translatable("colonynations.core.demolish.cancelled");
    }

    private static Component name(final String type)
    {
        return Component.translatable("colonynations.core." + type);
    }

    /** "Legitimacy target +0.8, Pilgrimage destination +1" (at most four, in the data's order). */
    private static MutableComponent effects(final Map<String, Double> effects)
    {
        final MutableComponent out = Component.empty();
        int i = 0;
        for (final Map.Entry<String, Double> e : effects.entrySet())
        {
            if (i == 4)
            {
                out.append(Component.literal(", ..."));
                break;
            }
            final String key = e.getKey();
            final MutableComponent label = key.startsWith(CoreBuildings.OUT + ".")
                ? Component.translatable("colonynations.core.view.output", Component.translatable("colonynations.resource." + key.substring(CoreBuildings.OUT.length() + 1)))
                : Component.translatable("colonynations.core.effect." + key);
            out.append(i == 0 ? Component.empty() : Component.literal(", ")).append(label).append(Component.literal(" " + CoreView.value(key, e.getValue())));
            i++;
        }
        return out;
    }

    /** A hut's Core Buildings tab: its colony's faction id ("" for none) and the rows (no buttons). */
    public record Hut(String faction, List<Row> rows)
    {
    }

    /**
     * The rows of the Core Buildings tab of {@code building} (the Palace or a core hut): the view of the faction its
     * colony belongs to, read-only. Called by {@code capitalhut/CoreInfoModule} when MineColonies sends the building's view.
     */
    public static Hut hut(final com.minecolonies.api.colony.buildings.IBuilding building)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final com.minecolonies.api.colony.IColony colony = building == null ? null : building.getColony();
        final Settlement s = svc == null || colony == null ? null
            : com.aexm.colonynations.nation.PlayerNations.find(svc.state(), colony.getDimension().location().toString(), colony.getID());
        final Nation n = s == null || s.nation == null ? null : svc.state().nations.get(s.nation);
        if (n == null)
        {
            return new Hut("", List.of(Row.line(Component.translatable("colonynations.core.view.no_faction"))));
        }
        final List<Row> rows = new java.util.ArrayList<>();
        rows(svc, rows, null, n, false);
        return new Hut(n.id, rows.size() <= NationsViewPayload.MAX_ROWS ? rows : rows.subList(0, NationsViewPayload.MAX_ROWS));
    }

    static String fmt(final double v)
    {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.2f", v);
    }
}
