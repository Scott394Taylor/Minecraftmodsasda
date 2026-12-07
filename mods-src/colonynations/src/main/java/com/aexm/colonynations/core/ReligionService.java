package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.CongregationFoundedEvent;
import com.aexm.colonynations.api.event.ConversionEvent;
import com.aexm.colonynations.api.event.ReligiousIncidentEvent;
import com.aexm.colonynations.api.event.StateReligionChangedEvent;
import com.aexm.colonynations.clergy.BuildingTemple;
import com.aexm.colonynations.clergy.ClergyLook;
import com.aexm.colonynations.clergy.ClergyModules;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Conquests;
import com.aexm.colonynations.religion.FaithRelations;
import com.aexm.colonynations.religion.HolyWars;
import com.aexm.colonynations.religion.Missions;
import com.aexm.colonynations.religion.Pilgrimages;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionDay;
import com.aexm.colonynations.religion.ReligionPolicies;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Spread;
import com.aexm.colonynations.religion.StateReligions;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.CaptiveMark;
import com.aexm.colonynations.war.Cession;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import com.minecolonies.api.util.Tuple;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Religion (spec 07) on the server: settings each tick, the daily run each dawn (between the government day and the
 * Balance of Power, docs/religion/design.md section 10.1), the news of a changed state religion, and the names the panel,
 * the API and the command show. Real colonies' citizens are read through MineColonies' public API only:
 * {@code IColony#getCitizenManager().getCitizens()}, {@code ICivilianData#getUUID()}, {@code ICitizen#getName()},
 * {@code ICitizen#isChild()} and {@code ICitizenData#getParents()} (parents' names as {@code com.minecolonies.api.util.Tuple}; {@code api/colony/ICitizenData.java:304},
 * {@code core/colony/CitizenData.java:1993} at tag v1.21.1-1.1.1420).
 */
public final class ReligionService
{
    private ReligionService()
    {
    }

    private static NationsService vetoFor;

    /** The server whose state the religious bloc input reads (Phase 5a, design 8.1). */
    private static volatile NationsService blocFor;

    /** Phase 5a (design 8.1): the religious bloc as one more latent input of the Diplomacy pillar (spec 04 provider API). */
    private static final com.aexm.colonynations.power.PowerInputs.Provider BLOC = new com.aexm.colonynations.power.PowerInputs.Provider()
    {
        @Override
        public String id()
        {
            return com.aexm.colonynations.religion.FaithRelations.BLOC_ID;
        }

        @Override
        public com.aexm.colonynations.power.Pillar pillar()
        {
            return com.aexm.colonynations.power.Pillar.DIPLOMACY;
        }

        @Override
        public boolean latent()
        {
            return true;
        }

        @Override
        public double value(final String factionId)
        {
            final NationsService svc = blocFor;
            return svc == null ? 0 : com.aexm.colonynations.religion.FaithRelations.bloc(svc.state(), factionId, svc.state().day);
        }
    };
    private static boolean blocRegistered;

    /** Phase 4b (design 19.1): a ceded settlement counts as taken by its new holder. */
    private static final Cession.Listener CEDED = (state, r) -> Conquests.ceded(state.religion, r.settlement(), r.from(), r.to(), r.day());

    static void applySettings(final NationsService svc)
    {
        Religion.settings = NationsConfig.religionSettings();
        Spread.settings = NationsConfig.spreadSettings();
        Missions.settings = NationsConfig.missionSettings();
        Conquests.settings = NationsConfig.conquestSettings();
        com.aexm.colonynations.religion.FaithRelations.settings = NationsConfig.faithRelationSettings();
        com.aexm.colonynations.religion.HolyWars.settings = NationsConfig.holyWarSettings();
        com.aexm.colonynations.religion.StateReligions.settings = NationsConfig.stateReligionSettings();
        Pilgrimages.settings = NationsConfig.pilgrimageSettings();
        com.aexm.colonynations.religion.Rites.settings = NationsConfig.riteSettings();
        blocFor = svc;
        if (!blocRegistered)
        {
            blocRegistered = true;
            PowerService.register(BLOC);
        }
        if (!Cession.LISTENERS.contains(CEDED))
        {
            Cession.LISTENERS.add(CEDED);
        }
        // Phase 4a (design 7.2, 18): conversions ask the bus first (ConversionEvent, cancellable).
        if (vetoFor != svc || Spread.veto == null)
        {
            vetoFor = svc;
            Spread.veto = (settlement, citizen, moves) -> {
                final Settlement s = svc.state().settlement(settlement);
                return NeoForge.EVENT_BUS.post(new ConversionEvent(settlement, s == null ? null : s.nation, citizen, moves)).isCanceled();
            };
        }
    }

    static void onNewDay(final NationsService svc)
    {
        run(svc);
    }

    /** Runs today's religion day now (dawn, and the admin command {@code religion now}). */
    public static ReligionDay.Result run(final NationsService svc)
    {
        final WorldState state = svc.state();
        final Religion.Settings set = Religion.settings;
        final ReligionDay.Result r = ReligionDay.run(state, svc.content(), set, set.enabled() ? citizens(state) : Map.of(),
            set.enabled() ? temples(state) : Map.of(), borders(svc), state.day);
        ClergyLook.publish(priestBrothers(state));
        for (final ReligionDay.Change c : r.changes())
        {
            NeoForge.EVENT_BUS.post(new StateReligionChangedEvent(c.faction(), c.from(), c.to()));
            news(svc, c);
        }
        for (final ReligionRecord.Mission m : r.missions().sent())
        {
            arrived(svc, m.faction, m.target, m.tradition, "colonynations.news.religion.mission");
        }
        for (final ReligionRecord.Congregation g : r.missions().founded())
        {
            NeoForge.EVENT_BUS.post(new CongregationFoundedEvent(g.id, g.faction, g.settlement, g.tradition));
            arrived(svc, g.faction, g.settlement, g.tradition, "colonynations.news.religion.congregation");
        }
        for (final Conquests.Rising x : r.risings())
        {
            rose(svc, x);
        }
        for (final ReligionRecord.Incident i : r.incidents())
        {
            incident(svc, i);
        }
        for (final Pilgrimages.Departure d : r.departures())
        {
            pilgrims(svc, d);
        }
        // Phase 5a part 2 (design 8.3, 21.1): after today's incidents, the holy wars whose grounds hold (all removed when off).
        final List<HolyWars.Grant> grants = HolyWars.day(state, svc.content(), n -> spiritualSeat(svc, n), state.day, set.enabled());
        for (final HolyWars.Grant g : grants)
        {
            holyWar(svc, g);
        }
        if (r.ran() || !grants.isEmpty())
        {
            svc.markDirty();
        }
        return r;
    }

    /** News for a pilgrimage that sets out today (design 22): the pilgrims' players, and the host's when it is another faction. */
    private static void pilgrims(final NationsService svc, final Pilgrimages.Departure d)
    {
        final WorldState state = svc.state();
        final Nation from = state.nation(d.faction());
        final Nation host = state.nation(d.host());
        final Settlement s = state.settlement(d.settlement());
        if (from == null || host == null || s == null)
        {
            return;
        }
        final Component custom = Component.translatable("colonynations.religion.custom." + d.custom());
        tellPlayers(svc, from, "colonynations.news.religion.pilgrims_out", List.of(Ledger.key("colonynations.religion.custom." + d.custom()),
            Ledger.town(s.id)), Component.translatable("colonynations.news.religion.pilgrims_out", custom, s.name));
        if (host != from)
        {
            tellPlayers(svc, host, "colonynations.news.religion.pilgrims_in", List.of(Ledger.nation(from.id), Ledger.town(s.id)),
                Component.translatable("colonynations.news.religion.pilgrims_in", DiplomacyService.name(from), s.name));
        }
    }

    /** A ledger line and a chat line to a player faction's owner and members (nothing for an AI faction). */
    private static void tellPlayers(final NationsService svc, final Nation p, final String key, final List<String> args, final Component text)
    {
        if (p.isAi() || p.ended())
        {
            return;
        }
        svc.state().log(new LedgerEntry(svc.state().day, p.id, null, key, args), DiplomacyService.cap());
        final Set<String> to = new HashSet<>(p.members.keySet());
        if (p.ownerUuid != null)
        {
            to.add(p.ownerUuid);
        }
        for (final String uuid : to)
        {
            svc.diplomacy().tell(uuid, text.copy().withStyle(ChatFormatting.AQUA));
        }
    }

    /** Design 8.3: the Spiritual council seat is filled (AI: a councillor named; player: a citizen in the capital's seat). */
    private static boolean spiritualSeat(final NationsService svc, final Nation n)
    {
        return n.isAi() ? HolyWars.aiSeat(n) : svc.governments().playerContext(n).staffed().contains(Council.SPIRITUAL);
    }

    /** News for a new holy war: the players of the holder and of the target (design 21.1). */
    private static void holyWar(final NationsService svc, final HolyWars.Grant g)
    {
        final WorldState state = svc.state();
        final Nation h = state.nation(g.holder());
        final Nation t = state.nation(g.target());
        if (h == null || t == null)
        {
            return;
        }
        for (final Nation p : List.of(h, t))
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            final String key = "colonynations.news.religion.holy_war." + (p == h ? "holder" : "target");
            final Nation other = p == h ? t : h;
            final Component text = Component.translatable(key, DiplomacyService.name(other),
                Component.translatable("colonynations.religion.holy_war.grounds." + g.grounds().id())).withStyle(ChatFormatting.GOLD);
            state.log(new LedgerEntry(state.day, p.id, null, key, List.of(Ledger.nation(other.id),
                Ledger.key("colonynations.religion.holy_war.grounds." + g.grounds().id()))), DiplomacyService.cap());
            final Set<String> to = new HashSet<>(p.members.keySet());
            if (p.ownerUuid != null)
            {
                to.add(p.ownerUuid);
            }
            for (final String uuid : to)
            {
                svc.diplomacy().tell(uuid, text);
            }
        }
    }

    /**
     * Phase 5a part 2 (design 9.4, 21.2; admin command until the Phase 5b tab): {@code n} puts a change of state religion to
     * {@code tradition} to its leader or council. The draw is stable for the faction, the tradition and the day.
     */
    public static StateReligions.Result reform(final NationsService svc, final Nation n, final String tradition)
    {
        final WorldState state = svc.state();
        final ReligionRecord.State st = n == null ? null : state.religion.state(n.id);
        final StateReligions.Result r = StateReligions.reform(svc.content(), n, st, tradition, state.day,
            Religion.unit((n == null ? "-" : n.id) + "|religion_reform|" + tradition + "|" + state.day));
        if (r.failure() == null)
        {
            svc.markDirty();
        }
        return r;
    }

    /**
     * Phase 4b (design 6.3, 19.4; admin command until the Phase 5b tab): {@code n} puts {@code policy} to its leader or
     * council. The draw is stable for the faction, the policy and the day.
     */
    public static ReligionPolicies.Result policy(final NationsService svc, final Nation n, final String policy)
    {
        final WorldState state = svc.state();
        final ReligionRecord.State st = n == null ? null : state.religion.state(n.id);
        final ReligionPolicies.Result r = ReligionPolicies.change(svc.content(), n, st, policy, state.day,
            Religion.unit((n == null ? "-" : n.id) + "|religion_policy|" + policy + "|" + state.day));
        if (r.failure() == null)
        {
            svc.markDirty();
        }
        return r;
    }

    /**
     * Phase 5a (design 8.4): posts {@link ReligiousIncidentEvent} and tells the players of either faction, and those who
     * met both, in their news.
     */
    private static void incident(final NationsService svc, final ReligionRecord.Incident i)
    {
        NeoForge.EVENT_BUS.post(new ReligiousIncidentEvent(i.kind, i.a, i.b, i.settlement));
        final WorldState state = svc.state();
        final Nation a = state.nation(i.a);
        final Nation b = state.nation(i.b);
        if (a == null || b == null)
        {
            return;
        }
        final Settlement s = i.settlement == null ? null : state.settlement(i.settlement);
        final String key = "colonynations.news.religion.incident." + i.kind;
        final Component text = Component.translatable(key, DiplomacyService.name(a), DiplomacyService.name(b), s == null ? "-" : s.name)
            .withStyle(ChatFormatting.GOLD);
        final List<String> args = List.of(Ledger.nation(a.id), Ledger.nation(b.id), s == null ? "-" : Ledger.town(s.id));
        for (final Nation p : List.copyOf(state.nations.values()))
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            final boolean own = p.id.equals(a.id) || p.id.equals(b.id);
            if (!own && (p.ownerUuid == null || !Diplomacy.knows(a, p.ownerUuid) || !Diplomacy.knows(b, p.ownerUuid)))
            {
                continue;
            }
            state.log(new LedgerEntry(state.day, p.id, null, key, args), DiplomacyService.cap());
            final Set<String> to = new HashSet<>();
            if (p.ownerUuid != null)
            {
                to.add(p.ownerUuid);
            }
            if (own)
            {
                to.addAll(p.members.keySet());
            }
            for (final String uuid : to)
            {
                svc.diplomacy().tell(uuid, text);
            }
        }
    }

    /** News for a player faction whose conquered settlement rose (design 6.4). */
    private static void rose(final NationsService svc, final Conquests.Rising x)
    {
        final WorldState state = svc.state();
        final Nation h = state.nation(x.holder());
        final Settlement s = state.settlement(x.settlement());
        if (h == null || h.isAi() || h.ended() || s == null)
        {
            return;
        }
        final Component text = Component.translatable("colonynations.news.religion.rising", s.name, String.valueOf(Math.round(x.minority() * 100)),
            String.valueOf(Math.round(-Conquests.RISING_SHOCK))).withStyle(ChatFormatting.RED);
        final Set<String> to = new HashSet<>(h.members.keySet());
        if (h.ownerUuid != null)
        {
            to.add(h.ownerUuid);
        }
        for (final String uuid : to)
        {
            svc.diplomacy().tell(uuid, text);
        }
    }

    /**
     * Phase 4a (design 6.2, 18; admin command until the Phase 5b window): {@code sender} sends a missionary to
     * {@code target}. The check's failure says why not; on success the mission is recorded and paid.
     */
    public static Missions.Check mission(final NationsService svc, final Nation sender, final Settlement target)
    {
        final WorldState state = svc.state();
        final Map<String, List<ReligionDay.Temple>> temples = temples(state);
        final Missions.Check c = Missions.mission(state, svc.content(), sender, target, temples, state.day);
        if (c.ok() && Missions.send(state, svc.content(), sender, target, temples, state.day) != null)
        {
            arrived(svc, sender.id, target.id, c.tradition(), "colonynations.news.religion.mission");
            svc.markDirty();
        }
        else if (Missions.refuses(c.failure()) && sender != null && target != null)
        {
            // Phase 5a (design 8.4): turned away, an incident (once in 60 days a pair).
            final ReligionRecord.Incident i = FaithRelations.refused(state, sender.id, target.nation, target.id, state.day);
            if (i != null)
            {
                incident(svc, i);
                svc.markDirty();
            }
        }
        return c;
    }

    /** Phase 4a: {@code sender}'s apostle founds a congregation in {@code target}; posts {@link CongregationFoundedEvent}. */
    public static Missions.Check congregation(final NationsService svc, final Nation sender, final Settlement target)
    {
        final WorldState state = svc.state();
        final Map<String, List<ReligionDay.Temple>> temples = temples(state);
        final Missions.Check c = Missions.congregation(state, svc.content(), sender, target, temples, state.day);
        final ReligionRecord.Congregation g = c.ok() ? Missions.found(state, svc.content(), sender, target, temples, state.day) : null;
        if (g != null)
        {
            NeoForge.EVENT_BUS.post(new CongregationFoundedEvent(g.id, g.faction, g.settlement, g.tradition));
            arrived(svc, g.faction, g.settlement, g.tradition, "colonynations.news.religion.congregation");
            svc.markDirty();
        }
        return c;
    }

    /** News for the player faction that holds {@code settlement}: another faction's mission or congregation came there. */
    private static void arrived(final NationsService svc, final String sender, final String settlement, final String tradition, final String key)
    {
        final WorldState state = svc.state();
        final Settlement s = state.settlement(settlement);
        final Nation host = s == null ? null : state.nation(s.nation);
        final Nation from = state.nation(sender);
        if (host == null || from == null || host.isAi() || host.ended() || host.id.equals(from.id))
        {
            return;
        }
        final TraditionDef t = svc.content().traditions.get(tradition);
        state.log(new LedgerEntry(state.day, host.id, from.id, key,
            List.of(Ledger.nation(from.id), t == null ? "-" : Ledger.key(t.name), Ledger.town(s.id))), DiplomacyService.cap());
        final Component text = Component.translatable(key, DiplomacyService.name(from), name(svc, tradition), s.name)
            .withStyle(ChatFormatting.AQUA);
        final Set<String> to = new HashSet<>(host.members.keySet());
        if (host.ownerUuid != null)
        {
            to.add(host.ownerUuid);
        }
        for (final String uuid : to)
        {
            svc.diplomacy().tell(uuid, text);
        }
    }

    /** Admin: sets a faction's state religion; it no longer follows the government. False for an unknown faction or tradition. */
    public static boolean set(final NationsService svc, final String faction, final String tradition)
    {
        final WorldState state = svc.state();
        final Nation n = state.nation(faction);
        if (n == null || n.ended() || !svc.content().traditions.containsKey(tradition))
        {
            return false;
        }
        final ReligionRecord.State st = state.religion.states.computeIfAbsent(n.id, k -> new ReligionRecord.State());
        final String from = st.religion;
        st.religion = tradition;
        st.chosen = true;
        st.government = n.government;
        if (st.policy == null)
        {
            st.policy = Religion.defaultPolicy(n.government);
        }
        st.changedDay = state.day;
        svc.markDirty();
        if (from != null && !from.equals(tradition))
        {
            final ReligionDay.Change c = new ReligionDay.Change(n.id, from, tradition);
            NeoForge.EVENT_BUS.post(new StateReligionChangedEvent(n.id, from, tradition));
            news(svc, c);
        }
        return true;
    }

    /**
     * Phase 3 (design 7.1): whether two factions share a border, from Territory's adjacency (null while Territory or its
     * adjacency is off, so only the radius counts).
     */
    static java.util.function.BiPredicate<String, String> borders(final NationsService svc)
    {
        if (!TerritoryAdjacency.enabled() || svc.territory() == null || svc.territory().adjacency() == null)
        {
            return null;
        }
        final java.util.Set<String> pairs = svc.territory().adjacency().allPairs().keySet();
        return (a, b) -> pairs.contains(com.aexm.colonynations.territory.BorderDay.key(a, b));
    }

    /** Free and captive citizens of every real colony Colony Nations knows, by settlement id. */
    static Map<String, List<ReligionDay.Citizen>> citizens(final WorldState state)
    {
        final Map<String, String> captives = new HashMap<>();
        for (final CaptiveMark m : state.captiveCitizens)
        {
            if (m != null && m.uuid != null)
            {
                captives.put(m.uuid, m.home);
            }
        }
        final Map<String, List<ReligionDay.Citizen>> out = new LinkedHashMap<>();
        for (final Settlement s : state.settlements.values())
        {
            if (s.state != SettlementState.REAL || s.colonyId < 0)
            {
                continue;
            }
            try
            {
                final IColony colony = RealColonies.colony(s);
                if (colony == null)
                {
                    continue;
                }
                final List<ReligionDay.Citizen> list = new ArrayList<>();
                for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                {
                    final String uuid = c.getUUID().toString();
                    final Tuple<String, String> parents = c.getParents();
                    // Phase 3 (design 7.1): spouse and coworkers count in contact conversion. ICitizenData#getPartner()
                    // (api/colony/ICitizenData.java:286) and #getWorkBuilding() (:60) at tag v1.21.1-1.1.1420.
                    final ICitizenData partner = c.getPartner();
                    final com.minecolonies.api.colony.buildings.IBuilding work = c.getWorkBuilding();
                    list.add(new ReligionDay.Citizen(uuid, c.getName(), c.isChild(), parents == null ? null : parents.getA(),
                        parents == null ? null : parents.getB(), captives.containsKey(uuid), captives.get(uuid),
                        partner == null ? null : partner.getUUID().toString(), work == null ? null : work.getPosition().toShortString()));
                }
                out.put(s.id, list);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] religion: citizens of {} not read: {}", s.name, e.toString());
            }
        }
        return out;
    }

    /**
     * Built temples of every real colony Colony Nations knows, by settlement id (Phase 2a): each {@link BuildingTemple} of
     * level 1+ and the citizens assigned to it ({@code IBuilding#getAllAssignedCitizen()}, api/colony/buildings/IBuilding.java:475
     * at tag v1.21.1-1.1.1420). A colony that cannot be read gets no entry, so its building records count instead.
     */
    public static Map<String, List<ReligionDay.Temple>> temples(final WorldState state)
    {
        final Map<String, List<ReligionDay.Temple>> out = new LinkedHashMap<>();
        for (final Settlement s : state.settlements.values())
        {
            if (s.state != SettlementState.REAL || s.colonyId < 0)
            {
                continue;
            }
            try
            {
                final IColony colony = RealColonies.colony(s);
                if (colony == null)
                {
                    continue;
                }
                final List<ReligionDay.Temple> list = new ArrayList<>();
                for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
                {
                    if (b instanceof BuildingTemple && b.getBuildingLevel() > 0)
                    {
                        list.add(new ReligionDay.Temple(b.getBuildingLevel(), b.getAllAssignedCitizen().size()));
                    }
                }
                out.put(s.id, list);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations] religion: temples of {} not read: {}", s.name, e.toString());
            }
        }
        return out;
    }

    /** One built temple of a real colony and its clergy as "Name (Title)" lines (design 4.2), for the town command. */
    public record TempleView(int level, List<Component> clergy)
    {
    }

    /**
     * The temples of a real colony with each clergy worker's name and title ({@code Temples.clergyTitle}: the faction's
     * state religion and government, the temple's level, whether the settlement is the faction's capital, the worker's
     * place in the hut and {@code ICitizen#isFemale()}, api/colony/ICitizen.java:29 at tag v1.21.1-1.1.1420). Empty for a
     * settlement that is not a real colony.
     */
    public static List<TempleView> templeViews(final NationsService svc, final Settlement s)
    {
        final List<TempleView> out = new ArrayList<>();
        if (s == null || s.state != SettlementState.REAL || s.colonyId < 0)
        {
            return out;
        }
        final IColony colony = RealColonies.colony(s);
        if (colony == null)
        {
            return out;
        }
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (!(b instanceof BuildingTemple) || b.getBuildingLevel() <= 0)
            {
                continue;
            }
            out.add(new TempleView(b.getBuildingLevel(), clergyLines(svc, s, b)));
        }
        return out;
    }

    /** One temple's clergy as "Name (Title)" lines, in the order of hiring (Phase 5b: also the temple's own window tab). */
    public static List<Component> clergyLines(final NationsService svc, final Settlement s, final IBuilding b)
    {
        final WorldState state = svc.state();
        final Nation n = state.nation(s.nation);
        final ReligionRecord.State st = n == null || state.religion == null ? null : state.religion.state(n.id);
        final TraditionDef t = st == null || st.religion == null ? null : svc.content().traditions.get(st.religion);
        final boolean capital = n != null && s.id.equals(n.capital);
        final List<Component> lines = new ArrayList<>();
        int i = 0;
        // The worker module's list keeps the order of hiring (the first hired is the temple's first clergy).
        final var work = b.getModule(ClergyModules.CLERGY_WORK);
        for (final ICitizenData c : work != null ? work.getAssignedCitizen() : new ArrayList<>(b.getAllAssignedCitizen()))
        {
            final TraditionDef.Role role = Temples.clergyTitle(t, n == null ? null : n.government, b.getBuildingLevel(), capital, i++, c.isFemale());
            final Component title = role == null || role.title == null ? Component.translatable("com.colonynations.job.clergy")
                : Component.translatable(role.title);
            lines.add(Component.literal(c.getName() + " (").append(title).append(")"));
        }
        return lines;
    }

    /** Real colonies of Military Order factions: their clergy wear the noble's model (design 4.1, D-R18). */
    static Set<Integer> priestBrothers(final WorldState state)
    {
        final Set<Integer> out = new HashSet<>();
        for (final Nation n : state.nations.values())
        {
            if (n.ended() || !"military_order_state".equals(n.government))
            {
                continue;
            }
            for (final Settlement s : Factions.holdings(state, n))
            {
                if (s.state == SettlementState.REAL && s.colonyId >= 0)
                {
                    out.add(s.colonyId);
                }
            }
        }
        return out;
    }

    /** The tradition's display name (generic name when {@code religion.genericLabels}), or "Other faiths" / "None". */
    public static Component name(final NationsService svc, final String tradition)
    {
        if (tradition == null)
        {
            return Component.translatable("colonynations.religion.none");
        }
        if (Religion.OTHER.equals(tradition))
        {
            return Component.translatable("colonynations.religion.other");
        }
        final TraditionDef t = svc == null ? null : svc.content().traditions.get(tradition);
        if (t == null)
        {
            return Component.literal(tradition);
        }
        return Component.translatable(Religion.settings.genericLabels() && t.generic != null ? t.generic : t.name);
    }

    public static Component type(final NationsService svc, final String tradition)
    {
        final TraditionDef t = tradition == null || svc == null ? null : svc.content().traditions.get(tradition);
        return t == null ? Component.literal("-") : Component.translatable("colonynations.religion.type." + t.type);
    }

    private static void news(final NationsService svc, final ReligionDay.Change c)
    {
        final WorldState state = svc.state();
        final Nation n = state.nation(c.faction());
        if (n == null)
        {
            return;
        }
        final String key = "colonynations.news.religion.changed";
        final Component text = Component.translatable(key, DiplomacyService.name(n), name(svc, c.to())).withStyle(ChatFormatting.AQUA);
        final TraditionDef to = svc.content().traditions.get(c.to());
        final List<String> args = List.of(Ledger.nation(n.id), to == null ? "-" : Ledger.key(to.name));
        for (final Nation p : List.copyOf(state.nations.values()))
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            final boolean own = p.id.equals(n.id);
            if (!own && (p.ownerUuid == null || !Diplomacy.knows(n, p.ownerUuid)))
            {
                continue;
            }
            state.log(new LedgerEntry(state.day, p.id, null, key, args), DiplomacyService.cap());
            final Set<String> to2 = new HashSet<>();
            if (p.ownerUuid != null)
            {
                to2.add(p.ownerUuid);
            }
            if (own)
            {
                to2.addAll(p.members.keySet());
            }
            for (final String uuid : to2)
            {
                svc.diplomacy().tell(uuid, text);
            }
        }
    }
}
