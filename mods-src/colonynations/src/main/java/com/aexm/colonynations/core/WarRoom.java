package com.aexm.colonynations.core;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.project.JointProject;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.Captives;
import com.aexm.colonynations.war.Demand;
import com.aexm.colonynations.war.Sieges;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Locale;

/**
 * Government Phase 5 (spec 01 section 5.4; design section 19.6): the War Room, on the Diplomacy tab of a foreign
 * faction's card in the Faction panel (the own card's five tab buttons are taken). It shows a waiting ultimatum, the
 * war with that faction (goal, war score, engagements, losses, strength estimate, allies, a running raid, a peace
 * offer; Phase 5 part 2: who holds each contested joint project, the towns held on each side and a capture under
 * way) and, for the viewer's Sovereign, the buttons: meet or refuse the ultimatum, accept or decline an offer, the
 * peace proposal composer, and declarations of war. Every button's action is checked again on the server
 * ({@link WarService#act}).
 */
final class WarRoom
{
    /** Action prefix of the War Room's buttons. */
    static final String PREFIX = "war:";
    /** Declarations offered at most. */
    private static final int MAX_DECLARATIONS = 6;

    private WarRoom()
    {
    }

    static void rows(final NationsService service, final List<Row> rows, final String uuid, final Nation own, final Nation n)
    {
        if (own == null || own == n || own.isAi() || !com.aexm.colonynations.config.NationsConfig.government())
        {
            return;
        }
        final WorldState state = service.state();
        final Content content = service.content();
        final Wars.Settings s = service.wars().settings();
        final long day = state.day;
        final boolean sovereign = WarService.maySpeakForWar(own, uuid);
        rows.add(Row.line(Component.translatable("colonynations.war_room.header"), NationsViewPayload.HEADER));
        if (!s.enabled() || !s.againstPlayers())
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.off")));
            return;
        }
        final Demand x = Wars.demand(state, n.id, own.id);
        if (x != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.demand", DiplomacyService.name(n), term(x.term), WarService.cbName(x.casusBelli),
                String.valueOf(x.until)), NationsViewPayload.WARN));
            if (sovereign)
            {
                rows.add(Row.button(Component.translatable("colonynations.war_room.meet", term(x.term)), PREFIX + "meet:" + x.id,
                    Component.translatable("colonynations.war_room.meet_button")));
                rows.add(Row.button(Component.translatable("colonynations.war_room.refuse"), PREFIX + "refuse:" + x.id,
                    Component.translatable("colonynations.war_room.refuse_button")));
            }
        }
        final War w = Wars.war(state, own.id, n.id);
        if (w != null)
        {
            war(service, rows, own, n, w, day, sovereign, content);
            return;
        }
        final com.aexm.colonynations.diplomacy.Relation r = state.relation(own.id, n.id);
        if (r != null && r.truceUntil > day)
        {
            rows.add(Row.line(Component.translatable("colonynations.war.truce", DiplomacyService.name(n), String.valueOf(r.truceUntil))));
        }
        if (!sovereign)
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.sovereign_only")));
            return;
        }
        final List<Wars.Option> options = Wars.declarable(state, content, own, n, day, s, MAX_DECLARATIONS);
        if (options.isEmpty())
        {
            final String why = Wars.check(state, content, own, n, null, "tribute", day, s, null);
            rows.add(Row.line(Component.translatable("colonynations.war_room.no_declaration",
                Component.translatable("colonynations.war.refused." + (why == null ? "goal" : why)))));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.war_room.declare_help")));
        for (final Wars.Option o : options)
        {
            rows.add(Row.button(Component.translatable("colonynations.war_room.declare", Component.translatable("colonynations.war_goal." + o.goal()),
                WarService.cbName(o.casusBelli())), PREFIX + "declare:" + (o.casusBelli() == null ? "none" : o.casusBelli()) + ":" + o.goal(),
                Component.translatable("colonynations.war_room.declare_button")));
        }
    }

    private static void war(final NationsService service, final List<Row> rows, final Nation own, final Nation n, final War w, final long day,
                            final boolean sovereign, final Content content)
    {
        final WorldState state = service.state();
        rows.add(Row.line(Component.translatable("colonynations.war_room.war", DiplomacyService.name(n),
            Component.translatable("colonynations.war_goal." + w.goal), WarService.cbName(w.casusBelli), String.valueOf(w.startDay),
            String.format(Locale.ROOT, "%+.1f", w.scoreFor(own.id)),
            Component.translatable(w.attacker.equals(own.id) ? "colonynations.war_room.side_attacker" : "colonynations.war_room.side_defender")),
            NationsViewPayload.WARN));
        final boolean attacker = w.attacker.equals(own.id);
        rows.add(Row.line(Component.translatable("colonynations.war_room.engagements", String.valueOf(w.battles), String.valueOf(w.sieges),
            String.valueOf(w.raids), String.valueOf(attacker ? w.casualtiesAttacker : w.casualtiesDefender),
            String.valueOf(attacker ? w.casualtiesDefender : w.casualtiesAttacker))));
        // Government Phase 7 (design section 23): captives between the two sides, whatever war they were taken in.
        rows.add(Row.line(Component.translatable("colonynations.war_room.captives", String.valueOf(Captives.held(state, own.id, n.id)),
            String.valueOf(Captives.held(state, n.id, own.id)))));
        // Phase 7 part 2 (design 24.3): a Sultanate's Janissary corps counts in its strength.
        if (n.gov != null && n.gov.janissaries > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.janissaries", String.valueOf(n.gov.janissaries),
                String.format(Locale.ROOT, "%.0f", n.gov.janissaryLoyalty))));
        }
        final List<String> ours = attacker ? w.attackerAllies : w.defenderAllies;
        final List<String> theirs = attacker ? w.defenderAllies : w.attackerAllies;
        final double mine = Wars.side(state, content, own, ours);
        final double them = Wars.side(state, content, n, theirs);
        rows.add(Row.line(Component.translatable("colonynations.war_room.strength", String.format(Locale.ROOT, "%.1f", mine),
            Component.translatable("colonynations.war_room.band." + band(mine, them)))));
        rows.add(Row.line(Component.translatable("colonynations.war_room.allies", names(state, ours), names(state, theirs))));
        if (w.raidSettlement != null)
        {
            final Settlement at = state.settlement(w.raidSettlement);
            rows.add(Row.line(Component.translatable("colonynations.war_room.raid", at == null ? "?" : at.name, String.valueOf(w.raidDay),
                String.valueOf(w.raidLost), String.valueOf(w.raidKilled)), NationsViewPayload.WARN));
        }
        final List<String> ourHold = w.heldBy(own.id);
        final List<String> theirHold = w.heldBy(n.id);
        if (!ourHold.isEmpty() || !theirHold.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.occupied", String.valueOf(ourHold.size()), String.valueOf(theirHold.size()))));
        }
        // Phase 5 part 2 (design 20): contested joint projects and taking their towns.
        for (final JointProject p : Sieges.objectives(state, w))
        {
            final String holder = p.heldBy == null ? "nobody" : p.heldBy.equals(own.id) ? "you" : "them";
            rows.add(Row.line(Component.translatable("colonynations.war_room.objective", ProjectService.name(p.type), town(state, p.town),
                Component.translatable("colonynations.war_room.held_by_" + holder))));
        }
        final String taking = service.wars().captureOf(own.id, n.id);
        if (taking != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.capture", town(state, taking),
                WarService.time(service.wars().captureHeld(taking)), WarService.time(com.aexm.colonynations.config.NationsConfig.WAR_CAPTURE_SECONDS.get())),
                NationsViewPayload.WARN));
        }
        else if (n.isAi())
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.capture_help",
                String.valueOf(com.aexm.colonynations.config.NationsConfig.WAR_CAPTURE_RADIUS.get()),
                WarService.time(com.aexm.colonynations.config.NationsConfig.WAR_CAPTURE_SECONDS.get()))));
        }
        if (w.hasOffer(day))
        {
            final Component winner = w.offerWinner == null ? Component.empty()
                : Component.translatable(w.offerWinner.equals(own.id) ? "colonynations.war_room.in_your_favour" : "colonynations.war_room.in_their_favour");
            if (own.id.equals(w.offerFrom))
            {
                rows.add(Row.line(Component.translatable("colonynations.war_room.own_offer", term(w.offerTerm), winner, String.valueOf(w.offerUntil))));
            }
            else
            {
                rows.add(Row.line(Component.translatable("colonynations.war_room.offer", DiplomacyService.name(n), term(w.offerTerm), winner,
                    String.valueOf(w.offerUntil)), NationsViewPayload.WARN));
                if (sovereign)
                {
                    rows.add(Row.button(Component.translatable("colonynations.war_room.accept"), PREFIX + "accept:" + w.id,
                        Component.translatable("colonynations.war_room.accept_button")));
                    rows.add(Row.button(Component.translatable("colonynations.war_room.decline"), PREFIX + "decline:" + w.id,
                        Component.translatable("colonynations.war_room.decline_button")));
                }
            }
        }
        if (!sovereign)
        {
            rows.add(Row.line(Component.translatable("colonynations.war_room.sovereign_only")));
            return;
        }
        if (w.hasOffer(day) && own.id.equals(w.offerFrom))
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.war_room.compose")));
        for (final String t : Wars.proposable(content))
        {
            if (Wars.WHITE_PEACE.equals(t))
            {
                rows.add(Row.button(Component.translatable("colonynations.war_room.propose_white", term(t)), PREFIX + "propose:" + w.id + ":" + t + ":none",
                    Component.translatable("colonynations.war_room.propose_button")));
                continue;
            }
            rows.add(Row.button(Component.translatable("colonynations.war_room.propose_us", term(t), DiplomacyService.name(n)),
                PREFIX + "propose:" + w.id + ":" + t + ":us", Component.translatable("colonynations.war_room.propose_button")));
            rows.add(Row.button(Component.translatable("colonynations.war_room.propose_them", term(t), DiplomacyService.name(n)),
                PREFIX + "propose:" + w.id + ":" + t + ":them", Component.translatable("colonynations.war_room.propose_button")));
        }
    }

    /** The enemy side's strength as a band against ours (an estimate, not the number). */
    static String band(final double mine, final double them)
    {
        if (mine <= 0)
        {
            return them <= 0 ? "even" : "much_stronger";
        }
        final double r = them / mine;
        return r < 2 / 3.0 ? "weaker" : r <= 1.5 ? "even" : r <= 3 ? "stronger" : "much_stronger";
    }

    private static Component town(final WorldState state, final String id)
    {
        final Settlement s = id == null ? null : state.settlement(id);
        return Component.literal(s == null || s.name == null ? "?" : s.name);
    }

    private static Component term(final String t)
    {
        return Component.translatable("colonynations.peace_term." + t);
    }

    private static Component names(final WorldState state, final List<String> ids)
    {
        if (ids.isEmpty())
        {
            return Component.translatable("colonynations.panel.none");
        }
        final MutableComponent out = Component.empty();
        for (int i = 0; i < ids.size(); i++)
        {
            if (i > 0)
            {
                out.append(", ");
            }
            out.append(DiplomacyService.name(state.nation(ids.get(i))));
        }
        return out;
    }
}
