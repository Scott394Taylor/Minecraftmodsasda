package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.book.SettingSteps;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlWriter;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * World Settings (spec 09 "Index and Settings": every module's world options, editable in game; docs/ledger/design.md
 * section 24, D-L6, D-L50, R-L16). Pages {@code settings/world} (the mod's SERVER config files),
 * {@code settings/world/<file>} (its sections) and {@code settings/world/<file>.<section>} (the section's options, each
 * with a button). Only the single-player world's owner or an operator (permission level 2) may change them.
 * <p>
 * A change is set in memory at once ({@code ConfigValue.set}: options without a restart flag take effect at once), then
 * saved for this world only: when the file in use is already this world's copy ({@code <world>/serverconfig/<file>}),
 * through {@code ModConfigSpec.save()}; when it is the instance's shared file, the whole config as it now stands is
 * written to this world's copy instead (the same TOML writer FML uses, {@code ConfigTracker.writeConfig}), so the shared
 * file and other worlds are untouched and FML loads the copy from the next world load on (ground truth section 8).
 */
public final class WorldSettingsPages
{
    public static final String MODULE = "world_settings";
    public static final String PAGE = "world";
    private static final String TOGGLE = "t:";
    private static final String NEXT = "n:";
    private static final String UP = "u:";
    private static final String DOWN = "d:";
    private static final String RESET = "r:";
    private static final int COMMENT_CHARS = 220;
    private static final int VALUE_CHARS = 80;

    /** The mod's SERVER configs by file name, as FML loaded them (filled by {@link #onConfig}). */
    private static final Map<String, ModConfig> CONFIGS = new ConcurrentHashMap<>();

    /** GameTest hook: who may change World Settings; null in play (the owner of a single-player world, or an operator). */
    public static volatile Predicate<ServerPlayer> testMayEdit = null;

    private WorldSettingsPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.SETTINGS, PAGE, null, MODULE, WorldSettingsPages::build));
    }

    /** {@code ModConfigEvent} on the mod bus: remembers each SERVER config of this mod while it is loaded. */
    public static void onConfig(final ModConfigEvent event)
    {
        final ModConfig config = event.getConfig();
        if (config.getType() != ModConfig.Type.SERVER || !ColonyNations.MOD_ID.equals(config.getModId())
            || !(config.getSpec() instanceof ModConfigSpec))
        {
            return;
        }
        if (event instanceof ModConfigEvent.Unloading)
        {
            CONFIGS.remove(config.getFileName());
        }
        else
        {
            CONFIGS.put(config.getFileName(), config);
        }
    }

    public static boolean mayEdit(final ServerPlayer player)
    {
        final Predicate<ServerPlayer> hook = testMayEdit;
        if (hook != null)
        {
            return hook.test(player);
        }
        final MinecraftServer server = player.getServer();
        return player.hasPermissions(2) || (server != null && server.isSingleplayerOwner(player.getGameProfile()));
    }

    /** The loaded configs, by file name. */
    static List<ModConfig> files()
    {
        return new ArrayList<>(new TreeMap<>(CONFIGS).values());
    }

    /** {@code <world>/serverconfig}, where FML looks for a world's own copy of a SERVER config. */
    public static Path worldConfigDir(final MinecraftServer server)
    {
        return server.getWorldPath(LevelResource.ROOT).resolve("serverconfig").toAbsolutePath().normalize();
    }

    /** Whether the config in use was loaded from this world's own copy. */
    static boolean usesWorldCopy(final MinecraftServer server, final ModConfig config)
    {
        try
        {
            return config.getFullPath().toAbsolutePath().normalize().startsWith(worldConfigDir(server));
        }
        catch (final IllegalStateException e)
        {
            return false;
        }
    }

    // ------------------------------------------------------------------------------------------------ pages

    static PageSnapshot build(final LedgerContext c)
    {
        final String entity = c.link().entity();
        final MinecraftServer server = c.player().getServer();
        if (server == null)
        {
            return PageSnapshot.empty();
        }
        final List<ModConfig> files = files();
        if (entity.isEmpty())
        {
            return cover(c, server, files);
        }
        final String[] parts = entity.split("\\.", 2);
        final int f = parse(parts[0]);
        if (f < 0 || f >= files.size())
        {
            return cover(c, server, files);
        }
        final ModConfig config = files.get(f);
        final ModConfigSpec spec = (ModConfigSpec) config.getSpec();
        if (!spec.isLoaded())
        {
            return cover(c, server, files);
        }
        final List<List<String>> sections = sections(spec);
        final int s = parts.length > 1 ? parse(parts[1]) : -1;
        if (s < 0 || s >= sections.size())
        {
            return sectionList(f, config, spec, sections, server);
        }
        return section(c, server, f, s, config, spec, sections.get(s));
    }

    private static PageSnapshot cover(final LedgerContext c, final MinecraftServer server, final List<ModConfig> files)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.world.intro")));
        out.add(LedgerBlock.styled(Component.translatable(mayEdit(c.player()) ? "colonynations.ledger.world.may_edit"
            : "colonynations.ledger.world.read_only"), LedgerBlock.MUTED));
        for (int i = 0; i < files.size(); i++)
        {
            final ModConfig config = files.get(i);
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.world.file_row", fileTitle(config), copyState(server, config)),
                new LinkId(Chapter.SETTINGS, PAGE, String.valueOf(i)).toString()));
        }
        if (files.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.world.none"), LedgerBlock.MUTED));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.world.title"), out);
    }

    private static PageSnapshot sectionList(final int f, final ModConfig config, final ModConfigSpec spec, final List<List<String>> sections,
                                            final MinecraftServer server)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.world.file_intro", config.getFileName(), copyState(server, config))));
        for (int i = 0; i < sections.size(); i++)
        {
            final List<String> path = sections.get(i);
            final int n = values(spec, path).size();
            if (n == 0)
            {
                continue;
            }
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.world.section_row", path.isEmpty() ? "-" : String.join(".", path),
                String.valueOf(n)), new LinkId(Chapter.SETTINGS, PAGE, f + "." + i).toString()));
        }
        return new PageSnapshot(fileTitle(config), out);
    }

    private static PageSnapshot section(final LedgerContext c, final MinecraftServer server, final int f, final int s, final ModConfig config,
                                        final ModConfigSpec spec, final List<String> path)
    {
        final List<Map.Entry<String, ModConfigSpec.ConfigValue<?>>> values = values(spec, path);
        final boolean edit = mayEdit(c.player());
        Component status = Component.empty();
        if (c.acting())
        {
            status = act(c, server, config, values, edit);
        }
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.styled(Component.translatable(edit ? "colonynations.ledger.world.applies" : "colonynations.ledger.world.read_only"),
            LedgerBlock.MUTED));
        for (int i = 0; i < values.size(); i++)
        {
            final String name = values.get(i).getKey();
            final ModConfigSpec.ConfigValue<?> value = values.get(i).getValue();
            final ModConfigSpec.ValueSpec vs = value.getSpec();
            final Object now = value.get();
            final Object def = vs.getDefault();
            final Component range = range(vs);
            final boolean changed = !String.valueOf(now).equals(String.valueOf(def));
            final Component line = Component.translatable(changed ? "colonynations.ledger.world.value_changed" : "colonynations.ledger.world.value",
                name, show(now), show(def), range);
            final boolean restart = vs.restartType() != ModConfigSpec.RestartType.NONE;
            final Component head = restart ? line.copy().append(Component.translatable("colonynations.ledger.world.restart")) : line;
            if (!edit)
            {
                out.add(LedgerBlock.text(head));
            }
            else if (now instanceof Boolean)
            {
                out.add(LedgerBlock.action(head, TOGGLE + i, Component.translatable("colonynations.ledger.world.toggle")));
            }
            else if (now instanceof Enum<?>)
            {
                out.add(LedgerBlock.action(head, NEXT + i, Component.translatable("colonynations.ledger.world.next")));
            }
            else if (now instanceof Integer || now instanceof Long || now instanceof Double)
            {
                final boolean whole = !(now instanceof Double);
                final double step = SettingSteps.step(((Number) now).doubleValue(), min(vs), max(vs), whole);
                final String shown = whole ? String.valueOf((long) step) : String.valueOf(step);
                out.add(LedgerBlock.action(head, UP + i, Component.literal("+" + shown)));
                out.add(LedgerBlock.action(Component.translatable("colonynations.ledger.world.lower", name), DOWN + i, Component.literal("-" + shown)));
            }
            else
            {
                out.add(LedgerBlock.text(head.copy().append(Component.translatable("colonynations.ledger.world.file_only"))));
            }
            if (edit && changed && (now instanceof Boolean || now instanceof Enum<?> || now instanceof Number))
            {
                out.add(LedgerBlock.action(Component.translatable("colonynations.ledger.world.default_row", name), RESET + i,
                    Component.translatable("colonynations.ledger.world.reset")));
            }
            final String comment = SettingSteps.shortComment(vs.getComment(), COMMENT_CHARS);
            if (!comment.isEmpty())
            {
                out.add(LedgerBlock.styled(Component.literal(comment), LedgerBlock.MUTED));
            }
        }
        return new PageSnapshot(Component.literal(path.isEmpty() ? config.getFileName() : String.join(".", path)), out, status);
    }

    // ------------------------------------------------------------------------------------------------ editing

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Component act(final LedgerContext c, final MinecraftServer server, final ModConfig config,
                                 final List<Map.Entry<String, ModConfigSpec.ConfigValue<?>>> values, final boolean edit)
    {
        if (!edit)
        {
            return Component.translatable("colonynations.ledger.world.read_only");
        }
        final String a = c.action();
        if (a.length() < 3)
        {
            return Component.empty();
        }
        final int i = parse(a.substring(2));
        if (i < 0 || i >= values.size())
        {
            return Component.empty();
        }
        final ModConfigSpec.ConfigValue value = values.get(i).getValue();
        final ModConfigSpec.ValueSpec vs = value.getSpec();
        final Object now = value.get();
        Object next = null;
        switch (a.substring(0, 2))
        {
            case TOGGLE -> next = now instanceof Boolean b ? !b : null;
            case NEXT ->
            {
                if (now instanceof Enum<?> e)
                {
                    final List<Object> allowed = new ArrayList<>();
                    for (final Object o : e.getDeclaringClass().getEnumConstants())
                    {
                        if (vs.test(o))
                        {
                            allowed.add(o);
                        }
                    }
                    next = SettingSteps.next(allowed, now);
                }
            }
            case UP, DOWN ->
            {
                if (now instanceof Number n)
                {
                    final boolean whole = !(now instanceof Double);
                    final double moved = SettingSteps.move(n.doubleValue(), min(vs), max(vs), whole, a.startsWith(UP) ? 1 : -1);
                    // Not one ?: chain: a conditional of boxed Integer, Long and Double unboxes and widens to double,
                    // so an IntValue would get a Double (seen in CI: ClassCastException on read).
                    if (now instanceof Integer)
                    {
                        next = Integer.valueOf((int) moved);
                    }
                    else if (now instanceof Long)
                    {
                        next = Long.valueOf((long) moved);
                    }
                    else
                    {
                        next = Double.valueOf(moved);
                    }
                }
            }
            case RESET -> next = vs.getDefault();
            default ->
            {
            }
        }
        if (next == null || next.equals(now) || !vs.test(next))
        {
            return Component.empty();
        }
        value.set(next);
        final String saved = persist(server, config);
        ColonyNations.LOGGER.info("[colonynations] world setting {} {} = {} (was {}) by {}, {}", config.getFileName(),
            String.join(".", value.getPath()), next, now, c.player().getGameProfile().getName(), saved);
        return Component.translatable("colonynations.ledger.world.saved_" + saved, values.get(i).getKey(), show(next));
    }

    /**
     * Saves {@code config} for this world: "world" (saved to the world's copy in use), "copied" (the shared file was in
     * use: the config as it stands now was written to the world's copy, read from the next load), or "failed".
     */
    public static String persist(final MinecraftServer server, final ModConfig config)
    {
        try
        {
            if (usesWorldCopy(server, config))
            {
                ((ModConfigSpec) config.getSpec()).save();
                return "world";
            }
            final Path dir = worldConfigDir(server);
            Files.createDirectories(dir);
            new TomlWriter().write(config.getLoadedConfig().config(), dir.resolve(config.getFileName()), WritingMode.REPLACE_ATOMIC);
            return "copied";
        }
        catch (final Exception e)
        {
            ColonyNations.LOGGER.warn("[colonynations] could not save world setting file {}: {}", config.getFileName(), e.toString());
            return "failed";
        }
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static Component fileTitle(final ModConfig config)
    {
        final String id = config.getFileName().replace(".toml", "").replace('-', '_');
        return Component.translatableWithFallback("colonynations.ledger.world.file." + id, config.getFileName());
    }

    private static Component copyState(final MinecraftServer server, final ModConfig config)
    {
        if (usesWorldCopy(server, config))
        {
            return Component.translatable("colonynations.ledger.world.state_world");
        }
        return Component.translatable(Files.exists(worldConfigDir(server).resolve(config.getFileName()))
            ? "colonynations.ledger.world.state_copied" : "colonynations.ledger.world.state_shared");
    }

    /** Every section path of the spec that holds values or sections, depth first, the root first. */
    static List<List<String>> sections(final ModConfigSpec spec)
    {
        final List<List<String>> out = new ArrayList<>();
        walk(spec.getValues(), new ArrayList<>(), out);
        return out;
    }

    private static void walk(final UnmodifiableConfig config, final List<String> path, final List<List<String>> out)
    {
        out.add(List.copyOf(path));
        for (final Map.Entry<String, Object> e : config.valueMap().entrySet())
        {
            if (e.getValue() instanceof UnmodifiableConfig inner)
            {
                final List<String> deeper = new ArrayList<>(path);
                deeper.add(e.getKey());
                walk(inner, deeper, out);
            }
        }
    }

    /** The values directly in the section at {@code path}, in the spec's order. */
    static List<Map.Entry<String, ModConfigSpec.ConfigValue<?>>> values(final ModConfigSpec spec, final List<String> path)
    {
        final Object node = path.isEmpty() ? spec.getValues() : spec.getValues().get(path);
        final List<Map.Entry<String, ModConfigSpec.ConfigValue<?>>> out = new ArrayList<>();
        if (node instanceof UnmodifiableConfig config)
        {
            for (final Map.Entry<String, Object> e : config.valueMap().entrySet())
            {
                if (e.getValue() instanceof ModConfigSpec.ConfigValue<?> v)
                {
                    out.add(Map.entry(e.getKey(), v));
                }
            }
        }
        return out;
    }

    private static Double min(final ModConfigSpec.ValueSpec vs)
    {
        final ModConfigSpec.Range<?> r = vs.getRange();
        return r != null && r.getMin() instanceof Number n ? n.doubleValue() : null;
    }

    private static Double max(final ModConfigSpec.ValueSpec vs)
    {
        final ModConfigSpec.Range<?> r = vs.getRange();
        return r != null && r.getMax() instanceof Number n ? n.doubleValue() : null;
    }

    private static Component range(final ModConfigSpec.ValueSpec vs)
    {
        final Double lo = min(vs);
        final Double hi = max(vs);
        if (lo == null || hi == null || hi - lo > 1_000_000)
        {
            return Component.empty();
        }
        return Component.translatable("colonynations.ledger.world.range", trim(lo), trim(hi));
    }

    private static String trim(final double d)
    {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    private static String show(final Object value)
    {
        final String s = value instanceof List<?> l ? Arrays.toString(l.toArray()) : String.valueOf(value);
        return s.length() <= VALUE_CHARS ? s : s.substring(0, VALUE_CHARS - 3) + "...";
    }

    private static int parse(final String s)
    {
        try
        {
            return Integer.parseInt(s);
        }
        catch (final NumberFormatException e)
        {
            return -1;
        }
    }
}
