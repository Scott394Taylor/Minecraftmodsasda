package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.LedgerPages;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.ledger.pages.WorldSettingsPages;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Realm Ledger Phase 6 part 3 (docs/ledger/design.md section 24, D-L6, D-L50): World Settings.
 * <ol>
 *   <li>From the Settings chapter's World settings page to the Realm Ledger file, its "ledger" section and the
 *       {@code chronicleDays} option; "+50" sets it to 170 at once and writes this world's own copy
 *       ({@code <world>/serverconfig/colonynations-ledger-server.toml}) with the new value, leaving the shared file in the
 *       game's config folder unchanged; "-50" puts it back.</li>
 *   <li>A player who may not edit (not the owner, not an operator) sees no buttons, and a forged action changes nothing.</li>
 * </ol>
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LedgerWorldSettingsGameTests
{
    private LedgerWorldSettingsGameTests()
    {
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static LedgerBlock find(final PageSnapshot p, final String text, final boolean action)
    {
        for (final LedgerBlock b : p.blocks())
        {
            if (b.text().toString().contains(text) && (action ? b.hasAction() : b.hasLink()))
            {
                return b;
            }
        }
        return null;
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_ledger")
    public static void ledgerWorldSettingsSaveForThisWorldOnly(final GameTestHelper helper)
    {
        final ServerPlayer player = QuietPlayer.create(helper.getLevel(), "CNLedgerWorld");
        final Path copy = WorldSettingsPages.worldConfigDir(helper.getLevel().getServer()).resolve(LedgerConfig.FILE);
        final int before = LedgerConfig.CHRONICLE_DAYS.get();
        try
        {
            final boolean copyBefore = Files.exists(copy);
            check(!copyBefore, "the GameTest world already has its own " + LedgerConfig.FILE);
            WorldSettingsPages.testMayEdit = p -> true;
            final PageSnapshot cover = LedgerPages.build(player, new LinkId(Chapter.SETTINGS, WorldSettingsPages.PAGE, ""), "");
            final LedgerBlock file = find(cover, "colonynations.ledger.world.file.colonynations_ledger_server", false);
            check(file != null, "World settings lists no Realm Ledger file: " + cover.blocks());
            final PageSnapshot sections = LedgerPages.build(player, LinkId.parse(file.link()), "");
            final LedgerBlock ledger = find(sections, "ledger", false);
            check(ledger != null, "the Realm Ledger file has no 'ledger' section: " + sections.blocks());
            final LinkId section = LinkId.parse(ledger.link());
            final PageSnapshot page = LedgerPages.build(player, section, "");
            final LedgerBlock up = find(page, "chronicleDays", true);
            check(up != null && up.action().startsWith("u:"), "chronicleDays has no + button: " + page.blocks());
            final Path shared = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve(LedgerConfig.FILE);
            final String sharedBefore = Files.exists(shared) ? Files.readString(shared) : null;

            LedgerPages.build(player, section, up.action());
            check(LedgerConfig.CHRONICLE_DAYS.get() == before + 50, "chronicleDays is " + LedgerConfig.CHRONICLE_DAYS.get() + ", not " + (before + 50));
            check(Files.exists(copy), "no world copy was written at " + copy);
            final String written = Files.readString(copy);
            check(written.contains("chronicleDays = " + (before + 50)), "the world copy lacks the new value: " + written);
            final String sharedAfter = Files.exists(shared) ? Files.readString(shared) : null;
            check(java.util.Objects.equals(sharedBefore, sharedAfter), "the shared config file changed");

            final PageSnapshot again = LedgerPages.build(player, section, "");
            final LedgerBlock down = find(again, "chronicleDays", true);
            LedgerPages.build(player, section, "d:" + up.action().substring(2));
            check(LedgerConfig.CHRONICLE_DAYS.get() == before, "the - button did not put chronicleDays back: " + LedgerConfig.CHRONICLE_DAYS.get());

            // A reader who may not edit: no buttons, and a forged action changes nothing.
            WorldSettingsPages.testMayEdit = p -> false;
            final PageSnapshot readOnly = LedgerPages.build(player, section, up.action());
            check(readOnly.blocks().stream().noneMatch(LedgerBlock::hasAction), "a reader who may not edit sees buttons");
            check(LedgerConfig.CHRONICLE_DAYS.get() == before, "a forged action changed chronicleDays");
            ColonyNations.LOGGER.info("[colonynations-test] ledger world settings: chronicleDays {} -> {} -> {}, world copy written ({} bytes), shared file unchanged, read-only reader refused",
                before, before + 50, before, written.length());
            ColonyNations.LOGGER.info("[colonynations-test] ledger world settings: PASSED");
            check(down != null, "no button on the second build");
            helper.succeed();
        }
        catch (final java.io.IOException e)
        {
            throw new GameTestAssertException("file error: " + e);
        }
        finally
        {
            WorldSettingsPages.testMayEdit = null;
            LedgerConfig.CHRONICLE_DAYS.set(before);
            try
            {
                Files.deleteIfExists(copy);
            }
            catch (final java.io.IOException ignored)
            {
                // the GameTest world is thrown away after the run
            }
        }
    }
}
