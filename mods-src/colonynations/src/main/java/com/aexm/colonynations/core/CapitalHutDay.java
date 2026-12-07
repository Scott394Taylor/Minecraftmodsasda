package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.HutEffects;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.capitalhut.CapitalHutModules;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.citizen.happiness.ExpirationBasedHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;
import com.minecolonies.api.entity.citizen.happiness.StaticHappinessSupplier;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Capitals Phase 4 part 2 (docs/capitals/design.md 6.1, 6.2 and 15.9): what the capital huts of each player faction's
 * capital do. At dawn (before the government day) it reads the huts that stand in the capital colony, their levels and
 * assigned workers, and writes {@link HutEffects} into {@link GovState#capital}, which {@code GovStats},
 * {@code Policies} and {@code Envoys} read. Every minute it puts the Luxury Workshop's happiness modifier on the
 * capital's citizens ({@value #HAPPINESS_ID}; MineColonies drops modifier ids it does not know when a citizen loads, so
 * it is put back, as Colony Nations' events do). The Feast Hall's festival is held by the Sovereign or a Lord from the
 * capital's Government page and takes its food from the capital's warehouses.
 * <p>
 * Upkeep is shown but not charged yet (D-C46): a player faction's money is physical until the Emerald Economy's player
 * treasury (its Phase 1b, this module's Phase 4 part 3), and the abstract treasury would book arrears and bankruptcy.
 */
public final class CapitalHutDay
{
    public static final String HAPPINESS_ID = "colonynations_capital";
    static final double HAPPINESS_WEIGHT = 1.0;
    static final int HAPPINESS_TICKS = 1200;

    /** The happiness factor for each capital colony, from the last dawn. */
    private static final Map<ColonyKey, Double> HAPPINESS = new LinkedHashMap<>();
    /** What each player faction's capital huts gave at the last dawn, for the Government page. */
    private static final Map<String, HutEffects.Effects> LAST = new LinkedHashMap<>();
    private static long lastHappiness = Long.MIN_VALUE;

    private CapitalHutDay()
    {
    }

    /** Dawn, before the government day ({@code CapitalService.beforeFactionDay}; GameTests call it directly). */
    public static void run(final NationsService svc)
    {
        final WorldState state = svc.state();
        HAPPINESS.replaceAll((k, v) -> 1.0);
        LAST.clear();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (n.gov == null)
            {
                continue;
            }
            n.gov.repair();
            n.gov.capital.clear();
            if (n.isAi() || n.ended() || !CapitalHuts.enabled)
            {
                continue;
            }
            final Settlement cap = state.settlement(n.capital);
            final IColony colony = cap == null || Outposts.isOutpost(cap) ? null : RealColonies.colony(cap);
            if (colony == null)
            {
                continue;
            }
            final List<HutEffects.Hut> huts = huts(colony);
            if (huts.isEmpty())
            {
                continue;
            }
            final HutEffects.Effects e = HutEffects.effects(huts, null);
            n.gov.capital.putAll(e.gov());
            LAST.put(n.id, e);
            HAPPINESS.put(key(colony), e.happiness());
            ColonyNations.LOGGER.debug("[colonynations] capital huts of {}: {} -> {}, happiness {}", n.name, huts, e.gov(), e.happiness());
        }
        svc.markDirty();
        lastHappiness = Long.MIN_VALUE;
    }

    /** Every tick from {@code CapitalHutKeeper.tick}: the happiness modifier once a minute. */
    static void tick(final NationsService svc)
    {
        final long now = svc.ticks();
        if (lastHappiness != Long.MIN_VALUE && now - lastHappiness < HAPPINESS_TICKS)
        {
            return;
        }
        lastHappiness = now;
        applyHappiness();
    }

    /** What a faction's capital huts gave at the last dawn, or null when they gave nothing. */
    public static HutEffects.Effects last(final String factionId)
    {
        return LAST.get(factionId);
    }

    static void clear()
    {
        HAPPINESS.clear();
        LAST.clear();
        lastHappiness = Long.MIN_VALUE;
    }

    /** The capital huts that stand in a colony, with their level and assigned workers. */
    public static List<HutEffects.Hut> huts(final IColony colony)
    {
        final List<HutEffects.Hut> out = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            final String hut = CapitalHutBuildings.hutOf(b.getBuildingType());
            if (hut == null)
            {
                continue;
            }
            final WorkerBuildingModule work = b.getModule(CapitalHutModules.work(hut));
            out.add(new HutEffects.Hut(hut, b.getBuildingLevel(), work == null ? 0 : work.getAssignedCitizen().size()));
        }
        return out;
    }

    private record ColonyKey(ResourceKey<Level> dim, int id)
    {
    }

    private static ColonyKey key(final IColony colony)
    {
        return new ColonyKey(colony.getDimension(), colony.getID());
    }

    /** Puts each capital's factor on its citizens (and back to neutral where a capital lost its workshop). */
    static void applyHappiness()
    {
        for (final Map.Entry<ColonyKey, Double> e : List.copyOf(HAPPINESS.entrySet()))
        {
            final IColony colony = IColonyManager.getInstance().getColonyByDimension(e.getKey().id(), e.getKey().dim());
            if (colony == null)
            {
                continue;
            }
            for (final ICitizenData c : colony.getCitizenManager().getCitizens())
            {
                setHappiness(c, e.getValue());
            }
        }
        HAPPINESS.values().removeIf(v -> v == 1.0);
    }

    /** The modifier on one citizen, replaced only when the factor changes (as {@code ServiceKeeper}). */
    static void setHappiness(final ICitizenData c, final double factor)
    {
        final IHappinessModifier m = c.getCitizenHappinessHandler().getModifier(HAPPINESS_ID);
        if (m == null && factor == 1.0)
        {
            return;
        }
        if (m != null && Math.abs(m.getFactor(c) - factor) < 1e-6)
        {
            return;
        }
        c.getCitizenHappinessHandler().addModifier(new ExpirationBasedHappinessModifier(HAPPINESS_ID, HAPPINESS_WEIGHT,
            new StaticHappinessSupplier(factor), 1));
        c.markDirty(20);
    }

    /** The factor a citizen carries now, or 1.0 without one (GameTests). */
    public static double factorOf(final ICitizenData c)
    {
        final IHappinessModifier m = c.getCitizenHappinessHandler().getModifier(HAPPINESS_ID);
        return m == null ? 1.0 : m.getFactor(c);
    }

    // ------------------------------------------------------------------------------------------------ the festival

    /**
     * Design 6.1: the Sovereign or a Lord holds the Feast Hall's festival (D-C48): the hall stands in the capital and is
     * staffed, 30 days have passed since the last one, and the capital's warehouses hold 10 x L food (MineColonies'
     * {@code ItemStackUtils.ISFOOD}, {@code api/util/ItemStackUtils.java:145}), which is taken. Legitimacy + 0.5 x L x s
     * and Stability + 1 at once, Influence + L x s.
     */
    public static Component holdFestival(final NationsService svc, final ServerPlayer player, final Nation n)
    {
        final WorldState state = svc.state();
        if (n == null || player == null || n.gov == null || !CapitalHuts.enabled)
        {
            return Component.translatable("colonynations.capital.festival.off");
        }
        if (!Outposts.mayCharter(n, player.getStringUUID()))
        {
            return Component.translatable("colonynations.capital.festival.rank");
        }
        final Settlement cap = state.settlement(n.capital);
        final IColony colony = cap == null ? null : RealColonies.colony(cap);
        final HutEffects.Hut hall = colony == null ? null : feastHall(colony);
        if (hall == null || hall.level() <= 0)
        {
            return Component.translatable("colonynations.capital.festival.no_hall");
        }
        final double share = HutEffects.share(hall.hut(), hall.level(), hall.workers());
        final CapitalRecord rec = state.capitals.computeIfAbsent(n.id, k -> new CapitalRecord());
        final HutEffects.Festival f = HutEffects.festival(hall.level(), share, state.day, rec.lastFeastDay);
        if (f == null)
        {
            return share > 0
                ? Component.translatable("colonynations.capital.festival.wait", String.valueOf(rec.lastFeastDay + HutEffects.FESTIVAL_DAYS - state.day))
                : Component.translatable("colonynations.capital.festival.no_host");
        }
        final WarehouseStore store = colony.getWorld() instanceof ServerLevel level ? WarehouseStore.of(colony, level) : null;
        final int food = store == null ? 0 : store.count(ItemStackUtils.ISFOOD);
        if (food < f.food())
        {
            return Component.translatable("colonynations.capital.festival.no_food", String.valueOf(f.food()), String.valueOf(food));
        }
        final int taken = WarehouseStore.total(store.extract(ItemStackUtils.ISFOOD, f.food()));
        GovStats.shock(n.gov, "legitimacy", f.legitimacy());
        GovStats.shock(n.gov, "stability", f.stability());
        n.gov.influence = MathUtil.round2(MathUtil.clamp(n.gov.influence + f.influence(), 0, GovStats.INFLUENCE_CAP));
        rec.lastFeastDay = state.day;
        svc.markDirty();
        final Component done = Component.translatable("colonynations.capital.festival.held", cap.name, fmt(f.legitimacy()), fmt(f.stability()),
            fmt(f.influence()), String.valueOf(taken));
        for (final String uuid : n.members.isEmpty() && n.ownerUuid != null ? List.of(n.ownerUuid) : List.copyOf(n.members.keySet()))
        {
            if (!uuid.equals(player.getStringUUID()))
            {
                svc.diplomacy().tell(uuid, done);
            }
        }
        ColonyNations.LOGGER.info("[colonynations] {} held a festival in {}: legitimacy +{}, stability +{}, influence +{}, {} food taken",
            n.name, cap.name, f.legitimacy(), f.stability(), f.influence(), taken);
        return done;
    }

    private static HutEffects.Hut feastHall(final IColony colony)
    {
        for (final HutEffects.Hut h : huts(colony))
        {
            if (CapitalHuts.FEAST_HALL.equals(h.hut()))
            {
                return h;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ the Government page

    /** Rows on the capital's Government page: what the huts give, the upkeep due and the festival (design 15.9). */
    public static void rows(final NationsService svc, final List<Row> rows, final IColony colony, final Nation n)
    {
        if (!Capitals.settings.enabled() || n == null || n.isAi() || colony == null)
        {
            return;
        }
        final Settlement s = PlayerNations.find(svc.state(), colony.getDimension().location().toString(), colony.getID());
        if (s == null || !s.id.equals(n.capital) || Outposts.isOutpost(s))
        {
            return;
        }
        final List<HutEffects.Hut> huts = huts(colony);
        if (huts.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.none")));
            return;
        }
        if (!CapitalHuts.enabled)
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.off"), NationsViewPayload.WARN));
            return;
        }
        double upkeep = 0;
        for (final HutEffects.Hut h : huts)
        {
            final double s0 = HutEffects.share(h.hut(), h.level(), h.workers());
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.hut", Component.translatable(CapitalHuts.nameKey(h.hut(), n.government)),
                String.valueOf(h.level()), String.valueOf(h.workers()), String.valueOf(CapitalHuts.workers(h.hut(), h.level())),
                String.valueOf(Math.round(s0 * 100)), Component.translatable("colonynations.capital.huts.effect." + h.hut())),
                s0 > 0 ? NationsViewPayload.PLAIN : NationsViewPayload.WARN));
            upkeep += HutEffects.upkeep(h.hut(), h.level());
        }
        final GovState st = n.gov;
        if (st != null && st.capital != null && !st.capital.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.total", fmt(st.capital.getOrDefault(HutEffects.AUTHORITY, 0.0)),
                fmt(st.capital.getOrDefault(HutEffects.LEGITIMACY, 0.0)), fmt(st.capital.getOrDefault(HutEffects.INFLUENCE, 0.0)),
                String.valueOf(Math.round(st.capital.getOrDefault(HutEffects.ENVOY_HASTE, 0.0) * 100)),
                String.valueOf(Math.round(st.capital.getOrDefault(HutEffects.POLICY_SLOTS, 0.0)))), NationsViewPayload.GOOD));
        }
        final HutEffects.Effects last = LAST.get(n.id);
        if (last != null && last.happiness() > 1.0)
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.happiness", fmt(last.happiness()))));
        }
        if (upkeep > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.upkeep", fmt(upkeep))));
        }
        final HutEffects.Hut hall = huts.stream().filter(h -> CapitalHuts.FEAST_HALL.equals(h.hut())).findFirst().orElse(null);
        if (hall != null && hall.level() > 0)
        {
            final CapitalRecord rec = svc.state().capitals.get(n.id);
            final long lastDay = rec == null ? -1 : rec.lastFeastDay;
            final double share = HutEffects.share(hall.hut(), hall.level(), hall.workers());
            final HutEffects.Festival f = HutEffects.festival(hall.level(), share, svc.state().day, lastDay);
            if (f != null)
            {
                rows.add(Row.button(Component.translatable("colonynations.capital.festival.line", String.valueOf(f.food()), fmt(f.legitimacy()),
                    fmt(f.influence()), Component.translatable(CapitalHuts.nameKey(CapitalHuts.FEAST_HALL, n.government))), "gov:capital_festival",
                    Component.translatable("colonynations.capital.festival.button")));
            }
            else if (share > 0)
            {
                rows.add(Row.line(Component.translatable("colonynations.capital.festival.next",
                    String.valueOf(Math.max(0, lastDay + HutEffects.FESTIVAL_DAYS - svc.state().day)),
                    Component.translatable(CapitalHuts.nameKey(CapitalHuts.FEAST_HALL, n.government)))));
            }
        }
    }

    private static String fmt(final double v)
    {
        return String.valueOf(MathUtil.round2(v));
    }
}
