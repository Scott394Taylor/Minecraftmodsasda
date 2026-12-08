package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.imc.LedgerImc;
import com.aexm.colonynations.ledger.pages.TownHallLinks;
import com.aexm.colonynations.ledger.pages.HutPages;
import com.aexm.colonynations.ledger.book.HutAction;
import com.aexm.colonynations.clergy.ClergyBuildings;
import com.aexm.colonynations.religion.Temples;
import com.ldtteam.structurize.api.RotationMirror;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/**
 * Realm Ledger (spec 09) Phase 3b on the real server (docs/ledger/roadmap.md, Phase 3b exit; design section 13):
 * VI. Territory, VII. Economy, VIII. Faith, and the IMC route that IX. Logistics and X. People take. A
 * {@link QuietPlayer} founds a real colony (the book speaks through its Town Hall); one AI faction is met, one never
 * met. In one tick:
 * <ol>
 *   <li>Every page of Territory, Economy and Faith builds without an error line, under 32 KB, every link resolves, and
 *       no page names the unmet faction or carries its id.</li>
 *   <li>Every button on those pages is a link, the book's own map button, or an action of the bookmark the page comes
 *       from (no button that would do nothing).</li>
 *   <li>The Faith cover carries the Religion bookmark's menu as links; an action that is not the Religion bookmark's is
 *       ignored there; the Economy cover links Treasury, Markets and the faction's economy.</li>
 *   <li>The Territory cover has the map button.</li>
 *   <li>A page registered over IMC (method ledger_register) builds with the player's context, keeps its link and
 *       action, drops a bad link and a client action; a second page with the same id and a page for a Colony Nations
 *       chapter are refused.</li>
 * </ol>
 * Everything added is removed again. Lines starting with {@code [colonynations-test] ledger chapters} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerChaptersGameTests
{
    private static final int X = 728_000;
    private static final int Z = -30_000;
    /** Actions the Phase 3b pages may carry: the bookmarks' own actions and the book's map button. */
    private static final Pattern ACTIONS = Pattern.compile(
        "^(gov:|rel:setpolicy:|rel:convert:|buy:|sell:|contract:|cancel:|barter:|project:|pfund:|paccept:|pdecline:|pleave:|pdraw:|client:territory_map$).*");

    private LedgerChaptersGameTests()
    {
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] ledger chapters: {}", line);
    }

    private static String describe(final Component c)
    {
        return c.getString() + " " + c;
    }

    private static String text(final PageSnapshot p)
    {
        final StringBuilder sb = new StringBuilder(describe(p.title())).append('|').append(describe(p.status()));
        for (final LedgerBlock b : p.blocks())
        {
            sb.append('|').append(describe(b.text())).append('|').append(b.link()).append('|').append(b.action());
        }
        return sb.toString();
    }

    private static Nation ai(final WorldState state, final String id, final String name, final String leader, final String sid, final int x)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        n.leaderName = leader;
        n.government = "polis";
        n.leaderSeed = 0x4567_89ABL;
        final Settlement s = new Settlement();
        s.id = sid;
        s.nation = id;
        s.name = name + " Hall";
        s.x = x;
        s.z = Z;
        s.population = 25;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(sid);
        n.capital = sid;
        state.nations.put(id, n);
        state.settlements.put(sid, s);
        return n;
    }

    private static PageSnapshot page(final ServerLevel level, final ServerPlayer player, final LinkId link, final String action)
    {
        final PageSnapshot page = LedgerPages.build(player, link, action);
        final int bytes = LedgerPages.bytes(page, level.registryAccess());
        check(bytes <= PageSnapshot.MAX_BYTES, link + " is " + bytes + " bytes");
        check(!text(page).contains("colonynations.ledger.page.failed"), link + " failed to build");
        for (final LedgerBlock b : page.blocks())
        {
            if (b.hasLink())
            {
                final LinkId to = LinkId.parse(b.link());
                check(to != null && (LinkId.CONTENTS.equals(to) || LedgerApi.page(to) != null), link + " links to " + b.link() + ", which no page serves");
            }
        }
        return page;
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_ledger")
    public static void ledgerTerritoryEconomyFaithAndImcPages(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        final WorldState state = svc.state();
        final long nextId = state.nextId;
        final ServerPlayer player = QuietPlayer.create(level, "CNLedgerChapters");
        final List<long[]> forced = new ArrayList<>();
        final List<String> addedNations = new ArrayList<>();
        final List<String> addedSettlements = new ArrayList<>();
        final List<String> imcPages = new ArrayList<>();
        IColony colony = null;
        String own = null;
        try
        {
            for (int dx = -1; dx <= 1; dx++)
            {
                for (int dz = -1; dz <= 1; dz++)
                {
                    level.setChunkForced((X >> 4) + dx, (Z >> 4) + dz, true);
                    forced.add(new long[] {(X >> 4) + dx, (Z >> 4) + dz});
                }
            }
            final BlockPos home = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, home, player, "Ledger Chapters", "Caledonia");
            check(colony != null, "the colony was not created");
            MineColoniesHooks.registerPlayerColony(svc, colony);
            final Settlement capital = PlayerNations.find(state, level.dimension().location().toString(), colony.getID());
            check(capital != null && capital.playerOwned, "the colony was not recorded as a player colony");
            own = capital.nation;
            check(state.nation(own) != null, "no faction for the colony");
            final Nation met = ai(state, "cnlc_met", "Ostermark", "Hedwig", "cnlc_s1", X + 600);
            final Nation unknown = ai(state, "cnlc_unknown", "Schattental", "Walburga", "cnlc_s2", X + 1600);
            addedNations.addAll(List.of(met.id, unknown.id));
            addedSettlements.addAll(List.of("cnlc_s1", "cnlc_s2"));
            Diplomacy.learn(met, player.getStringUUID(), Diplomacy.MET);

            // 1 and 2. Every page of the three chapters builds, links resolve, nothing of the unmet faction, no dead button.
            final Set<Chapter> chapters = Set.of(Chapter.TERRITORY, Chapter.ECONOMY, Chapter.FAITH);
            int built = 0;
            for (final LedgerApi.PageDef d : LedgerApi.pages())
            {
                if (!chapters.contains(d.chapter()))
                {
                    continue;
                }
                final PageSnapshot p = page(level, player, new LinkId(d.chapter(), d.page(), ""), "");
                final String t = text(p);
                check(!t.contains("Walburga") && !t.contains("Schattental") && !t.contains(unknown.id), d.key() + " shows the unmet faction: " + t);
                for (final LedgerBlock b : p.blocks())
                {
                    check(!b.hasAction() || ACTIONS.matcher(b.action()).matches(), d.key() + " has a button that would do nothing: " + b.action());
                }
                built++;
            }
            check(built >= 17, "only " + built + " pages in Territory, Economy and Faith");
            note(built + " pages of Territory, Economy and Faith built, links resolve, every button works");

            // 3. Faith and Economy covers.
            final PageSnapshot faith = page(level, player, LinkId.cover(Chapter.FAITH), "");
            final long faithLinks = faith.blocks().stream().filter(b -> b.hasLink() && b.link().startsWith("faith/")).count();
            check(faithLinks >= 5, "the Faith cover has " + faithLinks + " links to Faith pages: " + text(faith));
            final PageSnapshot forged = page(level, player, LinkId.cover(Chapter.FAITH), "gift:" + met.id + ":64");
            check(text(forged).equals(text(faith)), "a non-Religion action ran through a Faith page");
            final String economy = text(page(level, player, LinkId.cover(Chapter.ECONOMY), ""));
            check(economy.contains("economy/treasury") && economy.contains("economy/markets") && economy.contains("realm/economy"),
                "the Economy cover misses its links: " + economy);
            note("Faith cover: " + faithLinks + " menu links, a forged action ignored; Economy cover links Treasury, Markets, faction economy");

            // 4. Territory cover.
            final PageSnapshot territory = page(level, player, LinkId.cover(Chapter.TERRITORY), "");
            check(territory.blocks().stream().anyMatch(b -> LedgerBlock.TERRITORY_MAP.equals(b.action())), "the Territory cover has no map button");
            note("Territory cover: " + territory.blocks().size() + " lines with the map button");

            // 5. IMC.
            final Map<String, String> seen = new HashMap<>();
            final BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>> provider = (who, ctx) -> {
                seen.putAll(ctx);
                seen.put("player", who.getStringUUID());
                return List.of(
                    Map.of("text", Component.literal("cnlc entity " + ctx.get("entity") + " action " + ctx.get("action")), "style", 1),
                    Map.of("text", "colonynations.ledger.chapter.diplomacy", "link", "diplomacy/cover"),
                    Map.of("text", Component.literal("cnlc ping"), "action", "ping", "label", Component.literal("Ping")),
                    Map.of("text", Component.literal("cnlc bad link"), "link", "nowhere/at/all"),
                    Map.of("text", Component.literal("cnlc sneaky"), "action", "client:territory_map"),
                    Map.of("style", 2));
            };
            final Map<String, Object> payload = new HashMap<>();
            payload.put("api", 1);
            payload.put("chapter", "people");
            payload.put("page", "cnlc_imc");
            payload.put("title", Component.literal("cnlc title"));
            payload.put("provider", provider);
            final String key = LedgerImc.accept("cntest", payload);
            check("people/cnlc_imc".equals(key), "the IMC page was not registered: " + key);
            imcPages.add(key);
            check(LedgerImc.accept("cntest2", payload) == null, "a second page with the same id was accepted");
            final Map<String, Object> taken = new HashMap<>(payload);
            taken.put("chapter", "government");
            taken.put("page", "cnlc_imc2");
            check(LedgerImc.accept("cntest", taken) == null, "a page for a Colony Nations chapter was accepted");
            final PageSnapshot imc = page(level, player, new LinkId(Chapter.PEOPLE, "cnlc_imc", "42"), "ping");
            final String it = text(imc);
            check(it.contains("cnlc title") && it.contains("cnlc entity 42 action ping"), "the IMC page lost its title or context: " + it);
            check(own.equals(seen.get("faction")) && player.getStringUUID().equals(seen.get("player")) && seen.containsKey("day"),
                "the IMC provider got the wrong context: " + seen);
            check(imc.blocks().size() == 5, "the block without text was not dropped: " + it);
            check(imc.blocks().get(1).link().equals("diplomacy/cover") && imc.blocks().get(2).action().equals("ping")
                && !imc.blocks().get(3).hasLink() && !imc.blocks().get(4).hasAction(), "IMC blocks were not read as the contract says: " + it);
            note("IMC page people/cnlc_imc built with the player's context; bad link and client action dropped; duplicate and closed chapter refused");
            // 6. Phase 3c part 1: the Town Hall bookmark windows link to their pages in the book.
            final Map<String, String> expected = new java.util.LinkedHashMap<>();
            expected.put("gov", "government/cover");
            expected.put("gov:council", "government/council");
            expected.put("gov:treasury", "economy/treasury");
            expected.put("rel", "faith/cover");
            expected.put("rel:customs", "faith/customs");
            expected.put("out", "settlements/outposts");
            expected.put("open", "diplomacy/cover");
            expected.put("board", "economy/trade");
            expected.put("pboard", "economy/projects");
            expected.put("nation:" + met.id, "diplomacy/talks/" + met.id);
            for (final Map.Entry<String, String> e : expected.entrySet())
            {
                final String link = TownHallLinks.linkFor(e.getKey());
                check(e.getValue().equals(link), "the bookmark request " + e.getKey() + " links to " + link + ", not " + e.getValue());
                check(LedgerApi.page(LinkId.parse(link)) != null, link + " is served by no page");
            }
            final com.aexm.colonynations.network.NationsViewPayload raw = svc.diplomacy().view(player, colony.getID(), level.dimension().location(), "gov:council");
            check(raw != null && raw.left().stream().noneMatch(r -> r.action().startsWith(TownHallLinks.PREFIX)), "the book's own path carries a book row");
            final com.aexm.colonynations.network.NationsViewPayload window = TownHallLinks.decorate(raw, "gov:council");
            check(window.left().size() == raw.left().size() + 1 && (TownHallLinks.PREFIX + "government/council").equals(window.left().get(0).action()),
                "the Government window's first row does not open the book at government/council");
            note("Town Hall bookmarks link to " + expected.size() + " book pages; the window's first row opens the book");

            // 7. Phase 3c part 2: the Buildings page lists the colony's huts with the hut button; a stranger sees none.
            final int hx = X + 8;
            final int hz = Z + 4;
            final BlockPos hutPos = new BlockPos(hx, TerrainProbe.baseHeight(level, hx, hz), hz);
            final var hutBlock = ClergyBuildings.TEMPLE_BLOCK.get();
            final BlockState hutState = hutBlock.defaultBlockState();
            level.setBlock(hutPos, hutState, 3);
            hutBlock.onBlockPlacedByBuildTool(level, hutPos, hutState, player, new ItemStack(hutBlock), RotationMirror.NONE,
                Temples.PACK_NAMES.get("valeborn"), Temples.path("parish_church", 1));
            check(colony.getServerBuildingManager().getBuilding(hutPos) != null, "the test hut did not register");
            final String dim = level.dimension().location().toString();
            final String colonyLink = Chapter.SETTLEMENTS.id() + "/" + HutPages.PAGE + "/" + HutPages.entity(colony.getID(), dim);
            final PageSnapshot list = page(level, player, new LinkId(Chapter.SETTLEMENTS, HutPages.PAGE, ""), "");
            check(list.blocks().stream().anyMatch(b -> colonyLink.equals(b.link())), "the Buildings list does not link to the colony: " + text(list));
            final PageSnapshot cover = page(level, player, LinkId.cover(Chapter.SETTLEMENTS), "");
            check(cover.blocks().stream().anyMatch(b -> b.hasLink() && b.link().startsWith(Chapter.SETTLEMENTS.id() + "/" + HutPages.PAGE)),
                "the Settlements cover does not link to the Buildings page");
            final PageSnapshot huts = page(level, player, LinkId.parse(colonyLink), "");
            final String want = new HutAction(colony.getID(), hutPos.getX(), hutPos.getY(), hutPos.getZ(), dim).encode();
            check(huts.blocks().stream().anyMatch(b -> want.equals(b.action()) && b.isClientAction()), "no hut button " + want + " on " + text(huts));
            final ServerPlayer stranger = QuietPlayer.create(level, "CNLedgerStranger");
            final PageSnapshot strangerPage = page(level, stranger, LinkId.parse(colonyLink), "");
            check(strangerPage.blocks().stream().noneMatch(LedgerBlock::hasAction) && text(strangerPage).contains("colonynations.ledger.huts.no_access"),
                "a stranger sees the colony's buildings: " + text(strangerPage));
            note("Buildings page: " + huts.blocks().size() + " lines, hut button " + want + "; a stranger sees none");
            note("PASSED");
        }
        finally
        {
            for (final String k : imcPages)
            {
                LedgerApi.removeForTest(k);
            }
            for (final String id : addedNations)
            {
                state.nations.remove(id);
            }
            for (final String id : addedSettlements)
            {
                state.settlements.remove(id);
            }
            if (colony != null)
            {
                try
                {
                    IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    note("could not delete colony " + colony.getID() + ": " + e);
                }
            }
            if (own != null)
            {
                final Nation n = state.nation(own);
                if (n != null)
                {
                    for (final String id : List.copyOf(n.settlements))
                    {
                        state.settlements.remove(id);
                    }
                }
                final String o = own;
                state.nations.remove(own);
                state.relations.values().removeIf(r -> o.equals(r.a) || o.equals(r.b));
                state.ledgers.remove(own);
            }
            state.nextId = nextId;
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            svc.markDirty();
        }
        helper.succeed();
    }
}
