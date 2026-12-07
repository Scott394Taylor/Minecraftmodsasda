package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.ModItems;
import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.Kin;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.romance.PlayerMarriage;
import com.aexm.colonyrelations.core.romance.PlayerRomance;
import com.aexm.colonyrelations.core.RelationshipRecord;
import com.aexm.colonyrelations.core.life.LifeView.Person;
import com.aexm.colonyrelations.events.Effects;
import com.aexm.colonyrelations.events.EventService;
import com.aexm.colonyrelations.integration.Faiths;
import com.google.gson.JsonObject;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.util.Tuple;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The game side of the citizen life paths (spec section 5): runs {@link LifeEngine} once per in-game hour for each
 * active colony and does everything the pure rules cannot: chat announcements, the Wedding Ring, leader events,
 * the wedding itself, shared homes, births, deaths and timed moods. All MineColonies calls here are public API
 * except {@code LivingBuildingModule} (see {@link Housing}); the Phase 2 additions are listed in
 * docs/00-ground-truth.md.
 */
public final class LifePaths
{
    /** Hours of colony life handled per scheduler pass (one pass a second), so a time skip is caught up gently. */
    public static final int HOURS_PER_PASS = 6;
    private static final Random RANDOM = new Random();
    private static final Set<String> SEEN_THIS_SESSION = new HashSet<>();
    private static int failures;

    private LifePaths()
    {
    }

    public static void clear()
    {
        SEEN_THIS_SESSION.clear();
        failures = 0;
    }

    // ---- clock -------------------------------------------------------------------------------------------------------

    /** Called every second for every colony by the social scheduler. */
    public static void tick(final RelationsService svc)
    {
        if (failures >= 5)
        {
            return;
        }
        try
        {
            run(svc, HOURS_PER_PASS);
            failures = 0;
        }
        catch (final RuntimeException e)
        {
            failures++;
            ColonyRelations.LOGGER.error("[colonyrelations] life paths failed" + (failures >= 5 ? "; switching them off until the next restart" : ""), e);
        }
    }

