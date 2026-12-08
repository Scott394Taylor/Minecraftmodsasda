package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Single-player audit SP-7 (docs/ledger/single-player-audit.md, F9): a new day that comes from the overworld clock runs
 * its steps over several server ticks ({@code spreadNewDay}), and every step has run before the next day.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DawnGameTests
{
    private DawnGameTests()
    {
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_dawn")
    public static void aNewDayIsSpreadOverTicks(final GameTestHelper helper)
    {
        final ServerLevel overworld = helper.getLevel().getServer().overworld();
        final NationsService svc = NationsService.of(helper.getLevel().getServer());
        if (!NationsConfig.SPREAD_NEW_DAY.get())
        {
            throw new GameTestAssertException("spreadNewDay is off");
        }
        svc.finishDawn();
        final long day0 = svc.state().day;
        final int[] pendingTicks = {0};
        overworld.setDayTime(overworld.getDayTime() + 24000L);
        helper.onEachTick(() -> {
            if (svc.dawnPending())
            {
                pendingTicks[0]++;
            }
        });
        helper.succeedWhen(() -> {
            if (svc.state().day <= day0)
            {
                throw new GameTestAssertException("waiting for the new day (day " + svc.state().day + ")");
            }
            if (svc.dawnPending())
            {
                throw new GameTestAssertException("stages of the new day still waiting");
            }
            if (pendingTicks[0] < 3)
            {
                throw new GameTestAssertException("the new day was pending on only " + pendingTicks[0] + " ticks; expected it spread over several");
            }
            ColonyNations.LOGGER.info("[colonynations-test] dawn: day {} -> {}, stages pending on {} ticks", day0, svc.state().day, pendingTicks[0]);
        });
    }
}
