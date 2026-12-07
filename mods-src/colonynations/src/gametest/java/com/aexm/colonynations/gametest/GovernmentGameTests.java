package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.GovernmentService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.council.CouncilJobs;
import com.aexm.colonynations.council.CouncilSeatModule;
import com.aexm.colonynations.council.JobCouncillor;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.Delegation;
import com.aexm.colonynations.government.GovEvents;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Reforms;
import com.aexm.colonynations.government.Successions;
import com.aexm.colonynations.nation.Succession;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * In-game tests for Government v2, Phase 1 (docs/government/design.md).
 * <ol>
 *   <li><b>Registration</b>: the six council jobs are in MineColonies' job registry and the six seat modules are on
 *       the Town Hall's building entry; the datapack holds 13 governments, 16+ traits, 12+ leader traits, 9 climates.</li>
 *   <li><b>A real town</b> at (35000, 3000): an AI hamlet is founded; its nation has a government that follows the
 *       rules (Kingdom means Monarchy), two traits, two leader traits and a climate. Its Town Hall has the six seats,
 *       open by level; nobody is hired into them unasked. A citizen is appointed Regent through the Government
 *       service, becomes a {@link JobCouncillor} working at the Town Hall, keeps the seat for 300 ticks and is
 *       dismissed again. A player nation adopts a government once; the Government pages build.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] government} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GovernmentGameTests
{
    private static final int X = 35000;
    private static final int Z = 3000;
    private static final int FORCE_CHUNKS = 10;

    private GovernmentGameTests()
    {
    }

    static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new IllegalStateException(what);
        }
    }

    /** Jobs, Town Hall modules and datapack content are registered (no colony needed). */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_government_registry")
    public static void councilJobsAndContentAreRegistered(final GameTestHelper helper)
    {
        try
        {
            check(CouncilJobs.attached(), "the council seats were not added to the Town Hall");
            final Set<String> moduleKeys = new HashSet<>();
            for (final Object p : ModBuildings.townHall.get().getModuleProducers())
            {
                moduleKeys.add(((BuildingEntry.ModuleProducer<?, ?>) p).key);
            }
            for (final String seat : Council.SEATS)
            {
                final ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, CouncilJobs.jobPath(seat));
                check(IMinecoloniesAPI.getInstance().getJobRegistry().get(id) == CouncilJobs.entry(seat), "job " + id + " is not in MineColonies' job registry");
                check(seat.equals(CouncilJobs.seatOf(CouncilJobs.entry(seat))), "seatOf(" + seat + ")");
                check(moduleKeys.contains(CouncilJobs.moduleKey(seat)), "the Town Hall has no module " + CouncilJobs.moduleKey(seat));
            }
            final Content content = NationsService.of(helper.getLevel().getServer()).content();
            check(content.governments.size() == 13, "governments: " + content.governments.keySet());
            check(content.govTraits.size() >= 16, "government traits: " + content.govTraits.size());
            check(content.leaderTraits.size() >= 12, "leader traits: " + content.leaderTraits.size());
            check(content.climates.size() == 9, "climates: " + content.climates.keySet());
            check(content.problems.isEmpty(), "datapack problems: " + content.problems);
            ColonyNations.LOGGER.info("[colonynations-test] government: registry PASSED ({} jobs, {} Town Hall modules)", Council.SEATS.size(),
                moduleKeys.size());
            helper.succeed();
        }
        catch (final IllegalStateException e)
        {
            throw new GameTestAssertException(e.getMessage());
        }
    }

    /**
     * Phase 2 exit criterion: a succession produces a valid leader for all 13 government types. For each type a
     * stand-in AI faction is set up through the normal government set-up, rules for ten days (an heir-based ruler
     * names an heir), then its ruler is replaced through the same path as {@code /colonynations leader}. The new ruler
     * has a name, the outcome is one the succession table knows and has a text, the stats stay in 0..100, and an
     * orderly heir-based succession puts the heir on the throne. The stand-ins are removed afterwards.
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_government_succession")
    public static void successionGivesAValidLeaderForEveryGovernment(final GameTestHelper helper)
    {
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        final Content content = svc.content();
        final List<String> made = new ArrayList<>();
        try
        {
            check(content.governments.size() == 13, "governments: " + content.governments.keySet());
            final Set<String> outcomes = new HashSet<>(List.of("no_heir", "contested", "princes", "reelected"));
            for (final Successions.Rule r : Successions.RULES.values())
            {
                outcomes.add(r.orderly());
            }
            final long day = svc.state().day;
            final StringBuilder seen = new StringBuilder();
            for (final String id : content.governments.keySet().stream().sorted().toList())
            {
                final String rule = content.governments.get(id).succession;
                check("dual_mode".equals(rule) || Successions.RULES.containsKey(rule), id + ": succession rule " + rule + " has no entry in the table");
                final Nation n = new Nation();
                n.id = "gametest_succession_" + id;
                n.kind = NationKind.AI;
                n.name = "Succession " + id;
                n.culture = content.cultures.keySet().iterator().next();
                n.government = id;
                n.leaderName = "First Ruler";
                n.leaderSince = day - 20;
                n.personalities = new ArrayList<>(List.of("peaceful", "mercantile"));
                Governments.setUp(n, content, content.cultures.get(n.culture), "temperate", content.nameLists.get(content.cultures.get(n.culture).names),
                    id.hashCode(), day - 20, true);
                svc.state().nations.put(n.id, n);
                made.add(n.id);
                Successions.designateHeir(content, n, day, new SplittableRandom(id.hashCode()));
                final String heir = n.gov.heir;
                check(Successions.rule(content, n).heir() == (heir != null), id + ": heir " + heir + " for rule " + Successions.ruleId(content, n));
                final Succession.Change c = svc.ai().forceSuccession(n);
                check(n.leaderName != null && !n.leaderName.isBlank(), id + ": no new ruler");
                check(c.outcome() != null && outcomes.contains(c.outcome()), id + ": outcome " + c.outcome());
                check(c.outcome().equals(n.gov.lastSuccession), id + ": last succession " + n.gov.lastSuccession);
                for (final String stat : List.of("stability", "legitimacy", "authority", "warSupport", "influence"))
                {
                    final double v = GovStats.get(n.gov, stat);
                    check(v >= 0 && v <= 100, id + ": " + stat + " " + v);
                }
                if (heir != null && Successions.rule(content, n).orderly().equals(c.outcome()))
                {
                    check(heir.equals(n.leaderName), id + ": orderly succession but " + n.leaderName + " ruled, not the heir " + heir);
                }
                check(n.gov.heir == null, id + ": the old heir slot was not cleared");
                seen.append(id).append('=').append(c.outcome()).append(' ');
            }
            ColonyNations.LOGGER.info("[colonynations-test] government: succession PASSED for {} types: {}", content.governments.size(), seen.toString().trim());
            helper.succeed();
        }
        catch (final IllegalStateException e)
        {
            throw new GameTestAssertException(e.getMessage());
        }
        finally
        {
            for (final String id : made)
            {
                svc.state().nations.remove(id);
            }
            svc.markDirty();
        }
    }

    private enum Stage
    {
        FOUND,
        WAIT_FOUNDED,
        WAIT_CITIZEN,
        HOLD_SEAT,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.FOUND;
        long stageStart;
        String failure;
        Settlement town;
        Nation aiNation;
        IColony colony;
        ServerPlayer watcher;
        ICitizenData regent;
        int townLifeBefore;
        int newPerRunBefore;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] government: {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            finish();
        }

        void next(final Stage s)
        {
            stage = s;
            stageStart = level.getGameTime();
        }

        long waited()
        {
            return level.getGameTime() - stageStart;
        }

        void finish()
        {
            if (townLifeBefore > 0)
            {
                NationsConfig.TOWN_LIFE_INTERVAL.set(townLifeBefore);
                NationsConfig.NEW_CITIZENS_PER_RUN.set(newPerRunBefore);
                townLifeBefore = 0;
            }
            if (colony != null && watcher != null)
            {
                colony.getPackageManager().removeImportantColonyPlayer(watcher);
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            NationsGameTests.undrive(this);
        }

        @Override
        public void run()
        {
            try
            {
                step();
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] government step {} threw", stage, e);
                fail(e instanceof IllegalStateException ? e.getMessage() : e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            final GovernmentService gov = svc.governments();
            switch (stage)
            {
                case FOUND -> {
                    final GameRules rules = level.getGameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
                    check(NationsConfig.government() && NationsConfig.COUNCIL_JOBS.get(), "the Government module or council jobs are turned off");
                    check(!NationsConfig.COUNCIL_AUTO_FILL.get(), "councilAutoFill should be off by default");
                    forceLoad(X, Z, FORCE_CHUNKS);
                    final Content content = svc.content();
                    final int y = TerrainProbe.baseHeight(level, X, Z);
                    town = Founding.found(svc.state(), content, new SitePlanner.Site(X >> 10, Z >> 10, X, Z, 131L), level.dimension().location().toString(),
                        y, TerrainProbe.biomeTags(level, X, y, Z), NationsConfig.foundingSettings());
                    check(town != null, "no culture fits the test biome");
                    Founding.applyTemplate(town, content, SettlementTier.HAMLET);
                    town.stylePack = "Caledonia";

                    // The nation's government follows the rules and is complete.
                    final Nation nation = svc.state().nation(town.nation);
                    check(nation != null && nation.government != null && content.governments.containsKey(nation.government),
                        "the nation has no valid government: " + (nation == null ? null : nation.government));
                    check(nation.gov != null, "the nation has no government state");
                    check(nation.gov.traits.size() == 2 && nation.gov.leaderTraits.size() == 2,
                        "traits " + nation.gov.traits + ", leader traits " + nation.gov.leaderTraits);
                    check(town.climate != null && content.climates.containsKey(town.climate), "climate " + town.climate);
                    check(Governments.KINGDOM_FORM.equals(nation.nameForm) == Governments.MONARCHY.equals(nation.government),
                        "name form " + nation.nameForm + " with government " + nation.government);
                    if ("Nordic Spruce".equals(town.plannedStyle))
                    {
                        check(Governments.JARLDOM.equals(nation.government), "a Nordic Spruce capital must be a Jarldom, got " + nation.government);
                    }
                    note("nation " + nation.name + ": " + nation.government + ", form " + nation.nameForm + ", climate " + town.climate
                        + ", planned style " + town.plannedStyle + ", traits " + nation.gov.traits + ", leader traits " + nation.gov.leaderTraits
                        + ", stability " + nation.gov.stability + ", legitimacy " + nation.gov.legitimacy + ", authority " + nation.gov.authority);
                    check(gov.ensureAll() == 0, "ensureAll changed a nation that was founded with a government");
                    aiNation = nation;

                    svc.markDirty();
                    final String r = svc.materializer().forceStart(svc, town, svc.ticks());
                    note("hamlet = " + town.name + " (" + town.id + "), forceStart: " + r);
                    check("started".equals(r), "founding did not start: " + r);
                    next(Stage.WAIT_FOUNDED);
                }
                case WAIT_FOUNDED -> {
                    if (town.state != SettlementState.REAL)
                    {
                        check(waited() <= 20000, "hamlet not founded after 20000 ticks, state " + town.state + ", blocked " + town.blockedReason);
                        return;
                    }
                    colony = RealColonies.colony(town);
                    check(colony != null, "no colony");
                    final int level = GovernmentService.townHallLevel(colony);
                    check(level >= 1, "no Town Hall (level " + level + ")");
                    final IBuilding townHall = colony.getServerBuildingManager().getTownHall();
                    final List<CouncilSeatModule> seats = townHall.getModulesByType(CouncilSeatModule.class);
                    check(seats.size() == Council.SEATS.size(), "the Town Hall has " + seats.size() + " council seats, expected " + Council.SEATS.size());
                    int open = 0;
                    for (final CouncilSeatModule m : seats)
                    {
                        check(m.getModuleMax() == (Council.open(m.seat(), level) ? 1 : 0), "seat " + m.seat() + " holds " + m.getModuleMax() + " at level " + level);
                        check(m.createResolvers().isEmpty(), "seat " + m.seat() + " adds request resolvers");
                        open += m.getModuleMax();
                    }
                    check(open == 1 + Council.ministrySeats(level), open + " seats open at level " + level);
                    check(townHall.getResolvers().isEmpty(), "the Town Hall now has request resolvers");
                    note("Town Hall level " + level + ": " + seats.size() + " seats, " + open + " open");
                    townLifeBefore = NationsConfig.TOWN_LIFE_INTERVAL.get();
                    newPerRunBefore = NationsConfig.NEW_CITIZENS_PER_RUN.get();
                    NationsConfig.TOWN_LIFE_INTERVAL.set(200);
                    NationsConfig.NEW_CITIZENS_PER_RUN.set(10);
                    watcher = QuietPlayer.create(this.level, "CNGovernment" + colony.getID());
                    colony.getPackageManager().addImportantColonyPlayer(watcher);
                    next(Stage.WAIT_CITIZEN);
                }
                case WAIT_CITIZEN -> {
                    // Give MineColonies time to hire: with councilAutoFill off nobody may land on a seat by itself.
                    if (waited() < 600)
                    {
                        return;
                    }
                    ICitizenData adult = null;
                    for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                    {
                        check(!(c.getJob() instanceof JobCouncillor), c.getName() + " was hired as a councillor without being appointed");
                        if (!c.isChild() && adult == null)
                        {
                            adult = c;
                        }
                    }
                    if (adult == null)
                    {
                        check(waited() <= 12000, "no adult citizen after 12000 ticks");
                        return;
                    }
                    // Free the citizen from its job (an AI town hires everyone), then appoint it Regent.
                    if (adult.getJob() != null && adult.getJob().getWorkModule() instanceof IAssignsJob old)
                    {
                        old.removeCitizen(adult);
                    }
                    check(adult.getJob() == null, adult.getName() + " still has a job");
                    final CouncilSeatModule seat = GovernmentService.seatModule(colony, Council.LEADER);
                    check(seat != null, "no Regent seat");
                    final String said = gov.appoint(colony, Council.LEADER, adult.getId()).getString();
                    check(adult.getJob() instanceof JobCouncillor, "not appointed: " + said);
                    check(Council.LEADER.equals(((JobCouncillor) adult.getJob()).seat()), "wrong seat");
                    check(seat.getFirstCitizen() == adult, "the seat does not hold the citizen");
                    check(adult.getWorkBuilding() == colony.getServerBuildingManager().getTownHall(), "the work building is not the Town Hall");
                    final double e = GovernmentService.effectiveness(adult, Council.LEADER);
                    check(e >= 0.5 && e <= 1.5, "effectiveness " + e);
                    // A second citizen cannot share the seat; a child or an employed citizen cannot be appointed.
                    check(seat.isFull(), "the seat is not full");
                    regent = adult;
                    note("appointed " + adult.getName() + " as Regent (effectiveness " + String.format(Locale.ROOT, "%.2f", e) + "): " + said);

                    // A player nation adopts a government once, and the pages build.
                    final Nation player = new Nation();
                    player.id = "gametest_player";
                    player.kind = NationKind.PLAYER;
                    player.name = "Test Colony";
                    final List<String> eligible = gov.eligible(colony);
                    check(!eligible.isEmpty(), "no government is eligible for style " + colony.getStructurePack());
                    final NationsViewPayload choose = gov.view(colony, player, "gov");
                    check(choose.right().size() >= 2 + eligible.size(), "the choose page has " + choose.right().size() + " rows for " + eligible.size() + " types");
                    final NationsViewPayload adopted = gov.view(colony, player, "gov:adopt:" + eligible.get(0));
                    check(eligible.get(0).equals(player.government) && player.gov != null && player.gov.chosen, "not adopted: " + adopted.status().getString());
                    check(player.gov.traits.size() == 2 && player.gov.leaderTraits.isEmpty(), "player traits " + player.gov.traits + " / " + player.gov.leaderTraits);
                    gov.view(colony, player, "gov:adopt:" + eligible.get(eligible.size() - 1));
                    check(eligible.get(0).equals(player.government), "a second adoption changed the government");
                    for (final String page : List.of("gov:overview", "gov:council", "gov:traits", "gov:institutions", "gov:basis", "gov:appoint:steward",
                        "gov:policies", "gov:delegation"))
                    {
                        final NationsViewPayload v = gov.view(colony, player, page);
                        check(!v.right().isEmpty() && !v.left().isEmpty(), "page " + page + " is empty");
                    }
                    // Phase 2: a decree (Authority 60+) costs Influence and takes a slot; repeal is free; delegation cycles.
                    player.gov.authority = 70;
                    player.gov.influence = 50;
                    final String decreed = gov.view(colony, player, "gov:policy:light_taxes").status().getString();
                    check(player.gov.policies.contains("light_taxes") && player.gov.influence == 30, "not decreed: " + decreed + ", influence "
                        + player.gov.influence);
                    final String again = gov.view(colony, player, "gov:policy:light_taxes").status().getString();
                    check(player.gov.policies.size() == 1 && player.gov.influence == 30, "adopted twice: " + again);
                    gov.view(colony, player, "gov:repeal:light_taxes");
                    check(player.gov.policies.isEmpty(), "not repealed");
                    gov.view(colony, player, "gov:delegate:steward");
                    check(Delegation.DELEGATED.equals(Delegation.level(player.gov, Council.STEWARD)), "delegation did not change");
                    note("policies: " + decreed + " / " + again + "; steward now " + Delegation.level(player.gov, Council.STEWARD));
                    reform(svc, gov, player, eligible);
                    events(gov, player);
                    captives(svc, gov, player);
                    sultanate(svc, gov);
                    realCaptives(svc);
                    note("player nation adopted " + player.government + " (eligible: " + eligible + "), climate " + gov.climateOf(colony) + ", style "
                        + colony.getStructurePack());
                    next(Stage.HOLD_SEAT);
                }
                case HOLD_SEAT -> {
                    if (waited() < 300)
                    {
                        return;
                    }
                    check(regent.getJob() instanceof JobCouncillor, regent.getName() + " lost the seat within 300 ticks");
                    final String said = gov.dismiss(colony, Council.LEADER).getString();
                    check(regent.getJob() == null, "not dismissed: " + said);
                    check(GovernmentService.seatModule(colony, Council.LEADER).getFirstCitizen() == null, "the seat is still taken");
                    note("dismissed: " + said);
                    revolution(svc, gov);
                    aiEvent(gov);
                    next(Stage.DONE);
                    finish();
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        /**
         * Phase 6 (design section 21.5): the Reform page builds; a reform costs Influence and can be abandoned for half of
         * it; a decreed reform (Authority 70) runs its 10-day debate and 20-day transition and gives the new government.
         */
        private void reform(final NationsService svc, final GovernmentService gov, final Nation player, final List<String> eligible)
        {
            check(!gov.view(colony, player, "gov:reform").right().isEmpty(), "the reform page is empty");
            final List<String> others = eligible.stream().filter(g -> !g.equals(player.government)).toList();
            if (others.isEmpty())
            {
                note("reform: no other government suits style " + colony.getStructurePack() + "; only the page was checked");
                return;
            }
            final double cost = NationsConfig.GOV_REFORM_COST.get();
            final String target = others.get(0);
            player.gov.authority = 70;
            player.gov.influence = cost + 10;
            final String said = gov.view(colony, player, "gov:reform_start:" + target).status().getString();
            check(Reforms.DEBATE.equals(player.gov.reformStage) && target.equals(player.gov.reformTo), "reform not started: " + said);
            check(Math.abs(player.gov.influence - 10) < 1e-6, "the reform cost " + (cost + 10 - player.gov.influence) + ", expected " + cost);
            check(!gov.view(colony, player, "gov:reform").right().isEmpty(), "the reform page is empty while a reform runs");
            final String abandoned = gov.view(colony, player, "gov:reform_abandon").status().getString();
            check(player.gov.reformStage == null && Math.abs(player.gov.influence - (10 + cost / 2)) < 1e-6,
                "abandon: " + abandoned + ", influence " + player.gov.influence);
            final String early = gov.view(colony, player, "gov:reform_start:" + target).status().getString();
            check(player.gov.reformStage == null, "a reform started during the cooldown: " + early);
            player.gov.reformCooldown = -1;
            player.gov.influence = cost + 10;
            gov.view(colony, player, "gov:reform_start:" + target);
            final String before = player.government;
            final long day0 = svc.state().day;
            final List<String> seen = new ArrayList<>();
            for (long d = day0 + 1; d <= day0 + Reforms.DEBATE_DAYS + Reforms.TRANSITION_DAYS; d++)
            {
                for (final Reforms.Change c : Reforms.day(svc.state(), svc.content(), player, d, NationsConfig.reforms(null)))
                {
                    gov.announce(c, d);
                    seen.add(c.kind().id());
                }
            }
            check(target.equals(player.government), "after " + seen + " the government is still " + player.government);
            check(player.gov.chosen && player.gov.traits.size() == 2, "chosen " + player.gov.chosen + ", traits " + player.gov.traits);
            check(!gov.view(colony, player, "gov:overview").right().isEmpty(), "the overview is empty after the reform");
            note("reform: " + said + " / " + abandoned + " / " + early + "; " + before + " -> " + player.government + " through " + seen);
        }

        /**
         * Phase 6 part 2 (design section 22.5): a player's event waits on the Events page; AI-only answers are refused;
         * the player's answer applies and is recorded.
         */
        private void events(final GovernmentService gov, final Nation player)
        {
            player.gov.event = null;
            player.gov.mods.clear();
            final GovEvents.Fired f = gov.forceEvent(player, "holy_day");
            check(f != null && f.kind() == GovEvents.Kind.PENDING && "holy_day".equals(player.gov.event), "no pending event: " + f);
            final List<NationsViewPayload.Row> page = gov.view(colony, player, "gov:events").right();
            check(page.stream().anyMatch(r -> "gov:event_answer:feast".equals(r.action())), "the Events page offers no answer");
            check(gov.forceEvent(player, "council_feud") == null, "a second event while one is pending");
            final String said = gov.view(colony, player, "gov:event_answer:feast").status().getString();
            check(player.gov.event == null && GovEvents.effect(player.gov, "morale") == 5, "not answered: " + said + ", mods " + player.gov.mods.size());
            check(player.history.stream().anyMatch(e -> FactionEvent.GOV_EVENT.equals(e.type) && "holy_day".equals(e.a) && "feast".equals(e.b)),
                "no history entry");
            note("events: " + said);
        }

        /**
         * Phase 7 part 1 (design section 23.7): captives the player's faction holds show on the Captives page; a ransom
         * (where the government allows it) is paid by the AI faction and owed to the player; owed ransom leaves as
         * emeralds by a PAY caravan to the faction's capital colony; release sends captives home.
         */
        private void captives(final NationsService svc, final GovernmentService gov, final Nation player)
        {
            // Emerald Economy Phase 1b: money paid to a player's faction is booked against the faction in the world
            // state, so the test's player faction is registered for this stage.
            final boolean registered = svc.state().nations.putIfAbsent(player.id, player) == null;
            com.aexm.colonynations.war.Captives.add(svc.state(), player.id, aiNation.id, null, 3, svc.state().day);
            check(com.aexm.colonynations.war.Captives.held(svc.state(), player.id) == 3, "captives not added");
            final List<NationsViewPayload.Row> page = gov.view(colony, player, "gov:captives").right();
            check(page.stream().anyMatch(r -> ("gov:captive_release:" + aiNation.id).equals(r.action())), "the Captives page offers no release");
            final boolean ransom = com.aexm.colonynations.war.Captives.exits(svc.content(), player).contains(com.aexm.colonynations.war.Captives.RANSOM);
            check(ransom == page.stream().anyMatch(r -> ("gov:captive_ransom:" + aiNation.id).equals(r.action())),
                "ransom offered " + !ransom + " for " + player.government);
            String said = "-";
            if (ransom)
            {
                aiNation.treasury.put("currency", 100.0);
                // Emerald Economy Phase 1b (docs/economy/design.md 2.5): ransom paid to a player's faction becomes a
                // payout, delivered as emerald items at dawn (GovState.ransomDue is only read for older saves).
                final double before = com.aexm.colonynations.economy.treasury.MoneyLedger.record(svc.state()).payouts.getOrDefault(player.id, 0.0);
                said = gov.view(colony, player, "gov:captive_ransom:" + aiNation.id).status().getString();
                check(com.aexm.colonynations.war.Captives.held(svc.state(), player.id) == 0, "not ransomed: " + said);
                final double ransomed = svc.state().economy.payouts.getOrDefault(player.id, 0.0) - before;
                check(Math.abs(ransomed - 3 * com.aexm.colonynations.war.Captives.RANSOM_PRICE) < 1e-6, "ransom owed " + ransomed);
                check(player.gov.ransomDue == 0, "ransom also owed the old way: " + player.gov.ransomDue);
                com.aexm.colonynations.war.Captives.add(svc.state(), player.id, aiNation.id, null, 2, svc.state().day);
            }
            final String released = gov.view(colony, player, "gov:captive_release:" + aiNation.id).status().getString();
            check(com.aexm.colonynations.war.Captives.held(svc.state(), player.id) == 0, "not released: " + released);
            check(player.history.stream().anyMatch(e -> FactionEvent.CAPTIVES.equals(e.type)), "no history entry");

            // Delivery: a player faction with an owner and a capital colony (here borrowing the AI town's colony id) gets a PAY caravan.
            final Nation owed = new Nation();
            owed.id = "gametest_ransom";
            owed.kind = NationKind.PLAYER;
            owed.name = "Ransom Test";
            owed.ownerUuid = java.util.UUID.randomUUID().toString();
            owed.capital = aiNation.capital;
            owed.gov = new com.aexm.colonynations.government.GovState();
            owed.gov.ransomDue = 24.5;
            svc.state().nations.put(owed.id, owed);
            try
            {
                gov.deliverRansoms(svc.state().day);
                final List<com.aexm.colonynations.trade.Caravan> pay = svc.state().caravans.stream()
                    .filter(x -> x.kind == com.aexm.colonynations.trade.Caravan.Kind.PAY && owed.id.equals(x.playerNation)).toList();
                check(pay.size() == 1 && pay.get(0).cargo.stream().anyMatch(k -> "currency".equals(k.good) && k.count == 24),
                    "no ransom caravan: " + pay.size());
                check(Math.abs(owed.gov.ransomDue - 0.5) < 1e-6, "still owed " + owed.gov.ransomDue);
                svc.state().caravans.removeAll(pay);
            }
            finally
            {
                svc.state().nations.remove(owed.id);
            }
            if (registered)
            {
                svc.state().nations.remove(player.id);
            }
            note("captives (" + player.government + "): " + said + " / " + released + "; ransom delivery by PAY caravan");
        }

        /**
         * Phase 7 part 2 (design section 24): a new AI Sultanate founds its Janissary corps on its first day (no towns, no
         * jizya, no money: the corps goes unpaid), and news of its corps reaches a player faction that knows it.
         */
        private void sultanate(final NationsService svc, final GovernmentService gov)
        {
            final Nation s = new Nation();
            s.id = "gametest_sultanate";
            s.kind = NationKind.AI;
            s.name = "Sultanate Test";
            s.government = "sultanate";
            s.gov = new com.aexm.colonynations.government.GovState();
            final Nation watcher = new Nation();
            watcher.id = "gametest_watcher";
            watcher.kind = NationKind.PLAYER;
            watcher.name = "Watcher Test";
            watcher.ownerUuid = java.util.UUID.randomUUID().toString();
            s.knownBy.add(watcher.ownerUuid);
            svc.state().nations.put(s.id, s);
            svc.state().nations.put(watcher.id, watcher);
            try
            {
                final long day = svc.state().day;
                com.aexm.colonynations.government.Sultanate.day(svc.state(), svc.content(), s, day);
                check(s.gov.janissaries == com.aexm.colonynations.government.Sultanate.STARTING_MIN, "corps " + s.gov.janissaries);
                check(Math.abs(s.gov.janissaryLoyalty - (com.aexm.colonynations.government.Sultanate.START_LOYALTY
                    - com.aexm.colonynations.government.Sultanate.LOYALTY_UNPAID)) < 1e-6, "loyalty " + s.gov.janissaryLoyalty);
                gov.announce(new com.aexm.colonynations.government.Sultanate.News(com.aexm.colonynations.government.Sultanate.Kind.REVOLT, s.id, 2, 0),
                    day);
                final List<com.aexm.colonynations.diplomacy.LedgerEntry> ledger = svc.state().ledgers.get(watcher.id);
                check(ledger != null && ledger.stream().anyMatch(e -> "colonynations.news.sultanate.revolt".equals(e.key)), "no revolt news in the ledger");
                note("sultanate: corps " + s.gov.janissaries + ", Loyalty " + s.gov.janissaryLoyalty + ", revolt news in the watcher's ledger");
            }
            finally
            {
                svc.state().nations.remove(s.id);
                svc.state().nations.remove(watcher.id);
                svc.state().ledgers.remove(s.id);
                svc.state().ledgers.remove(watcher.id);
            }
        }

        /**
         * Phase 7 part 3 (design section 25): the hamlet's faction holds 2 captives of a test faction. The keeper brings them
         * into its capital as adult captive citizens with no partner and no job the government does not document; the
         * romance veto Colony Relations reads names them and nobody else; when they are released, they leave the colony.
         */
        private void realCaptives(final NationsService svc)
        {
            final com.aexm.colonynations.persist.WorldState state = svc.state();
            check(town.id.equals(aiNation.capital), "the hamlet is not its faction's capital: " + aiNation.capital);
            final Nation home = new Nation();
            home.id = "gametest_captive_home";
            home.kind = NationKind.AI;
            home.name = "Captive Home Test";
            state.nations.put(home.id, home);
            com.aexm.colonynations.core.CaptiveKeeper.wantedOverride = 2;
            try
            {
                com.aexm.colonynations.war.Captives.add(state, aiNation.id, home.id, null, 2, state.day);
                final int before = colony.getCitizenManager().getCurrentCitizenCount();
                com.aexm.colonynations.core.CaptiveKeeper.runSafely(svc, town);
                final List<com.aexm.colonynations.war.CaptiveMark> marks = com.aexm.colonynations.war.CaptiveCitizens.in(state, town.id);
                check(marks.size() == 2, marks.size() + " captive citizens, expected 2");
                check(colony.getCitizenManager().getCurrentCitizenCount() == before + 2, "citizens " + before + " -> "
                    + colony.getCitizenManager().getCurrentCitizenCount());
                final List<String> jobs = com.aexm.colonynations.war.CaptiveCitizens.jobs(svc.content(), aiNation);
                for (final com.aexm.colonynations.war.CaptiveMark m : marks)
                {
                    final ICitizenData c = colony.getCitizenManager().getCivilian(m.citizen);
                    check(c != null && m.uuid.equals(c.getUUID().toString()), "captive citizen " + m.citizen + " is missing");
                    check(!c.isChild(), c.getName() + " is a child with captive status");
                    check(c.getPartner() == null, c.getName() + " has a partner");
                    check(c.getJob() == null || com.aexm.colonynations.war.CaptiveCitizens.jobAllowed(jobs,
                        c.getJob().getJobRegistryEntry().getKey().getPath(), c.getJob().isGuard()), c.getName() + " holds " + c.getJob());
                    check(com.aexm.colonynations.integration.RelationsLink.unfree(colony, c.getId()), "the romance veto does not name " + c.getName());
                }
                for (final ICitizenData c : colony.getCitizenManager().getCitizens())
                {
                    if (marks.stream().noneMatch(m -> m.citizen == c.getId()))
                    {
                        check(!com.aexm.colonynations.integration.RelationsLink.unfree(colony, c.getId()), "the romance veto names free " + c.getName());
                    }
                }
                // A second check changes nothing; then they are released and leave.
                com.aexm.colonynations.core.CaptiveKeeper.runSafely(svc, town);
                check(com.aexm.colonynations.war.CaptiveCitizens.count(state, town.id) == 2, "a second check changed the captives");
                com.aexm.colonynations.war.Captives.release(state, aiNation, home.id, state.day);
                com.aexm.colonynations.core.CaptiveKeeper.runSafely(svc, town);
                check(com.aexm.colonynations.war.CaptiveCitizens.count(state, town.id) == 0, "captive marks left after release");
                check(colony.getCitizenManager().getCurrentCitizenCount() == before, "after release " + colony.getCitizenManager().getCurrentCitizenCount()
                    + " citizens, expected " + before);
                note("real captives: 2 arrived in " + town.name + " (jobs allowed " + jobs + "), named by the romance veto, left on release");
            }
            finally
            {
                com.aexm.colonynations.core.CaptiveKeeper.wantedOverride = -1;
                state.captives.removeIf(g -> home.id.equals(g.home));
                state.captiveCitizens.removeIf(m -> home.id.equals(m.home));
                state.nations.remove(home.id);
                state.ledgers.remove(home.id);
            }
        }

        /** Phase 6 part 2: an AI faction's ruler answers an event at once. */
        private void aiEvent(final GovernmentService gov)
        {
            final double before = aiNation.gov.legitimacy;
            final GovEvents.Fired f = gov.forceEvent(aiNation, "corruption_scandal");
            check(f != null && f.kind() == GovEvents.Kind.CHOSEN && f.choice() != null, "the AI did not answer: " + f);
            check("corruption_scandal".equals(aiNation.gov.lastEvent) && aiNation.gov.event == null, "last event " + aiNation.gov.lastEvent);
            note("AI event: corruption_scandal -> " + f.choice() + ", Legitimacy " + before + " -> " + aiNation.gov.legitimacy);
        }

        /**
         * Phase 6 (design section 21.3): the AI town's faction rises and wins (admin command path): a new ruler, the
         * revolution's stats, disorder in its towns, the name-form and style pairings still hold.
         */
        private void revolution(final NationsService svc, final GovernmentService gov)
        {
            final String before = aiNation.government;
            final String leader = aiNation.leaderName;
            final List<Reforms.Change> changes = gov.forceRevolution(aiNation);
            check(changes.size() == 1, "changes " + changes.stream().map(c -> c.kind().id()).toList());
            final Reforms.Change c = changes.get(0);
            check(c.kind() == Reforms.Kind.REVOLUTION || c.kind() == Reforms.Kind.COUP, "kind " + c.kind());
            check(c.succession() != null && aiNation.leaderName != null && !aiNation.leaderName.equals(leader),
                "ruler " + leader + " -> " + aiNation.leaderName);
            final Settlement cap = svc.state().settlement(aiNation.capital);
            check(cap == null || aiNation.leaderName.equals(cap.leaderName), "the capital still names " + (cap == null ? null : cap.leaderName));
            check(aiNation.gov.stability == Reforms.REVOLUTION_STABILITY && aiNation.gov.legitimacy == Reforms.REVOLUTION_LEGITIMACY,
                "stats " + aiNation.gov.stability + " / " + aiNation.gov.legitimacy);
            check(Reforms.output(aiNation.gov, svc.state().day) == Reforms.DISORDER_OUTPUT, "no disorder");
            check((c.kind() == Reforms.Kind.COUP) == before.equals(aiNation.government), c.kind() + ": " + before + " -> " + aiNation.government);
            check(Governments.KINGDOM_FORM.equals(aiNation.nameForm) == Governments.MONARCHY.equals(aiNation.government),
                "name form " + aiNation.nameForm + " with government " + aiNation.government);
            final String style = cap == null ? null : cap.stylePack != null ? cap.stylePack : cap.plannedStyle;
            if ("Nordic Spruce".equals(style))
            {
                check(Governments.JARLDOM.equals(aiNation.government), "a Nordic Spruce capital must stay a Jarldom");
            }
            note("revolution: " + c.kind().id() + ", " + before + " -> " + aiNation.government + ", ruler " + leader + " -> " + aiNation.leaderName
                + ", form " + aiNation.nameForm);
        }

        private void forceLoad(final int x, final int z, final int radius)
        {
            final int cx = x >> 4;
            final int cz = z >> 4;
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
        }
    }

    /** Government state of a founded nation, council seats in a real Town Hall, appointment and adoption. */
    @GameTest(template = "empty", timeoutTicks = 60000, batch = "colonynations_government")
    public static void governmentAndCouncilInARealTown(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(60000);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
        });
    }
}
