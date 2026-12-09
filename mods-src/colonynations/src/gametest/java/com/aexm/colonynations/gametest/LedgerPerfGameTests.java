package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.book.SearchIndex;
import com.aexm.colonynations.ledger.pages.IndexPages;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Realm Ledger Phase 6 part 1 (docs/ledger/design.md section 22): the server side of the performance budgets
 * (design 8). A player in a faction that has met 40 AI factions of 3 settlements each opens every registered page
 * without an entity, the first 5 factions' pages, every index letter and a broad search. Each page is built in under
 * 50 ms (best of three builds, times the runner's speed factor; the spec's whole budget for opening the book is 100 ms) and arrives under
 * 32 KB (a larger one is trimmed, which is reported). The largest raw size and the slowest build are logged for the docs.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerPerfGameTests
{
    private static final String PREFIX = "cnlp_";
    private static final int FACTIONS = 40;

    private LedgerPerfGameTests()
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
        ColonyNations.LOGGER.info("[colonynations-test] ledger perf: {}", line);
    }

    private static final String[] NAMES = {"Aldmark", "Brennholt", "Corvayne", "Dunmere", "Eskaroth", "Falkenrath", "Greystrand", "Hollowmere",
        "Ironvale", "Jarnheim", "Kestrel Reach", "Lindqvist", "Marrowdeep", "Northwatch", "Oakhaven", "Pellsworth", "Quarrystone", "Ravenholm",
        "Stonebridge", "Thornwick"};

    private static String name(final int i)
    {
        return NAMES[i % NAMES.length] + (i < NAMES.length ? "" : " " + (i / NAMES.length + 1));
    }

    private static void setUp(final WorldState state, final String uuid)
    {
        final Nation own = new Nation();
        own.id = PREFIX + "own";
        own.name = "Perfholm";
        own.kind = NationKind.PLAYER;
        own.ownerUuid = uuid;
        own.government = "polis";
        own.members.put(uuid, FactionRank.SOVEREIGN);
        state.nations.put(own.id, own);
        for (int i = 0; i < FACTIONS; i++)
        {
            final Nation n = new Nation();
            n.id = PREFIX + i;
            n.name = name(i);
            n.kind = NationKind.AI;
            n.government = i % 2 == 0 ? "jarldom" : "polis";
            n.leaderName = "Leader " + name(i);
            for (int k = 0; k < 3; k++)
            {
                final Settlement s = new Settlement();
                s.id = n.id + "_s" + k;
                s.nation = n.id;
                s.name = name(i) + (k == 0 ? "" : " Ford " + k);
                s.x = 2_000_000 + i * 100;
                s.z = 2_000_000 + k * 100;
                s.population = 20 + k;
                state.settlements.put(s.id, s);
                n.settlements.add(s.id);
            }
            n.capital = n.id + "_s0";
            state.nations.put(n.id, n);
            Diplomacy.learn(n, uuid, Diplomacy.MET);
        }
    }

    private static void cleanUp(final WorldState state)
    {
        state.nations.keySet().removeIf(id -> id.startsWith(PREFIX));
        state.settlements.keySet().removeIf(id -> id.startsWith(PREFIX));
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_ledger")
    public static void ledgerPagesMeetTheServerBudgets(final GameTestHelper helper)
    {
        final ServerPlayer player = QuietPlayer.create(helper.getLevel(), "CNLedgerPerf");
        final WorldState state = NationsService.of(helper.getLevel().getServer()).state();
        final double speed = RunnerSpeed.micros();
        final double stretch = RunnerSpeed.factor(speed);
        try
        {
            setUp(state, player.getStringUUID());
            final List<LinkId> links = new ArrayList<>();
            for (final LedgerApi.PageDef def : LedgerApi.pages())
            {
                links.add(new LinkId(def.chapter(), def.page(), ""));
            }
            for (int i = 0; i < 5; i++)
            {
                links.add(new LinkId(Chapter.DIPLOMACY, "faction", PREFIX + i));
                links.add(new LinkId(Chapter.DIPLOMACY, "settlements", PREFIX + i));
            }
            for (char l = 'a'; l <= 'z'; l++)
            {
                links.add(new LinkId(Chapter.INDEX, IndexPages.LETTER, String.valueOf(l)));
            }
            links.add(SearchIndex.link("a"));
            links.add(SearchIndex.link("leader"));
            // Warm up once (class loading, caches), then measure.
            for (final LinkId link : links)
            {
                LedgerPages.build(player, link, "");
            }
            long worstNanos = 0;
            String worstLink = "";
            int biggest = 0;
            String biggestLink = "";
            final List<String> trimmed = new ArrayList<>();
            long total = 0;
            for (final LinkId link : links)
            {
                // Best of three builds: one pause of the runner (a GC, another thread) is not the page's cost, while a
                // page that is slow every time still fails (seen 2026-12-09: index/letter/j once took 58.9 ms, run
                // 48199029363, and well under the limit on the re-run).
                PageSnapshot page = null;
                long ns = Long.MAX_VALUE;
                for (int k = 0; k < 3; k++)
                {
                    final long t = System.nanoTime();
                    page = LedgerPages.build(player, link, "");
                    ns = Math.min(ns, System.nanoTime() - t);
                }
                total += ns;
                if (ns > worstNanos)
                {
                    worstNanos = ns;
                    worstLink = link.toString();
                }
                final int bytes = LedgerPages.bytes(page, helper.getLevel().registryAccess());
                check(bytes <= PageSnapshot.MAX_BYTES, link + " is " + bytes + " bytes after trimming");
                if (bytes > biggest)
                {
                    biggest = bytes;
                    biggestLink = link.toString();
                }
                if (page.blocks().stream().anyMatch(b -> String.valueOf(b.text()).contains("colonynations.ledger.page.trimmed")))
                {
                    trimmed.add(link.toString());
                }
            }
            note(RunnerSpeed.describe(speed));
            note(links.size() + " pages built in " + String.format("%.2f", total / 1e6) + " ms; slowest " + worstLink + " "
                + String.format("%.3f", worstNanos / 1e6) + " ms; largest " + biggestLink + " " + biggest + " bytes; trimmed " + trimmed);
            check(worstNanos < 50_000_000L * stretch, "the slowest page " + worstLink + " took " + worstNanos / 1e6 + " ms");
            note("PASSED");
            helper.succeed();
        }
        finally
        {
            cleanUp(state);
            com.aexm.colonynations.ledger.data.LedgerSavedData.get(helper.getLevel().getServer()).forget(player.getStringUUID());
        }
    }
}
