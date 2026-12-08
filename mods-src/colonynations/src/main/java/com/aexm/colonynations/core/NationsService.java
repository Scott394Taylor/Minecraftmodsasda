package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.RelationChangedEvent;
import com.aexm.colonynations.api.event.SettlementTierChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.NationsDataLoader;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.persist.NationsSavedData;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Construction;
import com.aexm.colonynations.settlement.FieldPlots;
import com.aexm.colonynations.settlement.Materializer;
import com.aexm.colonynations.settlement.Removal;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.DayReport;
import com.aexm.colonynations.sim.TimeSlicer;
import com.aexm.colonynations.sim.WorldSim;
import com.aexm.colonynations.worldgen.SiteWatcher;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The server-side heart of Colony Nations: owns the saved {@link WorldState}, advances the day clock, time-slices
 * the abstract simulation (spec: at most {@code settlementsPerTick} settlement-days per tick, never a loop over all
 * settlements in one tick), and drives the {@link SiteWatcher} (planning) and {@link Materializer} (founding).
 * Everything runs on the server thread. Any exception is caught and logged so a bug here never stops the server tick.
 */
public final class NationsService
{
    private static volatile NationsService current;

    private final MinecraftServer server;
    private final NationsSavedData data;
    private final TimeSlicer slicer = new TimeSlicer();
    private final SiteWatcher watcher = new SiteWatcher();
    private final Materializer materializer = new Materializer();
    private final Map<String, Standing> lastStanding = new HashMap<>();
    private final Set<String> awake = new HashSet<>();
    private final TalkService talk = new TalkService(this);
    private final Construction construction = new Construction();
    private final FieldPlots fieldPlots = new FieldPlots();
    private final DiplomacyService diplomacy = new DiplomacyService(this);
    private final TradeService trade = new TradeService(this, diplomacy);
    private final ProjectService projects = new ProjectService(this, diplomacy, trade);
    private final AiService ai = new AiService(this, diplomacy);
    private final EventService events = new EventService(this, diplomacy, trade, projects);
    private final GovernmentService governments = new GovernmentService(this);
    private final WarService wars = new WarService(this, diplomacy);
    private final FactionService factions = new FactionService(this);
    private final FactionPanelService panel = new FactionPanelService(this);
    private final TerritoryService territory = new TerritoryService(this);
    private final PowerService power = new PowerService(this);
    private final TickStats stats = new TickStats();
    /**
     * Single-player audit SP-7 (docs/ledger/single-player-audit.md, F9): the stages of a clock-driven new day left to
     * run, one a tick, so the integrated server's dawn does not run in one tick. Empty between dawns.
     */
    private final java.util.ArrayDeque<Runnable> dawnStages = new java.util.ArrayDeque<>();
    /** Nanoseconds the stages of the current dawn have taken so far (one day's cost in {@link TickStats}). */
    private long dawnNanos;
    private long ticks;
    private boolean coloniesSynced;
    /** Capitals (spec 08): the cost hook and records were set up for this world. */
    private boolean capitalsStarted;
    private int errors;

    private NationsService(final MinecraftServer server)
    {
        this.server = server;
        this.data = NationsSavedData.get(server);
    }

    public static Optional<NationsService> current()
    {
        return Optional.ofNullable(current);
    }

    public static NationsService of(final MinecraftServer server)
    {
        NationsService s = current;
        if (s == null || s.server != server)
        {
            s = new NationsService(server);
            current = s;
        }
        return s;
    }

