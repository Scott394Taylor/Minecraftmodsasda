package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.Memory;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.StatChange;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.content.Dialogue;
import com.aexm.colonyrelations.content.GiftTaste;
import com.aexm.colonyrelations.content.JobGroup;
import com.aexm.colonyrelations.network.CitizenSocialViewPayload;
import com.aexm.colonyrelations.network.DialogueLinePayload;
import com.aexm.colonyrelations.network.PerformSocialActionPayload;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Player ↔ citizen social actions and the Relationships tab content (spec sections 6 and 10). Server side only.
 */
public final class SocialService
{
    private static final int CIRCLE_SIZE = 8;

    private SocialService()
    {
    }

    // ---- entry points from packets -----------------------------------------------------------------------------

    public static void sendView(final ServerPlayer player, final int colonyId, final ResourceLocation dimension, final int citizenId)
    {
        final IColony colony = colony(player, colonyId, dimension);
        if (colony == null)
        {
            return;
        }
        final ICitizenData citizen = colony.getCitizenManager().getCivilian(citizenId);
        if (citizen != null)
        {
            PacketDistributor.sendToPlayer(player, buildView(player, RelationsService.of(colony), citizen));
        }
    }

    public static void perform(final ServerPlayer player, final PerformSocialActionPayload payload)
    {
        final IColony colony = colony(player, payload.colonyId(), payload.dimension());
        final SocialAction action = SocialAction.byId(payload.action());
        if (colony == null || action == null)
        {
            return;
        }
        final ICitizenData citizen = colony.getCitizenManager().getCivilian(payload.citizenId());
        if (citizen == null)
        {
            return;
        }
        final RelationsService svc = RelationsService.of(colony);
        final Component line = act(player, svc, citizen, action);
        if (line != null)
        {
            PacketDistributor.sendToPlayer(player, new DialogueLinePayload(citizen.getId(), line));
        }
        PacketDistributor.sendToPlayer(player, buildView(player, svc, citizen));
    }

