package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.CoalitionFormedEvent;
import com.aexm.colonynations.api.event.PowerRankChangedEvent;
import com.aexm.colonynations.api.event.StrategyChangedEvent;
import com.aexm.colonynations.api.event.ThreatThresholdCrossedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.BopWeightsDef;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerDay;
import com.aexm.colonynations.power.PowerInputs;
import com.aexm.colonynations.power.PowerSources;
import com.aexm.colonynations.power.perception.Estimate;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.power.strategy.Coalitions;
import com.aexm.colonynations.power.strategy.StrategyDay;
import com.aexm.colonynations.power.strategy.StrategyEffects;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.power.threat.ThreatDay;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.territory.TerritoryMap;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.compatibility.Compatibility;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.api.inventory.InventoryCitizen;
import com.minecolonies.api.research.IResearchEffectManager;
import com.minecolonies.api.research.util.ResearchConstants;
import com.minecolonies.api.util.ItemStackUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

/**
 * Server side of Factions module 04, Phase 1 (docs/power/design.md section 5): each dawn reads what only the server can
 * (guards of real MineColonies colonies, territory chunk counts, other mods' providers), runs {@link PowerDay}, and
 * posts {@link PowerRankChangedEvent}s. MineColonies is only read, through its public API (ground-truth section 1).
 */
public final class PowerService
{
    /** Other mods' inputs (API {@code registerPowerInput}); kept across servers. */
    private static final List<PowerInputs.Provider> PROVIDERS = new CopyOnWriteArrayList<>();
    /** Other mods' spies (API {@code registerIntelligenceSource}): true gives alliance-level intelligence. By id. */
    private static final Map<String, BiPredicate<String, String>> SPIES = new java.util.concurrent.ConcurrentHashMap<>();

    /** MineColonies research effects that strengthen guards (ResearchConstants, ground-truth section 1.4). */
    private static final List<ResourceLocation> MILITARY_RESEARCH = List.of(ResearchConstants.MELEE_DAMAGE, ResearchConstants.ARCHER_DAMAGE,
        ResearchConstants.HEALTH_BOOST, ResearchConstants.MELEE_ARMOR, ResearchConstants.ARCHER_ARMOR, ResearchConstants.ARMOR_DURABILITY,
        ResearchConstants.BLOCK_ATTACKS, ResearchConstants.SHIELD_USAGE, ResearchConstants.PLATE_ARMOR, ResearchConstants.RETREAT,
        ResearchConstants.GUARD_CRIT);

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final NationsService svc;
    private final Set<String> failedProviders = new HashSet<>();
    private long lastNanos;
    private long threatNanos;
    private long strategyNanos;
    /** The dawn run spread over ticks: the day still to work out (-1: none), the next stage, the threats for the strategies. */
    private static final int DONE = 3;
    private long pendingDay = -1;
    private int stage;
    private ThreatDay.Result pendingThreats;
    private int strategyErrors;
    private int errors;
    private int threatErrors;

    PowerService(final NationsService svc)
    {
        this.svc = svc;
    }

    public static void register(final PowerInputs.Provider provider)
    {
        if (provider != null && provider.id() != null && provider.pillar() != null)
        {
            PROVIDERS.removeIf(p -> p.id().equals(provider.id()));
            PROVIDERS.add(provider);
        }
    }

    /** Adds or replaces another mod's spy source (spec 04 2.1 "Alliance or spy"). A source that throws counts false. */
    public static void registerSpies(final String id, final BiPredicate<String, String> source)
    {
        if (id != null && source != null)
        {
            SPIES.put(id, source);
        }
    }

    /** True when any registered source reports a spy of {@code observer} with {@code target}. */
    private boolean spy(final String observer, final String target)
    {
        for (final Map.Entry<String, BiPredicate<String, String>> e : SPIES.entrySet())
        {
            try
            {
                if (e.getValue().test(observer, target))
                {
                    return true;
                }
            }
            catch (final RuntimeException ex)
            {
                if (failedProviders.add("spy:" + e.getKey()))
                {
                    ColonyNations.LOGGER.warn("[colonynations] intelligence source '{}' failed; it counts as no spy", e.getKey(), ex);
                }
            }
        }
        return false;
    }

