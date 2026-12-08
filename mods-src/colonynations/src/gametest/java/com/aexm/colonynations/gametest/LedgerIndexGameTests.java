package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.api.LedgerBlock;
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

/**
 * Realm Ledger Phase 5 part 2 (docs/ledger/design.md section 20): the Index chapter, search and A-Z.
 * <ol>
 *   <li>Nothing about a faction the player does not know is found; a faction only heard of is found by its name but
 *       not by its settlement's name (the Faction panel shows no more).</li>
 *   <li>UX task (roadmap Phase 5 exit) "Find a faction's leader" within three clicks: Index ribbon (1), the letter
 *       (2), the leader's row (3) opens the faction's page; the search box finds the same row in one search.</li>
 *   <li>Settlements of a met faction and Codex articles are found; a search with no match says so.</li>
 * </ol>
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerIndexGameTests
{
    private static final String FAR = "cnli_far";
    private static final String HEARD = "cnli_heard";

    private LedgerIndexGameTests()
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

    private static String search(final ServerPlayer player, final String query)
    {
        final LinkId link = SearchIndex.link(query);
        check(link != null, "no search link for " + query);
        return text(LedgerPages.build(player, link, ""));
    }

    private static Nation faction(final WorldState state, final String id, final String name, final String leader, final String place)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        n.kind = NationKind.AI;
        n.government = "jarldom";
        n.leaderName = leader;
        final Settlement s = new Settlement();
        s.id = id + "_s";
        s.nation = id;
        s.name = place;
        s.x = 900000;
        s.z = 900000;
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        state.nations.put(id, n);
        return n;
    }

    private static void cleanup(final WorldState state)
    {
        state.nations.remove(FAR);
        state.nations.remove(HEARD);
        state.settlements.remove(FAR + "_s");
        state.settlements.remove(HEARD + "_s");
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_ledger")
    public static void ledgerIndexFindsALeaderInThreeClicksAndNothingUnknown(final GameTestHelper helper)
    {
        final ServerPlayer player = QuietPlayer.create(helper.getLevel(), "CNLedgerIndex");
        final String uuid = player.getStringUUID();
        final WorldState state = NationsService.of(helper.getLevel().getServer()).state();
        try
        {
            final Nation far = faction(state, FAR, "Frostholm", "Sigrid Ulfsdottir", "Kaldvik");
            final Nation heard = faction(state, HEARD, "Marrowby", "Osric Vane", "Hidden Ford");
            // 1. Unknown factions: nothing of them is found.
            check(!search(player, "frostholm").contains(FAR), "an unknown faction was found");
            check(!search(player, "sigrid").contains(FAR), "an unknown faction's leader was found");
            // Heard of: the name only.
            Diplomacy.learn(heard, uuid, Diplomacy.HEARD);
            check(search(player, "marrow").contains("diplomacy/faction/" + HEARD), "a heard-of faction was not found by its name");
            check(!search(player, "hidden ford").contains(HEARD), "a heard-of faction's settlement was found");
            check(!search(player, "osric").contains(HEARD), "a heard-of faction's leader was found");

            // 2. Met: the leader in three clicks from the Index ribbon, and in one search.
            Diplomacy.learn(far, uuid, Diplomacy.MET);
            final String cover = text(LedgerPages.build(player, LinkId.cover(Chapter.INDEX), ""));
            final String letterLink = new LinkId(Chapter.INDEX, IndexPages.LETTER, "s").toString();
            check(cover.contains(letterLink), "the Index cover has no letter S: " + cover);
            final String letter = text(LedgerPages.build(player, LinkId.parse(letterLink), ""));
            final String factionLink = "diplomacy/faction/" + FAR;
            check(letter.contains("Sigrid Ulfsdottir") && letter.contains(factionLink), "the letter S does not list the leader: " + letter);
            final PageSnapshot page = LedgerPages.build(player, LinkId.parse(factionLink), "");
            check(!text(page).contains("colonynations.ledger.page.failed"), "the faction page failed: " + text(page));
            final String found = search(player, "sig ulf");
            check(found.contains("Sigrid Ulfsdottir") && found.contains(factionLink), "the search did not find the leader: " + found);

            // 3. A met faction's settlement, a Codex article, and no match.
            check(search(player, "kald").contains("diplomacy/settlements/" + FAR), "the met faction's settlement was not found");
            check(search(player, "jarl").contains("codex/government/jarldom"), "the Codex article was not found");
            final String none = search(player, "zzqx");
            check(none.contains("colonynations.ledger.index.nothing") && none.contains("index/cover"), "a search with no match says nothing: " + none);
            ColonyNations.LOGGER.info("[colonynations-test] ledger index: unknown factions hidden, heard-of by name only, leader in three clicks and one search");
            ColonyNations.LOGGER.info("[colonynations-test] ledger index: PASSED");
            helper.succeed();
        }
        finally
        {
            cleanup(state);
        }
    }
}
