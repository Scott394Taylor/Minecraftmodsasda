package com.aexm.colonynations.command;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.ReligionService;
import com.aexm.colonynations.core.ServiceKeeper;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.religion.Conquests;
import com.aexm.colonynations.religion.FaithRelations;
import com.aexm.colonynations.religion.HolyWars;
import com.aexm.colonynations.religion.Missions;
import com.aexm.colonynations.religion.Pilgrimages;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionDay;
import com.aexm.colonynations.religion.ReligionPolicies;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Services;
import com.aexm.colonynations.religion.StateReligions;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.settlement.Settlement;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;
import java.util.Map;

/**
 * {@code /colonynations religion ...} (Religion, spec 07, Phase 1; admin, docs/religion/design.md section 9.3): a
 * faction's state religion, policy, share and Stability term with its settlements' make-up; one settlement; the number
 * of citizens with a record; run today's religion day now; set a faction's state religion; Phase 4a: list missions and
 * congregations, send a mission or found a congregation for a faction; Phase 4b: taken settlements and policy changes;
 * Phase 5a: religion between factions (friction, incidents, the bloc).
 */
public final class ReligionCommands
{
    private ReligionCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("religion").requires(s -> s.hasPermission(2))
            .then(Commands.literal("faction").then(Commands.argument("faction", StringArgumentType.word()).executes(ReligionCommands::faction)))
            .then(Commands.literal("town").then(Commands.argument("id", StringArgumentType.word()).executes(ReligionCommands::town)))
            .then(Commands.literal("citizens").executes(ReligionCommands::citizens))
            .then(Commands.literal("now").executes(ReligionCommands::now))
            .then(Commands.literal("set").then(Commands.argument("faction", StringArgumentType.word())
                .then(Commands.argument("tradition", StringArgumentType.word()).executes(ReligionCommands::set))))
            .then(Commands.literal("missions").executes(ReligionCommands::missions))
            .then(Commands.literal("mission").then(Commands.argument("faction", StringArgumentType.word())
                .then(Commands.argument("settlement", StringArgumentType.word()).executes(ctx -> send(ctx, false)))))
            .then(Commands.literal("congregation").then(Commands.argument("faction", StringArgumentType.word())
                .then(Commands.argument("settlement", StringArgumentType.word()).executes(ctx -> send(ctx, true)))))
            .then(Commands.literal("conquests").executes(ReligionCommands::conquests))
            .then(Commands.literal("relations").executes(ctx -> relations(ctx, false))
                .then(Commands.argument("faction", StringArgumentType.word()).executes(ctx -> relations(ctx, true))))
            .then(Commands.literal("policy").then(Commands.argument("faction", StringArgumentType.word()).executes(ReligionCommands::policies)
                .then(Commands.argument("policy", StringArgumentType.word()).executes(ReligionCommands::policy))))
            .then(Commands.literal("pilgrimages").executes(ReligionCommands::pilgrimages))
            .then(Commands.literal("holywar").executes(ctx -> holyWars(ctx, false))
                .then(Commands.argument("faction", StringArgumentType.word()).executes(ctx -> holyWars(ctx, true))))
            .then(Commands.literal("reform").then(Commands.argument("faction", StringArgumentType.word()).executes(ReligionCommands::reformInfo)
                .then(Commands.argument("tradition", StringArgumentType.word()).executes(ReligionCommands::reform))));
    }

    /** Phase 5a part 3 (design 22): each tradition's pilgrimage centres (weight, holder) and who goes there. */
    private static int pilgrimages(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        say(ctx, "colonynations.command.religion.pilgrimages", String.join(", ", Pilgrimages.providers()));
        for (final String t : new java.util.TreeSet<>(svc.content().traditions.keySet()))
        {
            for (final Pilgrimages.Destination d : Pilgrimages.destinations(svc.state(), t))
            {
                final Settlement s = svc.state().settlement(d.settlementId());
                final java.util.List<String> who = Pilgrimages.visitors(svc.state(), d.settlementId());
                final StringBuilder names = new StringBuilder();
                for (final String f : who)
                {
                    names.append(names.length() == 0 ? "" : ", ").append(svc.state().nation(f) == null ? f : svc.state().nation(f).name);
                }
                say(ctx, "colonynations.command.religion.pilgrimage_line", ReligionService.name(svc, t), s == null ? d.settlementId() : s.name,
                    nationName(svc, d.factionId()), r1(d.weight()), names.length() == 0 ? "-" : names.toString());
            }
        }
        return 1;
    }

    /** Phase 5a part 2 (design 8.3, 21.1): the holy wars held today (all, or those a faction holds or faces). */
    private static int holyWars(final CommandContext<CommandSourceStack> ctx, final boolean one)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null || !one ? null : nation(ctx, svc);
        if (svc == null || one && n == null)
        {
            return 0;
        }
        final java.util.List<Grievance> list = HolyWars.of(svc.state(), n == null ? null : n.id, svc.state().day);
        say(ctx, "colonynations.command.religion.holy_wars", list.size());
        for (final Grievance g : list)
        {
            say(ctx, "colonynations.command.religion.holy_war_line", nationName(svc, g.holder), nationName(svc, g.target), g.until);
        }
        return 1;
    }

    /** Phase 5a part 2 (design 9.4, 21.2): the faction's state religion, a running reform, the cost and the chance. */
    private static int reformInfo(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : nation(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final ReligionRecord.State st = svc.state().religion.state(n.id);
        final double approval = StateReligions.approval(svc.content(), n);
        say(ctx, "colonynations.command.religion.reform", DiplomacyService.name(n),
            st == null || st.religion == null ? Component.literal("-") : ReligionService.name(svc, st.religion),
            r1(StateReligions.settings.reformInfluence()), approval >= 1 ? Component.translatable("colonynations.gov.policies.decree")
                : Component.translatable("colonynations.gov.policies.vote", r1(approval * 100)), StateReligions.TRANSITION_DAYS);
        if (st != null && st.reformTo != null)
        {
            say(ctx, "colonynations.command.religion.reform_pending", DiplomacyService.name(n), ReligionService.name(svc, st.reformTo), st.reformEnd);
        }
        return 1;
    }

    /** Phase 5a part 2 (admin, until the Phase 5b tab): a player faction puts a change of state religion to its leader or council. */
    private static int reform(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : nation(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final String t = StringArgumentType.getString(ctx, "tradition");
        final StateReligions.Result r = ReligionService.reform(svc, n, t);
        final Component name = svc.content().traditions.containsKey(t) ? ReligionService.name(svc, t) : Component.literal(t);
        if (r.failure() != null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.religion.reform.fail." + r.failure().id(), DiplomacyService.name(n), name));
            return 0;
        }
        say(ctx, "colonynations.religion.reform." + r.outcome().id(), DiplomacyService.name(n), name, r1(100 * r.approval()),
            StateReligions.TRANSITION_DAYS);
        return r.passed() ? 1 : 0;
    }

    private static NationsService service(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get() || !Religion.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.religion.off"));
            return null;
        }
        return NationsService.of(ctx.getSource().getServer());
    }

    private static void say(final CommandContext<CommandSourceStack> ctx, final String key, final Object... args)
    {
        final Object[] text = new Object[args.length];
        for (int i = 0; i < args.length; i++)
        {
            text[i] = args[i] instanceof Component ? args[i] : String.valueOf(args[i]);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(key, text), false);
    }

    private static String r1(final double v)
    {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static Nation nation(final CommandContext<CommandSourceStack> ctx, final NationsService svc)
    {
        final String id = StringArgumentType.getString(ctx, "faction");
        final Nation n = svc.state().nation(id);
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
        }
        return n;
    }

    private static int faction(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : nation(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final ReligionRecord.State st = svc.state().religion.state(n.id);
        if (st == null || st.religion == null)
        {
            say(ctx, "colonynations.command.religion.none", DiplomacyService.name(n));
            return 1;
        }
        say(ctx, "colonynations.command.religion.faction", DiplomacyService.name(n), ReligionService.name(svc, st.religion),
            ReligionService.type(svc, st.religion), Component.translatable("colonynations.religion.policy." + st.policy),
            r1(100 * st.share), r1(st.stability));
        if (!st.customs.isEmpty())
        {
            // Phase 2b (design 15): the customs kept today and their faction-wide shifts.
            final net.minecraft.network.chat.MutableComponent names = Component.empty();
            for (int i = 0; i < st.today.size(); i++)
            {
                names.append(i == 0 ? Component.empty() : Component.literal(", "))
                    .append(Component.translatable("colonynations.religion.custom." + st.today.get(i)));
            }
            say(ctx, st.today.isEmpty() ? "colonynations.command.religion.customs_quiet" : "colonynations.command.religion.customs", names,
                r1(st.customs.getOrDefault("stability", 0.0)), r1(st.customs.getOrDefault("legitimacy", 0.0)), r1(st.devotion));
        }
        for (final Settlement s : Factions.holdings(svc.state(), n))
        {
            townLine(ctx, svc, s);
        }
        return 1;
    }

    private static void townLine(final CommandContext<CommandSourceStack> ctx, final NationsService svc, final Settlement s)
    {
        final ReligionRecord.Town t = svc.state().religion.town(s.id);
        if (t == null)
        {
            return;
        }
        final MutableComponent make = Component.empty();
        final MutableComponent dev = Component.empty();
        boolean first = true;
        for (final Map.Entry<String, Integer> e : t.counts.entrySet())
        {
            if (!first)
            {
                make.append(", ");
                dev.append(", ");
            }
            first = false;
            make.append(ReligionService.name(svc, e.getKey())).append(" " + e.getValue());
            dev.append(r1(t.devotion.getOrDefault(e.getKey(), 0.0)));
        }
        say(ctx, "colonynations.command.religion.town", s.name + " (" + s.id + ")", t.people, make, dev);
        // Phase 3: conversions at the last dawn (design 17).
        if (t.converts != null && !t.converts.isEmpty())
        {
            final MutableComponent conv = Component.empty();
            boolean firstConv = true;
            for (final Map.Entry<String, Integer> e : t.converts.entrySet())
            {
                final int bar = e.getKey().indexOf('>');
                if (bar < 0)
                {
                    continue;
                }
                if (!firstConv)
                {
                    conv.append(", ");
                }
                firstConv = false;
                conv.append(Component.translatable("colonynations.command.religion.convert", ReligionService.name(svc, e.getKey().substring(0, bar)),
                    ReligionService.name(svc, e.getKey().substring(bar + 1)), e.getValue()));
            }
            say(ctx, "colonynations.command.religion.converts", conv);
        }
        // Phase 4a: missions in this town and congregations standing here (design 18).
        final ReligionRecord rec = svc.state().religion;
        for (final ReligionRecord.Mission m : rec.missions)
        {
            if (s.id.equals(m.target))
            {
                say(ctx, "colonynations.command.religion.mission_here", nationName(svc, m.faction), ReligionService.name(svc, m.tradition),
                    m.end - svc.state().day);
            }
        }
        for (final ReligionRecord.Congregation g : rec.congregations)
        {
            if (s.id.equals(g.settlement))
            {
                say(ctx, "colonynations.command.religion.congregation_here", nationName(svc, g.faction), ReligionService.name(svc, g.tradition), g.day);
            }
        }
        // Phase 4b: who took this town and when (design 19.1).
        final ReligionRecord.Conquest taken = rec.conquests.get(s.id);
        if (taken != null)
        {
            say(ctx, taken.occupied ? "colonynations.command.religion.conquest_occupied" : "colonynations.command.religion.conquest_ceded",
                s.name, nationName(svc, taken.holder), taken.from == null ? "-" : nationName(svc, taken.from), svc.state().day - taken.day,
                Component.translatable("colonynations.religion.policy." + policyOf(rec, taken.holder)), taken.risings);
        }
        // Phase 2a: each built temple of a real colony and its clergy with their titles (design 4.2).
        for (final ReligionService.TempleView v : ReligionService.templeViews(svc, s))
        {
            final MutableComponent who = Component.empty();
            for (int i = 0; i < v.clergy().size(); i++)
            {
                who.append(i == 0 ? Component.empty() : Component.literal(", ")).append(v.clergy().get(i));
            }
            say(ctx, v.clergy().isEmpty() ? "colonynations.command.religion.temple_empty" : "colonynations.command.religion.temple",
                v.level(), who);
        }
        // Phase 2b part 2: a real colony's services today and its adherents' happiness factor (design section 16).
        final Services.Today today = Services.today(svc.state(), svc.content(), Religion.settings, s);
        if (today.religion() != null && s.state == com.aexm.colonynations.settlement.SettlementState.REAL && !ServiceKeeper.hookActive())
        {
            say(ctx, "colonynations.command.religion.services_unhooked");
        }
        else if (today.religion() != null)
        {
            final Services.Window w = today.window();
            final String plain = String.format(Locale.ROOT, "%.2f", Services.factor(today, false));
            final String relief = String.format(Locale.ROOT, "%.2f", Services.factor(today, true));
            if (w.share() > 0)
            {
                say(ctx, "colonynations.command.religion.services", clock(w.start()), clock(w.end()), r1(w.share() * 100), plain, relief);
            }
            else
            {
                say(ctx, "colonynations.command.religion.services_none", plain, relief);
            }
            final com.minecolonies.api.colony.IColony colony = RealColonies.colony(s);
            if (colony != null)
            {
                final int[] a = ServiceKeeper.attending(svc, colony);
                say(ctx, "colonynations.command.religion.attending", a[0], a[1]);
            }
        }
    }

    /** A tick of MineColonies' day as a clock time: tick 0 is 06:00. */
    private static String clock(final long tick)
    {
        final long t = Math.floorMod(tick, Services.DAY_TICKS);
        return String.format(Locale.ROOT, "%02d:%02d", (6 + t / 1000) % 24, t % 1000 * 60 / 1000);
    }

    private static int town(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "id");
        final Settlement s = svc.state().settlement(id);
        if (s == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        townLine(ctx, svc, s);
        return 1;
    }

    private static int citizens(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        say(ctx, "colonynations.command.religion.citizens", svc.state().religion.faiths.size());
        return 1;
    }

    private static int now(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final ReligionDay.Result r = ReligionService.run(svc);
        say(ctx, "colonynations.command.religion.ran", r.towns(), r.citizens(), r.changes().size());
        return 1;
    }

    private static Object nationName(final NationsService svc, final String id)
    {
        final Nation n = svc.state().nation(id);
        return n == null ? id : DiplomacyService.name(n);
    }

    /** Phase 4a: every mission out and every standing congregation (design 18). */
    private static int missions(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final ReligionRecord rec = svc.state().religion;
        say(ctx, "colonynations.command.religion.missions", rec.missions.size(), rec.congregations.size());
        for (final ReligionRecord.Mission m : rec.missions)
        {
            final Settlement t = svc.state().settlement(m.target);
            say(ctx, "colonynations.command.religion.mission_line", m.id, nationName(svc, m.faction), ReligionService.name(svc, m.tradition),
                t == null ? m.target : t.name, m.from == null ? "-" : m.from, m.end - svc.state().day);
        }
        for (final ReligionRecord.Congregation g : rec.congregations)
        {
            final Settlement t = svc.state().settlement(g.settlement);
            say(ctx, "colonynations.command.religion.congregation_line", g.id, nationName(svc, g.faction), ReligionService.name(svc, g.tradition),
                t == null ? g.settlement : t.name, g.day);
        }
        return 1;
    }

    private static String policyOf(final ReligionRecord rec, final String faction)
    {
        final ReligionRecord.State st = rec.state(faction);
        return st == null || st.policy == null ? Religion.TOLERATION : st.policy;
    }

    /** Phase 4b: every settlement counted as taken, by whom, since when, and its risings (design 19.1). */
    private static int conquests(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final ReligionRecord rec = svc.state().religion;
        final long day = svc.state().day;
        say(ctx, "colonynations.command.religion.conquests", rec.conquests.size());
        for (final ReligionRecord.Conquest c : rec.conquests.values())
        {
            final Settlement t = svc.state().settlement(c.settlement);
            say(ctx, c.occupied ? "colonynations.command.religion.conquest_occupied" : "colonynations.command.religion.conquest_ceded",
                t == null ? c.settlement : t.name, nationName(svc, c.holder), c.from == null ? "-" : nationName(svc, c.from), day - c.day,
                Component.translatable("colonynations.religion.policy." + policyOf(rec, c.holder)), c.risings);
        }
        return 1;
    }

    /**
     * Phase 5a: pairs with religious friction or a shared-faith or friction modifier, the incidents remembered for the
     * religious casus belli, and with a faction its religious bloc (design 8, 20).
     */
    private static int relations(final CommandContext<CommandSourceStack> ctx, final boolean one)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null || !one ? null : nation(ctx, svc);
        if (svc == null || one && n == null)
        {
            return 0;
        }
        final ReligionRecord rec = svc.state().religion;
        final long day = svc.state().day;
        say(ctx, "colonynations.command.religion.relations", rec.friction.size(), rec.incidents.size());
        for (final Relation r : svc.state().relations.values())
        {
            if (n != null && !n.id.equals(r.a) && !n.id.equals(r.b))
            {
                continue;
            }
            final double f = rec.friction.getOrDefault(r.key(), 0.0);
            final double shared = FaithRelations.modifier(r, FaithRelations.SHARED_FAITH);
            final double friction = FaithRelations.modifier(r, FaithRelations.FRICTION);
            if (f != 0 || shared != 0 || friction != 0)
            {
                say(ctx, "colonynations.command.religion.relation_line", nationName(svc, r.a), nationName(svc, r.b), r1(f), r1(shared), r1(friction));
            }
        }
        for (final ReligionRecord.Incident i : rec.incidents)
        {
            if (n != null && !n.id.equals(i.a) && !n.id.equals(i.b))
            {
                continue;
            }
            final Settlement t = i.settlement == null ? null : svc.state().settlement(i.settlement);
            say(ctx, "colonynations.command.religion.incident_line", i.day,
                Component.translatable("colonynations.religion.incident." + i.kind), nationName(svc, i.a), nationName(svc, i.b),
                t == null ? "" : " (" + t.name + ")");
        }
        if (n != null)
        {
            say(ctx, "colonynations.command.religion.bloc", DiplomacyService.name(n), r1(FaithRelations.bloc(svc.state(), n.id, day)));
        }
        return 1;
    }

    /** Phase 4b: the policies a faction may hold, the cost and the leader's or council's chance (design 6.3, 19.4). */
    private static int policies(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : nation(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final ReligionRecord.State st = svc.state().religion.state(n.id);
        final double approval = ReligionPolicies.approval(svc.content(), n);
        say(ctx, "colonynations.command.religion.policies", DiplomacyService.name(n),
            Component.translatable("colonynations.religion.policy." + (st == null || st.policy == null ? Religion.TOLERATION : st.policy)),
            r1(Conquests.settings.policyInfluence()), approval >= 1 ? Component.translatable("colonynations.gov.policies.decree")
                : Component.translatable("colonynations.gov.policies.vote", r1(approval * 100)));
        for (final String p : ReligionPolicies.allowed(n.government))
        {
            say(ctx, "colonynations.command.religion.policy_line", p, Component.translatable("colonynations.religion.policy." + p));
        }
        return 1;
    }

    /** Phase 4b (admin, until the Phase 5b tab): the faction puts a policy to its leader or council now. */
    private static int policy(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : nation(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final String p = StringArgumentType.getString(ctx, "policy");
        final ReligionPolicies.Result r = ReligionService.policy(svc, n, p);
        if (r.failure() != null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.religion.policy_change.fail." + r.failure().id(), DiplomacyService.name(n),
                ReligionPolicies.ALL.contains(p) ? Component.translatable("colonynations.religion.policy." + p) : Component.literal(p)));
            return 0;
        }
        say(ctx, "colonynations.religion.policy_change." + r.outcome().id(), DiplomacyService.name(n),
            Component.translatable("colonynations.religion.policy." + p), r1(100 * r.approval()));
        return r.changed() ? 1 : 0;
    }

    /** Phase 4a (admin, until the Phase 5b window): a faction sends a mission or founds a congregation now. */
    private static int send(final CommandContext<CommandSourceStack> ctx, final boolean congregation)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : nation(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Settlement target = svc.state().settlement(id);
        if (target == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final Missions.Check c = congregation ? ReligionService.congregation(svc, n, target) : ReligionService.mission(svc, n, target);
        if (!c.ok())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.religion.mission.fail." + c.failure().id(), DiplomacyService.name(n),
                target.name));
            return 0;
        }
        say(ctx, congregation ? "colonynations.command.religion.founded" : "colonynations.command.religion.sent", DiplomacyService.name(n),
            ReligionService.name(svc, c.tradition()), target.name);
        return 1;
    }

    private static int set(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : nation(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final String tradition = StringArgumentType.getString(ctx, "tradition");
        if (!ReligionService.set(svc, n.id, tradition))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.religion.unknown_tradition", tradition));
            return 0;
        }
        say(ctx, "colonynations.command.religion.set", DiplomacyService.name(n), ReligionService.name(svc, tradition));
        return 1;
    }
}
