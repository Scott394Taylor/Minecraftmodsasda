package com.aexm.colonyrelations.core.romance;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.ModBlocks;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.block.DateBenchBlock;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.life.LifeEngine;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.life.LifeTuning;
import com.aexm.colonyrelations.core.life.RomanceRules;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.entity.ai.statemachine.AIOneTimeEventTarget;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.IStateSupplier;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.minecolonies.core.entity.pathfinding.navigation.EntityNavigationUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Player dates (spec 6): after a yes, the player picks a spot (the nearest Date Bench, the tavern, the restaurant or
 * the Town Hall plaza), the citizen walks there and stays for dateHours colony hours or until the date is ended, and
 * the player picks two of four topics. One date at a time per player. A date is saved with the colony (a note in its book) and goes on after the world loads again.
 * <p>
 * Walking uses the same public MineColonies calls as MineColonies' own {@code /mc citizens walk} command: a one-time
 * AI event on {@code EntityCitizen#getCitizenAI()} that calls {@code EntityNavigationUtils#walkToPos} each tick. While
 * that event runs the citizen's work AI waits; it is removed as soon as the date ends. If any of that fails the date
 * simply happens where the citizen stands (logged once).
 */
public final class Dates
{
    /** One date in progress. */
    public static final class Session
    {
        final UUID player;
        final ResourceKey<Level> dimension;
        final int colonyId;
        final int citizenId;
        final long startHour;
        final List<String> offered;
        final List<String> picked = new ArrayList<>();
        @Nullable BlockPos spot;
        String place = "";
        boolean gift;
        /** Not saved: whether the citizen has been sent walking since the server started (re-sent after a reload). */
        transient boolean walking;

        Session(final UUID player, final ResourceKey<Level> dimension, final int colonyId, final int citizenId, final long startHour, final List<String> offered)
        {
            this.player = player;
            this.dimension = dimension;
            this.colonyId = colonyId;
            this.citizenId = citizenId;
            this.startHour = startHour;
            this.offered = offered;
        }

        public List<String> offered()
        {
            return offered;
        }

        public List<String> picked()
        {
            return picked;
        }

        public boolean placed()
        {
            return spot != null;
        }

        public boolean talkedEnough()
        {
            return picked.size() >= 2;
        }

        public boolean gaveGift()
        {
            return gift;
        }

        public int citizenId()
        {
            return citizenId;
        }
    }

    /** A spot on offer: its id (bench, tavern, restaurant, townhall, here) and where it is. */
    public record Place(String id, BlockPos pos)
    {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Random RANDOM = new Random();
    private static boolean walkFailed;
    /** Whether the dates kept in the colonies' saves have been read back since the server started. */
    private static boolean restored;
    /** Note key prefix: a date in progress is kept in its colony's save under {@code date|<player>} (single-player audit SP-4). */
    static final String NOTE = "date|";

    private Dates()
    {
    }

    public static void clear()
    {
        SESSIONS.clear();
        restored = false;
    }

    // ---- saved with the world (single-player audit SP-4) --------------------------------------------------------------

    /**
     * A date's state as one note string: citizen;startHour;offered;picked;spot;place;gift. Prompt and place ids are
     * lower-case words, so ';' and ',' never occur in them. Pure, unit-tested.
     */
    static String encode(final int citizenId, final long startHour, final List<String> offered, final List<String> picked,
                         @Nullable final Long spot, final String place, final boolean gift)
    {
        return citizenId + ";" + startHour + ";" + String.join(",", offered) + ";" + String.join(",", picked) + ";"
            + (spot == null ? "-" : Long.toString(spot)) + ";" + place + ";" + (gift ? 1 : 0);
    }

    /** The fields of {@link #encode}, or null when the note is not one. Pure, unit-tested. */
    @Nullable
    static Object[] decode(@Nullable final String note)
    {
        if (note == null)
        {
            return null;
        }
        final String[] f = note.split(";", -1);
        if (f.length != 7)
        {
            return null;
        }
        try
        {
            final int citizen = Integer.parseInt(f[0]);
            final long start = Long.parseLong(f[1]);
            final List<String> offered = f[2].isEmpty() ? List.of() : List.of(f[2].split(","));
            final List<String> picked = f[3].isEmpty() ? List.of() : List.of(f[3].split(","));
            final Long spot = "-".equals(f[4]) ? null : Long.parseLong(f[4]);
            return new Object[] {citizen, start, offered, picked, spot, f[5], "1".equals(f[6])};
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }

    /** Writes the session into its colony's save (or removes it when {@code gone}). */
    private static void save(@Nullable final MinecraftServer server, final Session s, final boolean gone)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(s.colonyId, s.dimension);
        if (colony == null || colony.getWorld() == null || colony.getWorld().isClientSide())
        {
            return;
        }
        final RelationsService svc = RelationsService.of(colony);
        svc.book().setNote(NOTE + s.player, gone ? null : encode(s.citizenId, s.startHour, s.offered, s.picked,
            s.spot == null ? null : s.spot.asLong(), s.place, s.gift));
        svc.markDirty();
    }

    /** After a load: the dates kept in every colony's save become sessions again. */
    private static void restore()
    {
        restored = true;
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            if (colony.getWorld() == null || colony.getWorld().isClientSide())
            {
                continue;
            }
            final RelationsService svc = RelationsService.of(colony);
            for (final Map.Entry<String, String> e : svc.book().notes().entrySet())
            {
                if (!e.getKey().startsWith(NOTE))
                {
                    continue;
                }
                final UUID player;
                try
                {
                    player = UUID.fromString(e.getKey().substring(NOTE.length()));
                }
                catch (final IllegalArgumentException ex)
                {
                    continue;
                }
                final Object[] f = decode(e.getValue());
                if (f == null || SESSIONS.containsKey(player))
                {
                    continue;
                }
                @SuppressWarnings("unchecked") final Session s = new Session(player, colony.getDimension(), colony.getID(), (Integer) f[0],
                    (Long) f[1], new ArrayList<>((List<String>) f[2]));
                @SuppressWarnings("unchecked") final List<String> picked = (List<String>) f[3];
                s.picked.addAll(picked);
                s.spot = f[4] == null ? null : BlockPos.of((Long) f[4]);
                s.place = (String) f[5];
                s.gift = (Boolean) f[6];
                SESSIONS.put(player, s);
                ColonyRelations.LOGGER.info("[colonyrelations] date of {} with citizen {} in colony {} picked up after loading", player, s.citizenId, colony.getID());
            }
        }
    }

    private static void ensureRestored()
    {
        if (!restored)
        {
            restore();
        }
    }

    @Nullable
    public static Session of(final UUID player)
    {
        ensureRestored();
        return SESSIONS.get(player);
    }

    /** This player's date with this citizen, or null. */
    @Nullable
    public static Session with(final UUID player, final RelationsService svc, final int citizenId)
    {
        ensureRestored();
        final Session s = SESSIONS.get(player);
        return s != null && s.colonyId == svc.colony().getID() && s.dimension.equals(svc.colony().getDimension()) && s.citizenId == citizenId ? s : null;
    }

    private static boolean active(final Session s)
    {
        return SESSIONS.get(s.player) == s;
    }

    /** The invitation was accepted: the date starts, still without a spot. */
    public static Session start(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        end(player.getServer(), player.getUUID(), null);
        final List<String> offered = new ArrayList<>();
        RomanceRules.offer(RANDOM).forEach(p -> offered.add(p.id()));
        final Session s = new Session(player.getUUID(), svc.colony().getDimension(), svc.colony().getID(), citizen.getId(), svc.nowHour(), offered);
        SESSIONS.put(player.getUUID(), s);
        save(player.getServer(), s, false);
        return s;
    }

    // ---- where -------------------------------------------------------------------------------------------------------

    /** The spots this colony has (spec 6): nearest Date Bench, tavern, restaurant, Town Hall; "here" when there is none. */
    public static List<Place> places(final RelationsService svc, final ICitizenData citizen)
    {
        final IColony colony = svc.colony();
        final List<Place> out = new ArrayList<>();
        final BlockPos from = citizen.getEntity().map(AbstractEntityCitizen::blockPosition).orElse(colony.getCenter());
        final BlockPos bench = nearestBench(svc, from);
        if (bench != null)
        {
            out.add(new Place("bench", bench));
        }
        final IBuilding tavern = building(colony, "tavern");
        if (tavern != null)
        {
            out.add(new Place("tavern", tavern.getPosition()));
        }
        final IBuilding restaurant = building(colony, "restaurant");
        if (restaurant != null)
        {
            out.add(new Place("restaurant", restaurant.getPosition()));
        }
        final IBuilding townHall = colony.getServerBuildingManager().getTownHall();
        if (townHall != null)
        {
            out.add(new Place("townhall", townHall.getPosition()));
        }
        if (out.isEmpty())
        {
            out.add(new Place("here", from));
        }
        return out;
    }

    @Nullable
    private static IBuilding building(final IColony colony, final String kind)
    {
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (kind.equals("tavern") ? b.getBuildingType() == ModBuildings.tavern.get() : b.getBuildingType() == ModBuildings.cook.get())
            {
                return b;
            }
        }
        return null;
    }

    /** The nearest Date Bench this colony knows of; benches that are gone are forgotten on the way. */
    @Nullable
    private static BlockPos nearestBench(final RelationsService svc, final BlockPos from)
    {
        final Level level = svc.colony().getWorld();
        BlockPos best = null;
        for (final String key : new ArrayList<>(svc.book().marks().keySet()))
        {
            if (!key.startsWith("bench@"))
            {
                continue;
            }
            final BlockPos pos;
            try
            {
                pos = DateBenchBlock.fromKey(key);
            }
            catch (final RuntimeException e)
            {
                svc.book().clearMark(key);
                continue;
            }
            if (level.isLoaded(pos) && !level.getBlockState(pos).is(ModBlocks.DATE_BENCH.get()))
            {
                svc.book().clearMark(key);
                svc.markDirty();
                continue;
            }
            if (best == null || pos.distSqr(from) < best.distSqr(from))
            {
                best = pos;
            }
        }
        return best;
    }

    /** The player chose a spot: the citizen walks there. */
    public static boolean go(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final String placeId)
    {
        final Session s = with(player.getUUID(), svc, citizen.getId());
        if (s == null)
        {
            return false;
        }
        for (final Place p : places(svc, citizen))
        {
            if (p.id().equals(placeId))
            {
                s.spot = p.pos();
                s.place = p.id();
                save(player.getServer(), s, false);
                citizen.getEntity().ifPresent(entity -> walk(s, entity, player.getServer()));
                return true;
            }
        }
        return false;
    }

    private static void walk(final Session s, final AbstractEntityCitizen entity, final MinecraftServer server)
    {
        final BlockPos target = s.spot;
        if (target == null)
        {
            return;
        }
        s.walking = true;
        try
        {
            if (!(entity instanceof EntityCitizen citizen) || citizen.getCitizenJobHandler().getColonyJob() == null)
            {
                // As MineColonies' walk command does for citizens without a job.
                entity.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
                return;
            }
            final AIOneTimeEventTarget<IState> event = new AIOneTimeEventTarget<>((IStateSupplier<IState>) () -> {
                if (active(s) && !EntityNavigationUtils.walkToPos(citizen, target, 3, true))
                {
                    return citizen.getCitizenAI().getState();
                }
                if (active(s))
                {
                    final ServerPlayer player = server.getPlayerList().getPlayer(s.player);
                    if (player != null && player.level() == citizen.level() && player.distanceToSqr(citizen) < 16 * 16)
                    {
                        citizen.getLookControl().setLookAt(player, 30f, 30f);
                    }
                }
                return citizen.getCitizenAI().getState();
            })
            {
                @Override
                public boolean shouldRemove()
                {
                    return !active(s);
                }
            };
            citizen.getCitizenAI().addTransition(event);
        }
        catch (final RuntimeException | LinkageError e)
        {
            if (!walkFailed)
            {
                walkFailed = true;
                ColonyRelations.LOGGER.warn("[colonyrelations] could not send a citizen to a date spot; dates happen where the citizen stands", e);
            }
        }
    }

    // ---- the date itself -----------------------------------------------------------------------------------------------

    /**
     * The player picked a topic (spec 6). Applies its Romance and Tension to the citizen's feelings for the player; the
     * second topic completes the date (Trust if calm, Trust for coming through, first-date memory).
     *
     * @return how the topic went, or null when it is not on offer.
     */
    @Nullable
    public static RomanceRules.Fit topic(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final String promptId)
    {
        final Session s = with(player.getUUID(), svc, citizen.getId());
        final RomanceRules.Prompt prompt = RomanceRules.prompt(promptId);
        if (s == null || prompt == null || !s.offered.contains(promptId) || s.picked.contains(promptId) || s.talkedEnough())
        {
            return null;
        }
        final LifeTuning t = RelationsConfig.lifeTuning();
        final PartyRef c = PartyRef.citizen(svc.colony().getID(), citizen.getId());
        final PartyRef p = PartyRef.player(player.getUUID());
        final RomanceRules.Fit fit = prompt.fit(svc.traits(citizen.getId()));
        s.picked.add(promptId);
        save(player.getServer(), s, false);
        svc.modify(c, p, Stat.ROMANCE, RomanceRules.promptRomance(fit, t), Reason.of(LifeEngine.dateReason(fit)));
        final float tension = RomanceRules.promptTension(fit, t);
        if (tension > 0f)
        {
            svc.modify(c, p, Stat.TENSION, tension, Reason.of("colonyrelations:date_clash"));
        }
        if (s.talkedEnough())
        {
            completed(player, svc, citizen, t);
        }
        svc.touch(c, p);
        return fit;
    }

    private static void completed(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final LifeTuning t)
    {
        final PartyRef c = PartyRef.citizen(svc.colony().getID(), citizen.getId());
        final PartyRef p = PartyRef.player(player.getUUID());
        final boolean calm = svc.get(c, p).get(Stat.TENSION) <= t.dateMaxTension;
        svc.modify(c, p, Stat.TRUST, t.dateCompletedTrust + (calm ? t.dateTrust : 0f), Reason.of("colonyrelations:date"));
        final String first = "pfirstdate|" + player.getUUID() + "|" + citizen.getId();
        if (svc.book().mark(first, 0) == 0)
        {
            svc.book().setMark(first, 1);
            svc.remember(c, p, "colonyrelations:first_date", 1, false);
            svc.remember(p, c, "colonyrelations:first_date", 1, false);
        }
        svc.book().setMark(datedKey(player.getUUID(), citizen.getId()), svc.today());
        svc.markDirty();
        LifePaths.particles(svc, citizen.getId(), ParticleTypes.HEART, 5);
    }

    /** Mark key: the last day this player saw a date with this citizen through (Neglect's "plan a date" promise). */
    public static String datedKey(final UUID player, final int citizenId)
    {
        return "pdated|" + player + "|" + citizenId;
    }

    /** A gift on a date (spec 6): a loved one adds 5 Romance, once per date. Returns false when not on a date. */
    public static boolean noteGift(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final boolean loved)
    {
        final Session s = with(player.getUUID(), svc, citizen.getId());
        if (s == null || s.gift)
        {
            return false;
        }
        s.gift = true;
        save(player.getServer(), s, false);
        if (loved)
        {
            svc.modify(PartyRef.citizen(svc.colony().getID(), citizen.getId()), PartyRef.player(player.getUUID()), Stat.ROMANCE,
                RelationsConfig.lifeTuning().dateLovedGiftRomance, Reason.of("colonyrelations:date_gift"));
        }
        return true;
    }

    /** Ends this player's date, if any, and tells them why (null: no message). */
    public static void end(@Nullable final MinecraftServer server, final UUID player, @Nullable final String why)
    {
        ensureRestored();
        final Session s = SESSIONS.remove(player);
        if (s != null)
        {
            save(server, s, true);
        }
        if (s == null || server == null || why == null)
        {
            return;
        }
        final ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null)
        {
            online.displayClientMessage(Component.translatable("colonyrelations.date.ended." + why).withStyle(ChatFormatting.GRAY), true);
        }
    }

    /**
     * Once a second: dates end when their time is up (colony hours, so it stands still while the game is paused or
     * saved), the player walks away, or the citizen is gone. A date waits while its player or citizen is not loaded
     * yet, as right after loading a save; one picked up from the save sends its citizen walking again.
     */
    public static void tick(final MinecraftServer server)
    {
        ensureRestored();
        if (SESSIONS.isEmpty())
        {
            return;
        }
        final int hours = RelationsConfig.DATE_HOURS.get();
        for (final Session s : new ArrayList<>(SESSIONS.values()))
        {
            final IColony colony = IColonyManager.getInstance().getColonyByDimension(s.colonyId, s.dimension);
            final ServerPlayer player = server.getPlayerList().getPlayer(s.player);
            final ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(s.citizenId);
            final Optional<AbstractEntityCitizen> entity = citizen == null ? Optional.empty() : citizen.getEntity();
            if (colony == null || citizen == null)
            {
                end(server, s.player, player == null ? null : "gone");
            }
            else if (RelationsService.of(colony).nowHour() - s.startHour >= hours)
            {
                end(server, s.player, player == null ? null : "time");
            }
            else if (player == null || entity.isEmpty())
            {
                // Not loaded yet (just after a load) or the player is not in the world: the date waits.
                continue;
            }
            else if (player.level() != entity.get().level() || player.distanceToSqr(entity.get()) > 48 * 48)
            {
                end(server, s.player, "left");
            }
            else if (!s.walking && s.spot != null)
            {
                walk(s, entity.get(), server);
            }
        }
    }
}
