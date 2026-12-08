package com.aexm.colonyrelations.gametest;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.Kin;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.Reputation;
import com.aexm.colonyrelations.core.RomanceGate;
import com.aexm.colonyrelations.core.SocialViews;
import com.aexm.colonyrelations.integration.LedgerLinks;
import com.aexm.colonyrelations.integration.LedgerPages;
import com.aexm.colonyrelations.core.life.Family;
import com.aexm.colonyrelations.core.life.LifeEngine;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.romance.PlayerRomance;
import com.aexm.colonyrelations.events.EventDef;
import com.aexm.colonyrelations.events.EventLoader;
import com.aexm.colonyrelations.events.EventService;
import com.aexm.colonyrelations.events.Effects;
import com.aexm.colonyrelations.network.FamilyTreePayload;
import com.aexm.colonyrelations.network.SocialViewPayload;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.configuration.ServerConfiguration;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * Phase 4 exit criterion, "every event triggerable by a debug command and resolvable", checked on a real MineColonies
 * colony on the test server. Every one of the 16 shipped events is raised through the debug command's own path
 * ({@link EventService#fireByHand}) and every one of its choices is answered through the event window's own path
 * ({@link EventService#choose}); a choice whose requirement this bare colony cannot meet (it has no warehouse and no
 * Residence) must stay locked, and exactly those five may. No effect may fail ({@link Effects#failures()}).
 * <p>
 * Along the way it checks what Phase 4 changed: a citizen wedding stays a marriage (finding F1: MineColonies' own
 * isRelatedTo counts the partner); the Love Triangle's winner courts and the loser becomes a Rival; a broken engagement
 * leaves both "mending"; Reputation points; adoption links; the family tree and the Social page; an unanswered event
 * falls back to its default. The dice behind "chance" effects always come up "yes" ({@link Effects#useRandom}).
 * Driven from a server tick listener; lines starting with {@code [colonyrelations-test]} in the log tell each step.
 */
@GameTestHolder(ColonyRelations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EventsGameTests
{
    private static final int CX = -4000;
    private static final int CZ = 4000;
    private static final int CLAIM_CHUNKS = 5;
    private static final int FORCE_CHUNKS = CLAIM_CHUNKS + 1;
    private static final int ADULTS = 20;
    private static final int CHILDREN = 2;
    private static final int STAGE_TIMEOUT = 6000;
    /** Choices this colony cannot unlock: items in a warehouse (feast, cake, emeralds) or a free bed in a Residence. */
    private static final Set<String> EXPECTED_LOCKED = Set.of("wedding_blessing.grand_feast", "new_arrival.celebration",
        "household_arrival.celebration", "broken_engagement.compensate", "adoption_request.approve");

    private static final List<Runnable> DRIVERS = new ArrayList<>();
    private static boolean listening;

    private EventsGameTests()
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

    /** Dice that always roll 0: every "chance" passes, every coin toss goes to the first candidate. */
    private static final class Lucky extends Random
    {
        @Override
        public double nextDouble()
        {
            return 0d;
        }

        @Override
        public float nextFloat()
        {
            return 0f;
        }
    }

    private enum Stage
    {
        SETUP,
        SPAWN,
        RUN,
        WAIT_WEDDING,
        WAIT_DAYS,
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
        ServerPlayer leader;
        RelationsService svc;
        final List<ICitizenData> adults = new ArrayList<>();
        final List<ICitizenData> children = new ArrayList<>();
        RomanceGate.Pool poolBefore;
        int failuresBefore;
        long runDay;
        long marriedDay = -1;
        int unanswered = -1;
        final Set<String> resolved = new TreeSet<>();
        final Set<String> locked = new TreeSet<>();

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
            Effects.useRandom(new Random());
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
                if (stage != Stage.SETUP && stage != Stage.DONE && stage != Stage.FAILED && level.getGameTime() - stageStart > STAGE_TIMEOUT)
                {
                    fail("timed out after " + STAGE_TIMEOUT + " ticks");
                    return;
                }
                switch (stage)
                {
                    case SETUP -> setup();
                    case SPAWN -> spawn();
                    case RUN -> runAll();
                    case WAIT_WEDDING -> waitWedding();
                    case WAIT_DAYS -> {
                        if (svc.today() >= marriedDay + 6)
                        {
                            afterDays();
                        }
                    }
                    default -> {
                    }
                }
            }
            catch (final RuntimeException e)
            {
                ColonyRelations.LOGGER.error("[colonyrelations-test] step {} threw", stage, e);
                fail(e.toString());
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
            poolBefore = RelationsConfig.PLAYER_ROMANCE_POOL.get();
            RelationsConfig.PLAYER_ROMANCE_POOL.set(RomanceGate.Pool.ADULT_ANY);
            // Response windows count colony hours whoever is online (single player, D48), so an unanswered event
            // runs out here although the leader is never in the player list.
            Effects.useRandom(new Lucky());
            failuresBefore = Effects.failures();

            for (int dx = -FORCE_CHUNKS; dx <= FORCE_CHUNKS; dx++)
            {
                for (int dz = -FORCE_CHUNKS; dz <= FORCE_CHUNKS; dz++)
                {
                    level.setChunkForced((CX >> 4) + dx, (CZ >> 4) + dz, true);
                    level.getChunk((CX >> 4) + dx, (CZ >> 4) + dz);
                }
            }
            final BlockPos centre = new BlockPos(CX, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, CX, CZ), CZ);
            leader = QuietPlayer.create(level, "Leader");
            leader.setPos(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5);
            colony = IColonyManager.getInstance().createColony(level, centre, leader, "CR Events", "Colonial");
            if (colony == null)
            {
                fail("createColony returned null");
                return;
            }
            svc = RelationsService.of(colony);
            note("colony " + colony.getID() + " at " + centre);
            for (int i = 0; i < ADULTS + CHILDREN; i++)
            {
                final ICitizenData d = colony.getCitizenManager().createAndRegisterCivilianData();
                // Even = woman, odd = man, so every pair below is allowed by the default pairing rule.
                d.setGenderAndGenerateName(i % 2 == 0);
                if (i >= ADULTS)
                {
                    d.setIsChild(true);
                    children.add(d);
                }
                else
                {
                    adults.add(d);
                }
                colony.getCitizenManager().spawnOrCreateCivilian(d, level, List.of(centre.offset(i % 6 - 3, 0, 2 + i / 6)), true);
            }
            next(Stage.SPAWN);
        }

        private void spawn()
        {
            for (final ICitizenData d : adults)
            {
                if (d.getEntity().isEmpty())
                {
                    return;
                }
            }
            if (!colony.isActive() || svc.today() < 0 || svc.book().mark("init", 0) == 0)
            {
                return;
            }
            // Plain traits for everyone (no Gentle owner, so -40 Affinity with 30 Respect is a Rival).
            for (final ICitizenData d : adults)
            {
                svc.book().setTraits(d.getId(), List.of(Trait.PRACTICAL, Trait.LOYAL));
            }
            next(Stage.RUN);
        }

        // ---- helpers -------------------------------------------------------------------------------------------------

        private int id(final int adult)
        {
            return adults.get(adult).getId();
        }

        private PartyRef c(final int citizenId)
        {
            return PartyRef.citizen(colony.getID(), citizenId);
        }

        private PartyRef me()
        {
            return PartyRef.player(leader.getUUID());
        }

        private void force(final PartyRef from, final PartyRef to, final Stat stat, final float value)
        {
            svc.setStat(from, to, stat, value, Reason.of("colonyrelations:command"));
        }

        private void bond(final int a, final int b, final RomanticState state)
        {
            LifePaths.setState(svc, a, b, RomanticState.NONE, svc.today());
            if (state != RomanticState.NONE)
            {
                check(LifePaths.setState(svc, a, b, state, svc.today()), "set " + a + "/" + b + " " + state.id());
            }
        }

        private ColonyBook.Pending pending(final int uid)
        {
            for (final ColonyBook.Pending p : svc.book().pending())
            {
                if (p.uid() == uid)
                {
                    return p;
                }
            }
            return null;
        }

        /**
         * Raises {@code event} the way {@code /colonyrelations debug fire} does and answers {@code choice} the way the
         * event window does. Returns true if it was resolved, false if the choice stayed locked.
         */
        private boolean answer(final String event, final String choice, final int a, final int b, final int c, final Runnable before)
        {
            before.run();
            final String id = ColonyRelations.MOD_ID + ":" + event;
            final int uid = EventService.fireByHand(svc, id, a, b, c, leader.getUUID());
            check(uid > 0, "raised " + event + " by hand (#" + uid + ")");
            final int failures = Effects.failures();
            EventService.choose(leader, colony.getID(), colony.getDimension().location(), uid, choice);
            check(Effects.failures() == failures, event + "." + choice + ": no effect failed");
            final boolean done = pending(uid) == null;
            (done ? resolved : locked).add(event + "." + choice);
            if (!done)
            {
                // Leave nothing waiting that a later step could trip over.
                svc.book().pending().remove(pending(uid));
            }
            note(event + "." + choice + (done ? " resolved" : " locked"));
            return done;
        }

        private boolean answer(final String event, final String choice, final int a, final int b, final int c)
        {
            return answer(event, choice, a, b, c, () -> { });
        }

        // ---- every event, every choice -----------------------------------------------------------------------------------

        private void runAll()
        {
            runDay = svc.today();
            final int a0 = id(0), a1 = id(1), a2 = id(2), a3 = id(3), a4 = id(4), a5 = id(5), a6 = id(6), a7 = id(7), a8 = id(8), a9 = id(9);
            final int a10 = id(10), a11 = id(11), a12 = id(12), a13 = id(13), a14 = id(14), a15 = id(15), a16 = id(16), a17 = id(17);
            final int a18 = id(18), a19 = id(19);
            final int k0 = children.get(0).getId();
            final int k1 = children.get(1).getId();

            // The debug path refuses what it cannot raise.
            check(EventService.fireByHand(svc, ColonyRelations.MOD_ID + ":no_such_event", a0, -1, -1, leader.getUUID()) == -1, "unknown event: -1");
            check(EventService.fireByHand(svc, ColonyRelations.MOD_ID + ":love_triangle", a12, a14, -1, leader.getUUID()) == -2,
                "Love Triangle without the one both want: -2 (needs " + EventLoader.get(ColonyRelations.MOD_ID + ":love_triangle").needs() + ")");

            // 1 Wedding Blessing. A0 & A1 get the ceremony (the F1 check follows); A2 & A3 postpone and refuse, and elope.
            bond(a0, a1, RomanticState.ENGAGED);
            // Where an engaged couple stands in play (proposal needs Romance 75 and Trust 65), so the only thing that could
            // undo this marriage in the days after is F1. With Trust 0 our own rules would rightly raise a Marital Dispute.
            for (final Stat stat : List.of(Stat.FAMILIARITY, Stat.AFFINITY, Stat.TRUST, Stat.ROMANCE))
            {
                final float value = stat == Stat.ROMANCE ? 80f : stat == Stat.TRUST ? 70f : 60f;
                force(c(a0), c(a1), stat, value);
                force(c(a1), c(a0), stat, value);
            }
            answer("wedding_blessing", "simple_ceremony", a0, a1, -1);
            answer("wedding_blessing", "grand_feast", a2, a3, -1, () -> bond(a2, a3, RomanticState.ENGAGED));
            answer("wedding_blessing", "postpone", a2, a3, -1, () -> bond(a2, a3, RomanticState.ENGAGED));
            check(svc.book().pending().stream().anyMatch(p -> p.event().endsWith(":elopement")), "postponing made them elope (Lucky dice): Elopement raised");
            svc.book().pending().removeIf(p -> p.event().endsWith(":elopement"));
            answer("wedding_blessing", "refuse", a2, a3, -1, () -> bond(a2, a3, RomanticState.ENGAGED));
            svc.book().pending().removeIf(p -> p.event().endsWith(":elopement"));

            // 12 Elopement: order back (stays engaged, asks again in 5 days), then bless (married).
            answer("elopement", "order_back", a2, a3, -1);
            check(svc.state(c(a2), c(a3)) == RomanticState.ENGAGED, "ordered back: still engaged");
            answer("elopement", "bless", a2, a3, -1);
            check(svc.state(c(a2), c(a3)) == RomanticState.MARRIED, "blessed after the fact: married");

            // 2 Housing Petition and 4 Marital Dispute: A4 & A5, married.
            bond(a4, a5, RomanticState.MARRIED);
            for (final String choice : List.of("build", "move_out", "wait"))
            {
                answer("housing_petition", choice, a4, a5, -1);
            }
            force(c(a4), me(), Stat.TRUST, 50f);
            force(c(a5), me(), Stat.TRUST, 50f);
            for (final String choice : List.of("mediate", "side_with_a", "leave_day", "ignore"))
            {
                answer("marital_dispute", choice, a4, a5, -1);
            }

            // 9 Grief: A6 grieving, A7 the close friend.
            for (final String choice : List.of("funeral", "leave", "confidant", "keep_working"))
            {
                answer("grief", choice, a6, -1, a7);
            }

            // 13 New Arrival: A8 & A9 with child K0.
            for (final String choice : List.of("name_it", "parents_name", "celebration"))
            {
                answer("new_arrival", choice, a8, a9, k0);
            }

            // 8 Neglect and 7 Jealousy, personal to the leader: A10 is Romantic and Warm (loves cake); the leader holds one.
            svc.book().setTraits(a10, List.of(Trait.ROMANTIC, Trait.WARM));
            final Runnable cake = () -> leader.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CAKE));
            for (final String choice : List.of("plan_date", "loved_gift", "explain", "say_nothing"))
            {
                answer("neglect", choice, a10, -1, -1, cake);
            }
            for (final String choice : List.of("reassure", "promise_distance", "dismiss"))
            {
                answer("jealousy", choice, a10, -1, a11, cake);
            }

            // 3 Love Triangle: A12 and A14 both want A11, who likes A12 more.
            final Runnable triangle = () -> {
                bond(a11, a12, RomanticState.NONE);
                bond(a11, a14, RomanticState.NONE);
                force(c(a11), c(a12), Stat.ROMANCE, 60f);
                force(c(a11), c(a14), Stat.ROMANCE, 30f);
            };
            final int justBefore = Reputation.points(svc, leader.getUUID()).get(Reputation.Profile.JUST);
            answer("love_triangle", "let_choose", a12, a14, a11, triangle);
            check(svc.state(c(a11), c(a12)) == RomanticState.COURTING, "let them choose: A11 courts the one they like more");
            check(svc.tier(c(a14), c(a12)) == Tier.RIVAL && svc.tier(c(a12), c(a14)) == Tier.RIVAL,
                "the other one becomes a Rival, both ways (" + svc.tier(c(a14), c(a12)) + ")");
            check(Reputation.points(svc, leader.getUUID()).get(Reputation.Profile.JUST) == justBefore + 2, "Just +2");
            answer("love_triangle", "back_b", a12, a14, a11, triangle);
            check(svc.state(c(a11), c(a14)) == RomanticState.COURTING, "backing the second suitor: A11 courts A14");
            answer("love_triangle", "back_a", a12, a14, a11, triangle);
            answer("love_triangle", "contest", a12, a14, a11, triangle);
            answer("love_triangle", "ignore", a12, a14, a11, triangle);
            check(svc.get(c(a12), c(a14)).memories().stream().anyMatch(m -> m.eventId().equals("colonyrelations:fought")),
                "ignored: they came to blows (Lucky dice), a bad memory");
            check(EventLoader.get(ColonyRelations.MOD_ID + ":love_triangle").choices().size() == EventDef.MAX_CHOICES, "five choices");

            // 5 Rival Suitors, personal: the leader courts A16; A13 also wants A16.
            final Runnable courting = () -> {
                PlayerRomance.setBond(svc, leader.getUUID(), a16, RomanticState.NONE);
                svc.book().clearMark("pccd|" + leader.getUUID() + "|" + a16);
                check(PlayerRomance.setBond(svc, leader.getUUID(), a16, RomanticState.COURTING), "the leader courts A16");
                force(c(a16), me(), Stat.ROMANCE, 80f);
                force(c(a16), c(a13), Stat.ROMANCE, 30f);
            };
            final int mercifulBefore = Reputation.points(svc, leader.getUUID()).get(Reputation.Profile.MERCIFUL);
            answer("rival_suitors", "step_aside", a16, a13, -1, courting);
            // Romance 20 is the Interested line, so they are left Interested (RelationsService#updateInterest), not courting.
            check(svc.state(c(a16), me()) == RomanticState.INTERESTED && svc.state(me(), c(a16)) == RomanticState.NONE,
                "stepped aside: the courtship ended (" + svc.state(c(a16), me()) + " / " + svc.state(me(), c(a16)) + ")");
            check(Math.round(svc.get(c(a16), me()).get(Stat.ROMANCE)) == 20, "their Romance for the leader is 20");
            check(Reputation.points(svc, leader.getUUID()).get(Reputation.Profile.MERCIFUL) == mercifulBefore + 3, "Merciful +3");
            bond(a16, a13, RomanticState.NONE);
            answer("rival_suitors", "authority", a16, a13, -1, courting);
            answer("rival_suitors", "compete", a16, a13, -1, courting);

            // 6 Workplace Feud: A15 and A17.
            final Runnable feud = () -> {
                force(c(a15), c(a17), Stat.AFFINITY, -50f);
                force(c(a17), c(a15), Stat.AFFINITY, -50f);
            };
            answer("workplace_feud", "cooperate", a15, a17, -1, feud);
            check(svc.get(c(a15), c(a17)).get(Stat.AFFINITY) >= 20f, "ordered to cooperate: they made peace (Lucky dice), Affinity 20 or more");
            for (final String choice : List.of("reassign", "hearing", "ignore"))
            {
                answer("workplace_feud", choice, a15, a17, -1, feud);
            }

            // 10 Adoption Request: A4 & A5 (married) and K1. No Residence here, so "approve" stays locked; nobody else has room.
            for (final String choice : List.of("approve", "place_other", "deny"))
            {
                answer("adoption_request", choice, a4, a5, k1);
            }
            check(Family.adopt(svc, k1, List.of(a4, a5), null, null, svc.today()), "adopted directly (the effect behind 'approve')");
            final ICitizenData kid = svc.citizen(k1);
            check(kid.getParents() != null && kid.getParents().getA().equals(svc.citizen(a4).getName())
                && kid.getParents().getB().equals(svc.citizen(a5).getName()), "the child names its new parents");
            check(svc.citizen(a4).getChildren().contains(k1) && svc.citizen(a5).getChildren().contains(k1), "the parents list the child");
            check(svc.get(c(k1), c(a4)).get(Stat.TRUST) >= 70f && svc.get(c(k1), c(a4)).get(Stat.AFFINITY) >= 60f,
                "spec 5: the child starts at Trust 70 and Affinity 60 toward each parent");
            check(svc.book().mark(Family.adoptedKey(k1), -1) >= 0, "marked adopted");
            check(!Family.adoptable(svc).contains(kid), "no longer up for adoption");
            final FamilyTreePayload tree = SocialViews.family(svc, "c:" + k1);
            check(tree != null && tree.parents().size() == 2 && tree.parents().stream().allMatch(n -> n.kind() == FamilyTreePayload.LIVING)
                && tree.centre().line().getString().contains("·"), "the family tree shows both parents and 'adopted'");
            final FamilyTreePayload parentTree = SocialViews.family(svc, "c:" + a4);
            check(parentTree != null && parentTree.children().stream().anyMatch(n -> n.ref().equals("c:" + k1))
                && parentTree.spouse().stream().anyMatch(n -> n.ref().equals("c:" + a5)), "from a parent: spouse beside, the child below");

            // 11 Broken Engagement: A18 & A19.
            final Runnable engaged = () -> bond(a18, a19, RomanticState.ENGAGED);
            answer("broken_engagement", "encourage", a18, a19, -1, engaged);
            check(svc.state(c(a18), c(a19)) == RomanticState.ENGAGED, "encouraged: they made up (Lucky dice)");
            answer("broken_engagement", "compensate", a18, a19, -1, engaged);
            answer("broken_engagement", "accept_split", a18, a19, -1, engaged);
            check(svc.state(c(a18), c(a19)) == RomanticState.NONE, "split: the engagement is over");
            check(svc.book().mark(LifeEngine.single("mend", a18), -1) == svc.today() + 7
                && svc.book().mark(LifeEngine.single("mend", a19), -1) == svc.today() + 7, "both are free to court again after 7 days");

            // 14 Secret Admirer: A9 admires A14.
            bond(a14, a11, RomanticState.NONE);
            answer("secret_admirer", "matchmake", a9, a14, -1);
            check(svc.state(c(a9), c(a14)) == RomanticState.COURTING, "matchmade (Lucky dice): courting");
            answer("secret_admirer", "encourage", a9, a14, -1);
            answer("secret_admirer", "move_on", a9, a14, -1);
            check(svc.get(c(a9), c(a14)).get(Stat.ROMANCE) == 0f, "moved on: Romance 0");

            // 15 Inheritance Dispute: A4 the spouse, A15 and A17 the grown children.
            for (final String choice : List.of("all_to_spouse", "split", "warehouse"))
            {
                answer("inheritance_dispute", choice, a4, a15, a17);
            }

            // Leader's Household arrival, personal: A16 the spouse, K0 the child.
            for (final String choice : List.of("name_it", "spouse_names", "celebration"))
            {
                answer("household_arrival", choice, a16, -1, k0);
            }

            // 12 Elopement, last: letting them go takes A18 and A19 out of the colony.
            answer("elopement", "let_leave", a18, a19, -1);
            check(colony.getCitizenManager().getCivilian(a18) == null && colony.getCitizenManager().getCivilian(a19) == null, "they left");
            check(svc.book().allDeparted().stream().anyMatch(d -> d.id() == a18 && d.left()), "the family tree remembers who left");

            // Every choice of every event was tried.
            int choices = 0;
            for (final Map.Entry<String, EventDef> e : EventLoader.all().entrySet())
            {
                if (!e.getKey().startsWith(ColonyRelations.MOD_ID + ":"))
                {
                    continue;
                }
                for (final EventDef.Choice ch : e.getValue().choices())
                {
                    choices++;
                    final String key = e.getKey().substring(ColonyRelations.MOD_ID.length() + 1) + "." + ch.id();
                    check(resolved.contains(key) || locked.contains(key), "tried " + key);
                }
            }
            check(locked.equals(EXPECTED_LOCKED), "locked only for want of a warehouse or a Residence: " + locked);
            note(resolved.size() + " choices resolved, " + locked.size() + " locked, of " + choices + " in " + EventLoader.all().size() + " events");
            check(Effects.failures() == failuresBefore, "no effect failed in all of it");

            // The Social page builds for the leader.
            final SocialViewPayload page = SocialViews.build(leader, svc, false);
            // By the row's Family tree button, not its text: the test server may not have this mod's translations.
            check(page.left().stream().anyMatch(r -> ("family:c:" + a4).equals(r.action())), "the Social page lists the couples");
            check(!page.right().isEmpty(), "and the reputation side");

            // 0.7.0 (D51): the same pages as the Realm Ledger's People chapter, by their links, not their text.
            final String colonyLink = LedgerLinks.colony(svc.colony().getID(), svc.colony().getDimension().location().toString());
            final String spouseLink = "people/family/" + LedgerLinks.person(svc.colony().getID(), svc.colony().getDimension().location().toString(), "c:" + a4);
            check(LedgerPages.cover(leader, Map.of("entity", "", "action", "")).stream()
                .anyMatch(m -> ("people/social/" + colonyLink).equals(m.get("link"))), "the People cover links this colony's Social page");
            final List<Map<String, Object>> socialPage = LedgerPages.social(leader, Map.of("entity", colonyLink, "action", ""));
            check(socialPage.stream().anyMatch(m -> spouseLink.equals(m.get("link"))), "the Ledger's Social page links the couple's family page");
            final List<Map<String, Object>> familyPage = LedgerPages.family(leader, Map.of("entity", spouseLink.substring("people/family/".length()), "action", ""));
            check(familyPage.size() > 2 && familyPage.stream().anyMatch(m -> m.get("link") instanceof String l && l.startsWith("people/")),
                "the Ledger's family page lists relatives with links");
            check(LedgerPages.social(leader, Map.of("entity", "999@o", "action", "")).size() == 1, "an unknown colony shows one line");

            // One event left unanswered falls back to its default when the window ends.
            unanswered = EventService.fireByHand(svc, ColonyRelations.MOD_ID + ":workplace_feud", a15, a17, -1, leader.getUUID());
            check(unanswered > 0, "an unanswered feud is waiting");

            // F1: MineColonies counts a partner as related; our check does not, so the wedding can stand.
            LifePaths.skip(svc, 30);
            next(Stage.WAIT_WEDDING);
        }

        private void waitWedding()
        {
            final int a0 = id(0);
            final int a1 = id(1);
            if (svc.state(c(a0), c(a1)) != RomanticState.MARRIED)
            {
                // The wedding is the next day at weddingHour: live the colony's hours one at a time until it has been.
                if (svc.today() > runDay + 2)
                {
                    fail("no wedding by day " + svc.today() + ": " + svc.state(c(a0), c(a1)));
                    return;
                }
                if (svc.book().mark("skip", 0) <= 0)
                {
                    LifePaths.skip(svc, 1);
                }
                return;
            }
            if (marriedDay < 0)
            {
                marriedDay = svc.today();
                final ICitizenData x = svc.citizen(a0);
                final ICitizenData y = svc.citizen(a1);
                check(x.getPartner() != null && x.getPartner().getId() == a1, "preferMarriedParents: MineColonies' partner link is set");
                check(x.isRelatedTo(y), "MineColonies' isRelatedTo counts the partner (why F1 happened)");
                check(!Kin.related(x, y), "our family check does not");
                svc.book().clearMark("skip");
                LifePaths.skip(svc, 24 * 6);
                next(Stage.WAIT_DAYS);
            }
        }

        private void afterDays()
        {
            final int a0 = id(0);
            final int a1 = id(1);
            check(svc.state(c(a0), c(a1)) == RomanticState.MARRIED && svc.state(c(a1), c(a0)) == RomanticState.MARRIED,
                "F1: still married " + (svc.today() - marriedDay) + " days after the wedding (both records: "
                    + svc.state(c(a0), c(a1)) + " / " + svc.state(c(a1), c(a0)) + ")");
            check(pending(unanswered) == null, "the unanswered feud fell back to its default");
            check(Effects.failures() == failuresBefore, "no effect failed while the days ran (scheduled contests, compete, defaults)");
            note("PASSED: all 16 events raised by hand and resolved; " + resolved.size() + " choices applied");
            next(Stage.DONE);
            finish();
        }
    }

    /** Phase 4 exit criterion: every event triggerable by a debug command and resolvable. */
    @GameTest(template = "empty", timeoutTicks = 30000, batch = "colonyrelations_events")
    public static void everyEventFiresAndResolves(final GameTestHelper helper)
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
