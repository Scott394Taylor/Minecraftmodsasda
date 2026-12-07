package com.aexm.colonyrelations.integration;

import com.aexm.colonyrelations.ColonyRelations;
import com.minecolonies.api.colony.IColony;
import net.minecraft.core.BlockPos;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Phase 5: faith from Colony Nations' Religion module over NeoForge InterModComms (IMC), like {@link Vetoes}, so neither
 * mod needs the other on its classpath. Colony Nations with Religion Phase 5a sends three methods (its
 * {@code integration/FaithLink} and {@code docs/religion/design.md} section 23); without them nothing changes.
 * <ul>
 *   <li>{@value #METHOD_FAITH}: {@code Function<UUID, String>}, a citizen's tradition id, or null.</li>
 *   <li>{@value #METHOD_AFFINITY}: {@code BiFunction<String, String, Double>}, two traditions' faith factor in -1..+1:
 *       +1 the same, below 0 different (less for close traditions), 0 unknown. The affinity baseline adds
 *       {@code faithAffinity} x the factor ({@link com.aexm.colonyrelations.core.Compatibility#withFaith}).</li>
 *   <li>{@value #METHOD_OFFICIANT}: {@code Function<Map<String, Object>, Map<String, Object>>}. Request {@code colony},
 *       {@code rite} ({@code wedding} or {@code funeral}), {@code tradition}; answer {@code citizen}, {@code name},
 *       {@code title} (a lang key), {@code pos} (BlockPos), or null when no clergy of that faith officiate it there.</li>
 * </ul>
 * The last message of each method wins. A provider that throws is logged once and switched off until restart; the
 * game then works as without it (no faith factor, ceremonies as before).
 */
public final class Faiths
{
    public static final String METHOD_FAITH = "citizen_faith";
    public static final String METHOD_AFFINITY = "faith_affinity";
    public static final String METHOD_OFFICIANT = "rite_officiant";
    public static final String WEDDING = "wedding";
    public static final String FUNERAL = "funeral";

    /** Who officiates a rite: the clergy citizen, their name and title (a lang key), and their temple. */
    public record Officiant(int citizenId, String name, String title, @Nullable BlockPos pos)
    {
    }

    private static final class Provider<T>
    {
        final String sender;
        final T fn;
        volatile boolean broken;

        Provider(final String sender, final T fn)
        {
            this.sender = sender;
            this.fn = fn;
        }

        void fail(final String method, final RuntimeException e)
        {
            broken = true;
            ColonyRelations.LOGGER.warn("[colonyrelations] IMC {} from {} failed and is switched off until restart: {}", method, sender, e.toString());
        }
    }

    private static volatile Provider<Function<UUID, String>> faith;
    private static volatile Provider<BiFunction<String, String, Double>> affinity;
    private static volatile Provider<Function<Map<String, Object>, Map<String, Object>>> officiant;

    private Faiths()
    {
    }

    @SuppressWarnings("unchecked")
    public static void process(final InterModProcessEvent event)
    {
        event.getIMCStream(m -> METHOD_FAITH.equals(m) || METHOD_AFFINITY.equals(m) || METHOD_OFFICIANT.equals(m)).forEach(msg -> {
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
            final String m = msg.method();
            if (METHOD_FAITH.equals(m) && payload instanceof Function<?, ?> fn)
            {
                faith = new Provider<>(msg.senderModId(), (Function<UUID, String>) fn);
            }
            else if (METHOD_AFFINITY.equals(m) && payload instanceof BiFunction<?, ?, ?> fn)
            {
                affinity = new Provider<>(msg.senderModId(), (BiFunction<String, String, Double>) fn);
            }
            else if (METHOD_OFFICIANT.equals(m) && payload instanceof Function<?, ?> fn)
            {
                officiant = new Provider<>(msg.senderModId(), (Function<Map<String, Object>, Map<String, Object>>) fn);
            }
            else
            {
                ColonyRelations.LOGGER.warn("[colonyrelations] IMC {} from {} has the wrong type; ignored", m, msg.senderModId());
                return;
            }
            ColonyRelations.LOGGER.info("[colonyrelations] {} now tells us about faith (IMC {})", msg.senderModId(), m);
        });
    }

    /** The citizen's tradition id, or null. Server thread only. */
    @Nullable
    public static String faith(@Nullable final UUID citizen)
    {
        final Provider<Function<UUID, String>> p = faith;
        if (p == null || p.broken || citizen == null)
        {
            return null;
        }
        try
        {
            final String t = p.fn.apply(citizen);
            return t == null || t.isBlank() ? null : t;
        }
        catch (final RuntimeException e)
        {
            p.fail(METHOD_FAITH, e);
            return null;
        }
    }

    /** Two traditions' faith factor in -1..+1; 0 when either is unknown or no provider answers. */
    public static double affinity(@Nullable final String a, @Nullable final String b)
    {
        final Provider<BiFunction<String, String, Double>> p = affinity;
        if (p == null || p.broken || a == null || b == null)
        {
            return 0.0;
        }
        try
        {
            final Double d = p.fn.apply(a, b);
            return d == null || d.isNaN() ? 0.0 : Math.max(-1.0, Math.min(1.0, d));
        }
        catch (final RuntimeException e)
        {
            p.fail(METHOD_AFFINITY, e);
            return 0.0;
        }
    }

    /** Who officiates this rite for this faith in the colony, or null. Server thread only. */
    @Nullable
    public static Officiant officiant(@Nullable final IColony colony, final String rite, @Nullable final String tradition)
    {
        final Provider<Function<Map<String, Object>, Map<String, Object>>> p = officiant;
        if (p == null || p.broken || colony == null || tradition == null || tradition.isBlank())
        {
            return null;
        }
        final Map<String, Object> request = new HashMap<>();
        request.put("colony", colony);
        request.put("rite", rite);
        request.put("tradition", tradition);
        try
        {
            final Map<String, Object> out = p.fn.apply(request);
            if (out == null || !(out.get("name") instanceof String name) || !(out.get("title") instanceof String title))
            {
                return null;
            }
            final int id = out.get("citizen") instanceof Integer i ? i : -1;
            return new Officiant(id, name, title, out.get("pos") instanceof BlockPos pos ? pos : null);
        }
        catch (final RuntimeException e)
        {
            p.fail(METHOD_OFFICIANT, e);
            return null;
        }
    }

    /** For status lines: who tells us about faith. */
    public static String summary()
    {
        final StringBuilder b = new StringBuilder();
        for (final Provider<?> p : new Provider<?>[] {faith, affinity, officiant})
        {
            if (p != null && b.indexOf(p.sender) < 0)
            {
                b.append(b.isEmpty() ? "" : ", ").append(p.sender).append(p.broken ? " (partly off)" : "");
            }
        }
        return b.isEmpty() ? "-" : b.toString();
    }
}
