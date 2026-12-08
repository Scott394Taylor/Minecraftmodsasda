package com.aexm.colonyrelations.integration;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.SocialViews;
import com.aexm.colonyrelations.core.romance.Journal;
import com.aexm.colonyrelations.events.EventService;
import com.aexm.colonyrelations.network.FamilyTreePayload;
import com.aexm.colonyrelations.network.JournalPayload;
import com.aexm.colonyrelations.network.SocialViewPayload;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Factions spec 09 (the Realm Ledger), chapter X "People": Colony Relations sends its pages to Colony Nations' book over
 * NeoForge InterModComms, method {@value #METHOD}, contract version {@value #API} (Colony Nations
 * {@code ledger/imc/ImcContract}, docs/ledger/design.md sections 3 and 13). Neither mod needs the other on its classpath:
 * the payload holds JDK types and Minecraft Components only.
 * <ul>
 * <li>{@code people/cover}: the Relationship Journal (everyone who knows this player, those who need attention first),
 * each line linked to the citizen's family page, then the player's colonies, each linked to its Social page.</li>
 * <li>{@code people/social/<colony>}: the Town Hall's Social page (couples, decisions, what is coming up, Reputation,
 * moods, household). Resolve and Adopt are actions, checked again here exactly as the Social tab's buttons are.</li>
 * <li>{@code people/family/<colony>~<ref>}: the family tree as a list (parents, spouse, siblings, children), each
 * relative linked to their own family page.</li>
 * </ul>
 * This replaces the Journal key (Shift + Left Alt), retired in 0.7.0 (D51); the Journal window still opens with
 * {@code /colonyrelations journal}. Pages show the reading player only what the Social tab and Journal would.
 */
public final class LedgerPages
{
    public static final String COLONY_NATIONS = "colonynations";
    public static final String METHOD = "ledger_register";
    public static final int API = 1;
    public static final String CHAPTER = "people";

    /** Block styles of contract version 1. */
    private static final int PLAIN = 0;
    private static final int HEADER = 1;
    private static final int WARNING = 3;
    private static final int MUTED = 4;

    private LedgerPages()
    {
    }

    /** Mod-bus listener: sends the three pages when Colony Nations (which owns the book) is loaded. */
    public static void enqueue(final InterModEnqueueEvent event)
    {
        if (!ModList.get().isLoaded(COLONY_NATIONS))
        {
            return;
        }
        final boolean sent = send("cover", null, "colonyrelations.ledger.cover", LedgerPages::cover)
            & send("social", "cover", "colonyrelations.ledger.social", LedgerPages::social)
            & send("family", "cover", "colonyrelations.ledger.family", LedgerPages::family);
        if (sent)
        {
            ColonyRelations.LOGGER.info("[colonyrelations] sent the People pages to the Realm Ledger (IMC {})", METHOD);
        }
    }

    private static boolean send(final String page, @Nullable final String parent, final String title,
                                final BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>> provider)
    {
        final Map<String, Object> payload = new HashMap<>();
        payload.put("api", API);
        payload.put("chapter", CHAPTER);
        payload.put("page", page);
        if (parent != null)
        {
            payload.put("parent", parent);
        }
        payload.put("title", title);
        payload.put("provider", guarded(page, provider));
        return InterModComms.sendTo(ColonyRelations.MOD_ID, COLONY_NATIONS, METHOD, () -> payload);
    }

    /** A page that fails to build shows one muted line instead of breaking the book. */
    private static BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>> guarded(final String page,
        final BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>> provider)
    {
        return (player, ctx) -> {
            try
            {
                return provider.apply(player, ctx);
            }
            catch (final RuntimeException e)
            {
                ColonyRelations.LOGGER.error("[colonyrelations] could not build the Ledger page people/{} for {}", page,
                    player.getGameProfile().getName(), e);
                return List.of(block(Component.translatable("colonyrelations.ledger.error"), MUTED, null, null, null));
            }
        };
    }

    // ---- pages ---------------------------------------------------------------------------------------------------------

