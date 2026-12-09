package com.aexm.colonynations.overhaul.siege;

import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExpansionDriveDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.WallDay;
import com.aexm.colonynations.overhaul.order.GovernorRecord;
import com.aexm.colonynations.overhaul.order.Governors;
import com.aexm.colonynations.overhaul.tier.SiteTiers;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.War;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sieges between AI factions (spec 10 section 7.1; docs/overhaul/design.md 11.1 and 11.3), pure. 01's war engagements
 * (`war/Wars`) choose the settlement; this class keeps a camp there:
 * <ul>
 *   <li><b>Surrender timer</b> T = clamp(2 + 0.5 x foodDays + 0.5 x guards, 2, 20), x 1.2 with a Military governor
 *       (set at the start), x 2 while the town has a harbour and is not blockaded (checked each day). When the siege
 *       has lasted T days the town surrenders: the besieger takes it as a won siege does.</li>
 *   <li><b>Siege works</b> E: +1 a day (+0.5 with 08's Arsenal core building); an assault needs E &gt;= 2, or 4 against a
 *       walled town (a faction or province capital, an outpost or capital with a wall). Until then the engagement is a
 *       field battle and the camp keeps building.</li>
 *   <li><b>Lifting</b>: the camp goes when the war ends, the town changes hands or is occupied, or no engagement went
 *       for it for the war's engagement interval plus {@link Settings#lapseDays} days (D-V141).</li>
 * </ul>
 * Off (the default, and on GameTest servers): every engagement may assault at once, as before Phase 7.
 */
public final class SiegeCamps
{
    /**
     * {@code playerColonies}: AI factions also camp around a player's colonies (part 3, design 11.4; no assault, the timer
     * ends in the surrender term); {@code indemnity}: the share of the player's faction's last 30 days' income it owes then.
     */
    public record Settings(boolean enabled, int lapseDays, boolean playerColonies, double indemnity)
    {
        public Settings(final boolean enabled, final int lapseDays)
        {
            this(enabled, lapseDays, true, INDEMNITY);
        }

        public static Settings off()
        {
            return new Settings(false, 3);
        }

        public static Settings defaults()
        {
            return new Settings(true, 3);
        }
    }

    public static final double T_MIN = 2;
    public static final double T_MAX = 20;
    public static final double FOOD_WEIGHT = 0.5;
    public static final double GUARD_WEIGHT = 0.5;
    public static final double HARBOUR = 2;
    public static final double MILITARY = 1.2;
    public static final double WORKS_PER_DAY = 1;
    public static final double ARSENAL = 0.5;
    public static final double OPEN_WORKS = 2;
    public static final double WALLED_WORKS = 4;
    /** Food days counted when a town has no food need (nobody to feed). */
    public static final double NO_NEED_DAYS = 10;
    /** A blockading port within this many chunks of the besieged town. */
    public static final int BLOCKADE_CHUNKS = 64;
    public static final String PORT_ROLE = "port";
    public static final String COASTAL = "coastal";
    public static final String PORT_BUILDING = "fisherman";
    public static final String ARSENAL_CORE = "arsenal";
    /** Design 11.1: a player's colony that gives in owes 20 % of its faction's 30-day income. */
    public static final double INDEMNITY = 0.2;

    public static volatile Settings settings = Settings.off();

    private SiegeCamps()
    {
    }

    // ------------------------------------------------------------------------------------------------ formulas

    /** Design 11.1's base timer: clamp(2 + 0.5 x foodDays + 0.5 x guards, 2, 20) x 1.2 with a Military governor. */
    public static double timer(final double foodDays, final int guards, final boolean military)
    {
        final double t = MathUtil.clamp(T_MIN + FOOD_WEIGHT * Math.max(0, foodDays) + GUARD_WEIGHT * Math.max(0, guards), T_MIN, T_MAX);
        return MathUtil.round2(t * (military ? MILITARY : 1));
    }

    /** The timer today: the base, doubled while the town has a harbour and is not blockaded. */
    public static double timer(final double base, final boolean harbour, final boolean blockaded)
    {
        return MathUtil.round2(base * (harbour && !blockaded ? HARBOUR : 1));
    }

    /** Works needed before an assault. */
    public static double required(final boolean walled)
    {
        return walled ? WALLED_WORKS : OPEN_WORKS;
    }

    /** Food days of a town: its food stock over its daily need. */
    public static double foodDays(final Settlement s)
    {
        final double need = Economy.consumption(s).getOrDefault(Resource.FOOD, 0.0);
        return need <= 0 ? NO_NEED_DAYS : MathUtil.round2(Math.max(0, s.stock(Resource.FOOD)) / need);
    }

    /** A harbour: the settlement's role {@code port}, or coastal terrain with a fisherman's hut (the stand-in port, D-V142). */
    public static boolean harbour(final Settlement s)
    {
        if (PORT_ROLE.equals(s.role))
        {
            return true;
        }
        if (s.terrain == null || !s.terrain.contains(COASTAL))
        {
            return false;
        }
        for (final com.aexm.colonynations.settlement.BuildingRecord b : s.buildings)
        {
            if (PORT_BUILDING.equals(b.type) && b.level > 0)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Blockaded: the besieger has naval capacity (03's naval drive or Seafaring trait, or a working {@code bridge_harbor}
     * joint project) and a standing coastal settlement within {@link #BLOCKADE_CHUNKS} chunks of the town.
     */
    public static boolean blockaded(final WorldState state, final Content content, final Nation besieger, final Settlement town)
    {
        if (besieger == null || town == null)
        {
            return false;
        }
        final ExpansionDriveDef drive = TerritoryInputs.drive(content, besieger);
        final boolean naval = drive != null && TerritoryInputs.naval(drive, besieger) || TerritoryInputs.harbour(state, besieger);
        if (!naval)
        {
            return false;
        }
        final double reach = BLOCKADE_CHUNKS * 16.0;
        for (final String id : besieger.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s == null || s.state == SettlementState.RUIN || s.dimension == null || !s.dimension.equals(town.dimension)
                || s.terrain == null || !s.terrain.contains(COASTAL))
            {
                continue;
            }
            final double dx = s.x - town.x;
            final double dz = s.z - town.z;
            if (dx * dx + dz * dz <= reach * reach)
            {
                return true;
            }
        }
        return false;
    }

    /** Walled: a faction capital, a province capital, an AI capital with a wall (design 3.4) or an outpost with a wall level. */
    public static boolean walled(final WorldState state, final Settlement s)
    {
        final Nation owner = s.nation == null ? null : state.nation(s.nation);
        if (owner != null && s.id.equals(owner.capital))
        {
            return true;
        }
        if (SiteTiers.provinceCapital(state, s))
        {
            return true;
        }
        final com.aexm.colonynations.overhaul.tier.CapitalWallRecord w = state.overhaul.walls.get(s.id);
        if (w != null && w.level > 0)
        {
            return true;
        }
        final OutpostRecord r = Outposts.isOutpost(s) ? Outposts.record(state, s) : null;
        return r != null && r.wallLevel > 0;
    }

    /** Works a day for {@code besieger}: 1, or 1.5 with a standing Arsenal core building. */
    public static double worksPerDay(final WorldState state, final String besieger)
    {
        final CapitalRecord r = state.capitals.get(besieger);
        if (r != null)
        {
            for (final CapitalRecord.Core c : r.core)
            {
                if (c != null && ARSENAL_CORE.equals(c.type) && c.level > 0)
                {
                    return WORKS_PER_DAY + ARSENAL;
                }
            }
        }
        return WORKS_PER_DAY;
    }

    /** A Military governor rules the town (6). */
    public static boolean military(final WorldState state, final Settlement s)
    {
        final GovernorRecord g = Governors.of(state, s);
        return g != null && Governors.Spec.MILITARY.id().equals(g.spec);
    }

    // ------------------------------------------------------------------------------------------------ the camp

    public static SiegeRecord get(final WorldState state, final String settlement)
    {
        return settlement == null ? null : state.overhaul.sieges.get(settlement);
    }

    /**
     * The town of {@code d} that {@code a} camps around in {@code w} (the oldest camp; null while off), so the next
     * engagement keeps at it instead of starting over elsewhere.
     */
    public static Settlement camp(final WorldState state, final War w, final Nation a, final Nation d)
    {
        if (!settings.enabled())
        {
            return null;
        }
        SiegeRecord best = null;
        for (final SiegeRecord r : state.overhaul.sieges.values())
        {
            if (w.id.equals(r.war) && a.id.equals(r.besieger) && (best == null || r.startDay < best.startDay))
            {
                final Settlement s = state.settlement(r.settlement);
                if (s != null && d.id.equals(s.nation) && s.state != SettlementState.RUIN && !com.aexm.colonynations.war.Wars.occupied(state, s.id))
                {
                    best = r;
                }
            }
        }
        return best == null ? null : state.settlement(best.settlement);
    }

    /** Today's timer of {@code r}. */
    public static double timerToday(final WorldState state, final Content content, final SiegeRecord r)
    {
        final Settlement s = state.settlement(r.settlement);
        if (s == null)
        {
            return r.base;
        }
        return timer(r.base, harbour(s), blockaded(state, content, state.nation(r.besieger), s));
    }

    /**
     * An engagement of {@code w}'s attacker {@code a} goes for {@code target}: true when it may assault now (sieges off,
     * or the camp's works are enough); otherwise the camp is started or kept and the engagement is a field battle.
     */
    public static boolean assault(final WorldState state, final Content content, final War w, final Nation a, final Settlement target, final long day)
    {
        if (!settings.enabled())
        {
            return true;
        }
        SiegeRecord r = get(state, target.id);
        if (r != null && (!w.id.equals(r.war) || !a.id.equals(r.besieger)))
        {
            state.overhaul.sieges.remove(target.id);
            r = null;
        }
        if (r == null)
        {
            r = start(state, w, a, target, day);
        }
        r.lastEngaged = day;
        return r.works >= required(walled(state, target));
    }

    /** A new camp around {@code target} with its base timer. */
    public static SiegeRecord start(final WorldState state, final War w, final Nation a, final Settlement target, final long day)
    {
        final SiegeRecord r = new SiegeRecord();
        r.settlement = target.id;
        r.war = w.id;
        r.besieger = a.id;
        r.defender = target.nation;
        r.startDay = day;
        r.lastDay = day;
        r.lastEngaged = day;
        // Part 3 (D-V156): Colony Nations does not read a player's warehouses, so his colony counts NO_NEED_DAYS of food.
        r.base = timer(playerColony(state, target) ? NO_NEED_DAYS : foodDays(target), WallDay.guards(target), military(state, target));
        state.overhaul.sieges.put(target.id, r);
        return r;
    }

    /** A player's colony: built by the player, or a settlement of a player's faction. */
    public static boolean playerColony(final WorldState state, final Settlement s)
    {
        final Nation owner = s.nation == null ? null : state.nation(s.nation);
        return s.playerOwned || owner != null && !owner.isAi();
    }

    /**
     * Part 3 (design 11.4): AI faction {@code ai}, ahead in {@code w}'s engagement, camps around a player's colony (or keeps
     * its camp there). No assault ever follows: the camp counts its days, and when they reach the timer the colony pays
     * the surrender term ({@code Wars.surrendered}). Null while off or with {@code playerColonies} off.
     */
    public static SiegeRecord besiegeColony(final WorldState state, final War w, final Nation ai, final Settlement colony, final long day)
    {
        // A player's outpost is besieged and taken by the Outposts rules (Sieges.besiegeOutpost, Fates), never camped here.
        if (!settings.enabled() || !settings.playerColonies() || ai == null || colony == null || !ai.isAi() || !playerColony(state, colony)
            || com.aexm.colonynations.outpost.Outposts.isOutpost(colony)
            || colony.state == SettlementState.RUIN || com.aexm.colonynations.war.Wars.occupied(state, colony.id))
        {
            return null;
        }
        SiegeRecord r = get(state, colony.id);
        if (r != null && (!w.id.equals(r.war) || !ai.id.equals(r.besieger)))
        {
            state.overhaul.sieges.remove(colony.id);
            r = null;
        }
        if (r == null)
        {
            r = start(state, w, ai, colony, day);
        }
        r.lastEngaged = day;
        return r;
    }

    /** A raid of {@code ai} on {@code settlement} in {@code w} keeps its camp there standing (no camp is started). */
    public static void engaged(final WorldState state, final War w, final Nation ai, final String settlement, final long day)
    {
        final SiegeRecord r = get(state, settlement);
        if (r != null && w.id.equals(r.war) && ai != null && ai.id.equals(r.besieger))
        {
            r.lastEngaged = day;
        }
    }

    /** The camps around {@code faction}'s settlements and those it keeps, oldest first. */
    public static List<SiegeRecord> involving(final WorldState state, final String faction)
    {
        final List<SiegeRecord> out = new ArrayList<>();
        for (final SiegeRecord r : state.overhaul.sieges.values())
        {
            if (faction.equals(r.defender) || faction.equals(r.besieger))
            {
                out.add(r);
            }
        }
        out.sort(java.util.Comparator.comparingLong((SiegeRecord r) -> r.startDay).thenComparing(r -> r.settlement));
        return out;
    }

    /** The camp is gone (the town was taken, or the siege ended). */
    public static void end(final WorldState state, final String settlement)
    {
        if (settlement != null)
        {
            state.overhaul.sieges.remove(settlement);
        }
    }

    /**
     * One day of {@code w}'s camps (Colony Nations day {@code day}; {@code every} the war's engagement interval): lifted
     * camps go, the others gain a day and their works; returns the settlements that surrender today (their camps
     * removed). Nothing while off (the camps wait).
     */
    public static List<String> day(final WorldState state, final Content content, final War w, final long day, final int every)
    {
        final List<String> out = new ArrayList<>();
        if (!settings.enabled() || state.overhaul.sieges.isEmpty())
        {
            return out;
        }
        for (final SiegeRecord r : List.copyOf(state.overhaul.sieges.values()))
        {
            if (!w.id.equals(r.war))
            {
                continue;
            }
            final Settlement s = state.settlement(r.settlement);
            if (!w.running() || s == null || s.state == SettlementState.RUIN || !r.defender.equals(s.nation) || com.aexm.colonynations.war.Wars.occupied(state, s.id)
                || state.nation(r.besieger) == null || day - r.lastEngaged > every + settings.lapseDays())
            {
                state.overhaul.sieges.remove(r.settlement);
                continue;
            }
            if (r.lastDay >= day)
            {
                continue;
            }
            r.days += (int) Math.min(day - r.lastDay, Integer.MAX_VALUE);
            r.works = MathUtil.round2(r.works + worksPerDay(state, r.besieger) * (day - r.lastDay));
            r.lastDay = day;
            if (r.days >= timerToday(state, content, r))
            {
                state.overhaul.sieges.remove(r.settlement);
                out.add(r.settlement);
            }
        }
        return out;
    }

    /** Camps of wars that no longer run (or switched off): removed. */
    public static void prune(final WorldState state)
    {
        final Map<String, SiegeRecord> sieges = state.overhaul.sieges;
        sieges.values().removeIf(r -> {
            for (final War w : state.wars)
            {
                if (w.id.equals(r.war))
                {
                    return !w.running();
                }
            }
            return true;
        });
    }
}
