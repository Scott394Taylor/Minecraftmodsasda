package com.aexm.colonyrelations.core.romance;

import com.aexm.colonyrelations.ModItems;
import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.content.GiftTaste;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.RelationshipRecord;
import com.aexm.colonyrelations.core.SocialAction;
import com.aexm.colonyrelations.core.SocialService;
import com.aexm.colonyrelations.core.life.LifeEngine;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.life.LifeTuning;
import com.aexm.colonyrelations.core.life.Moods;
import com.aexm.colonyrelations.core.life.RomanceRules;
import com.aexm.colonyrelations.network.DialogueRequestPayload;
import com.aexm.colonyrelations.network.DialogueViewPayload;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IVisitorData;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * The dialogue window's server side (spec 6 and 10): the player's answers, including the romance steps, which follow
 * the same {@link RomanceRules} as citizens courting each other. Every answer is re-checked here: permission, range,
 * the daily action limit, the rules, cooldowns, and RomanceGate (adults only, never configurable) inside
 * RelationsService.
 */
public final class PlayerRomance
{
    private static Random random = new Random();

    private PlayerRomance()
    {
    }

    /** What an answer produced: the citizen's reply and the page to show next. */
    private record Outcome(@Nullable Component line, String page)
    {
    }

    /**
     * In-game tests only: replaces the dice behind flirts, dates, courting and proposals, so a scripted courtship is not
     * left to chance (src/gametest, PlayerRomanceGameTests). Never called by the mod itself.
     */
    public static void useRandom(final Random dice)
    {
        random = dice;
    }

    // ---- entry -------------------------------------------------------------------------------------------------------