    /** The Relationship Journal and the player's colonies. */
    public static List<Map<String, Object>> cover(final ServerPlayer player, final Map<String, String> ctx)
    {
        final List<Map<String, Object>> out = new ArrayList<>();
        out.add(block(Component.translatable("colonyrelations.journal.title"), HEADER, null, null, null));
        final List<Journal.Row> rows = new ArrayList<>(Journal.rows(player));
        // Those who need attention first, then by tier (closest first), then by name.
        rows.sort((a, b) -> {
            if (a.attention() != b.attention())
            {
                return a.attention() ? -1 : 1;
            }
            if (a.entry().tierRank() != b.entry().tierRank())
            {
                return Integer.compare(b.entry().tierRank(), a.entry().tierRank());
            }
            return a.entry().name().getString().compareTo(b.entry().name().getString());
        });
        if (rows.isEmpty())
        {
            out.add(block(Component.translatable("colonyrelations.journal.empty"), MUTED, null, null, null));
        }
        for (final Journal.Row row : rows)
        {
            final JournalPayload.Entry e = row.entry();
            final MutableComponent text = Component.translatable("colonyrelations.journal.row", e.name(), e.colony()).copy()
                .append(" · ").append(Component.translatable(row.tier().translationKey()));
            if (!e.state().getString().isEmpty())
            {
                text.append(" · ").append(e.state());
            }
            text.append("\n").append(e.romance() >= 0
                ? Component.translatable("colonyrelations.journal.stats", e.romance(), e.loyalty(), e.affinity(), e.lastVisit())
                : Component.translatable("colonyrelations.journal.stats_no_romance", e.loyalty(), e.affinity(), e.lastVisit()));
            if (row.attention())
            {
                text.append("\n").append(e.attention());
            }
            final String person = LedgerLinks.person(row.colony().getID(), row.colony().getDimension().location().toString(), "c:" + row.citizenId());
            out.add(block(text, row.attention() ? WARNING : PLAIN, person == null ? null : "people/family/" + person, null,
                person == null ? null : Component.translatable("colonyrelations.social.family_tree")));
        }

        out.add(block(Component.translatable("colonyrelations.ledger.colonies"), HEADER, null, null, null));
        int colonies = 0;
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            if (colony.getWorld() == null || colony.getWorld().isClientSide() || !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
            {
                continue;
            }
            final String entity = LedgerLinks.colony(colony.getID(), colony.getDimension().location().toString());
            if (entity == null)
            {
                continue;
            }
            final int waiting = (int) RelationsService.of(colony).book().pending().stream()
                .filter(p -> EventService.canDecide(player, colony, p)).count();
            out.add(block(Component.translatable("colonyrelations.ledger.colony", colony.getName(), waiting), waiting > 0 ? WARNING : PLAIN,
                "people/social/" + entity, null, Component.translatable("colonyrelations.ledger.open_social")));
            colonies++;
        }
        if (colonies == 0)
        {
            out.add(block(Component.translatable("colonyrelations.ledger.no_colonies"), MUTED, null, null, null));
        }
        out.add(block(Component.translatable("colonyrelations.ledger.talk_hint"), MUTED, null, null, null));
        return out;
    }

    /** The colony's Social page; Resolve and Adopt run as actions. */
    public static List<Map<String, Object>> social(final ServerPlayer player, final Map<String, String> ctx)
    {
        final LedgerLinks.ColonyKey key = LedgerLinks.parseColony(ctx.getOrDefault("entity", ""));
        final IColony colony = key == null ? null : colony(key);
        if (colony == null || !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            return List.of(block(Component.translatable("colonyrelations.ledger.no_colony"), MUTED, null, null, null));
        }
        final RelationsService svc = RelationsService.of(colony);
        final String action = ctx.getOrDefault("action", "");
        if (action.startsWith("event:"))
        {
            // The decision window opens over the book, as the Social tab's Resolve does; checked again in EventService.
            EventService.open(player, colony, number(action.substring(6)));
        }
        else if (action.startsWith("adopt:"))
        {
            SocialViews.adopt(player, svc, number(action.substring(6)));
        }
        final SocialViewPayload view = SocialViews.build(player, svc, false);
        final List<Map<String, Object>> out = new ArrayList<>();
        out.add(block(Component.literal(colony.getName()), HEADER, null, null, null));
        rows(colony, view.left(), out);
        out.add(block(view.rightTitle(), HEADER, null, null, null));
        rows(colony, view.right(), out);
        return out;
    }

