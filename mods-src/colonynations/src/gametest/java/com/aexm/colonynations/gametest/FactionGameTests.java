package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.INationsApi;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.api.event.CapitalChangedEvent;
import com.aexm.colonynations.api.event.FactionEndedEvent;
import com.aexm.colonynations.api.event.FactionFoundedEvent;
import com.aexm.colonynations.api.event.FactionMemberEvent;
import com.aexm.colonynations.api.event.SettlementFactionEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FactionService;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Factions module 02, Phase 1 in-game test (docs/factions/roadmap.md, Phase 1 exit criteria). Three real MineColonies
 * colonies are made with {@code IColonyManager#createColony}, two owned by one {@link QuietPlayer} ("Sovereign") and
 * one by another ("Lord"). Then, in one server tick (every rule is synchronous; days pass with
 * {@code NationsService#advanceDays}):
 * <ol>
 *   <li><b>One faction per player</b>: the Sovereign's two colonies form one faction, with the Sovereign as its only
 *       member and the first colony as capital; the Lord's colony forms its own.</li>
 *   <li><b>Invite and accept</b>: the Lord accepts the Sovereign's invitation; the Lord's colony moves over, the Lord's
 *       old faction ends, and the Lord is ranked Lord (owns a settlement of the faction).</li>
 *   <li><b>Colony ranks</b>: the Lord holds MineColonies' Officer rank in both of the Sovereign's colonies and the
 *       Sovereign holds it in the Lord's colony. A rank the owner changes by hand is left alone.</li>
 *   <li><b>Leaving</b>: the Sovereign cannot leave; the Lord asks to leave, still belongs after 2 days, and after the
 *       3-day cooldown forms a new faction with their colony. The ranks Colony Nations wrote are taken back; the one
 *       changed by hand stays.</li>
 *   <li><b>Capital</b> (spec 08 section 1.3): deleting the capital colony moves the capital to the other colony;
 *       deleting the last colony ends the faction.</li>
 *   <li><b>Events and API</b>: the faction events were posted, and the public API answers.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] factions} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FactionGameTests
{
    private static final int X = 41000;
    private static final int Z = 7000;
    private static final int GAP = 400;

    /** Faction events seen on the NeoForge bus, as "type:faction:detail" strings. */
    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private FactionGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(FactionFoundedEvent.class, e -> SEEN.add("founded:" + e.factionId()));
        NeoForge.EVENT_BUS.addListener(FactionEndedEvent.class, e -> SEEN.add("ended:" + e.factionId()));
        NeoForge.EVENT_BUS.addListener(FactionMemberEvent.class,
            e -> SEEN.add((e.joined() ? "joined:" : "left:") + e.factionId() + ":" + e.player()));
        NeoForge.EVENT_BUS.addListener(SettlementFactionEvent.class,
            e -> SEEN.add((e.joined() ? "gained:" : "lost:") + e.factionId() + ":" + e.settlementId()));
        NeoForge.EVENT_BUS.addListener(CapitalChangedEvent.class,
            e -> SEEN.add("capital:" + e.factionId() + ":" + e.newCapital()));
    }

    private enum Stage
    {
        RUN,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        final List<IColony> made = new ArrayList<>();
        Stage stage = Stage.RUN;
        String failure;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] factions: {}", line);
        }

        static void check(final boolean ok, final String what)
        {
            if (!ok)
            {
                throw new IllegalStateException(what);
            }
        }

        void fail(final String why)
        {
            failure = why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            release();
        }

        @Override
        public void run()
        {
            try
            {
                if (stage == Stage.RUN)
                {
                    // Single-player audit SP-1: invitations, joining, leaving and members' ranks need factions.multiplayer.
                    final boolean before = NationsConfig.MULTIPLAYER.get();
                    NationsConfig.MULTIPLAYER.set(true);
                    Factions.multiplayer = true;
                    try
                    {
                        factions(NationsService.of(level.getServer()));
                    }
                    finally
                    {
                        NationsConfig.MULTIPLAYER.set(before);
                        Factions.multiplayer = before;
                    }
                    stage = Stage.DONE;
                    release();
                    note("PASSED");
                }
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] factions threw", e);
                fail(e instanceof IllegalStateException ? e.getMessage() : e.toString());
            }
        }

        private IColony colony(final NationsService svc, final ServerPlayer owner, final int x, final String name)
        {
            forceLoad(x, Z, 2);
            final IColony c = IColonyManager.getInstance().createColony(level, new BlockPos(x, TerrainProbe.baseHeight(level, x, Z), Z), owner, name,
                "Caledonia");
            check(c != null, "colony " + name + " was not created");
            made.add(c);
            c.getPackageManager().removeImportantColonyPlayer(owner);
            c.getPackageManager().removeCloseSubscriber(owner);
            // createColony does not post ColonyCreatedModEvent (that comes from MineColonies' founding screen), so
            // record it the way the Nations page does for a colony it has not seen.
            MineColoniesHooks.registerPlayerColony(svc, c);
            return c;
        }

        private Settlement settlement(final WorldState state, final IColony c)
        {
            final Settlement s = PlayerNations.find(state, level.dimension().location().toString(), c.getID());
            check(s != null, "no settlement for colony " + c.getName());
            return s;
        }

        private static boolean hasRank(final IColony c, final UUID player, final boolean officer)
        {
            final IPermissions p = c.getPermissions();
            return p.getPlayers().containsKey(player)
                && p.getRank(player).getId() == (officer ? p.getRankOfficer() : p.getRankFriend()).getId();
        }

        private void factions(final NationsService svc)
        {
            check(NationsConfig.factions() && NationsConfig.PLAYER_ONE_FACTION.get() && NationsConfig.SYNC_COLONY_RANKS.get(),
                "the Factions module, playerColoniesFormOneFaction or syncColonyRanks is off");
            listen();
            SEEN.clear();
            final WorldState state = svc.state();
            final FactionService fs = svc.factions();
            final ServerPlayer sovereign = QuietPlayer.create(level, "CNSovereign");
            final ServerPlayer lord = QuietPlayer.create(level, "CNLord");
            final String su = sovereign.getStringUUID();
            final String lu = lord.getStringUUID();

            // 1. One faction per player.
            final IColony a1 = colony(svc, sovereign, X, "Firsthold");
            final IColony a2 = colony(svc, sovereign, X + GAP, "Secondhold");
            final IColony b = colony(svc, lord, X + 2 * GAP, "Lordhold");
            final Settlement s1 = settlement(state, a1);
            final Settlement s2 = settlement(state, a2);
            final Settlement sb = settlement(state, b);
            final Nation f1 = Factions.factionOf(state, su);
            check(f1 != null && !f1.ended(), "the Sovereign has no faction");
            check(f1.id.equals(s1.nation) && f1.id.equals(s2.nation), "the two colonies are not in one faction: " + s1.nation + ", " + s2.nation);
            check(f1.members.size() == 1 && f1.members.get(su) == FactionRank.SOVEREIGN, "members " + f1.members);
            check(s1.id.equals(f1.capital), "the capital is " + f1.capital + ", not the first colony " + s1.id);
            check(f1.color >= 0 && f1.color == Factions.colorFor(f1.id), "colour " + f1.color);
            check(su.equals(s1.ownerUuid) && su.equals(s2.ownerUuid), "settlement owners " + s1.ownerUuid + ", " + s2.ownerUuid);
            final Nation f2 = Factions.factionOf(state, lu);
            check(f2 != null && f2 != f1 && f2.id.equals(sb.nation), "the Lord's colony did not form its own faction");
            check(SEEN.contains("founded:" + f1.id) && SEEN.contains("founded:" + f2.id) && SEEN.contains("gained:" + f1.id + ":" + s2.id),
                "events after founding: " + SEEN);
            note("faction " + f1.name + " (" + f1.id + ", colour #" + String.format(Locale.ROOT, "%06x", f1.color) + ") holds " + f1.settlements
                + "; the Lord's faction is " + f2.id);

            // 2. Invite and accept.
            final String invited = fs.invite(sovereign, lord).getString();
            check(f1.invites.containsKey(lu), "no invitation recorded: " + invited);
            final String accepted = fs.accept(lord, f1.id).getString();
            check(Factions.factionOf(state, lu) == f1, "the Lord did not join: " + accepted);
            check(f1.members.get(lu) == FactionRank.LORD, "the Lord's rank is " + f1.members.get(lu));
            check(f1.id.equals(sb.nation) && f1.settlements.contains(sb.id), "the Lord's colony did not move over");
            check(f2.ended() && f2.settlements.isEmpty(), "the Lord's old faction did not end");
            check(f1.history.stream().anyMatch(h -> FactionEvent.JOINED.equals(h.type) && lu.equals(h.a)), "no 'joined' in the history");
            check(SEEN.contains("joined:" + f1.id + ":" + lu) && SEEN.contains("ended:" + f2.id) && SEEN.contains("gained:" + f1.id + ":" + sb.id),
                "events after joining: " + SEEN);
            note("invite: " + invited + "; accept: " + accepted);

            // 3. Colony ranks (accept wrote them).
            final UUID sid = sovereign.getUUID();
            final UUID lid = lord.getUUID();
            check(hasRank(a1, lid, true) && hasRank(a2, lid, true), "the Lord is not Officer in the Sovereign's colonies");
            check(hasRank(b, sid, true), "the Sovereign is not Officer in the Lord's colony");
            check("OFFICER".equals(s1.grantedRanks.get(lu)) && "OFFICER".equals(sb.grantedRanks.get(su)), "grants " + s1.grantedRanks + " / "
                + sb.grantedRanks);
            check(fs.syncRanks() == 0, "a second rank sync changed something");
            // The Lord, as owner of their colony, makes the Sovereign a Friend by hand: Colony Nations must leave it.
            final IPermissions bp = b.getPermissions();
            bp.setPlayerRank(sid, bp.getRankFriend(), level);
            check(fs.syncRanks() == 0 && hasRank(b, sid, false), "a hand-set rank was overwritten");
            note("ranks written: Lord is Officer in " + a1.getName() + " and " + a2.getName() + ", Sovereign in " + b.getName());

            // 4. Leaving.
            check(fs.leave(sovereign) != null && !f1.leaving.containsKey(su), "the Sovereign was allowed to leave");
            final String leaving = fs.leave(lord).getString();
            check(f1.leaving.containsKey(lu), "the leave was not recorded: " + leaving);
            final long day0 = state.day;
            svc.advanceDays(NationsConfig.LEAVE_COOLDOWN_DAYS.get() - 1);
            check(Factions.factionOf(state, lu) == f1, "the Lord left before the cooldown (day " + (state.day - day0) + ")");
            svc.advanceDays(1);
            final Nation f3 = Factions.factionOf(state, lu);
            check(f3 != null && f3 != f1 && f3.members.get(lu) == FactionRank.SOVEREIGN, "after the cooldown the Lord is in " + f3);
            check(!f1.members.containsKey(lu) && !f1.settlements.contains(sb.id) && f3.id.equals(sb.nation), "the Lord's colony did not leave with them");
            check(f3.capital.equals(sb.id), "the new faction's capital is " + f3.capital);
            check(!a1.getPermissions().getPlayers().containsKey(lid) && !a2.getPermissions().getPlayers().containsKey(lid),
                "the Lord's Officer rank was not taken back");
            check(hasRank(b, sid, false), "the hand-set Friend rank was taken away");
            check(SEEN.contains("left:" + f1.id + ":" + lu) && SEEN.contains("founded:" + f3.id), "events after leaving: " + SEEN);
            note("left after " + (state.day - day0) + " days: " + leaving + "; new faction " + f3.id);

            // 5. Capital moves, then the faction ends.
            IColonyManager.getInstance().deleteColonyByDimension(a1.getID(), false, level.dimension());
            made.remove(a1);
            check(state.settlement(s1.id) == null, "the deleted colony's settlement is still recorded");
            check(s2.id.equals(f1.capital) && !f1.ended(), "after losing the capital, the capital is " + f1.capital);
            check(f1.history.stream().anyMatch(h -> FactionEvent.CAPITAL.equals(h.type)), "no 'capital' in the history");
            check(SEEN.contains("capital:" + f1.id + ":" + s2.id), "no CapitalChangedEvent: " + SEEN);
            IColonyManager.getInstance().deleteColonyByDimension(a2.getID(), false, level.dimension());
            made.remove(a2);
            check(f1.ended() && Factions.factionOf(state, su) == null, "the faction did not end with its last colony");
            check(SEEN.contains("ended:" + f1.id), "no FactionEndedEvent: " + SEEN);
            note("capital moved to " + s2.name + ", then the faction ended on day " + f1.endedDay);

            // 6. API.
            final INationsApi api = NationsApi.get().orElseThrow();
            check(api.factionEnded(f1.id) && !api.factionEnded(f3.id), "factionEnded");
            check(api.factionOfPlayer(lid).map(INationsApi.NationInfo::id).orElse("").equals(f3.id), "factionOfPlayer");
            check(api.factionOfPlayer(sid).isEmpty(), "the Sovereign of an ended faction still has one");
            check("SOVEREIGN".equals(api.factionMembers(f3.id).get(lid)), "factionMembers " + api.factionMembers(f3.id));
            note("events seen: " + SEEN.size());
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

        void release()
        {
            for (final IColony c : made)
            {
                try
                {
                    IColonyManager.getInstance().deleteColonyByDimension(c.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] factions: could not delete colony {}: {}", c.getID(), e.toString());
                }
            }
            made.clear();
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            NationsGameTests.undrive(this);
        }
    }

    /** Spec 02 Phase 1 exit criteria: faction membership, colony ranks, leaving and the capital rule on a real server. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "colonynations_factions")
    public static void factionMembershipAndCapital(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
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
}