    public static void handle(final ServerPlayer player, final DialogueRequestPayload request)
    {
        ICitizenData citizen = null;
        IColony colony = null;
        if (request.entityId() >= 0)
        {
            final Entity entity = player.serverLevel().getEntity(request.entityId());
            // Colony citizens only: tavern visitors (IVisitorData) are not part of the colony's relationships.
            if (entity instanceof AbstractEntityCitizen ec && ec.getCitizenData() != null && !(ec.getCitizenData() instanceof IVisitorData))
            {
                citizen = ec.getCitizenData();
                colony = citizen.getColony();
                if (colony != null && !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
                {
                    colony = null;
                }
            }
        }
        else
        {
            colony = SocialService.colony(player, request.colonyId(), request.dimension());
            citizen = colony == null ? null : colony.getCitizenManager().getCivilian(request.citizenId());
        }
        if (colony == null || citizen == null)
        {
            return;
        }
        final RelationsService svc = RelationsService.of(colony);
        final String response = request.response();
        final Outcome outcome;
        if (response.isEmpty())
        {
            outcome = new Outcome(opener(player, svc, citizen), Dates.with(player.getUUID(), svc, citizen.getId()) != null ? "date" : "main");
        }
        else if (response.startsWith("page:"))
        {
            outcome = new Outcome(null, response.substring(5));
        }
        else
        {
            outcome = answer(player, svc, citizen, response);
        }
        PacketDistributor.sendToPlayer(player, view(player, svc, citizen, outcome.line(), outcome.page()));
    }

    private static Component opener(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        if (Dates.with(player.getUUID(), svc, citizen.getId()) != null)
        {
            return SocialService.say(player, svc, citizen, "date_chat", null);
        }
        if (svc.state(c(svc, citizen), p(player)) == RomanticState.MARRIED)
        {
            final long time = Math.floorMod(svc.colony().getWorld().getDayTime(), 24000L);
            return SocialService.say(player, svc, citizen, time < 6000 ? "spouse_morning" : time >= 12000 ? "spouse_evening" : "spouse_day", null);
        }
        return SocialService.say(player, svc, citizen, svc.get(c(svc, citizen), p(player)).get(Stat.FAMILIARITY) < 10 ? "greeting" : "small_talk", null);
    }

    private static PartyRef c(final RelationsService svc, final ICitizenData citizen)
    {
        return PartyRef.citizen(svc.colony().getID(), citizen.getId());
    }

    private static PartyRef p(final ServerPlayer player)
    {
        return PartyRef.player(player.getUUID());
    }

    // ---- the rules, from the player's side ------------------------------------------------------------------------------

    /** How the citizen feels about this player, for RomanceRules. Players have no traits, so no harmonizing pairs. */
    public static RomanceRules.Feelings feelings(final RelationsService svc, final ICitizenData citizen, final UUID player)
    {
        final IRelationship r = svc.get(PartyRef.citizen(svc.colony().getID(), citizen.getId()), PartyRef.player(player));
        return new RomanceRules.Feelings(r.tier(), r.state(), r.get(Stat.AFFINITY), r.get(Stat.TRUST), r.get(Stat.ROMANCE), r.get(Stat.TENSION), 0);
    }

    private static Component lockText(final RomanceRules.Lock lock)
    {
        return Component.translatable("colonyrelations.lock." + lock.key(), lock.need());
    }

    /** Why this romance step is closed for this player and citizen right now, or null when it is open. */
    @Nullable
    public static Component romanceLock(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final RomanceRules.Step step)
    {
        if (!romanceShown(player, svc, citizen))
        {
            return Component.translatable("colonyrelations.lock.not_romance");
        }
        if (PlayerBonds.takenByOther(svc, citizen.getId(), p(player)))
        {
            return Component.translatable("colonyrelations.lock.taken", citizen.getName());
        }
        final LifeTuning t = RelationsConfig.lifeTuning();
        final RomanceRules.Lock lock = RomanceRules.lock(step, feelings(svc, citizen, player.getUUID()), t);
        if (lock != null)
        {
            return lockText(lock);
        }
        final long today = svc.today();
        switch (step)
        {
            case DATE ->
            {
                final long until = svc.book().mark(cooldownKey("pdcd", player, citizen), -1);
                if (until > today)
                {
                    return Component.translatable("colonyrelations.lock.cooldown", until - today);
                }
                final Dates.Session other = Dates.of(player.getUUID());
                if (other != null && other.citizenId() != citizen.getId())
                {
                    return Component.translatable("colonyrelations.lock.date_elsewhere");
                }
            }
            case COURT ->
            {
                final PlayerBonds.Bond bond = PlayerBonds.partnerOf(player.getUUID());
                if (bond != null)
                {
                    return Component.translatable("colonyrelations.lock.you_are_taken");
                }
                final long until = svc.book().mark(cooldownKey("pccd", player, citizen), -1);
                if (until > today)
                {
                    return Component.translatable("colonyrelations.lock.cooldown", until - today);
                }
            }
            case PROPOSE ->
            {
                if (!RelationsConfig.ENABLE_MARRIAGE.get())
                {
                    return Component.translatable("colonyrelations.lock.no_marriage");
                }
                final long until = svc.book().mark(cooldownKey("ppcd", player, citizen), -1);
                if (until > today)
                {
                    return Component.translatable("colonyrelations.lock.cooldown", until - today);
                }
                if (!player.getMainHandItem().is(ModItems.WEDDING_RING.get()))
                {
                    return Component.translatable("colonyrelations.lock.hold_ring");
                }
            }
            default ->
            {
                // Flirting has no cooldown: a failed flirt costs Tension and Affinity instead.
            }
        }
        return null;
    }

    /** Romance answers appear only for a citizen RomanceGate allows with this player (adults only, the configured pool). */
    public static boolean romanceShown(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        return RelationsConfig.ENABLE_PLAYER_ROMANCE.get() && svc.canRomance(c(svc, citizen), p(player));
    }

    private static String cooldownKey(final String what, final ServerPlayer player, final ICitizenData citizen)
    {
        return what + "|" + player.getUUID() + "|" + citizen.getId();
    }

    @Nullable
    private static Component spendCheck(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final Component far = SocialService.tooFar(player, citizen);
        if (far != null)
        {
            return far;
        }
        return SocialService.actionsLeft(svc, citizen, player) <= 0 ? Component.translatable("colonyrelations.lock.no_actions") : null;
    }

    // ---- answers -----------------------------------------------------------------------------------------------------

    private static Outcome answer(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final String id)
    {
        final SocialAction everyday = SocialAction.byId(id);
        if (everyday != null)
        {
            final Component line = SocialService.act(player, svc, citizen, everyday);
            if (everyday == SocialAction.GIFT && line != null && Dates.with(player.getUUID(), svc, citizen.getId()) != null)
            {
                return new Outcome(line, "date");
            }
            return new Outcome(line, everyday == SocialAction.GIFT ? "more" : "main");
        }
        return switch (id)
        {
            case "flirt" -> flirt(player, svc, citizen);
            case "date" -> date(player, svc, citizen);
            case "court" -> court(player, svc, citizen);
            case "propose" -> propose(player, svc, citizen);
            case "comfort" -> comfort(player, svc, citizen);
            case "end_courtship" -> endCourtship(player, svc, citizen);
            case "steward", "unsteward" -> steward(player, svc, citizen, id.equals("steward"));
            case "date_gift" -> dateGift(player, svc, citizen);
            case "end_date" ->
            {
                Dates.end(player.getServer(), player.getUUID(), null);
                yield new Outcome(SocialService.say(player, svc, citizen, "date_end", null), "main");
            }
            default ->
            {
                if (id.startsWith("loc:"))
                {
                    yield place(player, svc, citizen, id.substring(4));
                }
                if (id.startsWith("topic:"))
                {
                    yield topic(player, svc, citizen, id.substring(6));
                }
                yield new Outcome(null, "main");
            }
        };
    }

    private static Outcome refused(final ServerPlayer player, final Component why, final String page)
    {
        player.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), true);
        return new Outcome(null, page);
    }

    private static Outcome reply(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final String context,
        final String page)
    {
        final MutableComponent line = SocialService.say(player, svc, citizen, context, null);
        player.sendSystemMessage(Component.translatable("colonyrelations.chat.says", citizen.getName(), line));
        return new Outcome(line, page);
    }

    /** Flirt (spec 6): +4 Romance, or +10 Tension and -3 Affinity. A married player may make their spouse jealous. */
    private static Outcome flirt(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final Component lock = firstOf(romanceLock(player, svc, citizen, RomanceRules.Step.FLIRT), spendCheck(player, svc, citizen));
        if (lock != null)
        {
            return refused(player, lock, "romance");
        }
        final LifeTuning t = RelationsConfig.lifeTuning();
        final boolean success = random.nextFloat() < RomanceRules.flirtChance(feelings(svc, citizen, player.getUUID()));
        SocialService.spent(player, svc, citizen);
        if (success)
        {
            svc.modify(c(svc, citizen), p(player), Stat.ROMANCE, t.flirtRomance, Reason.of("colonyrelations:flirt"));
            // Spec 10, visual language: hearts on a successful flirt or date.
            LifePaths.particles(svc, citizen.getId(), ParticleTypes.HEART, 3);
        }
        else
        {
            svc.modify(c(svc, citizen), p(player), Stat.TENSION, t.flirtFailTension, Reason.of("colonyrelations:flirt_failed"));
            svc.modify(c(svc, citizen), p(player), Stat.AFFINITY, t.flirtFailAffinity, Reason.of("colonyrelations:flirt_failed"));
        }
        PlayerMarriage.flirted(player, svc, citizen);
        return reply(player, svc, citizen, success ? "flirt_success" : "flirt_fail", "romance");
    }

    /** Ask on a date (spec 6): a yes starts the date (pick a spot next); a no blocks asking again for 2 days. */
    private static Outcome date(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        if (Dates.with(player.getUUID(), svc, citizen.getId()) != null)
        {
            return new Outcome(null, "date");
        }
        final Component lock = firstOf(romanceLock(player, svc, citizen, RomanceRules.Step.DATE), spendCheck(player, svc, citizen));
        if (lock != null)
        {
            return refused(player, lock, "romance");
        }
        final LifeTuning t = RelationsConfig.lifeTuning();
        final boolean yes = random.nextFloat() < RomanceRules.dateChance(feelings(svc, citizen, player.getUUID()));
        SocialService.spent(player, svc, citizen);
        if (!yes)
        {
            svc.book().setMark(cooldownKey("pdcd", player, citizen), svc.today() + t.dateRefusedCooldownDays);
            svc.markDirty();
            return reply(player, svc, citizen, "date_no", "romance");
        }
        Dates.start(player, svc, citizen);
        return reply(player, svc, citizen, "date_yes", "where");
    }

    private static Outcome place(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final String placeId)
    {
        if (!Dates.go(player, svc, citizen, placeId))
        {
            return new Outcome(null, "main");
        }
        player.displayClientMessage(Component.translatable("colonyrelations.date.going", citizen.getName(),
            Component.translatable("colonyrelations.date.place." + placeId)).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return reply(player, svc, citizen, "date_walk", "date");
    }

    private static Outcome topic(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final String promptId)
    {
        final Component far = SocialService.tooFar(player, citizen);
        if (far != null)
        {
            return refused(player, far, "date");
        }
        final RomanceRules.Fit fit = Dates.topic(player, svc, citizen, promptId);
        if (fit == null)
        {
            return new Outcome(null, "date");
        }
        return reply(player, svc, citizen, "date_" + fit.name().toLowerCase(Locale.ROOT), "date");
    }

    /** A gift on a date: the normal gift (no extra action: the date already used one), and a loved one adds 5 Romance. */
    private static Outcome dateGift(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final Dates.Session s = Dates.with(player.getUUID(), svc, citizen.getId());
        final ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (s == null || s.gaveGift() || held.isEmpty())
        {
            return refused(player, Component.translatable("colonyrelations.lock.hold_gift"), "date");
        }
        final boolean loved = GiftTaste.tasteOf(svc.traits(citizen.getId()), held.copyWithCount(1)) == GiftTaste.Taste.LOVED;
        final Component line = SocialService.giftWithoutAction(player, svc, citizen);
        Dates.noteGift(player, svc, citizen, loved);
        return new Outcome(line, "date");
    }

    /** Ask to court (spec 6 and 5): chance 30% + Affinity/2 %; a no costs 5 Affinity and 3 days. One partner at a time. */
    private static Outcome court(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final Component lock = firstOf(romanceLock(player, svc, citizen, RomanceRules.Step.COURT), spendCheck(player, svc, citizen));
        if (lock != null)
        {
            return refused(player, lock, "romance");
        }
        final LifeTuning t = RelationsConfig.lifeTuning();
        final PartyRef cp = c(svc, citizen);
        final PartyRef pp = p(player);
        final boolean yes = random.nextFloat() < RomanceRules.courtChance(feelings(svc, citizen, player.getUUID()), t);
        SocialService.spent(player, svc, citizen);
        if (yes && svc.setState(cp, pp, RomanticState.COURTING, true))
        {
            svc.modify(cp, pp, Stat.TRUST, t.courtAcceptedTrust, Reason.of("colonyrelations:courting"));
            svc.remember(cp, pp, "colonyrelations:courting_began", 1, false);
            svc.remember(pp, cp, "colonyrelations:courting_began", 1, false);
            return reply(player, svc, citizen, "court_yes", "romance");
        }
        svc.modify(cp, pp, Stat.AFFINITY, t.courtRefusedAffinity, Reason.of("colonyrelations:court_refused"));
        svc.remember(pp, cp, "colonyrelations:turned_down", -1, false);
        svc.book().setMark(cooldownKey("pccd", player, citizen), svc.today() + t.courtCooldownDays);
        svc.markDirty();
        return reply(player, svc, citizen, "refusal", "romance");
    }

    /** Propose (spec 6): Romance 75, Trust 65 and a Wedding Ring in hand. Yes: the ring is given, the wedding is tomorrow. */
    private static Outcome propose(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final Component lock = firstOf(romanceLock(player, svc, citizen, RomanceRules.Step.PROPOSE), spendCheck(player, svc, citizen));
        if (lock != null)
        {
            return refused(player, lock, "romance");
        }
        final LifeTuning t = RelationsConfig.lifeTuning();
        final PartyRef cp = c(svc, citizen);
        final PartyRef pp = p(player);
        final boolean yes = random.nextFloat() < RomanceRules.proposalChance(feelings(svc, citizen, player.getUUID()), true, t);
        SocialService.spent(player, svc, citizen);
        if (yes && svc.setState(cp, pp, RomanticState.ENGAGED, true))
        {
            if (!player.getAbilities().instabuild)
            {
                player.getMainHandItem().shrink(1);
            }
            svc.remember(cp, pp, "colonyrelations:engaged", 1, true);
            svc.remember(pp, cp, "colonyrelations:engaged", 1, true);
            PlayerMarriage.schedule(svc, player.getUUID(), citizen.getId());
            player.sendSystemMessage(Component.translatable("colonyrelations.marriage.wedding_set", citizen.getName(), RelationsConfig.WEDDING_HOUR.get())
                .withStyle(ChatFormatting.GOLD));
            return reply(player, svc, citizen, "proposal_yes", "main");
        }
        // Spec 6: a refused proposal keeps the ring and blocks asking again for 5 days.
        svc.remember(pp, cp, "colonyrelations:proposal_refused", -1, false);
        svc.book().setMark(cooldownKey("ppcd", player, citizen), svc.today() + t.proposalCooldownDays);
        svc.markDirty();
        return reply(player, svc, citizen, "proposal_no", "romance");
    }

    /** Comfort (spec 6): only when the citizen's happiness is under 5; +6 Trust and +2 happiness for a day. */
    private static Outcome comfort(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final Component lock = firstOf(comfortLock(svc, citizen), spendCheck(player, svc, citizen));
        if (lock != null)
        {
            return refused(player, lock, "more");
        }
        SocialService.spent(player, svc, citizen);
        svc.modify(c(svc, citizen), p(player), Stat.TRUST, 6f, Reason.of("colonyrelations:comfort"));
        Moods.happy(svc, citizen.getId(), "comforted", 2f, 1, false, svc.today());
        return reply(player, svc, citizen, "comfort", "main");
    }

    @Nullable
    public static Component comfortLock(final RelationsService svc, final ICitizenData citizen)
    {
        return citizen.getCitizenHappinessHandler().getHappiness(svc.colony(), citizen) < 5 ? null : Component.translatable("colonyrelations.lock.not_sad");
    }

    /** The player ends a courtship or engagement: -10 Affinity, a memory on both sides, no new courtship for 7 days. */
    private static Outcome endCourtship(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final PartyRef cp = c(svc, citizen);
        final PartyRef pp = p(player);
        final RomanticState state = svc.state(cp, pp);
        if ((state != RomanticState.COURTING && state != RomanticState.ENGAGED) || !svc.setState(cp, pp, RomanticState.NONE, true))
        {
            return new Outcome(null, "romance");
        }
        svc.modify(cp, pp, Stat.AFFINITY, -10f, Reason.of("colonyrelations:broke_up"));
        svc.remember(cp, pp, "colonyrelations:broke_up", -1, false);
        svc.remember(pp, cp, "colonyrelations:broke_up", -1, false);
        svc.book().setMark(cooldownKey("pccd", player, citizen), svc.today() + 7);
        PlayerMarriage.cancel(svc, player.getUUID(), citizen.getId());
        svc.markDirty();
        return reply(player, svc, citizen, "breakup", "main");
    }

    /**
     * Phase 4 ({@code player_state} effect, Rival Suitors): sets the bond between a player and a citizen. Ending it
     * ("none") calls off a planned wedding and blocks a new courtship for 7 days, as parting ways does; a romantic state
     * still goes through RomanceGate.
     *
     * @return true if the bond is now as asked.
     */
    public static boolean setBond(final RelationsService svc, final java.util.UUID player, final int citizenId, final RomanticState state)
    {
        final PartyRef cp = PartyRef.citizen(svc.colony().getID(), citizenId);
        final PartyRef pp = PartyRef.player(player);
        if (svc.state(cp, pp) == state)
        {
            return true;
        }
        if (!svc.setState(cp, pp, state, true))
        {
            return false;
        }
        if (!state.exclusive())
        {
            svc.book().setMark("pccd|" + player + "|" + citizenId, svc.today() + 7);
            PlayerMarriage.cancel(svc, player, citizenId);
        }
        svc.markDirty();
        return true;
    }

    private static Outcome steward(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final boolean on)
    {
        if (svc.state(c(svc, citizen), p(player)) != RomanticState.MARRIED)
        {
            return new Outcome(null, "more");
        }
        if (on)
        {
            svc.book().setMark(PlayerMarriage.stewardKey(player.getUUID()), citizen.getId());
        }
        else
        {
            svc.book().clearMark(PlayerMarriage.stewardKey(player.getUUID()));
        }
        svc.markDirty();
        return reply(player, svc, citizen, on ? "steward_yes" : "steward_no", "more");
    }

    @Nullable
    private static Component firstOf(@Nullable final Component a, @Nullable final Component b)
    {
        return a != null ? a : b;
    }

    // ---- daily -------------------------------------------------------------------------------------------------------

    /**
     * The citizens' breakup rule, for player courtships too: a courtship ends when the citizen's Affinity toward the
     * player has gone negative or their Tension is above 80.
     */
    public static void daily(final RelationsService svc, final long day)
    {
        if (!RelationsConfig.ENABLE_BREAKUPS.get())
        {
            return;
        }
        for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
        {
            final PartyRef cp = c(svc, citizen);
            for (final RelationshipRecord r : svc.book().outgoing(cp.key()))
            {
                if (!r.toKey().startsWith("p:") || r.state() != RomanticState.COURTING)
                {
                    continue;
                }
                final PartyRef pp = PartyRef.fromKey(svc.colony().getID(), r.toKey());
                if (LifeEngine.breaksUp(r.get(Stat.AFFINITY), r.get(Stat.TENSION)) && svc.setState(cp, pp, RomanticState.NONE, true))
                {
                    svc.remember(cp, pp, "colonyrelations:broke_up", -1, false);
                    svc.remember(pp, cp, "colonyrelations:broke_up", -1, false);
                    final ServerPlayer player = svc.colony().getWorld().getServer() == null ? null
                        : svc.colony().getWorld().getServer().getPlayerList().getPlayer(pp.playerId());
                    if (player != null)
                    {
                        player.sendSystemMessage(Component.translatable("colonyrelations.marriage.they_ended_it", citizen.getName())
                            .withStyle(ChatFormatting.GRAY));
                    }
                }
            }
        }
    }

    // ---- the window --------------------------------------------------------------------------------------------------

    private static DialogueViewPayload.Response respond(final String id, final Component label, final boolean heart, @Nullable final Component lock,
        final Component desc)
    {
        return new DialogueViewPayload.Response(id, label, heart, lock == null, lock == null ? desc : lock);
    }

    private static Component label(final String id, final Object... args)
    {
        return Component.translatable("colonyrelations.dialogue." + id, args);
    }

    private static Component desc(final String id)
    {
        return Component.translatable("colonyrelations.dialogue." + id + ".desc");
    }

    static DialogueViewPayload view(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, @Nullable final Component line,
        final String requestedPage)
    {
        final PartyRef cp = c(svc, citizen);
        final PartyRef pp = p(player);
        final IRelationship rel = svc.get(cp, pp);
        final boolean romance = romanceShown(player, svc, citizen);
        final Dates.Session session = Dates.with(player.getUUID(), svc, citizen.getId());
        String page = requestedPage;
        if (session == null && (page.equals("date") || page.equals("where")))
        {
            page = "main";
        }
        if (session != null && page.equals("date") && !session.placed())
        {
            page = "where";
        }
        if (!romance && page.equals("romance"))
        {
            page = "more";
        }

        final List<DialogueViewPayload.Response> out = new ArrayList<>();
        switch (page)
        {
            case "more" ->
            {
                final ItemStack held = player.getMainHandItem();
                out.add(respond("gift", held.isEmpty() ? label("gift_none") : label("gift", held.getHoverName()), true,
                    SocialService.lockReason(svc, citizen, player, SocialAction.GIFT), desc("gift")));
                out.add(respond("comfort", label("comfort"), true, firstOf(comfortLock(svc, citizen), spendCheck(player, svc, citizen)), desc("comfort")));
                if (romance)
                {
                    out.add(respond("page:romance", label("romance"), false, null, desc("romance")));
                }
                if (rel.state() == RomanticState.MARRIED)
                {
                    final boolean isSteward = svc.book().mark(PlayerMarriage.stewardKey(player.getUUID()), -1) == citizen.getId();
                    out.add(respond(isSteward ? "unsteward" : "steward", label(isSteward ? "unsteward" : "steward"), false, null,
                        desc(isSteward ? "unsteward" : "steward")));
                }
                out.add(respond("page:main", label("back"), false, null, Component.empty()));
            }
            case "romance" ->
            {
                out.add(respond("flirt", label("flirt"), true, romanceLock(player, svc, citizen, RomanceRules.Step.FLIRT), desc("flirt")));
                out.add(respond("date", label("date"), true, romanceLock(player, svc, citizen, RomanceRules.Step.DATE), desc("date")));
                if (rel.state() == RomanticState.COURTING)
                {
                    out.add(respond("propose", label("propose"), true, romanceLock(player, svc, citizen, RomanceRules.Step.PROPOSE), desc("propose")));
                }
                else if (!rel.state().exclusive())
                {
                    out.add(respond("court", label("court"), true, romanceLock(player, svc, citizen, RomanceRules.Step.COURT), desc("court")));
                }
                if (rel.state() == RomanticState.COURTING || rel.state() == RomanticState.ENGAGED)
                {
                    out.add(respond("end_courtship", label("end_courtship"), false, null, desc("end_courtship")));
                }
                out.add(respond("page:main", label("back"), false, null, Component.empty()));
            }
            case "where" ->
            {
                for (final Dates.Place place : Dates.places(svc, citizen))
                {
                    out.add(respond("loc:" + place.id(), Component.translatable("colonyrelations.date.place." + place.id()), false, null,
                        Component.translatable("colonyrelations.date.place." + place.id() + ".desc")));
                }
                out.add(respond("end_date", label("end_date"), false, null, desc("end_date")));
            }
            case "date" ->
            {
                if (session != null && !session.talkedEnough())
                {
                    final boolean hints = RelationsConfig.EVENT_PREVIEW.get() != RelationsConfig.Preview.HIDDEN;
                    for (final String id : session.offered())
                    {
                        if (!session.picked().contains(id))
                        {
                            out.add(respond("topic:" + id, Component.translatable("colonyrelations.date.topic." + id), false, null,
                                hints ? topicHint(RomanceRules.prompt(id)) : Component.empty()));
                        }
                    }
                }
                if (session != null && !session.gaveGift())
                {
                    final ItemStack held = player.getMainHandItem();
                    out.add(respond("date_gift", held.isEmpty() ? label("gift_none") : label("gift", held.getHoverName()), false,
                        held.isEmpty() ? Component.translatable("colonyrelations.lock.hold_gift") : null, desc("date_gift")));
                }
                out.add(respond("end_date", label("end_date"), false, null, desc("end_date")));
            }
            default ->
            {
                page = "main";
                out.add(respond("talk", label("talk"), true, SocialService.lockReason(svc, citizen, player, SocialAction.TALK), desc("talk")));
                out.add(respond("ask_work", label("ask_work"), true, SocialService.lockReason(svc, citizen, player, SocialAction.ASK_WORK), desc("ask_work")));
                out.add(respond("compliment", label("compliment"), true, SocialService.lockReason(svc, citizen, player, SocialAction.COMPLIMENT),
                    desc("compliment")));
                out.add(respond("page:more", label("more"), false, null, desc("more")));
            }
        }

        final MutableComponent subtitle = citizen.getJob() == null ? Component.translatable("colonyrelations.job.none")
            : Component.translatable(citizen.getJob().getJobRegistryEntry().getTranslationKey());
        for (final Trait trait : svc.traits(citizen.getId()))
        {
            subtitle.append(" · ").append(Component.translatable(trait.translationKey()));
        }
        subtitle.append(" · ").append(Component.translatable(rel.tier().translationKey()));
        if (romance && rel.state() != RomanticState.NONE)
        {
            subtitle.append(" · ").append(Component.translatable(rel.state().translationKey()));
        }
        final int entityId = citizen.getEntity().map(Entity::getId).orElse(-1);
        return new DialogueViewPayload(svc.colony().getID(), svc.colony().getDimension().location(), citizen.getId(), entityId,
            Component.literal(citizen.getName()), subtitle, line == null ? Component.empty() : line,
            romance ? nextStep(player, svc, citizen, rel) : Component.empty(), SocialService.actionsLeft(svc, citizen, player), out);
    }

    private static Component topicHint(final RomanceRules.Prompt prompt)
    {
        final MutableComponent suits = Component.empty();
        for (final Trait t : prompt.match())
        {
            suits.append(suits.getSiblings().isEmpty() ? Component.empty() : Component.literal(", ")).append(Component.translatable(t.translationKey()));
        }
        final MutableComponent grates = Component.empty();
        for (final Trait t : prompt.clash())
        {
            grates.append(grates.getSiblings().isEmpty() ? Component.empty() : Component.literal(", ")).append(Component.translatable(t.translationKey()));
        }
        return Component.translatable("colonyrelations.date.topic_hint", suits, grates);
    }

    /** The next romantic step and what it still needs, shown under the line (spec 10: "next-step hint"). */
    private static Component nextStep(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final IRelationship rel)
    {
        final RomanceRules.Step next = switch (rel.state())
        {
            case COURTING -> RomanceRules.Step.PROPOSE;
            case ENGAGED, MARRIED, SEPARATED -> null;
            case INTERESTED -> rel.get(Stat.ROMANCE) >= RelationsConfig.lifeTuning().courtMinRomance ? RomanceRules.Step.COURT : RomanceRules.Step.DATE;
            default -> RomanceRules.lock(RomanceRules.Step.FLIRT, feelings(svc, citizen, player.getUUID()), RelationsConfig.lifeTuning()) == null
                ? RomanceRules.Step.FLIRT : null;
        };
        if (rel.state() == RomanticState.ENGAGED)
        {
            return Component.translatable("colonyrelations.hint.engaged");
        }
        if (rel.state() == RomanticState.MARRIED)
        {
            return Component.translatable("colonyrelations.hint.married");
        }
        if (next == null)
        {
            return Component.translatable("colonyrelations.hint.befriend");
        }
        final Component lock = romanceLock(player, svc, citizen, next);
        final String step = next.name().toLowerCase(Locale.ROOT);
        return lock == null ? Component.translatable("colonyrelations.hint.ready." + step)
            : Component.translatable("colonyrelations.hint.next." + step, lock);
    }
}
