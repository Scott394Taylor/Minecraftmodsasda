package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.api.event.BankruptcyEvent;
import com.aexm.colonynations.api.event.TreasuryChangedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Emerald Economy (Factions module 06) Phase 1a on a real server (docs/economy/design.md sections 2.7 and 18): an AI
 * faction that cannot pay its upkeep runs up arrears, goes bankrupt, loses Stability target, and the server posts
 * {@link BankruptcyEvent} and {@link TreasuryChangedEvent} on the NeoForge bus; the public API reports the same. Lines
 * starting with {@code [colonynations-test] economy} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EconomyGameTests
{
    private static final int X = 300_000;
    private static final int Z = -12_000;
    private static final String ID = "cneco_broke";

    private static final List<String> SEEN = Collections.synchronizedList(new ArrayList<>());
    private static boolean listening;

    private EconomyGameTests()
    {
    }

    private static synchronized void listen()
    {
        if (listening)
        {
            return;
        }
        listening = true;
        NeoForge.EVENT_BUS.addListener(BankruptcyEvent.class, e -> SEEN.add("bankrupt:" + e.factionId() + ":" + fmt(e.shortfall()) + ":" + fmt(e.arrears())));
        NeoForge.EVENT_BUS.addListener(TreasuryChangedEvent.class, e -> SEEN.add("treasury:" + e.factionId() + ":" + fmt(e.change())));
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] economy: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            throw new GameTestAssertException(what);
        }
    }

    private static String fmt(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static Nation faction(final WorldState state, final Content content)
    {
        final Nation n = new Nation();
        n.id = ID;
        n.name = ID;
        n.culture = "valeborn";
        n.government = "monarchy";
        n.leaderName = "Ruler of " + ID;
        final CultureDef c = content.cultures.get(n.culture);
        Governments.setUp(n, content, c, "temperate", content.nameLists.get(c.names), 13L, state.day, true);
        n.personalities = new ArrayList<>();
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.goal = "none";
        final Settlement s = new Settlement();
        s.id = ID + "_s0";
        s.nation = ID;
        s.name = ID + " 0";
        s.x = X;
        s.z = Z;
        s.population = 4;
        s.state = SettlementState.ABSTRACT;
        for (final String b : List.of("townhall", "residence", "farmer", "builder"))
        {
            s.buildings.add(new BuildingRecord(b, 1));
        }
        // an empty purse that already refilled today, so the treasury is all the faction has
        s.purse = 0;
        s.purseDay = state.day;
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        n.capital = s.id;
        n.treasury.put(Treasury.CURRENCY, 1.0);
        state.nations.put(n.id, n);
        return n;
    }

    private static void cleanUp(final WorldState state)
    {
        state.nations.remove(ID);
        state.settlements.remove(ID + "_s0");
        final EconomyRecord rec = state.economy;
        if (rec != null)
        {
            rec.arrears.remove(ID);
            rec.arrearsSince.remove(ID);
            rec.dueDay.remove(ID);
            rec.books.remove(ID);
            rec.bankruptEventDay.remove(ID);
            rec.lastBankruptDay.remove(ID);
            rec.purseLogged.remove(ID + "_s0");
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_economy")
    public static void bankruptcyTriggersItsEvents(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.government() && NationsConfig.ECONOMY.get(), "the government or economy switch is off in the server config");
        listen();
        SEEN.clear();
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long day = state.day;
        cleanUp(state);
        final Nation n = faction(state, content);
        n.gov.bankrupt = false;
        final double before = GovStats.target(content, n, "stability", 50);
        // upkeep 5 against funds 1: pays 1, arrears 4, bankrupt (design 2.7)
        final double paid = Treasury.upkeep(state, n, 5, day, Category.UPKEEP);
        check(Math.abs(paid - 1) < 0.011, "paid " + paid + " of 5 with 1 in the treasury");
        check(Math.abs(Bankruptcy.arrears(state, ID) - 4) < 0.011, "arrears " + Bankruptcy.arrears(state, ID));
        check(n.gov.bankrupt, "a faction short of its upkeep is not bankrupt");
        final double after = GovStats.target(content, n, "stability", 50);
        check(before - after > 4.99 || after <= 0, "Stability target " + fmt(before) + " -> " + fmt(after) + " while bankrupt");
        final var info = NationsApi.get().flatMap(api -> api.treasury(ID)).orElseThrow(() -> new GameTestAssertException("the API does not know the faction"));
        check(info.bankrupt() && Math.abs(info.arrears() - 4) < 0.011 && info.funds() < 0.011, "API treasury: " + info);
        svc.markDirty();
        note("upkeep 5 with funds 1: paid " + fmt(paid) + ", arrears " + fmt(Bankruptcy.arrears(state, ID)) + ", Stability target " + fmt(before)
            + " -> " + fmt(after) + "; API " + info);
        helper.succeedWhen(() -> {
            check(SEEN.contains("bankrupt:" + ID + ":4.00:4.00"), "no BankruptcyEvent yet: " + SEEN);
            check(SEEN.contains("treasury:" + ID + ":-1.00"), "no TreasuryChangedEvent yet: " + SEEN);
            note("events on the bus: " + SEEN);
            cleanUp(state);
            svc.markDirty();
        });
    }
}
