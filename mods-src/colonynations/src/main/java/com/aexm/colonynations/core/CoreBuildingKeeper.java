package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.event.CoreBuildingEvent;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.CoreBuildings;
import com.aexm.colonynations.capital.CoreDay;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CoreBuildingDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.power.Pillar;
import com.aexm.colonynations.power.PowerInputs;
import com.aexm.colonynations.religion.Religion;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Capitals Phase 5 part 1 (docs/capitals/design.md 7 and 15.13): runs {@link CoreDay} at dawn right after the capital
 * huts ({@link CapitalHutDay#run}, which clears {@code GovState.capital} first), posts {@link CoreBuildingEvent}s and
 * registers one Balance of Power input per core building type ({@code capital_<type>}, design 7.6).
 */
public final class CoreBuildingKeeper
{
    private static volatile NationsService current;
    private static volatile boolean registered;

    private CoreBuildingKeeper()
    {
    }

    /** Config section {@code capitals} (each tick from {@code CapitalService.applySettings}). */
    static void applySettings()
    {
        final boolean loaded = NationsConfig.loaded();
        CoreBuildings.settings = new CoreBuildings.Settings(Capitals.settings.enabled() && (!loaded || NationsConfig.CAPITAL_CORE.get()),
            loaded ? NationsConfig.CAPITAL_SLOTS.get() : 3, loaded ? NationsConfig.CAPITAL_CITY_SLOTS.get() : 0,
            loaded ? NationsConfig.CAPITAL_REPLACE_COST.get() : 30, loaded ? NationsConfig.CAPITAL_REPLACE_COOLDOWN.get() : 20,
            loaded ? NationsConfig.CAPITAL_CORE_REVIEW.get() : 10);
    }

    static void start(final NationsService svc)
    {
        current = svc;
        // design 13 (agreed with Religion): the Great Temple is a pilgrimage destination, weight 2
        com.aexm.colonynations.religion.Pilgrimages.registerDestinations(CoreDay.GREAT_TEMPLE_PILGRIMAGE,
            (state, tradition) -> CoreBuildings.settings.enabled() ? CoreDay.greatTemples(state) : List.of());
        if (!registered)
        {
            registered = true;
            for (final String type : List.of("grand_market", "treasury_mint", "merchant_harbor", "royal_storehouse", "relay_hub", "arsenal",
                "great_mine", "agricultural_works", "craft_quarter", "garrison", "great_temple", "monastery_school", "ritual_site", "monument",
                "observatory"))
            {
                PowerService.register(provider(type));
            }
        }
    }

    static void stop()
    {
        current = null;
    }

    /** Design 7.6: {@code capital_<type>}, its pillar and half from the data, value = sum of p x k (0 without a server). */
    static PowerInputs.Provider provider(final String type)
    {
        return new PowerInputs.Provider()
        {
            @Override
            public String id()
            {
                return "capital_" + type;
            }

            @Override
            public Pillar pillar()
            {
                final NationsService svc = current;
                final CoreBuildingDef d = svc == null ? null : svc.content().coreBuildings.get(type);
                final String p = d == null ? fallbackPillar(type) : d.pillar;
                try
                {
                    return Pillar.valueOf(p.toUpperCase(Locale.ROOT));
                }
                catch (final IllegalArgumentException e)
                {
                    return Pillar.ECONOMICS;
                }
            }

            @Override
            public boolean latent()
            {
                final NationsService svc = current;
                final CoreBuildingDef d = svc == null ? null : svc.content().coreBuildings.get(type);
                return d == null || d.latent;
            }

            @Override
            public double value(final String factionId)
            {
                final NationsService svc = current;
                return svc == null || !CoreBuildings.settings.enabled() ? 0 : CoreDay.pillar(svc.state(), svc.content(), factionId, type);
            }
        };
    }

    /** Pillar before the data is loaded (design 7.3 table). */
    static String fallbackPillar(final String type)
    {
        return switch (type)
        {
            case "arsenal", "garrison" -> "military";
            case "relay_hub", "great_temple", "monastery_school", "ritual_site", "monument" -> "diplomacy";
            default -> "economics";
        };
    }

    /** Modules a core building may need that are switched off. */
    static Set<String> modulesOff()
    {
        final Set<String> off = new HashSet<>();
        if (!EconomySettings.get().enabled())
        {
            off.add("economy");
        }
        if (!Religion.settings.enabled())
        {
            off.add("religion");
        }
        return off;
    }

    /** Dawn, from {@link CapitalHutDay#run} after the huts (GameTests call it through that too). */
    static void day(final NationsService svc)
    {
        if (!CoreBuildings.settings.enabled())
        {
            return;
        }
        // Phase 5 part 2: players' real huts first (level, workers, fees, removed huts).
        CoreHutKeeper.sync(svc);
        final Content content = svc.content();
        final List<CoreDay.Change> changes = CoreDay.run(svc.state(), content, svc.state().day, CoreBuildings.settings,
            new CoreDay.Inputs(modulesOff(), EconomySettings.get().enabled(), CapitalHuts.upkeepGraceDays));
        for (final CoreDay.Change c : changes)
        {
            ColonyNations.LOGGER.debug("[colonynations] core building {} of {} in {}: {} (slot {})", c.type(), c.faction(), c.settlement(), c.action(), c.slot());
            NeoForge.EVENT_BUS.post(new CoreBuildingEvent(c.faction(), c.settlement(), c.type(), c.slot(), c.action()));
        }
        svc.markDirty();
    }
}