    /** Wall time of the last threat run, nanoseconds. */
    public long threatNanos()
    {
        return threatNanos;
    }

    /** Wall time of the last computation, nanoseconds. */
    public long lastNanos()
    {
        return lastNanos;
    }

    /**
     * A new day: the run is spread over the next three server ticks (design section 5), the index first, then the
     * threats, then the strategies with their effects, so that no single tick carries all of it. The dawn tick itself
     * already carries every other module's day.
     */
    void onNewDay(final long day)
    {
        pendingThreats = null;
        if (!NationsConfig.POWER.get())
        {
            pendingDay = -1;
            effects(day, false);
            return;
        }
        pendingDay = day;
        stage = 0;
    }

    /** One stage of a pending dawn run per server tick; called before the clock advances, so never on the dawn tick itself. */
    void tick()
    {
        if (pendingDay < 0)
        {
            return;
        }
        final long day = pendingDay;
        final long t0 = System.nanoTime();
        switch (stage)
        {
            case 0 ->
            {
                stage = index(day) < 0 ? DONE : 1;
                lastNanos = System.nanoTime() - t0;
            }
            case 1 ->
            {
                pendingThreats = threats(day);
                stage = pendingThreats == null ? DONE : 2;
                threatNanos = System.nanoTime() - t0;
                lastNanos += threatNanos;
            }
            default ->
            {
                strategies(pendingThreats, day);
                stage = DONE;
                final long took = System.nanoTime() - t0;
                threatNanos += took;
                lastNanos += took;
            }
        }
        if (stage >= DONE)
        {
            pendingDay = -1;
            pendingThreats = null;
        }
    }

    /** True while a dawn run still has stages to do (GameTests). */
    public boolean pending()
    {
        return pendingDay >= 0;
    }

    /**
     * Works everything out now, in one go (the command {@code power now}, GameTests): the index, then the threats, the
     * strategies and their effects. Replaces a dawn run still pending. Returns the factions ranked, -1 on error.
     */
    public int computeNow(final long day)
    {
        pendingDay = -1;
        pendingThreats = null;
        final long t0 = System.nanoTime();
        try
        {
            final int ranked = index(day);
            if (ranked >= 0)
            {
                final long t1 = System.nanoTime();
                try
                {
                    strategies(threats(day), day);
                }
                finally
                {
                    threatNanos = System.nanoTime() - t1;
                }
            }
            return ranked;
        }
        finally
        {
            lastNanos = System.nanoTime() - t0;
        }
    }