    /**
     * One of the four everyday actions, from the tab or the dialogue window: checks range and limits, applies it,
     * spends the action and says the citizen's answer in chat.
     *
     * @return the citizen's line, or null when the action was refused (the reason is shown above the hotbar).
     */
    @Nullable
    public static Component act(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final SocialAction action)
    {
        final Component refusal = check(player, svc, citizen, action);
        if (refusal != null)
        {
            player.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
            return null;
        }
        final Component line = apply(player, svc, citizen, action);
        spent(player, svc, citizen);
        if (line != null)
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.chat.says", citizen.getName(), line));
        }
        return line;
    }

    /**
     * Books one social action of this player on this citizen: the daily limit, "time spent together" for drift, and
     * the day of the last action (a spouse who gets none for neglectDays feels neglected, spec 6).
     */
    public static void spent(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final PartyRef p = PartyRef.player(player.getUUID());
        svc.book().useAction(p.key(), citizen.getId(), svc.today());
        svc.touch(PartyRef.citizen(svc.colony().getID(), citizen.getId()), p);
        svc.book().setMark(lastActionKey(player.getUUID(), citizen.getId()), svc.today());
        svc.markDirty();
    }

    /** A gift that does not spend an action (on a date, which already used one). The citizen answers in chat. */
    @Nullable
    public static Component giftWithoutAction(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        if (player.getMainHandItem().isEmpty())
        {
            return null;
        }
        final PartyRef c = PartyRef.citizen(svc.colony().getID(), citizen.getId());
        final PartyRef p = PartyRef.player(player.getUUID());
        final Component line = gift(player, svc, citizen, c, p, svc.traits(citizen.getId()));
        svc.touch(c, p);
        if (line != null)
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.chat.says", citizen.getName(), line));
        }
        return line;
    }

    /** Mark key: the day this player last spent a social action on this citizen. */
    public static String lastActionKey(final java.util.UUID player, final int citizenId)
    {
        return "pact|" + player + "|" + citizenId;
    }

    @Nullable
    public static IColony colony(final ServerPlayer player, final int colonyId, final ResourceLocation dimension)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(colonyId, ResourceKey.create(Registries.DIMENSION, dimension));
        if (colony == null || !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            return null;
        }
        return colony;
    }

    // ---- validation --------------------------------------------------------------------------------------------

    /** Why an action is not possible right now, or null if it is. Same rules drive the buttons' tooltips. */
    @Nullable
    public static Component lockReason(final RelationsService svc, final ICitizenData citizen, final ServerPlayer player, final SocialAction action)
    {
        final int left = actionsLeft(svc, citizen, player);
        if (left <= 0)
        {
            return Component.translatable("colonyrelations.lock.no_actions");
        }
        final IRelationship rel = svc.get(PartyRef.citizen(svc.colony().getID(), citizen.getId()), PartyRef.player(player.getUUID()));
        return switch (action)
        {
            case TALK -> null;
            case ASK_WORK, COMPLIMENT -> rel.get(Stat.FAMILIARITY) >= 10 ? null
                : Component.translatable("colonyrelations.lock.need_tier", Component.translatable(Tier.ACQUAINTANCE.translationKey()));
            case GIFT -> player.getMainHandItem().isEmpty() ? Component.translatable("colonyrelations.lock.hold_gift") : null;
        };
    }

    @Nullable
    private static Component check(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final SocialAction action)
    {
        final Component far = tooFar(player, citizen);
        return far != null ? far : lockReason(svc, citizen, player, action);
    }

    /** "Too far away" when the citizen is not loaded near the player, else null. */
    @Nullable
    public static Component tooFar(final ServerPlayer player, final ICitizenData citizen)
    {
        final Optional<AbstractEntityCitizen> entity = citizen.getEntity();
        final int range = RelationsConfig.INTERACT_RANGE.get();
        if (entity.isEmpty() || entity.get().level() != player.level() || entity.get().distanceToSqr(player) > (double) range * range)
        {
            return Component.translatable("colonyrelations.lock.too_far");
        }
        return null;
    }

    public static int actionsLeft(final RelationsService svc, final ICitizenData citizen, final ServerPlayer player)
    {
        final int used = svc.book().actionsUsed(PartyRef.player(player.getUUID()).key(), citizen.getId(), svc.today());
        return Math.max(0, RelationsConfig.DAILY_SOCIAL_ACTIONS.get() - used);
    }

    // ---- actions -----------------------------------------------------------------------------------------------

    @Nullable
    private static Component apply(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final SocialAction action)
    {
        final PartyRef c = PartyRef.citizen(svc.colony().getID(), citizen.getId());
        final PartyRef p = PartyRef.player(player.getUUID());
        final List<Trait> traits = svc.traits(citizen.getId());
        final boolean firstMeeting = svc.find(c, p) == null;

        switch (action)
        {
            case TALK ->
            {
                final float before = svc.get(c, p).get(Stat.FAMILIARITY);
                svc.modify(p, c, Stat.FAMILIARITY, 2, Reason.of("colonyrelations:talk"));
                svc.modify(c, p, Stat.FAMILIARITY, 2, Reason.of("colonyrelations:talk"));
                if (firstMeeting)
                {
                    svc.remember(c, p, "colonyrelations:first_meeting", 1, false);
                    svc.remember(p, c, "colonyrelations:first_meeting", 1, false);
                }
                return say(player, svc, citizen, before < 10 ? "greeting" : "small_talk", null);
            }
            case ASK_WORK ->
            {
                svc.modify(c, p, Stat.RESPECT, 2, Reason.of("colonyrelations:ask_work"));
                final MutableComponent line = say(player, svc, citizen, "work", null);
                player.sendSystemMessage(workReport(svc.colony(), citizen).withStyle(ChatFormatting.GRAY));
                return line;
            }
            case COMPLIMENT ->
            {
                final float fam = svc.get(c, p).get(Stat.FAMILIARITY);
                final boolean awkward = traits.contains(Trait.RESERVED) && fam < 30;
                svc.modify(c, p, Stat.AFFINITY, awkward ? -2 : 3, Reason.of(awkward ? "colonyrelations:compliment_too_soon" : "colonyrelations:compliment"));
                return say(player, svc, citizen, "compliment_reply", null);
            }
            case GIFT ->
            {
                return gift(player, svc, citizen, c, p, traits);
            }
        }
        return null;
    }

    /**
     * Gift (spec section 6): loved +8, liked +4, neutral +1, disliked −4; positive gifts count double from Friend tier up;
     * the same item again within 3 days counts half; Stubborn citizens are moved half as much. Then trait multipliers and
     * diminishing returns ({@link StatMath}). Loyal citizens like any gift from a Friend or closer. The item is consumed
     * (not in creative).
     */
    private static Component gift(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final PartyRef c,
        final PartyRef p, final List<Trait> traits)
    {
        final ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        final ItemStack gift = held.copyWithCount(1);
        final String itemId = BuiltInRegistries.ITEM.getKey(gift.getItem()).toString();
        final RelationshipRecord rec = svc.getOrCreate(c, p);
        GiftTaste.Taste taste = GiftTaste.tasteOf(traits, gift);
        if (taste == GiftTaste.Taste.NEUTRAL && traits.contains(Trait.LOYAL) && rec.tier().atLeast(Tier.FRIEND))
        {
            // Loyal: "anything from Friend+" (spec section 4).
            taste = GiftTaste.Taste.LIKED;
        }
        float amount = taste.affinity;
        if (amount > 0 && rec.tier().atLeast(Tier.FRIEND))
        {
            amount *= 2;
        }
        final long last = rec.lastGiftDay(itemId);
        if (last >= 0 && svc.today() - last < 3)
        {
            amount *= 0.5f;
        }
        if (traits.contains(Trait.STUBBORN))
        {
            amount *= 0.5f;
        }
        svc.modify(c, p, Stat.AFFINITY, amount, Reason.of("colonyrelations:" + taste.name().toLowerCase(Locale.ROOT) + "_gift"));
        rec.recordGift(itemId, svc.today());
        if (taste == GiftTaste.Taste.LOVED)
        {
            svc.remember(c, p, "colonyrelations:gift_loved", 1, false);
        }
        else if (taste == GiftTaste.Taste.DISLIKED)
        {
            svc.remember(c, p, "colonyrelations:gift_disliked", -1, false);
        }
        if (!player.getAbilities().instabuild)
        {
            held.shrink(1);
        }
        return say(player, svc, citizen, taste.context, gift.getHoverName());
    }

    private static MutableComponent workReport(final IColony colony, final ICitizenData citizen)
    {
        final List<Component> issues = new ArrayList<>();
        if (citizen.getJob() == null)
        {
            issues.add(Component.translatable("colonyrelations.work.no_job"));
        }
        else if (citizen.getWorkBuilding() == null)
        {
            issues.add(Component.translatable("colonyrelations.work.no_workplace"));
        }
        if (citizen.getHomeBuilding() == null)
        {
            issues.add(Component.translatable("colonyrelations.work.no_home"));
        }
        final double happiness = citizen.getCitizenHappinessHandler().getHappiness(colony, citizen);
        if (happiness < 5)
        {
            issues.add(Component.translatable("colonyrelations.work.unhappy", String.format(Locale.ROOT, "%.1f", happiness)));
        }
        if (issues.isEmpty())
        {
            return Component.translatable("colonyrelations.work.fine", citizen.getName());
        }
        final MutableComponent out = Component.translatable("colonyrelations.work.blockers", citizen.getName());
        for (final Component issue : issues)
        {
            out.append(" ").append(issue);
        }
        return out;
    }

    // ---- dialogue ----------------------------------------------------------------------------------------------

    /** A line from the dialogue library in this context (spec 9), for this citizen talking to this player. */
    public static MutableComponent say(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen, final String context,
        @Nullable final Component item)
    {
        final PartyRef c = PartyRef.citizen(svc.colony().getID(), citizen.getId());
        final IRelationship rel = svc.get(c, PartyRef.player(player.getUUID()));
        final Level level = svc.colony().getWorld();
        final ResourceLocation job = citizen.getJob() == null ? null : citizen.getJob().getJobRegistryEntry().getKey();
        final Set<String> traits = new HashSet<>();
        svc.traits(citizen.getId()).forEach(t -> traits.add(t.id()));
        final Dialogue.Context ctx = new Dialogue.Context(context,
            citizen.isChild() ? JobGroup.GENERAL : JobGroup.groupOf(job),
            rel.tier().id(),
            svc.canRomance(c, PartyRef.player(player.getUUID())) ? rel.state().id() : RomanticState.NONE.id(),
            Dialogue.moodBand(citizen.getCitizenHappinessHandler().getHappiness(svc.colony(), citizen)),
            Dialogue.timeOfDay(level.getDayTime()),
            level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear",
            traits);
        final Component jobName = citizen.getJob() == null
            ? Component.translatable("colonyrelations.job.none")
            : Component.translatable(citizen.getJob().getJobRegistryEntry().getTranslationKey());
        return Dialogue.line(ctx, c.key() + "|" + PartyRef.player(player.getUUID()).key(),
            player.getName(), citizen.getName(), jobName, item == null ? Component.empty() : item,
            Component.translatable("colonyrelations.time." + ctx.time()), Component.translatable("colonyrelations.weather." + ctx.weather()),
            Component.empty(), Component.empty(), Component.empty(), Component.empty());
    }

    // ---- view --------------------------------------------------------------------------------------------------

    public static CitizenSocialViewPayload buildView(final ServerPlayer player, final RelationsService svc, final ICitizenData citizen)
    {
        final PartyRef c = PartyRef.citizen(svc.colony().getID(), citizen.getId());
        final PartyRef p = PartyRef.player(player.getUUID());
        final IRelationship rel = svc.get(c, p);
        final boolean showRomance = svc.canRomance(c, p);
        final List<Trait> traits = svc.traits(citizen.getId());

        final MutableComponent subtitle = citizen.getJob() == null
            ? Component.translatable("colonyrelations.job.none")
            : Component.translatable(citizen.getJob().getJobRegistryEntry().getTranslationKey());
        for (final Trait t : traits)
        {
            subtitle.append(Component.literal(" · ")).append(Component.translatable(t.translationKey()));
        }

        final MutableComponent tierLine = Component.translatable(rel.tier().translationKey())
            .append(Component.translatable("colonyrelations.gui.familiarity", Math.round(rel.get(Stat.FAMILIARITY))));
        if (showRomance && rel.state() != RomanticState.NONE)
        {
            tierLine.append(Component.literal(" · ")).append(Component.translatable(rel.state().translationKey()));
        }

        final List<CitizenSocialViewPayload.StatLine> stats = new ArrayList<>();
        for (final Stat s : new Stat[] {Stat.AFFINITY, Stat.TRUST, Stat.ROMANCE, Stat.LOYALTY})
        {
            if (s == Stat.ROMANCE && !showRomance)
            {
                continue;
            }
            final StatChange last = rel.lastChange(s);
            stats.add(new CitizenSocialViewPayload.StatLine(s.id(), rel.get(s), last == null ? 0f : last.delta(),
                last == null ? Component.empty() : Component.translatable("colonyrelations.gui.last_change",
                    String.format(Locale.ROOT, "%+.1f", last.delta()), Component.translatable(Reason.of(last.reason()).translationKey()), last.day())));
        }

        final List<CitizenSocialViewPayload.ActionLine> actions = new ArrayList<>();
        for (final SocialAction a : SocialAction.values())
        {
            final Component lock = lockReason(svc, citizen, player, a);
            actions.add(new CitizenSocialViewPayload.ActionLine(a.id(), lock == null,
                lock == null ? Component.translatable(a.translationKey() + ".desc") : lock));
        }

        final List<CitizenSocialViewPayload.CircleLine> circle = new ArrayList<>();
        final List<IRelationship> own = new ArrayList<>();
        for (final IRelationship r : svc.recordsOf(c))
        {
            if (r.to().isCitizen() && svc.citizen(r.to().citizenId()) != null)
            {
                own.add(r);
            }
        }
        // A partner (courting, engaged, married, separated) always leads the circle; then the strongest ties.
        own.sort(Comparator.comparing((IRelationship r) -> !r.state().exclusive())
            .thenComparing(Comparator.comparingDouble((IRelationship r) -> r.get(Stat.FAMILIARITY) + Math.abs(r.get(Stat.AFFINITY))).reversed()));
        for (final IRelationship r : own.subList(0, Math.min(CIRCLE_SIZE, own.size())))
        {
            final ICitizenData other = svc.citizen(r.to().citizenId());
            circle.add(new CitizenSocialViewPayload.CircleLine(Component.literal(other.getName()), r.tier().id(), r.get(Stat.AFFINITY),
                r.state() == RomanticState.NONE ? Component.empty() : Component.translatable(r.state().translationKey())));
        }

        final List<Component> memories = new ArrayList<>();
        final List<Memory> mem = new ArrayList<>(rel.memories());
        for (int i = mem.size() - 1; i >= 0; i--)
        {
            final Memory m = mem.get(i);
            memories.add(Component.translatable("colonyrelations.gui.memory", m.day(), Component.translatable(m.translationKey())));
        }

        return new CitizenSocialViewPayload(citizen.getId(), subtitle, rel.tier().id(), tierLine, showRomance, stats,
            actionsLeft(svc, citizen, player), actions, circle, memories);
    }
}
