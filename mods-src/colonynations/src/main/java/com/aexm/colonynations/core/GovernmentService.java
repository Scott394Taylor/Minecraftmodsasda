package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.GovernmentChangedEvent;
import com.aexm.colonynations.api.event.StabilityThresholdEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.council.CouncilJobs;
import com.aexm.colonynations.council.CouncilSeatModule;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovEventDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.government.Climates;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.data.PolicyDef;
import com.aexm.colonynations.government.Delegation;
import com.aexm.colonynations.government.GovEvents;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.GovernmentDay;
import com.aexm.colonynations.government.GovernmentSelector;
import com.aexm.colonynations.government.LeaderLines;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.government.Sultanate;
import com.aexm.colonynations.government.Ministries;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.government.Reforms;
import com.aexm.colonynations.government.Successions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import net.minecraft.server.level.ServerPlayer;
import com.aexm.colonynations.war.Captives;
import com.aexm.colonynations.war.Wars;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.citizen.Skill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Government v2 on the server (spec 01 Phase 1; docs/government/design.md): keeps every AI nation's government state
 * in place (also for saves from before it), lets a player colony choose its government, staffs the council seats and
 * builds the Town Hall's Government page. Everything a client asks is checked here: the page is only served to a
 * colony manager ({@link DiplomacyService#view}), and each action re-checks the config, the seat and the citizen.
 * <p>
 * Pages ("gov" opens the overview): gov:overview, gov:council, gov:traits, gov:institutions, gov:basis, gov:choose,
 * gov:confirm:&lt;government&gt;, gov:appoint:&lt;seat&gt;, gov:policies. Actions: gov:adopt:&lt;government&gt;,
 * gov:hire:&lt;seat&gt;:&lt;citizen id&gt;, gov:fire:&lt;seat&gt;, gov:policy:&lt;policy&gt; (Phase 2: put a policy to the
 * council, or decree it), gov:repeal:&lt;policy&gt;.
 */
public final class GovernmentService
{
    private static final int ENSURE_INTERVAL = 200;
    private static final String SKILL_KEY = "com.minecolonies.coremod.gui.citizen.skills.";

    private final NationsService service;

    GovernmentService(final NationsService service)
    {
        this.service = service;
    }

    public static boolean isAction(final String action)
    {
        return action.equals("gov") || action.startsWith("gov:");
    }

    private WorldState state()
    {
        return service.state();
    }

    private Content content()
    {
        return service.content();
    }

    void tick(final long ticks)
    {
        final GovernmentDay.Settings cfg = NationsConfig.governmentDay();
        Policies.active = cfg.policies();
        Ministries.active = cfg.ministries();
        Captives.active = NationsConfig.captives();
        Captives.labourActive = NationsConfig.captiveLabour();
        com.aexm.colonynations.war.CaptiveCitizens.active = NationsConfig.captiveCitizens();
        com.aexm.colonynations.government.Franchise.rule = NationsConfig.polisFranchise();
        Sultanate.active = NationsConfig.sultanate();
        Sultanate.protectedShare = NationsConfig.protectedShare();
        Institutions.active = NationsConfig.institutions();
        if (ticks % ENSURE_INTERVAL == 1)
        {
            ensureAll();
        }
    }

    /**
     * Gives every AI nation that has none a government state (nations from saves made before Government v2, and
     * nations whose government id no longer exists in the datapack). New nations get theirs at founding.
     *
     * @return how many nations were set up.
     */
    public int ensureAll()
    {
        final Content content = content();
        if (content.governments.isEmpty())
        {
            return 0;
        }
        int n = 0;
        for (final Nation nation : state().nations.values())
        {
            if (!nation.isAi())
            {
                continue;
            }
            final boolean unknown = nation.government == null || !content.governments.containsKey(nation.government);
            if (nation.gov != null && !unknown)
            {
                continue;
            }
            final Settlement capital = state().settlement(nation.capital);
            final String climate = climateOf(capital);
            final CultureDef culture = content.cultures.get(nation.culture);
            final NameList names = culture == null ? null : content.nameLists.get(culture.names);
            final long seed = Governments.legacySeed(nation);
            if (unknown)
            {
                final String before = nation.government;
                final String style = capital == null ? null : capital.stylePack != null ? capital.stylePack : capital.plannedStyle;
                Governments.found(nation, content, culture, climate, style, names, seed, state().day);
                NeoForge.EVENT_BUS.post(new GovernmentChangedEvent(nation.id, before, nation.government));
            }
            else
            {
                Governments.setUp(nation, content, culture, climate, names, seed, state().day, true);
            }
            n++;
        }
        if (n > 0)
        {
            service.markDirty();
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------------ Phase 2: daily

    /**
     * One day of government for every faction (Phase 2, docs/government/design.md sections 11 to 13): stats drift,
     * Influence is earned, AI rulers name heirs and review their policies, player factions keep only the policies
     * their Town Hall has slots for. Successions and Polis elections run with the AI's leader changes (AiService).
     */
    public void onNewDay(final long day)
    {
        if (!NationsConfig.government())
        {
            return;
        }
        final GovernmentDay.Day result = GovernmentDay.run(state(), content(), day, NationsConfig.governmentDay(), this::playerContext,
            this::playerSupport, NationsConfig.reforms(AiService.settings()), NationsConfig.events(AiService.settings()));
        for (final GovEvents.Fired f : result.events())
        {
            try
            {
                announce(f, day);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] could not announce event {} of {}", f.event(), f.nation().id, e);
            }
        }
        for (final Reforms.Change c : result.reforms())
        {
            try
            {
                announce(c, day);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] could not announce {} of {}", c.kind(), c.nation().id, e);
            }
        }
        for (final Captives.News c : result.captives())
        {
            try
            {
                announce(c, day);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] could not announce captives {} of {}", c.kind(), c.holder(), e);
            }
        }
        for (final Sultanate.News s : result.sultanate())
        {
            try
            {
                announce(s, day);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] could not announce {} of {}", s.kind(), s.faction(), e);
            }
        }
        deliverRansoms(day);
        service.markDirty();
    }

    /**
     * Design section 24.6: news of an AI Sultanate's levy, accession donative and Janissary revolt, for the player
     * factions that know it (public events, like a rising).
     */
    public void announce(final Sultanate.News s, final long day)
    {
        final Nation n = s == null ? null : state().nation(s.faction());
        if (n == null)
        {
            return;
        }
        final String key = "colonynations.news.sultanate." + s.kind().name().toLowerCase(Locale.ROOT);
        final String paid = String.valueOf((int) Math.round(s.emeralds()));
        final List<String> args = List.of(Ledger.nation(n.id), String.valueOf(s.count()), paid);
        final Component text = Component.translatable(key, DiplomacyService.name(n), String.valueOf(s.count()), paid).withStyle(ChatFormatting.GRAY);
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended() || p.ownerUuid == null || !Diplomacy.knows(n, p.ownerUuid))
            {
                continue;
            }
            state().log(new LedgerEntry(day, p.id, n.id, key, args), DiplomacyService.cap());
            service.diplomacy().tell(p.ownerUuid, text);
        }
    }

    // ------------------------------------------------------------------------------------------------ Phase 7: captives

    /**
     * Design section 23.7: news of captives for the player factions involved (holder or home) and, for AI factions, for
     * player factions that know the holder. A player's own captives' news also goes to its members.
     */
    public void announce(final Captives.News c, final long day)
    {
        if (c == null || c.kind() == Captives.Kind.TAKEN)
        {
            return;
        }
        final Nation holder = state().nation(c.holder());
        final Nation home = c.home() == null ? null : state().nation(c.home());
        if (holder == null)
        {
            return;
        }
        final String key = "colonynations.news.captives." + c.kind().name().toLowerCase(Locale.ROOT);
        final List<String> args = List.of(Ledger.nation(holder.id), home == null ? "-" : Ledger.nation(home.id), String.valueOf(c.count()),
            String.valueOf(c.emeralds()));
        final Component text = Component.translatable(key, DiplomacyService.name(holder), home == null ? Component.literal("-") : DiplomacyService.name(home),
            String.valueOf(c.count()), String.valueOf(c.emeralds())).withStyle(ChatFormatting.GRAY);
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            final boolean own = p.id.equals(holder.id) || home != null && p.id.equals(home.id);
            if (!own && (p.ownerUuid == null || !holder.isAi() || !Diplomacy.knows(holder, p.ownerUuid)))
            {
                continue;
            }
            state().log(new LedgerEntry(day, p.id, null, key, args), DiplomacyService.cap());
            final Set<String> to = new HashSet<>();
            if (p.ownerUuid != null)
            {
                to.add(p.ownerUuid);
            }
            if (own)
            {
                to.addAll(p.members.keySet());
            }
            for (final String uuid : to)
            {
                service.diplomacy().tell(uuid, text);
            }
        }
    }

    /**
     * Ransom and tribute owed to player factions ({@code GovState.ransomDue}, {@code tributeDue}) leave as emeralds by a PAY caravan to the capital colony,
     * addressed to the faction's owner (the same delivery as a trade contract's payment).
     */
    public void deliverRansoms(final long day)
    {
        for (final Nation n : List.copyOf(state().nations.values()))
        {
            if (n.isAi() || n.ended() || n.gov == null || n.gov.ransomDue < 1 && n.gov.tributeDue < 1 || n.ownerUuid == null)
            {
                continue;
            }
            final Settlement cap = state().settlement(n.capital);
            if (cap == null || cap.colonyId < 0)
            {
                continue;
            }
            if (n.gov.ransomDue >= 1)
            {
                final int items = (int) Math.floor(n.gov.ransomDue);
                pay(n, cap, items, day);
                n.gov.ransomDue = Math.max(0, n.gov.ransomDue - items);
                service.diplomacy().tell(n.ownerUuid, Component.translatable("colonynations.gov.captives.ransom_sent", String.valueOf(items),
                    TradeService.currencyName(), cap.name).withStyle(ChatFormatting.GREEN));
            }
            // Balance of Power Phase 3c (docs/power/design.md section 14.3): tribute owed under a treaty of submission
            if (n.gov.tributeDue >= 1)
            {
                final int items = (int) Math.floor(n.gov.tributeDue);
                pay(n, cap, items, day);
                n.gov.tributeDue = Math.max(0, n.gov.tributeDue - items);
                service.diplomacy().tell(n.ownerUuid, Component.translatable("colonynations.diplomacy.tribute_sent", String.valueOf(items),
                    TradeService.currencyName(), cap.name).withStyle(ChatFormatting.GREEN));
            }
        }
    }

    /** A PAY caravan carrying {@code items} of the currency to the faction's capital colony, addressed to its owner. */
    private void pay(final Nation n, final Settlement cap, final int items, final long day)
    {
        final com.aexm.colonynations.trade.Caravan c = com.aexm.colonynations.trade.Caravans.send(state(),
            com.aexm.colonynations.trade.Caravan.Kind.PAY, cap.id, n.id, n.id, cap.colonyId, cap.dimension, n.ownerUuid,
            service.diplomacy().playerName(n.ownerUuid), 0, NationsConfig.CARAVAN_BLOCKS_PER_DAY.get(), 0, false, 1, day);
        com.aexm.colonynations.trade.Caravans.load(c, "currency",
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(TradeService.currency()).toString(), items, 0);
    }

    /** Captives page actions (Sovereign's view): release, free, ask a ransom of {@code home}'s people. */
    public Component captiveAction(final Nation self, final String action, final String homeId)
    {
        final long day = state().day;
        final Nation home = state().nation(homeId);
        if (home == null || Captives.held(state(), self.id, homeId) <= 0)
        {
            return Component.translatable("colonynations.gov.captives.result.none");
        }
        final Captives.News n = switch (action)
        {
            case "release" -> Captives.release(state(), self, homeId, day);
            case "free" -> Captives.free(state(), content(), self, homeId, day);
            case "ransom" -> Captives.ransom(state(), content(), self, homeId, Captives.held(state(), self.id, homeId), day);
            default -> null;
        };
        if (n == null)
        {
            return Component.translatable("ransom".equals(action) ? "colonynations.gov.captives.result.cannot_pay" : "colonynations.gov.captives.result.none",
                DiplomacyService.name(home));
        }
        announce(n, day);
        deliverRansoms(day);
        service.markDirty();
        return Component.translatable("colonynations.gov.captives.result." + n.kind().name().toLowerCase(Locale.ROOT), String.valueOf(n.count()),
            DiplomacyService.name(home), String.valueOf(n.emeralds()));
    }

    private void captivesPage(final List<Row> rows, final Nation self)
    {
        final GovState st = self.gov;
        if (!Captives.active)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.captives.off")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.captives.note")));
        final List<String> exits = Captives.exits(content(), self);
        final GovernmentDef g = content().governments.get(self.government);
        rows.add(Row.line(g != null && g.captiveLabor != null
            ? Component.translatable(Captives.labourActive ? "colonynations.gov.captives.labour" : "colonynations.gov.captives.labour_off",
                Component.translatable("colonynations.gov.captives.work." + g.captiveLabor.work))
            : Component.translatable("colonynations.gov.captives.no_labour"), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.gov.captives.exits", exitsText(exits))));
        final int held = Captives.held(state(), self.id);
        rows.add(Row.line(Component.translatable("colonynations.gov.captives.held", String.valueOf(held), fmt(st.captiveRatio),
            fmt(Captives.stability(st))), held > 0 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        if (held == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.captives.none")));
        }
        else
        {
            // Phase 7 part 3 (design 25.5): how many live in the capital as citizens.
            final int living = com.aexm.colonynations.war.CaptiveCitizens.living(state(), self.id);
            final Settlement site = com.aexm.colonynations.war.CaptiveCitizens.site(state(), self);
            rows.add(Row.line(site == null || !com.aexm.colonynations.war.CaptiveCitizens.active
                ? Component.translatable("colonynations.gov.captives.living_none")
                : Component.translatable("colonynations.gov.captives.living", String.valueOf(living), site.name)));
        }
        for (final String h : Captives.homes(state(), self.id))
        {
            final Nation home = state().nation(h);
            final int count = Captives.held(state(), self.id, h);
            final Component name = home == null ? Component.literal("-") : DiplomacyService.name(home);
            rows.add(Row.line(Component.translatable("colonynations.gov.captives.group", String.valueOf(count), name,
                Wars.atWar(state(), self.id, h) ? Component.translatable("colonynations.gov.captives.at_war") : Component.empty()), NationsViewPayload.HEADER));
            if (exits.contains(Captives.RANSOM) && home != null && home.isAi())
            {
                rows.add(Row.button(Component.translatable("colonynations.gov.captives.ask_ransom", String.valueOf(count * Captives.RANSOM_PRICE),
                    TradeService.currencyName()), "gov:captive_ransom:" + h, Component.translatable("colonynations.gov.captives.ask")));
            }
            if (exits.contains(Captives.MANUMISSION))
            {
                rows.add(Row.button(Component.translatable("colonynations.gov.captives.free_line"), "gov:captive_free:" + h,
                    Component.translatable("colonynations.gov.captives.free")));
            }
            rows.add(Row.button(Component.translatable("colonynations.gov.captives.release_line"), "gov:captive_release:" + h,
                Component.translatable("colonynations.gov.captives.release")));
        }
        final int ours = Captives.heldFrom(state(), self.id);
        if (ours > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.captives.ours", String.valueOf(ours)), NationsViewPayload.WARN));
        }
        if (st.ransomDue >= 1)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.captives.due", fmt(st.ransomDue), TradeService.currencyName())));
        }
    }

    private static Component exitsText(final List<String> exits)
    {
        final MutableComponent out = Component.empty();
        for (final String e : exits)
        {
            out.append(Component.translatable("colonynations.gov.captives.exit." + e)).append(", ");
        }
        return out.append(Component.translatable("colonynations.gov.captives.exit.release"));
    }

    // ------------------------------------------------------------------------------------------------ Phase 6: events

    /**
     * Phase 6 part 2 (design section 22.6): a new ruler a choice brought in (as any succession), then the news. An AI
     * faction's event and answer go to every player faction that knows it; a player's own event goes to its owner and
     * members (pending: answer on the Events page; defaulted: the council chose).
     */
    public void announce(final GovEvents.Fired f, final long day)
    {
        final Nation n = f.nation();
        if (f.succession() != null)
        {
            service.ai().succeeded(f.succession(), day);
        }
        final String base = "colonynations.gov_event." + f.event();
        final String key;
        final Component text;
        final List<String> args;
        switch (f.kind())
        {
            case PENDING -> {
                key = "colonynations.news.gov_event.own";
                text = Component.translatable(key, DiplomacyService.name(n), Component.translatable(base + ".title"),
                    String.valueOf(n.gov == null ? day : n.gov.eventUntil)).withStyle(ChatFormatting.GOLD);
                args = List.of(Ledger.nation(n.id), Ledger.key(base + ".title"), String.valueOf(n.gov == null ? day : n.gov.eventUntil));
            }
            case DEFAULTED, ANSWERED -> {
                key = f.kind() == GovEvents.Kind.DEFAULTED ? "colonynations.news.gov_event.default" : "colonynations.news.gov_event.answered";
                text = Component.translatable(key, DiplomacyService.name(n), Component.translatable(base + ".title"),
                    Component.translatable(base + ".choice." + f.choice())).withStyle(ChatFormatting.AQUA);
                args = List.of(Ledger.nation(n.id), Ledger.key(base + ".title"), Ledger.key(base + ".choice." + f.choice()));
            }
            default -> {
                key = "colonynations.news.gov_event";
                text = Component.translatable(key, DiplomacyService.name(n), Component.translatable(base + ".title"),
                    Component.translatable(base + ".choice." + f.choice())).withStyle(ChatFormatting.AQUA);
                args = List.of(Ledger.nation(n.id), Ledger.key(base + ".title"), Ledger.key(base + ".choice." + f.choice()));
            }
        }
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            final boolean own = p.id.equals(n.id);
            if (!own && (!n.isAi() || p.ownerUuid == null || !Diplomacy.knows(n, p.ownerUuid)))
            {
                continue;
            }
            state().log(new LedgerEntry(day, p.id, null, key, args), DiplomacyService.cap());
            if (f.kind() == GovEvents.Kind.ANSWERED)
            {
                continue;
            }
            final Set<String> to = new HashSet<>();
            if (p.ownerUuid != null)
            {
                to.add(p.ownerUuid);
            }
            if (own)
            {
                to.addAll(p.members.keySet());
            }
            for (final String uuid : to)
            {
                service.diplomacy().tell(uuid, text);
            }
        }
    }

    /** Admin command: the event happens to the faction now (announced). Null when it cannot. */
    public GovEvents.Fired forceEvent(final Nation n, final String eventId)
    {
        if (!NationsConfig.government() || n == null)
        {
            return null;
        }
        final long day = state().day;
        final GovEvents.Fired f = GovEvents.force(state(), content(), n, eventId, day, NationsConfig.events(AiService.settings()));
        if (f != null)
        {
            announce(f, day);
            service.markDirty();
        }
        return f;
    }

    /** The player answers the faction's pending event (Events page). */
    public Component answerEvent(final Nation self, final String choiceId)
    {
        final long day = state().day;
        final String event = self.gov == null ? null : self.gov.event;
        final GovEvents.Answer a = GovEvents.answer(state(), content(), self, choiceId, day, NationsConfig.events(AiService.settings()));
        if (a == GovEvents.Answer.CHOSEN)
        {
            announce(new GovEvents.Fired(self, event, choiceId, GovEvents.Kind.ANSWERED, null), day);
            service.markDirty();
            return Component.translatable("colonynations.gov.events.result.chosen",
                Component.translatable("colonynations.gov_event." + event + ".choice." + choiceId));
        }
        return Component.translatable("colonynations.gov.events.result." + a.name().toLowerCase(Locale.ROOT));
    }

    private void eventsPage(final List<Row> rows, final Nation self)
    {
        final GovState st = self.gov;
        if (!NationsConfig.events(null).events())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.events.off"), NationsViewPayload.WARN));
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.events.note")));
        final GovEventDef def = st.event == null ? null : content().govEvents.get(st.event);
        if (def == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.events.none")));
        }
        else
        {
            final String base = "colonynations.gov_event." + def.id;
            rows.add(Row.line(Component.translatable("colonynations.gov.events.pending", Component.translatable(base + ".title"),
                String.valueOf(st.eventUntil)), NationsViewPayload.HEADER));
            rows.add(Row.line(Component.translatable(base + ".text")));
            if (!def.effects.isEmpty())
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.events.happened", Component.translatable(base + ".effects")),
                    NationsViewPayload.WARN));
            }
            if (!def.basis.isEmpty())
            {
                rows.add(Row.line(Component.translatable(base + ".note")));
            }
            for (final GovEventDef.Choice c : GovEvents.playerChoices(def))
            {
                final Component line = Component.translatable("colonynations.gov.events.choice", Component.translatable(base + ".choice." + c.id),
                    Component.translatable(base + ".choice." + c.id + ".effects"));
                if (GovEvents.affordable(st, c))
                {
                    rows.add(Row.button(line, "gov:event_answer:" + c.id, Component.translatable("colonynations.gov.events.choose")));
                }
                else
                {
                    rows.add(Row.line(Component.translatable("colonynations.gov.events.cost", line, fmt(GovEvents.cost(c))), NationsViewPayload.WARN));
                }
            }
        }
        if (st.lastEvent != null && !st.lastEvent.equals(st.event))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.events.last", Component.translatable("colonynations.gov_event." + st.lastEvent
                + ".title"), String.valueOf(st.lastEventDay))));
        }
        if (!st.mods.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.events.mods", modsText(st)), NationsViewPayload.HEADER));
        }
    }

    /** The faction's lasting event effects as one line ("Stability target -8 until day 120, ..."). */
    private static Component modsText(final GovState st)
    {
        final MutableComponent out = Component.empty();
        boolean first = true;
        for (final GovEvents.Mod m : st.mods)
        {
            if (!first)
            {
                out.append(", ");
            }
            first = false;
            final String amount = "production".equals(m.key) ? (m.amount >= 0 ? "+" : "") + Math.round(m.amount * 100) + "%"
                : (m.amount >= 0 ? "+" : "") + fmt(m.amount);
            out.append(Component.translatable("colonynations.gov.events.mod", Component.translatable("colonynations.gov.mod." + m.key), amount,
                String.valueOf(m.until)));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ Phase 6: reforms

    /**
     * Phase 6 (design section 21.6): API events, the new ruler of a revolution or coup (as any succession: news,
     * LeaderChangedEvent, treaty review) and the news to the faction's own members and to every player faction that
     * knows it (chat and ledger).
     */
    public void announce(final Reforms.Change c, final long day)
    {
        final Nation n = c.nation();
        switch (c.kind())
        {
            case BELOW, ABOVE -> {
                NeoForge.EVENT_BUS.post(new StabilityThresholdEvent(n.id, Reforms.UNREST, c.kind() == Reforms.Kind.BELOW,
                    n.gov == null ? 0 : n.gov.stability));
                return;
            }
            case REFORMED, REVOLUTION -> NeoForge.EVENT_BUS.post(new GovernmentChangedEvent(n.id, c.from(), n.government));
            default -> {
            }
        }
        if (c.succession() != null)
        {
            service.ai().succeeded(c.succession(), day);
        }
        final String key = c.kind() == Reforms.Kind.TRANSITION && c.decreed() ? "colonynations.news.reform.decreed"
            : "colonynations.news.reform." + c.kind().id();
        final Component text = Component.translatable(key, DiplomacyService.name(n), govName(c.from()), c.to() == null ? Component.literal("-")
            : govName(c.to())).withStyle(c.kind() == Reforms.Kind.REVOLUTION || c.kind() == Reforms.Kind.COUP || c.kind() == Reforms.Kind.RISING
            ? ChatFormatting.GOLD : ChatFormatting.AQUA);
        final List<String> args = List.of(Ledger.nation(n.id), Ledger.key("colonynations.government." + c.from()),
            c.to() == null ? "-" : Ledger.key("colonynations.government." + c.to()));
        for (final Nation p : List.copyOf(state().nations.values()))
        {
            if (p.isAi() || p.ended())
            {
                continue;
            }
            final boolean own = p.id.equals(n.id);
            if (!own && (p.ownerUuid == null || !Diplomacy.knows(n, p.ownerUuid)))
            {
                continue;
            }
            state().log(new LedgerEntry(day, p.id, null, key, args), DiplomacyService.cap());
            final Set<String> to = new HashSet<>();
            if (p.ownerUuid != null)
            {
                to.add(p.ownerUuid);
            }
            if (own)
            {
                to.addAll(p.members.keySet());
            }
            for (final String uuid : to)
            {
                service.diplomacy().tell(uuid, text);
            }
        }
    }

    /** Admin command and GameTest: an AI faction's rising wins now; returns what happened (already announced). */
    public List<Reforms.Change> forceRevolution(final Nation n)
    {
        if (!NationsConfig.government() || n == null || !n.isAi())
        {
            return List.of();
        }
        final long day = state().day;
        final List<Reforms.Change> changes = Reforms.forceRevolution(state(), content(), n, day, AiService.settings());
        for (final Reforms.Change c : changes)
        {
            announce(c, day);
        }
        service.markDirty();
        return changes;
    }

    /** The player's faction starts a reform to {@code target} (Reform page). */
    public Component startReform(final IColony colony, final Nation self, final String target)
    {
        if (!NationsConfig.reforms(null).reforms())
        {
            return Component.translatable("colonynations.gov.reform.off");
        }
        final Reforms.Start s = Reforms.start(content(), self, target, eligible(colony), state().day, NationsConfig.GOV_REFORM_COST.get());
        if (s == Reforms.Start.STARTED)
        {
            service.markDirty();
        }
        return Component.translatable("colonynations.gov.reform.result." + s.name().toLowerCase(Locale.ROOT),
            content().governments.containsKey(target) ? govName(target) : Component.literal(target));
    }

    /** The player abandons the faction's reform. */
    public Component abandonReform(final Nation self)
    {
        if (Reforms.abandon(self, state().day))
        {
            service.markDirty();
            return Component.translatable("colonynations.gov.reform.result.abandoned");
        }
        return Component.translatable("colonynations.gov.reform.result.nothing");
    }

    private void reformPage(final List<Row> rows, final IColony colony, final Nation self)
    {
        final GovState st = self.gov;
        if (!NationsConfig.reforms(null).reforms())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.reform.off"), NationsViewPayload.WARN));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.reform.note", fmt(NationsConfig.GOV_REFORM_COST.get()))));
        if (st.reformStage != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.reform.running", govName(st.reformTo),
                Component.translatable("colonynations.gov.reform.stage." + st.reformStage), String.valueOf(st.reformEnds)), NationsViewPayload.HEADER));
            if (st.reformByPlayer)
            {
                rows.add(Row.button(Component.translatable("colonynations.gov.reform.abandon"), "gov:reform_abandon",
                    Component.translatable("colonynations.gov.reform.abandon_btn")));
            }
            return;
        }
        if (state().day < st.reformCooldown)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.reform.cooldown", String.valueOf(st.reformCooldown)), NationsViewPayload.WARN));
        }
        final double approval = Policies.approval(content(), self, null);
        rows.add(Row.line(Component.translatable("colonynations.gov.reform.vote", approval >= 1 ? Component.translatable("colonynations.gov.policies.decree")
            : Component.translatable("colonynations.gov.policies.vote", fmt(approval * 100)))));
        int shown = 0;
        for (final String g : eligible(colony))
        {
            if (g.equals(self.government) || !content().governments.containsKey(g))
            {
                continue;
            }
            rows.add(Row.button(Component.translatable("colonynations.gov.reform.line", govName(g), text(g, "model")), "gov:reform_start:" + g,
                Component.translatable("colonynations.gov.reform.start")));
            shown++;
        }
        if (shown == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.reform.none")));
        }
    }

    /** Town Hall level of a player faction's capital colony; -1 when the colony is not loaded (nothing is pruned then). */
    public int playerTownHall(final Nation n)
    {
        final IColony colony = RealColonies.colony(state().settlement(n.capital));
        return colony == null ? -1 : townHallLevel(colony);
    }

    /**
     * What delegation needs to know about a player faction's capital colony (Town Hall, staffed seats, owner online; the
     * owner always counts as online while {@code factions.multiplayer} is off).
     */
    public Delegation.Context playerContext(final Nation n)
    {
        final IColony colony = RealColonies.colony(state().settlement(n.capital));
        if (colony == null)
        {
            return Delegation.Context.UNKNOWN;
        }
        final UUID owner = colony.getPermissions().getOwner();
        // Single-player audit SP-2: the world only runs while its one player is in it, so the owner counts as present
        // unless factions.multiplayer is on.
        final boolean online = !com.aexm.colonynations.faction.Factions.multiplayer
            || owner != null && service.server() != null && service.server().getPlayerList().getPlayer(owner) != null;
        return new Delegation.Context(townHallLevel(colony), staffed(colony), online, seatEffectiveness(colony));
    }

    /** E of each staffed ministry seat (design section 6). */
    private static java.util.Map<String, Double> seatEffectiveness(final IColony colony)
    {
        final java.util.Map<String, Double> out = new java.util.HashMap<>();
        for (final String seat : Council.MINISTRIES)
        {
            final CouncilSeatModule m = seatModule(colony, seat);
            final ICitizenData c = m == null ? null : m.getFirstCitizen();
            if (c != null)
            {
                out.put(seat, effectiveness(c, seat));
            }
        }
        return out;
    }

    private static Set<String> staffed(final IColony colony)
    {
        final Set<String> out = new HashSet<>();
        for (final String seat : Council.SEATS)
        {
            final CouncilSeatModule m = seatModule(colony, seat);
            if (m != null && m.getFirstCitizen() != null)
            {
                out.add(seat);
            }
        }
        return out;
    }

    /**
     * Popular Support of a player faction (0..100): the mean happiness of the citizens in its franchise
     * ({@link com.aexm.colonynations.government.Franchise}, design 25.6; per citizen
     * {@code ICitizenHappinessHandler#getHappiness}, 1 to 10, the same values MineColonies averages in
     * {@code Colony#getOverallHappiness}) times 10, per loaded colony, averaged over colonies; 50 when none counts.
     */
    public double playerSupport(final Nation n)
    {
        double sum = 0;
        int count = 0;
        for (final String id : n.settlements)
        {
            final IColony colony = RealColonies.colony(state().settlement(id));
            if (colony == null)
            {
                continue;
            }
            double happy = 0;
            int voters = 0;
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                final boolean captive = com.aexm.colonynations.war.CaptiveCitizens.isCaptive(state(), c.getUUID().toString());
                if (com.aexm.colonynations.government.Franchise.counts(com.aexm.colonynations.government.Franchise.rule, n.government, c.isChild(),
                    c.isFemale(), captive))
                {
                    happy += c.getCitizenHappinessHandler().getHappiness(colony, c);
                    voters++;
                }
            }
            if (voters > 0)
            {
                sum += Math.max(0, Math.min(100, happy / voters * 10));
                count++;
            }
        }
        return count == 0 ? 50 : sum / count;
    }

    /** Climate of a settlement: stored at founding; older settlements get it from the generator's biome at their centre. */
    public String climateOf(final Settlement s)
    {
        if (s == null)
        {
            return Climates.FALLBACK;
        }
        if (s.climate == null)
        {
            final ServerLevel level = service.server().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dimension)));
            s.climate = level == null ? Climates.FALLBACK : Climates.classify(content(), TerrainProbe.biomeTags(level, s.x, s.y, s.z));
            service.markDirty();
        }
        return s.climate;
    }

    /** Climate at a colony's centre (player colonies). */
    public String climateOf(final IColony colony)
    {
        if (!(colony.getWorld() instanceof ServerLevel level))
        {
            return Climates.FALLBACK;
        }
        final BlockPos c = colony.getCenter();
        return Climates.classify(content(), TerrainProbe.biomeTags(level, c.getX(), c.getY(), c.getZ()));
    }

    /** Governments this colony may choose (spec section 4). */
    public List<String> eligible(final IColony colony)
    {
        return GovernmentSelector.eligibleForPlayer(content(), climateOf(colony), colony.getStructurePack(), NationsConfig.PLAYER_ANY_GOVERNMENT.get());
    }

    // ---------------------------------------------------------------------------------------------------- actions

    /**
     * A player colony adopts a government (once in Phase 1; later changes are reforms, Phase 2/6).
     *
     * @return the status line to show.
     */
    public Component adopt(final Nation self, final IColony colony, final String government)
    {
        if (!NationsConfig.government())
        {
            return Component.translatable("colonynations.gov.disabled");
        }
        if (self.gov != null && self.gov.chosen)
        {
            return Component.translatable("colonynations.gov.already");
        }
        if (!content().governments.containsKey(government) || !eligible(colony).contains(government))
        {
            return Component.translatable("colonynations.gov.not_eligible");
        }
        final String before = self.government;
        self.government = government;
        // The seed follows from the nation and the day, so the two institutional traits are fixed once chosen.
        Governments.setUp(self, content(), null, climateOf(colony), null, Governments.legacySeed(self) ^ state().day, state().day, false);
        self.gov.chosen = true;
        // Nations with the same government like each other a little more (Relations.SAME_GOVERNMENT, as for AI pairs).
        for (final Relation r : state().relations.values())
        {
            if (r.a.equals(self.id) || r.b.equals(self.id))
            {
                final Nation other = state().nation(r.other(self.id));
                if (other != null && government.equals(other.government) && !government.equals(before))
                {
                    r.base += Relations.SAME_GOVERNMENT;
                }
            }
        }
        service.markDirty();
        NeoForge.EVENT_BUS.post(new GovernmentChangedEvent(self.id, before, government));
        return Component.translatable("colonynations.gov.adopted", govName(government));
    }

    /** Puts a jobless adult citizen on a council seat, replacing the citizen who holds it. */
    public Component appoint(final IColony colony, final String seat, final int citizenId)
    {
        if (!NationsConfig.government() || !NationsConfig.COUNCIL_JOBS.get())
        {
            return Component.translatable("colonynations.gov.council_off");
        }
        final CouncilSeatModule module = seatModule(colony, seat);
        final ICitizenData citizen = colony.getCitizenManager().getCivilian(citizenId);
        if (module == null || citizen == null || citizen.isChild() || citizen.getJob() != null || module.getModuleMax() < 1)
        {
            return Component.translatable("colonynations.gov.cannot_appoint");
        }
        if (com.aexm.colonynations.war.CaptiveCitizens.isCaptive(state(), citizen.getUUID().toString()))
        {
            // Phase 7 part 3 (design 25.3): a captive holds no office.
            return Component.translatable("colonynations.gov.cannot_appoint_captive");
        }
        for (final ICitizenData holder : List.copyOf(module.getAssignedCitizen()))
        {
            module.removeCitizen(holder);
        }
        if (!module.assignCitizen(citizen))
        {
            return Component.translatable("colonynations.gov.cannot_appoint");
        }
        citizen.setPaused(false);
        return Component.translatable("colonynations.gov.appointed", citizen.getName(), seatName(seat));
    }

    /** Takes the citizen off a council seat (the citizen becomes jobless). */
    public Component dismiss(final IColony colony, final String seat)
    {
        final CouncilSeatModule module = seatModule(colony, seat);
        final ICitizenData holder = module == null ? null : module.getFirstCitizen();
        if (holder == null)
        {
            return Component.translatable("colonynations.gov.no_seat");
        }
        module.removeCitizen(holder);
        return Component.translatable("colonynations.gov.dismissed", holder.getName(), seatName(seat));
    }

    /** The Town Hall module of a seat, or null (no Town Hall yet, or the seats could not be added). */
    public static CouncilSeatModule seatModule(final IColony colony, final String seat)
    {
        if (colony == null || !colony.getServerBuildingManager().hasTownHall())
        {
            return null;
        }
        final IBuilding townHall = colony.getServerBuildingManager().getTownHall();
        if (townHall == null)
        {
            return null;
        }
        for (final CouncilSeatModule m : townHall.getModulesByType(CouncilSeatModule.class))
        {
            if (m.seat().equals(seat))
            {
                return m;
            }
        }
        return null;
    }

    public static int townHallLevel(final IColony colony)
    {
        if (colony == null || !colony.getServerBuildingManager().hasTownHall() || colony.getServerBuildingManager().getTownHall() == null)
        {
            return 0;
        }
        return colony.getServerBuildingManager().getTownHall().getBuildingLevel();
    }

    /** How well the citizen would run (or runs) a seat: {@link Council#effectiveness} of the seat's two skills. */
    public static double effectiveness(final ICitizenData citizen, final String seat)
    {
        return Council.effectiveness(citizen.getCitizenSkillHandler().getLevel(CouncilJobs.primary(seat)),
            citizen.getCitizenSkillHandler().getLevel(CouncilJobs.secondary(seat)));
    }

    // ------------------------------------------------------------------------------------------------------ pages

    /**
     * Handles a "gov..." request for a player colony: runs the action if it is one and builds the page to show. The
     * caller has checked that the player may manage the colony ({@link DiplomacyService#view}).
     */
    public NationsViewPayload view(final IColony colony, final Nation self, final String request)
    {
        return view(null, colony, self, request);
    }

    /**
     * As {@link #view(IColony, Nation, String)}, with the player who asked (null when unknown): the Outposts page
     * (Factions module 05, Phase 1b part 2) checks and founds at the player's position.
     */
    public NationsViewPayload view(final ServerPlayer player, final IColony colony, final Nation self, final String request)
    {
        final String[] q = request.split(":");
        final String verb = q.length > 1 ? q[1] : "overview";
        Component status = Component.empty();
        String page = verb;
        if (!NationsConfig.government())
        {
            final Component off = Component.translatable("colonynations.gov.disabled");
            return new NationsViewPayload(colony.getID(), Component.translatable("colonynations.gov.left_title"), List.of(Row.line(off)),
                Component.empty(), List.of(), off);
        }
        switch (verb)
        {
            case "adopt" -> {
                status = adopt(self, colony, q.length > 2 ? q[2] : "");
                page = "overview";
            }
            case "hire" -> {
                status = appoint(colony, q.length > 2 ? q[2] : "", q.length > 3 ? parse(q[3]) : -1);
                page = "council";
            }
            case "fire" -> {
                status = dismiss(colony, q.length > 2 ? q[2] : "");
                page = "council";
            }
            case "policy" -> {
                status = putPolicy(colony, self, q.length > 2 ? q[2] : "");
                page = "policies";
            }
            case "repeal" -> {
                status = repealPolicy(self, q.length > 2 ? q[2] : "");
                page = "policies";
            }
            case "delegate" -> {
                final String ministry = q.length > 2 ? q[2] : "";
                final String level = Delegation.cycle(self.gov, ministry);
                status = level == null ? Component.empty() : Component.translatable("colonynations.gov.delegation.set", seatName(ministry),
                    Component.translatable("colonynations.delegation." + level));
                service.markDirty();
                page = "delegation";
            }
            case "reform_start" -> {
                status = startReform(colony, self, q.length > 2 ? q[2] : "");
                page = "reform";
            }
            case "reform_abandon" -> {
                status = abandonReform(self);
                page = "reform";
            }
            case "event_answer" -> {
                status = answerEvent(self, q.length > 2 ? q[2] : "");
                page = "events";
            }
            case "captive_release", "captive_free", "captive_ransom" -> {
                status = captiveAction(self, verb.substring("captive_".length()), q.length > 2 ? q[2] : "");
                page = "captives";
            }
            case EconomyPages.PAY -> {
                // Emerald Economy Phase 1b (design 2.5): the player pays a due by action
                status = EconomyService.payDue(service, player, self, q.length > 2 ? q[2] : "");
                page = EconomyPages.PAGE;
            }
            case EconomyPages.MINT -> {
                // Emerald Economy Phase 4a part 2 (design 6, 20.9): the Coin Mint strikes the raw ore the player carries
                status = EconomyService.mint(service, player, self);
                page = EconomyPages.PAGE;
            }
            case "outpost_found" -> {
                status = foundOutpost(player, self);
                page = "outposts";
            }
            case "outpost_wall", "outpost_wall_resume" -> {
                status = raiseWall(player, self, q.length > 2 ? q[2] : "", verb.endsWith("_resume"));
                page = "outposts";
            }
            case "outpost_wall_check" -> {
                status = checkWall(player, self, q.length > 2 ? q[2] : "");
                page = "outposts";
            }
            case "outpost_charter" -> {
                status = charterOutpost(player, self, q.length > 2 ? q[2] : "");
                page = "outposts";
            }
            case "outpost_abandon", "outpost_abandon_confirm" -> {
                status = abandonOutpost(player, self, q.length > 2 ? q[2] : "", verb.endsWith("_confirm"));
                page = "outposts";
            }
            case "market_pay" -> {
                // Emerald Economy Phase 3b (design 10.2): a payroll deposit for a town's citizens.
                status = CitizenTradeService.deposit(service, player, self, q.length > 2 ? q[2] : "");
                page = MarketPages.PAGE;
            }
            case "capital_festival" -> {
                // Capitals Phase 4 part 2 (design 6.1, D-C48): the Feast Hall's festival.
                status = CapitalHutDay.holdFestival(service, player, self);
                page = "overview";
            }
            case "reserve" -> {
                if (self.gov != null)
                {
                    status = Component.translatable("colonynations.gov.delegation.reserve_set", fmt(Delegation.cycleReserve(self.gov)));
                    service.markDirty();
                }
                page = "delegation";
            }
            default -> {
            }
        }
        final boolean chosen = self.government != null && content().governments.containsKey(self.government) && self.gov != null;
        if (!chosen && !page.equals("choose") && !page.equals("confirm") && !page.equals("council") && !page.equals("appoint")
            && !page.equals("outposts") && !page.equals(EconomyPages.PAGE) && !page.equals(MarketPages.PAGE))
        {
            page = "choose";
        }

        final List<Row> left = menu(colony, self, chosen);
        final List<Row> right = new ArrayList<>();
        final Component title;
        switch (page)
        {
            case "council" -> {
                title = Component.translatable("colonynations.gov.title.council");
                councilPage(right, colony, self);
            }
            case "appoint" -> {
                final String seat = q.length > 2 ? q[2] : "";
                title = Component.translatable("colonynations.gov.title.appoint", seatName(seat));
                appointPage(right, colony, seat);
            }
            case "traits" -> {
                title = Component.translatable("colonynations.gov.title.traits");
                traitsPage(right, self, false);
            }
            case "institutions" -> {
                title = Component.translatable("colonynations.gov.title.institutions");
                institutionsPage(right, content().governments.get(self.government));
            }
            case "basis" -> {
                title = Component.translatable("colonynations.gov.title.basis");
                basisPage(right, content().governments.get(self.government));
            }
            case "policies" -> {
                title = Component.translatable("colonynations.gov.title.policies");
                policiesPage(right, colony, self);
            }
            case "delegation" -> {
                title = Component.translatable("colonynations.gov.title.delegation");
                delegationPage(right, colony, self);
            }
            case "reform" -> {
                title = Component.translatable("colonynations.gov.title.reform");
                reformPage(right, colony, self);
            }
            case "events" -> {
                title = Component.translatable("colonynations.gov.title.events");
                eventsPage(right, self);
            }
            case "captives" -> {
                title = Component.translatable("colonynations.gov.title.captives");
                captivesPage(right, self);
            }
            case EconomyPages.PAGE -> {
                title = Component.translatable("colonynations.economy.title");
                EconomyPages.page(right, state(), content(), self);
            }
            case MarketPages.PAGE -> {
                title = Component.translatable("colonynations.market.title");
                MarketPages.page(right, state(), content(), self);
            }
            case "outposts" -> {
                title = Component.translatable("colonynations.gov.title.outposts");
                outpostsPage(right, player, self);
            }
            case "choose" -> {
                title = Component.translatable("colonynations.gov.title.choose");
                choosePage(right, colony, chosen);
            }
            case "confirm" -> {
                final GovernmentDef g = content().governments.get(q.length > 2 ? q[2] : "");
                if (g == null || chosen)
                {
                    title = Component.translatable("colonynations.gov.title.choose");
                    choosePage(right, colony, chosen);
                }
                else
                {
                    title = Component.translatable("colonynations.gov.title.confirm", govName(g.id));
                    confirmPage(right, colony, g);
                }
            }
            default -> {
                title = Component.translatable("colonynations.gov.title.overview", govName(self.government));
                overviewPage(right, colony, self);
            }
        }
        return new NationsViewPayload(colony.getID(), Component.translatable("colonynations.gov.left_title"), left, title, cut(right), status);
    }

    private static List<Row> cut(final List<Row> rows)
    {
        return rows.size() <= NationsViewPayload.MAX_ROWS ? rows : rows.subList(0, NationsViewPayload.MAX_ROWS);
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

    private List<Row> menu(final IColony colony, final Nation self, final boolean chosen)
    {
        final Component open = Component.translatable("colonynations.gov.open");
        final List<Row> left = new ArrayList<>();
        if (chosen)
        {
            left.add(new Row(Component.translatable("colonynations.gov.menu.overview"), "gov:overview", open, NationsViewPayload.HEADER));
        }
        else
        {
            left.add(new Row(Component.translatable("colonynations.gov.menu.choose"), "gov:choose", open, NationsViewPayload.WARN));
        }
        int filled = 0;
        int openSeats = 0;
        final int level = townHallLevel(colony);
        for (final String seat : Council.SEATS)
        {
            if (Council.open(seat, level))
            {
                openSeats++;
                final CouncilSeatModule m = seatModule(colony, seat);
                if (m != null && m.getFirstCitizen() != null)
                {
                    filled++;
                }
            }
        }
        left.add(new Row(Component.translatable("colonynations.gov.menu.council", String.valueOf(filled), String.valueOf(openSeats)), "gov:council", open,
            NationsViewPayload.PLAIN));
        if (NationsConfig.outpostSettings().enabled() && !self.isAi())
        {
            // Outposts (Factions module 05, Phase 1b part 2): the charter, design 3.5.
            left.add(Row.button(Component.translatable("colonynations.gov.menu.outposts", String.valueOf(Outposts.outposts(state(), self).size()),
                String.valueOf(Outposts.maxOutposts(NationsConfig.outpostSettings(), Outposts.full(state(), self).size()))), "gov:outposts", open));
        }
        if (NationsConfig.economySettings().enabled())
        {
            // Emerald Economy (Factions module 06, Phase 1b): the Treasury page, design 2.5 and 14.
            left.add(EconomyPages.menuRow(state(), self));
            // Phase 2b part 2 (design 9, 13): prices and Market huts.
            left.add(MarketPages.menuRow(state(), self));
        }
        if (chosen)
        {
            if (NationsConfig.governmentDay().policies())
            {
                left.add(Row.button(Component.translatable("colonynations.gov.menu.policies", String.valueOf(self.gov.policies.size()),
                    String.valueOf(Policies.slots(self, level))), "gov:policies", open));
                left.add(Row.button(Component.translatable("colonynations.gov.menu.delegation"), "gov:delegation", open));
            }
            final GovState gs = self.gov;
            left.add(new Row(gs.reformStage == null ? Component.translatable("colonynations.gov.menu.reform")
                : Component.translatable("colonynations.gov.menu.reform_running", Component.translatable("colonynations.gov.reform.stage." + gs.reformStage),
                    String.valueOf(gs.reformEnds)), "gov:reform", open, gs.reformStage == null ? NationsViewPayload.PLAIN : NationsViewPayload.WARN));
            left.add(new Row(gs.event == null ? Component.translatable("colonynations.gov.menu.events")
                : Component.translatable("colonynations.gov.menu.events_pending", String.valueOf(gs.eventUntil)), "gov:events", open,
                gs.event == null ? NationsViewPayload.PLAIN : NationsViewPayload.WARN));
            final int held = Captives.held(state(), self.id);
            left.add(new Row(Component.translatable("colonynations.gov.menu.captives", String.valueOf(held)), "gov:captives", open,
                held > 0 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            left.add(Row.button(Component.translatable("colonynations.gov.menu.traits"), "gov:traits", open));
            left.add(Row.button(Component.translatable("colonynations.gov.menu.institutions"), "gov:institutions", open));
            left.add(Row.button(Component.translatable("colonynations.gov.menu.basis"), "gov:basis", open));
        }
        return left;
    }

    /**
     * Outposts (Factions module 05, design 3.5): the faction's outposts with their "n of N", then the checks at the
     * player's position, each failed requirement by name, and the "Found outpost here" button.
     */
    private void outpostsPage(final List<Row> rows, final ServerPlayer player, final Nation self)
    {
        final Outposts.Settings set = NationsConfig.outpostSettings();
        if (!set.enabled())
        {
            rows.add(Row.line(Component.translatable("colonynations.outpost.fail.disabled")));
            return;
        }
        final List<Settlement> held = Outposts.outposts(state(), self);
        rows.add(Row.line(Component.translatable("colonynations.gov.outposts.count", String.valueOf(held.size()),
            String.valueOf(Outposts.maxOutposts(set, Outposts.full(state(), self).size()))), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.gov.outposts.note")));
        formRows(content(), self.government, rows);
        for (final Settlement o : held)
        {
            final OutpostRecord r = Outposts.record(state(), o);
            final Settlement parent = r == null ? null : state().settlement(r.parent);
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.row", o.name, parent == null ? "-" : parent.name,
                String.valueOf(Outposts.huts(state(), o)), String.valueOf(set.buildingCap()), String.valueOf(o.population),
                String.valueOf(Outposts.populationCap(o)))));
            if (r != null && r.supplyDays >= 0)
            {
                // Phase 3 (design 8.2): stores, the garrison's morale and readiness, and whether supplies get through.
                rows.add(Row.line(Component.translatable("colonynations.gov.outposts.supply", fmt2(r.supplyDays), fmt2(r.morale), fmt2(r.readiness),
                    r.cutOff ? Component.translatable("colonynations.outpost.supply.state_cut", String.valueOf(r.cutOffDays))
                        : Component.translatable("colonynations.outpost.supply.state_connected", o.connectivity < 0 ? "-" : fmt2(o.connectivity))),
                    r.cutOff ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            }
            wallRows(rows, player, self, o, r, "gov:");
            fateRows(rows, player, self, o, r, "gov:");
        }
        if (player == null)
        {
            return;
        }
        final OutpostService.Charter here = OutpostService.foundForPlayer(service, player, self, false);
        final Outposts.Check c = here.check();
        final int price = Outposts.emeraldItems(c.cost());
        rows.add(Row.line(Component.translatable("colonynations.gov.outposts.here",
            here.hub() == null ? "-" : here.hub().getX() + " " + here.hub().getZ(), c.parent() == null ? "-" : c.parent().name, distance(c.distance()),
            String.valueOf(price)), NationsViewPayload.HEADER));
        if (c.ok() && here.problem() == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.ready", String.valueOf(price),
                String.valueOf(content().outpostRules().settlers.total()))));
        }
        for (final Outposts.Failure f : c.failures())
        {
            rows.add(Row.line(Component.translatable(f.key(), distance(c.distance()), String.valueOf(price), String.valueOf(c.held()),
                String.valueOf(c.max())), NationsViewPayload.WARN));
        }
        if (here.problem() != null)
        {
            rows.add(Row.line(Component.translatable(here.problem()), NationsViewPayload.WARN));
        }
        rows.add(Row.button(Component.translatable("colonynations.gov.outposts.found_line"), "gov:outpost_found",
            Component.translatable("colonynations.gov.outposts.found")));
    }

    /**
     * Outposts Phase 2b part 3 (design 7.6, 7.7): the outpost's wall (level, pieces, rating), what is being built, why it
     * stopped, and the "Raise wall" button with its price (Rule 9: the fee and the pieces the builder will ask blocks for).
     */
    void wallRows(final List<Row> rows, final ServerPlayer player, final Nation self, final Settlement o, final OutpostRecord r,
                  final String prefix)
    {
        if (r == null || r.wall == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.unplanned", o.name)));
            return;
        }
        final com.aexm.colonynations.outpost.wall.WallPlan p = r.wall;
        final int level = com.aexm.colonynations.outpost.wall.WallBuild.level(p);
        final com.aexm.colonynations.data.WallStyleDef style = com.aexm.colonynations.outpost.WallDay.style(content(), self, r);
        rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall", o.name, Component.translatable(wallLevelKey(style, level)),
            String.valueOf(com.aexm.colonynations.outpost.wall.WallBuild.builtAt(p, Math.max(1, level))), String.valueOf(p.pieces()), fmt2(r.defense))));
        if (style != null)
        {
            // Phase 5b part 2 (design 12.2): the style the wall is built in, and what its blocks stand for
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.style", Component.translatable("colonynations.wall_style." + style.id))));
        }
        if (!p.ok())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.blocked", String.valueOf(p.reason)), NationsViewPayload.WARN));
            return;
        }
        final int repairs = com.aexm.colonynations.outpost.wall.WallPlace.toPlace(p).size();
        final boolean raising = r.wallTarget > level;
        if (raising)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.raising", Component.translatable(wallLevelKey(style, r.wallTarget)),
                String.valueOf(r.wallTarget >= com.aexm.colonynations.outpost.wall.WallBuild.MAX_LEVEL ? com.aexm.colonynations.outpost.wall.WallBuild.towersBuilt(p)
                    : com.aexm.colonynations.outpost.wall.WallBuild.builtAt(p, r.wallTarget)),
                String.valueOf(r.wallTarget >= com.aexm.colonynations.outpost.wall.WallBuild.MAX_LEVEL ? p.towers.size() : p.pieces()))));
        }
        if (repairs > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.repairs", o.name, String.valueOf(repairs))));
        }
        if (raising || repairs > 0)
        {
            final com.minecolonies.api.colony.IColony colony = RealColonies.colony(o);
            if (colony != null && colony.getServerBuildingManager().getBuildings().values().stream().noneMatch(b -> b.getBuildingType() != null
                && com.minecolonies.api.colony.buildings.ModBuildings.BUILDER_ID.equals(b.getBuildingType().getRegistryName().getPath())))
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.no_builder", o.name), NationsViewPayload.WARN));
            }
            if (r.wallStop != null)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.stop." + r.wallStop), NationsViewPayload.WARN));
                if (player != null && com.aexm.colonynations.outpost.WallRaise.mayResume(self, player.getUUID().toString(), r))
                {
                    rows.add(Row.button(Component.translatable("colonynations.gov.outposts.wall.resume_line", o.name), prefix + "outpost_wall_resume:" + o.id,
                        Component.translatable("colonynations.gov.outposts.wall.resume")));
                }
            }
        }
        if (OutpostWallWorks.checking(o.id))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.wall.checking", o.name)));
        }
        else if (repairs == 0 && player != null && com.aexm.colonynations.outpost.WallRaise.mayCheck(self, player.getUUID().toString(), r))
        {
            rows.add(Row.button(r.wallDamaged < 0 ? Component.translatable("colonynations.gov.outposts.wall.check_line_never", o.name)
                    : Component.translatable("colonynations.gov.outposts.wall.check_line", o.name, String.valueOf(r.wallDamaged)),
                prefix + "outpost_wall_check:" + o.id, Component.translatable("colonynations.gov.outposts.wall.check")));
        }
        if (raising)
        {
            return;
        }
        final int next = com.aexm.colonynations.outpost.WallRaise.next(r);
        if (next <= 0 || player == null)
        {
            return;
        }
        final int fee = com.aexm.colonynations.outpost.WallRaise.fee(content().outpostRules(), r);
        final int pieces = com.aexm.colonynations.outpost.wall.WallBuild.todo(p, next).size();
        final double after = com.aexm.colonynations.outpost.wall.WallBuild.rating(content().outpostRules(), next,
            next >= com.aexm.colonynations.outpost.wall.WallBuild.MAX_LEVEL ? p.towers.size() : com.aexm.colonynations.outpost.wall.WallBuild.towersBuilt(p),
            com.aexm.colonynations.outpost.WallDay.guards(o, r), o.morale, r.readiness < 0 ? 1 : r.readiness,
            content().outpostForm(self.government).bonus.garrison);
        rows.add(Row.button(Component.translatable("colonynations.gov.outposts.wall.raise_line", o.name, Component.translatable(wallLevelKey(style, next)),
            String.valueOf(fee), String.valueOf(pieces), fmt2(after)), prefix + "outpost_wall:" + o.id,
            Component.translatable("colonynations.gov.outposts.wall.raise")));
    }

    /**
     * Outposts Phase 5b (design 12.1, 13): the codex of the government's outpost form, a header and {@code Forms.codex}'s
     * lines (form and fit, sources, what the sources document, game effects). Shared with the Outpost window.
     */
    static void formRows(final Content content, final String government, final List<Row> rows)
    {
        rows.add(Row.line(Component.translatable(com.aexm.colonynations.outpost.Forms.HEADER), NationsViewPayload.HEADER));
        for (final com.aexm.colonynations.outpost.Forms.Line l : com.aexm.colonynations.outpost.Forms.codex(content, government))
        {
            final Object[] args = new Object[l.args().size()];
            for (int i = 0; i < args.length; i++)
            {
                args[i] = l.argsAreKeys() ? Component.translatable(l.args().get(i)) : l.args().get(i);
            }
            rows.add(Row.line(Component.translatable(l.key(), args), l.warn() ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        }
    }

    /** Ticks a player has to press "Confirm" after "Abandon" (Phase 5a part 3). */
    static final long ABANDON_CONFIRM_TICKS = 600;

    /**
     * Pending "Abandon"s (Phase 5a part 3) by player UUID: the outpost and the game time until which "Confirm" is
     * accepted. Saved with the world (single-player audit SP-4, R-O68 resolved): a reload within the 30 seconds keeps it.
     */
    private java.util.Map<String, com.aexm.colonynations.persist.PendingRecord.Abandon> pendingAbandon()
    {
        return state().pending.abandons;
    }

    /**
     * Outposts Phase 5a part 3 (design 9.3, 9.4, D-O99): the outpost's charter and abandon rows, on the Government page's
     * Outposts list and in the Outpost window ({@code prefix} "gov:" or "out:"). The charter button shows when
     * {@link com.aexm.colonynations.outpost.Fates#playerCharterBlock} has no objection, else the reason (not for "off" and
     * "rank": only the Sovereign or a Lord sees them); "Abandon" asks first, "Confirm" within
     * {@value #ABANDON_CONFIRM_TICKS} ticks abandons.
     */
    void fateRows(final List<Row> rows, final ServerPlayer player, final Nation self, final Settlement o, final OutpostRecord r,
                  final String prefix)
    {
        if (player == null || r == null || o.state == com.aexm.colonynations.settlement.SettlementState.RUIN)
        {
            return;
        }
        final String uuid = player.getStringUUID();
        final long day = state().day;
        final int emeralds = player.getInventory().countItem(net.minecraft.world.item.Items.EMERALD);
        final int items = com.aexm.colonynations.outpost.Fates.charterItems();
        final String block = com.aexm.colonynations.outpost.Fates.playerCharterBlock(state(), self, uuid, o, day, emeralds);
        if (block == null)
        {
            rows.add(Row.button(Component.translatable("colonynations.gov.outposts.charter_line", o.name, String.valueOf(items)),
                prefix + "outpost_charter:" + o.id, Component.translatable("colonynations.gov.outposts.charter")));
        }
        else if (!block.equals("off") && !block.equals("rank"))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.charter_block." + block, o.name,
                String.valueOf(Math.max(0, day - r.heldSince)), String.valueOf(Math.max(0, com.aexm.colonynations.outpost.Fates.settings.charterDays())),
                String.valueOf(items), String.valueOf(emeralds))));
        }
        final String ab = com.aexm.colonynations.outpost.Fates.playerAbandonBlock(state(), self, uuid, o);
        if (ab == null)
        {
            final com.aexm.colonynations.persist.PendingRecord.Abandon p = pendingAbandon().get(player.getStringUUID());
            if (p != null && p.outpost.equals(o.id) && player.serverLevel().getGameTime() <= p.until)
            {
                final Settlement home = com.aexm.colonynations.outpost.Fates.home(state(), o);
                rows.add(Row.line(Component.translatable("colonynations.gov.outposts.abandon_ask." + abandonModeKey(), o.name,
                    home == null ? "-" : home.name), NationsViewPayload.WARN));
                rows.add(Row.button(Component.translatable("colonynations.gov.outposts.abandon_confirm_line", o.name),
                    prefix + "outpost_abandon_confirm:" + o.id, Component.translatable("colonynations.gov.outposts.abandon_confirm")));
            }
            else
            {
                rows.add(Row.button(Component.translatable("colonynations.gov.outposts.abandon_line", o.name), prefix + "outpost_abandon:" + o.id,
                    Component.translatable("colonynations.gov.outposts.abandon")));
            }
        }
        else if (ab.equals("no_home"))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.outposts.abandon_block.no_home", o.name), NationsViewPayload.WARN));
        }
    }

    private static String abandonModeKey()
    {
        return NationsConfig.OUTPOST_ABANDON_MODE.get() == NationsConfig.Removal.REMOVE ? "remove" : "ruins";
    }

    /** The "Charter" button (design 9.4, D-O99): checks again, takes the emerald items, makes the outpost a settlement. */
    Component charterOutpost(final ServerPlayer player, final Nation self, final String id)
    {
        final Settlement o = state().settlement(id);
        if (player == null || o == null)
        {
            return Component.empty();
        }
        final long day = state().day;
        final int emeralds = player.getInventory().countItem(net.minecraft.world.item.Items.EMERALD);
        final int items = com.aexm.colonynations.outpost.Fates.charterItems();
        final String block = com.aexm.colonynations.outpost.Fates.playerCharterBlock(state(), self, player.getStringUUID(), o, day, emeralds);
        final OutpostRecord r = Outposts.record(state(), o);
        if (block != null)
        {
            return Component.translatable(block.equals("rank") ? "colonynations.gov.outposts.wall.rank" : "colonynations.gov.outposts.charter_block." + block,
                o.name, String.valueOf(r == null ? 0 : Math.max(0, day - r.heldSince)),
                String.valueOf(Math.max(0, com.aexm.colonynations.outpost.Fates.settings.charterDays())), String.valueOf(items), String.valueOf(emeralds));
        }
        if (!com.aexm.colonynations.outpost.Fates.completeCharter(state(), self, o, day, items))
        {
            return Component.translatable("colonynations.gov.outposts.charter_block.off", o.name);
        }
        if (items > 0)
        {
            player.getInventory().clearOrCountMatchingItems(st -> st.is(net.minecraft.world.item.Items.EMERALD), items, player.inventoryMenu.getCraftSlots());
            player.inventoryMenu.broadcastChanges();
        }
        service.markDirty();
        com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] outpost {}: {} pays {} emeralds to charter it", o.name,
            player.getGameProfile().getName(), items);
        return Component.translatable("colonynations.gov.outposts.chartered", o.name, String.valueOf(items));
    }

    /**
     * The "Abandon" and "Confirm" buttons (design 9.3, D-O99): "Abandon" checks and asks; "Confirm" within
     * {@value #ABANDON_CONFIRM_TICKS} ticks checks again and abandons (the server moves the people home when it drains
     * the change, {@code OutpostFates.leave}).
     */
    Component abandonOutpost(final ServerPlayer player, final Nation self, final String id, final boolean confirm)
    {
        final Settlement o = state().settlement(id);
        if (player == null || o == null)
        {
            return Component.empty();
        }
        final String block = com.aexm.colonynations.outpost.Fates.playerAbandonBlock(state(), self, player.getStringUUID(), o);
        if (block != null)
        {
            pendingAbandon().remove(player.getStringUUID());
            return Component.translatable(block.equals("rank") ? "colonynations.gov.outposts.wall.rank" : "colonynations.gov.outposts.abandon_block." + block, o.name);
        }
        final long now = player.serverLevel().getGameTime();
        if (!confirm)
        {
            pendingAbandon().put(player.getStringUUID(), new com.aexm.colonynations.persist.PendingRecord.Abandon(o.id, now + ABANDON_CONFIRM_TICKS));
            service.markDirty();
            return Component.translatable("colonynations.gov.outposts.abandon_asked", o.name);
        }
        final com.aexm.colonynations.persist.PendingRecord.Abandon p = pendingAbandon().remove(player.getStringUUID());
        if (p == null || !p.outpost.equals(o.id) || now > p.until)
        {
            return Component.translatable("colonynations.gov.outposts.abandon_expired", o.name);
        }
        if (!com.aexm.colonynations.outpost.Fates.abandon(state(), o, "abandoned", state().day))
        {
            return Component.translatable("colonynations.gov.outposts.abandon_block.off", o.name);
        }
        service.markDirty();
        com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] outpost {}: {} abandons it", o.name, player.getGameProfile().getName());
        return Component.translatable("colonynations.gov.outposts.abandoned", o.name);
    }

    /** Name of a wall level in the outpost's style (Phase 5b part 2: a style may name its own levels). */
    private static String wallLevelKey(final com.aexm.colonynations.data.WallStyleDef style, final int level)
    {
        return com.aexm.colonynations.data.WallStyleDef.levelKey(style, level);
    }

    /** The "Check wall" button (design 7.9): queues a wall check; damaged pieces then wait for the builder. No fee. */
    Component checkWall(final ServerPlayer player, final Nation self, final String id)
    {
        final Settlement o = state().settlement(id);
        final OutpostRecord r = Outposts.isOutpost(o) && self.id.equals(o.nation) ? Outposts.record(state(), o) : null;
        if (player == null || r == null)
        {
            return Component.empty();
        }
        if (!com.aexm.colonynations.outpost.WallRaise.mayCheck(self, player.getUUID().toString(), r))
        {
            return Component.translatable(Outposts.mayCharter(self, player.getUUID().toString()) ? "colonynations.gov.outposts.wall.check_refused"
                : "colonynations.gov.outposts.wall.rank", o.name);
        }
        if (!OutpostWallWorks.requestCheck(service, o.id, Integer.MAX_VALUE))
        {
            return Component.translatable("colonynations.gov.outposts.wall.check_refused", o.name);
        }
        com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] outpost {}: {} asks for a wall check", o.name, player.getGameProfile().getName());
        return Component.translatable("colonynations.gov.outposts.wall.check_started", o.name);
    }

    /** The "Raise wall" and "Resume" buttons (design 7.7): checks again, takes the fee in emerald items, starts the level. */
    Component raiseWall(final ServerPlayer player, final Nation self, final String id, final boolean resume)
    {
        final Settlement o = state().settlement(id);
        final OutpostRecord r = Outposts.isOutpost(o) && self.id.equals(o.nation) ? Outposts.record(state(), o) : null;
        if (player == null || r == null)
        {
            return Component.empty();
        }
        final String uuid = player.getUUID().toString();
        if (resume)
        {
            if (!com.aexm.colonynations.outpost.WallRaise.mayResume(self, uuid, r))
            {
                return Component.translatable("colonynations.gov.outposts.wall.rank");
            }
            com.aexm.colonynations.outpost.WallRaise.resume(r);
            service.markDirty();
            return Component.translatable("colonynations.gov.outposts.wall.resumed", o.name);
        }
        final int emeralds = player.getInventory().countItem(net.minecraft.world.item.Items.EMERALD);
        final com.aexm.colonynations.outpost.WallRaise.Verdict v = com.aexm.colonynations.outpost.WallRaise.check(self, uuid, content().outpostRules(), r, emeralds);
        final int fee = com.aexm.colonynations.outpost.WallRaise.fee(content().outpostRules(), r);
        if (v != com.aexm.colonynations.outpost.WallRaise.Verdict.OK)
        {
            return Component.translatable("colonynations.gov.outposts.wall." + v.id(), String.valueOf(fee), String.valueOf(emeralds));
        }
        if (fee > 0)
        {
            player.getInventory().clearOrCountMatchingItems(st -> st.is(net.minecraft.world.item.Items.EMERALD), fee, player.inventoryMenu.getCraftSlots());
            player.inventoryMenu.broadcastChanges();
        }
        final int level = com.aexm.colonynations.outpost.WallRaise.raise(r);
        service.markDirty();
        com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] outpost {}: {} pays {} emeralds to raise the wall to level {}", o.name,
            player.getGameProfile().getName(), fee, level);
        return Component.translatable("colonynations.gov.outposts.wall.raised", o.name,
            Component.translatable(wallLevelKey(com.aexm.colonynations.outpost.WallDay.style(content(), self, r), level)), String.valueOf(fee));
    }

    private static String distance(final double d)
    {
        return Double.isInfinite(d) || Double.isNaN(d) ? "-" : fmt2(d);
    }

    /** The "Found outpost here" button (design 3.5): founds, or says why not (the page lists each failure). */
    private Component foundOutpost(final ServerPlayer player, final Nation self)
    {
        if (player == null)
        {
            return Component.empty();
        }
        final OutpostService.Charter r = OutpostService.foundForPlayer(service, player, self, true);
        if (r.outpost() != null)
        {
            return Component.translatable("colonynations.gov.outposts.founded", r.outpost().name, r.check().parent().name,
                String.valueOf(Outposts.emeraldItems(r.check().cost())), r.settlers().isEmpty() ? "-" : String.join(", ", r.settlers()));
        }
        if (r.problem() != null)
        {
            return Component.translatable(r.problem());
        }
        return Component.translatable("colonynations.gov.outposts.refused", String.valueOf(r.check().failures().size()));
    }

    private void overviewPage(final List<Row> rows, final IColony colony, final Nation self)
    {
        final GovernmentDef g = content().governments.get(self.government);
        final GovState st = self.gov;
        if (g == null || st == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.none_yet")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.model", text(g.id, "model"), text(g.id, "period"))));
        rows.add(Row.line(Component.translatable("colonynations.gov.sovereign", text(g.id, "ruler"))));
        // Capitals (spec 08, design 9.1): the crown on the capital's own Government page.
        final Component capitalRow = CapitalService.townHallRow(service, colony, self);
        if (capitalRow != null)
        {
            rows.add(Row.line(capitalRow, NationsViewPayload.GOOD));
            // Capitals Phase 4 part 2 (design 15.9): what the capital huts give, and the Feast Hall's festival.
            CapitalHutDay.rows(service, rows, colony, self);
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.stats", fmt(st.stability), fmt(st.legitimacy), fmt(st.authority)), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.gov.stats2", fmt(st.influence), fmt(st.warSupport))));
        if (NationsConfig.governmentDay().stats())
        {
            final double support = st.support < 0 ? playerSupport(self) : st.support;
            rows.add(Row.line(Component.translatable("colonynations.gov.support", fmt(support),
                fmt(GovStats.target(content(), self, "stability", support)))));
        }
        final String climate = st.climate == null ? climateOf(colony) : st.climate;
        rows.add(Row.line(Component.translatable("colonynations.gov.climate", Component.translatable("colonynations.climate." + climate),
            Component.translatable("colonynations.climate." + climate + ".strain"))));
        final String pack = colony.getStructurePack();
        rows.add(Row.line(pack == null || pack.isEmpty() ? Component.translatable("colonynations.gov.style_unknown")
            : Component.translatable("colonynations.gov.style", pack)));
        rows.add(Row.line(Component.translatable("colonynations.gov.succession", Component.translatable("colonynations.succession." + g.succession))));
        if ("dual_mode".equals(g.succession))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.mode", Component.translatable("colonynations.gov.mode." + Successions.ruleId(content(),
                self))), Successions.COUNCIL.equals(st.mode) ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        }
        if (st.lastSuccession != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.last_succession",
                Component.translatable("colonynations.succession_outcome." + st.lastSuccession))));
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.strengths", text(g.id, "strengths")), NationsViewPayload.GOOD));
        rows.add(Row.line(Component.translatable("colonynations.gov.weaknesses", text(g.id, "weaknesses")), NationsViewPayload.WARN));
        rows.add(Row.line(Component.translatable("colonynations.gov.since", String.valueOf(st.since))));
        // Phase 6: unrest and a reform under way.
        if (st.lowDays > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.unrest", String.valueOf(st.lowDays)), NationsViewPayload.WARN));
        }
        if (st.reformStage != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.reform.running", govName(st.reformTo),
                Component.translatable("colonynations.gov.reform.stage." + st.reformStage), String.valueOf(st.reformEnds)), NationsViewPayload.HEADER));
        }
        // Phase 6 part 2: an event waiting for an answer, lasting event effects.
        if (st.event != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.events.pending", Component.translatable("colonynations.gov_event." + st.event
                + ".title"), String.valueOf(st.eventUntil)), NationsViewPayload.WARN));
        }
        if (!st.mods.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.events.mods", modsText(st))));
        }
        // Phase 7: captives held weigh on Stability.
        final int held = Captives.held(state(), self.id);
        if (held > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.captives.held", String.valueOf(held), fmt(st.captiveRatio),
                fmt(Captives.stability(st))), NationsViewPayload.WARN));
        }
        // Phase 7 part 2 (design 24.6): a player's Sultanate has its institutions in name; they act in simulated towns.
        if (Sultanate.has(content(), self, Sultanate.JIZYA))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.sultanate.player")));
        }
    }

    private void councilPage(final List<Row> rows, final IColony colony, final Nation self)
    {
        if (!NationsConfig.COUNCIL_JOBS.get() || !CouncilJobs.attached())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.council_off"), NationsViewPayload.WARN));
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.council_note")));
        final int level = townHallLevel(colony);
        for (final String seat : Council.SEATS)
        {
            final Component office = officeName(self.government, seat);
            if (!Council.open(seat, level))
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.seat", seatName(seat), office,
                    Component.translatable("colonynations.gov.seat_locked", String.valueOf(Council.unlockLevel(seat))))));
                continue;
            }
            final CouncilSeatModule m = seatModule(colony, seat);
            final ICitizenData holder = m == null ? null : m.getFirstCitizen();
            if (holder == null)
            {
                rows.add(new Row(Component.translatable("colonynations.gov.seat", seatName(seat), office,
                    Component.translatable("colonynations.gov.seat_vacant")), "gov:appoint:" + seat, Component.translatable("colonynations.gov.appoint_btn"),
                    NationsViewPayload.WARN));
            }
            else
            {
                rows.add(new Row(Component.translatable("colonynations.gov.seat", seatName(seat), office, holderLine(holder, seat)),
                    "gov:appoint:" + seat, Component.translatable("colonynations.gov.appoint_btn"), NationsViewPayload.GOOD));
                rows.add(Row.button(Component.literal(holder.getName()), "gov:fire:" + seat, Component.translatable("colonynations.gov.dismiss_btn")));
            }
        }
        if (NationsConfig.governmentDay().ministries() && self.gov != null)
        {
            // Government Phase 3 (design section 16): what the seats' effectiveness does for a player faction.
            rows.add(Row.line(Component.translatable("colonynations.gov.council_effects", signed(Ministries.effect(self.gov, "legitimacy")),
                signed(Ministries.effect(self.gov, "warSupport")), signed(Ministries.effect(self.gov, "influence")))));
            rows.add(Row.line(Component.translatable("colonynations.gov.council_effects_note")));
        }
    }

    private static Component holderLine(final ICitizenData c, final String seat)
    {
        final Skill p = CouncilJobs.primary(seat);
        final Skill s = CouncilJobs.secondary(seat);
        return Component.translatable("colonynations.gov.seat_holder", c.getName(), skillName(p), String.valueOf(c.getCitizenSkillHandler().getLevel(p)),
            skillName(s), String.valueOf(c.getCitizenSkillHandler().getLevel(s)), fmt2(effectiveness(c, seat)));
    }

    private void appointPage(final List<Row> rows, final IColony colony, final String seat)
    {
        final CouncilSeatModule m = seatModule(colony, seat);
        if (m == null || m.getModuleMax() < 1 || !NationsConfig.COUNCIL_JOBS.get())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.cannot_appoint"), NationsViewPayload.WARN));
            rows.add(Row.button(Component.translatable("colonynations.gov.title.council"), "gov:council", Component.translatable("colonynations.gov.back_btn")));
            return;
        }
        final List<ICitizenData> candidates = new ArrayList<>();
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (!c.isChild() && c.getJob() == null && !com.aexm.colonynations.war.CaptiveCitizens.isCaptive(state(), c.getUUID().toString()))
            {
                candidates.add(c);
            }
        }
        candidates.sort(Comparator.comparingDouble((ICitizenData c) -> -effectiveness(c, seat)).thenComparingInt(ICitizenData::getId));
        if (candidates.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.no_candidates"), NationsViewPayload.WARN));
        }
        final Skill p = CouncilJobs.primary(seat);
        final Skill s = CouncilJobs.secondary(seat);
        for (final ICitizenData c : candidates)
        {
            rows.add(Row.button(Component.translatable("colonynations.gov.candidate", c.getName(), skillName(p),
                    String.valueOf(c.getCitizenSkillHandler().getLevel(p)), skillName(s), String.valueOf(c.getCitizenSkillHandler().getLevel(s)),
                    fmt2(effectiveness(c, seat))),
                "gov:hire:" + seat + ":" + c.getId(), Component.translatable("colonynations.gov.pick_btn")));
        }
        rows.add(Row.button(Component.translatable("colonynations.gov.title.council"), "gov:council", Component.translatable("colonynations.gov.back_btn")));
    }

    /** Trait rows of a nation; {@code ai} adds the leader's personal traits. */
    void traitsPage(final List<Row> rows, final Nation nation, final boolean ai)
    {
        final GovState st = nation.gov;
        if (st == null)
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.gov_traits"), NationsViewPayload.HEADER));
        for (final String t : st.traits)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.trait_line", Component.translatable("colonynations.gov_trait." + t),
                Component.translatable("colonynations.gov_trait." + t + ".benefit"), Component.translatable("colonynations.gov_trait." + t + ".drawback"))));
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.leader_traits"), NationsViewPayload.HEADER));
        if (!ai)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.no_leader_traits")));
            return;
        }
        for (final String t : st.leaderTraits)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.trait_line", Component.translatable("colonynations.leader_trait." + t),
                Component.translatable("colonynations.leader_trait." + t + ".benefit"),
                Component.translatable("colonynations.leader_trait." + t + ".drawback"))));
        }
    }

    private static void institutionsPage(final List<Row> rows, final GovernmentDef g)
    {
        if (g == null)
        {
            return;
        }
        for (final GovernmentDef.Institution i : g.institutions)
        {
            final Component name = Component.translatable("colonynations.institution." + g.id + "." + i.id);
            final Component desc = Component.translatable("colonynations.institution." + g.id + "." + i.id + ".desc");
            if (i.status == null)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.institution", name, desc)));
                continue;
            }
            // Phase 7 part 3b (design section 26): say whether the institution acts in play yet.
            // Phase 7 part 3c (design section 27): the institutions' own rules can be switched off in the config.
            // Religion Phase 2b part 2: the temple exemption's rule lives in religion/Temples (Institutions.power calls it).
            // Capitals Phase 2 part 2: mitma's rule lives in capital/Mitma, switched by capitals.mitma and capitals.enabled
            // instead of the institutions' switch.
            final boolean mitma = com.aexm.colonynations.capital.Mitma.ID.equals(i.id);
            // Religion Phase 4b: conquest_conversion and communal_autonomy live in religion/Conquests; conquest_conversion's
            // rule is the policy, switched by religion.conquest (communal_autonomy follows the institutions' switch).
            final boolean conquest = com.aexm.colonynations.religion.Religion.CONQUEST_CONVERSION.equals(i.id);
            final boolean ruled = Institutions.RULES.contains(i.id) || com.aexm.colonynations.religion.Temples.EXEMPTION.equals(i.id) || mitma
                || com.aexm.colonynations.religion.Conquests.INSTITUTIONS.contains(i.id);
            final boolean on = mitma
                ? com.aexm.colonynations.capital.Mitma.settings.enabled() && com.aexm.colonynations.capital.Capitals.settings.enabled()
                : conquest ? com.aexm.colonynations.religion.Conquests.settings.enabled() : Institutions.active;
            final Component status = "waits".equals(i.status)
                ? Component.translatable("colonynations.gov.institution_status.waits", Component.translatable("colonynations.factions_module." + i.module))
                : ruled && !on && !Institutions.DIVINE_KINGSHIP.equals(i.id)
                    ? Component.translatable("colonynations.gov.institution_status.off")
                : Component.translatable("colonynations.gov.institution_status." + i.status);
            rows.add(Row.line(Component.translatable("colonynations.gov.institution_status", name, desc, status)));
            if (ruled && on && !"waits".equals(i.status))
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.institution_effect", Component.translatable("colonynations.institution.effect." + i.id))));
            }
        }
    }

    private static void basisPage(final List<Row> rows, final GovernmentDef g)
    {
        if (g == null)
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.basis_line", text(g.id, "model"), text(g.id, "period"), String.valueOf(g.basis))));
        rows.add(Row.line(Component.translatable("colonynations.gov.basis_departures")));
    }

    // ------------------------------------------------------------------------------------------------ Phase 2: policies

    /** Salt of the council's vote on a player's policy (its own random stream; docs/government/design.md section 11). */
    private static final long VOTE_SALT = 0x5E7EL;

    /** Puts a policy to the council (or decrees it with Authority 60 or more); checks the config and the faction again. */
    public Component putPolicy(final IColony colony, final Nation self, final String id)
    {
        if (!NationsConfig.governmentDay().policies())
        {
            return Component.translatable("colonynations.gov.policy.off");
        }
        final long day = state().day;
        final Policies.Result r = Policies.adopt(content(), self, id, townHallLevel(colony), day,
            GovernmentDay.rng(self, day, VOTE_SALT ^ (self.gov == null ? 0 : self.gov.policies.size()) ^ id.hashCode()));
        service.markDirty();
        return Component.translatable("colonynations.gov.policy.result." + r.name().toLowerCase(Locale.ROOT), policyName(id));
    }

    public Component repealPolicy(final Nation self, final String id)
    {
        if (!NationsConfig.governmentDay().policies())
        {
            return Component.translatable("colonynations.gov.policy.off");
        }
        if (!Policies.repeal(self, id, state().day))
        {
            return Component.translatable("colonynations.gov.policy.result.unknown");
        }
        service.markDirty();
        return Component.translatable("colonynations.gov.policy.result.repealed", policyName(id));
    }

    private void policiesPage(final List<Row> rows, final IColony colony, final Nation self)
    {
        final GovState st = self.gov;
        if (st == null || self.government == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.none_yet")));
            return;
        }
        if (!NationsConfig.governmentDay().policies())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.policy.off"), NationsViewPayload.WARN));
            return;
        }
        final int level = townHallLevel(colony);
        rows.add(Row.line(Component.translatable("colonynations.gov.policies.slots", String.valueOf(Policies.slots(self, level)), String.valueOf(level),
            fmt(st.influence), fmt2(GovStats.influencePerDay(content(), self)))));
        final double approval = Policies.approval(content(), self, "");
        rows.add(Row.line(Component.translatable("colonynations.gov.policies.approval", fmt(st.authority), approval >= 1
            ? Component.translatable("colonynations.gov.policies.decree")
            : Component.translatable("colonynations.gov.policies.vote", fmt(approval * 100)))));
        // Phase 7 part 3c (design section 27): councils that never let the leader decree some or all policies.
        if (Institutions.has(content(), self, Institutions.GREAT_COUNCIL))
        {
            rows.add(Row.line(Component.translatable("colonynations.institution.note.great_council")));
        }
        else if (Institutions.has(content(), self, Institutions.BARONIAL_COUNCIL))
        {
            rows.add(Row.line(Component.translatable("colonynations.institution.note.baronial_council")));
        }
        adviceRows(rows, self, level);
        rows.add(Row.line(Component.translatable("colonynations.gov.policies.adopted"), NationsViewPayload.HEADER));
        if (st.policies.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.policies.none")));
        }
        for (final String id : st.policies)
        {
            rows.add(new Row(policyLine(id), "gov:repeal:" + id, Component.translatable("colonynations.gov.policies.repeal"), NationsViewPayload.GOOD));
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.policies.available"), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.gov.policies.towns_note")));
        final long day = state().day;
        for (final PolicyDef p : Policies.available(content(), self.government))
        {
            if (st.policies.contains(p.id))
            {
                continue;
            }
            final Policies.Result blocked = Policies.check(content(), self, p.id, level, day);
            final Component name = p.unique() ? Component.translatable("colonynations.gov.policies.unique", policyName(p.id)) : policyName(p.id);
            final MutableComponent line = Component.translatable("colonynations.gov.policies.row", name,
                Component.translatable("colonynations.policy." + p.id + ".effects"));
            line.append(Component.literal(". ")).append(Component.translatable("colonynations.gov.policies.cost", fmt(p.cost)));
            final String replaced = replacedBy(st, p);
            if (replaced != null)
            {
                line.append(Component.literal("; ")).append(Component.translatable("colonynations.gov.policies.group", policyName(replaced)));
            }
            if (blocked == null)
            {
                rows.add(Row.button(line, "gov:policy:" + p.id, Component.translatable("colonynations.gov.policies.adopt")));
            }
            else
            {
                rows.add(Row.line(line.append(Component.literal(" (")).append(Component.translatable(
                    "colonynations.gov.policy.result." + blocked.name().toLowerCase(Locale.ROOT), policyName(p.id))).append(Component.literal(")")),
                    NationsViewPayload.PLAIN));
            }
            rows.add(Row.line(Component.literal("  ").append(Component.translatable("colonynations.policy." + p.id + ".desc"))));
            if (p.basis != null && !p.basis.isEmpty())
            {
                rows.add(Row.line(Component.literal("  ").append(Component.translatable("colonynations.gov.policies.basis", p.basis))));
            }
        }
    }

    /** The advisor feed, newest first; an open proposal that can be put now gets an Adopt button. */
    private void adviceRows(final List<Row> rows, final Nation self, final int level)
    {
        final GovState st = self.gov;
        rows.add(Row.line(Component.translatable("colonynations.gov.advice.title"), NationsViewPayload.HEADER));
        if (st.advice.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.advice.none")));
            return;
        }
        final long day = state().day;
        for (int i = st.advice.size() - 1; i >= 0 && i >= st.advice.size() - 5; i--)
        {
            final Delegation.Advice a = st.advice.get(i);
            final Component line = Component.translatable("colonynations.gov.advice." + a.kind, String.valueOf(a.day), officeName(self.government, a.ministry),
                policyName(a.policy), Component.translatable("colonynations.gov.advice.reason." + a.stat, fmt(a.value)));
            if ("propose".equals(a.kind) && Policies.check(content(), self, a.policy, level, day) == null)
            {
                rows.add(Row.button(line, "gov:policy:" + a.policy, Component.translatable("colonynations.gov.policies.adopt")));
            }
            else
            {
                rows.add(Row.line(line, "rejected".equals(a.kind) ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            }
        }
    }

    private void delegationPage(final List<Row> rows, final IColony colony, final Nation self)
    {
        final GovState st = self.gov;
        if (st == null || self.government == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.none_yet")));
            return;
        }
        if (!NationsConfig.governmentDay().policies())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.policy.off"), NationsViewPayload.WARN));
            return;
        }
        rows.add(Row.line(Component.translatable(com.aexm.colonynations.faction.Factions.multiplayer ? "colonynations.gov.delegation.note"
            : "colonynations.gov.delegation.note_single")));
        final int level = townHallLevel(colony);
        final Component change = Component.translatable("colonynations.gov.delegation.change");
        for (final String ministry : Council.MINISTRIES)
        {
            if (!Council.open(ministry, level))
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.delegation.closed", officeName(self.government, ministry),
                    String.valueOf(Council.unlockLevel(ministry)))));
                continue;
            }
            final CouncilSeatModule m = seatModule(colony, ministry);
            if (m == null || m.getFirstCitizen() == null)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.delegation.vacant", officeName(self.government, ministry)), NationsViewPayload.WARN));
            }
            rows.add(Row.button(Component.translatable("colonynations.gov.delegation.row", officeName(self.government, ministry), seatName(ministry),
                Component.translatable("colonynations.delegation." + Delegation.level(st, ministry))), "gov:delegate:" + ministry, change));
        }
        rows.add(Row.button(Component.translatable("colonynations.gov.delegation.reserve", fmt(st.reserve)), "gov:reserve", change));
        final CouncilSeatModule leader = seatModule(colony, Council.LEADER);
        final ICitizenData regent = leader == null ? null : leader.getFirstCitizen();
        if (regent != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.delegation.regent", regent.getName()), NationsViewPayload.GOOD));
        }
        else if (com.aexm.colonynations.faction.Factions.multiplayer)
        {
            // Single-player audit SP-2: "while you are offline" only means something in a world with several players.
            rows.add(Row.line(Component.translatable("colonynations.gov.delegation.no_regent"), NationsViewPayload.WARN));
        }
    }

    /** The adopted policy of the same group that {@code p} would replace, or null. */
    private String replacedBy(final GovState st, final PolicyDef p)
    {
        if (p.group == null || p.group.isEmpty())
        {
            return null;
        }
        for (final String id : st.policies)
        {
            final PolicyDef q = content().policies.get(id);
            if (q != null && p.group.equals(q.group))
            {
                return id;
            }
        }
        return null;
    }

    private static Component policyLine(final String id)
    {
        return Component.translatable("colonynations.gov.policies.row", policyName(id), Component.translatable("colonynations.policy." + id + ".effects"));
    }

    private static Component policyName(final String id)
    {
        return Component.translatable("colonynations.policy." + id);
    }

    private void choosePage(final List<Row> rows, final IColony colony, final boolean chosen)
    {
        if (chosen)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.already")));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.none_yet")));
        final String pack = colony.getStructurePack();
        final String climate = climateOf(colony);
        rows.add(Row.line(NationsConfig.PLAYER_ANY_GOVERNMENT.get() ? Component.translatable("colonynations.gov.all_note")
            : Component.translatable("colonynations.gov.eligible_note", pack == null || pack.isEmpty() ? "-" : pack,
                Component.translatable("colonynations.climate." + climate))));
        for (final String id : eligible(colony))
        {
            rows.add(Row.button(Component.translatable("colonynations.gov.choice_line", govName(id), text(id, "model")), "gov:confirm:" + id,
                Component.translatable("colonynations.gov.choose_btn")));
        }
    }

    private void confirmPage(final List<Row> rows, final IColony colony, final GovernmentDef g)
    {
        if (!eligible(colony).contains(g.id))
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.not_eligible"), NationsViewPayload.WARN));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.model", text(g.id, "model"), text(g.id, "period"))));
        rows.add(Row.line(Component.translatable("colonynations.gov.stats", fmt(g.stat("stability", 50)), fmt(g.stat("legitimacy", 50)),
            fmt(g.stat("authority", 50)))));
        rows.add(Row.line(Component.translatable("colonynations.gov.strengths", text(g.id, "strengths")), NationsViewPayload.GOOD));
        rows.add(Row.line(Component.translatable("colonynations.gov.weaknesses", text(g.id, "weaknesses")), NationsViewPayload.WARN));
        institutionsPage(rows, g);
        rows.add(Row.line(Component.translatable("colonynations.gov.confirm_note")));
        rows.add(Row.button(Component.translatable("colonynations.gov.title.confirm", govName(g.id)), "gov:adopt:" + g.id,
            Component.translatable("colonynations.gov.adopt_btn")));
        rows.add(Row.button(Component.translatable("colonynations.gov.title.choose"), "gov:choose", Component.translatable("colonynations.gov.back_btn")));
    }

    // -------------------------------------------------------------------------------------- leaders speak

    /** "Jarl Ingrid": the ruler's title from the government data and the leader's name. */
    Component speaker(final Nation n)
    {
        final Component title = n.government == null || !content().governments.containsKey(n.government) ? Component.empty()
            : Component.translatable("colonynations.government." + n.government + ".ruler");
        return Component.translatable("colonynations.leader.speaker", title, n.leaderName == null ? "-" : n.leaderName);
    }

    /**
     * A line the AI faction's leader speaks in {@code context} (design section 17), as "Jarl Ingrid: "...""; null when
     * the Government module is off, the faction is not AI-led or has no line for it. {@code band} only for greetings.
     */
    Component leaderSays(final Nation n, final String context, final String band, final long salt)
    {
        if (!NationsConfig.government() || n == null || !n.isAi())
        {
            return null;
        }
        final String key = LeaderLines.pick(content(), n, context, band, salt);
        return key == null ? null : Component.translatable("colonynations.leader.says", speaker(n), Component.translatable(key))
            .withStyle(ChatFormatting.ITALIC);
    }

    // -------------------------------------------------------------------------------------- shown on the Nations page

    /** Rows about an AI nation's government for the Nations page: type and ruler; with {@code detail}, traits and council. */
    void foreignRows(final List<Row> rows, final Nation ai, final boolean detail)
    {
        final GovernmentDef g = ai.government == null ? null : content().governments.get(ai.government);
        if (g == null || !NationsConfig.government())
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.ai_government", govName(g.id), text(g.id, "model"), text(g.id, "ruler"),
            ai.leaderName == null ? "-" : ai.leaderName)));
        final GovState st = ai.gov;
        if (st != null)
        {
            // Phase 6: unrest, a reform or rising, a revolution's disorder (public knowledge, like wars).
            final long day = state().day;
            if (st.lowDays >= Reforms.UNREST_DAYS)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.unrest_ai", String.valueOf(st.lowDays)), NationsViewPayload.WARN));
            }
            if (Reforms.RISING.equals(st.reformStage))
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.rising_ai", String.valueOf(st.reformEnds)), NationsViewPayload.WARN));
            }
            else if (st.reformStage != null)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.reform_ai", govName(st.reformTo),
                    Component.translatable("colonynations.gov.reform.stage." + st.reformStage), String.valueOf(st.reformEnds))));
            }
            if (day < st.disorderUntil)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.disorder", String.valueOf(st.disorderUntil)), NationsViewPayload.WARN));
            }
            // Phase 6 part 2: an event in the last 30 days (public knowledge, like a rising).
            if (st.lastEvent != null && st.lastEventDay >= 0 && day - st.lastEventDay < GovEvents.MIN_GAP && content().govEvents.containsKey(st.lastEvent))
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.event_ai", Component.translatable("colonynations.gov_event." + st.lastEvent
                    + ".title"), String.valueOf(st.lastEventDay))));
            }
            // Phase 7: captives held and its own people held by others (public knowledge, like wars).
            final int held = Captives.held(state(), ai.id);
            final int lost = Captives.heldFrom(state(), ai.id);
            if (held > 0 || lost > 0)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.captives_ai", String.valueOf(held), String.valueOf(lost))));
            }
            // Phase 7 part 2: a Sultanate's Janissary corps and jizya (public knowledge, like its army).
            if (Sultanate.applies(content(), ai) && st.janissaries >= 0)
            {
                rows.add(Row.line(Component.translatable("colonynations.gov.sultanate_ai", String.valueOf(st.janissaries), fmt(st.janissaryLoyalty),
                    fmt(st.jizyaToday)), st.janissaryLoyalty < Sultanate.REVOLT_LOYALTY + 10 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            }
        }
        if (!detail || st == null)
        {
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.gov.ai_traits", join(st.traits, "colonynations.gov_trait."),
            join(st.leaderTraits, "colonynations.leader_trait."))));
        rows.add(Row.line(st.heir == null ? Component.translatable("colonynations.gov.heir_none") : Component.translatable("colonynations.gov.heir", st.heir)));
        if (NationsConfig.governmentDay().policies())
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.menu.policies", String.valueOf(st.policies.size()),
                String.valueOf(Policies.slots(GovernmentDay.aiTownHall(state(), ai))))));
            rows.add(Row.line(Component.literal("  ").append(join(st.policies, "colonynations.policy."))));
        }
        final Settlement capital = state().settlement(ai.capital);
        final int level = capital == null ? 1 : Math.max(1, capital.levelOf("townhall"));
        final MutableComponent council = Component.empty();
        boolean first = true;
        for (final String ministry : Council.MINISTRIES)
        {
            final String name = st.council.get(ministry);
            if (name == null || !Council.open(ministry, level))
            {
                continue;
            }
            council.append(first ? Component.empty() : Component.literal("; "))
                .append(Component.translatable("colonynations.gov.ai_seat", officeName(g.id, ministry), name));
            first = false;
        }
        if (!first)
        {
            rows.add(Row.line(Component.translatable("colonynations.gov.ai_council", council)));
        }
        if (NationsConfig.governmentDay().ministries() && st.focusDay >= 0)
        {
            rows.add(Row.line(st.focus == null ? Component.translatable("colonynations.gov.ai_focus_none")
                : Component.translatable("colonynations.gov.ai_focus", officeName(g.id, st.focus),
                    Component.translatable("colonynations.council_reason." + st.focusReason), String.valueOf(st.focusDay))));
        }
    }

    private static Component join(final List<String> ids, final String prefix)
    {
        final MutableComponent out = Component.empty();
        for (int i = 0; i < ids.size(); i++)
        {
            out.append(i == 0 ? Component.empty() : Component.literal(", ")).append(Component.translatable(prefix + ids.get(i)));
        }
        return ids.isEmpty() ? Component.literal("-") : out;
    }

    // ----------------------------------------------------------------------------------------------------- texts

    private static Component govName(final String id)
    {
        return id == null ? Component.translatable("colonynations.gov.title.none") : Component.translatable("colonynations.government." + id);
    }

    private static Component text(final String government, final String key)
    {
        return Component.translatable("colonynations.government." + government + "." + key);
    }

    private static Component seatName(final String seat)
    {
        return Component.translatable("colonynations.ministry." + seat);
    }

    /** The government's own name for a ministry's office (Chancellor, Lawspeaker, ...); the leader's seat is the Regent. */
    private static Component officeName(final String government, final String seat)
    {
        if (government == null || Council.LEADER.equals(seat))
        {
            return seatName(seat);
        }
        return Component.translatable("colonynations.office." + government + "." + seat);
    }

    private static Component skillName(final Skill skill)
    {
        return Component.translatable(SKILL_KEY + skill.name().toLowerCase(Locale.US));
    }

    private static String fmt(final double v)
    {
        return String.valueOf(Math.round(v));
    }

    private static String fmt2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static String signed(final double v)
    {
        return String.format(Locale.ROOT, "%+.2f", v);
    }
}
