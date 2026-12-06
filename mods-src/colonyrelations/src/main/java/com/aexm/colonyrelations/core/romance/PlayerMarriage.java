package com.aexm.colonyrelations.core.romance;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.ColonyBook;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.RelationshipRecord;
import com.aexm.colonyrelations.core.SocialService;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.life.LifeTuning;
import com.aexm.colonyrelations.core.life.Moods;
import com.aexm.colonyrelations.events.EventService;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's engagement and marriage (spec 6): the wedding, what being married gives (spouse +10% work speed and +2
 * happiness while Romance &gt; 60, Settled Leader, Steward, +25% Loyalty from the spouse's family) and what it asks
 * (attention, faithfulness, being around). Server side.
 */
public final class PlayerMarriage
{
    public static final String WEDDING = "player_wedding";

    private PlayerMarriage()
    {
    }

    private static PartyRef c(final RelationsService svc, final int id)
    {
        return PartyRef.citizen(svc.colony().getID(), id);
    }

    @Nullable
    private static ServerPlayer online(final RelationsService svc, final UUID player)
    {
        final MinecraftServer server = svc.colony().getWorld().getServer();
        return server == null ? null : server.getPlayerList().getPlayer(player);
    }

    private static void tell(final RelationsService svc, final UUID player, final Component line)
    {
        final ServerPlayer p = online(svc, player);
        if (p != null)
        {
            p.sendSystemMessage(line);
        }
    }

    // ---- the wedding -------------------------------------------------------------------------------------------------

    /** After a yes: the wedding is the next day at weddingHour, at the Town Hall. */
    public static void schedule(final RelationsService svc, final UUID player, final int citizenId)
    {
        final Map<String, String> roles = new HashMap<>();
        roles.put("a", c(svc, citizenId).key());
        roles.put("player", PartyRef.player(player).key());
        svc.book().scheduled().removeIf(s -> s.kind().equals(WEDDING) && s.roles().equals(roles));
        svc.book().scheduled().add(new ColonyBook.Scheduled(svc.today() + 1, WEDDING, roles, Map.of()));
        svc.markDirty();
    }

    public static void cancel(final RelationsService svc, final UUID player, final int citizenId)
    {
        svc.book().scheduled().removeIf(s -> s.kind().equals(WEDDING) && PartyRef.player(player).key().equals(s.roles().get("player"))
            && c(svc, citizenId).key().equals(s.roles().get("a")));
        svc.markDirty();
    }

    /**
     * The wedding (scheduled item). Spouse +10 happiness for 5 days; the spouse's friends and family +3 for 5 days and
     * +5 Affinity toward the player; a colony owner who marries becomes a Settled Leader (+1 happiness for everyone,
     * 30 days). The numbers for the player's own wedding are ours: the spec gives them only for citizens' weddings.
     */
    public static void wedding(final RelationsService svc, final Map<String, String> roleKeys, final long day)
    {
        final String citizenKey = roleKeys.get("a");
        final String playerKey = roleKeys.get("player");
        if (citizenKey == null || playerKey == null || !citizenKey.startsWith("c:") || !playerKey.startsWith("p:"))
        {
            return;
        }
        final PartyRef cp = PartyRef.fromKey(svc.colony().getID(), citizenKey);
        final PartyRef pp = PartyRef.fromKey(svc.colony().getID(), playerKey);
        final ICitizenData spouse = svc.citizen(cp.citizenId());
        if (spouse == null || svc.state(cp, pp) != RomanticState.ENGAGED || !svc.setState(cp, pp, RomanticState.MARRIED, true))
        {
            return;
        }
        svc.remember(cp, pp, "colonyrelations:wedding", 1, true);
        svc.remember(pp, cp, "colonyrelations:wedding", 1, true);
        Moods.happy(svc, spouse.getId(), "wedding", 10f, 5, false, day);
        for (final int guest : guests(svc, spouse))
        {
            Moods.happy(svc, guest, "wedding_guest", 3f, 5, false, day);
            svc.modify(c(svc, guest), pp, Stat.AFFINITY, 5f, Reason.of("colonyrelations:player_wedding"));
        }
        final boolean leader = pp.playerId().equals(svc.colony().getPermissions().getOwner());
        if (leader)
        {
            for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
            {
                Moods.happy(svc, citizen.getId(), "settled_leader", 1f, 30, false, day);
            }
        }
        svc.book().setMark(SocialService.lastActionKey(pp.playerId(), spouse.getId()), day);
        svc.book().setMark(Household.weddingDayKey(pp.playerId()), day);
        svc.markDirty();
        LifePaths.particles(svc, spouse.getId(), ParticleTypes.HEART, 8);
        LifePaths.say(svc, "colonyrelations.life.player_wedding", LifePaths.name(svc, pp), spouse.getName());
        if (leader)
        {
            tell(svc, pp.playerId(), Component.translatable("colonyrelations.marriage.settled_leader").withStyle(ChatFormatting.GOLD));
        }
        tell(svc, pp.playerId(), Component.translatable("colonyrelations.marriage.benefits", spouse.getName()).withStyle(ChatFormatting.GOLD));
    }