    public static void clear()
    {
        final NationsService s = current;
        current = null;
        // Balance of Power Phase 3b: the next world starts without this one's strategy effects
        com.aexm.colonynations.territory.TerritoryInputs.balanceOfPower = id -> 1.0;
        com.aexm.colonynations.power.strategy.StrategyEffects.enabled = true;
        com.aexm.colonynations.diplomacy.Subordination.enabled = true;
        com.aexm.colonynations.outpost.Outposts.settings = com.aexm.colonynations.outpost.Outposts.Settings.defaults();
        com.aexm.colonynations.territory.ExpansionBorder.settings = com.aexm.colonynations.territory.ExpansionBorder.Settings.defaults();
        ExpansionBorderGuard.clear();
        com.aexm.colonynations.faction.Factions.multiplayer = false;
        com.aexm.colonynations.economy.EconomySettings.reset();
        EmeraldCountryService.clear();
        OutpostColonies.clear();
        OutpostWalls.clear();
        OutpostWallWorks.clear();
        OutpostSites.clear();
        OutpostService.clear();
        com.aexm.colonynations.outpost.Pressure.clear();
        com.aexm.colonynations.religion.Religion.reset();
        com.aexm.colonynations.capital.Capitals.reset();
        com.aexm.colonynations.war.Cession.reset();
        CapitalService.stop();
        CapitalGenService.clear();
        CapitalHutKeeper.clear();
        com.aexm.colonynations.capital.CapitalHuts.enabled = true;
        com.aexm.colonynations.capital.CapitalKit.enabled = true;
        com.aexm.colonynations.capital.LeaderCitizen.enabled = true;
        com.aexm.colonynations.capital.LeaderLook.reset();
        com.aexm.colonynations.clergy.ClergyLook.reset();
        // Spec 10 (overhaul design 3.4): the overhaul sets it again each tick while its site tiers are on.
        com.aexm.colonynations.faction.Factions.preferredCapital = null;
        ServiceKeeper.clear();
        CitizenTradeService.clear();
        if (s != null)
        {
            s.territory.close();
            s.watcher.close(); // the site screen thread (docs/17-founding-sites.md)
        }
    }

