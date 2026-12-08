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
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.War;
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
import java.util.List;
import java.util.Set;

/**
 * Realm Ledger (spec 09) Phase 3a on the real server (docs/ledger/roadmap.md, Phase 3a exit): III. Government, V. War
 * and II. Settlements. A {@link QuietPlayer} founds a real colony (so the book can speak through its Town Hall) and its
 * faction is at war with a met AI faction and with one it never met. In one tick:
 * <ol>
 *   <li>Every page of the three chapters (and the Treasury and Markets pages they link to) builds without an error line,
 *       under 32 KB, and every link on it resolves.</li>
 *   <li>The Government cover is the Town Hall's Government page with its menu as links to Ledger pages.</li>
 *   <li>War's cover lists both wars; the met enemy is named and linked to its Talks page, the unmet one is not named.</li>
 *   <li>A Government page runs only "gov:" actions: any other request sent through it is ignored.</li>
 *   <li>The capital page (Settlements) shows the Capitals core buildings view.</li>
 *   <li>A player without a faction gets the "no faction" line, not another faction's pages.</li>
 * </ol>
 * Everything added is removed again. Lines starting with {@code [colonynations-test] ledger townhall} tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerTownHallGameTests
{
    private static final int X = 720_000;
    private static final int Z = -30_000;

    private LedgerTownHallGameTests()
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
        ColonyNations.LOGGER.info("[colonynations-test] ledger townhall: {}", line);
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
        n.leaderSeed = 0x3456_789AL;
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
    public static void ledgerGovernmentWarAndSettlementPages(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        final WorldState state = svc.state();
        final long nextId = state.nextId;
        final ServerPlayer player = QuietPlayer.create(level, "CNLedgerHall");
        final ServerPlayer stranger = QuietPlayer.create(level, "CNLedgerStranger");
        final List<long[]> forced = new ArrayList<>();
        final List<String> addedNations = new ArrayList<>();
        final List<String> addedSettlements = new ArrayList<>();
        final List<War> addedWars = new ArrayList<>();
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
            colony = IColonyManager.getInstance().createColony(level, home, player, "Ledger Hall", "Caledonia");
            check(colony != null, "the colony was not created");
            MineColoniesHooks.registerPlayerColony(svc, colony);
            final Settlement capital = PlayerNations.find(state, level.dimension().location().toString(), colony.getID());
            check(capital != null && capital.playerOwned, "the colony was not recorded as a player colony");
            own = capital.nation;
            final Nation n = state.nation(own);
            check(n != null, "no faction for the colony");
            final Nation met = ai(state, "cnlh_met", "Westermark", "Adelheid", "cnlh_s1", X + 600);
            final Nation unknown = ai(state, "cnlh_unknown", "Dunkelried", "Gerlinde", "cnlh_s2", X + 1600);
            addedNations.addAll(List.of(met.id, unknown.id));
            addedSettlements.addAll(List.of("cnlh_s1", "cnlh_s2"));
            Diplomacy.learn(met, player.getStringUUID(), Diplomacy.MET);
            for (final Nation enemy : List.of(met, unknown))
            {
                final War w = new War();
                w.id = "cnlh_war_" + enemy.id;
                w.attacker = enemy.id;
                w.defender = own;
                w.goal = "tribute";
                w.startDay = state.day;
                state.wars.add(w);
                addedWars.add(w);
            }

            // 1. Every page of the three chapters builds and its links resolve.
            final Set<Chapter> chapters = Set.of(Chapter.GOVERNMENT, Chapter.WAR, Chapter.SETTLEMENTS, Chapter.ECONOMY);
            int built = 0;
            for (final LedgerApi.PageDef d : LedgerApi.pages())
            {
                if (!chapters.contains(d.chapter()))
                {
                    continue;
                }
                final String entity = "appoint".equals(d.page()) ? "leader" : "confirm".equals(d.page()) ? "monarchy" : "";
                final String t = text(page(level, player, new LinkId(d.chapter(), d.page(), entity), ""));
                check(!t.contains("colonynations.ledger.townhall.no_colony"), d.key() + " did not find the player's colony");
                check(!t.contains("Gerlinde") && !t.contains("Dunkelried"), d.key() + " names the unmet faction");
                built++;
            }
            check(built >= 15, "only " + built + " Phase 3a pages registered");
            note(built + " pages of Government, War, Settlements and Economy built, links resolve");

            // 2. The Government cover carries the bookmark's menu as links.
            final PageSnapshot gov = page(level, player, LinkId.cover(Chapter.GOVERNMENT), "");
            final long menuLinks = gov.blocks().stream().filter(b -> b.hasLink() && b.link().startsWith("government/")).count();
            check(menuLinks >= 1, "the Government cover has no links to Government pages: " + text(gov));
            note("Government cover: " + gov.blocks().size() + " lines, " + menuLinks + " links to Government pages");

            // 3. War.
            final String war = text(page(level, player, LinkId.cover(Chapter.WAR), ""));
            check(war.contains("Westermark") && war.contains("diplomacy/talks/" + met.id), "the met enemy is not named and linked: " + war);
            check(!war.contains("Dunkelried") && !war.contains(unknown.id) && war.contains("colonynations.panel.unknown_faction"),
                "the unmet enemy is named or missing: " + war);
            note("War cover: 2 wars, the unmet enemy unnamed");

            // 4. Only "gov:" actions run through a Government page.
            final int relationsBefore = state.relations.size();
            final PageSnapshot forged = page(level, player, LinkId.cover(Chapter.GOVERNMENT), "gift:" + met.id + ":64");
            check(state.relations.size() == relationsBefore && text(forged).equals(text(gov)), "a non-Government action ran through a Government page");
            note("a forged non-gov action was ignored");

            // 4b. Phase 3a part 2: the capital page (Capitals' core buildings view) is reached from II. Settlements.
            final String cap = text(page(level, player, new LinkId(Chapter.SETTLEMENTS, "capital", ""), ""));
            check(cap.contains("colonynations.core.") && !cap.contains("colonynations.panel.not_met"), "the capital page: " + cap);
            note("capital page shows the core buildings view");

            // 5. A player without a faction.
            final String none = text(page(level, stranger, LinkId.cover(Chapter.GOVERNMENT), ""));
            check(none.contains("colonynations.ledger.realm.no_faction"), "a player without a faction got: " + none);
            note("PASSED");
        }
        finally
        {
            state.wars.removeAll(addedWars);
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
