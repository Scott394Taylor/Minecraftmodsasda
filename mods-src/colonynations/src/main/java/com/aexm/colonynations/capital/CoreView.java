package com.aexm.colonynations.capital;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CoreBuildingDef;
import com.aexm.colonynations.data.CoreUnlockDef;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.util.MathUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Capitals Phase 5 part 3 (docs/capitals/design.md 9.2 and 15.15): what the Core Buildings view shows, as data. The
 * server's {@code core/CoreViews} turns it into rows for the Faction panel's capital page and the huts' Core Buildings
 * tab; the Sovereign's "Demolish" is checked here ({@link #demolish}) and done by {@code core/CoreHutKeeper}.
 */
public final class CoreView
{
    /** Effect keys shown as a percentage (their data rate is a fraction: "War strength +4% per strength"); the rest as numbers. */
    public static final Set<String> PERCENT = Set.of("warStrength", "trade", "priceDrift", "seaTrade", "upkeepCut", "envoyHaste", "farmOut",
        "caravanSpeed", "interception", "stockoutCut");

    /** One slot of the capital: its building (null when empty) and, while it cools down after a demolition, the day it frees. */
    public record Slot(int slot, CapitalRecord.Core core, long freeDay, int staff, double upkeep, Map<String, Double> effects)
    {
        public boolean empty()
        {
            return core == null;
        }

        public boolean cooling(final long day)
        {
            return core == null && freeDay > day;
        }
    }

    /** One type the government unlocks: its entry (culture name, codex note, status), its data, and whether it can go up today. */
    public record Unlock(String type, CoreUnlockDef.Entry entry, CoreBuildingDef def, double firstFee, double upkeepPerLevel,
                         CoreBuildings.Check check)
    {
    }

    /**
     * The whole view of faction {@code n} for viewer {@code uuid}: the capital's slots, the faction's buildings outside its
     * slots (idle after a capital move, held from another faction, disabled), the government's unlocks, and whether the
     * viewer may demolish (the Sovereign of a player faction).
     */
    public record View(String capital, int slots, int used, List<Slot> slotList, List<CapitalRecord.Core> others, List<Unlock> unlocks,
                       boolean mayDemolish, double replaceCost, int cooldownDays)
    {
    }

    /** Why a demolition is refused (lang {@code colonynations.core.demolish.<id>}). */
    public enum Demolish
    {
        OK,
        DISABLED,
        NOT_OWN,
        NOT_SOVEREIGN,
        EMPTY,
        CHANGED
    }

    private CoreView()
    {
    }

    /** Builds the view; {@code n} is any faction (an AI faction's view has no demolish). Null when core buildings are off or there is no capital. */
    public static View of(final WorldState state, final Content content, final Nation n, final String uuid, final long day,
                          final Set<String> modulesOff)
    {
        final CoreBuildings.Settings set = CoreBuildings.settings;
        if (!set.enabled() || n == null || n.capital == null)
        {
            return null;
        }
        final CapitalRecord rec = state.capitals.get(n.id);
        final List<CapitalRecord.Core> inCapital = CoreBuildings.inCapital(rec, n.capital);
        final List<Slot> slots = new ArrayList<>();
        int used = 0;
        for (int i = 0; i < set.slots(); i++)
        {
            final CapitalRecord.Core c = at(inCapital, i);
            final long free = rec == null || i >= rec.slotFree.size() ? -1 : rec.slotFree.get(i);
            if (c == null)
            {
                slots.add(new Slot(i, null, free, 0, 0, Map.of()));
                continue;
            }
            used++;
            final CoreBuildingDef def = content.coreBuildings.get(c.type);
            final CoreUnlockDef.Entry entry = CoreDay.unlock(content, n, c.type);
            slots.add(new Slot(i, c, free, def == null ? 0 : def.workers(c.level), CoreBuildings.upkeep(def, c.level),
                CoreBuildings.effects(def, c.k, c.choice, entry == null ? List.of() : entry.drop)));
        }
        final List<CapitalRecord.Core> others = new ArrayList<>();
        for (final CapitalRecord r : state.capitals.values())
        {
            for (final CapitalRecord.Core c : r.core)
            {
                final boolean own = r == rec;
                if (own ? !n.capital.equals(c.settlement) : n.id.equals(c.usedBy))
                {
                    others.add(c);
                }
            }
        }
        final List<Unlock> unlocks = new ArrayList<>();
        final CoreUnlockDef u = n.government == null ? null : content.coreUnlocks.get(n.government);
        if (u != null)
        {
            final double discount = CoreBuildings.discount(rec, day, Capitals.settings.rebuildDiscount());
            for (final CoreUnlockDef.Entry e : u.unlocks)
            {
                final CoreBuildingDef def = content.coreBuildings.get(e.building);
                final CoreBuildings.Check check = CoreBuildings.check(rec, n.capital, n.capital, u, def, set.slots(), day, 0, -1, modulesOff);
                unlocks.add(new Unlock(e.building, e, def, CoreBuildings.fee(def, 1, discount), def == null ? 0 : MathUtil.round2(def.upkeep), check));
            }
        }
        final boolean may = !n.isAi() && uuid != null && uuid.equals(Factions.sovereign(n));
        return new View(n.capital, set.slots(), used, slots, others, unlocks, may, MathUtil.round2(Math.max(0, set.replaceCost())),
            Math.max(0, set.replaceCooldownDays()));
    }

    /** The builder's building in {@code slot} of its capital, or null. */
    public static CapitalRecord.Core inSlot(final CapitalRecord rec, final String capitalId, final int slot)
    {
        return at(CoreBuildings.inCapital(rec, capitalId), slot);
    }

    private static CapitalRecord.Core at(final List<CapitalRecord.Core> list, final int slot)
    {
        for (final CapitalRecord.Core c : list)
        {
            if (c.slot == slot)
            {
                return c;
            }
        }
        return null;
    }

    /**
     * Design 7.5 and 9.2: may {@code uuid} demolish the building in {@code slot} of their faction's capital? Only the
     * Sovereign of a player faction, only a building of their own in a slot, and only the type the view showed
     * ({@code type}, so a click on an old page never takes down a newer building).
     */
    public static Demolish demolish(final WorldState state, final Nation n, final String uuid, final int slot, final String type)
    {
        if (!CoreBuildings.settings.enabled())
        {
            return Demolish.DISABLED;
        }
        if (n == null || n.isAi() || uuid == null || !n.members.containsKey(uuid))
        {
            return Demolish.NOT_OWN;
        }
        if (!uuid.equals(Factions.sovereign(n)))
        {
            return Demolish.NOT_SOVEREIGN;
        }
        final CapitalRecord.Core c = inSlot(state.capitals.get(n.id), n.capital, slot);
        if (c == null)
        {
            return Demolish.EMPTY;
        }
        return type == null || type.equals(c.type) ? Demolish.OK : Demolish.CHANGED;
    }

    /** "+4%" or "+0.4": an effect's value as the view shows it (two decimals at most, percentages for {@link #PERCENT}). */
    public static String value(final String key, final double v)
    {
        final String base = key.startsWith(CoreBuildings.OUT + ".") ? CoreBuildings.OUT : key;
        final double shown = PERCENT.contains(base) ? v * 100 : v;
        final String num = java.math.BigDecimal.valueOf(MathUtil.round2(shown)).stripTrailingZeros().toPlainString();
        return (shown >= 0 ? "+" : "") + num + (PERCENT.contains(base) ? "%" : "");
    }
}