    /** The spouse's friends and family: related citizens and those who count them as a Friend or closer. */
    private static List<Integer> guests(final RelationsService svc, final ICitizenData spouse)
    {
        final List<Integer> out = new ArrayList<>();
        for (final ICitizenData other : svc.colony().getCitizenManager().getCitizens())
        {
            if (other.getId() == spouse.getId())
            {
                continue;
            }
            final Tier tier = svc.tier(c(svc, other.getId()), c(svc, spouse.getId()));
            if (other.isRelatedTo(spouse) || spouse.isRelatedTo(other) || (!tier.negative() && tier.atLeast(Tier.FRIEND)))
            {
                out.add(other.getId());
            }
        }
        return out;
    }

    // ---- married life ------------------------------------------------------------------------------------------------

    /** Players married to a citizen of this colony, with that citizen's id. */
    public static Map<UUID, Integer> spouses(final RelationsService svc)
    {
        final Map<UUID, Integer> out = new HashMap<>();
        for (final RelationshipRecord r : allToPlayers(svc))
        {
            if (r.state() == RomanticState.MARRIED && r.fromKey().startsWith("c:") && svc.citizen(ColonyBook.citizenId(r.fromKey())) != null)
            {
                out.put(UUID.fromString(r.toKey().substring(2)), ColonyBook.citizenId(r.fromKey()));
            }
        }
        return out;
    }

    private static List<RelationshipRecord> allToPlayers(final RelationsService svc)
    {
        final List<RelationshipRecord> out = new ArrayList<>();
        for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
        {
            for (final RelationshipRecord r : svc.book().outgoing(c(svc, citizen.getId()).key()))
            {
                if (r.toKey().startsWith("p:"))
                {
                    out.add(r);
                }
            }
        }
        return out;
    }

    /** Is this citizen married to a player? Their family's Loyalty gains toward that player count 25% more (spec 6). */
    public static boolean familyOfSpouse(final RelationsService svc, final ICitizenData citizen, final UUID player)
    {
        final Integer spouseId = spouses(svc).get(player);
        if (spouseId == null || spouseId == citizen.getId())
        {
            return false;
        }
        final ICitizenData spouse = svc.citizen(spouseId);
        return spouse != null && (spouse.isRelatedTo(citizen) || citizen.isRelatedTo(spouse));
    }

