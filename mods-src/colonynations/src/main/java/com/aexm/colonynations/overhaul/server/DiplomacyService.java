package com.aexm.colonynations.overhaul.server;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.GrievanceAddedEvent;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.Denouncements;
import com.aexm.colonynations.persist.WorldState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Spec 10 Phase 5 part 1 on the server (docs/overhaul/design.md 8.8): each tick it reads {@code overhaul.diplomacy} into
 * {@link DiplomacyRules#settings} (01's treaties, deals and wars read it), runs the pure {@link DiplomacyDay} once per
 * overhaul day, posts {@link GrievanceAddedEvent} for each grievance added, and tells the players who know both factions
 * of a denouncement made, ripened into a casus belli, or ended. Switched off, the third-party modifiers and the
 * {@code grievances} claims are taken away once; saved ratings and scores stay. Runs with the master switch, with or
 * without regions.
 */
public final class DiplomacyService
{
    /** GameTest hook (null in play): these settings instead of the config's. */
    public static volatile DiplomacyRules.Settings testSettings;
    private static boolean wasOn;
    private static DiplomacyDay.Result last;
    private static int errors;

    private DiplomacyService()
    {
    }

    static void tick(final NationsService svc)
    {
        final DiplomacyRules.Settings s = testSettings != null ? testSettings : OverhaulConfig.diplomacySettings();
        DiplomacyRules.settings = s;
        final WorldState state = svc.state();
        if (!s.any())
        {
            if (wasOn)
            {
                DiplomacyDay.off(state);
                svc.markDirty();
                wasOn = false;
            }
            post(svc, state.overhaul.diplomacy);
            return;
        }
        wasOn = true;
        final long day = OverhaulClock.day();
        if (day >= 0 && state.overhaul.diplomacy.day < day)
        {
            try
            {
                run(svc, day);
            }
            catch (final RuntimeException e)
            {
                state.overhaul.diplomacy.day = day;
                if (errors++ < 5)
                {
                    ColonyNations.LOGGER.error("[colonynations] overhaul: diplomacy day {} failed; skipped", day, e);
                }
            }
        }
        post(svc, state.overhaul.diplomacy);
    }

    /** Runs overhaul day {@code day} now (the daily path; also the command and GameTests). */
    public static DiplomacyDay.Result run(final NationsService svc, final long day)
    {
        final WorldState state = svc.state();
        final DiplomacyDay.Result r = DiplomacyDay.run(state, svc.content(), day, state.day, ledgerCap());
        last = r;
        svc.markDirty();
        if (!r.aiDenounced().isEmpty())
        {
            ColonyNations.LOGGER.info("[colonynations] overhaul: AI denouncements {}", r.aiDenounced());
        }
        post(svc, state.overhaul.diplomacy);
        return r;
    }

    /** The last daily run's result, or null (memory only). */
    public static DiplomacyDay.Result last()
    {
        return last;
    }

    public static int ledgerCap()
    {
        return NationsConfig.SPEC.isLoaded() ? NationsConfig.LEDGER_SIZE.get() : 200;
    }

    private static void post(final NationsService svc, final DiplomacyRecord rec)
    {
        for (final DiplomacyRecord.Added a : rec.drainAdded())
        {
            NeoForge.EVENT_BUS.post(new GrievanceAddedEvent(a.holder(), a.target(), a.rule(), a.amount(), a.value()));
        }
        for (final Denouncements.News n : rec.drainNews())
        {
            tell(svc, n);
        }
    }

    private static void tell(final NationsService svc, final Denouncements.News news)
    {
        final WorldState state = svc.state();
        final Nation from = state.nation(news.from());
        final Nation to = state.nation(news.to());
        if (from == null || to == null)
        {
            return;
        }
        final String key = switch (news.kind())
        {
            case DENOUNCED -> "colonynations.overhaul.denounce.news.made";
            case FORMAL_WAR -> "colonynations.overhaul.denounce.news.formal_war";
            case ENDED -> "colonynations.overhaul.denounce.news.ended";
        };
        ColonyNations.LOGGER.info("[colonynations] overhaul: {} {} -> {}", news.kind(), from.name, to.name);
        final Component line = Component.translatable(key, from.name, to.name).withStyle(ChatFormatting.GOLD);
        for (final ServerPlayer p : svc.server().getPlayerList().getPlayers())
        {
            final String uuid = p.getStringUUID();
            if (involved(from, uuid) || involved(to, uuid) || Diplomacy.knows(from, uuid) && Diplomacy.knows(to, uuid))
            {
                p.sendSystemMessage(line);
            }
        }
    }

    private static boolean involved(final Nation n, final String uuid)
    {
        return n.members.containsKey(uuid) || uuid.equals(n.ownerUuid);
    }

    /** Server stop. */
    static void clear()
    {
        testSettings = null;
        wasOn = false;
        last = null;
        errors = 0;
        DiplomacyRules.settings = DiplomacyRules.Settings.off();
    }
}
