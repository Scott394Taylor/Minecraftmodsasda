package com.aexm.colonyrelations.integration;

import com.aexm.colonyrelations.ColonyRelations;
import com.minecolonies.api.colony.IColony;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

/**
 * Romance vetoes from other mods over NeoForge InterModComms (IMC), so neither side needs the other on its classpath.
 * <p>
 * Accepted method {@value #METHOD_ROMANCE_VETO}: a {@code java.util.function.BiPredicate<IColony, Integer>} that is
 * true for a citizen id who may not court, love or marry. Colony Nations sends one for its war captives (its spec 01
 * section 1.5: "Captive status excludes courtship, romance, and marriage"). {@link com.aexm.colonyrelations.core.RomanceGate}
 * refuses such a citizen right after the child check, whatever the settings. Every message is kept (they add up); a
 * provider that throws is logged once and switched off until restart, so romance then works as without it.
 */
public final class Vetoes
{
    public static final String METHOD_ROMANCE_VETO = "romance_veto";

    private static final List<Provider> PROVIDERS = new CopyOnWriteArrayList<>();

    private static final class Provider
    {
        final String sender;
        final BiPredicate<IColony, Integer> test;
        volatile boolean broken;

        Provider(final String sender, final BiPredicate<IColony, Integer> test)
        {
            this.sender = sender;
            this.test = test;
        }
    }

    private Vetoes()
    {
    }

    @SuppressWarnings("unchecked")
    public static void process(final InterModProcessEvent event)
    {
        // Only this method's messages: FML's IMC stream removes every message it passes (FancyModLoader
        // InterModComms.QueueFilteringSpliterator#tryAdvance), so an unfiltered stream would swallow Faiths' methods.
        event.getIMCStream(METHOD_ROMANCE_VETO::equals).forEach(msg -> {
            final Object payload;
            try
            {
                payload = msg.messageSupplier().get();
            }
            catch (final RuntimeException e)
            {
                ColonyRelations.LOGGER.warn("[colonyrelations] IMC {} from {} could not be read: {}", msg.method(), msg.senderModId(), e.toString());
                return;
            }
            if (!(payload instanceof BiPredicate<?, ?> test))
            {
                ColonyRelations.LOGGER.warn("[colonyrelations] IMC {} from {} is not a java.util.function.BiPredicate; ignored", msg.method(),
                    msg.senderModId());
                return;
            }
            PROVIDERS.add(new Provider(msg.senderModId(), (BiPredicate<IColony, Integer>) test));
            ColonyRelations.LOGGER.info("[colonyrelations] {} may now forbid romance to its unfree citizens (IMC {})", msg.senderModId(), msg.method());
        });
    }

    /** True when any provider reports the citizen as unfree. Server thread only. */
    public static boolean unfree(final IColony colony, final int citizenId)
    {
        for (final Provider p : PROVIDERS)
        {
            if (p.broken)
            {
                continue;
            }
            try
            {
                if (p.test.test(colony, citizenId))
                {
                    return true;
                }
            }
            catch (final RuntimeException e)
            {
                p.broken = true;
                ColonyRelations.LOGGER.warn("[colonyrelations] romance veto from {} failed and is switched off until restart: {}", p.sender, e.toString());
            }
        }
        return false;
    }

    /** For status lines: who sent a veto. */
    public static String summary()
    {
        if (PROVIDERS.isEmpty())
        {
            return "-";
        }
        final StringBuilder b = new StringBuilder();
        for (final Provider p : PROVIDERS)
        {
            b.append(b.isEmpty() ? "" : ", ").append(p.sender).append(p.broken ? " (off)" : "");
        }
        return b.toString();
    }
}