    /**
     * Once a colony day: the married couple's upkeep. While the spouse's Romance is above 60: +2 happiness and +10% work
     * speed (walking speed: the only speed MineColonies lets an addon change, ground truth #7). No social action for
     * neglectDays: -3 Romance a day and a Neglect event. The player away from the colony for awayDays: -1 happiness a
     * day, growing to -5 (the cap is ours).
     */
    public static void daily(final RelationsService svc, final long day)
    {
        final LifeTuning t = RelationsConfig.lifeTuning();
        for (final Map.Entry<UUID, Integer> e : spouses(svc).entrySet())
        {
            final UUID player = e.getKey();
            final int spouse = e.getValue();
            final PartyRef cp = c(svc, spouse);
            final PartyRef pp = PartyRef.player(player);
            if (svc.get(cp, pp).get(Stat.ROMANCE) > 60f)
            {
                Moods.happy(svc, spouse, "player_spouse", 2f, 1, false, day);
                Moods.speed(svc, spouse, "player_spouse", 10f, 1, day);
            }
            final String lastKey = SocialService.lastActionKey(player, spouse);
            final long last = svc.book().mark(lastKey, -1);
            if (last < 0)
            {
                svc.book().setMark(lastKey, day);
            }
            else if (day - last >= t.neglectDays && svc.book().mark(pauseKey(player, spouse), -1) < day)
            {
                svc.modify(cp, pp, Stat.ROMANCE, t.neglectRomance, Reason.of("colonyrelations:neglected"));
                final String fired = "pneglectfired|" + player + "|" + spouse;
                if (day - svc.book().mark(fired, -1000) >= t.neglectDays)
                {
                    svc.book().setMark(fired, day);
                    EventService.fire(svc, ColonyRelations.MOD_ID + ":neglect", personal(spouse, player), Map.of(), day);
                }
            }
            final long seen = svc.book().mark(seenKey(player), -1);
            if (seen < 0)
            {
                svc.book().setMark(seenKey(player), day);
            }
            else if (day - seen >= RelationsConfig.AWAY_DAYS.get())
            {
                final float missing = -Math.min(5f, day - seen - RelationsConfig.AWAY_DAYS.get() + 1f);
                Moods.happy(svc, spouse, "missing_you", missing, 1, false, day);
            }
        }
        svc.markDirty();
    }

    /** Roles of a personal event about this spouse and this player. */
    public static Map<String, String> personal(final int citizenId, final UUID player)
    {
        final Map<String, String> roles = new HashMap<>();
        roles.put("a", "c:" + citizenId);
        roles.put("player", PartyRef.player(player).key());
        return roles;
    }

    public static String pauseKey(final UUID player, final int citizenId)
    {
        return "pneglect|" + player + "|" + citizenId;
    }

    public static String seenKey(final UUID player)
    {
        return "pseen|" + player;
    }

    public static String stewardKey(final UUID player)
    {
        return "steward|" + player;
    }

    /** Every second: a player standing inside the colony has been seen there today. */
    public static void seen(final RelationsService svc, final ServerPlayer player)
    {
        final String key = seenKey(player.getUUID());
        final long today = svc.today();
        if (svc.book().mark(key, -1) != today)
        {
            svc.book().setMark(key, today);
            svc.markDirty();
        }
    }

    // ---- Steward -----------------------------------------------------------------------------------------------------

    /**
     * Spec 6, Steward: each morning a spouse who is the player's Steward tells them the colony's most urgent problem.
     * The spec's "+5% builder delivery speed" has no supported hook in MineColonies, so it is not in this build
     * (docs/phase-3-report.md).
     */
    public static void morning(final RelationsService svc)
    {
        if (!RelationsConfig.STEWARD_REPORTS.get())
        {
            return;
        }
        for (final Map.Entry<UUID, Integer> e : spouses(svc).entrySet())
        {
            final ServerPlayer player = online(svc, e.getKey());
            final ICitizenData spouse = svc.citizen(e.getValue());
            if (player == null || spouse == null || svc.book().mark(stewardKey(e.getKey()), -1) != e.getValue())
            {
                continue;
            }
            player.sendSystemMessage(Component.translatable("colonyrelations.steward.report", spouse.getName(), urgent(svc.colony()))
                .withStyle(ChatFormatting.AQUA));
        }
    }

