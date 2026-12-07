package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.HutEffects;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.capitalhut.CapitalHutModules;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Treasury;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
 * Phase 4 part 3 (design 15.12): with the Emerald Economy on, the huts' upkeep is charged once a day through
 * {@code Treasury.upkeep}, which for a player's faction is a due paid from the Treasury page (D-C55; nothing is taken
 * from storage here). Once the faction's upkeep due has been owed for more than {@link CapitalHuts#upkeepGraceDays}
 * days, every capital hut works at s = 0. The Treasury's and the Exchange's numbers go into {@link GovState#capital} for
 * the Emerald Economy to read (D-C56), and the Luxury Workshop's goods go into its racks while they are loaded (D-C57).
 * The faction's emeralds live in the Treasury's racks ({@link TreasuryHutStorage}, D-C54).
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
    /** Factions whose capital huts worked at s = 0 at the last dawn because their upkeep was unpaid. */
    private static final java.util.Set<String> UNPAID = new java.util.LinkedHashSet<>();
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
        UNPAID.clear();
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
            final CapitalRecord rec = state.capitals.computeIfAbsent(n.id, k -> new CapitalRecord());
            final boolean firstToday = rec.hutDay != state.day;
            rec.hutDay = state.day;
            final boolean unpaid = unpaid(state, n);
            // Phase 5 (design 7.3): the Treasury and Mint cuts the capital's upkeep
            final double upkeep = com.aexm.colonynations.util.MathUtil.round2(upkeep(huts)
                * (1 - com.aexm.colonynations.capital.CoreDay.upkeepCut(state, svc.content(), n)));
            if (firstToday && upkeep > 0 && EconomySettings.get().enabled())
            {
                // a player's faction: a due on the Treasury page, paid by the player (Economy design 2.5); never taken here
                Treasury.upkeep(state, n, upkeep, state.day, Category.UPKEEP);
            }
            final Map<String, Boolean> paid = new LinkedHashMap<>();
            if (unpaid)
            {
                UNPAID.add(n.id);
                huts.forEach(h -> paid.put(h.hut(), false));
            }
            final HutEffects.Effects e = HutEffects.effects(huts, paid, CapitalHuts.REDISTRIBUTION.contains(n.government));
            n.gov.capital.putAll(e.gov());
            LAST.put(n.id, e);
            HAPPINESS.put(key(colony), e.happiness());
            if (firstToday)
            {
                rec.luxuryCarry = HutEffects.luxuryCarry(rec.luxuryCarry, e.luxury());
            }
            final int made = rec.luxuryCarry >= 1 ? makeLuxury(svc, colony, rec) : 0;
            ColonyNations.LOGGER.debug("[colonynations] capital huts of {}: {} -> {}, happiness {}, upkeep {}{}, luxury items {} ({} units waiting)",
                n.name, huts, e.gov(), e.happiness(), upkeep, unpaid ? " (unpaid: huts idle)" : "", made, rec.luxuryCarry);
        }
        // Phase 5 part 1 (design 7, 15.13): the core buildings of every faction, added to what the huts gave
        CoreBuildingKeeper.day(svc);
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

    /** Whether a faction's capital huts worked at s = 0 at the last dawn because its upkeep was unpaid. */
    public static boolean idleUnpaid(final String factionId)
    {
        return UNPAID.contains(factionId);
    }

    /** Design 6.1: the day's upkeep of the huts that stand (only those whose effects act, D-C44). */
    public static double upkeep(final List<HutEffects.Hut> huts)
    {
        double total = 0;
        for (final HutEffects.Hut h : huts)
        {
            total += HutEffects.upkeep(h.hut(), h.level());
        }
        return MathUtil.round2(total);
    }

    /**
     * The day the faction's upkeep due (owed to the world, category upkeep: capital huts and any other upkeep of the
     * faction, one due, Economy design 2.5) was first owed, or -1 when nothing is owed.
     */
    public static long upkeepSince(final WorldState state, final String factionId)
    {
        return com.aexm.colonynations.capital.CoreDay.upkeepSince(state, factionId);
    }

    /** D-C55: the capital huts work at s = 0 today (the Emerald Economy is on and the upkeep due is too old). */
    public static boolean unpaid(final WorldState state, final Nation n)
    {
        return n != null && EconomySettings.get().enabled()
            && HutEffects.unpaid(upkeepSince(state, n.id), state.day, CapitalHuts.upkeepGraceDays);
    }

    /**
     * D-C57: whole luxury units become items of the luxury trade goods, taking turns, in the Luxury Workshop's racks and
     * hut block. Only when every one of those blocks is in a loaded chunk (never loads one, Rule 5); what does not fit
     * waits. Returns the items made.
     */
    static int makeLuxury(final NationsService svc, final IColony colony, final CapitalRecord rec)
    {
        final IBuilding ws = building(colony, CapitalHuts.LUXURY_WORKSHOP);
        if (ws == null || !(colony.getWorld() instanceof ServerLevel level))
        {
            return 0;
        }
        final List<BlockPos> positions = ws.getContainers();
        for (final BlockPos pos : positions)
        {
            if (!level.isLoaded(pos))
            {
                return 0;
            }
        }
        final WarehouseStore store = WarehouseStore.of(level, positions);
        final List<String> goods = HutEffects.luxuryGoods(svc.content().tradeGoods);
        if (store == null || goods.isEmpty())
        {
            return 0;
        }
        int made = 0;
        int tries = 0;
        while (rec.luxuryCarry >= 1 && tries++ < goods.size() * 4)
        {
            final TradeGoodDef d = svc.content().tradeGoods.get(goods.get(Math.floorMod(rec.luxuryNext, goods.size())));
            final ResourceLocation id = ResourceLocation.tryParse(d.item);
            final Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
            if (item == Items.AIR)
            {
                rec.luxuryNext++;
                continue;
            }
            int left = d.perUnit;
            final int max = Math.max(1, new ItemStack(item).getMaxStackSize());
            while (left > 0)
            {
                final int n = Math.min(left, max);
                final ItemStack rest = store.insert(new ItemStack(item, n));
                left -= n - rest.getCount();
                if (!rest.isEmpty())
                {
                    break;
                }
            }
            final int inserted = d.perUnit - left;
            made += inserted;
            rec.luxuryCarry = MathUtil.round2(Math.max(0, rec.luxuryCarry - (double) inserted / d.perUnit));
            if (left > 0)
            {
                break; // full: the rest of this unit waits, same good next time
            }
            rec.luxuryNext++;
        }
        if (made > 0)
        {
            svc.markDirty();
        }
        return made;
    }

    /** The colony's capital hut of this kind at level 1 or more, or null. */
    static IBuilding building(final IColony colony, final String hut)
    {
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (hut.equals(CapitalHutBuildings.hutOf(b.getBuildingType())) && b.getBuildingLevel() >= 1)
            {
                return b;
            }
        }
        return null;
    }

    static void clear()
    {
        HAPPINESS.clear();
        LAST.clear();
        UNPAID.clear();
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
        if (unpaid(state, n))
        {
            return Component.translatable("colonynations.capital.festival.unpaid");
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
        final boolean redistribution = CapitalHuts.REDISTRIBUTION.contains(n.government);
        for (final HutEffects.Hut h : huts)
        {
            final double s0 = HutEffects.share(h.hut(), h.level(), h.workers());
            final String effect = CapitalHuts.EXCHANGE.equals(h.hut()) && redistribution ? "exchange_storehouse" : h.hut();
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.hut", Component.translatable(CapitalHuts.nameKey(h.hut(), n.government)),
                String.valueOf(h.level()), String.valueOf(h.workers()), String.valueOf(CapitalHuts.workers(h.hut(), h.level())),
                String.valueOf(Math.round(s0 * 100)), Component.translatable("colonynations.capital.huts.effect." + effect)),
                s0 > 0 ? NationsViewPayload.PLAIN : NationsViewPayload.WARN));
        }
        final double upkeep = upkeep(huts);
        final boolean unpaid = unpaid(svc.state(), n);
        if (unpaid)
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.unpaid", String.valueOf(upkeepSince(svc.state(), n.id)),
                String.valueOf(CapitalHuts.upkeepGraceDays)), NationsViewPayload.WARN));
        }
        final GovState st = n.gov;
        if (st != null && st.capital != null && !st.capital.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.total", fmt(st.capital.getOrDefault(HutEffects.AUTHORITY, 0.0)),
                fmt(st.capital.getOrDefault(HutEffects.LEGITIMACY, 0.0)), fmt(st.capital.getOrDefault(HutEffects.INFLUENCE, 0.0)),
                String.valueOf(Math.round(st.capital.getOrDefault(HutEffects.ENVOY_HASTE, 0.0) * 100)),
                String.valueOf(Math.round(st.capital.getOrDefault(HutEffects.POLICY_SLOTS, 0.0)))), NationsViewPayload.GOOD));
            if (st.capital.containsKey(HutEffects.TAX))
            {
                rows.add(Row.line(Component.translatable("colonynations.capital.huts.tax", pct(st.capital.get(HutEffects.TAX)))));
            }
            if (st.capital.containsKey(HutEffects.TRADE))
            {
                rows.add(Row.line(Component.translatable("colonynations.capital.huts.trade", pct(st.capital.get(HutEffects.TRADE)),
                    pct(st.capital.getOrDefault(HutEffects.PRICE_DRIFT, 0.0)))));
            }
            if (st.capital.containsKey(HutEffects.STOREHOUSE))
            {
                rows.add(Row.line(Component.translatable("colonynations.capital.huts.storehouse", fmt(st.capital.get(HutEffects.STOREHOUSE)))));
            }
        }
        final java.util.Set<BlockPos> racks = TreasuryHutStorage.racks(colony);
        if (racks != null)
        {
            rows.add(racks.isEmpty()
                ? Row.line(Component.translatable("colonynations.capital.huts.treasury_empty"), NationsViewPayload.WARN)
                : Row.line(Component.translatable("colonynations.capital.huts.treasury_racks", String.valueOf(racks.size()))));
        }
        final HutEffects.Effects last = LAST.get(n.id);
        if (last != null && last.happiness() > 1.0)
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.happiness", fmt(last.happiness()))));
        }
        final CapitalRecord capRec = svc.state().capitals.get(n.id);
        if (last != null && last.luxury() > 0 || capRec != null && capRec.luxuryCarry >= 1)
        {
            rows.add(Row.line(Component.translatable("colonynations.capital.huts.luxury", fmt(last == null ? 0 : last.luxury()),
                fmt(capRec == null ? 0 : capRec.luxuryCarry))));
        }
        if (upkeep > 0)
        {
            rows.add(Row.line(Component.translatable(EconomySettings.get().enabled() ? "colonynations.capital.huts.upkeep" : "colonynations.capital.huts.upkeep_off",
                fmt(upkeep))));
        }
        final HutEffects.Hut hall = huts.stream().filter(h -> CapitalHuts.FEAST_HALL.equals(h.hut())).findFirst().orElse(null);
        if (hall != null && hall.level() > 0)
        {
            final CapitalRecord rec = svc.state().capitals.get(n.id);
            final long lastDay = rec == null ? -1 : rec.lastFeastDay;
            final double share = HutEffects.share(hall.hut(), hall.level(), hall.workers());
            final HutEffects.Festival f = HutEffects.festival(hall.level(), share, svc.state().day, lastDay);
            if (f != null && !unpaid)
            {
                rows.add(Row.button(Component.translatable("colonynations.capital.festival.line", String.valueOf(f.food()), fmt(f.legitimacy()),
                    fmt(f.influence()), Component.translatable(CapitalHuts.nameKey(CapitalHuts.FEAST_HALL, n.government))), "gov:capital_festival",
                    Component.translatable("colonynations.capital.festival.button")));
            }
            else if (share > 0 && f == null)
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

    /** A share (0.04) as a percentage ("4"). */
    private static String pct(final double v)
    {
        return String.valueOf(MathUtil.round2(v * 100));
    }
}
