package com.aexm.colonynations.government;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.Rng;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * One day of government for every faction (Phase 2; docs/government/design.md sections 11 to 13). Pure: the caller
 * passes the Town Hall level and, for player factions, Popular Support, which come from MineColonies.
 * <ul>
 *   <li>Stats drift and Influence is earned ({@link GovStats}).</li>
 *   <li>AI rulers name an heir; every {@link #POLICY_REVIEW} days (staggered by faction) an AI faction reviews its
 *       policies ({@link Policies#aiReview}).</li>
 *   <li>Player factions keep only the policies their Town Hall level has slots for, and their staffed ministries
 *       review their policies under the player's delegation levels ({@link Delegation}).</li>
 * </ul>
 * Successions and the Polis's elections run with the other leader changes ({@code nation/Succession#day}).
 * Phase 6: after each faction's day, {@link GovEvents#day} ends lasting event effects and may bring an event, then
 * {@link Reforms#day} counts unrest and moves reforms and risings on. Phase 7: before the factions,
 * {@code war/Captives#day} moves war captives on (flight, revolts, AI ransom and release, opinions).
 * Phase 7 part 2: in each AI faction's day, {@link Sultanate#day} runs the Sultanate's jizya, devshirme levy and Janissary corps.
 * Phase 7 part 3c: then {@link Institutions#day} runs the other institutions' daily rules (design section 27).
 * Random draws use their own seeds (faction id, leader seed and day), so they do not disturb other systems' rolls.
 */
public final class GovernmentDay
{
    public static final int POLICY_REVIEW = 10;
    private static final long HEIR_SALT = 0x4E1A7L;
    private static final long POLICY_SALT = 0x9071C1L;
    private static final long DELEGATION_SALT = 0xDE1E6L;

    /** {@code policies}: policies switched on; {@code stats}: daily stat change switched on. */
    public record Settings(boolean policies, boolean stats, int electionDays, boolean ministries)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, 120, true);
        }
    }

    private GovernmentDay()
    {
    }

    public static SplittableRandom rng(final Nation n, final long day, final long salt)
    {
        return new SplittableRandom(Rng.mix((n.id == null ? 0 : n.id.hashCode()) * 0x9E3779B97F4A7C15L ^ n.leaderSeed ^ day * 31 ^ salt));
    }

    /** Town Hall level an AI faction counts with: its capital's tier (hamlet 1, village 2, town 3, city 4). */
    public static int aiTownHall(final WorldState state, final Nation n)
    {
        final Settlement cap = state.settlement(n.capital);
        return cap == null ? 1 : cap.tier.minTownHallLevel;
    }

    /** Every {@link #POLICY_REVIEW} days, staggered by faction id. */
    public static boolean reviewDay(final Nation n, final long day)
    {
        return Math.floorMod(day + (n.id == null ? 0 : n.id.hashCode()), POLICY_REVIEW) == 0;
    }

    public static boolean famine(final WorldState state, final Nation n)
    {
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s != null && s.famineDays > 0)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Runs the day. {@code player} describes a player faction's capital colony (Town Hall level, -1 when not loaded:
     * then nothing is pruned or delegated; staffed seats; owner online); {@code playerSupport} its Popular Support 0..100.
     */
    public static void run(final WorldState state, final Content content, final long day, final Settings cfg,
                           final Function<Nation, Delegation.Context> player, final ToDoubleFunction<Nation> playerSupport)
    {
        run(state, content, day, cfg, player, playerSupport, Reforms.Settings.off());
    }

    /**
     * As above, then Phase 6 (design section 21): unrest, reforms and risings ({@link Reforms#day}) for each faction
     * after its stats moved. Returns what they did, for the news.
     */
    public static List<Reforms.Change> run(final WorldState state, final Content content, final long day, final Settings cfg,
                                           final Function<Nation, Delegation.Context> player, final ToDoubleFunction<Nation> playerSupport,
                                           final Reforms.Settings reforms)
    {
        return run(state, content, day, cfg, player, playerSupport, reforms, GovEvents.Settings.off()).reforms();
    }

    /** What a day of government did, for the news: reforms and risings, government events, captives (Phase 7). */
    public record Day(List<Reforms.Change> reforms, List<GovEvents.Fired> events, List<com.aexm.colonynations.war.Captives.News> captives,
                      List<Sultanate.News> sultanate, List<Institutions.Done> institutions)
    {
    }

    /**
     * As above, with Phase 6 part 2 (design section 22): before the reforms, each faction's lasting event effects end
     * when due and an event may happen ({@link GovEvents#day}).
     */
    public static Day run(final WorldState state, final Content content, final long day, final Settings cfg,
                          final Function<Nation, Delegation.Context> player, final ToDoubleFunction<Nation> playerSupport,
                          final Reforms.Settings reforms, final GovEvents.Settings events)
    {
        final List<GovEvents.Fired> fired = new ArrayList<>();
        final List<Reforms.Change> changes = new ArrayList<>();
        // Phase 7 (design section 23): captives flee, revolt and are decided on first, so today's Stability target sees them.
        final List<com.aexm.colonynations.war.Captives.News> captives = com.aexm.colonynations.war.Captives.day(state, content, day);
        final List<Sultanate.News> sultanate = new ArrayList<>();
        final List<Institutions.Done> institutions = new ArrayList<>();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (n.ended() || n.gov == null || n.government == null || !content.governments.containsKey(n.government))
            {
                continue;
            }
            // Phase 6 part 2: lasting event effects end on their day, before today's targets use them.
            GovEvents.expire(n.gov, day);
            // Phase 7 part 2 (design section 24): the Sultanate's jizya, levy and Janissary corps, before today's stats.
            sultanate.addAll(Sultanate.day(state, content, n, day));
            // Phase 7 part 3c (design section 27): the other institutions' daily rules (progress, relief, compensation, ...).
            institutions.addAll(Institutions.day(state, content, n, day));
            final boolean ai = n.isAi();
            // Phase 3: seat effectiveness first, so today's targets use it; then the AI council (design section 16).
            final Delegation.Context ctx = ai ? null : player.apply(n);
            if (cfg.ministries())
            {
                if (ai)
                {
                    final int level = aiTownHall(state, n);
                    Ministries.updateAi(content, n, level);
                    // Spec 10 governors (docs/overhaul/design.md 6.2): a councillor away governing leaves the seat vacant.
                    com.aexm.colonynations.overhaul.order.Governors.seatsAway(state, n, level);
                    if (Ministries.councilDay(n, day))
                    {
                        Ministries.council(state, content, n, day, level);
                    }
                }
                else if (ctx != null)
                {
                    Ministries.updatePlayer(n, ctx);
                    com.aexm.colonynations.overhaul.order.Governors.seatsAway(state, n, ctx.townHall());
                }
            }
            if (cfg.stats())
            {
                GovStats.day(content, n, ai ? Successions.aiSupport(state, n) : playerSupport.applyAsDouble(n));
            }
            if (ai)
            {
                Successions.designateHeir(content, n, day, rng(n, day, HEIR_SALT));
                if (cfg.policies() && reviewDay(n, day))
                {
                    Policies.aiReview(content, n, aiTownHall(state, n), day, famine(state, n), rng(n, day, POLICY_SALT));
                }
            }
            else if (cfg.policies())
            {
                if (ctx != null && ctx.townHall() >= 0)
                {
                    Policies.prune(content, n, ctx.townHall());
                    if (reviewDay(n, day))
                    {
                        Delegation.review(content, n, day, ctx, rng(n, day, DELEGATION_SALT));
                    }
                }
            }
            fired.addAll(GovEvents.day(state, content, n, day, events));
            changes.addAll(Reforms.day(state, content, n, day, reforms));
        }
        return new Day(changes, fired, captives, sultanate, institutions);
    }
}
