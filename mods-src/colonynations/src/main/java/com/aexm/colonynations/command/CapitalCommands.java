package com.aexm.colonynations.command;

import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.CapitalGenService;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.aexm.colonynations.core.CapitalService;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.settlement.Settlement;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code /colonynations capital ...} (Capitals, spec 08, Phase 1; docs/capitals/design.md 10.4): {@code info <faction>} and
 * {@code set <faction> <settlement>} for admins (permission 2); {@code select <settlement>} and {@code confirm} for a player
 * faction's Sovereign while the selection window is open (design 3.2).
 */
public final class CapitalCommands
{
    private CapitalCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("capital")
            .then(Commands.literal("info").requires(s -> s.hasPermission(2))
                .then(Commands.argument("faction", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                    NationsService.current().map(x -> List.copyOf(x.state().nations.keySet())).orElse(List.of()), b)).executes(CapitalCommands::info)))
            .then(Commands.literal("set").requires(s -> s.hasPermission(2))
                .then(Commands.argument("faction", StringArgumentType.word())
                    .then(Commands.argument("settlement", StringArgumentType.word()).executes(CapitalCommands::set))))
            .then(Commands.literal("select").requires(CommandSourceStack::isPlayer)
                .then(Commands.argument("settlement", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(own(c.getSource()), b))
                    .executes(CapitalCommands::select)))
            .then(Commands.literal("confirm").requires(CommandSourceStack::isPlayer).executes(CapitalCommands::confirm))
            .then(Commands.literal("show").requires(CommandSourceStack::isPlayer).executes(c -> show(c, null))
                .then(Commands.argument("faction", StringArgumentType.word()).executes(c -> show(c, StringArgumentType.getString(c, "faction")))))
            // Phase 5 (design 10.4): a faction's core buildings, slots and AI scores; "review" runs its AI review now (op 2).
            .then(Commands.literal("core").requires(s -> s.hasPermission(2))
                .then(Commands.argument("faction", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                        NationsService.current().map(x -> List.copyOf(x.state().nations.keySet())).orElse(List.of()), b))
                    .executes(c -> core(c, false))
                    .then(Commands.literal("review").executes(c -> core(c, true)))))
            // Phase 4 (design 10.4): paste one generated capital hut blueprint for review (op 2).
            .then(Commands.literal("preview").requires(s -> s.hasPermission(2))
                .then(Commands.argument("hut", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(previewNames(), b))
                    .then(Commands.argument("form", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                            previewForms(StringArgumentType.getString(c, "hut")), b))
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, CapitalHuts.MAX_LEVEL))
                            .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> preview(c, "medievaloak"))
                                .then(Commands.argument("theme", StringArgumentType.string())
                                    .suggests((c, b) -> SharedSuggestionProvider.suggest(themes(true), b))
                                    .executes(c -> preview(c, StringArgumentType.getString(c, "theme")))))))))
            // Phase 7 part 2 (design 15.22): runtime capital packs; status, or generate one for a named style pack (op 2).
            .then(Commands.literal("gen").requires(s -> s.hasPermission(2)).executes(CapitalCommands::genStatus)
                .then(Commands.argument("pack", StringArgumentType.string())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(stylePacks(), b))
                    .executes(CapitalCommands::gen)));
    }

    /** The shipped themes, then the style packs with a registered runtime pack ({@code quoted}: for suggestions). */
    private static List<String> themes(final boolean quoted)
    {
        final List<String> out = new ArrayList<>(CapitalHuts.PACKS.keySet());
        for (final com.ldtteam.structurize.storage.StructurePackMeta m : com.ldtteam.structurize.storage.StructurePacks.getPackMetas())
        {
            final String name = m.getName();
            if (name.startsWith(com.aexm.colonynations.capital.gen.GenPack.PREFIX) && !CapitalHuts.PACKS.containsValue(name))
            {
                final String source = name.substring(com.aexm.colonynations.capital.gen.GenPack.PREFIX.length());
                out.add(quoted ? quote(source) : source);
            }
        }
        return out;
    }

    /** The pack a preview theme names: a shipped theme id, or a style pack whose runtime pack is registered; else null. */
    private static String themePack(final String theme)
    {
        final String shipped = CapitalHuts.PACKS.get(theme);
        if (shipped != null)
        {
            return shipped;
        }
        final String generated = com.aexm.colonynations.capital.gen.GenPack.packName(theme);
        return com.ldtteam.structurize.storage.StructurePacks.hasPack(generated) ? generated : null;
    }

    /** A name as a brigadier string argument: bare when it is one unquoted word, else in double quotes. */
    private static String quote(final String s)
    {
        if (!s.isEmpty() && s.chars().allMatch(ch -> com.mojang.brigadier.StringReader.isAllowedInUnquotedString((char) ch)))
        {
            return s;
        }
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** Installed structure packs that may get a runtime capital pack (suggestions for {@code gen}). */
    private static List<String> stylePacks()
    {
        final List<String> out = new ArrayList<>();
        for (final com.ldtteam.structurize.storage.StructurePackMeta m : com.ldtteam.structurize.storage.StructurePacks.getPackMetas())
        {
            if (CapitalGenService.refusal(m.getName()) == null)
            {
                out.add(quote(m.getName()));
            }
        }
        out.sort(null);
        return out;
    }

    /** {@code gen}: what was generated this session and which capitals' style packs get a pack. */
    private static int genStatus(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String wanted = String.join(", ", CapitalGenService.wanted(svc.state(), svc.content()));
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.gen_head", String.valueOf(CapitalGenService.generated()),
            String.format(java.util.Locale.ROOT, "%.1f", CapitalGenService.workerNanos() / 1e9),
            String.format(java.util.Locale.ROOT, "%.3f", CapitalGenService.worstTickNanos() / 1e6), wanted.isEmpty() ? "-" : wanted), false);
        final List<CapitalGenService.Status> all = CapitalGenService.statuses();
        if (all.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.gen_none"), false);
        }
        for (final CapitalGenService.Status st : all)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.gen_row", st.source(),
                Component.translatable("colonynations.command.capital.gen_state." + st.state().name().toLowerCase(java.util.Locale.ROOT)),
                String.valueOf(st.blueprints()), String.valueOf(st.fallbacks()), String.format(java.util.Locale.ROOT, "%.1f", st.nanos() / 1e9),
                st.note()), false);
        }
        return all.size();
    }

    /** {@code gen <pack>}: generate (or check) the runtime capital pack of one installed style pack now. */
    private static int gen(final CommandContext<CommandSourceStack> ctx)
    {
        final String pack = StringArgumentType.getString(ctx, "pack");
        final String no = CapitalGenService.refusal(pack);
        if (no != null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.gen_refused." + no, pack));
            return 0;
        }
        if (!com.ldtteam.structurize.storage.StructurePacks.hasPack(pack))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.gen_unknown", pack));
            return 0;
        }
        final String why = CapitalGenService.request(pack, true);
        if (why != null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.gen_refused." + why, pack));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.gen_queued",
            com.aexm.colonynations.capital.gen.GenPack.packName(pack), pack), true);
        return 1;
    }

    /** {@code preview <hut> <form> <level> <pos> [theme]}: the blueprint of that hut, form and level from the theme's pack. */
    private static int preview(final CommandContext<CommandSourceStack> ctx, final String theme) throws CommandSyntaxException
    {
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String hut = StringArgumentType.getString(ctx, "hut");
        final String form = StringArgumentType.getString(ctx, "form");
        final int level = IntegerArgumentType.getInteger(ctx, "level");
        final BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        final String pack = themePack(theme);
        if (pack == null || !previewForms(hut).contains(form))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.preview_unknown", hut, form, theme,
                String.join(", ", previewNames()), String.join(", ", themes(false))));
            return 0;
        }
        // Phase 6 (design 15.17): the 15 core buildings preview the same way, from core/ in the same packs.
        final String path = CoreHuts.TYPES.contains(hut) ? CoreHuts.path(hut, form, level) : CapitalHuts.path(hut, form, level);
        if (!CapitalHutKeeper.preview(ctx.getSource(), ctx.getSource().getLevel(), pos, pack, path, svc.ticks()))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.preview_busy"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.preview_loading", path, pack), false);
        return 1;
    }

    /** The six capital huts, then the 15 core buildings. */
    private static List<String> previewNames()
    {
        final List<String> out = new java.util.ArrayList<>(CapitalHuts.HUTS);
        out.addAll(CoreHuts.TYPES);
        return out;
    }

    /** The forms a capital hut or core building has blueprints for; empty for an unknown name. */
    private static List<String> previewForms(final String name)
    {
        final List<String> forms = CapitalHuts.FORMS.get(name);
        return forms != null ? forms : CoreHuts.FORMS.getOrDefault(name, List.of());
    }

    private static NationsService service(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get() || !Capitals.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.off"));
            return null;
        }
        return NationsService.of(ctx.getSource().getServer());
    }

    /** Ids of the calling player's own settlements in their faction (suggestions for {@code select}). */
    private static List<String> own(final CommandSourceStack src)
    {
        final List<String> out = new ArrayList<>();
        final ServerPlayer p = src.getPlayer();
        NationsService.current().ifPresent(svc -> {
            if (p == null)
            {
                return;
            }
            final String uuid = p.getStringUUID();
            final Nation n = Factions.factionOf(svc.state(), uuid);
            if (n == null)
            {
                return;
            }
            for (final Settlement s : Factions.holdings(svc.state(), n))
            {
                if (uuid.equals(s.ownerUuid))
                {
                    out.add(s.id);
                }
            }
        });
        return out;
    }

    /** {@code core <faction> [review]}: slots, buildings, cooldowns, unlocks and (AI) scores (design 7, 10.4). */
    private static int core(final CommandContext<CommandSourceStack> ctx, final boolean review)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "faction");
        final Nation n = svc.state().nation(id);
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final com.aexm.colonynations.persist.WorldState state = svc.state();
        if (review)
        {
            state.capitals.computeIfAbsent(n.id, k -> new CapitalRecord()).coreReview = -1;
            com.aexm.colonynations.core.CapitalHutDay.run(svc);
        }
        final CapitalRecord rec = state.capitals.get(n.id);
        final com.aexm.colonynations.capital.CoreBuildings.Settings set = com.aexm.colonynations.capital.CoreBuildings.settings;
        final java.util.List<CapitalRecord.Core> mine = new java.util.ArrayList<>();
        for (final CapitalRecord r : state.capitals.values())
        {
            for (final CapitalRecord.Core c : r.core)
            {
                if (r == rec || n.id.equals(c.usedBy))
                {
                    mine.add(c);
                }
            }
        }
        final long used = mine.stream().filter(c -> com.aexm.colonynations.capital.CoreBuildings.SLOT.equals(c.use) && n.id.equals(c.usedBy)).count();
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.core.info.header", DiplomacyService.name(n), String.valueOf(used),
            String.valueOf(set.slots())), false);
        if (mine.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.core.info.none"), false);
        }
        for (final CapitalRecord.Core c : mine)
        {
            final String use = c.use == null || c.use.isEmpty() || com.aexm.colonynations.capital.CoreBuildings.SLOT.equals(c.use) ? "" : c.use;
            final Component suffix = use.isEmpty() ? (c.k == 0 && c.level > 0 ? Component.translatable("colonynations.core.info.unpaid") : Component.empty())
                : Component.translatable("colonynations.core.info." + use);
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.core.info.row", Component.translatable("colonynations.core." + c.type),
                String.valueOf(c.slot + 1), String.valueOf(c.level), String.valueOf(c.k), suffix), false);
        }
        if (rec != null)
        {
            for (int i = 0; i < rec.slotFree.size(); i++)
            {
                if (rec.slotFree.get(i) > state.day)
                {
                    final int slot = i;
                    ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.core.info.cooldown", String.valueOf(slot + 1),
                        String.valueOf(rec.slotFree.get(slot))), false);
                }
            }
        }
        final com.aexm.colonynations.data.CoreUnlockDef u = n.government == null ? null : svc.content().coreUnlocks.get(n.government);
        if (u != null)
        {
            final net.minecraft.network.chat.MutableComponent list = Component.empty();
            for (int i = 0; i < u.unlocks.size(); i++)
            {
                list.append(i == 0 ? Component.empty() : Component.literal(", ")).append(Component.translatable("colonynations.core." + u.unlocks.get(i).building));
            }
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.core.info.unlocks",
                Component.translatable("colonynations.government." + n.government), list), false);
        }
        if (n.isAi() && n.gov != null)
        {
            for (final com.aexm.colonynations.capital.CoreBuildings.Score s : com.aexm.colonynations.capital.CoreDay.scores(state, svc.content(), n, state.day))
            {
                final boolean built = mine.stream().anyMatch(c -> c.type.equals(s.type()) && c.settlement.equals(n.capital));
                ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.core.info.score", Component.translatable("colonynations.core." + s.type()),
                    String.valueOf(s.score()), built ? Component.translatable("colonynations.core.info.built") : Component.empty()), false);
            }
        }
        return 1;
    }

    private static int info(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "faction");
        final Nation n = svc.state().nation(id);
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final Settlement cap = svc.state().settlement(n.capital);
        if (cap == null)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.none", DiplomacyService.name(n)), false);
            return 1;
        }
        final CapitalRecord r = Capitals.ensure(svc.state(), n, svc.state().day);
        final long day = svc.state().day;
        final Component selection = r.open()
            ? Component.translatable("colonynations.capital.selection.open", String.valueOf(r.changesLeft),
                String.valueOf(Math.max(0, r.selectionOpenedDay + Capitals.settings.selectionDays() - day)))
            : Component.translatable("colonynations.capital.selection.confirmed");
        final Component band = Component.translatable("colonynations.capital.band." + Capitals.band(svc.content(), n));
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.info", DiplomacyService.name(n), cap.name, cap.id,
            String.valueOf(r.designatedDay), selection, band), false);
        final Settlement next = CapitalService.nextInLine(svc, n);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.next",
            next == null ? Component.translatable("colonynations.command.capital.nobody") : Component.literal(next.name + " (" + next.id + ")")), false);
        for (final CapitalRecord.Entry e : r.history)
        {
            final Settlement s = svc.state().settlement(e.settlement);
            final Nation by = e.by == null || e.by.isEmpty() ? null : svc.state().nation(e.by);
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.history", String.valueOf(e.day),
                s == null ? e.settlement : s.name, Component.translatable("colonynations.capital.cause." + e.cause),
                by == null ? Component.empty() : Component.translatable("colonynations.command.capital.by", DiplomacyService.name(by))), false);
        }
        return 1;
    }

    private static int set(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String faction = StringArgumentType.getString(ctx, "faction");
        final String settlement = StringArgumentType.getString(ctx, "settlement");
        final Nation n = svc.state().nation(faction);
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", faction));
            return 0;
        }
        if (!CapitalService.set(svc, faction, settlement))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.set_failed", settlement, DiplomacyService.name(n)));
            return 0;
        }
        final Settlement s = svc.state().settlement(settlement);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.set", s.name, DiplomacyService.name(n)), true);
        return 1;
    }

    private static int select(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer p = ctx.getSource().getPlayer();
        if (svc == null || p == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Capitals.Select r = CapitalService.select(svc, p.getStringUUID(), id);
        if (r != Capitals.Select.OK)
        {
            ctx.getSource().sendFailure(Component.translatable(r.key()));
            return 0;
        }
        final Nation n = Factions.factionOf(svc.state(), p.getStringUUID());
        final Settlement s = svc.state().settlement(id);
        ctx.getSource().sendSuccess(() -> Component.translatable(r.key(), s.name, DiplomacyService.name(n)), false);
        return 1;
    }

    private static int confirm(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer p = ctx.getSource().getPlayer();
        if (svc == null || p == null)
        {
            return 0;
        }
        final Capitals.Select r = CapitalService.confirm(svc, p.getStringUUID());
        if (r != Capitals.Select.OK)
        {
            ctx.getSource().sendFailure(Component.translatable(r.key()));
            return 0;
        }
        final Nation n = Factions.factionOf(svc.state(), p.getStringUUID());
        final Settlement s = svc.state().settlement(n.capital);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.capital.select.confirmed", s == null ? n.capital : s.name,
            DiplomacyService.name(n)), false);
        return 1;
    }

    /** Design 9.4: opens the Faction panel on a faction's settlements (own faction by default); run by the news line. */
    private static int show(final CommandContext<CommandSourceStack> ctx, final String factionId)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer p = ctx.getSource().getPlayer();
        if (svc == null || p == null)
        {
            return 0;
        }
        final Nation n = factionId == null ? Factions.factionOf(svc.state(), p.getStringUUID()) : svc.state().nation(factionId);
        if (!CapitalService.show(svc, p, n))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.capital.show.none"));
            return 0;
        }
        return 1;
    }
}
