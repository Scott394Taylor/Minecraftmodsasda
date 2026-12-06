package com.aexm.colonyrelations.gametest;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.ModItems;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.RomanceGate;
import com.aexm.colonyrelations.core.SocialService;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.life.RomanceRules;
import com.aexm.colonyrelations.core.romance.Dates;
import com.aexm.colonyrelations.core.romance.Journal;
import com.aexm.colonyrelations.core.romance.PlayerMarriage;
import com.aexm.colonyrelations.core.romance.PlayerRomance;
import com.aexm.colonyrelations.events.EventService;
import com.aexm.colonyrelations.network.DialogueRequestPayload;
import com.aexm.colonyrelations.network.JournalPayload;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.configuration.ServerConfiguration;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * Phase 3 exit criterion, "full player courtship to marriage playable end to end", checked on a real MineColonies
 * colony on the test server (the template is a single air block; the colony is built far away from it).
 * <p>
 * A {@link QuietPlayer} founds the colony (so it is the owner and keeps it ACTIVE) and courts one of the citizens
 * through the same server entry point the dialogue window uses ({@link PlayerRomance#handle}):
 * <ol>
 *   <li>Day 1: open the window and its pages, flirt, ask for a date, pick the spot and two topics (the date completes),
 *       ask to court. The three daily social actions are then spent, so the proposal is locked.</li>
 *   <li>Day 2: propose with a Wedding Ring in hand. The ring is used up and the wedding is set for the next day.</li>
 *   <li>The colony clock runs on until the wedding: both records are Married, and the Journal lists the spouse.</li>
 *   <li>Flirting with someone else beside the spouse costs Trust, adds Tension and raises the personal Jealousy event.</li>
 *   <li>Six days with no social action toward the spouse: Romance falls and the personal Neglect event is raised.</li>
 * </ol>
 * The dice behind flirts, dates, courting and proposals always come up "yes" ({@link PlayerRomance#useRandom}); the
 * chances themselves are covered by RomanceRulesTest. Stats are set directly where the test is not about earning them.
 * Driven from a server tick listener; lines starting with {@code [colonyrelations-test]} in the log tell each step.
 */
@GameTestHolder(ColonyRelations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerRomanceGameTests
{
    private static final int CX = 4000;
    private static final int CZ = -4000;
    private static final int CLAIM_CHUNKS = 5;
    private static final int FORCE_CHUNKS = CLAIM_CHUNKS + 1;
    private static final int CITIZENS = 4;
    private static final int STAGE_TIMEOUT = 6000;

    private static final List<Runnable> DRIVERS = new ArrayList<>();
    private static boolean listening;

    private PlayerRomanceGameTests()
    {
    }

    private static void drive(final Runnable r)
    {
        if (!listening)
        {
            listening = true;
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
                for (final Runnable d : List.copyOf(DRIVERS))
                {
                    d.run();
                }
            });
        }
        DRIVERS.add(r);
    }

    /** Dice that always roll 0: every "chance" check passes. */
    private static final class Lucky extends Random
    {
        @Override
        public float nextFloat()
        {
            return 0f;
        }

        @Override
        public double nextDouble()
        {
            return 0d;
        }
    }

    private enum Stage
    {
        SETUP,
        SPAWN,
        DAY_ONE,
        WAIT_DAY_TWO,
        PROPOSE,
        WAIT_WEDDING,
        MARRIED,
        WAIT_NEGLECT,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        Stage stage = Stage.SETUP;
        long stageStart;
        String failure;
        IColony colony;
        ServerPlayer suitor;
        RelationsService svc;
        final List<ICitizenData> citizens = new ArrayList<>();
        ICitizenData beloved;
        ICitizenData other;
        long dayOne;
        long weddingDay;
        float romanceAtWedding;
        RomanceGate.Pool poolBefore;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyRelations.LOGGER.info("[colonyrelations-test] {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            finish();
        }

        void finish()
        {
            DRIVERS.remove(this);
            PlayerRomance.useRandom(new Random());
            if (poolBefore != null)
            {
                RelationsConfig.PLAYER_ROMANCE_POOL.set(poolBefore);
            }
        }

        void next(final Stage s)
        {
            stage = s;
            stageStart = level.getGameTime();
            note("stage " + s.name().toLowerCase(Locale.ROOT) + " at tick " + stageStart + (svc == null ? "" : ", colony day " + svc.today()));
        }

        long waited()
        {
            return level.getGameTime() - stageStart;
        }

        void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
            note("ok: " + what);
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
                ColonyRelations.LOGGER.error("[colonyrelations-test] step {} threw", stage, e);
                fail(e.toString());
            }
        }

        private void step()
        {
            if (stage != Stage.SETUP && stage != Stage.DONE && stage != Stage.FAILED && waited() > STAGE_TIMEOUT)
            {
                fail("timed out after " + STAGE_TIMEOUT + " ticks");
                return;
            }
            switch (stage)
            {
                case SETUP -> setup();
                case SPAWN -> spawn();
                case DAY_ONE -> dayOne();
                case WAIT_DAY_TWO -> {
                    if (svc.today() > dayOne)
                    {
                        next(Stage.PROPOSE);
                    }
                }
                case PROPOSE -> propose();
                case WAIT_WEDDING -> {
                    if (svc.state(c(beloved), p()) == RomanticState.MARRIED)
                    {
                        next(Stage.MARRIED);
                    }
                }
                case MARRIED -> married();
                case WAIT_NEGLECT -> {
                    if (hasPending(ColonyRelations.MOD_ID + ":neglect"))
                    {
                        neglected();
                    }
                }
                default -> {
                }
            }
        }

        // ---- setup ---------------------------------------------------------------------------------------------------

        private void setup()
        {
            final GameRules rules = level.getGameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
            final ServerConfiguration cfg = IMinecoloniesAPI.getInstance().getConfig().getServer();
            cfg.initialColonySize.set(CLAIM_CHUNKS);
            cfg.enableColonyRaids.set(false);
            // Any adult may be courted in this test (the shipped default is ADULT_FEMALE; gender is random).
            poolBefore = RelationsConfig.PLAYER_ROMANCE_POOL.get();
            RelationsConfig.PLAYER_ROMANCE_POOL.set(RomanceGate.Pool.ADULT_ANY);
            PlayerRomance.useRandom(new Lucky());

            for (int dx = -FORCE_CHUNKS; dx <= FORCE_CHUNKS; dx++)
            {
                for (int dz = -FORCE_CHUNKS; dz <= FORCE_CHUNKS; dz++)
                {
                    level.setChunkForced((CX >> 4) + dx, (CZ >> 4) + dz, true);
                    level.getChunk((CX >> 4) + dx, (CZ >> 4) + dz);
                }
            }
            final BlockPos centre = surface(CX, CZ);
            suitor = QuietPlayer.create(level, "Suitor");
            suitor.setPos(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5);
            colony = IColonyManager.getInstance().createColony(level, centre, suitor, "CR Romance", "Colonial");
            if (colony == null)
            {
                fail("createColony returned null");
                return;
            }
            svc = RelationsService.of(colony);
            note("colony " + colony.getID() + " at " + centre);
            for (int i = 0; i < CITIZENS; i++)
            {
                final ICitizenData d = colony.getCitizenManager().createAndRegisterCivilianData();
                colony.getCitizenManager().spawnOrCreateCivilian(d, level, List.of(centre.offset(i - CITIZENS / 2, 0, 2)), true);
                citizens.add(d);
            }
            next(Stage.SPAWN);
        }

        private BlockPos surface(final int x, final int z)
        {
            return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        }

        private void spawn()
        {
            for (final ICitizenData d : citizens)
            {
                if (d.getEntity().isEmpty())
                {
                    return;
                }
            }
            if (!colony.isActive() || svc.today() < 0)
            {
                return;
            }
            // Wait for the colony clock to start (LifePaths' first pass in an ACTIVE colony).
            if (svc.book().mark("init", 0) == 0)
            {
                return;
            }
            beloved = citizens.get(0);
            other = citizens.get(1);
            note("beloved " + beloved.getName() + " (" + beloved.getId() + "), other " + other.getName() + " (" + other.getId() + ")");
            next(Stage.DAY_ONE);
        }

        // ---- the courtship ---------------------------------------------------------------------------------------------

        private PartyRef c(final ICitizenData d)
        {
            return PartyRef.citizen(colony.getID(), d.getId());
        }

        private PartyRef p()
        {
            return PartyRef.player(suitor.getUUID());
        }

        private float stat(final ICitizenData d, final Stat stat)
        {
            return svc.get(c(d), p()).get(stat);
        }

        private void set(final ICitizenData d, final Stat stat, final float value)
        {
            svc.setStat(c(d), p(), stat, value, Reason.of("colonyrelations:command"));
        }

        /** The citizen comes to the suitor, as if they had walked up to talk. */
        private void beside(final ICitizenData d)
        {
            final Optional<AbstractEntityCitizen> e = d.getEntity();
            if (e.isEmpty())
            {
                throw new IllegalStateException(d.getName() + " has no entity");
            }
            e.get().teleportTo(suitor.getX() + 1.5, suitor.getY(), suitor.getZ());
        }

        private void say(final ICitizenData d, final String response)
        {
            PlayerRomance.handle(suitor, new DialogueRequestPayload(-1, colony.getID(), colony.getDimension().location(), d.getId(), response));
        }

        private void dayOne()
        {
            dayOne = svc.today();
            check(PlayerRomance.romanceShown(suitor, svc, beloved), "romance is open with " + beloved.getName());
            set(beloved, Stat.FAMILIARITY, 40f);
            set(beloved, Stat.AFFINITY, 40f);
            set(beloved, Stat.TRUST, 50f);
            check(svc.tier(c(beloved), p()).atLeast(Tier.FRIEND), "they see the suitor as a Friend (" + svc.tier(c(beloved), p()) + ")");
            beside(beloved);

            say(beloved, "");
            say(beloved, "page:more");
            say(beloved, "page:romance");

            final float before = stat(beloved, Stat.ROMANCE);
            say(beloved, "flirt");
            check(stat(beloved, Stat.ROMANCE) > before, "a flirt raised Romance " + before + " -> " + stat(beloved, Stat.ROMANCE));
            check(SocialService.actionsLeft(svc, beloved, suitor) == 2, "the flirt used one social action");

            set(beloved, Stat.ROMANCE, 30f);
            check(svc.state(c(beloved), p()) == RomanticState.INTERESTED, "Romance 30 makes them Interested");
            say(beloved, "date");
            final Dates.Session date = Dates.with(suitor.getUUID(), svc, beloved.getId());
            check(date != null, "they said yes to a date");
            final List<Dates.Place> places = Dates.places(svc, beloved);
            check(!places.isEmpty(), "the colony offers a date spot: " + places.get(0).id());
            say(beloved, "loc:" + places.get(0).id());
            check(date.placed(), "the date has a spot");
            beside(beloved);
            final float beforeTopics = stat(beloved, Stat.ROMANCE);
            final float trustBefore = stat(beloved, Stat.TRUST);
            for (int i = 0; i < 2; i++)
            {
                say(beloved, "topic:" + date.offered().get(i));
            }
            check(date.talkedEnough(), "two topics picked");
            check(stat(beloved, Stat.ROMANCE) > beforeTopics, "the topics raised Romance " + beforeTopics + " -> " + stat(beloved, Stat.ROMANCE));
            check(stat(beloved, Stat.TRUST) > trustBefore, "the finished date raised Trust " + trustBefore + " -> " + stat(beloved, Stat.TRUST));
            check(svc.book().mark(Dates.datedKey(suitor.getUUID(), beloved.getId()), -1) == svc.today(), "the date counts as seen through today");
            check(svc.get(c(beloved), p()).memories().stream().anyMatch(m -> m.eventId().equals("colonyrelations:first_date")), "a first-date memory");
            say(beloved, "end_date");
            check(Dates.with(suitor.getUUID(), svc, beloved.getId()) == null, "the date ended");

            set(beloved, Stat.ROMANCE, 45f);
            say(beloved, "court");
            check(svc.state(c(beloved), p()) == RomanticState.COURTING && svc.state(p(), c(beloved)) == RomanticState.COURTING,
                "they are courting (both records)");
            check(SocialService.actionsLeft(svc, beloved, suitor) == 0, "flirt, date and court used the day's three actions");
            set(beloved, Stat.ROMANCE, 80f);
            set(beloved, Stat.TRUST, 70f);
            suitor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.WEDDING_RING.get()));
            check(PlayerRomance.romanceLock(suitor, svc, beloved, RomanceRules.Step.PROPOSE) != null || SocialService.actionsLeft(svc, beloved, suitor) == 0,
                "no proposal today: no actions left");
            say(beloved, "propose");
            check(svc.state(c(beloved), p()) == RomanticState.COURTING, "a proposal without actions left does nothing");

            LifePaths.skip(svc, 24);
            next(Stage.WAIT_DAY_TWO);
        }

        private void propose()
        {
            beside(beloved);
            set(beloved, Stat.ROMANCE, 80f);
            set(beloved, Stat.TRUST, 70f);
            check(SocialService.actionsLeft(svc, beloved, suitor) == 3, "a new day, three actions again");
            suitor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.WEDDING_RING.get()));
            say(beloved, "propose");
            check(svc.state(c(beloved), p()) == RomanticState.ENGAGED && svc.state(p(), c(beloved)) == RomanticState.ENGAGED, "engaged");
            check(suitor.getMainHandItem().isEmpty(), "the ring was given");
            check(svc.book().scheduled().stream().anyMatch(s -> PlayerMarriage.WEDDING.equals(s.kind())), "the wedding is scheduled");
            LifePaths.skip(svc, 48);
            next(Stage.WAIT_WEDDING);
        }

        // ---- married life ----------------------------------------------------------------------------------------------

        private void married()
        {
            weddingDay = svc.today();
            check(svc.state(p(), c(beloved)) == RomanticState.MARRIED, "married (both records)");
            check(svc.get(c(beloved), p()).memories().stream().anyMatch(m -> m.eventId().equals("colonyrelations:wedding")), "a wedding memory");
            check(PlayerMarriage.spouses(svc).getOrDefault(suitor.getUUID(), -1) == beloved.getId(), "the colony knows the suitor's spouse");

            final List<JournalPayload.Entry> journal = Journal.build(suitor);
            check(journal.stream().anyMatch(e -> e.name().getString().equals(beloved.getName()) && e.romance() >= 0),
                "the Journal lists the spouse with Romance (" + journal.size() + " entries)");

            // Jealousy: flirt with someone else right beside the spouse.
            set(other, Stat.FAMILIARITY, 40f);
            set(other, Stat.AFFINITY, 40f);
            set(other, Stat.TRUST, 50f);
            beside(other);
            beside(beloved);
            final float trust = stat(beloved, Stat.TRUST);
            final float tension = stat(beloved, Stat.TENSION);
            say(other, "flirt");
            check(stat(beloved, Stat.TRUST) <= trust - 9f, "the spouse's Trust fell " + trust + " -> " + stat(beloved, Stat.TRUST));
            check(stat(beloved, Stat.TENSION) > tension, "the spouse's Tension rose " + tension + " -> " + stat(beloved, Stat.TENSION));
            check(hasPending(ColonyRelations.MOD_ID + ":jealousy"), "a Jealousy event waits for the suitor");

            romanceAtWedding = stat(beloved, Stat.ROMANCE);
            LifePaths.skip(svc, 24 * 7);
            next(Stage.WAIT_NEGLECT);
        }

        private void neglected()
        {
            check(svc.today() - weddingDay >= RelationsConfig.lifeTuning().neglectDays, "neglect only after " + RelationsConfig.lifeTuning().neglectDays + " days");
            check(stat(beloved, Stat.ROMANCE) < romanceAtWedding, "Romance fell while neglected " + romanceAtWedding + " -> " + stat(beloved, Stat.ROMANCE));
            note("PASSED: courtship to marriage end to end, jealousy and neglect");
            next(Stage.DONE);
            finish();
        }

        private boolean hasPending(final String eventId)
        {
            for (final ColonyBook.Pending pending : svc.book().pending())
            {
                if (pending.event().equals(eventId) && suitor.getUUID().equals(EventService.owner(pending)))
                {
                    return true;
                }
            }
            return false;
        }
    }

    /** Phase 3 exit criterion: a player courts a citizen from Friend to Married through the dialogue's server side. */
    @GameTest(template = "empty", timeoutTicks = 30000, batch = "colonyrelations_romance")
    public static void courtshipToMarriage(final GameTestHelper helper)
    {
        final Scenario s = new Scenario(helper.getLevel());
        drive(s);
        helper.succeedWhen(() -> {
            if (s.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(s.failure);
            }
            if (s.stage != Stage.DONE)
            {
                throw new GameTestAssertException("still at " + s.stage);
            }
        });
    }
}
