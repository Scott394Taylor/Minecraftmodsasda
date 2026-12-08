package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.pages.CodexPages;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/**
 * Realm Ledger Phase 5 part 1 (docs/ledger/design.md section 19): XII. Codex.
 * <ol>
 *   <li>UX task (roadmap Phase 5 exit) "Open the Historical Basis for the Jarldom" within three clicks of the table of
 *       contents: contents to the Codex (1), Forms of government (2), Jarldom (3); the article shows its model,
 *       institutions and its sources (anchor {@code basis-jarldom}).</li>
 *   <li>Rule 1: every built-in article has at least one source id, and the faith articles open too.</li>
 * </ol>
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerCodexGameTests
{
    private LedgerCodexGameTests()
    {
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static String text(final PageSnapshot p)
    {
        final StringBuilder sb = new StringBuilder();
        for (final LedgerBlock b : p.blocks())
        {
            sb.append('|').append(b.text()).append('|').append(b.link()).append('|').append(b.action());
        }
        return sb.toString();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_ledger")
    public static void ledgerCodexJarldomInThreeClicks(final GameTestHelper helper)
    {
        final ServerPlayer player = QuietPlayer.create(helper.getLevel(), "CNLedgerCodex");
        // Click 1: the table of contents lists the Codex (its chapter cover, a client page link to codex/cover).
        final String cover = text(LedgerPages.build(player, LinkId.cover(Chapter.CODEX), ""));
        check(cover.contains("codex/governments"), "the Codex cover does not link to the governments: " + cover);
        // Click 2: Forms of government.
        final String list = text(LedgerPages.build(player, new LinkId(Chapter.CODEX, CodexPages.GOVERNMENTS, ""), ""));
        check(list.contains("codex/government/jarldom"), "the governments list has no Jarldom: " + list);
        // Click 3: the Jarldom's article.
        final String article = text(LedgerPages.build(player, new LinkId(Chapter.CODEX, CodexPages.GOVERNMENT, "jarldom"), ""));
        check(article.contains("colonynations.government.jarldom.model") && article.contains("colonynations.institution.jarldom.the_thing")
            && article.contains("basis-jarldom"), "the Jarldom article lacks its model, the Thing or its sources: " + article);
        final Map<String, List<String>> sources = CodexPages.allSources(NationsService.of(helper.getLevel().getServer()).content());
        check(sources.size() >= 13 + 9, "only " + sources.size() + " Codex articles");
        for (final Map.Entry<String, List<String>> e : sources.entrySet())
        {
            check(!e.getValue().isEmpty(), "Codex article " + e.getKey() + " has no source");
        }
        final String faith = text(LedgerPages.build(player, new LinkId(Chapter.CODEX, CodexPages.FAITH, "norse"), ""));
        check(faith.contains("basis-religion-norse"), "the Norse faith article lacks its source: " + faith);
        ColonyNations.LOGGER.info("[colonynations-test] ledger codex: Jarldom article in three clicks with model, institutions and basis-jarldom; {} articles, all with sources", sources.size());
        ColonyNations.LOGGER.info("[colonynations-test] ledger codex: PASSED");
        helper.succeed();
    }
}
