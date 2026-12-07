package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostColonies;
import com.aexm.colonynations.core.OutpostService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.outpost.Fates;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Sieges;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Outposts Phase 5a part 2 and 3 in-game tests (docs/outposts/design.md 9.1, 9.3 and 9.4): the two tests spec 05 asks
 * for, and the charter of a real outpost (part 3, D-O99). In each, a player faction (a {@link QuietPlayer} Sovereign and their real colony with 8 people) first founds a real outpost 20
 * chunks away through {@link OutpostService#foundForPlayer}, as {@code OutpostCharterGameTests} does.
 * <ol>
 *   <li>"Capture transfers ownership": the player's Sovereign declares war on an AI faction (config
 *       {@code government.war.againstPlayers} on for the test). The AI's siege of the outpost ({@link Sieges#besiegeOutpost},
 *       the branch {@code Wars.engage} takes for an AI ahead with no joint project to besiege, here with a fixed roll) wins:
 *       the record moves to the AI faction, and on the next tick its colony's MineColonies owner is the AI's FakePlayer and
 *       the founder holds no rank there (D-O98); the player's faction holds {@code claim} against the AI. Then the
 *       founder stands in the outpost's Town Hall area ({@code WarService.captureStep}) until the outpost is theirs
 *       again: owner the player faction's FakePlayer (as at the charter, design 3.5), the founder an Officer through the
 *       rank sync, the bookmark list has it again, nobody of the 3 settlers lost.</li>
 *   <li>"Abandonment returns citizens and loses no items": a chest with 10 bread stands in the outpost, a settler carries
 *       5 bread; the founder presses the Outposts page's "Abandon" (nothing happens yet; a "Confirm" button appears),
 *       then "Confirm" (part 3), which makes it a ruin; on the next tick its 3 citizens
 *       live in the parent colony again with their names and the bread they carried, the outpost's colony is still there
 *       ({@code abandonMode} RUINS, the default) with the Town Hall and the chest and its 10 bread in place, "move in" is
 *       off, the founder keeps their rank to empty it, and no item lies on the ground.</li>
 *   <li>"Charter lifts the outpost cap" (part 3): the Outposts page's "Charter" is refused while the outpost has been held
 *       less than 10 days and while the founder carries fewer than 100 emeralds; with the days back-dated and 100
 *       emeralds it charters: the emeralds are taken, the settlement is no longer an outpost (its record kept with the
 *       charter day), and on the next tick its colony has "move in" on and the {@code PLACE_HUTS} the cap had taken (here
 *       the Officer rank's, taken by the test as the cap does at 3 huts) back, while the owner stays the faction's
 *       FakePlayer and the founder an Officer (D-O101).</li>
 * </ol>
 * Everything added is removed again, the config value and the id counter restored. Lines starting with
 * {@code [colonynations-test] outpost fate} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutpostFateGameTests
{
    private static final int X = 440_000;
    private static final int CAPTURE_Z = 60_000;
    private static final int ABANDON_Z = 100_000;
    private static final int CHARTER_Z = 140_000;
    /** The outpost: 20 chunks east of the parent (60 emeralds, design 3.4). */
    private static final int SITE_DX = 20 * 16;
    /** The AI faction's abstract capital, 600 blocks beyond the outpost. */
    private static final int AI_DX = SITE_DX + 600;
    private static final int EMERALDS = 90;
    private static final int PARENT_PEOPLE = 8;
    private static final int SETTLERS = 3;
    private static final int CARRIED = 5;
    private static final int STORED = 10;

    private OutpostFateGameTests()
    {
    }

    private enum Mode
    {
        CAPTURE,
        ABANDON,
        CHARTER
    }

    private enum Stage
    {
        SETUP,
        FOUND,
        TAKE,
        TAKEN,
        RETAKE,
        RETAKEN,
        STOCK,
        ABANDON,
        ABANDONED,
        CHARTER,
        CHARTERED,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final Mode mode;
        final int z;
        final List<long[]> forced = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        Stage stage = Stage.SETUP;
        String failure;
        int wait;
        long nextId = -1;
        Boolean warWas;
        ServerPlayer founder;
        IColony parentColony;
        IColony outpostColony;
        Settlement parent;
        Settlement outpost;
        BlockPos hub;
        BlockPos chest;
        String nation;
        String key;
        Nation ai;

        Scenario(final ServerLevel level, final Mode mode)
        {
            this.level = level;
            this.mode = mode;
            this.z = switch (mode)
            {
                case CAPTURE -> CAPTURE_Z;
                case ABANDON -> ABANDON_Z;
                case CHARTER -> CHARTER_Z;
            };
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] outpost fate {}: {}", mode.name().toLowerCase(java.util.Locale.ROOT), line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        @Override
        public void run()
        {
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                return;
            }
            if (wait > 0)
            {
                wait--;
                return;
            }
            final NationsService svc = NationsService.of(level.getServer());
            try
            {
                switch (stage)
                {
                    case SETUP -> setup(svc);
                    case FOUND -> found(svc);
                    case TAKE -> take(svc);
                    case TAKEN -> taken(svc);
                    case RETAKE -> retake(svc);
                    case RETAKEN -> retaken(svc);
                    case STOCK -> stock(svc);
                    case ABANDON -> abandon(svc);
                    case ABANDONED -> abandoned(svc);
                    case CHARTER -> charter(svc);
                    case CHARTERED -> chartered(svc);
                    default -> {
                    }
                }
                if (stage == Stage.DONE)
                {
                    note("PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] outpost fate threw", e);
                failure = e instanceof IllegalStateException ? e.getMessage() : e.toString();
                note("FAILED " + failure);
                stage = Stage.FAILED;
            }
            if (stage == Stage.DONE || stage == Stage.FAILED)
            {
                cleanUp(svc);
            }
        }

        // -------------------------------------------------------------------------------------------- founding

        private void setup(final NationsService svc)
        {
            check(Outposts.settings.enabled(), "outposts.enabled is off");
            check(Fates.settings.capture() && Fates.settings.realColonies(), "outpost capture is off or this server does not hand real colonies over");
            final WorldState state = svc.state();
            nextId = state.nextId;
            forceLoad(X, z, 2);
            forceLoad(X + SITE_DX, z, 2);
            founder = QuietPlayer.create(level, switch (mode)
            {
                case CAPTURE -> "CNFateHolder";
                case ABANDON -> "CNFateLeaver";
                case CHARTER -> "CNFateCharter";
            });
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, z), z);
            parentColony = IColonyManager.getInstance().createColony(level, home, founder, switch (mode)
            {
                case CAPTURE -> "Fate Hold";
                case ABANDON -> "Fate Home";
                case CHARTER -> "Fate Charter";
            }, "Caledonia");
            check(parentColony != null, "the parent colony was not created");
            // createColony posts no "colony created" event (only MineColonies' own UI does), so record it as the hook would.
            MineColoniesHooks.registerPlayerColony(svc, parentColony);
            parent = PlayerNations.find(state, level.dimension().location().toString(), parentColony.getID());
            check(parent != null && parent.playerOwned, "the parent colony was not recorded as a player colony");
            nation = parent.nation;
            final Nation n = state.nation(nation);
            check(n != null && Outposts.mayCharter(n, founder.getUUID().toString()), "the founder is not the faction's Sovereign");
            for (int i = 0; i < PARENT_PEOPLE; i++)
            {
                final ICitizenData c = parentColony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level,
                    new ArrayList<>(List.of(home.above())), true);
                check(c != null, "parent citizen " + i + " was not created");
            }
            // The newest citizen leaves first (no one has a job): give it something to carry.
            ICitizenData newest = null;
            for (final ICitizenData c : parentColony.getCitizenManager().getCitizens())
            {
                if (newest == null || c.getId() > newest.getId())
                {
                    newest = c;
                }
            }
            newest.getInventory().insertItem(0, new ItemStack(Items.BREAD, CARRIED), false);
            final int siteX = X + SITE_DX;
            founder.moveTo(siteX + 0.5, TerrainProbe.baseHeight(level, siteX, z), z + 0.5, 0.0f, 0.0f);
            founder.getInventory().add(new ItemStack(Items.EMERALD, EMERALDS));
            founder.getInventory().add(new ItemStack(ModBlocks.blockHutTownHall.asItem()));
            stage = Stage.FOUND;
            wait = 2;
        }

        private void found(final NationsService svc)
        {
            final WorldState state = svc.state();
            final OutpostService.Charter r = OutpostService.foundForPlayer(svc, founder, state.nation(nation), true);
            check(r.outpost() != null, "not founded: failures " + r.check().failures() + ", problem " + r.problem());
            outpost = r.outpost();
            hub = r.hub();
            outpostColony = RealColonies.colony(outpost);
            check(outpostColony != null && outpost.state == SettlementState.REAL && outpost.playerOwned, "the outpost or its colony is wrong");
            // Design 3.5: a player faction's outpost colony is owned by its faction's FakePlayer, the founder an Officer.
            check(FakeOwners.uuid(nation).equals(outpostColony.getPermissions().getOwner()), "the outpost's colony is not owned by the faction");
            check(outpostColony.getCitizenManager().getCurrentCitizenCount() == SETTLERS, "the outpost has "
                + outpostColony.getCitizenManager().getCurrentCitizenCount() + " people");
            check(carried(outpostColony) == CARRIED, "the settlers carry " + carried(outpostColony) + " bread");
            for (final ICitizenData c : outpostColony.getCitizenManager().getCitizens())
            {
                names.add(c.getName());
            }
            key = outpost.dimension + "|" + outpostColony.getID();
            check(Outposts.colonyKeys(state, founder.getStringUUID()).contains(key), "the founder's bookmark list lacks " + key);
            note("founded " + outpost.name + " (colony " + outpostColony.getID() + ") at " + hub.toShortString() + ", settlers " + names);
            stage = switch (mode)
            {
                case CAPTURE -> Stage.TAKE;
                case ABANDON -> Stage.STOCK;
                case CHARTER -> Stage.CHARTER;
            };
            wait = 2;
        }

        // -------------------------------------------------------------------------------------------- capture

        private void take(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day = state.day;
            final Nation pf = state.nation(nation);
            ai = ai(state, content, "cnf_ai", X + AI_DX);
            Diplomacy.learn(ai, founder.getStringUUID(), Diplomacy.MET);
            warWas = NationsConfig.WAR_AGAINST_PLAYERS.get();
            NationsConfig.WAR_AGAINST_PLAYERS.set(true);
            check(svc.wars().settings().enabled() && svc.wars().settings().againstPlayers(), "war against players is off");
            svc.wars().syncPlayerColonies();
            Wars.addGrievance(state, content, pf.id, ai.id, "raid", day);
            final List<Wars.Option> options = Wars.declarable(state, content, pf, ai, day, svc.wars().settings(), 6);
            check(!options.isEmpty(), "no declaration possible: " + Wars.check(state, content, pf, ai, "raid", "tribute", day, svc.wars().settings(), null));
            final String refused = svc.wars().declare(pf, ai, options.get(0).casusBelli(), options.get(0).goal());
            final War w = Wars.war(state, pf.id, ai.id);
            check(refused == null && w != null, "the declaration was refused: " + refused);

            // Wars.engage, AI ahead and no joint project to besiege: the player's outpost is the target.
            final Settlement target = Sieges.outpostTarget(state, ai, pf);
            check(target == outpost, "the AI does not go for the outpost: " + (target == null ? null : target.id));
            final double before = w.score;
            final Wars.News news = Sieges.besiegeOutpost(state, content, w, ai, pf, outpost, 100.0, 1.0, 0.0, day);
            check(news.kind() == Wars.Kind.SIEGE_WON && outpost.id.equals(news.detail()), "the siege was not won: " + news.kind());
            check(ai.id.equals(outpost.nation) && ai.settlements.contains(outpost.id) && !pf.settlements.contains(outpost.id),
                "the outpost's record did not move to the AI faction");
            check(!outpost.playerOwned && outpost.ownerUuid == null, "the outpost is still recorded as a player's colony");
            check(w.score < before, "war score " + before + " -> " + w.score + " (the AI defends, so a siege it wins lowers it)");
            note("war " + w.id + " declared; " + ai.id + " took " + outpost.name + " by siege, war score " + before + " -> " + w.score);
            stage = Stage.TAKEN;
            wait = 2;
        }

        private void taken(final NationsService svc)
        {
            final WorldState state = svc.state();
            final IColony c = RealColonies.colony(outpost);
            check(c != null && c.getID() == outpostColony.getID(), "the outpost's colony is gone");
            final IPermissions perms = c.getPermissions();
            check(FakeOwners.uuid(ai.id).equals(perms.getOwner()), "the colony's owner is " + perms.getOwner() + ", not " + ai.id + "'s FakePlayer");
            final int rank = perms.getRank(founder.getUUID()).getId();
            check(rank != perms.getRankOfficer().getId() && rank != perms.getRankOwner().getId(), "the founder kept rank " + rank + " in the taken outpost");
            check(outpost.grantedRanks.isEmpty(), "ranks still recorded as granted: " + outpost.grantedRanks);
            final OutpostRecord rec = state.outposts.get(outpost.id);
            check(rec != null && nation.equals(rec.capturedFrom) && rec.heldSince >= 0, "the record does not say it was taken from " + nation);
            check(ai.capital.equals(rec.parent), "the parent is " + (rec == null ? null : rec.parent) + ", not the AI's capital");
            check(!Outposts.colonyKeys(state, founder.getStringUUID()).contains(key), "the founder still gets the bookmark of the taken outpost");
            check(state.grievances.stream().anyMatch(g -> nation.equals(g.holder) && ai.id.equals(g.target) && "claim".equals(g.casusBelli)),
                "the player's faction holds no claim against the AI (casus belli source settlement_lost)");
            check(c.getCitizenManager().getCurrentCitizenCount() == SETTLERS, "the taken outpost has " + c.getCitizenManager().getCurrentCitizenCount()
                + " people");
            note("colony " + c.getID() + " handed to " + ai.id + ": owner " + perms.getOwner() + ", founder's rank " + rank + ", claim held");
            stage = Stage.RETAKE;
        }

        private void retake(final NationsService svc)
        {
            final WorldState state = svc.state();
            final War w = Wars.war(state, nation, ai.id);
            check(w != null, "the war ended");
            final BlockPos hall = outpostColony.getServerBuildingManager().hasTownHall() && outpostColony.getServerBuildingManager().getTownHall() != null
                ? outpostColony.getServerBuildingManager().getTownHall().getPosition() : outpostColony.getCenter();
            founder.setPos(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5);
            final double before = w.score;
            int steps = 0;
            while (!nation.equals(outpost.nation) && steps++ < 20)
            {
                svc.wars().captureStep(List.of(founder), 60);
            }
            final Nation pf = state.nation(nation);
            check(nation.equals(outpost.nation) && pf.settlements.contains(outpost.id) && !ai.settlements.contains(outpost.id),
                "the outpost was not taken back after " + steps + " minute(s) in its Town Hall area (" + NationsConfig.WAR_CAPTURE_SECONDS.get() + " s needed)");
            check(outpost.playerOwned && pf.ownerUuid != null && pf.ownerUuid.equals(outpost.ownerUuid), "the outpost is not the player's colony again");
            check(!w.heldBy(nation).contains(outpost.id) && !Wars.occupied(state, outpost.id), "the outpost stayed occupied instead of changing hands");
            check(w.score > before, "war score " + before + " -> " + w.score);
            note("taken back after " + steps + " minute(s) in the Town Hall area; war score " + before + " -> " + w.score);
            stage = Stage.RETAKEN;
            wait = 2;
        }

        private void retaken(final NationsService svc)
        {
            final WorldState state = svc.state();
            final IPermissions perms = outpostColony.getPermissions();
            check(FakeOwners.uuid(nation).equals(perms.getOwner()), "the colony's owner is " + perms.getOwner() + ", not the player faction's FakePlayer");
            check(perms.getRank(founder.getUUID()).getId() == perms.getRankOfficer().getId(), "the founder (Sovereign) is not an Officer again");
            check(outpost.grantedRanks.containsKey(founder.getStringUUID()), "the founder's rank is not recorded as granted by the rank sync");
            final OutpostRecord rec = state.outposts.get(outpost.id);
            check(rec != null && ai.id.equals(rec.capturedFrom) && parent.id.equals(rec.parent), "the record does not say it was taken back");
            check(Outposts.colonyKeys(state, founder.getStringUUID()).contains(key), "the founder's bookmark list lacks the outpost again");
            check(outpostColony.getCitizenManager().getCurrentCitizenCount() == SETTLERS, "the outpost has "
                + outpostColony.getCitizenManager().getCurrentCitizenCount() + " people after changing hands twice");
            note("handed back: owner " + perms.getOwner() + ", founder an Officer, " + SETTLERS + " people kept");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- abandonment

        private void stock(final NationsService svc)
        {
            final int cx = hub.getX() + 3;
            chest = new BlockPos(cx, TerrainProbe.baseHeight(level, cx, hub.getZ()), hub.getZ());
            check(outpostColony.isCoordInColony(level, chest), "the chest spot " + chest.toShortString() + " is outside the outpost");
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            final BlockEntity be = level.getBlockEntity(chest);
            check(be instanceof ChestBlockEntity, "no chest at " + chest.toShortString());
            ((ChestBlockEntity) be).setItem(0, new ItemStack(Items.BREAD, STORED));
            be.setChanged();
            check(parentColony.getCitizenManager().getCurrentCitizenCount() == PARENT_PEOPLE - SETTLERS, "the parent has "
                + parentColony.getCitizenManager().getCurrentCitizenCount() + " people");
            stage = Stage.ABANDON;
            wait = 1;
        }

        private void abandon(final NationsService svc)
        {
            final WorldState state = svc.state();
            check(NationsConfig.OUTPOST_ABANDON_MODE.get() == NationsConfig.Removal.RUINS, "abandonMode is not the default RUINS");
            final Nation pf = state.nation(nation);
            // Part 3 (D-O99): the Outposts page's "Abandon" only asks; "Confirm" abandons.
            final NationsViewPayload asked = svc.governments().view(founder, parentColony, pf, "gov:outpost_abandon:" + outpost.id);
            check("colonynations.gov.outposts.abandon_asked".equals(key(asked.status())), "Abandon answered " + key(asked.status()));
            check(outpost.state == SettlementState.REAL, "Abandon alone abandoned the outpost");
            check(asked.right().stream().anyMatch(row -> ("gov:outpost_abandon_confirm:" + outpost.id).equals(row.action())), "no Confirm button");
            final NationsViewPayload done = svc.governments().view(founder, parentColony, pf, "gov:outpost_abandon_confirm:" + outpost.id);
            check("colonynations.gov.outposts.abandoned".equals(key(done.status())), "Confirm answered " + key(done.status()));
            check(outpost.state == SettlementState.RUIN, "the outpost is " + outpost.state + ", not a ruin");
            stage = Stage.ABANDONED;
            wait = 2;
        }

        private void abandoned(final NationsService svc)
        {
            final WorldState state = svc.state();
            check(outpostColony.getCitizenManager().getCurrentCitizenCount() == 0, "the ruin still has "
                + outpostColony.getCitizenManager().getCurrentCitizenCount() + " people");
            check(parentColony.getCitizenManager().getCurrentCitizenCount() == PARENT_PEOPLE, "the parent has "
                + parentColony.getCitizenManager().getCurrentCitizenCount() + " people, expected " + PARENT_PEOPLE);
            final List<String> home = new ArrayList<>();
            for (final ICitizenData c : parentColony.getCitizenManager().getCitizens())
            {
                home.add(c.getName());
            }
            check(home.containsAll(names), "not every settler came home: " + names + " in " + home);
            check(carried(parentColony) == CARRIED, "the parent's people carry " + carried(parentColony) + " bread, expected " + CARRIED);
            // abandonMode RUINS: the colony, its Town Hall and its containers stay where they were.
            check(outpost.colonyId == outpostColony.getID()
                && IColonyManager.getInstance().getColonyByDimension(outpostColony.getID(), level.dimension()) != null, "the outpost's colony was deleted");
            check(level.getBlockState(hub).is(ModBlocks.blockHutTownHall), "the Town Hall is gone from " + hub.toShortString());
            final BlockEntity be = level.getBlockEntity(chest);
            check(be instanceof ChestBlockEntity box && box.getItem(0).is(Items.BREAD) && box.getItem(0).getCount() == STORED,
                "the chest no longer holds " + STORED + " bread");
            final int loose = level.getEntitiesOfClass(ItemEntity.class, new AABB(hub).inflate(48)).size()
                + level.getEntitiesOfClass(ItemEntity.class, new AABB(parentColony.getCenter()).inflate(48)).size();
            check(loose == 0, loose + " item(s) lie on the ground");
            check(OutpostColonies.moveInIsOff(outpostColony), "\"move in\" is on in the ruin");
            check(outpostColony.getPermissions().isColonyMember(founder), "the founder lost their rank in the ruin (they keep it to empty it)");
            final Nation pf = state.nation(nation);
            check(!Factions.holdings(state, pf).contains(outpost), "the ruin still counts as a holding");
            check(!Outposts.colonyKeys(state, founder.getStringUUID()).contains(key), "the ruin still gets an Outpost bookmark");
            check(pf.history.stream().anyMatch(e -> FactionEvent.OUTPOST_ABANDONED.equals(e.type) && outpost.name.equals(e.a)), "no history line");
            note("abandoned: " + names.size() + " citizen(s) home in " + parent.name + " with " + CARRIED + " bread; colony "
                + outpostColony.getID() + " kept with its Town Hall and " + STORED + " bread in the chest; nothing on the ground");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- charter

        private void charter(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Nation pf = state.nation(nation);
            final OutpostRecord rec = Outposts.record(state, outpost);
            check(rec != null && OutpostColonies.moveInIsOff(outpostColony), "the outpost has no record or \"move in\" is on");
            final int items = Fates.charterItems();
            final String press = "gov:outpost_charter:" + outpost.id;
            // Held 0 of 10 days: refused.
            NationsViewPayload page = svc.governments().view(founder, parentColony, pf, press);
            check("colonynations.gov.outposts.charter_block.days".equals(key(page.status())), "Charter on the founding day answered " + key(page.status()));
            rec.heldSince = state.day - Math.max(0, Fates.settings.charterDays());
            // Held 10 days, but the founder carries what the founding left (fewer than 100 emeralds): refused.
            final int left = founder.getInventory().countItem(Items.EMERALD);
            check(left < items, "the founder already carries " + left + " emeralds");
            page = svc.governments().view(founder, parentColony, pf, press);
            check("colonynations.gov.outposts.charter_block.emeralds".equals(key(page.status())), "Charter with " + left + " emeralds answered "
                + key(page.status()));
            check(Outposts.isOutpost(outpost) && founder.getInventory().countItem(Items.EMERALD) == left, "a refused charter changed something");
            // As the cap does at 3 huts: the Officer rank loses PLACE_HUTS and the record remembers it.
            final IPermissions perms = outpostColony.getPermissions();
            final Rank officer = perms.getRankOfficer();
            perms.setPermission(officer, Action.PLACE_HUTS, false);
            rec.placeHutsOff = new ArrayList<>(List.of(officer.getId()));
            founder.getInventory().add(new ItemStack(Items.EMERALD, items - left));
            check(founder.getInventory().countItem(Items.EMERALD) == items, "the founder carries " + founder.getInventory().countItem(Items.EMERALD));
            page = svc.governments().view(founder, parentColony, pf, press);
            check("colonynations.gov.outposts.chartered".equals(key(page.status())), "Charter answered " + key(page.status()));
            check(founder.getInventory().countItem(Items.EMERALD) == 0, founder.getInventory().countItem(Items.EMERALD) + " emeralds left, expected 0");
            check(!Outposts.isOutpost(outpost) && Outposts.record(state, outpost) == null, "still an outpost after the charter");
            final OutpostRecord kept = Outposts.chartered(state, outpost);
            check(kept != null && kept.charteredDay == state.day, "the record was not kept with the charter day");
            note("chartered " + outpost.name + " for " + items + " emeralds on day " + state.day + " (refused at 0 days and with " + left + " emeralds)");
            stage = Stage.CHARTERED;
            wait = 2;
        }

        private void chartered(final NationsService svc)
        {
            final WorldState state = svc.state();
            final IPermissions perms = outpostColony.getPermissions();
            final OutpostRecord kept = Outposts.chartered(state, outpost);
            check(kept != null && kept.placeHutsOff.isEmpty(), "the kept record still remembers ranks without PLACE_HUTS: " + (kept == null ? null : kept.placeHutsOff));
            check(perms.hasPermission(perms.getRankOfficer(), Action.PLACE_HUTS), "the Officer rank did not get PLACE_HUTS back");
            check(!OutpostColonies.moveInIsOff(outpostColony), "\"move in\" is still off");
            check(OutpostColonies.outpostOf(state, outpostColony) == null, "the colony is still held to the outpost rules");
            check(!Outposts.colonyKeys(state, founder.getStringUUID()).contains(key), "the settlement still gets an Outpost bookmark");
            // D-O101: the owner stays the faction's FakePlayer; the founder stays an Officer.
            check(FakeOwners.uuid(nation).equals(perms.getOwner()), "the colony's owner changed to " + perms.getOwner());
            check(perms.getRank(founder.getUUID()).getId() == perms.getRankOfficer().getId(), "the founder is no longer an Officer");
            final Nation pf = state.nation(nation);
            check(pf.settlements.contains(outpost.id) && Factions.holdings(state, pf).contains(outpost), "the settlement is not a holding of the faction");
            check(pf.history.stream().anyMatch(e -> FactionEvent.OUTPOST_CHARTERED.equals(e.type) && outpost.name.equals(e.a)), "no history line");
            check(outpostColony.getCitizenManager().getCurrentCitizenCount() == SETTLERS, "the settlement has "
                + outpostColony.getCitizenManager().getCurrentCitizenCount() + " people");
            note("cap lifted: place huts back for the Officer rank, move in on, owner " + perms.getOwner() + ", founder an Officer");
            stage = Stage.DONE;
        }

        // -------------------------------------------------------------------------------------------- helpers

        /** The translation key of a status line, or its text. */
        private static String key(final Component c)
        {
            return c != null && c.getContents() instanceof TranslatableContents t ? t.getKey() : c == null ? null : c.getString();
        }

        /** Bread in the inventories of {@code colony}'s citizens. */
        private static int carried(final IColony colony)
        {
            int bread = 0;
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                for (int i = 0; i < c.getInventory().getSlots(); i++)
                {
                    final ItemStack st = c.getInventory().getStackInSlot(i);
                    if (st.is(Items.BREAD))
                    {
                        bread += st.getCount();
                    }
                }
            }
            return bread;
        }

        /** An AI monarchy with an abstract capital at {@code x} (as {@code SiegeGameTests}). */
        private Nation ai(final WorldState state, final Content content, final String id, final int x)
        {
            final Nation n = new Nation();
            n.id = id;
            n.name = id;
            n.culture = "northfolk";
            n.government = "monarchy";
            n.leaderName = "Ruler of " + id;
            final CultureDef c = content.cultures.get(n.culture);
            Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 7L, state.day, true);
            n.personalities = new ArrayList<>();
            n.gov.traits.clear();
            n.gov.leaderTraits.clear();
            n.gov.warSupport = 60;
            final Settlement s = new Settlement();
            s.id = id + "_s";
            s.nation = id;
            s.name = id + " Hall";
            s.dimension = level.dimension().location().toString();
            s.x = x;
            s.z = z;
            s.population = 10;
            s.state = SettlementState.ABSTRACT;
            for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
            {
                s.buildings.add(new BuildingRecord(b, 1));
            }
            n.settlements.add(s.id);
            n.capital = s.id;
            state.nations.put(id, n);
            state.settlements.put(s.id, s);
            return n;
        }

        private void deleteColony(final IColony colony)
        {
            if (colony == null)
            {
                return;
            }
            try
            {
                for (final ICitizenData c : List.copyOf(colony.getCitizenManager().getCitizens()))
                {
                    c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                    colony.getCitizenManager().removeCivilian(c);
                }
                IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.warn("[colonynations-test] outpost fate: could not delete colony {}: {}", colony.getID(), e.toString());
            }
        }

        private void cleanUp(final NationsService svc)
        {
            final WorldState state = svc.state();
            if (warWas != null)
            {
                NationsConfig.WAR_AGAINST_PLAYERS.set(warWas);
            }
            if (chest != null)
            {
                level.removeBlock(chest, false);
            }
            deleteColony(outpostColony == null && outpost != null ? RealColonies.colony(outpost) : outpostColony);
            deleteColony(parentColony);
            for (final int x : new int[] {X, X + SITE_DX})
            {
                for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(new BlockPos(x, TerrainProbe.baseHeight(level, x, z), z)).inflate(48)))
                {
                    e.discard();
                }
            }
            final List<String> gone = new ArrayList<>();
            if (nation != null)
            {
                gone.add(nation);
            }
            if (ai != null)
            {
                gone.add(ai.id);
            }
            for (final String id : gone)
            {
                final Nation n = state.nation(id);
                if (n != null)
                {
                    for (final String sid : List.copyOf(n.settlements))
                    {
                        state.settlements.remove(sid);
                        state.outposts.remove(sid);
                    }
                }
            }
            state.wars.removeIf(w -> gone.contains(w.attacker) || gone.contains(w.defender));
            state.demands.removeIf(d -> gone.contains(d.from) || gone.contains(d.to));
            state.grievances.removeIf(g -> gone.contains(g.holder) || gone.contains(g.target));
            state.treaties.removeIf(t -> gone.contains(t.a) || gone.contains(t.b));
            state.relations.values().removeIf(r -> gone.contains(r.a) || gone.contains(r.b));
            for (final String id : gone)
            {
                state.nations.remove(id);
                state.ledgers.remove(id);
            }
            if (outpost != null)
            {
                state.settlements.remove(outpost.id);
                state.outposts.remove(outpost.id);
            }
            if (parent != null)
            {
                state.settlements.remove(parent.id);
            }
            if (nextId >= 0)
            {
                state.nextId = nextId;
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            svc.markDirty();
            NationsGameTests.undrive(this);
        }

        private void forceLoad(final int x, final int zz, final int radius)
        {
            final int cx = x >> 4;
            final int cz = zz >> 4;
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

    private static void drive(final GameTestHelper helper, final Scenario sc)
    {
        NationsGameTests.drive(sc);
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

    /** Spec 05 test "capture transfers ownership" (design 9.1): an AI's won siege, then the player's capture back. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "colonynations_outpostfate")
    public static void captureTransfersOwnership(final GameTestHelper helper)
    {
        drive(helper, new Scenario(helper.getLevel(), Mode.CAPTURE));
    }

    /** Spec 05 test "abandonment returns citizens and loses no items" (design 9.3, abandonMode RUINS; part 3's buttons). */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "colonynations_outpostfate")
    public static void abandonmentReturnsCitizensAndLosesNoItems(final GameTestHelper helper)
    {
        drive(helper, new Scenario(helper.getLevel(), Mode.ABANDON));
    }

    /** Phase 5a part 3 (design 9.4, D-O99): the player's "Charter" button lifts a real outpost's cap. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "colonynations_outpostfate")
    public static void charterLiftsTheOutpostCap(final GameTestHelper helper)
    {
        drive(helper, new Scenario(helper.getLevel(), Mode.CHARTER));
    }
}