    /** Stage 1: the Power Index (design sections 2 to 5). Returns the factions ranked, -1 on error (yesterday's scores stay). */
    private int index(final long day)
    {
        try
        {
            final WorldState state = svc.state();
            final PowerSources.Extras extras = new PowerSources.Extras(guardQuality(state, svc.content().bopWeights()), territory(), PROVIDERS,
                (id, e) -> {
                    if (failedProviders.add(id))
                    {
                        ColonyNations.LOGGER.warn("[colonynations] Balance of Power input '{}' failed; it counts 0", id, e);
                    }
                });
            for (final PowerDay.RankChange c : PowerDay.run(state, svc.content(), extras, day))
            {
                NeoForge.EVENT_BUS.post(new PowerRankChangedEvent(c.faction(), c.oldRank(), c.newRank(), c.bop()));
            }
            svc.markDirty();
            return state.power.size();
        }
        catch (final RuntimeException e)
        {
            if (errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] Balance of Power failed today; keeping yesterday's scores", e);
            }
            return -1;
        }
    }

    /**
     * Stage 2, Phase 2: every pair's threat (design section 11.4). Returns the run for the strategies, or null when
     * threats are switched off (the strategy effects are then cleared) or failed (yesterday's stay).
     */
    private ThreatDay.Result threats(final long day)
    {
        if (!NationsConfig.POWER_THREAT.get())
        {
            effects(day, false);
            return null;
        }
        try
        {
            final ThreatDay.Result result = ThreatDay.runFull(svc.state(), svc.content(), proximity(), this::spy, day);
            for (final ThreatDay.Crossing c : result.crossings())
            {
                NeoForge.EVENT_BUS.post(new ThreatThresholdCrossedEvent(c.observer(), c.source(), c.oldLevel(), c.newLevel(), c.threat()));
            }
            svc.markDirty();
            return result;
        }
        catch (final RuntimeException e)
        {
            if (threatErrors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] Balance of Power threats failed today; keeping yesterday's", e);
            }
            return null;
        }
    }

    /** Stage 3, Phase 3: every AI faction's strategies (design section 12.5) and their effects (13); an error keeps yesterday's. */
    private void strategies(final ThreatDay.Result result, final long day)
    {
        if (result == null)
        {
            return;
        }
        if (!NationsConfig.POWER_STRATEGIES.get())
        {
            effects(day, false);
            return;
        }
        final long t0 = System.nanoTime();
        try
        {
            for (final StrategyDay.Change c : StrategyDay.run(svc.state(), svc.content(), result, day))
            {
                NeoForge.EVENT_BUS.post(new StrategyChangedEvent(c.observer(), c.target(), c.oldStrategy() == null ? null : c.oldStrategy().id(),
                    c.newStrategy() == null ? null : c.newStrategy().id(), c.score()));
            }
            svc.markDirty();
            effects(day, NationsConfig.POWER_STRATEGY_EFFECTS.get());
        }
        catch (final RuntimeException e)
        {
            if (strategyErrors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] Balance of Power strategies failed today; keeping yesterday's", e);
            }
        }
        finally
        {
            strategyNanos = System.nanoTime() - t0;
        }
    }

    /**
     * Phase 3b (design section 13): stances, upkeep, tribute and opinion drift, the territory drive hook, coalitions.
     * {@code on} false clears every effect (stances emptied, drift fades, drive 1, no coalition).
     */
    private void effects(final long day, final boolean on)
    {
        StrategyEffects.enabled = on;
        final WorldState state = svc.state();
        final StrategyEffects.Day d = StrategyEffects.day(state, svc.content(), day);
        for (final StrategyEffects.Tribute t : d.tributes())
        {
            state.log(new LedgerEntry(day, t.payer(), t.receiver(), "colonynations.ledger.tribute", List.of(Ledger.nation(t.payer()),
                Ledger.nation(t.receiver()), String.valueOf(t.amount()))), NationsConfig.LEDGER_SIZE.get());
        }
        final Map<String, Double> drives = Map.copyOf(StrategyEffects.drives(state, svc.content()));
        TerritoryInputs.balanceOfPower = drives.isEmpty() ? id -> 1.0 : id -> drives.getOrDefault(id, 1.0);
        for (final Coalitions.Change c : Coalitions.run(state, svc.content(), day))
        {
            if (c.kind() == Coalitions.Kind.FORMED)
            {
                NeoForge.EVENT_BUS.post(new CoalitionFormedEvent(c.coalition().id, c.coalition().target, c.coalition().members));
                state.log(new LedgerEntry(day, c.coalition().members.get(0), c.coalition().target, "colonynations.ledger.coalition_formed",
                    List.of(Ledger.nation(c.coalition().target), String.valueOf(c.coalition().members.size()))), NationsConfig.LEDGER_SIZE.get());
            }
        }
        svc.markDirty();
    }

    /** Time the last strategy run took (GameTest note). */
    public long strategyNanos()
    {
        return strategyNanos;
    }

    /**
     * Phase 3: works out {@code observer}'s choice toward {@code target} now with every candidate's score (the
     * command's explanation, design 12). Null when either has no Balance of Power, the observer is a player's faction,
     * or the pair calls for no strategy.
     */
    public StrategyRecord strategyNow(final String observer, final String target)
    {
        final WorldState state = svc.state();
        final Nation a = state.nation(observer);
        final Nation b = state.nation(target);
        if (a == null || b == null || a == b || !a.isAi() || a.gov == null || !state.power.containsKey(observer) || !state.power.containsKey(target))
        {
            return null;
        }
        final ThreatRecord r = threatNow(observer, target);
        if (r == null)
        {
            return null;
        }
        final ThreatDay.World w = new ThreatDay.World(state, svc.content(), state.day);
        final ThreatDay.Result saved = new ThreatDay.Result(List.of(), currentThreats(state), w);
        final StrategyDay.Index ix = new StrategyDay.Index(state, saved);
        return StrategyDay.choose(svc.content(), svc.content().threat().strategy, w, ix, a, b, r,
            state.strategies.get(StrategyRecord.key(observer, target)), state.day);
    }

    /** The saved threats grouped by observer (the strategy index of a command run). */
    private static Map<String, List<ThreatRecord>> currentThreats(final WorldState state)
    {
        final Map<String, List<ThreatRecord>> out = new LinkedHashMap<>();
        for (final ThreatRecord r : state.threats.values())
        {
            out.computeIfAbsent(r.observer, k -> new java.util.ArrayList<>()).add(r);
        }
        return out;
    }

    /**
     * GameTest hook (like {@code EventService.treatAsOnline}): a proximity for chosen pairs, null for every other pair.
     * The strategy GameTests pin "next to" for their own factions so the result does not depend on terrain sampling
     * (the territory module's proximity has its own GameTest). Null in play.
     */
    public static volatile java.util.function.BiFunction<String, String, Double> testProximity;

    /** The territory module's proximity while it runs (spec 03 Phase 4), else null (the straight-distance fallback). */
    private ThreatDay.Proximity proximity()
    {
        final ThreatDay.Proximity real = moduleProximity();
        final java.util.function.BiFunction<String, String, Double> hook = testProximity;
        if (hook == null)
        {
            return real;
        }
        final WorldState state = svc.state();
        return (a, b) -> {
            final Double v = hook.apply(a, b);
            if (v != null)
            {
                return v;
            }
            return real != null ? real.of(a, b)
                : ThreatDay.fallbackProximity(state, svc.content().threat(), state.nation(a), state.nation(b));
        };
    }

    private ThreatDay.Proximity moduleProximity()
    {
        if (!TerritoryAdjacency.enabled())
        {
            return null;
        }
        final TerritoryAdjacency adj = svc.territory().adjacency();
        return adj == null ? null : (a, b) -> adj.view(a, b).proximity();
    }

    /**
     * What {@code observer} (a faction id; null for a player with no faction) believes about {@code target}'s power
     * today (design section 10): exact for its own faction, else an estimate with its intelligence's error band. Null
     * when the target has no Balance of Power yet.
     */
    public Estimate estimate(final String observer, final String target)
    {
        final WorldState state = svc.state();
        final ThreatDay.World w = new ThreatDay.World(state, svc.content(), state.day);
        final Nation o = observer == null ? null : state.nation(observer);
        return ThreatDay.perceive(w, this::spy, o, target);
    }

    /** The same for many targets at once (the panel's ranking), sharing one index of the world. */
    public Map<String, Estimate> estimates(final String observer, final java.util.Collection<String> targets)
    {
        final WorldState state = svc.state();
        final ThreatDay.World w = new ThreatDay.World(state, svc.content(), state.day);
        final Nation o = observer == null ? null : state.nation(observer);
        final Map<String, Estimate> out = new LinkedHashMap<>();
        for (final String t : targets)
        {
            final Estimate e = ThreatDay.perceive(w, this::spy, o, t);
            if (e != null)
            {
                out.put(t, e);
            }
        }
        return out;
    }

    /** The threat {@code observer} perceives from {@code source} right now (computed, not read from the save); null if not known. */
    public ThreatRecord threatNow(final String observer, final String source)
    {
        final WorldState state = svc.state();
        final Nation a = state.nation(observer);
        final Nation b = state.nation(source);
        if (a == null || b == null || a == b || !state.power.containsKey(observer) || !state.power.containsKey(source))
        {
            return null;
        }
        final ThreatDay.World w = new ThreatDay.World(state, svc.content(), state.day);
        final ThreatRecord r = ThreatDay.pair(w, proximity(), this::spy, a, b);
        final ThreatRecord old = state.threats.get(ThreatRecord.key(observer, source));
        r.level = com.aexm.colonynations.power.threat.Threat.level(w.def, old == null ? 0 : old.level, r.threat);
        return r;
    }

    /** Territory chunks held per faction over every dimension (spec 03), empty when territory is off. */
    private Map<String, Double> territory()
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final TerritoryService.Dim d : svc.territory().dims().values())
        {
            final TerritoryMap m = d.engine.map;
            final int[] counts = m.counts();
            for (int i = 0; i < counts.length; i++)
            {
                final String f = counts[i] > 0 ? m.faction(i) : null;
                if (f != null)
                {
                    out.merge(f, (double) counts[i], Double::sum);
                }
            }
        }
        return out;
    }

    /** Guard quality of every settlement that is a real MineColonies colony (design section 2.2). */
    private Map<String, Double> guardQuality(final WorldState state, final BopWeightsDef w)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final Nation n : state.nations.values())
        {
            if (n.ended())
            {
                continue;
            }
            for (final Settlement s : Factions.holdings(state, n))
            {
                final IColony colony = s.colonyId < 0 ? null : RealColonies.colony(s);
                if (colony != null)
                {
                    out.put(s.id, PowerSources.quality(ratings(colony, w.guard), w.guard));
                }
            }
        }
        return out;
    }

    /** Every guard's rating in one colony: armour, best weapon, primary combat skill, the colony's military research. */
    static List<Double> ratings(final IColony colony, final BopWeightsDef.Guard g)
    {
        int research = 0;
        final IResearchEffectManager effects = colony.getResearchManager().getResearchEffects();
        for (final ResourceLocation id : MILITARY_RESEARCH)
        {
            if (effects.getEffectStrength(id) > 0)
            {
                research++;
            }
        }
        final List<Double> out = new ArrayList<>();
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            final IJob<?> job = c.getJob();
            if (job == null || !job.isGuard())
            {
                continue;
            }
            final InventoryCitizen inv = c.getInventory();
            int armour = 0;
            for (final EquipmentSlot slot : ARMOR)
            {
                final ItemStack st = inv.getArmorInSlot(slot);
                if (!st.isEmpty())
                {
                    armour += ItemStackUtils.getArmorLevel(st);
                }
            }
            int weapon = 0;
            for (int i = 0; i < inv.getSlots(); i++)
            {
                final ItemStack st = inv.getStackInSlot(i);
                if (!st.isEmpty() && (ModEquipmentTypes.sword.get().checkIsEquipment(st) || ModEquipmentTypes.bow.get().checkIsEquipment(st)
                    || ModEquipmentTypes.crossbow.get().checkIsEquipment(st)))
                {
                    weapon = Math.max(weapon, Compatibility.getItemLevel(st));
                }
            }
            out.add(PowerSources.guardRating(armour / 4.0, weapon, level(c, job), research, g));
        }
        return out;
    }

    /** The guard's primary combat skill (ModGuardTypesInitializer); an unknown guard job uses the best of the three. */
    private static int level(final ICitizenData c, final IJob<?> job)
    {
        final String id = job.getJobRegistryEntry() == null ? "" : job.getJobRegistryEntry().getKey().getPath();
        final Skill skill = switch (id)
        {
            case "knight", "huscarl" -> Skill.Adaptability;
            case "ranger", "marksman" -> Skill.Agility;
            case "druid" -> Skill.Mana;
            default -> null;
        };
        if (skill != null)
        {
            return c.getCitizenSkillHandler().getLevel(skill);
        }
        return Math.max(c.getCitizenSkillHandler().getLevel(Skill.Adaptability),
            Math.max(c.getCitizenSkillHandler().getLevel(Skill.Agility), c.getCitizenSkillHandler().getLevel(Skill.Mana)));
    }
}
