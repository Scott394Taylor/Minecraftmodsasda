package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.HostilityEvent;
import com.aexm.colonynations.api.event.TreatyBrokenEvent;
import com.aexm.colonynations.api.event.TreatySignedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Subordination;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.NationsRequestPayload;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.connections.ConnectionEvent;
import com.minecolonies.api.colony.connections.ConnectionEventType;
import com.minecolonies.api.colony.connections.DiplomacyStatus;
import com.minecolonies.api.colony.connections.IColonyConnectionManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Phase 3 diplomacy in the world (docs/12-phase-3.md): discovery around players, the daily treaty and envoy
 * upkeep, the actions behind the Town Hall's Nations tab and the in-person [Diplomacy] menu, and the effects of
 * treaties on real colonies:
 * <ul>
 *     <li>open borders (or an alliance, which includes it): the player gets MineColonies' Friend rank in the AI
 *     nation's colonies (open huts and doors, teleport), and is set back to Neutral when it ends;</li>
 *     <li>alliance with {@code mirrorNativeAlliance}: MineColonies' own colony diplomacy shows the two colonies as
 *     allies where they are connected by gate houses (it is a no-op otherwise).</li>
 * </ul>
 * Rules live in {@link Diplomacy}, {@link Treaties} and {@link Envoys} (pure, unit tested); this class only applies them.
 */
public final class DiplomacyService
{
    public static final int[] GIFTS = {8, 24, 64};
    private static final int DISCOVERY_INTERVAL = 100;
    private static final int EFFECTS_INTERVAL = 1200;
    private static final int WARN_DAYS = 5;
    /** Envoy distance when the two capitals are in different dimensions. */
    private static final int OTHER_DIMENSION_DISTANCE = 5000;

    private final NationsService service;
    private final SplittableRandom rng = new SplittableRandom(System.nanoTime());

    DiplomacyService(final NationsService service)
    {
        this.service = service;
    }