    /** The colony's most urgent problem, most urgent first: a raid, the sick, the homeless, the unhappy, the jobless. */
    public static MutableComponent urgent(final IColony colony)
    {
        if (colony.getRaiderManager().isRaided())
        {
            return Component.translatable("colonyrelations.steward.raid");
        }
        int sick = 0;
        int homeless = 0;
        int unhappy = 0;
        int jobless = 0;
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (c.getCitizenDiseaseHandler().isSick())
            {
                sick++;
            }
            if (c.getHomeBuilding() == null)
            {
                homeless++;
            }
            if (c.getCitizenHappinessHandler().getHappiness(colony, c) < 4)
            {
                unhappy++;
            }
            if (!c.isChild() && c.getJob() == null)
            {
                jobless++;
            }
        }
        if (sick > 0)
        {
            return Component.translatable("colonyrelations.steward.sick", sick);
        }
        if (homeless > 0)
        {
            return Component.translatable("colonyrelations.steward.homeless", homeless);
        }
        if (unhappy > 0)
        {
            return Component.translatable("colonyrelations.steward.unhappy", unhappy);
        }
        if (jobless > 0)
        {
            return Component.translatable("colonyrelations.steward.jobless", jobless);
        }
        return Component.translatable("colonyrelations.steward.fine");
    }

    // ---- faithfulness ------------------------------------------------------------------------------------------------

    /**
     * Spec 6: flirting with someone else within jealousyRange of the spouse costs 10 of the spouse's Trust, adds Tension
     * (ours: +15, +30 if Jealous) and raises a Jealousy event. While the player keeps a "promise distance" (Jealousy event), each breach costs 20 Trust and a
     * Broken Promise memory instead.
     */
    public static void flirted(final ServerPlayer player, final RelationsService flirtSvc, final ICitizenData flirtedWith)
    {
        final PlayerBonds.Bond bond = PlayerBonds.spouseOf(player.getUUID());
        if (bond == null || (bond.svc() == flirtSvc && bond.citizenId() == flirtedWith.getId()))
        {
            return;
        }
        final RelationsService svc = bond.svc();
        final ICitizenData spouse = svc.citizen(bond.citizenId());
        final Optional<AbstractEntityCitizen> entity = spouse == null ? Optional.empty() : spouse.getEntity();
        final int range = RelationsConfig.JEALOUSY_RANGE.get();
        if (entity.isEmpty() || entity.get().level() != player.level() || entity.get().distanceToSqr(player) > (double) range * range)
        {
            return;
        }
        final PartyRef cp = bond.citizen();
        final PartyRef pp = PartyRef.player(player.getUUID());
        final long day = svc.today();
        final String promise = promiseKey(player.getUUID());
        if (svc.book().mark(promise, -1) >= day)
        {
            svc.modify(cp, pp, Stat.TRUST, -20f, Reason.of("colonyrelations:broken_promise"));
            svc.remember(cp, pp, "colonyrelations:broken_promise", -1, false);
            player.displayClientMessage(Component.translatable("colonyrelations.marriage.promise_broken", spouse.getName()).withStyle(ChatFormatting.RED), false);
            return;
        }
        svc.modify(cp, pp, Stat.TRUST, -10f, Reason.of("colonyrelations:jealous"));
        // Spec 2 lists jealousy as a source of Tension and the Jealous trait as "Tension spikes"; the spec gives no number,
        // so +15 (+30 for a Jealous spouse) is ours. The Jealousy event's "reassure" answer takes 30 off again.
        svc.modify(cp, pp, Stat.TENSION, svc.traits(spouse.getId()).contains(Trait.JEALOUS) ? 30f : 15f, Reason.of("colonyrelations:jealous"));
        EventService.fire(svc, ColonyRelations.MOD_ID + ":jealousy", personal(spouse.getId(), player.getUUID()),
            Map.of("name", flirtedWith.getName()), day);
    }

    /** Mark key: the last day of this player's promise to keep their distance (Jealousy event). */
    public static String promiseKey(final UUID player)
    {
        return "pdist|" + player;
    }

    // ---- loss --------------------------------------------------------------------------------------------------------

    /**
     * Spec 6: the death of a player's spouse. The colony mourns with its leader (-3 happiness for 5 days). The spec's
     * Grief event is written for a grieving citizen (leave, work), so for a player it becomes this notice and the
     * colony's mood; an engagement or courtship simply ends.
     */
    public static void onDeath(final RelationsService svc, final ICitizenData dead, final UUID player, final RomanticState state)
    {
        final long day = svc.today();
        Dates.end(svc.colony().getWorld().getServer(), player, null);
        cancel(svc, player, dead.getId());
        if (state == RomanticState.MARRIED)
        {
            for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
            {
                if (citizen.getId() != dead.getId())
                {
                    Moods.happy(svc, citizen.getId(), "leader_grief", -3f, 5, true, day);
                }
            }
            svc.book().clearMark(stewardKey(player));
        }
        tell(svc, player, Component.translatable(state == RomanticState.MARRIED ? "colonyrelations.marriage.widowed" : "colonyrelations.marriage.partner_died",
            dead.getName()).withStyle(ChatFormatting.GRAY));
        svc.markDirty();
    }
}
