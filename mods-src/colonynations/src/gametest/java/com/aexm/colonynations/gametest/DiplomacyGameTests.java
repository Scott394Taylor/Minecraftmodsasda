package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.PersonalityDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Envoy;
import com.aexm.colonynations.diplomacy.Envoys;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.ProposalEvaluator;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Subordination;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 3 in-game test (docs/12-phase-3.md, "Tests"): diplomacy between a player's colony and an AI nation on a
 * real MineColonies server. An AI hamlet is founded at (6000, 3000) and a player colony is created 1000 blocks west
 * of it, owned by a {@link QuietPlayer}. Then, in one server tick (every rule is synchronous; days pass with
 * {@code NationsService#advanceDays}):
 * <ol>
 *   <li><b>Page and rank</b>: the Nations page registers the colony as a player nation; a player without officer
 *       rank gets no buttons.</li>
 *   <li><b>Meeting</b>: after meeting the AI nation it is listed and the meeting is in the ledger.</li>
 *   <li><b>Formulas</b>: every treaty type is proposed in person at opinion 100 and trust 100. The answer must be
 *       the one {@code U = terms + relation + needs - risk - threshold} gives, recomputed here from the datapack.</li>
 *   <li><b>Open borders</b>: the player has MineColonies' Friend rank in the AI colony while the treaty runs.</li>
 *   <li><b>Wire</b>: the page's packet survives encoding and decoding, and offers a Break button per treaty.</li>
 *   <li><b>Breaking</b> through the page: trust falls by the treaty's breakTrust, the defensive pact lapses with
 *       non-aggression, and the Friend rank is taken back.</li>
 *   <li><b>Envoys</b>: a proposal sent from the page travels {@code ceil(distance / 1000)} days plus the
 *       government's deliberation and is answered on that day; a second envoy cannot leave meanwhile; a lost envoy
 *       with a gift takes the emeralds and gives no opinion.</li>
 *   <li><b>Gifts, renewal, expiry</b>: an in-person gift gives {@code Diplomacy#giftOpinion}; a treaty is renewed
 *       inside its last 10 days and ends on its last day as a kept agreement.</li>
 *   <li><b>Hostility</b>: at opinion -100 the AI withdraws from its treaties and declares an embargo, proposals are
 *       refused with the embargo reason, and the embargo is lifted when the standing is Neutral again.</li>
 * </ol>
 * Lines starting with {@code [colonynations-test] diplomacy} in the log tell what happened at each step. Not covered:
 * the client window (no client on the test server) and native alliance mirroring (needs two colonies joined by gate
 * houses).
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DiplomacyGameTests
{
    private static final int TX = 6000;
    private static final int TZ = 3000;
    private static final int PX = 5000;
    private static final int PZ = 3000;

    private DiplomacyGameTests()
    {
    }

    private enum Stage
    {
        FOUND_TOWN,
        WAIT_TOWN,
        DIPLOMACY,
        DONE,
        FAILED
    }

    private static final class Scenario implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.FOUND_TOWN;
        long stageStart;
        String failure;
        Settlement town;
        IColony townColony;
        IColony home;
        ServerPlayer player;

        Scenario(final ServerLevel level)
        {
            this.level = level;
        }

        void note(final String line)
        {
            ColonyNations.LOGGER.info("[colonynations-test] diplomacy: {}", line);
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED " + failure);
            stage = Stage.FAILED;
            release();
            NationsGameTests.undrive(this);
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
            try
            {
                step();
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] diplomacy step {} threw", stage, e);
                fail(e instanceof IllegalStateException ? e.getMessage() : e.toString());
            }
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case FOUND_TOWN -> {
                    final GameRules rules = level.getGameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
                    forceLoad(TX, TZ, 9);
                    final Content content = svc.content();
                    final int y = TerrainProbe.baseHeight(level, TX, TZ);
                    town = Founding.found(svc.state(), content, new SitePlanner.Site(TX >> 10, TZ >> 10, TX, TZ, 23L),
                        level.dimension().location().toString(), y, TerrainProbe.biomeTags(level, TX, y, TZ), NationsConfig.foundingSettings());
                    check(town != null, "no culture fits the test biome");
                    Founding.applyTemplate(town, content, SettlementTier.HAMLET);
                    // Pin the style: settlement ids come from WorldState's shared counter (envoys, treaties, events use it too), so an
                    // earlier test that takes an id changes this one, and with it the culture's pack rotation (Materializer.packs).
                    // Run 47656201067 rolled Colonial that way and placed only the town hall (issue #35).
                    town.stylePack = "Medieval Oak"; // the style this town was founded in on green runs
                    svc.markDirty();
                    final String r = svc.materializer().forceStart(svc, town, svc.ticks());
                    note("town = " + town.name + " (" + town.id + ") of nation " + town.nation + ", forceStart: " + r);
                    check("started".equals(r), "founding did not start: " + r);
                    stage = Stage.WAIT_TOWN;
                    stageStart = level.getGameTime();
                }
                case WAIT_TOWN -> {
                    if (town.state != SettlementState.REAL)
                    {
                        check(level.getGameTime() - stageStart <= 20000, "town not founded after 20000 ticks, state " + town.state + ", blocked "
                            + town.blockedReason);
                        return;
                    }
                    townColony = RealColonies.colony(town);
                    check(townColony != null, "the town has no colony");
                    stage = Stage.DIPLOMACY;
                }
                case DIPLOMACY -> {
                    diplomacy(svc);
                    stage = Stage.DONE;
                    release();
                    NationsGameTests.undrive(this);
                    note("PASSED");
                }
                default -> {
                }
            }
        }

        // ------------------------------------------------------------------------------------------------ the scenario

        private void diplomacy(final NationsService svc)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final DiplomacyService dip = svc.diplomacy();
            final ResourceLocation dim = level.dimension().location();
            final Nation ai = state.nation(town.nation);
            check(ai != null && ai.isAi(), "the town has no AI nation");

            // 1. A player colony made without MineColonies' founding screen (so no ColonyCreatedModEvent): opening the
            //    Nations page must record it as a player nation.
            forceLoad(PX, PZ, 5);
            player = QuietPlayer.create(level, "CNEnvoy");
            final String uuid = player.getStringUUID();
            final UUID id = player.getUUID();
            home = IColonyManager.getInstance().createColony(level, new BlockPos(PX, TerrainProbe.baseHeight(level, PX, PZ), PZ), player, "Testhold",
                townColony.getStructurePack());
            check(home != null, "the player colony was not created");
            home.getPackageManager().removeImportantColonyPlayer(player);
            home.getPackageManager().removeCloseSubscriber(player);
            NationsViewPayload view = dip.view(player, home.getID(), dim, "open");
            final List<Nation> mine = Diplomacy.nationsOf(state, uuid);
            check(view != null && mine.size() == 1, "the page did not register the colony as one player nation: " + mine.size());
            final Nation self = mine.get(0);
            final Settlement homeS = state.settlement(self.capital);
            check(homeS != null && homeS.playerOwned && homeS.colonyId == home.getID(), "the player nation's capital is not the colony");
            check(actions(view.left()).stream().noneMatch(a -> a.startsWith("nation:")), "a nation is listed before any was met: " + actions(view.left()));
            final ServerPlayer stranger = QuietPlayer.create(level, "CNStranger");
            final NationsViewPayload denied = dip.view(stranger, home.getID(), dim, "open");
            check(denied != null && actions(denied.left()).isEmpty() && actions(denied.right()).isEmpty(), "a player without rank got buttons");
            check(dip.view(player, townColony.getID(), dim, "open").right().isEmpty(), "the AI colony's own town hall offered diplomacy");
            note("colony " + home.getID() + " is nation " + self.id + " (" + self.name + "); no nation known yet; a stranger gets: "
                + denied.status().getString());

            // 2. Meeting.
            dip.meetPlayer(player, uuid, ai, Diplomacy.MET);
            final Relation rel = state.relation(self.id, ai.id);
            check(rel != null, "no relation after meeting");
            check(ledgerKeys(state, self, ai).contains("colonynations.ledger.met"), "the meeting is not in the ledger: " + ledgerKeys(state, self, ai));
            view = dip.view(player, home.getID(), dim, "nation:" + ai.id);
            check(actions(view.left()).contains("nation:" + ai.id), "the met nation is not listed");
            check(actions(view.right()).stream().anyMatch(a -> a.startsWith("propose:" + ai.id)), "no proposal is offered to a nation just met: "
                + actions(view.right()));
            note("met " + ai.name + " (" + ai.government + ", " + ai.personalities + "): standing "
                + Diplomacy.view(state, self, ai, state.day).standing() + ", page offers " + actions(view.right()));

            // 3. Every treaty, proposed in person at opinion 100 and trust 100; the answer must match the formula.
            dip.adminSet(player, self, ai, 100.0, 100.0);
            final List<TreatyDef> order = new ArrayList<>(content.treaties.values());
            order.sort(Comparator.comparingInt((TreatyDef d) -> d.requiresTreaties.size()).thenComparingInt(d -> d.includes.size()));
            final List<String> signed = new ArrayList<>();
            for (final TreatyDef def : order)
            {
                final boolean accepted = proposeAndCheck(svc, self, ai, homeS, def);
                if (accepted)
                {
                    signed.add(def.id);
                }
            }
            check(signed.contains("open_borders") && signed.contains("non_aggression"), "open borders and non-aggression were not both signed: " + signed);
            check(!signed.contains("marriage_alliance"), "a marriage alliance was signed without Colony Relations");

            // 4. Open borders: Friend rank in the AI colony.
            final IPermissions perms = townColony.getPermissions();
            check(perms.getRank(id).getId() == perms.getRankFriend().getId(), "open borders did not give the Friend rank in the AI colony");
            check(town.bordersOpenTo.contains(uuid), "the town did not record whose rank it raised");

            // 5. The page after signing, and the packet through its codec.
            view = dip.view(player, home.getID(), dim, "nation:" + ai.id);
            final List<Treaty> active = Treaties.between(state, self.id, ai.id, state.day);
            for (final Treaty t : active)
            {
                check(actions(view.right()).contains("confirmbreak:" + t.id), "no Break button for " + t.type);
            }
            final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            NationsViewPayload.CODEC.encode(buf, view);
            final int bytes = buf.readableBytes();
            final NationsViewPayload back = NationsViewPayload.CODEC.decode(buf);
            check(back.colonyId() == view.colonyId() && back.left().size() == view.left().size() && back.right().size() == view.right().size()
                && actions(back.right()).equals(actions(view.right()))
                && back.right().get(0).text().getString().equals(view.right().get(0).text().getString()), "the page changed in transit");
            note("signed " + signed + "; Friend rank in colony " + townColony.getID() + "; page: " + view.left().size() + " + " + view.right().size()
                + " rows, " + bytes + " bytes");

            // 6. Breaking, through the page (confirm first). Alliance first, then non-aggression: the defensive pact must lapse.
            final int brokenBefore = self.treatiesBroken;
            int broken = 0;
            for (final String type : List.of("alliance", "non_aggression", "defensive_pact", "open_borders", "trade_agreement", "research_exchange",
                Subordination.TRIBUTE))
            {
                final Treaty t = find(state, self, ai, type);
                if (t == null)
                {
                    continue;
                }
                final TreatyDef def = content.treaties.get(type);
                final double trustBefore = rel.trust;
                check(actions(dip.view(player, home.getID(), dim, "confirmbreak:" + t.id).right()).contains("break:" + t.id), "no confirmation for " + type);
                final NationsViewPayload after = dip.view(player, home.getID(), dim, "break:" + t.id);
                check(Treaties.find(state, t.id) == null, type + " is still there after breaking it");
                final double want = Math.max(0, trustBefore + def.breakTrust);
                check(Math.abs(rel.trust - want) < 1e-6, type + ": trust " + rel.trust + " after breaking, expected " + want);
                broken++;
                note("broke " + type + ": trust " + trustBefore + " -> " + rel.trust + ", opinion " + Diplomacy.view(state, self, ai, state.day).opinion()
                    + ", page says: " + after.status().getString());
                if (type.equals("non_aggression"))
                {
                    check(find(state, self, ai, "defensive_pact") == null, "the defensive pact outlived non-aggression");
                }
            }
            check(self.treatiesBroken == brokenBefore + broken, "treatiesBroken " + self.treatiesBroken + ", expected " + (brokenBefore + broken));
            check(Treaties.between(state, self.id, ai.id, state.day).isEmpty(), "treaties left after breaking all");
            check(perms.getRank(id).getId() == perms.getRankNeutral().getId(), "the Friend rank was not taken back");
            check(!town.bordersOpenTo.contains(uuid), "the town still lists the player as let in");
            check(ai.treatiesBroken == 0, "the AI nation was blamed for the player's breaks");

            // 7. An envoy from the town hall.
            dip.adminSet(player, self, ai, 100.0, 100.0);
            final TreatyDef nap = content.treaties.get("non_aggression");
            final boolean napExpected = Diplomacy.evaluate(state, content, self, ai, nap, state.day, NationsConfig.AGGRESSIVENESS.get(),
                DiplomacyService::modLoaded, null).accepted();
            final NationsViewPayload sent = dip.view(player, home.getID(), dim, "propose:" + ai.id + ":non_aggression");
            final Envoy envoy = Envoys.onTheRoad(state, self.id, ai.id);
            check(envoy != null && envoy.kind == Envoy.Kind.PROPOSE && "non_aggression".equals(envoy.treaty), "no envoy on the road: "
                + sent.status().getString());
            check(find(state, self, ai, "non_aggression") == null, "signed before the envoy arrived");
            final double distance = DiplomacyService.distance(homeS, state.settlement(ai.capital));
            final int wantDays = Envoys.travelDays(distance, NationsConfig.CARAVAN_BLOCKS_PER_DAY.get())
                + Envoys.deliberation(content.governments.get(ai.government));
            check(envoy.answerDay - envoy.sentDay == wantDays, "answer after " + (envoy.answerDay - envoy.sentDay) + " days, expected " + wantDays);
            envoy.lost = false; // the 2% road risk is rolled when the envoy leaves; the test wants this one to arrive
            dip.view(player, home.getID(), dim, "propose:" + ai.id + ":open_borders");
            check(state.envoys.size() == 1, "a second envoy left while one was on the road");
            check(actions(dip.view(player, home.getID(), dim, "nation:" + ai.id).right()).stream().noneMatch(a -> a.startsWith("propose:")),
                "the page offers proposals while an envoy is on the road");
            if (wantDays > 1)
            {
                svc.advanceDays(wantDays - 1);
                check(find(state, self, ai, "non_aggression") == null && state.envoys.size() == 1, "the envoy was answered a day early");
            }
            svc.advanceDays(1);
            check(state.envoys.isEmpty(), "the envoy is still on the road after " + wantDays + " days");
            check((find(state, self, ai, "non_aggression") != null) == napExpected, "the envoy's proposal: signed "
                + (find(state, self, ai, "non_aggression") != null) + ", expected " + napExpected);
            check(napExpected, "non-aggression was refused at opinion 100 and trust 100");
            note("envoy: " + Math.round(distance) + " blocks, answer after " + wantDays + " day(s), non-aggression signed on day " + state.day);

            // 8. A lost envoy carrying a gift.
            player.getInventory().add(new ItemStack(Items.EMERALD, 8));
            final NationsViewPayload g = dip.view(player, home.getID(), dim, "gift:" + ai.id + ":8");
            final Envoy gift = Envoys.onTheRoad(state, self.id, ai.id);
            check(gift != null && gift.kind == Envoy.Kind.GIFT && gift.amount == 8, "no gift envoy: " + g.status().getString());
            check(player.getInventory().countItem(Items.EMERALD) == 0, "the gift was not taken from the inventory");
            gift.lost = true;
            svc.advanceDays((int) (gift.arriveDay - state.day));
            check(state.envoys.isEmpty(), "the lost envoy is still listed");
            check(ledgerKeys(state, self, ai).get(0).equals("colonynations.ledger.envoy_lost"), "the loss is not the newest ledger line: "
                + ledgerKeys(state, self, ai));
            check(rel.modifiers.stream().noneMatch(m -> m.reason.equals(Diplomacy.GIFT_REASON)), "a lost gift still improved the opinion");

            // 9. A gift in person, and one the player cannot pay for.
            player.getInventory().add(new ItemStack(Items.EMERALD, 24));
            dip.act(player, self, homeS, "gift:" + ai.id + ":24", true);
            final OpinionModifier gm = rel.modifiers.stream().filter(m -> m.reason.equals(Diplomacy.GIFT_REASON)).findFirst().orElse(null);
            check(gm != null && Math.abs(gm.amount - Diplomacy.giftOpinion(24)) < 1e-9, "gift of 24: modifier " + (gm == null ? "none" : gm.amount)
                + ", expected " + Diplomacy.giftOpinion(24));
            check(player.getInventory().countItem(Items.EMERALD) == 0, "the in-person gift was not taken from the inventory");
            final String poor = dip.act(player, self, homeS, "gift:" + ai.id + ":64", true).getString();
            check(Math.abs(gm.amount - Diplomacy.giftOpinion(24)) < 1e-9 && rel.modifiers.stream().filter(m -> m.reason.equals(Diplomacy.GIFT_REASON)).count() == 1,
                "a gift without the emeralds counted");
            note("gifts: lost envoy cost 8 emeralds for nothing; 24 in person gave +" + gm.amount + "; without emeralds: " + poor);

            // 10. Renewal inside the last 10 days, then expiry as a kept agreement.
            final Treaty treaty = find(state, self, ai, "non_aggression");
            final long oldExpiry = treaty.expiresDay;
            svc.advanceDays((int) (treaty.expiresDay - 8 - state.day));
            check(find(state, self, ai, "non_aggression") == treaty, "non-aggression ended before its last day");
            final boolean renewExpected = Diplomacy.evaluate(state, content, self, ai, nap, state.day, NationsConfig.AGGRESSIVENESS.get(),
                DiplomacyService::modLoaded, treaty).accepted();
            final String renewText = dip.act(player, self, homeS, "renew:" + treaty.id, true).getString();
            check((treaty.expiresDay == oldExpiry + nap.durationDays) == renewExpected, "renewal: expiry " + oldExpiry + " -> " + treaty.expiresDay
                + ", expected renewed = " + renewExpected);
            final int keptBefore = self.treatiesKept;
            svc.advanceDays((int) (treaty.expiresDay - state.day));
            check(Treaties.find(state, treaty.id) == null, "the treaty is still listed after its last day");
            check(self.treatiesKept == keptBefore + 1 && ledgerKeys(state, self, ai).contains("colonynations.ledger.expired"),
                "expiry did not count as a kept agreement");
            note("renewal: " + renewText + " (expiry day " + oldExpiry + " -> " + treaty.expiresDay + "); ended on day " + state.day + ", kept "
                + self.treatiesKept);

            // 11. Hostility: withdrawal, embargo, refusal, and the embargo lifted.
            dip.adminSet(player, self, ai, 100.0, 100.0);
            dip.act(player, self, homeS, "propose:" + ai.id + ":open_borders", true);
            check(find(state, self, ai, "open_borders") != null && perms.getRank(id).getId() == perms.getRankFriend().getId(),
                "open borders could not be signed again");
            dip.adminSet(player, self, ai, -100.0, null);
            svc.advanceDays(1);
            check(Treaties.between(state, self.id, ai.id, state.day).isEmpty(), "the AI kept a treaty with a nation it is hostile to");
            check(rel.embargo, "no embargo at Hostile");
            check(perms.getRank(id).getId() == perms.getRankNeutral().getId(), "the Friend rank outlived the withdrawn treaty");
            final String refusal = dip.act(player, self, homeS, "propose:" + ai.id + ":non_aggression", true).getString();
            final LedgerEntry last = Ledger.read(state, self.id, ai.id, 1).get(0);
            check(find(state, self, ai, "non_aggression") == null && last.key.equals("colonynations.ledger.refused")
                && last.args.contains(Ledger.key(ProposalEvaluator.Reason.EMBARGO.key)), "an embargoed proposal was not refused for the embargo: "
                + last.key + " " + last.args);
            dip.adminSet(player, self, ai, 0.0, null);
            svc.advanceDays(1);
            check(!rel.embargo, "the embargo was not lifted at Neutral");
            note("hostility: treaties withdrawn, embargo declared, proposal refused (" + refusal + "), embargo lifted at "
                + Diplomacy.view(state, self, ai, state.day).standing());
        }

        /** Proposes {@code def} in person and checks the answer against the formula, recomputed from the datapack. */
        private boolean proposeAndCheck(final NationsService svc, final Nation self, final Nation ai, final Settlement homeS, final TreatyDef def)
        {
            final WorldState state = svc.state();
            final Content content = svc.content();
            final long day = state.day;
            final Diplomacy.View v = Diplomacy.view(state, self, ai, day);
            final ProposalEvaluator.Result expected = Diplomacy.evaluate(state, content, self, ai, def, day, NationsConfig.AGGRESSIVENESS.get(),
                DiplomacyService::modLoaded, null);
            final String formula;
            if (expected.utility() <= -100 && expected.terms() == 0 && expected.relation() == 0)
            {
                formula = "not allowed (" + expected.reason() + ")";
            }
            else
            {
                double terms = 0;
                for (final Map.Entry<String, Double> f : def.factors.entrySet())
                {
                    double w = 1;
                    for (final String p : ai.personalities)
                    {
                        final PersonalityDef pd = content.personalities.get(p);
                        if (pd != null)
                        {
                            w *= pd.values.getOrDefault(f.getKey(), 1.0);
                        }
                    }
                    terms += f.getValue() * w;
                }
                // Balance of Power Phase 3c (docs/power/design.md section 14.2): a treaty of submission adds the lord's
                // or the payer's value
                terms += Subordination.value(state, content, ai, self, def);
                // ... and goals, shared threats and strategies (Phase 3b, design 13.3; a runaway leader, D-P40) as Diplomacy.evaluate adds them
                terms += com.aexm.colonynations.faction.Goals.treatyValue(state, content, ai, self)
                    + com.aexm.colonynations.power.strategy.StrategyEffects.treatyValue(state, content, ai, self, def);
                final GovernmentDef gov = content.governments.get(ai.government);
                final double threshold = (gov == null ? 6.0 : gov.acceptanceThreshold) * NationsConfig.AGGRESSIVENESS.get();
                final double relation = 0.25 * v.opinion() + 0.15 * (v.trust() - 50);
                final double needs = def.factors.containsKey("trade") || def.factors.containsKey("aid")
                    ? 8 * Math.max(0, Math.min(1, Diplomacy.neediest(state, ai))) : 0;
                final double risk = def.risk * (100 - v.trust()) / 100.0;
                final double u = terms + relation + needs - risk - threshold;
                check(Math.abs(u - expected.utility()) < 0.011, def.id + ": the answer's score is " + expected.utility() + ", the formula gives " + u);
                check(expected.accepted() == (u >= 0), def.id + ": accepted " + expected.accepted() + " at score " + u);
                formula = String.format(Locale.ROOT, "U %.2f = terms %.2f + relation %.2f + needs %.2f - risk %.2f - threshold %.2f", u, terms,
                    relation, needs, risk, threshold);
            }
            final String said = svc.diplomacy().act(player, self, homeS, "propose:" + ai.id + ":" + def.id, true).getString();
            final boolean has = find(state, self, ai, def.id) != null;
            check(has == expected.accepted(), def.id + ": signed " + has + ", but the formula says " + expected.accepted() + " (" + expected.reason() + ")");
            note("propose " + def.id + ": " + (has ? "signed" : "refused") + ", " + formula + "; they said: " + said);
            return has;
        }

        private static Treaty find(final WorldState state, final Nation self, final Nation ai, final String type)
        {
            for (final Treaty t : Treaties.between(state, self.id, ai.id, state.day))
            {
                if (t.type.equals(type))
                {
                    return t;
                }
            }
            return null;
        }

        private static List<String> actions(final List<NationsViewPayload.Row> rows)
        {
            return rows.stream().map(NationsViewPayload.Row::action).filter(a -> !a.isEmpty()).toList();
        }

        /** Ledger keys of the player nation's entries with the AI nation, newest first. */
        private static List<String> ledgerKeys(final WorldState state, final Nation self, final Nation ai)
        {
            return Ledger.read(state, self.id, ai.id, 50).stream().map(e -> e.key).toList();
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
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
        }
    }

    /** Phase 3 exit criteria: sign and break each treaty in game; the AI's answers match the formulas. */
    @GameTest(template = "empty", timeoutTicks = 100000, batch = "colonynations_phase3")
    public static void diplomacyLifecycle(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Scenario sc = new Scenario(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(100000);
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
