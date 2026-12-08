package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FactionPanelService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.BopWeightsDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.network.FactionListViewPayload;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.perception.Estimate;
import com.aexm.colonynations.power.perception.Intel;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Factions module 02, Phase 2 in-game test (docs/factions/roadmap.md, Phase 2 exit criteria): the Faction panel's
 * packets never carry a faction the player has not met. Three AI factions are put into the save (abstract
 * settlements, nothing is built), and a player faction for a {@link QuietPlayer}. Then, in one server tick:
 * <ol>
 *   <li>Nothing met: the list holds only the player's own faction.</li>
 *   <li>One faction met, one only heard of, one unknown: the list holds the first two, and neither the list nor a
 *       detail request carries the unknown faction's name or leader, also after the packets are encoded and decoded
 *       (the raw bytes are searched).</li>
 *   <li>Heard of: the detail shows only the approximate capital location, not the leader.</li>
 *   <li>Met: the detail tabs show the leader; settlements are approximate until visited, exact after.</li>
 *   <li>Pin and "show on map" work through the same detail request.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] panel} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FactionPanelGameTests
{
    private FactionPanelGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] panel: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static Nation ai(final WorldState state, final String id, final String name, final String leader, final String sid, final int x,
                             final int z)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        n.leaderName = leader;
        n.government = "polis";
        n.leaderSeed = 0x1234_5678L;
        final Settlement s = new Settlement();
        s.id = sid;
        s.nation = id;
        s.name = name + " Hall";
        s.x = x;
        s.z = z;
        s.population = 27;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(sid);
        n.capital = sid;
        state.nations.put(id, n);
        state.settlements.put(sid, s);
        return n;
    }

    /** Everything the client could read from a list packet, after a real encode and decode, plus the raw bytes. */
    private static String roundTrip(final ServerLevel level, final FactionListViewPayload p, final List<FactionListViewPayload.Card> out)
    {
        final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        FactionListViewPayload.CODEC.encode(buf, p);
        final byte[] raw = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), raw);
        final FactionListViewPayload back = FactionListViewPayload.CODEC.decode(buf);
        out.addAll(back.cards());
        final StringBuilder text = new StringBuilder(new String(raw, StandardCharsets.UTF_8));
        for (final FactionListViewPayload.Card c : back.cards())
        {
            text.append('|').append(c.id()).append('|').append(c.name().getString()).append('|').append(c.leader().getString()).append('|')
                .append(c.identity().getString()).append('|').append(c.relation().getString());
        }
        return text.toString();
    }

    private static String roundTrip(final ServerLevel level, final FactionDetailViewPayload p)
    {
        final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        FactionDetailViewPayload.CODEC.encode(buf, p);
        final byte[] raw = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), raw);
        final FactionDetailViewPayload back = FactionDetailViewPayload.CODEC.decode(buf);
        final StringBuilder text = new StringBuilder(new String(raw, StandardCharsets.UTF_8));
        text.append('|').append(back.factionId()).append('|').append(back.title().getString()).append('|').append(back.status().getString());
        for (final NationsViewPayload.Row r : back.rows())
        {
            text.append('|').append(r.text().getString()).append('|').append(r.action());
        }
        return text.toString();
    }

    private static void power(final NationsService svc, final WorldState state, final FactionPanelService panel, final String uuid,
                              final ServerPlayer player, final Nation own, final Nation met)
    {
        final int ranked = svc.power().computeNow(state.day);
        check(ranked >= 4 && ranked == state.power.size(), "Balance of Power ranked " + ranked + " factions, " + state.power.size() + " records");
        final BopWeightsDef w = svc.content().bopWeights();
        final double sum = w.weight("military") + w.weight("diplomacy") + w.weight("economics");
        final java.util.Set<Integer> ranks = new java.util.HashSet<>();
        double worst = 0;
        for (final PowerRecord r : state.power.values())
        {
            final double composite = (w.weight("military") * r.military + w.weight("diplomacy") * r.diplomacy + w.weight("economics") * r.economics) / sum;
            worst = Math.max(worst, Math.abs(composite - r.bop));
            check(Math.abs(composite - r.bop) <= 0.02, "BoP " + r.bop + " is not the weighted sum of its pillars, " + composite);
            check(r.bop >= 0 && r.bop <= 100, "BoP out of 0..100: " + r.bop);
            check(ranks.add(r.rank) && r.rank >= 1 && r.rank <= ranked && r.of == ranked, "rank " + r.rank + " of " + r.of);
        }
        final List<PowerRecord> byRank = new ArrayList<>(state.power.values());
        byRank.sort(java.util.Comparator.comparingInt(r -> r.rank));
        for (int i = 1; i < byRank.size(); i++)
        {
            check(byRank.get(i - 1).bop >= byRank.get(i).bop, "rank " + i + " has less BoP than rank " + (i + 1));
        }
        final String ownStats = plain(panel.detail(uuid, player, own.id, "statistics"));
        check(ownStats.contains("colonynations.panel.stat_power_pillar") && !ownStats.contains("colonynations.panel.stat_power_hidden"),
            "the own faction's Balance of Power is not shown: " + ownStats);
        String metStats = plain(panel.detail(uuid, player, met.id, "statistics"));
        check(metStats.contains("colonynations.panel.stat_power_estimate") && !metStats.contains("colonynations.panel.stat_power_pillar"),
            "a faction without an alliance must show an estimate, not exact Balance of Power: " + metStats);
        check(ownStats.contains("colonynations.panel.stat_threat_header") && ownStats.contains("colonynations.panel.stat_ranking_header"),
            "the own faction's threat list or world ranking is missing: " + ownStats);
        // Phase 2, spec 04 deliverable 5 "Error bands narrow with intelligence" (design section 10): no contact, met,
        // trade agreement, alliance, on the real world state; the true value lies inside every range.
        final PowerRecord truth = state.power.get(met.id);
        final Relation savedRelation = state.relations.remove(Relation.key(own.id, met.id));
        final Treaty trade = new Treaty();
        trade.id = "cnpanel_trade";
        trade.type = "trade_agreement";
        trade.a = own.id;
        trade.b = met.id;
        trade.signedDay = state.day;
        final Treaty alliance = new Treaty();
        alliance.id = "cnpanel_alliance";
        alliance.type = "alliance";
        alliance.a = own.id;
        alliance.b = met.id;
        alliance.signedDay = state.day;
        final List<Estimate> bands = new ArrayList<>();
        try
        {
            bands.add(svc.power().estimate(own.id, met.id));
            state.relationOrCreate(own.id, met.id);
            bands.add(svc.power().estimate(own.id, met.id));
            state.treaties.add(trade);
            bands.add(svc.power().estimate(own.id, met.id));
            state.treaties.add(alliance);
            bands.add(svc.power().estimate(own.id, met.id));
            metStats = plain(panel.detail(uuid, player, met.id, "statistics"));
            check(metStats.contains("colonynations.panel.stat_power_pillar"), "an ally's Balance of Power is not shown: " + metStats);
        }
        finally
        {
            state.treaties.remove(alliance);
            state.treaties.remove(trade);
            state.relations.remove(Relation.key(own.id, met.id));
            if (savedRelation != null)
            {
                state.relations.put(Relation.key(own.id, met.id), savedRelation);
            }
        }
        final Intel[] levels = {Intel.NONE, Intel.ENVOYS, Intel.TRADE, Intel.ALLIANCE};
        final double[] expected = {0.40, 0.20, 0.15, 0.05};
        final StringBuilder widths = new StringBuilder();
        for (int i = 0; i < bands.size(); i++)
        {
            final Estimate e = bands.get(i);
            check(e != null && e.intel() == levels[i] && Math.abs(e.band() - expected[i]) < 1e-9, "intelligence " + i + ": " + e);
            check(e.bop().contains(truth.bop), "the true BoP " + truth.bop + " is outside " + e.bop());
            check(i == 0 || e.bop().width() < bands.get(i - 1).bop().width(), "the band did not narrow: " + bands);
            widths.append(i == 0 ? "" : ", ").append(levels[i].id()).append(' ').append(String.format(java.util.Locale.ROOT, "%.2f", e.bop().width()));
        }
        note("error bands narrow with intelligence (BoP range widths): " + widths + "; threats worked out in "
            + String.format(java.util.Locale.ROOT, "%.2f", svc.power().threatNanos() / 1e6) + " ms, " + state.threats.size() + " saved; strategies (part of it) "
            + String.format(java.util.Locale.ROOT, "%.2f", svc.power().strategyNanos() / 1e6) + " ms, " + state.strategies.size() + " saved");
        // Phase 3b (design section 13): the strategy effects and the coalition search ran with the strategies, on the real
        // server: every faction that balances or secludes itself is armed, the territory hook answers within its bounds
        check(com.aexm.colonynations.power.strategy.StrategyEffects.enabled && state.effectsDay == state.day && state.coalitionsDay == state.day,
            "strategy effects did not run: effects day " + state.effectsDay + ", coalitions day " + state.coalitionsDay + ", day " + state.day);
        int armed = 0;
        int drives = 0;
        for (final Nation n : state.nations.values())
        {
            if (n.gov == null || n.ended())
            {
                continue;
            }
            final double drive = com.aexm.colonynations.territory.TerritoryInputs.balanceOfPower.applyAsDouble(n.id);
            check(drive >= 0.8 - 1e-9 && drive <= 1.2 + 1e-9, "territory drive of " + n.id + " out of 0.8..1.2: " + drive);
            drives += drive != 1.0 ? 1 : 0;
            armed += com.aexm.colonynations.power.strategy.StrategyEffects.armament(n) > 0 ? 1 : 0;
            check(n.isAi() || n.gov.stance.isEmpty(), "a player's faction got a strategy stance: " + n.gov.stance);
        }
        for (final com.aexm.colonynations.power.strategy.StrategyRecord r : state.strategies.values())
        {
            final com.aexm.colonynations.power.strategy.Strategy k = r.strategy();
            if ((k == com.aexm.colonynations.power.strategy.Strategy.BALANCE || k == com.aexm.colonynations.power.strategy.Strategy.SECLUSION) && r.threat >= 0.05)
            {
                check(com.aexm.colonynations.power.strategy.StrategyEffects.armament(state.nation(r.observer)) > 0,
                    r.observer + " follows " + r.strategy + " toward " + r.target + " without arming");
            }
        }
        for (final com.aexm.colonynations.power.strategy.Coalition c : state.coalitions)
        {
            check(c.members.size() >= 2 && !c.members.contains(c.target), "a coalition of " + c.members + " against " + c.target);
        }
        note("strategy effects: " + armed + " factions armed, " + drives + " with a territory drive other than 1, " + state.coalitions.size()
            + " coalitions");
        final PowerRecord top = byRank.get(0);
        note(String.format(java.util.Locale.ROOT, "balance of power: %d factions ranked in %.2f ms; largest gap between BoP and the weighted pillars "
            + "%.4f; rank 1 %s at %.2f; own faction exact, a met faction estimated until an Alliance", ranked, svc.power().lastNanos() / 1e6, worst,
            state.power.entrySet().stream().filter(e -> e.getValue() == top).map(java.util.Map.Entry::getKey).findFirst().orElse("?"), top.bop));
    }

    /** Text of every row, title and status, as the server built them (translation keys and their arguments). */
    private static String plain(final FactionDetailViewPayload p)
    {
        final StringBuilder sb = new StringBuilder(describe(p.title())).append('|').append(describe(p.status()));
        for (final NationsViewPayload.Row r : p.rows())
        {
            sb.append('|').append(describe(r.text())).append('|').append(r.action());
        }
        return sb.toString();
    }

    /** A component with its translation key and arguments spelled out (the server has no language file). */
    private static String describe(final Component c)
    {
        return c.getString() + " " + c;
    }

    /** Spec 02 Phase 2 exit criteria: unmet factions never reach the client; insight decides what is shown. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_factionpanel")
    public static void factionPanelShowsOnlyMetFactions(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(FactionPanelService.enabled(), "the Faction panel or the Factions module is off");
        check(NationsConfig.factions(), "factions off");
        final WorldState state = svc.state();
        final FactionPanelService panel = svc.panel();
        final ServerPlayer player = QuietPlayer.create(level, "CNPanel");
        final String uuid = player.getStringUUID();
        final String dim = level.dimension().location().toString();
        final List<String> addedNations = new ArrayList<>();
        final List<String> addedSettlements = new ArrayList<>();
        try
        {
            final Settlement home = PlayerNations.register(state, dim, 990_001, "Panelhold", 52_000, 64, 9_000, uuid, true);
            final Nation own = state.nation(home.nation);
            addedNations.add(own.id);
            addedSettlements.add(home.id);
            final Nation met = ai(state, "cnpanel_met", "Ostmark", "Hildegard", "cnpanel_s1", 52_610, 9_130);
            final Nation heard = ai(state, "cnpanel_heard", "Varnholt", "Ragnvald", "cnpanel_s2", 54_000, 9_000);
            final Nation unknown = ai(state, "cnpanel_unknown", "Quellenburg", "Sigismund", "cnpanel_s3", 53_000, 10_000);
            addedNations.addAll(List.of(met.id, heard.id, unknown.id));
            addedSettlements.addAll(List.of("cnpanel_s1", "cnpanel_s2", "cnpanel_s3"));

            // 1. Nothing met.
            List<FactionListViewPayload.Card> cards = new ArrayList<>();
            String wire = roundTrip(level, panel.list(uuid), cards);
            check(cards.size() == 1 && cards.get(0).id().equals(own.id), "before meeting anyone the list is " + cards.stream().map(FactionListViewPayload.Card::id).toList());
            check(!wire.contains("Ostmark") && !wire.contains("Quellenburg"), "an unmet faction's name is in the list packet");
            note("nothing met: 1 card (own faction " + own.id + ")");

            // 2. Met one, heard of one, the third unknown.
            Diplomacy.learn(met, uuid, Diplomacy.MET);
            Diplomacy.learn(heard, own.id, Diplomacy.HEARD);
            cards = new ArrayList<>();
            wire = roundTrip(level, panel.list(uuid), cards);
            final List<String> ids = cards.stream().map(FactionListViewPayload.Card::id).toList();
            check(ids.equals(List.of(own.id, met.id, heard.id)), "list after meeting: " + ids);
            for (final String secret : List.of("Quellenburg", "Sigismund", unknown.id))
            {
                check(!wire.contains(secret), "the unmet faction's '" + secret + "' is in the list packet");
            }
            check(!wire.contains("Ragnvald"), "a heard-of faction's leader is in the list packet");
            final FactionDetailViewPayload denied = panel.detail(uuid, player, unknown.id, "overview");
            final String deniedWire = roundTrip(level, denied) + plain(denied);
            check(denied.tabs().isEmpty(), "an unmet faction has tabs: " + denied.tabs());
            for (final String secret : List.of("Quellenburg", "Sigismund", "cnpanel_s3"))
            {
                check(!deniedWire.contains(secret), "the detail answer for an unmet faction carries '" + secret + "'");
            }
            for (final String tab : List.of("settlements", "statistics", "relations", "diplomacy", "pin", "map:cnpanel_s3"))
            {
                final FactionDetailViewPayload d = panel.detail(uuid, player, unknown.id, tab);
                check(!(roundTrip(level, d) + plain(d)).contains("Quellenburg"), "tab " + tab + " of an unmet faction carries its name");
            }
            check(!FactionDirectory.pinned(state, uuid, unknown.id), "an unmet faction could be pinned");
            note("met " + met.name + ", heard of " + heard.name + "; " + unknown.name + " never in a packet (" + wire.length() + " chars searched)");

            // 3. Heard of: approximate capital only.
            final FactionDetailViewPayload h = panel.detail(uuid, player, heard.id, "overview");
            final String hs = plain(h);
            check(!hs.contains("Ragnvald"), "the heard-of faction's leader is shown: " + hs);
            check(hs.contains("54000") && hs.contains("9000"), "the heard-of capital's rounded location (54000, 9000) is missing: " + hs);
            note("heard of: " + h.rows().size() + " rows, no leader");

            // 4. Met: leader shown; location approximate until visited.
            final FactionDetailViewPayload o = panel.detail(uuid, player, met.id, "overview");
            check(plain(o).contains("Hildegard"), "the met faction's leader is missing: " + plain(o));
            String st = plain(panel.detail(uuid, player, met.id, "settlements"));
            // 52610 / 250 = 210.44 -> 210 -> 52500; 9130 / 250 = 36.52 -> 37 -> 9250
            check(st.contains("52500") && st.contains("9250") && !st.contains("52610"), "settlement location not rounded: " + st);
            state.settlement("cnpanel_s1").visitedBy.add(uuid);
            st = plain(panel.detail(uuid, player, met.id, "settlements"));
            check(st.contains("52610") && st.contains("9130"), "settlement location not exact after the visit: " + st);
            for (final String tab : FactionPanelService.FOREIGN_TABS)
            {
                final FactionDetailViewPayload d = panel.detail(uuid, player, met.id, tab);
                check(d.tab().equals(tab), "asked for " + tab + ", got " + d.tab());
                roundTrip(level, d);
            }
            // Single-player audit SP-1: no Members tab while factions.multiplayer is off (the default).
            check(!FactionPanelService.ownTabs().contains("members"), "Members tab offered with multiplayer off: " + FactionPanelService.ownTabs());
            check(panel.detail(uuid, player, own.id, "members").tab().equals("overview"), "the Members tab opened with multiplayer off");
            for (final String tab : FactionPanelService.ownTabs())
            {
                final FactionDetailViewPayload d = panel.detail(uuid, player, own.id, tab);
                check(d.tab().equals(tab) && d.tabs().equals(FactionPanelService.ownTabs()), "own faction tab " + tab + ": " + d.tab() + " " + d.tabs());
                roundTrip(level, d);
            }
            note("met: leader shown, location exact after the visit, all tabs encode");

            // 4b. Government Phase 3 part 2 (design section 17): an audience with the ruler on the Diplomacy tab.
            final FactionDetailViewPayload dip = panel.detail(uuid, player, met.id, "diplomacy");
            final String ds = plain(dip);
            check(ds.contains("colonynations.panel.audience_with") && ds.contains("Hildegard"), "no audience with the ruler: " + ds);
            check(ds.contains("colonynations.leader_line.polis.greeting_neutral_"), "no neutral greeting from the Polis's lines: " + ds);
            final NationsViewPayload.Row propose = dip.rows().stream().filter(r -> r.action().startsWith("audience:propose:" + met.id + ":"))
                .findFirst().orElse(null);
            check(propose != null, "the faction's owner is offered no proposal: " + ds);
            final FactionDetailViewPayload sent = panel.detail(uuid, player, met.id, propose.action());
            check("diplomacy".equals(sent.tab()) && describe(sent.status()).contains("colonynations.diplomacy.envoy_sent"),
                "the envoy did not leave: " + describe(sent.status()));
            check(Envoys.onTheRoad(state, own.id, met.id) != null, "no envoy on the road after " + propose.action());
            final FactionDetailViewPayload twice = panel.detail(uuid, player, met.id, propose.action());
            check(describe(twice.status()).contains("colonynations.diplomacy.envoy_busy"), "a second envoy left: " + describe(twice.status()));
            final FactionDetailViewPayload forged = panel.detail(uuid, player, met.id, "audience:break:nothing");
            check(describe(forged.status()).contains("colonynations.diplomacy.not_now"), "a forged audience action ran: " + describe(forged.status()));
            roundTrip(level, dip);
            note("audience: " + propose.action() + " sent an envoy; the greeting came from the Polis's lines");

            // 4c. Balance of Power, spec 04 Phase 1 (docs/power/design.md sections 3 and 7): composite math and ranks on
            // the real world state, and exact numbers only for the player's own faction and an Alliance partner.
            power(svc, state, panel, uuid, player, own, met);

            // 5. Pin and show on map.
            panel.detail(uuid, player, met.id, "pin");
            check(FactionDirectory.pinned(state, uuid, met.id), "pin did not stick");
            cards = new ArrayList<>();
            roundTrip(level, panel.list(uuid), cards);
            check(cards.stream().anyMatch(c -> c.id().equals(met.id) && c.pinned()), "the card is not marked pinned");
            final FactionDetailViewPayload map = panel.detail(uuid, player, met.id, "map:cnpanel_s1");
            check("settlements".equals(map.tab()) && describe(map.status()).contains("map_sent"), "show on map: " + describe(map.status()));
            panel.detail(uuid, player, met.id, "pin");
            check(!FactionDirectory.pinned(state, uuid, met.id), "unpin did not stick");
            note("PASSED");
        }
        finally
        {
            for (final String id : addedNations)
            {
                state.nations.remove(id);
            }
            for (final String id : addedSettlements)
            {
                state.settlements.remove(id);
            }
            state.factionPins.remove(uuid);
            state.envoys.removeIf(e -> addedNations.contains(e.from) || addedNations.contains(e.to));
            svc.markDirty();
        }
        helper.succeed();
    }
}
