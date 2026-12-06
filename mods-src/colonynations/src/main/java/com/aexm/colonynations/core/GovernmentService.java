package com.aexm.colonynations.core;

import com.aexm.colonynations.api.event.GovernmentChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.council.CouncilJobs;
import com.aexm.colonynations.council.CouncilSeatModule;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.government.Climates;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovernmentSelector;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.citizen.Skill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Government v2 on the server (spec 01 Phase 1; docs/government/design.md): keeps every AI nation's government state
 * in place (also for saves from before it), lets a player colony choose its government, staffs the council seats and
 * builds the Town Hall's Government page. Everything a client asks is checked here: the page is only served to a
 * colony manager ({@link DiplomacyService#view}), and each action re-checks the config, the seat and the citizen.
 * <p>
 * Pages ("gov" opens the overview): gov:overview, gov:council, gov:traits, gov:institutions, gov:basis, gov:choose,
 * gov:confirm:&lt;government&gt;, gov:appoint:&lt;seat&gt;. Actions: gov:adopt:&lt;government&gt;,
 * gov:hire:&lt;seat&gt;:&lt;citizen id&gt;, gov:fire:&lt;seat&gt;.
 */
public final class GovernmentService
{
    private static final int ENSURE_INTERVAL = 200;
    private static final String SKILL_KEY = "com.minecolonies.coremod.gui.citizen.skills.";

    private final NationsService service;

    GovernmentService(final NationsService service)
    {
        this.service = service;
    }

    public static boolean isAction(final String action)
    {
        return action.equals("gov") || action.startsWith("gov:");
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    void tick(final long ticks)
    {
        if (ticks % ENSURE_INTERVAL == 1)
        {
            ensureAll();
        }
    }

    /**
     * Gives every AI nation that has none a government state (nations from saves made before Government v2, and
     * nations whose government id no longer exists in the datapack). New nations get theirs at founding.
     *
     * @return how many nations were set up.
     */
    public int ensureAll()
    {
        final Content content = content();
        if (content.governments.isEmpty())
        {
            return 0;
        }
        int n = 0;
        for (final Nation nation : state().nations.values())
        {
            if (!nation.isAi())
            {
                continue;
            }
            final boolean unknown = nation.government == null || !content.governments.containsKey(nation.government);
            if (nation.gov != null && !unknown)
            {
                continue;
            }
            final Settlement capital = state().settlement(nation.capital);
            final String climate = climateOf(capital);
            final CultureDef culture = content.cultures.get(nation.culture);
            final NameList names = culture == null ? null : content.nameLists.get(culture.names);
            final long seed = Governments.legacySeed(nation);
            if (unknown)
            {
                final String before = nation.government;
                final String style = capital == null ? null : capital.stylePack != null ? capital.stylePack : capital.plannedStyle;
                Governments.found(nation, content, culture, climate, style, names, seed, state().day);
                NeoForge.EVENT_BUS.post(new GovernmentChangedEvent(nation.id, before, nation.government));
            }
            else
            {
                Governments.setUp(nation, content, culture, climate, names, seed, state().day, true);
            }
            n++;
        }
        if (n > 0)
        {
            service.markDirty();
        }
        return n;
    }

    /** Climate of a settlement: stored at founding; older settlements get it from the generator's biome at their centre. */
    public String climateOf(final Settlement s)
    {
        if (s == null)
        {
            return Climates.FALLBACK;
        }
        if (s.climate == null)
        {
            final ServerLevel level = service.server().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dimension)));
            s.climate = level == null ? Climates.FALLBACK : Climates.classify(content(), TerrainProbe.biomeTags(level, s.x, s.y, s.z));
            service.markDirty();
        }
        return s.climate;
    }

    /** Climate at a colony's centre (player colonies). */
    public String climateOf(final IColony colony)
    {
        if (!(colony.getWorld() instanceof ServerLevel level))
        {
            return Climates.FALLBACK;
        }
        final BlockPos c = colony.getCenter();
        return Climates.classify(content(), TerrainProbe.biomeTags(level, c.getX(), c.getY(), c.getZ()));
    }

    /** Governments this colony may choose (spec section 4). */
    public List<String> eligible(final IColony colony)
    {
        return GovernmentSelector.eligibleForPlayer(content(), climateOf(colony), colony.getStructurePack(), NationsConfig.PLAYER_ANY_GOVERNMENT.get());
    }

    // ---------------------------------------------------------------------------------------------------- actions

    /**
     * A player colony adopts a government (once in Phase 1; later changes are reforms, Phase 2/6).
     *
     * @return the status line to show.
     */
    public Component adopt(final Nation self, final IColony colony, final String government)
    {
        if (!NationsConfig.government())
        {
            return Component.translatable("colonynations.gov.disabled");
        }
        if (self.gov != null && self.gov.chosen)
        {
            return Component.translatable("colonynations.gov.already");
        }
        if (!content().governments.containsKey(government) || !eligible(colony).contains(government))
        {
            return Component.translatable("colonynations.gov.not_eligible");
        }
        final String before = self.government;
        self.government = government;
        // The seed follows from the nation and the day, so the two institutional traits are fixed once chosen.
        Governments.setUp(self, content(), null, climateOf(colony), null, Governments.legacySeed(self) ^ state().day, state().day, false);
        self.gov.chosen = true;
        // Nations with the same government like each other a little more (Relations.SAME_GOVERNMENT, as for AI pairs).
        for (final Relation r : state().relations.values())
        {
            if (r.a.equals(self.id) || r.b.equals(self.id))
            {
                final Nation other = state().nation(r.other(self.id));
                if (other != null && government.equals(other.government) && !government.equals(before))
                {
                    r.base += Relations.SAME_GOVERNMENT;
                }
            }
        }
        service.markDirty();
        NeoForge.EVENT_BUS.post(new GovernmentChangedEvent(self.id, before, government));
        return Component.translatable("colonynations.gov.adopted", govName(government));
    }

    /** Puts a jobless adult citizen on a council seat, replacing the citizen who holds it. */
    public Component appoint(final IColony colony, final String seat, final int citizenId)
    {
        if (!NationsConfig.government() || !NationsConfig.COUNCIL_JOBS.get())
        {
            return Component.translatable("colonynations.gov.council_off");
        }
        final CouncilSeatModule module = seatModule(colony, seat);
        final ICitizenData citizen = colony.getCitizenManager().getCivilian(citizenId);
        if (module == null || citizen == null || citizen.isChild() || citizen.getJob() != null || module.getModuleMax() < 1)
        {
            return Component.translatable("colonynations.gov.cannot_appoint");
        }
        for (final ICitizenData holder : List.copyOf(module.getAssignedCitizen()))
        {
            module.removeCitizen(holder);
        }
        if (!module.assignCitizen(citizen))
        {
            return Component.translatable("colonynations.gov.cannot_appoint");
        }
        citizen.setPaused(false);
        return Component.translatable("colonynations.gov.appointed", citizen.getName(), seatName(seat));
    }

    /** Takes the citizen off a council seat (the citizen becomes jobless). */
    public Component dismiss(final IColony colony, final String seat)
    {
        final CouncilSeatModule module = seatModule(colony, seat);
        final ICitizenData holder = module == null ? null : module.getFirstCitizen();
        if (holder == null)
        {
            return Component.translatable("colonynations.gov.no_seat");
        }
        module.removeCitizen(holder);
        return Component.translatable("colonynations.gov.dismissed", holder.getName(), seatName(seat));
    }

    /** The Town Hall module of a seat, or null (no Town Hall yet, or the seats could not be added). */
    public static CouncilSeatModule seatModule(final IColony colony, final String seat)
    {
        if (colony == null || !colony.getServerBuildingManager().hasTownHall())
        {
            return null;
        }
        final IBuilding townHall = colony.getServerBuildingManager().getTownHall();
        if (townHall == null)
        {
            return null;
        }
        for (final CouncilSeatModule m : townHall.getModulesByType(CouncilSeatModule.class))
        {
            if (m.seat().equals(seat))
            {
                return m;
            }
        }
        return null;
    }

    public static int townHallLevel(final IColony colony)
    {
        if (colony == null || !colony.getServerBuildingManager().hasTownHall() || colony.getServerBuildingManager().getTownHall() == null)
        {
            return 0;
        }
        return colony.getServerBuildingManager().getTownHall().getBuildingLevel();
    }

    /** How well the citizen would run (or runs) a seat: {@link Council#effectiveness} of the seat's two skills. */
    public static double effectiveness(final ICitizenData citizen, final String seat)
    {
        return Council.effectiveness(citizen.getCitizenSkillHandler().getLevel(CouncilJobs.primary(seat)),
            citizen.getCitizenSkillHandler().getLevel(CouncilJobs.secondary(seat)));
    }

    // ------------------------------------------------------------------------------------------------------ pages

    /**
     * Handles a "gov..." request for a player colony: runs the action if it is one and builds the page to show. The
     * caller has checked that the player may manage the colony ({@link DiplomacyService#view}).
     */
    public NationsViewPayload view(final IColony colony, final Nation self, final String request)
    {
        final String[] q = request.split(":");
        final String verb = q.length > 1 ? q[1] : "overview";
        Component status = Component.empty();
        String page = verb;
        if (!NationsConfig.government())
        {
            final Component off = Component.translatable("colonynations.gov.disabled");
            return new NationsViewPayload(colony.getID(), Component.translatable("colonynations.gov.left_title"), List.of(Row.line(off)),
                Component.empty(), List.of(), off);
        }
        switch (verb)
        {
            case "adopt" -> {
                status = adopt(self, colony, q.length > 2 ? q[2] : "");
                page = "overview";
            }
            case "hire" -> {
                status = appoint(colony, q.length > 2 ? q[2] : "", q.length > 3 ? parse(q[3]) : -1);
                page = "council";
            }
            case "fire" -> {
                status = dismiss(colony, q.length > 2 ? q[2] : "");
                page = "council";
            }
            default -> {
            }
        }
        final boolean chosen = self.government != null && content().governments.containsKey(self.government) && self.gov != null;
        if (!chosen && !page.equals("choose") && !page.equals("confirm") && !page.equals("council") && !page.equals("appoint"))
        {
            page = "choose";
        }

        final List<Row> left = menu(colony, chosen);
        final List<Row> right = new ArrayList<>();
        final Component title;
        switch (page)
        {
            case "council" -> {
                title = Component.translatable("colonynations.gov.title.council");
                councilPage(right, colony, self);
            }
            case "appoint" -> {
                final String seat = q.length > 2 ? q[2] : "";
                title = Component.translatable("colonynations.gov.title.appoint", seatName(seat));
                appointPage(right, colony, seat);
            }
            case "traits" -> {
                title = Component.translatable("colonynations.gov.title.traits");
                traitsPage(right, self, false);
            }
            case "institutions" -> {
                title = Component.translatable("colonynations.gov.title.institutions");
                institutionsPage(right, content().governments.get(self.government));
            }
            case "basis" -> {
                title = Component.translatable("colonynations.gov.title.basis");
                basisPage(right, content().governments.get(self.government));
            }
            case "choose" -> {
                title = Component.translatable("colonynations.gov.title.choose");
                choosePage(right, colony, chosen);
            }
            case "confirm" -> {
                final GovernmentDef g = content().governments.get(q.length > 2 ? q[2] : "");
                if (g == null || chosen)
                {
                    title = Component.translatable("colonynations.gov.title.choose");
                    choosePage(right, colony, chosen);
                }
                else
                {
                    title = Component.translatable("colonynations.gov.title.confirm", govName(g.id));
                    confirmPage(right, colony, g);
                }
            }
            default -> {
                title = Component.translatable("colonynations.gov.title.overview", govName(self.government));
                overviewPage(right, colony, self);
            }
        }
        return new NationsViewPayload(colony.getID(), Component.translatable("colonynations.gov.left_title"), left, title, cut(right), status);
    }

    private static List<Row> cut(final List<Row> rows)
    {
        return rows.size() <= NationsViewPayload.MAX_ROWS ? rows : rows.subList(0, NationsViewPayload.MAX_ROWS);
    }

    private static int parse(final String s)
    {
        try
        {
            return Integer.parseInt(s);
        }
        catch (final NumberFormatException e)
        {
            return -1;
        }
    }

    private List<Row> menu(final IColony colony, final boolean chosen)
    {
        final Component open = Component.translatable("colonynations.gov.open");
        final List<Row> left = new ArrayList<>();
        if (chosen)
        {
            left.add(new Row(Component.translatable("colonynations.gov.menu.overview"), "gov:overview", open, NationsViewPayload.HEADER));
        }
        else
        {
            left.add(new Row(Component.translatable("colonynations.gov.menu.choose"), "gov:choose", open, NationsViewPayload.WARN));
        }
        int filled = 0;
        int openSeats = 0;
        final int level = townHallLevel(colony);
        for (final String seat : Council.SEATS)
        {
            if (Council.open(seat, level))
            {
                openSeats++;
                final CouncilSeatModule m = seatModule(colony, seat);
                if (m != null && m.getFirstCitizen() != null)
                {
                    filled++;
                }
            }
        }
        left.add(new Row(Component.translatable("colonynations.gov.menu.council", String.valueOf(filled), String.valueOf(openSeats)), "gov:council", open,
            NationsViewPayload.PLAIN));
        if (chosen)
        {
            left.add(Row.button(Component.translatable("colonynations.gov.menu.traits"), "gov:traits", open));
            left.add(Row.button(Component.translatable("colonynations.gov.menu.institutions"), "gov:institutions", open));
            left.add(Row.button(Component.translatable("colonynations.gov.menu.basis"), "gov:basis", open));
        }
        return left;
    }

    private void overviewPage(final List<Row> rows, final IColony colony, final Nation self)
    {
        final GovernmentDef g = content().governments.get(self.government);
        final GovState st = self.gov;
        if (g == null || st == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.none_yet")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.model", text(g.id, "model"), text(g.id, "period"))));
        rows.add(Row.line(Component.translatable("colonynations.gov.sovereign", text(g.id, "ruler"))));
        rows.add(Row.line(Component.translatable("colonynations.gov.stats", fmt(st.stability), fmt(st.legitimacy), fmt(st.authority)), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.gov.stats2", fmt(st.influence), fmt(st.warSupport))));
        final String climate = st.climate == null ? climateOf(colony) : st.climate;
        rows.add(Row.line(Component.translatable("colonynations.gov.climate", Component.translatable("colonynations.climate." + climate),
            Component.translatable("colonynations.climate." + climate + ".strain"))));
        final String pack = colony.getStructurePack();
        rows.add(Row.line(pack == null || pack.isEmpty() ? Component.translatable("colonynations.gov.style_unknown")
            : Component.translatable("colonynations.gov.style", pack)));
        rows.add(Row.line(Component.translatable("colonynations.gov.succession", Component.translatable("colonynations.succession." + g.succession))));
        rows.add(Row.line(Component.translatable("colonynations.gov.strengths", text(g.id, "strengths")), NationsViewPayload.GOOD));
        rows.add(Row.line(Component.translatable("colonynations.gov.weaknesses", text(g.id, "weaknesses")), NationsViewPayload.WARN));
        rows.add(Row.line(Component.translatable("colonynations.gov.since", String.valueOf(st.since))));
    }

    private void councilPage(final List<Row> rows, final IColony colony, final Nation self)
    {
        if (!NationsConfig.COUNCIL_JOBS.get() || !CouncilJobs.attached())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.council_off"), NationsViewPayload.WARN));
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.council_note")));
        final int level = townHallLevel(colony);
        for (final String seat : Council.SEATS)
        {
            final Component office = officeName(self.government, seat);
            if (!Council.open(seat, level))
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.seat", seatName(seat), office,
                    Component.translatable("colonynations.gov.seat_locked", String.valueOf(Council.unlockLevel(seat))))));
                continue;
            }
            final CouncilSeatModule m = seatModule(colony, seat);
            final ICitizenData holder = m == null ? null : m.getFirstCitizen();
            if (holder == null)
            {
                rows.add(new Row(Component.translatable("colonynations.gov.seat", seatName(seat), office,
                    Component.translatable("colonynations.gov.seat_vacant")), "gov:appoint:" + seat, Component.translatable("colonynations.gov.appoint_btn"),
                    NationsViewPayload.WARN));
            }
            else
            {
                rows.add(new Row(Component.translatable("colonynations.gov.seat", seatName(seat), office, holderLine(holder, seat)),
                    "gov:appoint:" + seat, Component.translatable("colonynations.gov.appoint_btn"), NationsViewPayload.GOOD));
                rows.add(Row.button(Component.literal(holder.getName()), "gov:fire:" + seat, Component.translatable("colonynations.gov.dismiss_btn")));
            }
        }
    }

    private static Component holderLine(final ICitizenData c, final String seat)
    {
        final Skill p = CouncilJobs.primary(seat);
        final Skill s = CouncilJobs.secondary(seat);
        return Component.translatable("colonynations.gov.seat_holder", c.getName(), skillName(p), String.valueOf(c.getCitizenSkillHandler().getLevel(p)),
            skillName(s), String.valueOf(c.getCitizenSkillHandler().getLevel(s)), fmt2(effectiveness(c, seat)));
    }

    private void appointPage(final List<Row> rows, final IColony colony, final String seat)
    {
        final CouncilSeatModule m = seatModule(colony, seat);
        if (m == null || m.getModuleMax() < 1 || !NationsConfig.COUNCIL_JOBS.get())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.cannot_appoint"), NationsViewPayload.WARN));
            rows.add(Row.button(Component.translatable("colonynations.gov.title.council"), "gov:council", Component.translatable("colonynations.gov.back_btn")));
            return;
        }
        final List<ICitizenData> candidates = new ArrayList<>();
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (!c.isChild() && c.getJob() == null)
            {
                candidates.add(c);
            }
        }
        candidates.sort(Comparator.comparingDouble((ICitizenData c) -> -effectiveness(c, seat)).thenComparingInt(ICitizenData::getId));
        if (candidates.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.no_candidates"), NationsViewPayload.WARN));
        }
        final Skill p = CouncilJobs.primary(seat);
        final Skill s = CouncilJobs.secondary(seat);
        for (final ICitizenData c : candidates)
        {
            rows.add(Row.button(Component.translatable("colonynations.gov.candidate", c.getName(), skillName(p),
                    String.valueOf(c.getCitizenSkillHandler().getLevel(p)), skillName(s), String.valueOf(c.getCitizenSkillHandler().getLevel(s)),
                    fmt2(effectiveness(c, seat))),
                "gov:hire:" + seat + ":" + c.getId(), Component.translatable("colonynations.gov.pick_btn")));
        }
        rows.add(Row.button(Component.translatable("colonynations.gov.title.council"), "gov:council", Component.translatable("colonynations.gov.back_btn")));
    }

    /** Trait rows of a nation; {@code ai} adds the leader's personal traits. */
    void traitsPage(final List<Row> rows, final Nation nation, final boolean ai)
    {
        final GovState st = nation.gov;
        if (st == null)
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.gov_traits"), NationsViewPayload.HEADER));
        for (final String t : st.traits)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.trait_line", Component.translatable("colonynations.gov_trait." + t),
                Component.translatable("colonynations.gov_trait." + t + ".benefit"), Component.translatable("colonynations.gov_trait." + t + ".drawback"))));
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.leader_traits"), NationsViewPayload.HEADER));
        if (!ai)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.no_leader_traits")));
            return;
        }
        for (final String t : st.leaderTraits)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.trait_line", Component.translatable("colonynations.leader_trait." + t),
                Component.translatable("colonynations.leader_trait." + t + ".benefit"),
                Component.translatable("colonynations.leader_trait." + t + ".drawback"))));
        }
    }

    private static void institutionsPage(final List<Row> rows, final GovernmentDef g)
    {
        if (g == null)
        {
            return;
        }
        for (final GovernmentDef.Institution i : g.institutions)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.institution", Component.translatable("colonynations.institution." + g.id + "." + i.id),
                Component.translatable("colonynations.institution." + g.id + "." + i.id + ".desc"))));
        }
    }

    private static void basisPage(final List<Row> rows, final GovernmentDef g)
    {
        if (g == null)
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.basis_line", text(g.id, "model"), text(g.id, "period"), String.valueOf(g.basis))));
        rows.add(Row.line(Component.translatable("colonynations.gov.basis_departures")));
    }

    private void choosePage(final List<Row> rows, final IColony colony, final boolean chosen)
    {
        if (chosen)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.already")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.none_yet")));
        final String pack = colony.getStructurePack();
        final String climate = climateOf(colony);
        rows.add(Row.line(NationsConfig.PLAYER_ANY_GOVERNMENT.get() ? Component.translatable("colonynations.gov.all_note")
            : Component.translatable("colonynations.gov.eligible_note", pack == null || pack.isEmpty() ? "-" : pack,
                Component.translatable("colonynations.climate." + climate))));
        for (final String id : eligible(colony))
        {
            rows.add(Row.button(Component.translatable("colonynations.gov.choice_line", govName(id), text(id, "model")), "gov:confirm:" + id,
                Component.translatable("colonynations.gov.choose_btn")));
        }
    }

    private void confirmPage(final List<Row> rows, final IColony colony, final GovernmentDef g)
    {
        if (!eligible(colony).contains(g.id))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.not_eligible"), NationsViewPayload.WARN));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.model", text(g.id, "model"), text(g.id, "period"))));
        rows.add(Row.line(Component.translatable("colonynations.gov.stats", fmt(g.stat("stability", 50)), fmt(g.stat("legitimacy", 50)),
            fmt(g.stat("authority", 50)))));
        rows.add(Row.line(Component.translatable("colonynations.gov.strengths", text(g.id, "strengths")), NationsViewPayload.GOOD));
        rows.add(Row.line(Component.translatable("colonynations.gov.weaknesses", text(g.id, "weaknesses")), NationsViewPayload.WARN));
        institutionsPage(rows, g);
        rows.add(Row.line(Component.translatable("colonynations.gov.confirm_note")));
        rows.add(Row.button(Component.translatable("colonynations.gov.title.confirm", govName(g.id)), "gov:adopt:" + g.id,
            Component.translatable("colonynations.gov.adopt_btn")));
        rows.add(Row.button(Component.translatable("colonynations.gov.title.choose"), "gov:choose", Component.translatable("colonynations.gov.back_btn")));
    }

    // -------------------------------------------------------------------------------------- shown on the Nations page

    /** Rows about an AI nation's government for the Nations page: type and ruler; with {@code detail}, traits and council. */
    void foreignRows(final List<Row> rows, final Nation ai, final boolean detail)
    {
        final GovernmentDef g = ai.government == null ? null : content().governments.get(ai.government);
        if (g == null || !NationsConfig.government())
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.ai_government", govName(g.id), text(g.id, "model"), text(g.id, "ruler"),
            ai.leaderName == null ? "-" : ai.leaderName)));
        final GovState st = ai.gov;
        if (!detail || st == null)
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.ai_traits", join(st.traits, "colonynations.gov_trait."),
            join(st.leaderTraits, "colonynations.leader_trait."))));
        final Settlement capital = state().settlement(ai.capital);
        final int level = capital == null ? 1 : Math.max(1, capital.levelOf("townhall"));
        final MutableComponent council = Component.empty();
        boolean first = true;
        for (final String ministry : Council.MINISTRIES)
        {
            final String name = st.council.get(ministry);
            if (name == null || !Council.open(ministry, level))
            {
                continue;
            }
            council.append(first ? Component.empty() : Component.literal("; "))
                .append(Component.translatable("colonynations.gov.ai_seat", officeName(g.id, ministry), name));
            first = false;
        }
        if (!first)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.ai_council", council)));
        }
    }

    private static Component join(final List<String> ids, final String prefix)
    {
        final MutableComponent out = Component.empty();
        for (int i = 0; i < ids.size(); i++)
        {
            out.append(i == 0 ? Component.empty() : Component.literal(", ")).append(Component.translatable(prefix + ids.get(i)));
        }
        return ids.isEmpty() ? Component.literal("-") : out;
    }

    // ----------------------------------------------------------------------------------------------------- texts

    private static Component govName(final String id)
    {
        return id == null ? Component.translatable("colonynations.gov.title.none") : Component.translatable("colonynations.government." + id);
    }

    private static Component text(final String government, final String key)
    {
        return Component.translatable("colonynations.government." + government + "." + key);
    }

    private static Component seatName(final String seat)
    {
        return Component.translatable("colonynations.ministry." + seat);
    }

    /** The government's own name for a ministry's office (Chancellor, Lawspeaker, ...); the leader's seat is the Regent. */
    private static Component officeName(final String government, final String seat)
    {
        if (government == null || Council.LEADER.equals(seat))
        {
            return seatName(seat);
        }
        return Component.translatable("colonynations.office." + government + "." + seat);
    }

    private static Component skillName(final Skill skill)
    {
        return Component.translatable(SKILL_KEY + skill.name().toLowerCase(Locale.US));
    }

    private static String fmt(final double v)
    {
        return String.valueOf(Math.round(v));
    }

    private static String fmt2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