    private static void rows(final IColony colony, final List<SocialViewPayload.Row> rows, final List<Map<String, Object>> out)
    {
        for (final SocialViewPayload.Row row : rows)
        {
            final int style = row.style() == SocialViewPayload.HEADER ? HEADER : row.style() == SocialViewPayload.MUTED ? MUTED : PLAIN;
            final String action = row.action();
            if (action.startsWith("family:"))
            {
                final String person = LedgerLinks.person(colony.getID(), colony.getDimension().location().toString(), action.substring(7));
                out.add(block(row.text(), style, person == null ? null : "people/family/" + person, null, person == null ? null : row.label()));
            }
            else if (action.startsWith("event:") || action.startsWith("adopt:"))
            {
                out.add(block(row.text(), style, null, action, row.label()));
            }
            else
            {
                out.add(block(row.text(), style, null, null, null));
            }
        }
    }

    /** One family tree as a list. */
    public static List<Map<String, Object>> family(final ServerPlayer player, final Map<String, String> ctx)
    {
        final LedgerLinks.PersonKey key = LedgerLinks.parsePerson(ctx.getOrDefault("entity", ""));
        final IColony colony = key == null ? null : colony(key.colony());
        if (colony == null || !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            return List.of(block(Component.translatable("colonyrelations.ledger.no_colony"), MUTED, null, null, null));
        }
        final FamilyTreePayload tree = SocialViews.family(RelationsService.of(colony), key.ref());
        if (tree == null)
        {
            return List.of(block(Component.translatable("colonyrelations.ledger.no_person"), MUTED, null, null, null));
        }
        final List<Map<String, Object>> out = new ArrayList<>();
        out.add(block(Component.translatable("colonyrelations.family.title", tree.centre().name()), HEADER, null, null, null));
        out.add(block(node(tree.centre()), PLAIN, null, null, null));
        group(colony, "colonyrelations.family.parents", tree.parents(), out);
        group(colony, "colonyrelations.family.spouse", tree.spouse(), out);
        group(colony, "colonyrelations.family.siblings", tree.siblings(), out);
        group(colony, "colonyrelations.family.children", tree.children(), out);
        final String social = LedgerLinks.colony(colony.getID(), colony.getDimension().location().toString());
        if (social != null)
        {
            out.add(block(Component.translatable("colonyrelations.family.back", colony.getName()), MUTED, "people/social/" + social, null,
                Component.translatable("colonyrelations.ledger.open_social")));
        }
        return out;
    }

    private static void group(final IColony colony, final String titleKey, final List<FamilyTreePayload.Node> nodes, final List<Map<String, Object>> out)
    {
        out.add(block(Component.translatable(titleKey), HEADER, null, null, null));
        if (nodes.isEmpty())
        {
            out.add(block(Component.translatable("colonyrelations.family.none"), MUTED, null, null, null));
            return;
        }
        for (final FamilyTreePayload.Node n : nodes)
        {
            final String person = n.ref().isEmpty() ? null : LedgerLinks.person(colony.getID(), colony.getDimension().location().toString(), n.ref());
            out.add(block(node(n), n.kind() == FamilyTreePayload.LIVING || n.kind() == FamilyTreePayload.PLAYER ? PLAIN : MUTED,
                person == null ? null : "people/family/" + person, null, person == null ? null : Component.translatable("colonyrelations.family.open")));
        }
    }

    private static Component node(final FamilyTreePayload.Node n)
    {
        return n.name().copy().append(" · ").append(n.line());
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------

    @Nullable
    private static IColony colony(final LedgerLinks.ColonyKey key)
    {
        final ResourceLocation dim = ResourceLocation.tryParse(key.dimension());
        if (dim == null)
        {
            return null;
        }
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(key.colonyId(), ResourceKey.create(Registries.DIMENSION, dim));
        return colony == null || colony.getWorld() == null || colony.getWorld().isClientSide() ? null : colony;
    }

    private static Map<String, Object> block(final Component text, final int style, @Nullable final String link, @Nullable final String action,
                                             @Nullable final Component label)
    {
        final Map<String, Object> m = new HashMap<>();
        m.put("text", text);
        m.put("style", style);
        if (link != null)
        {
            m.put("link", link);
        }
        if (action != null)
        {
            m.put("action", action);
        }
        if (label != null)
        {
            m.put("label", label);
        }
        return m;
    }

    private static int number(final String text)
    {
        try
        {
            return Integer.parseInt(text);
        }
        catch (final NumberFormatException e)
        {
            return -1;
        }
    }
}
