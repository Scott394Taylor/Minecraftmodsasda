package com.aexm.colonynations.ledger.imc;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.LinkId;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Reads other mods' Ledger pages sent over NeoForge IMC (method {@value ImcContract#METHOD}, contract in
 * {@link ImcContract}) and registers each in {@link LedgerApi} under the module "imc:&lt;sender mod id&gt;". A refused
 * payload is logged and skipped; a page id already taken keeps its first owner. Phase 3b builds this receiving side;
 * each of Colony Freight, Colony Relations and Colony Minds needs its own release to send pages (R-L9).
 */
public final class LedgerImc
{
    private LedgerImc()
    {
    }

    /** Mod-bus listener. Only this method's messages are read: FML's IMC stream removes every message it passes. */
    public static void process(final InterModProcessEvent event)
    {
        event.getIMCStream(ImcContract.METHOD::equals).forEach(msg -> {
            final Object payload;
            try
            {
                payload = msg.messageSupplier().get();
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] Ledger IMC from {} could not be read: {}", msg.senderModId(), e.toString());
                return;
            }
            accept(msg.senderModId(), payload);
        });
    }

    /** Registers one payload from {@code sender}; returns the page key ("chapter/page") or null when refused. Public for GameTests. */
    @SuppressWarnings("unchecked")
    public static String accept(final String sender, final Object payload)
    {
        final String problem = ImcContract.problem(payload);
        if (problem != null)
        {
            ColonyNations.LOGGER.warn("[colonynations] Ledger IMC page from {} refused: {}", sender, problem);
            return null;
        }
        final Map<?, ?> map = (Map<?, ?>) payload;
        final BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>> provider =
            (BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>>) map.get("provider");
        final Object title = map.get("title");
        final LedgerApi.PageDef def = new LedgerApi.PageDef(ImcContract.chapter(map), ImcContract.page(map), ImcContract.parent(map),
            "imc:" + sender, c -> build(c, provider, title));
        try
        {
            LedgerApi.registerPage(def);
        }
        catch (final IllegalStateException e)
        {
            ColonyNations.LOGGER.warn("[colonynations] Ledger IMC page from {} refused: {}", sender, e.getMessage());
            return null;
        }
        ColonyNations.LOGGER.info("[colonynations] Ledger page {} registered by {} (IMC {})", def.key(), sender, ImcContract.METHOD);
        return def.key();
    }

    static PageSnapshot build(final LedgerContext c, final BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>> provider,
                              final Object title)
    {
        final Map<String, String> ctx = new HashMap<>();
        ctx.put(ImcContract.ENTITY, c.link().entity());
        ctx.put(ImcContract.ACTION, c.action() == null ? "" : c.action());
        ctx.put(ImcContract.DAY, String.valueOf(c.day()));
        ctx.put(ImcContract.FACTION, c.own() == null ? "" : c.own().id);
        final List<Map<String, Object>> raw = provider.apply(c.player(), Map.copyOf(ctx));
        final List<LedgerBlock> out = new ArrayList<>();
        if (raw != null)
        {
            for (final Object o : raw)
            {
                if (out.size() >= PageSnapshot.MAX_BLOCKS)
                {
                    break;
                }
                final LedgerBlock b = block(o);
                if (b != null)
                {
                    out.add(b);
                }
            }
        }
        final Component t = component(title);
        return new PageSnapshot(t == null ? Component.translatable("colonynations.ledger.chapter." + c.link().chapter().id()) : t, out);
    }

    /** One block map as a Ledger block, or null without text. A link that is not a Ledger link is dropped. */
    static LedgerBlock block(final Object o)
    {
        if (!(o instanceof Map<?, ?> m))
        {
            return null;
        }
        final Component text = component(m.get("text"));
        if (text == null)
        {
            return null;
        }
        final LinkId link = m.get("link") instanceof String s ? LinkId.parse(s) : null;
        final String action = link == null ? ImcContract.action(m.get("action")) : "";
        final Component label = component(m.get("label"));
        return new LedgerBlock(text, ImcContract.style(m.get("style")), action, link == null ? "" : link.toString(),
            label == null && (link != null || !action.isEmpty()) ? Component.literal(">") : label);
    }

    /** A Component, or a String read as a translation key; null for anything else. */
    static Component component(final Object o)
    {
        if (o instanceof Component c)
        {
            return c;
        }
        if (o instanceof String s && !s.isEmpty() && s.length() <= 256)
        {
            return Component.translatable(s);
        }
        return null;
    }
}
