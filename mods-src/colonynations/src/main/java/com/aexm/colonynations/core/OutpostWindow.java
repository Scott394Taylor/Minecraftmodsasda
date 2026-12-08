package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The hub's Outpost page (spec 05 Phase 3c part 2, docs/outposts/design.md 13), built on the server and sent as the
 * Nations window's rows. It is served only through {@link DiplomacyService#view}: the colony is the player's own
 * faction's (a colony manager), and it must be one of that faction's outposts. Requests: {@code out} (the page),
 * {@code out:outpost_wall:<id>}, {@code out:outpost_wall_resume:<id>}, {@code out:outpost_wall_check:<id>},
 * {@code out:outpost_charter:<id>}, {@code out:outpost_abandon:<id>} and {@code out:outpost_abandon_confirm:<id>} (the
 * same actions and checks as the Government page's Outposts rows; the last three Phase 5a part 3) and
 * {@code out:replan:<id>} (a new wall plan while nothing of the wall is built). Every action is checked again here; an id other than this outpost's is ignored.
 */
public final class OutpostWindow
{
    private OutpostWindow()
    {
    }

    public static boolean isAction(final String action)
    {
        return action.equals("out") || action.startsWith("out:");
    }

    public static NationsViewPayload view(final NationsService svc, final ServerPlayer player, final IColony colony, final Nation self,
                                          final Settlement s, final String request)
    {
        final WorldState state = svc.state();
        final Outposts.Settings set = NationsConfig.outpostSettings();
        if (!set.enabled() || !Outposts.isOutpost(s) || self == null || !self.id.equals(s.nation))
        {
            final Component no = Component.translatable(set.enabled() ? "colonynations.outpost.window.not_outpost" : "colonynations.outpost.fail.disabled");
            return new NationsViewPayload(colony.getID(), Component.translatable("colonynations.outpost.window.left_title"), List.of(Row.line(no)),
                Component.empty(), List.of(), no);
        }
        final OutpostRecord r = Outposts.record(state, s);
        final String[] q = request.split(":");
        final String verb = q.length > 1 ? q[1] : "";
        final boolean mine = q.length > 2 && q[2].equals(s.id);
        Component status = Component.empty();
        switch (verb)
        {
            case "outpost_wall", "outpost_wall_resume" -> status = mine ? svc.governments().raiseWall(player, self, s.id, verb.endsWith("_resume"))
                : Component.empty();
            case "outpost_wall_check" -> status = mine ? svc.governments().checkWall(player, self, s.id) : Component.empty();
            case "replan" -> status = mine ? replan(svc, player, self, s, r) : Component.empty();
            case "outpost_charter" -> status = mine ? svc.governments().charterOutpost(player, self, s.id) : Component.empty();
            case "outpost_abandon", "outpost_abandon_confirm" -> status = mine
                ? svc.governments().abandonOutpost(player, self, s.id, verb.endsWith("_confirm")) : Component.empty();
            default -> {
            }
        }
        if (!Outposts.isOutpost(s))
        {
            // Chartered just now (Phase 5a part 3): the page of an outpost no longer applies; the status says what happened.
            return new NationsViewPayload(colony.getID(), Component.translatable("colonynations.outpost.window.left_title"), List.of(Row.line(status)),
                Component.empty(), List.of(), status);
        }

        final List<Row> left = new ArrayList<>();
        left.add(Row.line(Component.translatable("colonynations.outpost.window.buildings", String.valueOf(Outposts.huts(state, s)),
            String.valueOf(set.buildingCap())), NationsViewPayload.HEADER));
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            final Outposts.Hut h = OutpostColonies.hut(b);
            if (Outposts.counts(h.type(), h.child()) && b.getBuildingType() != null)
            {
                left.add(Row.line(Component.translatable("colonynations.outpost.window.building",
                    Component.translatable(b.getBuildingType().getTranslationKey()), String.valueOf(b.getBuildingLevel()),
                    String.valueOf(Outposts.levelCap(svc.content(), self.government, h.type(), set)))));
            }
        }
        left.add(Row.line(Component.translatable("colonynations.outpost.window.garrison_header"), NationsViewPayload.HEADER));
        left.add(Row.line(Component.translatable("colonynations.outpost.window.garrison", String.valueOf(r == null ? 0 : Math.max(0, r.guards)),
            String.valueOf(Math.max(0, s.population)), String.valueOf(Outposts.populationCap(s)))));

        final List<Row> right = new ArrayList<>();
        final Settlement parent = r == null || r.parent == null ? null : state.settlement(r.parent);
        right.add(Row.line(Component.translatable("colonynations.outpost.window.parent", parent == null ? "-" : parent.name)));
        right.add(Row.line(Component.translatable("colonynations.outpost.window.wall_header"), NationsViewPayload.HEADER));
        svc.governments().wallRows(right, player, self, s, r, "out:");
        if (r != null && r.wall != null && !OutpostWalls.built(r.wall) && player != null
            && Outposts.mayCharter(self, player.getStringUUID()))
        {
            right.add(Row.button(Component.translatable("colonynations.outpost.window.replan_line", s.name), "out:replan:" + s.id,
                Component.translatable("colonynations.outpost.window.replan")));
        }
        right.add(Row.line(Component.translatable("colonynations.outpost.window.supply_header"), NationsViewPayload.HEADER));
        if (r != null && r.supplyDays >= 0)
        {
            right.add(Row.line(Component.translatable("colonynations.gov.outposts.supply", fmt2(r.supplyDays), fmt2(r.morale), fmt2(r.readiness),
                r.cutOff ? Component.translatable("colonynations.outpost.supply.state_cut", String.valueOf(r.cutOffDays))
                    : Component.translatable("colonynations.outpost.supply.state_connected", s.connectivity < 0 ? "-" : fmt2(s.connectivity))),
                r.cutOff ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            final double perDay = r.cutOff || parent == null ? 0
                : svc.content().outpostForm(self.government).sendCap(svc.content().outpostRules().supply)
                    * Math.max(0, Math.min(100, s.connectivity < 0 ? 100 : s.connectivity)) / 100.0;
            right.add(Row.line(Component.translatable("colonynations.outpost.window.food", fmt2(perDay))));
        }
        else
        {
            right.add(Row.line(Component.translatable("colonynations.outpost.window.supply_unknown")));
        }
        // Phase 5a part 3 (design 9.3, 9.4, D-O99): charter and abandon, as on the Government page's Outposts list.
        final int before = right.size();
        svc.governments().fateRows(right, player, self, s, r, "out:");
        if (right.size() > before)
        {
            right.add(before, Row.line(Component.translatable("colonynations.outpost.window.fate_header"), NationsViewPayload.HEADER));
        }
        if (NationsConfig.territory())
        {
            final double reach = TerritoryInputs.outpostReach(svc.content(), self, s, NationsConfig.territoryParams(), NationsConfig.driveParams());
            if (reach >= 0)
            {
                right.add(Row.line(Component.translatable("colonynations.outpost.window.influence", fmt1(reach), fmt1(reach * 2))));
            }
        }
        // Phase 5b (design 12.1, 13): the codex of the faction's outpost form.
        GovernmentService.formRows(svc.content(), self.government, left);
        return new NationsViewPayload(colony.getID(), Component.translatable("colonynations.outpost.window.left_title"), left,
            Component.translatable("colonynations.outpost.window.right_title", s.name), right, status);
    }

    /** "Re-plan wall": the Sovereign or a Lord, while nothing of the wall is built ({@link OutpostWalls#request}). */
    private static Component replan(final NationsService svc, final ServerPlayer player, final Nation self, final Settlement s, final OutpostRecord r)
    {
        if (player == null || !Outposts.mayCharter(self, player.getStringUUID()))
        {
            return Component.translatable("colonynations.outpost.window.replan_rank");
        }
        if (r == null || !OutpostWalls.request(svc, s.id))
        {
            return Component.translatable("colonynations.outpost.window.replan_refused", s.name);
        }
        return Component.translatable("colonynations.outpost.window.replan_started", s.name);
    }

    private static String fmt1(final double v)
    {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String fmt2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
