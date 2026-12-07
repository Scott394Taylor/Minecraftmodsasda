package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Devotion;
import com.aexm.colonynations.religion.Missions;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Religion Phase 5b part 2 (spec 07 section 6, "Clergy hut window: workers, missions in progress, congregation size,
 * upgrade path"; docs/religion/design.md section 25): the rows of the temple's own window tab, built on the server
 * when MineColonies serializes the building's view ({@code clergy/TempleInfoModule}) and only laid out by the client
 * ({@code ui/WindowTemple}).
 */
public final class TempleViews
{
    private TempleViews()
    {
    }

    /** The tab's rows for {@code temple}; one line when Religion is off or the colony is not a faction's real town. */
    public static List<Row> rows(final IBuilding temple)
    {
        final List<Row> rows = new ArrayList<>();
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get() || !Religion.settings.enabled())
        {
            rows.add(Row.line(Component.translatable("colonynations.command.religion.off")));
            return rows;
        }
        final NationsService svc = NationsService.current().orElse(null);
        final IColony colony = temple.getColony();
        final Settlement s = svc == null || colony == null ? null : settlementOf(svc.state(), colony);
        final Nation n = s == null ? null : svc.state().nation(s.nation);
        if (n == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.temple.no_faction")));
            return rows;
        }
        rows(svc, s, n, temple, rows);
        return rows.size() <= NationsViewPayload.MAX_ROWS ? rows : rows.subList(0, NationsViewPayload.MAX_ROWS);
    }

    private static void rows(final NationsService svc, final Settlement s, final Nation n, final IBuilding temple, final List<Row> rows)
    {
        final WorldState state = svc.state();
        final ReligionRecord.State st = state.religion == null ? null : state.religion.state(n.id);
        final String religion = st == null ? null : st.religion;
        final TraditionDef t = religion == null ? null : svc.content().traditions.get(religion);
        final int level = temple.getBuildingLevel();

        // Workers (design 4.1-4.2).
        final List<Component> clergy = ReligionService.clergyLines(svc, s, temple);
        rows.add(Row.line(Component.translatable("colonynations.temple.header", ReligionService.name(svc, religion), level), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.temple.clergy", clergy.size(), Temples.workers(level))));
        clergy.forEach(c -> rows.add(Row.line(Component.literal("  ").append(c))));
        if (level <= 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.temple.unbuilt"), NationsViewPayload.WARN));
        }

        // Congregation here: the state religion's adherents this temple's clergy serve (capacity 8 + 4 L each, design 3.2).
        final ReligionRecord.Town town = state.religion == null ? null : state.religion.town(s.id);
        final int adherents = town == null || religion == null ? 0 : town.counts.getOrDefault(religion, 0);
        final double devotion = town == null || religion == null ? 0 : town.devotion.getOrDefault(religion, 0.0);
        rows.add(Row.line(Component.translatable("colonynations.temple.congregation"), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.temple.adherents", adherents, ReligionService.name(svc, religion), s.name,
            r0(devotion))));
        rows.add(Row.line(Component.translatable("colonynations.temple.capacity", r0(Devotion.capacity(clergy.size(), level)))));

        // Missions in progress from this town, and the faction's congregations abroad (design 6.1-6.2).
        // The tradition's own titles (spec 07 section 2.1: never transplant "apostle"); null when it sends none.
        final TraditionDef.Role missionRow = t == null ? null : Missions.row(svc.content(), n, religion, false);
        final TraditionDef.Role apostleRow = t == null ? null : Missions.row(svc.content(), n, religion, true);
        final boolean missionaries = missionRow != null;
        final boolean apostles = apostleRow != null;
        rows.add(Row.line(Component.translatable("colonynations.temple.missions"), NationsViewPayload.HEADER));
        if (!missionaries)
        {
            rows.add(Row.line(Component.translatable("colonynations.temple.no_missionaries")));
        }
        int out = 0;
        if (state.religion != null)
        {
            for (final ReligionRecord.Mission m : state.religion.missions)
            {
                if (n.id.equals(m.faction) && s.id.equals(m.from) && m.end > state.day)
                {
                    out++;
                    final Settlement target = state.settlements.get(m.target);
                    rows.add(Row.line(Component.translatable("colonynations.rel.mission_line", target == null ? m.target : target.name, m.end)));
                }
            }
        }
        if (missionaries)
        {
            rows.add(Row.line(Component.translatable("colonynations.temple.mission_slots", out, Missions.missionarySlots(level), title(missionRow))));
        }
        int congregations = 0;
        if (state.religion != null && apostles)
        {
            for (final ReligionRecord.Congregation g : state.religion.congregations)
            {
                if (n.id.equals(g.faction))
                {
                    congregations++;
                    final Settlement where = state.settlements.get(g.settlement);
                    final ReligionRecord.Town there = state.religion.town(g.settlement);
                    rows.add(Row.line(Component.translatable("colonynations.rel.congregation_line", where == null ? g.settlement : where.name,
                        there == null ? 0 : there.counts.getOrDefault(g.tradition, 0))));
                }
            }
            rows.add(Row.line(Component.translatable("colonynations.temple.congregations", congregations, Missions.apostleSlots(level), title(apostleRow))));
        }

        // Upgrade path (design 3.2, 4.1): clergy, adherents served when fully staffed, missionary and apostle slots.
        rows.add(Row.line(Component.translatable("colonynations.temple.upgrades"), NationsViewPayload.HEADER));
        for (int l = 1; l <= Temples.MAX_LEVEL; l++)
        {
            final int w = Temples.workers(l);
            final net.minecraft.network.chat.MutableComponent line = Component.translatable("colonynations.temple.level_line", l, w,
                r0(Devotion.capacity(w, l)));
            if (missionaries)
            {
                line.append(Component.translatable("colonynations.temple.level_places", title(missionRow), Missions.missionarySlots(l)));
            }
            if (apostles)
            {
                line.append(Component.translatable("colonynations.temple.level_places", title(apostleRow), Missions.apostleSlots(l)));
            }
            rows.add(Row.line(line, l == level ? NationsViewPayload.GOOD : NationsViewPayload.PLAIN));
        }
    }

    private static Settlement settlementOf(final WorldState state, final IColony colony)
    {
        final String dim = colony.getDimension().location().toString();
        for (final Settlement s : state.settlements.values())
        {
            if (s.colonyId == colony.getID() && dim.equals(s.dimension) && s.state == SettlementState.REAL)
            {
                return s;
            }
        }
        return null;
    }

    private static Component title(final TraditionDef.Role role)
    {
        return role == null || role.title == null ? Component.literal("-") : Component.translatable(role.title);
    }

    private static String r0(final double v)
    {
        return String.format(Locale.ROOT, "%.0f", v);
    }
}