    /**
     * Moves the colony clock ({@link LifeClock}) along with the world's and lives the hours that have passed on it,
     * at most {@code maxHours} per call.
     *
     * @return the number of hours processed.
     */
    public static int run(final RelationsService svc, final int maxHours)
    {
        final IColony colony = svc.colony();
        if (colony.getWorld() == null)
        {
            return 0;
        }
        final ColonyBook book = svc.book();
        final long world = Math.floorDiv(colony.getWorld().getDayTime(), 1000L);
        long clock = book.mark(LifeClock.CLOCK, Long.MIN_VALUE);
        final long seen = book.mark(LifeClock.SEEN, Long.MIN_VALUE);
        final boolean active = colony.isActive();
        if (clock == Long.MIN_VALUE || seen == Long.MIN_VALUE)
        {
            if (!active)
            {
                return 0;
            }
            // First run in this colony: the colony clock starts at the world's, so Phase 1's day stamps stay valid.
            // Children already here are marked as known, so they do not raise a late "new arrival" event.
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                if (c.isChild())
                {
                    book.setMark(LifeEngine.single("kid", c.getId()), 1);
                }
            }
            book.setMark("init", 1);
            book.setMark(LifeClock.CLOCK, world);
            book.setMark(LifeClock.SEEN, world);
            book.setMark(LifeClock.HOUR, world);
            svc.markDirty();
            return 0;
        }
        if (world != seen)
        {
            // An inactive colony's clock stands still (MineColonies does not simulate it either); so does it across a
            // clock change such as /time set.
            final long step = active ? LifeClock.step(seen, world) : 0;
            if (active && step == 0)
            {
                ColonyRelations.LOGGER.info("[colonyrelations] world clock moved by {} hours in one step; colony {} keeps its own count",
                    world - seen, colony.getID());
            }
            clock += step;
            book.setMark(LifeClock.CLOCK, clock);
            book.setMark(LifeClock.SEEN, world);
            svc.markDirty();
        }
        if (!active)
        {
            return 0;
        }
        final long owed = book.mark("skip", 0);
        if (owed > 0)
        {
            // /colonyrelations debug hours: the clock runs ahead a little each pass, so event windows opened on the
            // way still run out inside the skipped time.
            final long add = Math.min(owed, maxHours);
            clock += add;
            book.setMark(LifeClock.CLOCK, clock);
            if (owed - add > 0)
            {
                book.setMark("skip", owed - add);
            }
            else
            {
                book.clearMark("skip");
            }
            svc.markDirty();
        }
        if (SEEN_THIS_SESSION.add(colony.getDimension().location() + "|" + colony.getID()))
        {
            sweep(svc);
            // Happiness modifiers of ours are not saved by MineColonies (ground truth #6): put them back after a load.
            Moods.daily(svc, svc.today());
        }
        final long last = Math.min(clock, book.mark(LifeClock.HOUR, clock));
        final long to = Math.min(clock, last + maxHours);
        if (to <= last)
        {
            return 0;
        }
        final LifeTuning tuning = RelationsConfig.lifeTuning();
        final ServiceRelations rel = new ServiceRelations(svc);
        for (long h = last + 1; h <= to; h++)
        {
            final long day = LifeClock.dayOf(h);
            final int timeOfDay = LifeClock.timeOfDay(h, clock, world);
            final LifeEngine engine = new LifeEngine(snapshot(svc), rel, tuning, RANDOM, (signal, a, b) -> onSignal(svc, rel, signal, a, b, day));
            if (Math.floorMod(h, 24L) == 0)
            {
                engine.daily(day);
                daily(svc, rel, day);
                phase4(svc, engine, day);
            }
            Moods.hourly(svc, day);
            rings(svc, rel, day, Math.floorMod(h, 24L) == 0);
            if (timeOfDay == 7)
            {
                PlayerMarriage.morning(svc);
            }
            EventService.hourly(svc, h, timeOfDay);
            engine.hour(day, timeOfDay);
        }
        book.setMark(LifeClock.HOUR, to);
        svc.markDirty();
        return (int) (to - last);
    }

    /**
     * Once per session and colony: drops the records of citizens MineColonies no longer has. Deaths are handled when
     * they happen (CitizenDiedModEvent), but builds up to 0.1.1 never removed a dead citizen's records, so older saves
     * still hold some. Skipped while the colony lists no citizens at all.
     */
    private static void sweep(final RelationsService svc)
    {
        if (svc.colony().getCitizenManager().getCitizens().isEmpty())
        {
            return;
        }
        final List<Integer> gone = new ArrayList<>();
        for (final int id : svc.book().citizensMentioned())
        {
            if (svc.citizen(id) == null)
            {
                gone.add(id);
            }
        }
        for (final int id : gone)
        {
            svc.forgetCitizen(id);
        }
        if (!gone.isEmpty())
        {
            ColonyRelations.LOGGER.info("[colonyrelations] colony {}: dropped the records of {} citizens who are no longer in the colony: {}",
                svc.colony().getID(), gone.size(), gone);
        }
    }

    /** Debug: the colony lives this many extra hours, a few per second, without the world's clock moving. */
    public static void skip(final RelationsService svc, final int hours)
    {
        final ColonyBook book = svc.book();
        book.setMark("skip", book.mark("skip", 0) + Math.max(0, hours));
        svc.markDirty();
    }

    private static LifeView snapshot(final RelationsService svc)
    {
        final List<Person> people = new ArrayList<>();
        for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
        {
            people.add(new Person(c.getId(), c.isChild(), c.isFemale(), key(c.getWorkBuilding()), key(c.getHomeBuilding())));
        }
        return new LifeView()
        {
            @Override
            public List<Person> people()
            {
                return people;
            }

            @Override
            public boolean related(final int a, final int b)
            {
                final ICitizenData ca = svc.citizen(a);
                final ICitizenData cb = svc.citizen(b);
                return ca != null && cb != null && Kin.related(ca, cb);
            }
        };
    }

    @Nullable
    private static String key(@Nullable final IBuilding building)
    {
        return building == null ? null : building.getPosition().toShortString();
    }

    // ---- telling people ----------------------------------------------------------------------------------------------

    public static String name(final RelationsService svc, final int citizenId)
    {
        final ICitizenData data = svc.citizen(citizenId);
        return data == null ? "?" : data.getName();
    }

    public static String name(final RelationsService svc, final PartyRef party)
    {
        if (party.isCitizen())
        {
            return name(svc, party.citizenId());
        }
        final net.minecraft.server.MinecraftServer server = svc.colony().getWorld().getServer();
        final ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(party.playerId());
        if (player != null)
        {
            return player.getGameProfile().getName();
        }
        // Offline (the family tree, the Social tab): the server's profile cache knows the name.
        if (server != null && server.getProfileCache() != null)
        {
            return server.getProfileCache().get(party.playerId()).map(com.mojang.authlib.GameProfile::getName).orElse("?");
        }
        return "?";
    }

    /** A chat line to the colony's online players. */
    public static void say(final RelationsService svc, final String key, final Object... args)
    {
        if (!RelationsConfig.ANNOUNCE_LIFE.get())
        {
            return;
        }
        final Component line = Component.translatable(key, args).withStyle(ChatFormatting.LIGHT_PURPLE);
        for (final Player player : svc.colony().getMessagePlayerEntities())
        {
            player.sendSystemMessage(line);
        }
    }

    public static void particles(final RelationsService svc, final int citizenId, final ParticleOptions type, final int count)
    {
        final ICitizenData data = svc.citizen(citizenId);
        final AbstractEntityCitizen entity = data == null ? null : data.getEntity().orElse(null);
        if (entity != null && entity.isAlive() && entity.level() instanceof ServerLevel level)
        {
            level.sendParticles(type, entity.getX(), entity.getY() + 2.0, entity.getZ(), count, 0.4, 0.3, 0.4, 0.02);
        }
    }

    private static Map<String, String> couple(final int a, final int b)
    {
        final Map<String, String> roles = new HashMap<>();
        roles.put("a", "c:" + a);
        roles.put("b", "c:" + b);
        return roles;
    }

    private static PartyRef c(final RelationsService svc, final int id)
    {
        return PartyRef.citizen(svc.colony().getID(), id);
    }

    // ---- signals from the rules --------------------------------------------------------------------------------------

    private static void onSignal(final RelationsService svc, final ServiceRelations rel, final LifeSignal signal, final int a, final int b, final long day)
    {
        switch (signal)
        {
            case COURT_ACCEPTED -> say(svc, "colonyrelations.life.courting", name(svc, a), name(svc, b));
            case DATE ->
            {
                particles(svc, a, ParticleTypes.HEART, 2);
                particles(svc, b, ParticleTypes.HEART, 2);
            }
            case ARGUMENT ->
            {
                particles(svc, a, ParticleTypes.ANGRY_VILLAGER, 2);
                particles(svc, b, ParticleTypes.ANGRY_VILLAGER, 2);
            }
            case RING_WANTED ->
            {
                say(svc, "colonyrelations.life.ring_wanted", name(svc, a), name(svc, b));
                requestRing(svc);
            }
            case ENGAGED, ENGAGED_NO_RING ->
            {
                say(svc, signal == LifeSignal.ENGAGED ? "colonyrelations.life.engaged" : "colonyrelations.life.engaged_no_ring", name(svc, a), name(svc, b));
                EventService.fire(svc, ColonyRelations.MOD_ID + ":wedding_blessing", couple(a, b), Map.of(), day);
            }
            case DISPUTE -> EventService.fire(svc, ColonyRelations.MOD_ID + ":marital_dispute", couple(a, b), Map.of(), day);
            case RECONCILED ->
            {
                say(svc, "colonyrelations.life.reconciled", name(svc, a), name(svc, b));
                final ICitizenData ca = svc.citizen(a);
                final ICitizenData cb = svc.citizen(b);
                if (ca != null && cb != null && RelationsConfig.AUTO_HOUSING.get())
                {
                    Housing.unite(svc.colony(), ca, cb);
                }
            }
            case DIVORCED ->
            {
                say(svc, "colonyrelations.life.divorced", name(svc, a), name(svc, b));
                afterDivorce(svc, a, b, day);
            }
            default ->
            {
                // Refusals, breakups of a courtship and the end of grief are private: memories only.
            }
        }
    }

    // ---- the ring ----------------------------------------------------------------------------------------------------

    /**
     * Spec 5: "the proposer files a normal colony request for a Wedding Ring". The request is made by the Town Hall
     * building (a jobless citizen cannot file one: ICivilianData#createRequest goes through the work building), so it
     * shows up with the colony's other requests and a Blacksmith, a courier or the player can fill it. One open ring
     * request at a time. UNVERIFIED in game; if it cannot be filed the failure is logged and the proposal goes ahead
     * without a ring after ringWaitDays.
     */
    private static void requestRing(final RelationsService svc)
    {
        final IColony colony = svc.colony();
        if (!RelationsConfig.RING_REQUESTS.get() || ColonyStorage.count(colony, stack -> stack.is(ModItems.WEDDING_RING.get())) > 0)
        {
            return;
        }
        final IBuilding townHall = colony.getServerBuildingManager().getTownHall();
        if (townHall == null)
        {
            return;
        }
        try
        {
            for (final IRequest<?> open : townHall.getOpenRequests(-1))
            {
                if (open.getRequest() instanceof Stack wanted && wanted.getStack().is(ModItems.WEDDING_RING.get()))
                {
                    return;
                }
            }
            townHall.createRequest(new Stack(new ItemStack(ModItems.WEDDING_RING.get())), true);
        }
        catch (final RuntimeException e)
        {
            ColonyRelations.LOGGER.warn("[colonyrelations] could not file a Wedding Ring request; proposals will go ahead without one", e);
        }
    }

    /**
     * Hands a ring from the Town Hall or a warehouse to whoever waits for one. With ringlessProposals on (not the default)
     * the proposer gives up waiting after ringWaitDays; otherwise they wait, and the request is filed again once a day
     * in case it was cancelled.
     */
    private static void rings(final RelationsService svc, final ServiceRelations rel, final long day, final boolean newDay)
    {
        boolean waiting = false;
        for (final Map.Entry<String, Long> mark : new ArrayList<>(svc.book().marks().entrySet()))
        {
            if (!mark.getKey().startsWith("ring|"))
            {
                continue;
            }
            final String[] ids = mark.getKey().substring(5).split(">");
            final int a;
            final int b;
            try
            {
                a = Integer.parseInt(ids[0]);
                b = Integer.parseInt(ids[1]);
            }
            catch (final RuntimeException e)
            {
                svc.book().clearMark(mark.getKey());
                continue;
            }
            final String ok = LifeEngine.directed("ringok", a, b);
            if (svc.citizen(a) == null || svc.citizen(b) == null || rel.state(a, b) != RomanticState.COURTING)
            {
                svc.book().clearMark(mark.getKey());
                svc.book().clearMark(ok);
                svc.markDirty();
            }
            else if (rel.mark(ok, LifeEngine.RING_NONE) != LifeEngine.RING_HELD)
            {
                if (ColonyStorage.take(svc.colony(), stack -> stack.is(ModItems.WEDDING_RING.get()), 1))
                {
                    rel.setMark(ok, LifeEngine.RING_HELD);
                }
                else if (RelationsConfig.RINGLESS_PROPOSALS.get() && day - mark.getValue() >= RelationsConfig.RING_WAIT_DAYS.get())
                {
                    rel.setMark(ok, LifeEngine.RING_WITHOUT);
                }
                else
                {
                    waiting = true;
                }
            }
        }
        if (waiting && newDay)
        {
            requestRing(svc);
        }
    }

    // ---- daily -------------------------------------------------------------------------------------------------------

    private static void daily(final RelationsService svc, final ServiceRelations rel, final long day)
    {
        Moods.daily(svc, day);
        PlayerMarriage.daily(svc, day);
        com.aexm.colonyrelations.core.romance.Household.daily(svc, day);
        PlayerRomance.daily(svc, day);
        births(svc, day);
        nativePartners(svc, rel);
        for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
        {
            if (citizen.isChild())
            {
                continue;
            }
            final int a = citizen.getId();
            for (final int b : rel.known(a))
            {
                if (b <= a || svc.citizen(b) == null)
                {
                    continue;
                }
                final RomanticState state = rel.state(a, b);
                if (state == RomanticState.MARRIED)
                {
                    household(svc, a, b, day);
                }
                else if (state == RomanticState.SEPARATED)
                {
                    // Spec 5: separated spouses are at -5 happiness and -10% work speed.
                    for (final int id : new int[] {a, b})
                    {
                        Moods.happy(svc, id, "separated", -5f, 1, false, day);
                        Moods.speed(svc, id, "separated", -10f, 1, day);
                    }
                }
            }
        }
    }

    /** Spec 5, shared household: move in together if a home has room; otherwise -2 happiness a day and a petition. */
    private static void household(final RelationsService svc, final int a, final int b, final long day)
    {
        final ICitizenData ca = svc.citizen(a);
        final ICitizenData cb = svc.citizen(b);
        if (ca == null || cb == null)
        {
            return;
        }
        final ColonyBook book = svc.book();
        final String apart = LifeEngine.pair("apart", a, b);
        final String promise = LifeEngine.pair("promise", a, b);
        boolean together = Housing.together(ca, cb);
        if (!together && RelationsConfig.AUTO_HOUSING.get() && Housing.unite(svc.colony(), ca, cb))
        {
            together = true;
            say(svc, "colonyrelations.life.moved_in", ca.getName(), cb.getName());
        }
        if (together)
        {
            book.clearMark(apart);
            book.clearMark(promise);
            return;
        }
        long since = book.mark(apart, -1);
        if (since < 0)
        {
            since = day;
            book.setMark(apart, day);
        }
        Moods.happy(svc, a, "apart", -2f, 1, false, day);
        Moods.happy(svc, b, "apart", -2f, 1, false, day);
        final long promised = book.mark(promise, -1);
        if (promised >= 0)
        {
            if (day < promised)
            {
                return;
            }
            book.clearMark(promise);
            final UUID owner = svc.colony().getPermissions().getOwner();
            if (owner != null)
            {
                final Reason reason = Reason.of(ColonyRelations.MOD_ID + ":promise_broken");
                svc.modify(c(svc, a), PartyRef.player(owner), Stat.TRUST, -5f, reason);
                svc.modify(c(svc, b), PartyRef.player(owner), Stat.TRUST, -5f, reason);
            }
            say(svc, "colonyrelations.life.promise_broken", ca.getName(), cb.getName());
        }
        final String petition = LifeEngine.pair("petition", a, b);
        if (day - since >= 2 && book.mark(petition, -1) <= day)
        {
            book.setMark(petition, day + 7);
            EventService.fire(svc, ColonyRelations.MOD_ID + ":housing_petition", couple(a, b), Map.of(), day);
        }
        svc.markDirty();
    }

    /**
     * MineColonies already pairs the parents of every child as "partners" (ReproductionManager, ground truth #5).
     * Such a pair starts here as a courting couple instead of as strangers, once.
     */
    private static void nativePartners(final RelationsService svc, final ServiceRelations rel)
    {
        final Reason reason = Reason.of(ColonyRelations.MOD_ID + ":native_partner");
        for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
        {
            final ICitizenData partner = citizen.isChild() ? null : citizen.getPartner();
            if (partner == null || partner.isChild() || partner.getId() <= citizen.getId())
            {
                continue;
            }
            final int a = citizen.getId();
            final int b = partner.getId();
            final String seen = LifeEngine.pair("native", a, b);
            if (svc.book().mark(seen, 0) != 0)
            {
                continue;
            }
            svc.book().setMark(seen, 1);
            svc.markDirty();
            if (bonded(rel, a) || bonded(rel, b) || !svc.canRomance(c(svc, a), c(svc, b)))
            {
                continue;
            }
            for (final PartyRef[] dir : new PartyRef[][] {{c(svc, a), c(svc, b)}, {c(svc, b), c(svc, a)}})
            {
                raise(svc, dir[0], dir[1], Stat.FAMILIARITY, 40f, reason);
                raise(svc, dir[0], dir[1], Stat.AFFINITY, 30f, reason);
                raise(svc, dir[0], dir[1], Stat.TRUST, 40f, reason);
                raise(svc, dir[0], dir[1], Stat.ROMANCE, 50f, reason);
            }
            rel.setBond(a, b, RomanticState.COURTING);
        }
    }

    private static void raise(final RelationsService svc, final PartyRef from, final PartyRef to, final Stat stat, final float atLeast, final Reason reason)
    {
        if (svc.get(from, to).get(stat) < atLeast)
        {
            svc.setStat(from, to, stat, atLeast, reason);
        }
    }

    private static boolean bonded(final ServiceRelations rel, final int id)
    {
        for (final int other : rel.known(id))
        {
            if (rel.state(id, other).exclusive())
            {
                return true;
            }
        }
        return false;
    }

    // ---- Phase 4: leader events found once a day ---------------------------------------------------------------------

    /**
     * Love Triangle, Workplace Feud, Broken Engagement and Secret Admirer come from the rules ({@link LifeEngine#triggers});
     * Adoption Request and Rival Suitors need MineColonies data or a player and are found here.
     */
    private static void phase4(final RelationsService svc, final LifeEngine engine, final long day)
    {
        final UUID owner = svc.colony().getPermissions().getOwner();
        final LifeTuning t = RelationsConfig.lifeTuning();
        // Secret Admirer: "confides in leader" read as knowing the owner (Familiarity 10, the Acquaintance tier's line; ours).
        for (final LifeEngine.Trigger trig : engine.triggers(day, id -> owner != null
            && svc.get(c(svc, id), PartyRef.player(owner)).get(Stat.FAMILIARITY) >= 10f))
        {
            final Map<String, String> roles = couple(trig.a(), trig.b());
            final Map<String, String> data = new HashMap<>();
            if (trig.c() >= 0)
            {
                roles.put("target", "c:" + trig.c());
                data.put("name", name(svc, trig.c()));
            }
            EventService.fire(svc, ColonyRelations.MOD_ID + ":" + trig.event(), roles, data, day);
        }
        if (t.eventFrequency > 0)
        {
            adoptionRequest(svc, t, day);
            rivalSuitors(svc, engine, t, day);
        }
    }

    /** Spec 5 and event 10: a married couple is asked to take in a child who is orphaned or has no home. One a day. */
    private static void adoptionRequest(final RelationsService svc, final LifeTuning t, final long day)
    {
        final List<ICitizenData> kids = Family.adoptable(svc);
        if (kids.isEmpty())
        {
            return;
        }
        final List<int[]> couples = Family.marriedCouples(svc);
        for (final ICitizenData kid : kids)
        {
            final String kidKey = LifeEngine.single("adreq", kid.getId());
            if (svc.book().mark(kidKey, -1) > day)
            {
                continue;
            }
            int[] best = null;
            int bestKids = Integer.MAX_VALUE;
            for (final int[] couple : couples)
            {
                final ICitizenData a = svc.citizen(couple[0]);
                final ICitizenData b = svc.citizen(couple[1]);
                if (a == null || b == null || svc.book().mark(LifeEngine.pair("adcd", couple[0], couple[1]), -1) > day
                    || Kin.related(a, kid) || Kin.related(b, kid))
                {
                    continue;
                }
                final int children = a.getChildren().size() + b.getChildren().size();
                if (children < bestKids)
                {
                    best = couple;
                    bestKids = children;
                }
            }
            if (best == null)
            {
                return;
            }
            final long until = day + t.cooldown(t.adoptionCooldownDays);
            svc.book().setMark(kidKey, until);
            svc.book().setMark(LifeEngine.pair("adcd", best[0], best[1]), until);
            final Map<String, String> roles = couple(best[0], best[1]);
            roles.put("child", "c:" + kid.getId());
            EventService.fire(svc, ColonyRelations.MOD_ID + ":adoption_request", roles, Map.of("name", kid.getName()), day);
            return;
        }
    }

    /** Spec 6: "two parties courting one citizen": a player courts a citizen whom another citizen also wants. */
    private static void rivalSuitors(final RelationsService svc, final LifeEngine engine, final LifeTuning t, final long day)
    {
        for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
        {
            for (final RelationshipRecord r : svc.book().outgoing(c(svc, citizen.getId()).key()))
            {
                if (!r.toKey().startsWith("p:") || r.state() != RomanticState.COURTING)
                {
                    continue;
                }
                final UUID player;
                try
                {
                    player = UUID.fromString(r.toKey().substring(2));
                }
                catch (final IllegalArgumentException e)
                {
                    continue;
                }
                final String key = "rscd|" + player + "|" + citizen.getId();
                if (svc.book().mark(key, -1) > day)
                {
                    continue;
                }
                final int rival = engine.rivalFor(citizen.getId());
                if (rival < 0)
                {
                    continue;
                }
                svc.book().setMark(key, day + t.cooldown(t.triangleCooldownDays));
                final Map<String, String> roles = PlayerMarriage.personal(citizen.getId(), player);
                roles.put("b", "c:" + rival);
                EventService.fire(svc, ColonyRelations.MOD_ID + ":rival_suitors", roles, Map.of(), day);
            }
        }
    }

    /**
     * The {@code reassign} effect (Workplace Feud, Rival Suitors). "work": the citizen leaves their job the way
     * MineColonies' own fire button does it (HireFireMessage: IAssignsJob#removeCitizen on the work building's module),
     * so MineColonies may hire them somewhere else; "home": they move to another home with a free bed.
     */
    public static void reassign(final RelationsService svc, final int citizenId, final String what)
    {
        final ICitizenData data = svc.citizen(citizenId);
        if (data == null)
        {
            return;
        }
        boolean done = false;
        if ("home".equals(what))
        {
            done = Housing.moveAway(svc.colony(), data);
        }
        else
        {
            final IBuilding work = data.getWorkBuilding();
            if (work != null)
            {
                for (final IAssignsJob module : work.getModulesByType(IAssignsJob.class))
                {
                    if (module.hasAssignedCitizen(data))
                    {
                        data.setPaused(false);
                        done = module.removeCitizen(data);
                        break;
                    }
                }
            }
        }
        if (done)
        {
            say(svc, "home".equals(what) ? "colonyrelations.life.reassigned_home" : "colonyrelations.life.reassigned_work", data.getName());
        }
    }

    /** Secret Admirer: a asks b to court now; {@code force} means the matchmaking worked. */
    public static boolean court(final RelationsService svc, final int a, final int b, final boolean force, final long day)
    {
        final ServiceRelations rel = new ServiceRelations(svc);
        final LifeEngine engine = new LifeEngine(snapshot(svc), rel, RelationsConfig.lifeTuning(), RANDOM,
            (signal, x, y) -> onSignal(svc, rel, signal, x, y, day));
        return engine.askToCourt(a, b, day, force);
    }

    /**
     * Love Triangle, "ignore": a public fight. Each takes {@code damage} (never below 2 health: nobody dies of it), angry
     * particles, a bad memory both ways. Ours: the spec says "injuries" without a number.
     */
    public static void fight(final RelationsService svc, final int a, final int b, final float damage)
    {
        for (final int id : new int[] {a, b})
        {
            final ICitizenData data = svc.citizen(id);
            final AbstractEntityCitizen entity = data == null ? null : data.getEntity().orElse(null);
            if (entity != null && entity.isAlive() && entity.level() instanceof ServerLevel level && entity.getHealth() > damage + 2f)
            {
                entity.hurt(level.damageSources().generic(), damage);
            }
            particles(svc, id, ParticleTypes.ANGRY_VILLAGER, 5);
        }
        final ServiceRelations rel = new ServiceRelations(svc);
        rel.remember(a, b, "fought", -1, false);
        rel.remember(b, a, "fought", -1, false);
        say(svc, "colonyrelations.life.fight", name(svc, a), name(svc, b));
    }

    /** Phase 4 family tree: a citizen who died or left is kept with their family links (MineColonies drops them). */
    public static void recordDeparted(final RelationsService svc, final ICitizenData who, final int partner, final boolean left)
    {
        final Tuple<String, String> parents = who.getParents();
        // The partner's name too: ids are reused, so the family tree checks a living partner's name before linking.
        final ICitizenData spouse = partner > 0 ? svc.citizen(partner) : null;
        svc.book().addDeparted(new ColonyBook.Departed(who.getId(), who.getName(), svc.today(), who.isFemale(),
            parents == null || parents.getA() == null ? "" : parents.getA(), parents == null || parents.getB() == null ? "" : parents.getB(),
            List.copyOf(who.getChildren()), List.copyOf(who.getSiblings()), partner, spouse == null ? "" : spouse.getName(), left));
        svc.markDirty();
    }

    // ---- births ------------------------------------------------------------------------------------------------------

    /** MineColonies posts no birth event (ground truth #5), so new children are found by looking once a day. */
    private static void births(final RelationsService svc, final long day)
    {
        for (final ICitizenData child : svc.colony().getCitizenManager().getCitizens())
        {
            final String seen = LifeEngine.single("kid", child.getId());
            if (child.isChild() && svc.book().mark(seen, 0) == 0)
            {
                svc.book().setMark(seen, 1);
                svc.markDirty();
                born(svc, child, day);
            }
        }
    }

    @Nullable
    private static ICitizenData byName(final RelationsService svc, @Nullable final String name, final int notId)
    {
        if (name == null || name.isEmpty())
        {
            return null;
        }
        for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
        {
            if (c.getId() != notId && !c.isChild() && name.equals(c.getName()))
            {
                return c;
            }
        }
        return null;
    }

    /** Spec 5: a new child starts at Affinity 60 and Trust 70 with each parent; parents +8 happiness for 7 days. */
    private static void born(final RelationsService svc, final ICitizenData child, final long day)
    {
        final Tuple<String, String> names = child.getParents();
        final List<ICitizenData> parents = new ArrayList<>();
        if (names != null)
        {
            for (final String name : new String[] {names.getA(), names.getB()})
            {
                final ICitizenData parent = byName(svc, name, child.getId());
                if (parent != null && !parents.contains(parent))
                {
                    parents.add(parent);
                }
            }
        }
        if (parents.isEmpty())
        {
            return;
        }
        final Reason family = Reason.of(ColonyRelations.MOD_ID + ":family");
        final PartyRef kid = c(svc, child.getId());
        final Map<String, String> roles = new HashMap<>();
        for (int i = 0; i < parents.size(); i++)
        {
            final PartyRef parent = c(svc, parents.get(i).getId());
            for (final PartyRef[] dir : new PartyRef[][] {{kid, parent}, {parent, kid}})
            {
                svc.setStat(dir[0], dir[1], Stat.FAMILIARITY, 50f, family);
                svc.setStat(dir[0], dir[1], Stat.AFFINITY, 60f, family);
                svc.setStat(dir[0], dir[1], Stat.TRUST, 70f, family);
            }
            Moods.happy(svc, parents.get(i).getId(), "new_child", 8f, 7, false, day);
            roles.put(i == 0 ? "a" : "b", parent.key());
        }
        if (parents.size() == 2)
        {
            final PartyRef p0 = c(svc, parents.get(0).getId());
            final PartyRef p1 = c(svc, parents.get(1).getId());
            svc.remember(p0, p1, ColonyRelations.MOD_ID + ":new_child", 1, true);
            svc.remember(p1, p0, ColonyRelations.MOD_ID + ":new_child", 1, true);
        }
        roles.put("child", kid.key());
        EventService.fire(svc, ColonyRelations.MOD_ID + ":new_arrival", roles, Map.of("name", child.getName()), day);
    }

    // ---- weddings ----------------------------------------------------------------------------------------------------

    /** The ceremony itself, at the Town Hall at the wedding hour; then the blessing's effects (guests, loyalty...). */
    public static void wedding(final RelationsService svc, final Effects.Context ctx, final List<JsonObject> effects)
    {
        final PartyRef a = ctx.roles().get("a");
        final PartyRef b = ctx.roles().get("b");
        if (a == null || b == null || !a.isCitizen() || !b.isCitizen()
            || svc.state(a, b) != RomanticState.ENGAGED || !RelationsConfig.ENABLE_MARRIAGE.get())
        {
            return;
        }
        if (marry(svc, a.citizenId(), b.citizenId(), true))
        {
            Effects.apply(ctx, effects);
        }
    }

    /** The faith a couple marries in: the one both share, else null (a mixed couple marries as before; nothing forbids it). */
    static String weddingFaith(final String a, final String b)
    {
        return a != null && a.equals(b) ? a : null;
    }

    private static boolean marry(final RelationsService svc, final int a, final int b, final boolean ceremony)
    {
        final ICitizenData ca = svc.citizen(a);
        final ICitizenData cb = svc.citizen(b);
        final ServiceRelations rel = new ServiceRelations(svc);
        if (ca == null || cb == null || !rel.setBond(a, b, RomanticState.MARRIED))
        {
            return false;
        }
        final String memory = ceremony ? "wedding" : "eloped";
        rel.remember(a, b, memory, 1, true);
        rel.remember(b, a, memory, 1, true);
        rel.clearMark(LifeEngine.pair("engaged", a, b));
        if (RelationsConfig.PREFER_MARRIED_PARENTS.get())
        {
            // Ground truth #5: native births take the first parent's partner as second parent.
            for (final ICitizenData[] pair : new ICitizenData[][] {{ca, cb}, {cb, ca}})
            {
                final ICitizenData old = pair[0].getPartner();
                if (old != null && old.getId() != pair[1].getId() && old.getPartner() != null && old.getPartner().getId() == pair[0].getId())
                {
                    old.setPartner(0);
                }
                pair[0].setPartner(pair[1].getId());
            }
        }
        // Phase 5: clergy of the couple's shared faith officiate where their tradition's sources say so (Colony Nations).
        final Faiths.Officiant by = ceremony && RelationsConfig.CLERGY_RITES.get()
            ? Faiths.officiant(svc.colony(), Faiths.WEDDING, weddingFaith(Faiths.faith(ca.getUUID()), Faiths.faith(cb.getUUID()))) : null;
        if (by != null)
        {
            say(svc, "colonyrelations.life.wedding_officiated", ca.getName(), cb.getName(), Component.translatable(by.title()), by.name());
        }
        else
        {
            say(svc, ceremony ? "colonyrelations.life.wedding" : "colonyrelations.life.eloped", ca.getName(), cb.getName());
        }
        if (ceremony)
        {
            particles(svc, a, ParticleTypes.HEART, 12);
            particles(svc, b, ParticleTypes.HEART, 12);
            final IBuilding townHall = svc.colony().getServerBuildingManager().getTownHall();
            final BlockPos pos = by != null && by.pos() != null ? by.pos() : townHall == null ? null : townHall.getPosition();
            if (pos != null && svc.colony().getWorld() instanceof ServerLevel level)
            {
                level.sendParticles(ParticleTypes.CHERRY_LEAVES, pos.getX() + 0.5, pos.getY() + 3.0, pos.getZ() + 0.5, 60, 3.0, 1.5, 3.0, 0.0);
            }
        }
        if (RelationsConfig.AUTO_HOUSING.get() && !Housing.together(ca, cb) && Housing.unite(svc.colony(), ca, cb))
        {
            say(svc, "colonyrelations.life.moved_in", ca.getName(), cb.getName());
        }
        return true;
    }

    /**
     * A marriage without a ceremony and none of the wedding bonuses; each loses 10 Loyalty toward the leader. Since
     * Phase 4 an elopement raises the Elopement event (event 12) instead; this stays for datapacks that call it.
     */
    public static void elope(final RelationsService svc, final int a, final int b, @Nullable final UUID leader, final long day)
    {
        if (RelationsConfig.ENABLE_MARRIAGE.get() && marry(svc, a, b, false) && leader != null)
        {
            final Reason reason = Reason.of(ColonyRelations.MOD_ID + ":eloped");
            svc.modify(c(svc, a), PartyRef.player(leader), Stat.LOYALTY, -10f, reason);
            svc.modify(c(svc, b), PartyRef.player(leader), Stat.LOYALTY, -10f, reason);
        }
    }

    // ---- separation and divorce --------------------------------------------------------------------------------------

    /** The {@code state} effect and the debug command: sets a couple's state with its side effects. */
    public static boolean setState(final RelationsService svc, final int a, final int b, final RomanticState state, final long day)
    {
        final ServiceRelations rel = new ServiceRelations(svc);
        final boolean breakup = state == RomanticState.SEPARATED || state == RomanticState.DIVORCED;
        if (breakup && (!RelationsConfig.ENABLE_BREAKUPS.get() || !rel.state(a, b).exclusive()))
        {
            return false;
        }
        if (state == RomanticState.MARRIED)
        {
            return marry(svc, a, b, false);
        }
        if (!rel.setBond(a, b, state))
        {
            return false;
        }
        if (state == RomanticState.SEPARATED)
        {
            rel.setMark(LifeEngine.pair("sep", a, b), day);
            rel.remember(a, b, "separated", -1, false);
            rel.remember(b, a, "separated", -1, false);
            say(svc, "colonyrelations.life.separated", name(svc, a), name(svc, b));
            final ICitizenData ca = svc.citizen(a);
            final ICitizenData cb = svc.citizen(b);
            if (ca != null && cb != null && RelationsConfig.AUTO_HOUSING.get())
            {
                Housing.split(svc.colony(), ca, cb);
            }
        }
        else if (state == RomanticState.DIVORCED)
        {
            rel.setMark(LifeEngine.pair("divorced", a, b), day);
            say(svc, "colonyrelations.life.divorced", name(svc, a), name(svc, b));
            afterDivorce(svc, a, b, day);
        }
        return true;
    }

    /** Spec 5: children of divorce are at -6 happiness for a while; the native partner link is cleared. */
    private static void afterDivorce(final RelationsService svc, final int a, final int b, final long day)
    {
        final ICitizenData ca = svc.citizen(a);
        final ICitizenData cb = svc.citizen(b);
        if (ca == null || cb == null)
        {
            return;
        }
        if (RelationsConfig.PREFER_MARRIED_PARENTS.get())
        {
            if (ca.getPartner() != null && ca.getPartner().getId() == b)
            {
                ca.setPartner(0);
            }
            if (cb.getPartner() != null && cb.getPartner().getId() == a)
            {
                cb.setPartner(0);
            }
        }
        for (final int childId : ca.getChildren())
        {
            final ICitizenData child = svc.citizen(childId);
            if (child != null && child.isChild() && cb.getChildren().contains(childId))
            {
                Moods.happy(svc, childId, "divorce_child", -6f, 5, false, day);
            }
        }
    }

    // ---- death and departure -----------------------------------------------------------------------------------------

    /**
     * Spec 5, grief. Called from MineColonies' CitizenDiedModEvent, at which point the citizen's data is already out
     * of the colony but our records still exist. They are read raw from the save: the normal read path would treat
     * the dead citizen as unknown and blank the marriage before we saw it.
     */
    public static void onDeath(final RelationsService svc, final ICitizenData dead)
    {
        final long day = svc.today();
        final ColonyBook book = svc.book();
        final String deadKey = "c:" + dead.getId();
        final Set<Integer> mourners = new HashSet<>(dead.getChildren());
        int widowed = -1;
        for (final RelationshipRecord rec : book.outgoing(deadKey))
        {
            if (rec.toKey().startsWith("p:") && rec.state().exclusive())
            {
                try
                {
                    PlayerMarriage.onDeath(svc, dead, UUID.fromString(rec.toKey().substring(2)), rec.state());
                }
                catch (final IllegalArgumentException ignored)
                {
                    // Not a player key after all.
                }
                continue;
            }
            if (!rec.toKey().startsWith("c:"))
            {
                continue;
            }
            final int other = ColonyBook.citizenId(rec.toKey());
            if (rec.state() == RomanticState.MARRIED)
            {
                widowed = other;
            }
            final RelationshipRecord back = book.find(rec.toKey(), deadKey);
            if (back != null && back.get(Stat.AFFINITY) >= 60f && back.get(Stat.TRUST) >= 50f)
            {
                mourners.add(other);
            }
        }
        final ICitizenData nativePartner = dead.getPartner();
        recordDeparted(svc, dead, widowed >= 0 ? widowed : nativePartner == null ? 0 : nativePartner.getId(), false);
        for (final int id : mourners)
        {
            if (id != widowed && svc.citizen(id) != null)
            {
                // "Children and Close Friends get smaller versions."
                Moods.happy(svc, id, "grief", -6f, 5, true, day);
            }
        }
        final ICitizenData spouse = widowed < 0 ? null : svc.citizen(widowed);
        if (spouse == null)
        {
            return;
        }
        final int griefDays = RelationsConfig.GRIEF_DAYS.get();
        book.setMark(LifeEngine.single("widowed", widowed), day);
        Moods.happy(svc, widowed, "grief", -15f, griefDays, true, day);
        Moods.speed(svc, widowed, "grief", -20f, 3, day);
        if (RelationsConfig.PREFER_MARRIED_PARENTS.get())
        {
            spouse.setPartner(0);
        }
        final Map<String, String> roles = new HashMap<>();
        roles.put("a", "c:" + widowed);
        final PartyRef me = c(svc, widowed);
        IRelationship best = null;
        for (final IRelationship r : svc.recordsOf(me))
        {
            if (r.to().isCitizen() && r.to().citizenId() != dead.getId() && svc.citizen(r.to().citizenId()) != null
                && r.tier().atLeast(Tier.CLOSE_FRIEND) && (best == null || r.get(Stat.AFFINITY) > best.get(Stat.AFFINITY)))
            {
                best = r;
            }
        }
        if (best != null)
        {
            roles.put("confidant", best.to().key());
        }
        svc.markDirty();
        // Phase 5: the dead citizen's faith, read now while Colony Nations still knows them, for the funeral's officiant.
        final Map<String, String> data = new HashMap<>();
        data.put("name", dead.getName());
        final String faith = Faiths.faith(dead.getUUID());
        if (faith != null)
        {
            data.put("faith", faith);
        }
        EventService.fire(svc, ColonyRelations.MOD_ID + ":grief", roles, data, day);
        inheritance(svc, dead, widowed, day);
    }

    /**
     * Event 15, Inheritance Dispute: a married citizen dies leaving a spouse and grown children. Roles: a the spouse,
     * b the eldest heir (lowest id), heir0, heir1... every adult child. Ids are reused by MineColonies, so a child id
     * only counts when that citizen still names the dead one as a parent.
     */
    private static void inheritance(final RelationsService svc, final ICitizenData dead, final int spouse, final long day)
    {
        final List<Integer> heirs = new ArrayList<>();
        for (final int childId : dead.getChildren())
        {
            final ICitizenData child = svc.citizen(childId);
            final Tuple<String, String> parents = child == null ? null : child.getParents();
            if (child != null && !child.isChild() && childId != spouse && parents != null
                && (dead.getName().equals(parents.getA()) || dead.getName().equals(parents.getB())))
            {
                heirs.add(childId);
            }
        }
        if (heirs.isEmpty())
        {
            return;
        }
        heirs.sort(Integer::compare);
        final Map<String, String> roles = new HashMap<>();
        roles.put("a", "c:" + spouse);
        roles.put("b", "c:" + heirs.get(0));
        for (int i = 0; i < heirs.size(); i++)
        {
            roles.put("heir" + i, "c:" + heirs.get(i));
        }
        EventService.fire(svc, ColonyRelations.MOD_ID + ":inheritance_dispute", roles, Map.of("name", dead.getName()), day);
    }

    /**
     * The {@code depart} effect: the citizen leaves the colony for good. The same calls MineColonies makes when a
     * citizen dies (EntityCitizen#die: job.onRemoval, CitizenManager#removeCivilian), without the death; the entity
     * is discarded. UNVERIFIED in game.
     */
    public static void depart(final RelationsService svc, final int citizenId)
    {
        final ICitizenData data = svc.citizen(citizenId);
        if (data == null)
        {
            return;
        }
        final String name = data.getName();
        final ICitizenData partner = data.getPartner();
        recordDeparted(svc, data, partner == null ? 0 : partner.getId(), true);
        final AbstractEntityCitizen entity = data.getEntity().orElse(null);
        if (data.getJob() != null)
        {
            data.getJob().onRemoval();
        }
        svc.colony().getCitizenManager().removeCivilian(data);
        if (entity != null)
        {
            entity.remove(Entity.RemovalReason.DISCARDED);
        }
        svc.forgetCitizen(citizenId);
        say(svc, "colonyrelations.life.departed", name);
    }
}
