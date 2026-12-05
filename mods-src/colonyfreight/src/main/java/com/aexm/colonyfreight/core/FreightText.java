package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.storage.Ledger;
import com.aexm.colonyfreight.storage.StockAdvice;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/** Text shared by the commands and the Dispatch tab, so both explain assignments the same way. */
public final class FreightText
{
    private FreightText()
    {
    }

    public static String seconds(final double ticks)
    {
        return String.format(Locale.ROOT, "%.1f", ticks / 20.0);
    }

    /** Phase 6: a short duration for ETAs: "45 s", "3 m 20 s", "1 h 5 m". */
    public static String duration(final long ticks)
    {
        final long secs = Math.max(0, Math.round(ticks / 20.0));
        if (secs < 60)
        {
            return secs + " s";
        }
        if (secs < 3600)
        {
            return (secs / 60) + " m" + (secs % 60 == 0 ? "" : " " + (secs % 60) + " s");
        }
        return (secs / 3600) + " h" + ((secs % 3600) / 60 == 0 ? "" : " " + (secs % 3600) / 60 + " m");
    }

    public static Component citizenName(final IColony colony, final int id)
    {
        final ICitizenData c = colony.getCitizenManager().getCivilian(id);
        return Component.literal(c == null ? "#" + id : c.getName());
    }

    /** "Name" for native picks, or "Name (Hauler, 3 stops, 182 blocks)" for Dispatcher assignments. */
    public static Component assignedTo(final IColony colony, final int id, final String note)
    {
        final Component name = citizenName(colony, id);
        if (note == null)
        {
            return name;
        }
        final String[] f = note.split("\\|");
        if (f.length < 4)
        {
            return name;
        }
        if ("manual".equals(f[0]))
        {
            return Component.translatable("colonyfreight.board.assigned_manual", name);
        }
        return Component.translatable("true".equals(f[3]) ? "colonyfreight.board.assigned_preempt" : "colonyfreight.board.assigned",
            name, Component.translatable("colonyfreight.spec." + f[0]), f[1], f[2]);
    }

    /** The item's display name for a registry id, or the id itself when unknown. */
    public static Component itemName(final String id)
    {
        final ResourceLocation rl = id == null ? null : ResourceLocation.tryParse(id);
        if (rl == null)
        {
            return Component.literal(String.valueOf(id));
        }
        return BuiltInRegistries.ITEM.getOptional(rl).map(item -> (Component) item.getDescription()).orElse(Component.literal(id));
    }

    public static Component place(final IColony colony, final long pos)
    {
        if (pos == 0L)
        {
            return Component.literal("-");
        }
        final IBuilding b = colony.getServerBuildingManager().getBuilding(BlockPos.of(pos));
        return b != null ? Component.translatable(b.getBuildingDisplayName()) : Component.literal(BlockPos.of(pos).toShortString());
    }

    /** "Racks: 12, 82% full; A 4, B 6, C 30 items". */
    public static Component stockSummary(final StockAdvice.Report r)
    {
        int a = 0;
        int b = 0;
        int c = 0;
        for (final char k : r.abc().values())
        {
            if (k == 'A')
            {
                a++;
            }
            else if (k == 'B')
            {
                b++;
            }
            else
            {
                c++;
            }
        }
        return Component.translatable("colonyfreight.stock.summary", r.racks(), r.fillPercent(), r.totals().size(), a, b, c);
    }

    public static Component advice(final StockAdvice.Advice a)
    {
        final String key = "colonyfreight.advice." + a.type().name().toLowerCase(java.util.Locale.ROOT);
        return switch (a.type())
        {
            case OVERFLOW -> Component.translatable(key, a.qty());
            case DEAD_STOCK -> Component.translatable(key, a.qty(), itemName(a.item()));
            default -> Component.translatable(key, a.qty(), itemName(a.item()), Component.translatable("colonyfreight.zone." + a.zone().key()));
        };
    }

    public static Component reservationIssue(final ColonyFreightData.ReservationIssue i)
    {
        return Component.translatable("colonyfreight.stock.over_reserved", BlockPos.of(i.rack()).toShortString(), i.shortBy(), itemName(i.item()));
    }

    public static Component countLine(final ColonyFreightData.CountLine l)
    {
        return Component.translatable(l.delta() < 0 ? "colonyfreight.count.missing" : "colonyfreight.count.arrived", l.day(),
            Math.abs(l.delta()), itemName(l.item()));
    }

    public static Component ledgerLine(final IColony colony, final Ledger.Entry e, final long now)
    {
        final String ago = seconds(now - e.tick());
        if (e.kind() == Ledger.Kind.COUNT)
        {
            return Component.translatable("colonyfreight.ledger.count", ago, e.qty(), itemName(e.item()));
        }
        if (e.kind() == Ledger.Kind.IN)
        {
            return Component.translatable("colonyfreight.ledger.in", ago, e.qty(), itemName(e.item()), e.task(), place(colony, e.to()));
        }
        final Component from = e.kind() == Ledger.Kind.OUT
            ? Component.translatable("colonyfreight.ledger.rack", BlockPos.of(e.from()).toShortString())
            : place(colony, e.from());
        return Component.translatable("colonyfreight.ledger.move", ago, e.qty(), itemName(e.item()), from, place(colony, e.to()),
            e.courier() < 0 ? Component.literal("-") : citizenName(colony, e.courier()));
    }

    /** Depot tab and command row, first line: item and state ("Oak Planks: order placed (urgent)"). */
    public static Component depotMain(final com.aexm.colonyfreight.building.DepotModule.Line l)
    {
        final Component state = Component.translatable("colonyfreight.depot.state." + l.action().name().toLowerCase(Locale.ROOT));
        return Component.translatable(l.urgent() ? "colonyfreight.depot.main_urgent" : "colonyfreight.depot.main", itemName(l.item()), state);
    }

    /** Second line: "On hand 100 / min 128 / max 640, ordered 576 (player rule)". */
    public static Component depotDetail(final com.aexm.colonyfreight.building.DepotModule.Line l)
    {
        return Component.translatable("colonyfreight.depot.detail", l.onHand(), l.min(), l.max(), l.inTransit(),
            Component.translatable(l.manual() ? "colonyfreight.depot.rule.manual" : "colonyfreight.depot.rule.auto"));
    }
}