    public static boolean enabled()
    {
        return NationsConfig.loaded() && NationsConfig.ENABLED.get() && NationsConfig.DIPLOMACY.get();
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    private long day()
    {
        return state().day;
    }

    static int cap()
    {
        return NationsConfig.LEDGER_SIZE.get();
    }

    static double aggressiveness()
    {
        return NationsConfig.AGGRESSIVENESS.get();
    }

    public static boolean modLoaded(final String modId)
    {
        return ModList.get().isLoaded(modId) && (!"colonyrelations".equals(modId) || NationsConfig.MARRIAGE_ALLIANCES.get());
    }

    // ------------------------------------------------------------------------------------------------ ticking

    void tick(final long ticks)
    {
        if (!enabled())
        {
            return;
        }
        if (ticks % DISCOVERY_INTERVAL == 0)
        {
            discover();
        }
        if (ticks % EFFECTS_INTERVAL == 0)
        {
            syncEffects();
        }
    }

    /** Players near an AI town meet its nation (spec B1: "a player visits one of its settlements"). */
    void discover()
    {
        final int radius = NationsConfig.WAKE_RADIUS.get();
        final long r2 = (long) radius * radius;
        for (final ServerPlayer player : service.server().getPlayerList().getPlayers())
        {
            if (player instanceof FakePlayer)
            {
                continue;
            }
            final String dim = player.level().dimension().location().toString();
            for (final Settlement s : List.copyOf(state().settlements.values()))
            {
                if (s.playerOwned || s.state == SettlementState.RUIN || !dim.equals(s.dimension))
                {
                    continue;
                }
                final long dx = (long) player.getBlockX() - s.x;
                final long dz = (long) player.getBlockZ() - s.z;
                if (dx * dx + dz * dz > r2)
                {
                    continue;
                }
                // Factions module 02, Phase 2: a visit makes the settlement's exact location known in the Faction panel.
                if (s.visitedBy.add(player.getStringUUID()))
                {
                    raisedDirty();
                }
                final Nation ai = state().nation(s.nation);
                if (ai != null && ai.isAi())
                {
                    meetPlayer(player, player.getStringUUID(), ai, Diplomacy.MET);
                }
            }
        }
    }

    /**
     * Raises the player's insight about {@code ai} and lets every nation the player leads meet it. Tells the player
     * (if online) the first time they meet it in person or by envoy.
     */
    public void meetPlayer(final ServerPlayer online, final String uuid, final Nation ai, final int level)
    {
        final boolean metBefore = Diplomacy.insight(ai, uuid) >= Diplomacy.MET;
        final boolean raised = Diplomacy.learn(ai, uuid, level);
        final long day = day();
        for (final Nation p : meetingFactions(uuid))
        {
            final boolean fresh = state().relation(p.id, ai.id) == null;
            Diplomacy.meet(state(), content(), p, ai, day);
            if (fresh)
            {
                state().log(new LedgerEntry(day, p.id, ai.id, "colonynations.ledger.met", List.of(Ledger.nation(p.id), Ledger.nation(ai.id))), cap());
                raisedDirty();
            }
        }
        if (raised)
        {
            raisedDirty();
            if (!metBefore && level >= Diplomacy.MET && online != null)
            {
                online.sendSystemMessage(Component.translatable("colonynations.diplomacy.met", name(ai), culture(ai)).withStyle(ChatFormatting.GOLD));
            }
        }
    }

    private void raisedDirty()
    {
        service.markDirty();
    }

    // ------------------------------------------------------------------------------------------------ daily

    void onNewDay(final long day)
    {
        if (!enabled())
        {
            return;
        }
        final WorldState state = state();
        final Content content = content();
        final Map<String, Boolean> embargoBefore = new HashMap<>();
        state.relations.forEach((k, r) -> embargoBefore.put(k, r.embargo));

        final List<Treaties.Change> changes = new ArrayList<>(Treaties.expire(state, content, day, cap()));
        changes.addAll(Diplomacy.daily(state, content, day, this::allowHostility, cap()));
        // Balance of Power Phase 3c (docs/power/design.md section 14.3): tribute, revolts, treaties of submission switched off
        Subordination.enabled = NationsConfig.POWER.get() && NationsConfig.POWER_VASSALS.get();
        final Subordination.Day sub = Subordination.day(state, content, day, cap());
        changes.addAll(sub.changes());
        for (final Treaties.Change c : changes)
        {
            announce(c);
        }
        for (final Subordination.Payment p : sub.payments())
        {
            final Nation payer = state.nation(p.payer());
            final Nation lord = state.nation(p.lord());
            if (payer != null && lord != null && !payer.isAi() && payer.ownerUuid != null)
            {
                tell(payer.ownerUuid, Component.translatable("colonynations.diplomacy.tribute_paid", Diplomacy.fmt(p.paid()),
                    TradeService.currencyName(), name(lord), Diplomacy.fmt(p.due())).withStyle(ChatFormatting.YELLOW));
            }
        }
        if (sub.payments().stream().anyMatch(p -> state.nation(p.lord()) != null && !state.nation(p.lord()).isAi()))
        {
            service.governments().deliverRansoms(day);
        }
        for (final Envoy e : Envoys.due(state, day))
        {
            try
            {
                arrive(e, day);
            }
            catch (final RuntimeException ex)
            {
                ColonyNations.LOGGER.error("[colonynations] envoy {} could not be handled", e.id, ex);
            }
        }
        for (final Relation r : state.relations.values())
        {
            final Boolean before = embargoBefore.get(r.key());
            if (before != null && before != r.embargo)
            {
                final Nation ai = aiOf(r);
                final Nation player = playerOf(r);
                if (ai != null && player != null)
                {
                    tell(player.ownerUuid, Component.translatable(r.embargo ? "colonynations.diplomacy.embargo" : "colonynations.diplomacy.embargo_lifted",
                        name(ai)).withStyle(r.embargo ? ChatFormatting.RED : ChatFormatting.GREEN));
                }
            }
        }
        for (final Treaty t : state.treaties)
        {
            if (t.expiresDay >= 0 && t.expiresDay - day == WARN_DAYS)
            {
                final Nation x = state.nation(t.a);
                final Nation y = state.nation(t.b);
                if (x != null && y != null)
                {
                    final Nation player = x.isAi() ? y : x;
                    final Nation ai = x.isAi() ? x : y;
                    tell(player.ownerUuid, Component.translatable("colonynations.diplomacy.expires_soon", treatyName(t.type), name(ai),
                        String.valueOf(WARN_DAYS)).withStyle(ChatFormatting.YELLOW));
                }
            }
        }
        // Insight 3 ("trusted") once a player's nation reaches Friendly with an AI nation.
        for (final Relation r : state.relations.values())
        {
            final Nation ai = aiOf(r);
            final Nation player = playerOf(r);
            if (ai != null && player != null && player.ownerUuid != null
                && Diplomacy.view(state, player, ai, day).standing().atLeast(Standing.FRIENDLY))
            {
                Diplomacy.learn(ai, player.ownerUuid, Diplomacy.TRUSTED);
            }
        }
        syncEffects();
        service.markDirty();
    }

    private boolean allowHostility(final String kind, final String nationId, final String targetId)
    {
        return !NeoForge.EVENT_BUS.post(new HostilityEvent(kind, nationId, targetId)).isCanceled();
    }

    private Nation aiOf(final Relation r)
    {
        final Nation x = state().nation(r.a);
        final Nation y = state().nation(r.b);
        if (x == null || y == null || x.isAi() == y.isAi())
        {
            return null;
        }
        return x.isAi() ? x : y;
    }

    private Nation playerOf(final Relation r)
    {
        final Nation x = state().nation(r.a);
        final Nation y = state().nation(r.b);
        if (x == null || y == null || x.isAi() == y.isAi())
        {
            return null;
        }
        return x.isAi() ? y : x;
    }

    /** Tells the player nation's owner about a treaty change and posts the API events (AI-to-AI changes go to the news). */
    void announce(final Treaties.Change c)
    {
        final Treaty t = c.treaty();
        final Nation x = state().nation(t.a);
        final Nation y = state().nation(t.b);
        if (x == null || y == null)
        {
            return;
        }
        if (x.isAi() && y.isAi())
        {
            service.ai().announce(AiDiplomacy.news(c));
            return;
        }
        final Nation player = x.isAi() ? y : x;
        final Nation ai = x.isAi() ? x : y;
        switch (c.kind())
        {
            case EXPIRED -> tell(player.ownerUuid, Component.translatable("colonynations.diplomacy.expired", treatyName(t.type), name(ai))
                .withStyle(ChatFormatting.YELLOW));
            case WITHDRAWN -> {
                NeoForge.EVENT_BUS.post(new TreatyBrokenEvent(t.id, t.type, c.by(), c.by().equals(t.a) ? t.b : t.a));
                tell(player.ownerUuid, Component.translatable("colonynations.diplomacy.withdrawn", name(ai), treatyName(t.type))
                    .withStyle(ChatFormatting.RED));
            }
            case LAPSED -> tell(player.ownerUuid, Component.translatable("colonynations.diplomacy.lapsed", treatyName(t.type), name(ai))
                .withStyle(ChatFormatting.YELLOW));
            case BROKEN -> NeoForge.EVENT_BUS.post(new TreatyBrokenEvent(t.id, t.type, c.by(), c.by().equals(t.a) ? t.b : t.a));
            case SIGNED, RENEWED -> {
            }
        }
    }

    /** An envoy's day has come: it was lost, or the other nation answers. Public for the deal GameTest (spec 10 design 8.11). */
    public void arrive(final Envoy e, final long day)
    {
        final Nation from = state().nation(e.from);
        final Nation to = state().nation(e.to);
        if (from == null || to == null)
        {
            return;
        }
        if (e.lost)
        {
            state().log(new LedgerEntry(day, e.from, e.to, "colonynations.ledger.envoy_lost", List.of(Ledger.nation(e.to))), cap());
            tell(e.player, Component.translatable("colonynations.diplomacy.envoy_lost", name(to)).withStyle(ChatFormatting.RED));
            return;
        }
        Diplomacy.meet(state(), content(), from, to, day);
        switch (e.kind)
        {
            case INTRODUCE -> {
                meetPlayer(null, e.player, to, Diplomacy.MET);
                tell(e.player, Component.translatable("colonynations.diplomacy.introduced", name(to)).withStyle(ChatFormatting.GREEN));
            }
            case PROPOSE -> {
                final TreatyDef def = content().treaties.get(e.treaty);
                if (def != null)
                {
                    tell(e.player, answerText(from, to, def, propose(from, to, def, day, e.amount, e.installments), false));
                }
            }
            case RENEW -> {
                final Treaty t = Treaties.find(state(), e.treatyId);
                if (t == null)
                {
                    tell(e.player, Component.translatable("colonynations.diplomacy.treaty_gone").withStyle(ChatFormatting.GRAY));
                }
                else
                {
                    tell(e.player, answerText(from, to, content().treaties.get(t.type), renew(from, to, t, day), true));
                }
            }
            case GIFT -> {
                final double value = Diplomacy.gift(state(), from, to, e.amount, day, cap());
                tell(e.player, Component.translatable("colonynations.diplomacy.gift_given", name(to), fmt(value)).withStyle(ChatFormatting.GREEN));
            }
            case PROJECT -> service.projects().answer(e, from, to, day);
        }
        service.markDirty();
    }

    private Diplomacy.Answer propose(final Nation from, final Nation to, final TreatyDef def, final long day)
    {
        return propose(from, to, def, day, 0);
    }

    /** Same, with {@code payment} emeralds offered (spec 10's deal page; ignored while its deal rules are off). */
    private Diplomacy.Answer propose(final Nation from, final Nation to, final TreatyDef def, final long day, final int payment)
    {
        return propose(from, to, def, day, payment, 1);
    }

    /** Same, paid {@code installments} times (spec 10 part 3b2, overhaul design 8.13; once while recurring payments are off). */
    private Diplomacy.Answer propose(final Nation from, final Nation to, final TreatyDef def, final long day, final int payment,
                                     final int installments)
    {
        final Diplomacy.Answer a = Diplomacy.propose(state(), content(), from, to, def, day, aggressiveness(), DiplomacyService::modLoaded, cap(),
            Math.max(0, payment), Math.max(1, installments));
        if (a.accepted())
        {
            signed(from, to, a.treaty());
        }
        return a;
    }

    private Diplomacy.Answer renew(final Nation from, final Nation to, final Treaty t, final long day)
    {
        return Diplomacy.renew(state(), content(), from, to, t, day, aggressiveness(), DiplomacyService::modLoaded, cap());
    }

    /** After a signature: API event, more insight, hearsay of the partner's neighbours, effects. */
    private void signed(final Nation player, final Nation ai, final Treaty t)
    {
        NeoForge.EVENT_BUS.post(new TreatySignedEvent(t.id, t.type, t.a, t.b));
        if (player.ownerUuid != null)
        {
            Diplomacy.learn(ai, player.ownerUuid, Diplomacy.DEALT);
            final List<Nation> heard = Diplomacy.hearFrom(state(), ai, player.ownerUuid);
            if (!heard.isEmpty())
            {
                final MutableComponent names = Component.empty();
                for (int i = 0; i < heard.size(); i++)
                {
                    names.append(i == 0 ? Component.empty() : Component.literal(", ")).append(name(heard.get(i)));
                }
                tell(player.ownerUuid, Component.translatable("colonynations.diplomacy.heard", name(ai), names).withStyle(ChatFormatting.AQUA));
            }
        }
        syncEffects();
    }

    private Component answerText(final Nation from, final Nation ai, final TreatyDef def, final Diplomacy.Answer a, final boolean renewal)
    {
        final Component text = a.accepted()
            ? Component.translatable(renewal ? "colonynations.diplomacy.renewed" : "colonynations.diplomacy.accepted", name(ai),
                treatyName(def.id)).withStyle(ChatFormatting.GREEN)
            : Component.translatable(renewal ? "colonynations.diplomacy.renew_refused" : "colonynations.diplomacy.refused", name(ai),
                treatyName(def.id), Component.translatable(a.result().reason().key)).withStyle(ChatFormatting.RED);
        // Government Phase 3 (design section 17): the leader answers in character, then the reason in plain words.
        final Component says = service.governments().leaderSays(ai, a.accepted() ? "accept" : "refuse", null, day() * 31 + def.id.hashCode());
        final MutableComponent out = says == null ? text.copy() : Component.empty().append(says).append(" ").append(text);
        // Spec 10 Phase 5 part 3a (docs/overhaul/design.md 8.11): a counter-offer made with this answer.
        final Nation self = renewal || a.accepted() ? null : from;
        final com.aexm.colonynations.overhaul.diplomacy.Deals.Counter c = self == null ? null
            : com.aexm.colonynations.overhaul.diplomacy.Deals.counterOf(state(), self.id, ai.id, def.id, day());
        if (c != null && c.day == day())
        {
            out.append(" ").append(Component.translatable("colonynations.overhaul.deal.counter_answer", name(ai), treatyName(def.id),
                String.valueOf(c.ask), String.valueOf(c.daysLeft(day()) + 1)).withStyle(ChatFormatting.GOLD));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ actions

    /**
     * Runs one action for {@code self} (the player's nation). {@code from} is the player's settlement the request came
     * from (envoys leave there); in person the answer is immediate and no envoy is sent. Returns the status text.
     * Actions: propose:&lt;nation&gt;:&lt;type&gt;, renew:&lt;treaty&gt;, break:&lt;treaty&gt;, gift:&lt;nation&gt;:&lt;amount&gt;, introduce:&lt;nation&gt;.
     */
    public Component act(final ServerPlayer player, final Nation self, final Settlement from, final String action, final boolean inPerson)
    {
        final String[] p = action.split(":");
        final WorldState state = state();
        final long day = day();
        final String uuid = player.getStringUUID();
        switch (p[0])
        {
            case "propose" -> {
                final Nation ai = p.length > 2 ? knownAi(p[1], uuid, self) : null;
                final TreatyDef def = p.length > 2 ? content().treaties.get(p[2]) : null;
                if (ai == null || def == null || Diplomacy.insight(ai, insightHolder(uuid, self, ai)) < Diplomacy.MET)
                {
                    return error("colonynations.diplomacy.unknown_nation");
                }
                final Relation r = state.relation(self.id, ai.id);
                if (Treaties.onCooldown(r, def.id, day))
                {
                    return error("colonynations.diplomacy.cooldown", treatyName(def.id), String.valueOf(Treaties.cooldownLeft(r, def.id, day)));
                }
                if (inPerson)
                {
                    final Component text = answerText(self, ai, def, propose(self, ai, def, day), false);
                    service.markDirty();
                    return text;
                }
                return sendEnvoy(player, self, from, ai, Envoy.Kind.PROPOSE, def.id, null, 0);
            }
            case "renew" -> {
                final Treaty t = p.length > 1 ? Treaties.find(state, p[1]) : null;
                if (t == null || !t.involves(self.id))
                {
                    return error("colonynations.diplomacy.treaty_gone");
                }
                final Nation ai = state.nation(t.a.equals(self.id) ? t.b : t.a);
                final TreatyDef def = content().treaties.get(t.type);
                if (ai == null || def == null || !Treaties.canRenew(def, t, day))
                {
                    return error("colonynations.diplomacy.not_now");
                }
                if (inPerson)
                {
                    final Component text = answerText(self, ai, def, renew(self, ai, t, day), true);
                    service.markDirty();
                    return text;
                }
                return sendEnvoy(player, self, from, ai, Envoy.Kind.RENEW, null, t.id, 0);
            }
            case "break" -> {
                final Treaty t = p.length > 1 ? Treaties.find(state, p[1]) : null;
                if (t == null || !t.involves(self.id) || inPerson)
                {
                    return error("colonynations.diplomacy.treaty_gone");
                }
                final Nation ai = state.nation(t.a.equals(self.id) ? t.b : t.a);
                for (final Treaties.Change c : Treaties.breakTreaty(state, content(), t, self.id, day, cap()))
                {
                    announce(c);
                }
                syncEffects();
                service.markDirty();
                return Component.translatable("colonynations.diplomacy.broken", treatyName(t.type), ai == null ? Component.literal("?") : name(ai))
                    .withStyle(ChatFormatting.RED);
            }
            case "gift" -> {
                final Nation ai = p.length > 2 ? knownAi(p[1], uuid, self) : null;
                final int amount = p.length > 2 ? parse(p[2]) : -1;
                if (ai == null || !isGift(amount))
                {
                    return error("colonynations.diplomacy.unknown_nation");
                }
                if (!inPerson && Envoys.onTheRoad(state, self.id, ai.id) != null)
                {
                    return error("colonynations.diplomacy.envoy_busy", name(ai));
                }
                final Item currency = currencyItem();
                if (!take(player, currency, amount))
                {
                    return error("colonynations.diplomacy.no_currency", String.valueOf(amount), new ItemStack(currency).getHoverName());
                }
                if (inPerson)
                {
                    final double value = Diplomacy.gift(state, self, ai, amount, day, cap());
                    service.markDirty();
                    return Component.translatable("colonynations.diplomacy.gift_given", name(ai), fmt(value)).withStyle(ChatFormatting.GREEN);
                }
                return sendEnvoy(player, self, from, ai, Envoy.Kind.GIFT, null, null, amount);
            }
            case "introduce" -> {
                final Nation ai = p.length > 1 ? state.nation(p[1]) : null;
                if (ai == null || !ai.isAi() || !Diplomacy.knows(ai, uuid) && !Diplomacy.knows(ai, self.ownerUuid))
                {
                    return error("colonynations.diplomacy.unknown_nation");
                }
                return sendEnvoy(player, self, from, ai, Envoy.Kind.INTRODUCE, null, null, 0);
            }
            default -> {
                return error("colonynations.diplomacy.not_now");
            }
        }
    }

    Component sendEnvoy(final ServerPlayer player, final Nation self, final Settlement from, final Nation ai, final Envoy.Kind kind,
                        final String treaty, final String treatyId, final int amount)
    {
        return sendEnvoy(player.getStringUUID(), player.getGameProfile().getName(), self, from, ai, kind, treaty, treatyId, amount);
    }

    /**
     * Spec 10 Phase 5 part 3a (docs/overhaul/design.md 8.11): the deal page's proposal of {@code def} with
     * {@code payment} emeralds, by envoy from the faction's capital, with the Talks page's checks (insight met,
     * cooldown, one envoy on the road). The answer comes with the envoy, as any proposal's.
     */
    public Component proposeDeal(final String uuid, final String playerName, final Nation self, final Nation ai, final TreatyDef def,
                                 final int payment)
    {
        return proposeDeal(uuid, playerName, self, ai, def, payment, 1);
    }

    /** Same, with the payment offered {@code installments} times, one every 10 days (part 3b2, overhaul design 8.13). */
    public Component proposeDeal(final String uuid, final String playerName, final Nation self, final Nation ai, final TreatyDef def,
                                 final int payment, final int installments)
    {
        if (self == null || ai == null || def == null || !ai.isAi() || Diplomacy.insight(ai, insightHolder(uuid, self, ai)) < Diplomacy.MET)
        {
            return error("colonynations.diplomacy.unknown_nation");
        }
        final Relation r = state().relation(self.id, ai.id);
        if (Treaties.onCooldown(r, def.id, day()))
        {
            return error("colonynations.diplomacy.cooldown", treatyName(def.id), String.valueOf(Treaties.cooldownLeft(r, def.id, day())));
        }
        final Settlement from = state().settlement(self.capital);
        if (from == null)
        {
            return Component.translatable("colonynations.panel.audience_no_capital");
        }
        return sendEnvoy(uuid, playerName == null ? "?" : playerName, self, from, ai, Envoy.Kind.PROPOSE, def.id, null,
            Math.max(0, payment), Math.max(1, installments));
    }

    /**
     * Spec 10 Phase 5 part 3a (design 8.11): accepts {@code ai}'s counter-offer for {@code def}. The deal is judged again
     * with the asked payment: signed (the payment paid or owed), countered again, or refused (then the usual cooldown).
     */
    public Component acceptCounter(final Nation self, final Nation ai, final TreatyDef def)
    {
        final com.aexm.colonynations.overhaul.diplomacy.Deals.Counter c = self == null || ai == null || def == null ? null
            : com.aexm.colonynations.overhaul.diplomacy.Deals.counterOf(state(), self.id, ai.id, def.id, day());
        if (c == null)
        {
            return error("colonynations.overhaul.deal.lapsed");
        }
        final Component text = answerText(self, ai, def, propose(self, ai, def, day(), c.ask), false);
        service.markDirty();
        return text;
    }

    private Component sendEnvoy(final String uuid, final String playerName, final Nation self, final Settlement from, final Nation ai,
                                final Envoy.Kind kind, final String treaty, final String treatyId, final int amount)
    {
        return sendEnvoy(uuid, playerName, self, from, ai, kind, treaty, treatyId, amount, 1);
    }

    private Component sendEnvoy(final String uuid, final String playerName, final Nation self, final Settlement from, final Nation ai,
                                final Envoy.Kind kind, final String treaty, final String treatyId, final int amount, final int installments)
    {
        final WorldState state = state();
        if (Envoys.onTheRoad(state, self.id, ai.id) != null)
        {
            return error("colonynations.diplomacy.envoy_busy", name(ai));
        }
        final Settlement target = state.settlement(ai.capital);
        final double distance = distance(from, target);
        final Relation r = state.relation(self.id, ai.id);
        final boolean hostileLand = r != null && !Diplomacy.view(state, self, ai, day()).standing().atLeast(Standing.COLD);
        final Envoy e = Envoys.send(state, kind, self.id, ai.id, uuid, playerName, distance,
            NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), NationsConfig.CARAVAN_RISK_PER_1000.get(),
            com.aexm.colonynations.project.Projects.route(state, content(), self.id, ai.id), hostileLand,
            content().governments.get(ai.government), rng.nextDouble(), day(), cap(),
            // Capitals (docs/capitals/design.md 6.1): sent from the capital, an Envoy Hall hastens the envoy.
            com.aexm.colonynations.capital.HutEffects.haste(self, from));
        e.treaty = treaty;
        e.treatyId = treatyId;
        e.amount = amount;
        e.installments = installments;
        service.markDirty();
        return Component.translatable("colonynations.diplomacy.envoy_sent", name(ai), String.valueOf(e.answerDay - day()))
            .withStyle(ChatFormatting.GREEN);
    }

    public static double distance(final Settlement from, final Settlement to)
    {
        if (from == null || to == null || from.dimension == null || !from.dimension.equals(to.dimension))
        {
            return OTHER_DIMENSION_DISTANCE;
        }
        final double dx = from.x - to.x;
        final double dz = from.z - to.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** The AI nation with this id if the player (or the nation's owner) knows it. */
    Nation knownAi(final String id, final String uuid, final Nation self)
    {
        final Nation ai = state().nation(id);
        if (ai == null || !ai.isAi() || !(Diplomacy.knows(ai, uuid) || Diplomacy.knows(ai, self.ownerUuid)))
        {
            return null;
        }
        return ai;
    }

    /**
     * The player factions that meet a faction when {@code uuid} meets it: those the player leads, and (Factions module
     * 02) the faction the player is a member of, so a Lord's or Member's meeting counts for the whole faction.
     */
    private List<Nation> meetingFactions(final String uuid)
    {
        final List<Nation> out = new ArrayList<>(Diplomacy.nationsOf(state(), uuid));
        final Nation member = NationsConfig.factions() ? com.aexm.colonynations.faction.Factions.factionOf(state(), uuid) : null;
        if (member != null && !member.isAi() && !out.contains(member))
        {
            out.add(member);
        }
        return out;
    }

    /** Whose knowledge counts: the better of the player's own and the nation owner's. */
    String insightHolder(final String uuid, final Nation self, final Nation ai)
    {
        return Diplomacy.insight(ai, uuid) >= Diplomacy.insight(ai, self.ownerUuid) ? uuid : self.ownerUuid;
    }

    static boolean isGift(final int amount)
    {
        for (final int g : GIFTS)
        {
            if (g == amount)
            {
                return true;
            }
        }
        return false;
    }

    private static int parse(final String s)
    {
        try
        {
            return Integer.parseInt(s);
        }
        catch (final NumberFormatException e)
        {
            return -1;
        }
    }

    static Item currencyItem()
    {
        return TradeService.currency();
    }

    private static boolean take(final ServerPlayer player, final Item item, final int amount)
    {
        if (player.getInventory().countItem(item) < amount)
        {
            return false;
        }
        player.getInventory().clearOrCountMatchingItems(stack -> stack.is(item), amount, player.inventoryMenu.getCraftSlots());
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    private static Component error(final String key, final Object... args)
    {
        return Component.translatable(key, args).withStyle(ChatFormatting.RED);
    }

    // ------------------------------------------------------------------------------------------------ effects

    /** Brings real colonies in line with the treaties: Friend rank for open borders, native alliance mirroring. */
    public void syncEffects()
    {
        if (!enabled())
        {
            return;
        }
        try
        {
            syncBorders();
            if (NationsConfig.MIRROR_NATIVE_ALLIANCE.get())
            {
                syncAlliances();
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.error("[colonynations] could not apply treaty effects", e);
        }
    }

    private void syncBorders()
    {
        final WorldState state = state();
        final long day = day();
        for (final Nation ai : state.nations.values())
        {
            if (!ai.isAi())
            {
                continue;
            }
            final Set<String> open = new LinkedHashSet<>();
            for (final Nation p : state.nations.values())
            {
                if (!p.isAi() && !p.ended() && p.ownerUuid != null && Treaties.covers(state, content(), p.id, ai.id, "open_borders", day))
                {
                    open.add(p.ownerUuid);
                    if (NationsConfig.factions())
                    {
                        // Spec 02 Phase 3 (risk R-F7): every member of the player faction, not only its Sovereign.
                        open.addAll(p.members.keySet());
                    }
                }
            }
            for (final String sid : ai.settlements)
            {
                final Settlement s = state.settlement(sid);
                final IColony colony = s == null ? null : RealColonies.colony(s);
                if (colony == null)
                {
                    continue;
                }
                final IPermissions perms = colony.getPermissions();
                for (final String uuid : open)
                {
                    if (s.bordersOpenTo.contains(uuid))
                    {
                        continue;
                    }
                    final UUID id = uuidOf(uuid);
                    if (id != null && perms.getRank(id).getId() == perms.getRankNeutral().getId()
                        && perms.addPlayer(id, playerName(id), perms.getRankFriend()))
                    {
                        s.bordersOpenTo.add(uuid);
                        service.markDirty();
                        tell(uuid, Component.translatable("colonynations.diplomacy.borders_open", s.name).withStyle(ChatFormatting.GREEN));
                    }
                }
                for (final String uuid : List.copyOf(s.bordersOpenTo))
                {
                    if (open.contains(uuid))
                    {
                        continue;
                    }
                    final UUID id = uuidOf(uuid);
                    if (id != null && perms.getRank(id).getId() == perms.getRankFriend().getId())
                    {
                        perms.removePlayer(id);
                        tell(uuid, Component.translatable("colonynations.diplomacy.borders_closed", s.name).withStyle(ChatFormatting.YELLOW));
                    }
                    s.bordersOpenTo.remove(uuid);
                    service.markDirty();
                }
            }
        }
    }

    private void syncAlliances()
    {
        final WorldState state = state();
        final long day = day();
        for (final Nation p : state.nations.values())
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            for (final String psid : p.settlements)
            {
                final Settlement ps = state.settlement(psid);
                final IColony own = ps == null ? null : RealColonies.colony(ps);
                if (own == null)
                {
                    continue;
                }
                final IColonyConnectionManager links = own.getConnectionManager();
                for (final Nation ai : state.nations.values())
                {
                    if (!ai.isAi() || state.relation(p.id, ai.id) == null)
                    {
                        continue;
                    }
                    final boolean allied = Treaties.covers(state, content(), p.id, ai.id, "alliance", day);
                    for (final String asid : ai.settlements)
                    {
                        final Settlement as = state.settlement(asid);
                        final IColony other = as == null ? null : RealColonies.colony(as);
                        if (other == null || !(links.getDirectlyConnectedColonies().containsKey(other.getID())
                            || links.getIndirectlyConnectedColonies().containsKey(other.getID())))
                        {
                            continue; // MineColonies only shows diplomacy between colonies joined by gate houses
                        }
                        final DiplomacyStatus status = links.getColonyDiplomacyStatus(other.getID());
                        if (allied && status == DiplomacyStatus.NEUTRAL)
                        {
                            links.triggerConnectionEvent(new ConnectionEvent(other.getID(), other.getName(), ConnectionEventType.ALLY_CONFIRMED));
                        }
                        else if (!allied && status == DiplomacyStatus.ALLIES)
                        {
                            links.triggerConnectionEvent(new ConnectionEvent(other.getID(), other.getName(), ConnectionEventType.NEUTRAL_SET));
                        }
                    }
                }
            }
        }
    }

    private static UUID uuidOf(final String s)
    {
        try
        {
            return s == null ? null : UUID.fromString(s);
        }
        catch (final IllegalArgumentException e)
        {
            return null;
        }
    }

    /** A player's name from a UUID string ("player" when unknown). */
    String playerName(final String uuid)
    {
        final UUID id = uuidOf(uuid);
        return id == null ? "player" : playerName(id);
    }

    private String playerName(final UUID id)
    {
        final ServerPlayer online = service.server().getPlayerList().getPlayer(id);
        if (online != null)
        {
            return online.getGameProfile().getName();
        }
        final var cache = service.server().getProfileCache();
        return cache == null ? "player" : cache.get(id).map(GameProfile::getName).orElse("player");
    }

    // ------------------------------------------------------------------------------------------------ text helpers

    /** Sends a chat line to the player with this UUID if they are online. */
    void tell(final String uuid, final Component text)
    {
        final UUID id = uuidOf(uuid);
        final ServerPlayer p = id == null ? null : service.server().getPlayerList().getPlayer(id);
        if (p != null)
        {
            p.sendSystemMessage(text);
        }
    }

    public static Component name(final Nation n)
    {
        if (n == null)
        {
            return Component.literal("?");
        }
        if (n.nameForm != null && !n.nameForm.isEmpty())
        {
            return Component.translatable(n.nameForm, n.name);
        }
        return Component.literal(n.name == null ? n.id : n.name);
    }

    public static Component culture(final Nation n)
    {
        return n.culture == null ? Component.literal("-") : Component.translatable("colonynations.culture." + n.culture);
    }

    public static Component treatyName(final String type)
    {
        return Component.translatable("colonynations.treaty." + type);
    }

    static String fmt(final double v)
    {
        final double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }

    static String signed(final double v)
    {
        return (v > 0 ? "+" : "") + fmt(v);
    }

    // ------------------------------------------------------------------------------------------------ admin and tests

    /** Lines for {@code /colonynations diplomacy}. */
    public List<Component> adminReport(final ServerPlayer player, final Nation self)
    {
        final WorldState state = state();
        final long day = day();
        final List<Component> out = new ArrayList<>();
        final List<Envoy> envoys = Envoys.of(state, self.id);
        int known = 0;
        for (final Nation ai : state.nations.values())
        {
            if (!ai.isAi() || ai.ended() || !(Diplomacy.knows(ai, player.getStringUUID()) || state.relation(self.id, ai.id) != null))
            {
                continue;
            }
            known++;
            final Diplomacy.View v = Diplomacy.view(state, self, ai, day);
            final StringBuilder treaties = new StringBuilder();
            for (final Treaty t : Treaties.between(state, self.id, ai.id, day))
            {
                treaties.append(treaties.length() == 0 ? "" : ", ").append(t.type).append(" ").append(t.id)
                    .append(t.expiresDay < 0 ? "" : " (" + (t.expiresDay - day) + "d)");
            }
            out.add(Component.translatable("colonynations.command.diplomacy.nation", name(ai), ai.id,
                Component.translatable(v.standing().translationKey()), fmt(v.opinion()), fmt(v.trust()),
                treaties.length() == 0 ? "-" : treaties.toString(), String.valueOf(Diplomacy.insight(ai, player.getStringUUID()))));
        }
        for (final Envoy e : envoys)
        {
            out.add(Component.translatable("colonynations.command.diplomacy.envoy", e.kind.name().toLowerCase(java.util.Locale.ROOT),
                name(state.nation(e.to)), String.valueOf(e.answerDay - day), String.valueOf(e.lost)));
        }
        out.add(0, Component.translatable("colonynations.command.diplomacy.header", name(self), String.valueOf(day), String.valueOf(known),
            String.valueOf(envoys.size())));
        return out;
    }

    public Component adminMeet(final ServerPlayer player, final Nation self, final Nation ai)
    {
        meetPlayer(player, player.getStringUUID(), ai, Diplomacy.MET);
        return Component.translatable("colonynations.command.diplomacy.met", name(ai));
    }

    /** Test helper: moves the relation so the nation's opinion and/or trust of {@code self} come out at the targets today. */
    public Component adminSet(final ServerPlayer player, final Nation self, final Nation ai, final Double opinion, final Double trust)
    {
        meetPlayer(player, player.getStringUUID(), ai, Diplomacy.MET);
        final Relation r = Diplomacy.meet(state(), content(), self, ai, day());
        final Diplomacy.View now = Diplomacy.view(state(), self, ai, day());
        if (opinion != null)
        {
            // From the parts, not from the clamped total: base + modifiers + towns = target.
            r.base = opinion - now.modifiers() - now.towns();
        }
        if (trust != null)
        {
            final double townPart = now.townCount() == 0 ? 0 : now.trust() - now.relationTrust();
            r.trust = Math.max(0, Math.min(100, trust - townPart));
        }
        service.markDirty();
        final Diplomacy.View v = Diplomacy.view(state(), self, ai, day());
        return Component.translatable("colonynations.command.diplomacy.set", name(ai), fmt(v.opinion()), fmt(v.trust()),
            Component.translatable(v.standing().translationKey()));
    }

    /** Test helper: proposes at once (as in person) and shows every part of the formula. */
    public Component adminPropose(final ServerPlayer player, final Nation self, final Nation ai, final String treaty)
    {
        final TreatyDef def = content().treaties.get(treaty);
        if (def == null)
        {
            return error("colonynations.command.unknown", treaty);
        }
        meetPlayer(player, player.getStringUUID(), ai, Diplomacy.MET);
        final Diplomacy.Answer a = propose(self, ai, def, day());
        service.markDirty();
        final ProposalEvaluator.Result res = a.result();
        return Component.translatable("colonynations.command.diplomacy.answer", name(ai), treatyName(def.id),
            Component.translatable(res.reason().key), fmt2(res.utility()), fmt2(res.terms()), fmt2(res.relation()), fmt2(res.needs()),
            fmt2(res.risk()), fmt2(res.threshold()));
    }

    public Component adminBreak(final Nation self, final String treatyId)
    {
        final Treaty t = Treaties.find(state(), treatyId);
        if (t == null || !t.involves(self.id))
        {
            return error("colonynations.diplomacy.treaty_gone");
        }
        final Nation ai = state().nation(t.a.equals(self.id) ? t.b : t.a);
        for (final Treaties.Change c : Treaties.breakTreaty(state(), content(), t, self.id, day(), cap()))
        {
            announce(c);
        }
        syncEffects();
        service.markDirty();
        return Component.translatable("colonynations.diplomacy.broken", treatyName(t.type), name(ai)).withStyle(ChatFormatting.RED);
    }

    private static String fmt2(final double v)
    {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    // ------------------------------------------------------------------------------------------------ network

    /** A Nations page asked for a view or clicked a button (server thread). */
    public static void onRequest(final ServerPlayer player, final NationsRequestPayload payload)
    {
        NationsService.current().ifPresent(svc -> {
            try
            {
                svc.diplomacy().handle(player, payload);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] Nations page request failed", e);
            }
        });
    }

    void handle(final ServerPlayer player, final NationsRequestPayload payload)
    {
        // Realm Ledger (spec 09 Phase 3c): while the book is on, the window's first row opens the same page in the book.
        final NationsViewPayload view = com.aexm.colonynations.ledger.pages.TownHallLinks.decorate(
            view(player, payload.colonyId(), payload.dimension(), payload.action()), payload.action());
        if (view != null)
        {
            PacketDistributor.sendToPlayer(player, view);
        }
    }

    /**
     * What the Nations page of this colony shows {@code player} after {@code action} (a page such as "open",
     * "nation:&lt;id&gt;", "ledger", "confirmbreak:&lt;treaty&gt;", or an action that changes something: propose, renew,
     * break, gift, introduce). Null when the colony does not exist. Everything is checked here: the client is never
     * trusted (rank in the colony, known nations, treaty rules).
     */
    public NationsViewPayload view(final ServerPlayer player, final int colonyId, final ResourceLocation dimensionId, final String request)
    {
        final ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, dimensionId);
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(colonyId, dim);
        if (colony == null)
        {
            return null;
        }
        final NationsViews views = new NationsViews(service, this);
        // The Government page (Factions module 01) has its own switch (config government.enabled), so it also works
        // when diplomacy is off; so do the hub's Outpost page (Factions module 05, config outposts.enabled) and the Religion
        // page (Factions module 07, switch religion.enabled).
        if (!enabled() && !(request != null && (GovernmentService.isAction(request) || OutpostWindow.isAction(request)
            || ReligionViews.isAction(request))))
        {
            return views.message(colonyId, Component.translatable("colonynations.gui.disabled"));
        }
        final String dimension = dimensionId.toString();
        Settlement s = PlayerNations.find(state(), dimension, colony.getID());
        if (s == null)
        {
            // A colony Colony Nations has not seen yet (made by a command or another mod): record it now.
            MineColoniesHooks.registerPlayerColony(service, colony);
            s = PlayerNations.find(state(), dimension, colony.getID());
        }
        if (s == null)
        {
            return views.message(colonyId, Component.translatable("colonynations.gui.disabled"));
        }
        if (!s.playerOwned)
        {
            return views.message(colonyId, Component.translatable("colonynations.gui.ai_colony", name(state().nation(s.nation))));
        }
        final Rank rank = colony.getPermissions().getRank(player);
        final Nation self = state().nation(s.nation);
        if (self == null || rank == null || !rank.isColonyManager())
        {
            return views.message(colonyId, Component.translatable("colonynations.gui.no_rank"));
        }
        final String action = request == null ? "" : request;
        if (GovernmentService.isAction(action))
        {
            // The Town Hall's Government page (Factions module 01); same checks as above, own pages.
            return service.governments().view(player, colony, self, action);
        }
        if (OutpostWindow.isAction(action))
        {
            // The Outpost page on an outpost's Town Hall (Factions module 05 Phase 3c); same checks as above.
            return OutpostWindow.view(service, player, colony, self, s, action);
        }
        if (ReligionViews.isAction(action))
        {
            // The Town Hall's Religion page (Factions module 07, docs/religion/design.md section 24).
            return ReligionViews.view(service, colony, self, action);
        }
        Component status = Component.empty();
        String page = action;
        if (action.startsWith("propose:") || action.startsWith("renew:") || action.startsWith("break:") || action.startsWith("gift:")
            || action.startsWith("introduce:"))
        {
            final String target = targetOf(action, self);
            status = act(player, self, s, action, false);
            page = target == null ? "open" : "nation:" + target;
        }
        else if (TradeService.isAction(action))
        {
            status = service.trade().act(player, self, colony, action);
            page = service.trade().pageAfter(action, TradeService.lotsOf(action));
        }
        else if (ProjectService.isAction(action))
        {
            status = service.projects().act(player, self, colony, action);
            page = service.projects().pageAfter(action);
        }
        else if (EventService.isAction(action))
        {
            status = service.events().act(player, action);
            page = service.events().pageAfter(action);
        }
        views.colony(colony);
        return views.build(player, colony.getID(), self, page, status);
    }

    /** The other nation an action is about, for the page shown after it. */
    private String targetOf(final String action, final Nation self)
    {
        final String[] p = action.split(":");
        if (p.length < 2)
        {
            return null;
        }
        if (p[0].equals("renew") || p[0].equals("break"))
        {
            final Treaty t = Treaties.find(state(), p[1]);
            return t == null ? null : (t.a.equals(self.id) ? t.b : t.a);
        }
        return p[1];
    }

    // ------------------------------------------------------------------------------------------------ in person

    /** What the player can do in person with this AI nation: proposals worth making, renewals, gifts (TalkService menu). */
    public record Option(String action, Component label, Component hover)
    {
    }

    public List<Option> inPersonOptions(final ServerPlayer player, final Nation self, final Nation ai)
    {
        final List<Option> out = new ArrayList<>();
        final long day = day();
        final Relation r = state().relation(self.id, ai.id);
        for (final Treaty t : Treaties.between(state(), self.id, ai.id, day))
        {
            final TreatyDef def = content().treaties.get(t.type);
            if (def != null && Treaties.canRenew(def, t, day))
            {
                out.add(new Option("renew:" + t.id, Component.translatable("colonynations.talk.diplomacy.renew", treatyName(t.type)),
                    Component.translatable("colonynations.gui.treaty_line", treatyName(t.type), String.valueOf(t.expiresDay - day))));
            }
        }
        for (final TreatyDef def : content().treaties.values())
        {
            if (!def.proposable || def.subordinate && !Subordination.enabled || !Treaties.offered(def) || Treaties.onCooldown(r, def.id, day))
            {
                continue;
            }
            final ProposalEvaluator.Result res = Diplomacy.evaluate(state(), content(), self, ai, def, day, aggressiveness(),
                DiplomacyService::modLoaded, null);
            if (NationsViews.hardRefusal(res.reason()))
            {
                continue; // already active, standing too low, not allowed: not worth a button in person
            }
            out.add(new Option("propose:" + ai.id + ":" + def.id, Component.translatable("colonynations.talk.diplomacy.propose", treatyName(def.id)),
                new NationsViews(service, this).hint(def, res, Diplomacy.insight(ai, insightHolder(player.getStringUUID(), self, ai)))));
        }
        final Item currency = currencyItem();
        for (final int g : GIFTS)
        {
            out.add(new Option("gift:" + ai.id + ":" + g, Component.translatable("colonynations.talk.diplomacy.gift", String.valueOf(g),
                new ItemStack(currency).getHoverName()), Component.translatable("colonynations.gui.gift", String.valueOf(g),
                new ItemStack(currency).getHoverName(), fmt(Diplomacy.giftOpinion(g)))));
        }
        return out;
    }
}
