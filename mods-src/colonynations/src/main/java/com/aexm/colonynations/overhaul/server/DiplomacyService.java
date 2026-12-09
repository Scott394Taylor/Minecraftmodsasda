package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.GrievanceAddedEvent;
import com.aexm.colonynations.api.event.PromiseBrokenEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.diplomacy.Deals;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.Denouncements;
import com.aexm.colonynations.overhaul.diplomacy.Promise;
import com.aexm.colonynations.overhaul.diplomacy.Promises;
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Spec 10 Phase 5 part 1 on the server (docs/overhaul/design.md 8.8): each tick it reads {@code overhaul.diplomacy} into
 * {@link DiplomacyRules#settings} (01's treaties, deals and wars read it), runs the pure {@link DiplomacyDay} once per
 * overhaul day, posts {@link GrievanceAddedEvent} for each grievance added, and tells the players who know both factions
 * of a denouncement made, ripened into a casus belli, or ended. Switched off, the third-party modifiers and the
 * {@code grievances} claims are taken away once; saved ratings and scores stay. Runs with the master switch, with or
 * without regions.
 */
public final class DiplomacyService
{
    /** GameTest hook (null in play): these settings instead of the config's. */
    public static volatile DiplomacyRules.Settings testSettings;
    /** GameTest hook (null in play): these visibility and agenda settings instead of the config's (part 2). */
    public static volatile Visibility.Settings testVisibility;
    /** GameTest hook (null in play): these promise settings instead of the config's (part 2b). */
    public static volatile Promises.Settings testPromises;
    /** GameTest hook (null in play): these deal settings instead of the config's (part 3a). */
    public static volatile Deals.Settings testDeals;
    /** GameTest hook: Phase 5 part 3b's settings instead of the config (null in play). */
    public static volatile com.aexm.colonynations.overhaul.diplomacy.Alliances.Settings testAlliances;
    /** GameTest hook: Phase 5 part 3b2's settings instead of the config (null in play). */
    public static volatile com.aexm.colonynations.overhaul.diplomacy.Pacts.Settings testPacts;
    /** GameTest hook: confederation settings instead of the config (null in play). */
    public static volatile com.aexm.colonynations.overhaul.diplomacy.Confederation.Settings testConfederation;
    /** GameTest hook: envoy settings instead of the config (null in play). */
    public static volatile com.aexm.colonynations.overhaul.order.MinorEnvoys.Settings testEnvoys;
    /** GameTest hook: crisis settings instead of the config (null in play). */
    public static volatile com.aexm.colonynations.overhaul.diplomacy.Crises.Settings testCrises;
    /** GameTest hook: siege settings instead of the config (null in play). Read here because war runs every tick. */
    public static volatile com.aexm.colonynations.overhaul.siege.SiegeCamps.Settings testSieges;
    /** GameTest hook: capture-choice settings instead of the config (null in play). */
    public static volatile com.aexm.colonynations.overhaul.capture.Captures.Settings testCapture;
    private static boolean wasOn;
    private static DiplomacyDay.Result last;
    private static int errors;

    private DiplomacyService()
    {
    }

    static void tick(final NationsService svc)
    {
        final DiplomacyRules.Settings s = testSettings != null ? testSettings : OverhaulConfig.diplomacySettings();
        DiplomacyRules.settings = s;
        final Visibility.Settings v = testVisibility != null ? testVisibility : OverhaulConfig.visibilitySettings();
        Visibility.settings = v;
        final Promises.Settings p = testPromises != null ? testPromises : OverhaulConfig.promiseSettings();
        Promises.settings = p;
        final Deals.Settings d = testDeals != null ? testDeals : OverhaulConfig.dealSettings();
        Deals.settings = d;
        com.aexm.colonynations.overhaul.diplomacy.Alliances.settings = testAlliances != null ? testAlliances : OverhaulConfig.allianceSettings();
        com.aexm.colonynations.overhaul.diplomacy.Pacts.settings = testPacts != null ? testPacts : OverhaulConfig.pactSettings();
        com.aexm.colonynations.overhaul.diplomacy.Confederation.settings = testConfederation != null ? testConfederation
            : OverhaulConfig.confederationSettings();
        com.aexm.colonynations.overhaul.diplomacy.Confederation.livePeople = x -> livePeople(svc, x);
        com.aexm.colonynations.overhaul.order.MinorEnvoys.settings = testEnvoys != null ? testEnvoys : OverhaulConfig.envoySettings();
        com.aexm.colonynations.overhaul.diplomacy.Crises.settings = testCrises != null ? testCrises : OverhaulConfig.crisisSettings();
        com.aexm.colonynations.overhaul.siege.SiegeCamps.settings = testSieges != null ? testSieges : OverhaulConfig.siegeSettings();
        com.aexm.colonynations.overhaul.capture.Captures.settings = testCapture != null ? testCapture : OverhaulConfig.captureSettings();
        com.aexm.colonynations.overhaul.capture.Captures.realHands = true;
        final WorldState state = svc.state();
        // Part 3d: absorbed towns become the player's once they have a colony, whatever the switches say now.
        settleAbsorbed(svc);
        // Phase 7 part 3 (design 11.4): a player's faction hears of each new camp around its colonies once.
        tellSieges(svc);
        if (!s.any() && !v.any() && !p.any() && !d.any() && !com.aexm.colonynations.overhaul.diplomacy.Alliances.settings.types()
            && !com.aexm.colonynations.overhaul.diplomacy.Pacts.settings.any()
            && !com.aexm.colonynations.overhaul.diplomacy.Confederation.settings.enabled()
            && !com.aexm.colonynations.overhaul.order.MinorEnvoys.settings.enabled()
            && !com.aexm.colonynations.overhaul.diplomacy.Crises.settings.enabled())
        {
            if (wasOn)
            {
                DiplomacyDay.off(state);
                svc.markDirty();
                wasOn = false;
            }
            post(svc, state.overhaul.diplomacy);
            return;
        }
        wasOn = true;
        final long day = OverhaulClock.day();
        if (day >= 0 && state.overhaul.diplomacy.day < day)
        {
            try
            {
                run(svc, day);
            }
            catch (final RuntimeException e)
            {
                state.overhaul.diplomacy.day = day;
                if (errors++ < 5)
                {
                    ColonyNations.LOGGER.error("[colonynations] overhaul: diplomacy day {} failed; skipped", day, e);
                }
            }
        }
        post(svc, state.overhaul.diplomacy);
        postMerged(svc);
    }

    /**
     * Part 3c (design 8.14): a confederation's faction changes reach 02's services, and each moved REAL colony goes to
     * the larger faction's FakePlayer ({@link OrderService#handOver}, as a Free City's colony does).
     */
    public static void postMerged(final NationsService svc)
    {
        final java.util.List<com.aexm.colonynations.faction.Factions.Change> merged =
            com.aexm.colonynations.overhaul.diplomacy.Confederation.drain();
        if (merged.isEmpty())
        {
            return;
        }
        svc.factions().post(merged);
        for (final com.aexm.colonynations.faction.Factions.Change c : merged)
        {
            if (c.type() != com.aexm.colonynations.faction.Factions.Type.SETTLEMENT_JOINED)
            {
                continue;
            }
            final com.aexm.colonynations.settlement.Settlement s = svc.state().settlement(c.other());
            if (s != null && s.colonyId >= 0 && s.state == com.aexm.colonynations.settlement.SettlementState.REAL)
            {
                try
                {
                    handOver(svc, s, svc.state().nation(c.faction()));
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.error("[colonynations] overhaul: confederation hand-over of {} failed", s.name, e);
                }
            }
        }
        svc.markDirty();
    }

    /**
     * Phase 7 part 2 (design 12.2, 12.3): a capture choice's faction changes (Liberate) reach 02's services and a liberated
     * REAL colony goes to the restored faction's FakePlayer (as a confederation's); then the real-colony jobs (Sack's dead,
     * a razed colony's refugees and emptying) run. Called by {@code WarService.announce} after each war news.
     */
    public static void postCaptures(final NationsService svc)
    {
        final java.util.List<com.aexm.colonynations.faction.Factions.Change> changes = com.aexm.colonynations.overhaul.capture.Captures.drain();
        if (!changes.isEmpty())
        {
            svc.factions().post(changes);
            for (final com.aexm.colonynations.faction.Factions.Change c : changes)
            {
                if (c.type() != com.aexm.colonynations.faction.Factions.Type.SETTLEMENT_JOINED)
                {
                    continue;
                }
                final com.aexm.colonynations.settlement.Settlement s = svc.state().settlement(c.other());
                if (s != null && s.colonyId >= 0 && s.state == com.aexm.colonynations.settlement.SettlementState.REAL)
                {
                    try
                    {
                        handOver(svc, s, svc.state().nation(c.faction()));
                    }
                    catch (final RuntimeException e)
                    {
                        ColonyNations.LOGGER.error("[colonynations] overhaul: liberation hand-over of {} failed", s.name, e);
                    }
                }
            }
            svc.markDirty();
        }
        // Phase 8 part 3 (design 14.4): the API event for each capture choice applied since the last call.
        for (final com.aexm.colonynations.overhaul.capture.Captures.Captured k : com.aexm.colonynations.overhaul.capture.Captures.drainCaptured())
        {
            try
            {
                NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.SettlementCapturedEvent(k.settlement(), k.captor(), k.owner(), k.option()));
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] overhaul: a SettlementCapturedEvent listener failed", e);
            }
        }
        for (final com.aexm.colonynations.overhaul.capture.Captures.RealJob job : com.aexm.colonynations.overhaul.capture.Captures.drainReal())
        {
            try
            {
                CaptureColonies.run(svc, job);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] overhaul: capture job {} on {} failed", job.kind(), job.settlement(), e);
            }
        }
    }

    /**
     * Phase 7 part 3 (design 12.4): a player's faction took an AI town with 01's capture clock ({@code WarService}); its
     * capture choice waits in the Ledger's War chapter ({@code war/captures}) and its players get a decision alert.
     */
    public static void playerCaptured(final NationsService svc, final com.aexm.colonynations.war.War w, final Nation own, final Nation ai,
                                      final com.aexm.colonynations.settlement.Settlement t)
    {
        final WorldState state = svc.state();
        final com.aexm.colonynations.overhaul.capture.CaptureChoice c = com.aexm.colonynations.overhaul.capture.Captures.offer(state, w, own, ai, t, state.day);
        if (c == null)
        {
            return;
        }
        svc.markDirty();
        try
        {
            com.aexm.colonynations.ledger.LedgerTracking.raiseFaction(svc.server(), state, own.id, com.aexm.colonynations.ledger.LedgerTracking.alert(
                com.aexm.colonynations.ledger.track.Alert.Priority.DECISION, com.aexm.colonynations.ledger.book.Chapter.WAR, "capture",
                "colonynations.overhaul.capture.alert.choose", java.util.List.of(t.name, String.valueOf(c.until - c.day)),
                com.aexm.colonynations.overhaul.ledger.CapturePage.link(), state.day));
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] overhaul: capture alert for {} failed", t.name, e);
        }
    }

    private static int siegeTicks;

    /** Once a second: a critical Ledger alert for each new AI camp around a player's colony (design 11.4). */
    static void tellSieges(final NationsService svc)
    {
        if (++siegeTicks < 20)
        {
            return;
        }
        siegeTicks = 0;
        final WorldState state = svc.state();
        for (final com.aexm.colonynations.overhaul.siege.SiegeRecord r : state.overhaul.sieges.values())
        {
            final Nation d = state.nation(r.defender);
            final Nation a = state.nation(r.besieger);
            final com.aexm.colonynations.settlement.Settlement s = state.settlement(r.settlement);
            if (r.told || d == null || d.isAi() || a == null || s == null)
            {
                continue;
            }
            r.told = true;
            svc.markDirty();
            try
            {
                com.aexm.colonynations.ledger.LedgerTracking.raiseFaction(svc.server(), state, d.id, com.aexm.colonynations.ledger.LedgerTracking.alert(
                    com.aexm.colonynations.ledger.track.Alert.Priority.CRITICAL, com.aexm.colonynations.ledger.book.Chapter.WAR, "siege",
                    "colonynations.overhaul.siege.alert.besieged", java.util.List.of(a.name, s.name,
                        String.valueOf((long) Math.ceil(com.aexm.colonynations.overhaul.siege.SiegeCamps.timerToday(state, svc.content(), r) - r.days))),
                    com.aexm.colonynations.overhaul.ledger.SiegePage.link(), state.day));
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] overhaul: siege alert for {} failed", s.name, e);
            }
        }
    }

    /** A real outpost goes through 05's hand-over (its hut cap too), any other colony as a Free City's. */
    private static void handOver(final NationsService svc, final com.aexm.colonynations.settlement.Settlement s, final Nation to)
    {
        if (com.aexm.colonynations.outpost.Outposts.isOutpost(s))
        {
            com.aexm.colonynations.core.OutpostFates.handOver(svc, s, to);
        }
        else
        {
            OrderService.handOver(svc, s, to);
        }
    }

    /**
     * Part 3d (design 8.15): towns a player's faction absorbed while they had no colony become the player's once their
     * colony stands ({@code Confederation.settle}); the colony goes to the faction's FakePlayer.
     */
    static void settleAbsorbed(final NationsService svc)
    {
        if (svc.state().overhaul.diplomacy.absorbed.isEmpty())
        {
            return;
        }
        for (final com.aexm.colonynations.settlement.Settlement s : com.aexm.colonynations.overhaul.diplomacy.Confederation.settle(svc.state()))
        {
            try
            {
                handOver(svc, s, svc.state().nation(s.nation));
                ColonyNations.LOGGER.info("[colonynations] overhaul: absorbed town {} now has its colony; it is the player's", s.name);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] overhaul: hand-over of absorbed town {} failed", s.name, e);
            }
        }
        svc.markDirty();
    }

    /** People of a player's real colony (free citizens), or -1 without one. */
    private static int livePeople(final NationsService svc, final com.aexm.colonynations.settlement.Settlement s)
    {
        if (s.colonyId < 0 || s.state != com.aexm.colonynations.settlement.SettlementState.REAL)
        {
            return -1;
        }
        final com.minecolonies.api.colony.IColony colony = com.aexm.colonynations.core.RealColonies.colony(s);
        return colony == null ? -1
            : Math.max(0, colony.getCitizenManager().getCurrentCitizenCount() - com.aexm.colonynations.war.CaptiveCitizens.count(svc.state(), s.id));
    }

    /** Runs overhaul day {@code day} now (the daily path; also the command and GameTests). */
    public static DiplomacyDay.Result run(final NationsService svc, final long day)
    {
        final WorldState state = svc.state();
        if (Visibility.settings.visibility())
        {
            countHalls(svc);
        }
        final DiplomacyDay.Result r = DiplomacyDay.run(state, svc.content(), day, state.day, ledgerCap());
        last = r;
        svc.markDirty();
        if (!r.aiDenounced().isEmpty())
        {
            ColonyNations.LOGGER.info("[colonynations] overhaul: AI denouncements {}", r.aiDenounced());
        }
        if (r.promises().asked() + r.promises().kept() + r.promises().broken() + r.promises().lapsed() + r.promises().refused() > 0)
        {
            ColonyNations.LOGGER.info("[colonynations] overhaul: promises {}", r.promises());
        }
        if (!r.visibility().exchanged().isEmpty() || r.visibility().expelled() > 0 || r.visibility().closed() > 0)
        {
            ColonyNations.LOGGER.info("[colonynations] overhaul: AI exchanges {}, expelled {}, embassies closed {}, gossip {}",
                r.visibility().exchanged(), r.visibility().expelled(), r.visibility().closed(), r.visibility().gossip());
        }
        post(svc, state.overhaul.diplomacy);
        return r;
    }

    /**
     * Counts the factions whose capital is a real colony with an Envoy Hall (08's capital hut, level 1 or more) into
     * {@code DiplomacyRecord.envoyHalls} (design 8.9; an embassy needs one on each side). Reads the colonies MineColonies
     * keeps in memory; loads nothing. A faction whose capital is simulated has none.
     */
    public static void countHalls(final NationsService svc)
    {
        final WorldState state = svc.state();
        final java.util.List<String> halls = new java.util.ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (n.ended() || n.capital == null)
            {
                continue;
            }
            final com.aexm.colonynations.settlement.Settlement cap = state.settlement(n.capital);
            final com.minecolonies.api.colony.IColony colony = cap == null ? null : com.aexm.colonynations.core.RealColonies.colony(cap);
            if (colony == null)
            {
                continue;
            }
            for (final com.aexm.colonynations.capital.HutEffects.Hut h : com.aexm.colonynations.core.CapitalHutDay.huts(colony))
            {
                if (com.aexm.colonynations.capital.CapitalHuts.ENVOY_HALL.equals(h.hut()) && h.level() >= 1)
                {
                    halls.add(n.id);
                    break;
                }
            }
        }
        state.overhaul.diplomacy.envoyHalls = halls;
    }

    /** The last daily run's result, or null (memory only). */
    public static DiplomacyDay.Result last()
    {
        return last;
    }

    public static int ledgerCap()
    {
        return NationsConfig.SPEC.isLoaded() ? NationsConfig.LEDGER_SIZE.get() : 200;
    }

    private static void post(final NationsService svc, final DiplomacyRecord rec)
    {
        for (final DiplomacyRecord.Added a : rec.drainAdded())
        {
            NeoForge.EVENT_BUS.post(new GrievanceAddedEvent(a.holder(), a.target(), a.rule(), a.amount(), a.value()));
        }
        for (final Denouncements.News n : rec.drainNews())
        {
            tell(svc, n);
        }
        for (final Promise p : rec.drainBroken())
        {
            NeoForge.EVENT_BUS.post(new PromiseBrokenEvent(p.promiser, p.asker, p.kind, p.target));
        }
        for (final Promises.News n : rec.drainPromiseNews())
        {
            tell(svc, n);
        }
        for (final com.aexm.colonynations.overhaul.diplomacy.Crises.News n : rec.drainCrisisNews())
        {
            tell(svc, n);
        }
    }

    /** The coalition's goal of crisis {@code c} as a phrase ("free X from Y within 40 days"). */
    public static Component crisisGoal(final WorldState state, final com.aexm.colonynations.data.Content content,
        final com.aexm.colonynations.overhaul.diplomacy.Crisis c)
    {
        final com.aexm.colonynations.data.CrisisDef def = content == null ? null : content.crises.get(c.type);
        final String goal = def == null ? "take" : def.goal;
        final com.aexm.colonynations.settlement.Settlement s = c.settlement == null ? null : state.settlement(c.settlement);
        final Nation t = state.nation(c.target);
        return Component.translatable("colonynations.overhaul.crisis.goal." + goal, s == null ? "?" : s.name, t == null ? c.target : t.name,
            Math.max(0, c.endDay - c.startDay));
    }

    /**
     * Crisis news (design 10.3) go to every player: a crisis is the whole world's business. Each reader sees the target's
     * name only when their faction has heard of it (the Ledger's discovery rule), else "Unknown faction".
     */
    private static void tell(final NationsService svc, final com.aexm.colonynations.overhaul.diplomacy.Crises.News news)
    {
        final WorldState state = svc.state();
        final com.aexm.colonynations.overhaul.diplomacy.Crisis c =
            com.aexm.colonynations.overhaul.diplomacy.Crises.get(state, news.crisis());
        if (c == null)
        {
            return;
        }
        final Component type = Component.translatable("colonynations.overhaul.crisis.type." + c.type);
        if (!news.resolved())
        {
            NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.CrisisStartedEvent(c.id, c.type, c.target, c.victim,
                java.util.List.copyOf(c.coalition)));
        }
        else
        {
            NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.CrisisResolvedEvent(c.id, c.type, c.target, c.winner,
                java.util.List.copyOf(com.aexm.colonynations.overhaul.diplomacy.Crises.winners(c))));
        }
        final Nation target = state.nation(c.target);
        ColonyNations.LOGGER.info("[colonynations] overhaul: crisis {} {} {} against {}", c.id, news.resolved() ? "ended" : "started", c.type,
            target == null ? c.target : target.name);
        final Component goal = news.resolved() ? null : crisisGoal(state, svc.content(), c);
        final String side = com.aexm.colonynations.overhaul.diplomacy.Crisis.COALITION.equals(c.winner) ? "coalition" : "target";
        for (final ServerPlayer pl : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = pl.getStringUUID();
            final Component name = com.aexm.colonynations.overhaul.ledger.CrisisPage.shown(state, c.target,
                com.aexm.colonynations.faction.Factions.factionOf(state, uuid), uuid);
            final Component line = news.resolved()
                ? Component.translatable("colonynations.overhaul.crisis.won." + side, name, type)
                : Component.translatable("colonynations.overhaul.crisis.started", type, name, goal);
            pl.sendSystemMessage(line.copy().withStyle(ChatFormatting.GOLD));
        }
    }

    /** Promise news (design 8.10) go to the members of both factions only. */
    private static void tell(final NationsService svc, final Promises.News news)
    {
        final WorldState state = svc.state();
        final Nation asker = state.nation(news.asker());
        final Nation promiser = state.nation(news.promiser());
        if (asker == null || promiser == null)
        {
            return;
        }
        final String key = "colonynations.overhaul.promise.news." + news.kind().name().toLowerCase(java.util.Locale.ROOT);
        final Component what = Component.translatable("colonynations.overhaul.promise.kind." + news.what());
        ColonyNations.LOGGER.info("[colonynations] overhaul: promise {} {} {} -> {}", news.kind(), news.what(), asker.name, promiser.name);
        final Component line = Component.translatable(key, promiser.name, asker.name, what).withStyle(ChatFormatting.GOLD);
        for (final ServerPlayer pl : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = pl.getStringUUID();
            if (involved(asker, uuid) || involved(promiser, uuid))
            {
                pl.sendSystemMessage(line);
            }
        }
    }

    private static void tell(final NationsService svc, final Denouncements.News news)
    {
        final WorldState state = svc.state();
        final Nation from = state.nation(news.from());
        final Nation to = state.nation(news.to());
        if (from == null || to == null)
        {
            return;
        }
        final String key = switch (news.kind())
        {
            case DENOUNCED -> "colonynations.overhaul.denounce.news.made";
            case FORMAL_WAR -> "colonynations.overhaul.denounce.news.formal_war";
            case ENDED -> "colonynations.overhaul.denounce.news.ended";
        };
        ColonyNations.LOGGER.info("[colonynations] overhaul: {} {} -> {}", news.kind(), from.name, to.name);
        final Component line = Component.translatable(key, from.name, to.name).withStyle(ChatFormatting.GOLD);
        for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = p.getStringUUID();
            if (involved(from, uuid) || involved(to, uuid) || Diplomacy.knows(from, uuid) && Diplomacy.knows(to, uuid))
            {
                p.sendSystemMessage(line);
            }
        }
    }

    private static boolean involved(final Nation n, final String uuid)
    {
        return n.members.containsKey(uuid) || uuid.equals(n.ownerUuid);
    }

    /** Server stop. */
    static void clear()
    {
        testSettings = null;
        testVisibility = null;
        Visibility.settings = Visibility.Settings.off();
        testPromises = null;
        Promises.settings = Promises.Settings.off();
        testDeals = null;
        Deals.settings = Deals.Settings.off();
        testAlliances = null;
        testPacts = null;
        com.aexm.colonynations.overhaul.diplomacy.Pacts.settings = com.aexm.colonynations.overhaul.diplomacy.Pacts.Settings.off();
        testConfederation = null;
        testEnvoys = null;
        testCrises = null;
        testSieges = null;
        testCapture = null;
        com.aexm.colonynations.overhaul.capture.Captures.settings = com.aexm.colonynations.overhaul.capture.Captures.Settings.off();
        com.aexm.colonynations.overhaul.capture.Captures.drain();
        com.aexm.colonynations.overhaul.capture.Captures.drainReal();
        com.aexm.colonynations.overhaul.capture.Captures.realHands = false;
        com.aexm.colonynations.overhaul.siege.SiegeCamps.settings = com.aexm.colonynations.overhaul.siege.SiegeCamps.Settings.off();
        com.aexm.colonynations.overhaul.diplomacy.Crises.settings = com.aexm.colonynations.overhaul.diplomacy.Crises.Settings.off();
        com.aexm.colonynations.overhaul.order.MinorEnvoys.settings = com.aexm.colonynations.overhaul.order.MinorEnvoys.Settings.off();
        com.aexm.colonynations.overhaul.diplomacy.Confederation.settings = com.aexm.colonynations.overhaul.diplomacy.Confederation.Settings.off();
        com.aexm.colonynations.overhaul.diplomacy.Confederation.drain();
        com.aexm.colonynations.overhaul.diplomacy.Confederation.livePeople = null;
        com.aexm.colonynations.overhaul.diplomacy.Alliances.settings = com.aexm.colonynations.overhaul.diplomacy.Alliances.Settings.off();
        wasOn = false;
        last = null;
        errors = 0;
        siegeTicks = 0;
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
    }
}
