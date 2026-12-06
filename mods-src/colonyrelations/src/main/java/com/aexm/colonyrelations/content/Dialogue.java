package com.aexm.colonyrelations.content;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Assembles a line from opener + body + closer fragments (spec section 9).
 * <ul>
 *     <li>Filters: context, job group, tier, romantic state, mood band, time of day, weather, traits.</li>
 *     <li>Weights: job + state match ×4, job only ×2, general ×1 (times the pool's own weight).</li>
 *     <li>No-repeat buffer: the last 8 fragment keys per citizen–player pair are skipped (cleared if that empties a part).</li>
 *     <li>Low mood swaps the opener pool for curt openers ({@code "moods": ["low"]}).</li>
 *     <li>A matching {@code "part": "line"} pool replaces the assembled line (whole-line overrides for key moments).</li>
 * </ul>
 * Placeholders are positional translation arguments so the client translates them:
 * %1$s player, %2$s citizen, %3$s job, %4$s item, %5$s time of day, %6$s weather, %7$s building, %8$s spouse,
 * %9$s spouse term, %10$s memory.
 */
public final class Dialogue
{
    public static final int NO_REPEAT = 8;

    /** Everything the filters look at. Strings are lower-case ids. */
    public record Context(String context, String jobGroup, String tier, String state, String mood, String time, String weather,
                          Set<String> traits)
    {
    }

    private static final Map<String, Deque<String>> RECENT = new HashMap<>();
    private static final Random RANDOM = new Random();

    private Dialogue()
    {
    }

    public static void invalidate()
    {
        RECENT.clear();
    }

    /** Mood band from MineColonies happiness (0–10): low &lt; 4, mid 4–7, high &gt; 7. */
    public static String moodBand(final double happiness)
    {
        return happiness < 4 ? "low" : happiness > 7 ? "high" : "mid";
    }

    public static String timeOfDay(final long dayTime)
    {
        final long t = Math.floorMod(dayTime, 24000L);
        return t < 4000 ? "morning" : t < 11000 ? "day" : t < 14000 ? "evening" : "night";
    }

    /**
     * @param pairKey no-repeat key, e.g. "c:12|p:uuid".
     * @param args    the positional placeholder values (see class doc).
     * @return the line, or a fallback key when no pool matches.
     */
    public static MutableComponent line(final Context ctx, final String pairKey, final Object... args)
    {
        final Deque<String> recent = RECENT.computeIfAbsent(pairKey, k -> new ArrayDeque<>());
        final List<String> keys = new ArrayList<>();

        final String whole = pick(ctx, "line", recent);
        if (whole != null)
        {
            keys.add(whole);
        }
        else
        {
            final String body = pick(ctx, "body", recent);
            if (body == null)
            {
                return Component.translatable("colonyrelations.dlg.fallback", args);
            }
            final String opener = RANDOM.nextFloat() < 0.7f ? pick(ctx, "opener", recent) : null;
            final String closer = RANDOM.nextFloat() < 0.4f ? pick(ctx, "closer", recent) : null;
            if (opener != null)
            {
                keys.add(opener);
            }
            keys.add(body);
            if (closer != null)
            {
                keys.add(closer);
            }
        }

        final MutableComponent out = Component.empty();
        for (int i = 0; i < keys.size(); i++)
        {
            if (i > 0)
            {
                out.append(" ");
            }
            out.append(Component.translatable(keys.get(i), args));
            recent.addLast(keys.get(i));
            while (recent.size() > NO_REPEAT)
            {
                recent.removeFirst();
            }
        }
        return out;
    }

    private record Weighted(String key, int weight)
    {
    }

    private static String pick(final Context ctx, final String part, final Deque<String> recent)
    {
        final List<DialoguePool> pools = new ArrayList<>();
        boolean anyLowOpener = false;
        for (final DialoguePool p : DataLoader.DIALOGUE.entries().values())
        {
            if (p.context().equals(ctx.context()) && p.part().equals(part) && matches(p, ctx))
            {
                pools.add(p);
                anyLowOpener |= p.moods().contains("low");
            }
        }
        if ("opener".equals(part) && "low".equals(ctx.mood()) && anyLowOpener)
        {
            pools.removeIf(p -> !p.moods().contains("low"));
        }
        final List<Weighted> candidates = new ArrayList<>();
        for (final DialoguePool p : pools)
        {
            final boolean job = !p.jobGroups().isEmpty();
            final boolean state = !p.tiers().isEmpty() || !p.states().isEmpty();
            final int w = p.weight() * (job && state ? 4 : job ? 2 : 1);
            for (final String key : p.lines())
            {
                candidates.add(new Weighted(key, w));
            }
        }
        if (candidates.isEmpty())
        {
            return null;
        }
        List<Weighted> fresh = candidates.stream().filter(c -> !recent.contains(c.key())).toList();
        if (fresh.isEmpty())
        {
            recent.clear();
            fresh = candidates;
        }
        int total = 0;
        for (final Weighted c : fresh)
        {
            total += c.weight();
        }
        int r = RANDOM.nextInt(total);
        for (final Weighted c : fresh)
        {
            r -= c.weight();
            if (r < 0)
            {
                return c.key();
            }
        }
        return fresh.get(0).key();
    }

    private static boolean matches(final DialoguePool p, final Context ctx)
    {
        return (p.jobGroups().isEmpty() || p.jobGroups().contains(ctx.jobGroup()))
            && (p.tiers().isEmpty() || p.tiers().contains(ctx.tier()))
            && (p.states().isEmpty() || p.states().contains(ctx.state()))
            && (p.moods().isEmpty() || p.moods().contains(ctx.mood()))
            && (p.times().isEmpty() || p.times().contains(ctx.time()))
            && (p.weathers().isEmpty() || p.weathers().contains(ctx.weather()))
            && (p.traits().isEmpty() || p.traits().stream().anyMatch(ctx.traits()::contains));
    }
}
