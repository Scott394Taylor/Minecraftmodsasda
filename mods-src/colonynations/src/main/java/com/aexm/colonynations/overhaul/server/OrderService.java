package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.GovernmentService;
import com.aexm.colonynations.council.CouncilSeatModule;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostWallWorks;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.WarService;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.order.Allegiance;
import com.aexm.colonynations.overhaul.order.FreeCities;
import com.aexm.colonynations.overhaul.decree.DecreeRecord;
import com.aexm.colonynations.overhaul.decree.Decrees;
import com.aexm.colonynations.overhaul.order.GovernorRecord;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.order.OrderDay;
import com.aexm.colonynations.overhaul.order.PublicOrder;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Cession;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.managers.interfaces.IRaiderManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Allegiance and Free Cities on the server (spec 10 section 4; docs/overhaul/design.md 4.3). Once per overhaul day
 * ({@link OverhaulClock}) it measures the REAL colonies (happiness {@code IColony#getOverallHappiness}, guards
 * {@code IJob#isGuard}), runs the pure {@link OrderDay}, posts the faction changes, hands a REAL colony that became a Free
 * City (or joined a faction) to its new faction's FakePlayer as Outposts' {@code OutpostFates.handOver} does, and tells
 * the players who know the factions. A cession (Cession listener) sets the captured town's Allegiance to 40. Governors
 * (design 6.2) run in the same day: a player's governor's seat holder is read from the capital colony's council seat
 * ({@code GovernmentService.seatModule}); appointments and ends are logged and told.
 */
public final class OrderService
{
    /** The last day's terms by settlement id, for the command and the Realm Ledger (memory only). */
    private static final Map<String, Allegiance.Terms> TERMS = new ConcurrentHashMap<>();
    /** The last day's Public Order terms by settlement id (memory only). */
    private static final Map<String, PublicOrder.Terms> ORDER_TERMS = new ConcurrentHashMap<>();
    /** GameTest hook (null in play): true makes a band on a REAL colony skip the raid and be settled abstractly. */
    public static volatile Boolean testNoRaid;
    private static final Cession.Listener CEDED = (state, r) -> {
        if (Allegiance.settings.enabled() && r != null && r.settlement() != null)
        {
            OrderDay.captured(state, r.settlement(), Math.max(0, OverhaulClock.day()));
        }
    };
    /** GameTest hook (null in play): measured inputs by settlement id instead of the colony's. */
    public static volatile Map<String, Allegiance.Inputs> testInputs;
    /**
     * GameTest hook (null in play): the region stores the daily run reads instead of the server's, so a test's own
     * province exists where its towns stand ({@code GovernorGameTests}; the GameTest world generates no regions there).
     */
    public static volatile RegionRules.Stores testStores;
    private static int events;

    private OrderService()
    {
    }

    /** Each server tick while regions are on: settings, the cession listener, and the day's update once a new overhaul day starts. */
    static void tick(final NationsService svc)
    {
        Allegiance.settings = OverhaulConfig.allegianceSettings();
        PublicOrder.settings = OverhaulConfig.orderSettings();
        Governors.settings = OverhaulConfig.governorSettings();
        Decrees.settings = OverhaulConfig.decreeSettings();
        if (!Allegiance.settings.enabled())
        {
            off();
            return;
        }
        if (!Cession.LISTENERS.contains(CEDED))
        {
            Cession.LISTENERS.add(CEDED);
        }
        FreeCities.factionHeld = OrderService::factionHeld;
        final long day = OverhaulClock.day();
        if (day >= 0 && svc.state().overhaul.orderDay < day)
        {
            run(svc, day);
        }
    }

    /** Regions or Allegiance off: nothing moves (saved values stay) and Public Order lowers no output. */
    static void off()
    {
        Cession.LISTENERS.remove(CEDED);
        final Allegiance.Settings a = Allegiance.settings;
        Allegiance.settings = new Allegiance.Settings(false, a.playerFreeCities(), a.joinDays(), a.rebellionDays(), a.rebellionCooldown());
        final PublicOrder.Settings o = PublicOrder.settings;
        PublicOrder.settings = new PublicOrder.Settings(false, o.bands(), o.rebellions());
        final Governors.Settings g = Governors.settings;
        Governors.settings = new Governors.Settings(false, g.aiAppoints(), g.aiMax(), g.cost());
        final Decrees.Settings d = Decrees.settings;
        Decrees.settings = new Decrees.Settings(false, d.aiIssues(), d.aiMax(), d.issueInfluence(), d.cooldownDays());
    }

    /** Runs overhaul day {@code day} now (the daily path; also the command and GameTests). */
    public static OrderDay.Result run(final NationsService svc, final long day)
    {
        final WorldState state = svc.state();
        final OrderDay.Result r = OrderDay.run(state, svc.content(), stores(), s -> inputs(state, s), (n, g) -> holder(state, n, g),
            Allegiance.settings, state.day, day);
        TERMS.clear();
        TERMS.putAll(r.terms());
        ORDER_TERMS.clear();
        ORDER_TERMS.putAll(r.order());
        if (!r.changes().isEmpty())
        {
            svc.factions().post(r.changes());
        }
        for (final OrderDay.Event e : r.events())
        {
            try
            {
                apply(svc, e);
            }
            catch (final RuntimeException ex)
            {
                ColonyNations.LOGGER.error("[colonynations] allegiance event {} failed", e, ex);
            }
        }
        for (final Governors.News g : r.governors())
        {
            governorNews(svc, g);
        }
        for (final Decrees.News d : r.decrees())
        {
            decreeNews(svc, d);
        }
        svc.markDirty();
        return r;
    }

    /**
     * Who holds a governor's seat now (design 6.2): an AI faction's councillor; for a player's faction the citizen on the
     * seat in its capital colony, null when the seat is empty or closed, the saved name while the colony is not loaded.
     */
    public static String holder(final WorldState state, final Nation n, final GovernorRecord g)
    {
        return seatHolder(state, n, g.seat, g.name);
    }

    /** The holder of {@code seat} in faction {@code n} (see {@link #holder}); {@code unloaded} when its capital colony is not loaded. */
    public static String seatHolder(final WorldState state, final Nation n, final String seat, final String unloaded)
    {
        if (n.isAi())
        {
            return Governors.aiHolder(n, seat);
        }
        final IColony colony = RealColonies.colony(state.settlement(n.capital));
        if (colony == null)
        {
            return unloaded;
        }
        final CouncilSeatModule m = GovernmentService.seatModule(colony, seat);
        final ICitizenData c = m == null ? null : m.getFirstCitizen();
        return c == null ? null : c.getName();
    }

    /** Province owners for decrees (design 7.1), from the daily run's region stores. */
    public static Decrees.Owners owners(final NationsService svc)
    {
        return Decrees.owners(svc.state(), stores());
    }

    /** A decree's terms for the book and the command: "Tax x 1.25; Public Order -10 (where ...)". */
    public static Component decreeTerms(final java.util.Map<String, Double> terms, final String target)
    {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        boolean first = true;
        for (final java.util.Map.Entry<String, Double> e : terms.entrySet())
        {
            String k = e.getKey();
            String scope = null;
            if (k.endsWith(Decrees.TARGET))
            {
                k = k.substring(0, k.length() - Decrees.TARGET.length());
                scope = target == null ? "seat" : target;
            }
            else if (k.endsWith(Decrees.MINORITY))
            {
                k = k.substring(0, k.length() - Decrees.MINORITY.length());
                scope = "minority";
            }
            else if (k.endsWith(Decrees.VILLAGE))
            {
                k = k.substring(0, k.length() - Decrees.VILLAGE.length());
                scope = "village";
            }
            else if (k.endsWith(Decrees.CONQUERED))
            {
                k = k.substring(0, k.length() - Decrees.CONQUERED.length());
                scope = "conquered";
            }
            else if (k.endsWith(Decrees.WATER))
            {
                k = k.substring(0, k.length() - Decrees.WATER.length());
                scope = "water";
            }
            if (!Decrees.KEYS.contains(k))
            {
                continue;
            }
            final double v = e.getValue();
            final boolean factor = switch (k)
            {
                case Decrees.TAX, Decrees.OUTPUT, Decrees.GROWTH, Decrees.BUILD, Decrees.GARRISON, Decrees.FOOD_PRICE, Decrees.REBELLION,
                     Decrees.OUTPUT_WOOD, Decrees.OUTPUT_ORE, Decrees.PRICE -> true;
                default -> false;
            };
            final String amount = factor ? "x " + String.format(java.util.Locale.ROOT, "%.2f", Math.max(0, 1 + v))
                : (v > 0 ? "+" : "") + String.format(java.util.Locale.ROOT, v == Math.rint(v) ? "%.0f" : "%.1f", v);
            if (!first)
            {
                out = out.append("; ");
            }
            first = false;
            out = out.append(Component.translatable("colonynations.overhaul.decree.key." + k, amount));
            if (scope != null)
            {
                out = out.append(Component.translatable("colonynations.overhaul.decree.scope." + scope));
            }
        }
        return out;
    }

    /** A decree's upkeep: "2 emeralds a day, 1 Influence every 10 days". */
    public static Component decreeUpkeep(final com.aexm.colonynations.data.DecreeDef def)
    {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        boolean first = true;
        if (def.upkeep.emeralds > 0)
        {
            out = out.append(Component.translatable("colonynations.overhaul.decree.upkeep.emeralds",
                String.format(java.util.Locale.ROOT, def.upkeep.emeralds == Math.rint(def.upkeep.emeralds) ? "%.0f" : "%.1f", def.upkeep.emeralds)));
            first = false;
        }
        if (def.upkeep.perPeople > 0)
        {
            out = (first ? out : out.append(", ")).append(Component.translatable("colonynations.overhaul.decree.upkeep.per_people", def.upkeep.perPeople));
            first = false;
        }
        if (def.upkeep.influence > 0 && def.upkeep.influenceEvery > 0)
        {
            out = (first ? out : out.append(", ")).append(Component.translatable("colonynations.overhaul.decree.upkeep.influence",
                String.format(java.util.Locale.ROOT, "%.0f", def.upkeep.influence), def.upkeep.influenceEvery));
        }
        if (def.durationDays > 0)
        {
            out = out.append(", ").append(Component.translatable("colonynations.overhaul.decree.duration", def.durationDays));
        }
        return out;
    }

    /** The region stores of the daily run: the server's, or {@link #testStores} in a GameTest. */
    private static RegionRules.Stores stores()
    {
        final RegionRules.Stores test = testStores;
        return test != null ? test : RegionRules.stores;
    }

    /** "the province <name>" or the settlement's name, for a governor's target key. */
    public static Component targetName(final WorldState state, final String target)
    {
        if (target.startsWith(Governors.SETTLEMENT))
        {
            final Settlement s = state.settlement(target.substring(Governors.SETTLEMENT.length()));
            return Component.literal(s == null ? "?" : s.name);
        }
        final String[] k = target.substring(Governors.PROVINCE.length()).split("\\|");
        final RegionRules.Stores stores = stores();
        final RegionStore store = stores == null || k.length < 3 ? null : stores.store(k[0]);
        final ProvinceRecord p = store == null ? null : store.province(k[1]);
        return Component.translatable("colonynations.overhaul.governor.target.province", p == null || p.name == null ? k.length > 1 ? k[1] : "?" : p.name);
    }

    /** The faction's governor office name (governor_offices/), or "Governor" without one. */
    public static Component office(final com.aexm.colonynations.data.Content content, final Nation n)
    {
        final com.aexm.colonynations.data.GovernorOfficeDef d = n == null || n.government == null || content == null ? null
            : content.governorOffices.get(n.government);
        return d == null ? Component.translatable("colonynations.overhaul.governor.office.generic")
            : Component.translatable("colonynations.overhaul.governor.office." + d.office);
    }

    /** A decree issued or ended (design 7.1): a log line and a line to the players who know the faction. */
    public static void decreeNews(final NationsService svc, final Decrees.News news)
    {
        final WorldState state = svc.state();
        final DecreeRecord d = news.decree();
        final Nation n = state.nation(d.faction);
        final Component province = targetName(state, Governors.PROVINCE + d.province);
        final Component decree = Component.translatable("colonynations.overhaul.decree.name." + d.decree);
        if (news.end() == null)
        {
            ColonyNations.LOGGER.info("[colonynations] decrees: {} issued {} in {}", name(n), d.decree, province.getString());
            news(svc, n, Component.translatable("colonynations.overhaul.decree.issued", name(n), decree, province));
            // Phase 8 part 3 (design 14.4): the API event; the key is "dimension|province|faction".
            final String[] k = d.province.split("\\|", -1);
            try
            {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.DecreeIssuedEvent(d.faction, d.decree,
                    k.length == 3 ? k[0] : null, k.length == 3 ? k[1] : d.province));
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] decrees: a DecreeIssuedEvent listener failed", e);
            }
        }
        else
        {
            ColonyNations.LOGGER.info("[colonynations] decrees: {}'s {} in {} ended ({})", name(n), d.decree, province.getString(), news.end());
            news(svc, n, Component.translatable("colonynations.overhaul.decree.ended", name(n), decree, province,
                Component.translatable(news.end().key())));
        }
        if (news.dismissed() != null)
        {
            governorNews(svc, new Governors.News(news.dismissed(), Governors.End.DISMISSED));
        }
    }

    /** A governor appointed or ended: a log line and a line to the players who know the faction. */
    private static void governorNews(final NationsService svc, final Governors.News news)
    {
        final WorldState state = svc.state();
        final GovernorRecord g = news.governor();
        final Nation n = state.nation(g.faction);
        final Component target = targetName(state, g.target);
        if (news.end() == null)
        {
            ColonyNations.LOGGER.info("[colonynations] governors: {} of {} ({} seat) governs {} ({})", g.name, name(n), g.seat, target.getString(), g.spec);
            news(svc, n, Component.translatable("colonynations.overhaul.governor.appointed", g.name,
                Component.translatable("colonynations.ministry." + g.seat), target, office(svc.content(), n),
                Component.translatable("colonynations.overhaul.governor.spec." + g.spec)));
        }
        else
        {
            ColonyNations.LOGGER.info("[colonynations] governors: {} of {} no longer governs {} ({})", g.name, name(n), target.getString(), news.end());
            news(svc, n, Component.translatable("colonynations.overhaul.governor.ended", g.name, target, Component.translatable(news.end().key())));
        }
    }

    /**
     * Design 4.2 and Q-V4: a player's faction's settlement may become a Free City (with {@code playerFreeCities}) only when
     * the faction's FakePlayer owns its colony, never one owned by the player's own account. A simulated town has no
     * colony owner; a colony that is not loaded is left alone.
     */
    private static boolean factionHeld(final Settlement s)
    {
        if (s.state != SettlementState.REAL)
        {
            return s.state == SettlementState.ABSTRACT;
        }
        final IColony colony = RealColonies.colony(s);
        return colony != null && s.nation != null && FakeOwners.uuid(s.nation).equals(colony.getPermissions().getOwner());
    }

    /** The REAL colony's measured inputs, or null for the simulated values (no colony found). */
    private static Allegiance.Inputs inputs(final WorldState state, final Settlement s)
    {
        final Map<String, Allegiance.Inputs> test = testInputs;
        if (test != null && test.containsKey(s.id))
        {
            return test.get(s.id);
        }
        final IColony colony = RealColonies.colony(s);
        if (colony == null)
        {
            return null;
        }
        final double h = colony.getOverallHappiness();
        return new Allegiance.Inputs(Double.isFinite(h) ? h : Double.NaN, OutpostWallWorks.guards(colony), false, food(state, s, colony));
    }

    /**
     * Food of Public Order for a REAL colony (design 5.1): a player's colony from its citizens' mean saturation
     * ({@code ICitizen#getSaturation}, 10 = MineColonies' {@code AVERAGE_SATURATION}); an AI faction's colony, whose citizens'
     * saturation stands still while no player is near, reads the stock the town keeper feeds from (NaN here).
     */
    private static double food(final WorldState state, final Settlement s, final IColony colony)
    {
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        if (n == null || n.isAi())
        {
            return Double.NaN;
        }
        double sum = 0;
        int count = 0;
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            sum += c.getSaturation();
            count++;
        }
        return count == 0 ? Double.NaN : PublicOrder.saturationShare(sum / count);
    }

    private static void apply(final NationsService svc, final OrderDay.Event e)
    {
        final WorldState state = svc.state();
        final Settlement s = state.settlement(e.settlement());
        if (s == null)
        {
            return;
        }
        final Nation from = state.nation(e.from());
        final Nation to = e.to() == null ? null : state.nation(e.to());
        events++;
        switch (e.kind())
        {
            case FREE_CITY -> {
                final boolean handed = handOver(svc, s, to);
                ColonyNations.LOGGER.info("[colonynations] {}: {} left {} as the Free City {} ({}){}", e.order() ? "public order" : "allegiance",
                    s.name, name(from), name(to),
                    to == null ? "?" : to.government, handed ? ", colony handed over" : "");
                news(svc, from, Component.translatable("colonynations.overhaul.allegiance.free_city", s.name, name(from), name(to)));
                // Phase 8 part 3 (design 14.4): the API event.
                try
                {
                    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new com.aexm.colonynations.api.event.AllegianceCollapsedEvent(s.id, e.from(),
                        e.to(), e.order()));
                }
                catch (final RuntimeException ex)
                {
                    ColonyNations.LOGGER.warn("[colonynations] allegiance: an AllegianceCollapsedEvent listener failed", ex);
                }
            }
            case JOINED -> {
                final boolean handed = handOver(svc, s, to);
                ColonyNations.LOGGER.info("[colonynations] allegiance: the Free City {} joined {}{}", s.name, name(to), handed ? ", colony handed over" : "");
                news(svc, to, Component.translatable("colonynations.overhaul.allegiance.joined", s.name, name(to)));
            }
            case REBELLION -> {
                ColonyNations.LOGGER.info("[colonynations] {}: {} of {} rebels (no output for {} days)", e.order() ? "public order" : "allegiance",
                    s.name, name(from), Allegiance.settings.rebellionDays());
                news(svc, from, Component.translatable("colonynations.overhaul.allegiance.rebellion", s.name, Allegiance.settings.rebellionDays()));
            }
            case BAND -> {
                final boolean raid = s.state == SettlementState.REAL && raid(svc, s, from);
                if (s.state == SettlementState.REAL && !raid)
                {
                    PublicOrder.abstractBand(s);
                }
                ColonyNations.LOGGER.info("[colonynations] public order: a rebel band struck {} of {} ({})", s.name, name(from),
                    raid ? "MineColonies raid" : "defence -10%, stock -2%");
                news(svc, from, Component.translatable("colonynations.overhaul.order.band", s.name));
            }
        }
    }

    /**
     * A rebel band as a MineColonies raid on a REAL colony (design 5.2), under {@code core/WarService.launchRaid}'s rules:
     * refused while MineColonies' raiders may break blocks or doors and {@code raidsMayBreakBlocks} is off, when the colony
     * is not active (no player near) or already raided, and when MineColonies refuses. The raider type follows the
     * faction's culture. False: the band is settled abstractly.
     */
    private static boolean raid(final NationsService svc, final Settlement s, final Nation n)
    {
        if (Boolean.TRUE.equals(testNoRaid) || !NationsConfig.WAR_RAIDS_MAY_BREAK_BLOCKS.get() && WarService.raidersMayBreakBlocks())
        {
            return false;
        }
        final IColony colony = RealColonies.colony(s);
        if (colony == null || !colony.isActive() || colony.getRaiderManager().isRaided())
        {
            return false;
        }
        final CultureDef c = n == null ? null : svc.content().cultures.get(n.culture);
        final IRaiderManager.RaidSpawnResult r = colony.getRaiderManager()
            .raiderEvent(new IRaiderManager.RaidSettings(false, c == null ? null : c.raidType, false, null, null));
        if (r != IRaiderManager.RaidSpawnResult.SUCCESS)
        {
            ColonyNations.LOGGER.debug("[colonynations] rebel band raid on {} not started: {}", s.name, r);
            return false;
        }
        return true;
    }

    /**
     * A REAL colony goes to {@code to}'s FakePlayer (as {@code core/OutpostFates.handOver}): owner set, every other player
     * taken off the colony, granted and Hostile ranks cleared, then the factions' ranks written again. False when there is
     * no loaded colony record.
     */
    static boolean handOver(final NationsService svc, final Settlement s, final Nation to)
    {
        final IColony colony = RealColonies.colony(s);
        if (colony == null || to == null || !(colony.getWorld() instanceof ServerLevel level))
        {
            return false;
        }
        final IPermissions perms = colony.getPermissions();
        final FakePlayer owner = FakeOwners.get(level, to);
        if (!owner.getUUID().equals(perms.getOwner()))
        {
            perms.setOwner(owner);
        }
        colony.getPackageManager().removeImportantColonyPlayer(owner);
        colony.getPackageManager().removeCloseSubscriber(owner);
        for (final UUID id : List.copyOf(perms.getPlayers().keySet()))
        {
            if (!id.equals(owner.getUUID()))
            {
                perms.removePlayer(id);
            }
        }
        s.grantedRanks.clear();
        s.hostileTo.clear();
        colony.markDirty();
        svc.factions().syncRanks();
        return true;
    }

    /** A line to the online players who know {@code n} and to its members (design 4.3). */
    private static void news(final NationsService svc, final Nation n, final Component text)
    {
        if (n == null)
        {
            return;
        }
        final Component line = text.copy().withStyle(ChatFormatting.GOLD);
        for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = p.getStringUUID();
            if (n.members.containsKey(uuid) || uuid.equals(n.ownerUuid) || Diplomacy.knows(n, uuid))
            {
                p.sendSystemMessage(line);
            }
        }
    }

    private static String name(final Nation n)
    {
        return n == null ? "?" : n.name;
    }

    /** The last day's terms of a settlement, or null (memory only; the command runs a day when there are none). */
    public static Allegiance.Terms terms(final String settlementId)
    {
        return TERMS.get(settlementId);
    }

    /** The last day's Public Order terms of a settlement, or null (memory only). */
    public static PublicOrder.Terms orderTerms(final String settlementId)
    {
        return ORDER_TERMS.get(settlementId);
    }

    /** Events applied since the server started (tests). */
    public static int eventCount()
    {
        return events;
    }

    /** Server stop. */
    static void clear()
    {
        off();
        TERMS.clear();
        ORDER_TERMS.clear();
        testInputs = null;
        testNoRaid = null;
        testStores = null;
        events = 0;
        Allegiance.settings = Allegiance.Settings.defaults();
        PublicOrder.settings = PublicOrder.Settings.defaults();
        Governors.settings = Governors.Settings.defaults();
        Decrees.settings = Decrees.Settings.defaults();
        FreeCities.factionHeld = FreeCities::simulated;
        OverhaulClock.clear();
    }
}