    public static void onServerTick(final ServerTickEvent.Post event)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get())
        {
            return;
        }
        final NationsService service = of(event.getServer());
        final long t0 = System.nanoTime();
        try
        {
            service.tick();
        }
        catch (final RuntimeException e)
        {
            // Never let an addon bug stop the server tick; log the first few with stack traces, then count.
            if (service.errors++ < 5)
            {
                ColonyNations.LOGGER.error("[colonynations] tick failed; skipping this tick", e);
            }
        }
        service.stats.tick(System.nanoTime() - t0);
    }

    public MinecraftServer server()
    {
        return server;
    }

    public WorldState state()
    {
        return data.state();
    }

    public Content content()
    {
        return NationsDataLoader.content();
    }

    public SiteWatcher watcher()
    {
        return watcher;
    }

    public Materializer materializer()
    {
        return materializer;
    }

    public TalkService talk()
    {
        return talk;
    }

    public Construction construction()
    {
        return construction;
    }

    public FieldPlots fieldPlots()
    {
        return fieldPlots;
    }

    public DiplomacyService diplomacy()
    {
        return diplomacy;
    }

    public TradeService trade()
    {
        return trade;
    }

    public ProjectService projects()
    {
        return projects;
    }

    public AiService ai()
    {
        return ai;
    }

    /** Government v2 (Factions module 01): government state, council seats and the Government page. */
    public GovernmentService governments()
    {
        return governments;
    }

    /** Government Phase 4: wars between AI factions. */
    public WarService wars()
    {
        return wars;
    }

    public FactionService factions()
    {
        return factions;
    }

    /** Factions module 04: Balance of Power. */
    public PowerService power()
    {
        return power;
    }

    /** Factions module 03: territory and borders, one engine per dimension. */
    public TerritoryService territory()
    {
        return territory;
    }

    /** The Faction panel's server side (spec 02 Phase 2). */
    public FactionPanelService panel()
    {
        return panel;
    }

    public EventService events()
    {
        return events;
    }

    /** Tick and new-day cost of Colony Nations (command {@code /colonynations perf}). */
    public TickStats stats()
    {
        return stats;
    }

    /** This service's tick counter: the clock {@link Materializer} and {@link Construction} time their steps with. */
    public long ticks()
    {
        return ticks;
    }

    public boolean isAwake(final String settlementId)
    {
        return awake.contains(settlementId);
    }

    public void markDirty()
    {
        data.setDirty();
    }

    void tick()
    {
        ticks++;
        final Content content = content();
        if (content.cultures.isEmpty())
        {
            return;
        }
        final WorldState state = state();
        final ServerLevel overworld = server.overworld();
        if (state.installedGameTime < 0)
        {
            state.installedGameTime = overworld.getGameTime();
            markDirty();
        }

        if (!coloniesSynced)
        {
            coloniesSynced = true;
            MineColoniesHooks.registerExisting(this);
        }

        // Single-player audit SP-1: multi-human faction features only while factions.multiplayer is on
        com.aexm.colonynations.faction.Factions.multiplayer = NationsConfig.multiplayer();
        // Expansion border (docs/territory/expansion-border.md): where factions may settle and found outposts
        com.aexm.colonynations.territory.ExpansionBorder.settings = NationsConfig.expansionBorderSettings();
        // Outposts (spec 05): the config's caps and founding numbers for the pure rules
        OutpostService.applySettings(this);
        // Emerald Economy (spec 06): the config's settings for the ledger and bankruptcy
        EconomyService.applySettings();
        ReligionService.applySettings(this);
        // Capitals (spec 08): the config's settings, and once per world the cost hook and the capital records
        CapitalService.applySettings();
        if (!capitalsStarted)
        {
            capitalsStarted = true;
            CapitalService.start(this);
        }
        // Outposts Phase 1b: real outpost colonies held to their hut and population caps (design 5.2, 5.3, 6)
        OutpostColonies.tick(this);
        // Outposts Phase 2a: wall plans, inside a time budget per tick (design 7.1 to 7.4)
        OutpostWalls.tick(this);
        OutpostWallWorks.tick(this);
        // Outposts Phase 4: AI site search, inside a time budget per tick (design 11)
        OutpostSites.tick(this);
        // Capitals Phase 4: capital huts taken down outside the capital, capital colony sent to players (design 6.3, 9.3)
        CapitalHutKeeper.tick(this);
        // Capitals Phase 7: capital packs generated for the capitals' style packs on a background thread (design 15.22)
        CapitalGenService.applySettings();
        CapitalGenService.tick(this);
        // Balance of Power: one stage of a pending dawn run, before the clock moves (never on the dawn tick itself)
        power.tick();
        // Single-player audit SP-7: the next stage of a new day spread over ticks, after the power stage (so the power
        // run a stage schedules starts on the next tick) and before the clock moves
        dawnTick();
        advanceClock(overworld.getDayTime() / 24000L);

        if (NationsConfig.SIMULATION.get())
        {
            simulateSlice(content, NationsConfig.SETTLEMENTS_PER_TICK.get());
        }
        if (ticks % 20 == 0)
        {
            AwakeTracker.update(this, awake);
        }
        TownKeeper.tick(this, awake, ticks);
        CaptiveKeeper.tick(this, awake, ticks);
        // Religion Phase 2b part 2: services and the customs' happiness in real colonies (religion design 16)
        ServiceKeeper.tick(this, ticks);
        Provisioner.tick(this, awake, ticks);
        construction.tick(this, awake, ticks);
        fieldPlots.tick(this, awake, ticks);
        diplomacy.tick(ticks);
        projects.tick(ticks);
        events.tick(ticks);
        governments.tick(ticks);
        wars.tick(ticks);
        factions.tick(ticks);
        territory.tick(ticks);
        // Emerald Economy: TreasuryChangedEvent and BankruptcyEvent for what the ledger recorded this tick
        EconomyService.tick(this, ticks);
        // Emerald Economy Phase 3b: citizen trade at Market huts in real colonies (economy design 10.2)
        CitizenTradeService.tick(this, ticks);
        EconomyService.postEvents(this);
        if (NationsConfig.SPAWNING.get())
        {
            if (ticks % 40 == 0)
            {
                watcher.planAroundPlayers(this);
            }
            watcher.poll(this);
            materializer.tick(this, ticks);
        }
    }

    /**
     * Days follow the overworld clock (sleeping skips a night = a new day, like MineColonies), but only forward:
     * {@code /time set} backwards never rewinds the simulation. Jumps are applied at once; catch-up per settlement
     * is capped by {@code maxCatchUpDays}.
     */
    void advanceClock(final long clockDay)
    {
        final WorldState state = state();
        if (state.clockDay < 0 || clockDay < state.clockDay)
        {
            state.clockDay = clockDay;
            markDirty();
            return;
        }
        if (clockDay > state.clockDay)
        {
            finishDawn();
            state.day += clockDay - state.clockDay;
            state.clockDay = clockDay;
            if (NationsConfig.SPREAD_NEW_DAY.get())
            {
                startDawn();
            }
            else
            {
                onNewDay();
            }
        }
    }

    /** Forces the clock forward (command {@code /colonynations advance}); the whole new day runs at once. */
    public void advanceDays(final int days)
    {
        finishDawn();
        state().day += days;
        onNewDay();
    }

    /**
     * Single-player audit SP-7: a clock-driven new day as stages, the first now and one each following tick, in the
     * same order as {@link #newDay()}. Commands, GameTests and a server stop run what is left at once ({@link #finishDawn()}).
     */
    private void startDawn()
    {
        dawnNanos = 0;
        dawnStages.addAll(stages());
        dawnTick();
    }

    /** Runs the next stage of a spread new day, if any. */
    private void dawnTick()
    {
        final Runnable next = dawnStages.poll();
        if (next == null)
        {
            return;
        }
        final long t0 = System.nanoTime();
        try
        {
            next.run();
        }
        finally
        {
            dawnNanos += System.nanoTime() - t0;
            if (dawnStages.isEmpty())
            {
                stats.day(dawnNanos);
            }
        }
    }

    /** Runs every stage left of a spread new day at once (a command, a new day, the server stopping). */
    public void finishDawn()
    {
        while (!dawnStages.isEmpty())
        {
            dawnTick();
        }
    }

    /** True while stages of a spread new day wait (GameTests). */
    public boolean dawnPending()
    {
        return !dawnStages.isEmpty();
    }

    /** Command helper: simulate everything queued right now instead of over the next ticks. Returns settlements run. */
    public int runAllPending()
    {
        finishDawn();
        int n = 0;
        while (slicer.pending() > 0)
        {
            n += Math.min(slicer.pending(), 64);
            simulateSlice(content(), 64);
        }
        return n;
    }

    private void onNewDay()
    {
        final long t0 = System.nanoTime();
        try
        {
            newDay();
        }
        finally
        {
            stats.day(System.nanoTime() - t0);
        }
    }

    private void newDay()
    {
        for (final Runnable stage : stages())
        {
            stage.run();
        }
    }

    /**
     * The new day in order, cut into stages (single-player audit SP-7); {@link #newDay()} runs them in one go, a
     * clock-driven dawn one a tick. The settlements' catch-up is queued in the last stage, after every dawn step, as
     * before.
     */
    private List<Runnable> stages()
    {
        final List<String> ids = new java.util.ArrayList<>();
        return List.of(
            () -> {
                // Emerald Economy (spec 06): purse refills booked, arrears paid, bankruptcies cleared, before anything spends
                EconomyService.onNewDay(this);
                ids.addAll(state().settlements.values().stream().filter(s -> WorldSim.simulated(s, awake.contains(s.id))).map(s -> s.id).toList());
                relationsDay();
            },
            () -> {
                talk.onNewDay(state().day);
                diplomacy.onNewDay(state().day);
                ai.onNewDay(state().day);
            },
            () -> {
                wars.onNewDay(state().day);
                trade.onNewDay(state().day);
                projects.onNewDay(state().day);
                events.onNewDay(state().day);
            },
            () -> {
                // Capitals (spec 08, docs/capitals/design.md 4.3): player settlements read from their colonies and the capital
                // records refreshed, before the faction day checks capitals.
                CapitalService.beforeFactionDay(this);
                factions.onNewDay(state().day);
            },
            () -> governments.onNewDay(state().day),
            () -> {
                // Religion (spec 07, docs/religion/design.md section 10.1): after the government day, before the Balance of Power.
                ReligionService.onNewDay(this);
                power.onNewDay(state().day);
            },
            () -> {
                OutpostService.onNewDay(this);
                OutpostWallWorks.onNewDay(this);
                slicer.enqueueAll(ids);
                markDirty();
            });
    }

    private void relationsDay()
    {
        final WorldState state = state();
        for (final Relation r : state.relations.values())
        {
            Relations.prune(r, state.day);
            Relations.dailyDrift(r);
            final Standing now = Relations.standing(r, state.day);
            final Standing before = lastStanding.put(r.key(), now);
            if (before != null && before != now)
            {
                NeoForge.EVENT_BUS.post(new RelationChangedEvent(r.a, r.b, before.id(), now.id()));
            }
        }
    }

    private void simulateSlice(final Content content, final int perTick)
    {
        if (slicer.pending() == 0)
        {
            return;
        }
        final WorldState state = state();
        for (final String id : slicer.take(perTick))
        {
            final Settlement s = state.settlement(id);
            if (s == null || !WorldSim.simulated(s, awake.contains(id)))
            {
                continue;
            }
            boolean abandoned = false;
            for (final DayReport report : WorldSim.catchUp(state, content, s, NationsConfig.MAX_CATCH_UP_DAYS.get()))
            {
                if (report.tierChanged())
                {
                    NeoForge.EVENT_BUS.post(new SettlementTierChangedEvent(s.id, report.tierBefore.id(), report.tierAfter.id()));
                }
                abandoned |= report.abandoned;
            }
            if (abandoned && s.colonyId >= 0)
            {
                // The simulation emptied a town that has a real colony: apply removal.onRemoval to the colony.
                Removal.dissolve(this, s, NationsConfig.ON_REMOVAL.get());
            }
            markDirty();
        }
    }
}
