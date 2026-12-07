package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.IRelationshipManager;
import com.aexm.colonyrelations.api.Memory;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.StatChange;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.api.event.RelationshipStatChangeEvent;
import com.aexm.colonyrelations.api.event.RelationshipStateChangeEvent;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.content.TraitWeight;
import com.aexm.colonyrelations.core.life.LifeClock;
import com.aexm.colonyrelations.core.romance.PlayerMarriage;
import com.aexm.colonyrelations.data.ColonyRelationsSavedData;
import com.aexm.colonyrelations.integration.Faiths;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.util.Tuple;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Server-side relationships of one colony; implements the public {@link IRelationshipManager}.
 * <p>
 * All changes go: listeners ({@link RelationshipStatChangeEvent}) → trait multipliers and diminishing returns →
 * RomanceGate. The gate is last and is also re-applied on every read ({@link #sanitize}), so romance can never stick
 * to a pair that includes a child, whatever an old save, a listener or another mod did.
 */
public final class RelationsService implements IRelationshipManager
{
    private static final Map<String, RelationsService> CACHE = new HashMap<>();
    private static final Random RANDOM = new Random();

    private final IColony colony;

    private RelationsService(final IColony colony)
    {
        this.colony = colony;
    }

    public static RelationsService of(final IColony colony)
    {
        return CACHE.computeIfAbsent(colony.getDimension().location() + "|" + colony.getID(), k -> new RelationsService(colony));
    }

    public static void clearCache()
    {
        CACHE.clear();
    }

    public IColony colony()
    {
        return colony;
    }

    // ---- storage -------------------------------------------------------------------------------------------------

    @Nullable
    private ColonyRelationsSavedData saved()
    {
        return colony.getWorld() instanceof ServerLevel level ? ColonyRelationsSavedData.get(level, colony.getID()) : null;
    }

    public ColonyBook book()
    {
        final ColonyRelationsSavedData s = saved();
        return s == null ? new ColonyBook() : s.book();
    }

    public void markDirty()
    {
        final ColonyRelationsSavedData s = saved();
        if (s != null)
        {
            s.setDirty();
        }
    }

    /**
     * Current day on the colony's own clock ({@link LifeClock}). It equals the world's day count (day/night cycle, so
     * sleeping through the night advances it) until the world clock is set back or far forward, or the colony goes
     * inactive; from then on it simply keeps counting, so nothing stamped with a day ever ends up in the future.
     */
    public long today()
    {
        final long clock = book().mark(LifeClock.CLOCK, Long.MIN_VALUE);
        return clock == Long.MIN_VALUE ? Math.floorDiv(colony.getWorld().getDayTime(), 24000L) : LifeClock.dayOf(clock);
    }

    /** Current hour on the colony's own clock. */
    public long nowHour()
    {
        final long clock = book().mark(LifeClock.CLOCK, Long.MIN_VALUE);
        return clock == Long.MIN_VALUE ? Math.floorDiv(colony.getWorld().getDayTime(), 1000L) : clock;
    }

    @Nullable
    public ICitizenData citizen(final int id)
    {
        return colony.getCitizenManager().getCivilian(id);
    }

    @Nullable
    private ICitizenData citizen(final PartyRef ref)
    {
        return ref.isCitizen() ? citizen(ref.citizenId()) : null;
    }

    // ---- RomanceGate adapter ---------------------------------------------------------------------------------------

    /**
     * RomanceGate for two parties of this colony. An unknown citizen (not loaded, removed) counts as a child, so the
     * gate fails closed.
     */
    public boolean canRomance(final PartyRef a, final PartyRef b)
    {
        final RomanceGate.Party pa = gateParty(a);
        final RomanceGate.Party pb = gateParty(b);
        boolean related = false;
        final ICitizenData ca = citizen(a);
        final ICitizenData cb = citizen(b);
        if (ca != null && cb != null)
        {
            related = Kin.related(ca, cb);
        }
        return RomanceGate.canRomance(pa, pb, related, RelationsConfig.gateSettings());
    }

    private RomanceGate.Party gateParty(final PartyRef ref)
    {
        if (ref.isPlayer())
        {
            return RomanceGate.Party.ofPlayer();
        }
        final ICitizenData data = citizen(ref);
        return data == null ? RomanceGate.Party.ofCitizen(true, false)
            : RomanceGate.Party.ofCitizen(data.isChild(), data.isFemale(), com.aexm.colonyrelations.integration.Vetoes.unfree(colony, ref.citizenId()));
    }

    // ---- traits --------------------------------------------------------------------------------------------------

    @Override
    public List<Trait> traits(final int citizenId)
    {
        final ColonyBook book = book();
        final List<Trait> known = book.traits(citizenId);
        if (known != null)
        {
            return known;
        }
        final ICitizenData data = citizen(citizenId);
        if (data == null)
        {
            return List.of();
        }
        final List<List<Trait>> parents = new ArrayList<>();
        final Tuple<String, String> names = data.getParents();
        if (data.isChild() && names != null)
        {
            for (final String name : new String[] {names.getA(), names.getB()})
            {
                final ICitizenData parent = byName(name);
                if (parent != null && parent.getId() != citizenId)
                {
                    final List<Trait> pt = book.traits(parent.getId());
                    parents.add(pt != null ? pt : traits(parent.getId()));
                }
            }
        }
        final List<Trait> rolled = TraitRoller.inherit(parents, TraitWeight.current(), RANDOM);
        book.setTraits(citizenId, rolled);
        markDirty();
        return rolled;
    }

    @Nullable
    private ICitizenData byName(final String name)
    {
        if (name == null || name.isEmpty())
        {
            return null;
        }
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (name.equals(c.getName()))
            {
                return c;
            }
        }
        return null;
    }

    private List<Trait> ownerTraits(final PartyRef from)
    {
        return from.isCitizen() ? traits(from.citizenId()) : List.of();
    }

    // ---- records -------------------------------------------------------------------------------------------------

    private boolean isFamily(final ICitizenData owner, final int otherId)
    {
        final ICitizenData other = citizen(otherId);
        if (owner == null || other == null)
        {
            return false;
        }
        final ICitizenData partner = owner.getPartner();
        return owner.isRelatedTo(other) || other.isRelatedTo(owner) || (partner != null && partner.getId() == otherId);
    }

    private float affinityBaseline(final PartyRef from, final PartyRef to, final RelationshipRecord rec)
    {
        if (!from.isCitizen() || !to.isCitizen())
        {
            return 0f;
        }
        final ICitizenData a = citizen(from);
        final ICitizenData b = citizen(to);
        boolean sameWork = false;
        if (a != null && b != null)
        {
            final IBuilding wa = a.getWorkBuilding();
            final IBuilding wb = b.getWorkBuilding();
            sameWork = wa != null && wb != null && wa.getPosition().equals(wb.getPosition());
        }
        // "Both primary skills > 20" needs the job's primary skill: verified API is not wired yet (Phase 2), so false.
        final float base = Compatibility.baseline(ownerTraits(from), ownerTraits(to), sameWork, false, rec.memoryNet());
        // Phase 5: faith as a mild factor (Colony Nations' Religion over IMC; 0 without it or with faithAffinity 0).
        final int weight = RelationsConfig.FAITH_AFFINITY.get();
        if (weight <= 0 || a == null || b == null)
        {
            return base;
        }
        return Compatibility.withFaith(base, Faiths.affinity(Faiths.faith(a.getUUID()), Faiths.faith(b.getUUID())), weight);
    }

    /** Catches up drift, re-applies RomanceGate and binds the tier. */
    private RelationshipRecord prepare(final RelationshipRecord rec, final PartyRef from, final PartyRef to)
    {
        final List<Trait> owner = ownerTraits(from);
        boolean changed = rec.catchUp(today(), affinityBaseline(from, to, rec), owner.contains(Trait.CHEERFUL));
        changed |= sanitize(rec, from, to);
        if (changed)
        {
            markDirty();
        }
        rec.bind(from, to, TierRules.compute(rec.get(Stat.FAMILIARITY), rec.get(Stat.AFFINITY), rec.get(Stat.TRUST),
            rec.get(Stat.RESPECT), owner.contains(Trait.GENTLE)));
        return rec;
    }

    /** RomanceGate on stored data: drops romance and romantic states from pairs that fail it. */
    private boolean sanitize(final RelationshipRecord rec, final PartyRef from, final PartyRef to)
    {
        if ((rec.get(Stat.ROMANCE) > 0 || rec.state().romantic()) && !canRomance(from, to))
        {
            rec.set(Stat.ROMANCE, 0f);
            if (rec.state().romantic())
            {
                rec.setStateUnchecked(RomanticState.NONE);
            }
            return true;
        }
        return false;
    }

    @Nullable
    public RelationshipRecord find(final PartyRef from, final PartyRef to)
    {
        final RelationshipRecord rec = book().find(from.key(), to.key());
        return rec == null ? null : prepare(rec, from, to);
    }

    /** Gets or creates the record, applying the per-citizen record cap. */
    public RelationshipRecord getOrCreate(final PartyRef from, final PartyRef to)
    {
        final ICitizenData owner = citizen(from);
        final RelationshipRecord rec = book().getOrCreate(from.key(), to.key(), today(), RelationsConfig.MAX_RECORDS_PER_CITIZEN.get(),
            id -> isFamily(owner, id));
        markDirty();
        return prepare(rec, from, to);
    }

    @Override
    public IRelationship get(final PartyRef from, final PartyRef to)
    {
        final RelationshipRecord rec = find(from, to);
        return rec != null ? rec : new Empty(from, to);
    }

    @Override
    public List<IRelationship> recordsOf(final PartyRef from)
    {
        final List<IRelationship> out = new ArrayList<>();
        for (final RelationshipRecord rec : book().outgoing(from.key()))
        {
            try
            {
                out.add(prepare(rec, from, PartyRef.fromKey(colony.getID(), rec.toKey())));
            }
            catch (final IllegalArgumentException e)
            {
                ColonyRelations.LOGGER.warn("[colonyrelations] ignoring record with a bad key {}", rec.toKey());
            }
        }
        return out;
    }

    @Override
    public float modify(final PartyRef from, final PartyRef to, final Stat stat, final float amount, final Reason reason)
    {
        if (from.equals(to) || amount == 0f)
        {
            return 0f;
        }
        if (stat == Stat.LOYALTY && !(from.isCitizen() && to.isPlayer()))
        {
            return 0f;
        }
        final RelationshipStatChangeEvent event = new RelationshipStatChangeEvent(colony, from, to, stat, amount, reason);
        if (NeoForge.EVENT_BUS.post(event).isCanceled() || event.getAmount() == 0f)
        {
            return 0f;
        }
        // RomanceGate runs after all listeners and cannot be overridden.
        if (stat == Stat.ROMANCE && !canRomance(from, to))
        {
            return 0f;
        }
        final boolean existed = book().find(from.key(), to.key()) != null;
        final RelationshipRecord rec = getOrCreate(from, to);
        if (!existed && stat != Stat.FAMILIARITY && rec.get(Stat.FAMILIARITY) <= 0f)
        {
            // Records only exist once two parties know each other (spec section 11).
            rec.set(Stat.FAMILIARITY, 1f);
        }
        float gain = event.getAmount();
        if (stat == Stat.LOYALTY && gain > 0f && from.isCitizen() && to.isPlayer())
        {
            // Spec 6: a married player gains Loyalty 25% faster from their spouse's family.
            final ICitizenData owner = citizen(from);
            if (owner != null && PlayerMarriage.familyOfSpouse(this, owner, to.playerId()))
            {
                gain *= 1.25f;
            }
            // Phase 4 (spec 4): citizens whose traits favour the player's top Reputation profile gain Loyalty faster.
            gain *= Reputation.loyaltyMultiplier(ownerTraits(from), Reputation.points(to.playerId()));
        }
        final float current = rec.get(stat);
        final float applied = StatMath.applied(gain, StatMath.traitMultiplier(ownerTraits(from), stat, gain), current, stat);
        final float real = rec.change(stat, applied, reason.id(), today());
        if (stat == Stat.ROMANCE)
        {
            updateInterest(rec, from, to);
        }
        prepare(rec, from, to);
        markDirty();
        return real;
    }

    /**
     * Sets a stat outright (no trait multiplier or diminishing returns), for facts rather than gains: a newborn's
     * bond with its parents, an event that says "Tension drops to 20". Still goes through RomanceGate.
     */
    public void setStat(final PartyRef from, final PartyRef to, final Stat stat, final float value, final Reason reason)
    {
        if (from.equals(to) || (stat == Stat.ROMANCE && !canRomance(from, to)) || (stat == Stat.LOYALTY && !(from.isCitizen() && to.isPlayer())))
        {
            return;
        }
        final RelationshipRecord rec = getOrCreate(from, to);
        if (rec.get(Stat.FAMILIARITY) <= 0f && stat != Stat.FAMILIARITY)
        {
            rec.set(Stat.FAMILIARITY, 1f);
        }
        rec.change(stat, stat.clamp(value) - rec.get(stat), reason.id(), today());
        if (stat == Stat.ROMANCE)
        {
            updateInterest(rec, from, to);
        }
        prepare(rec, from, to);
        markDirty();
    }

    /** Interested is the only automatic romantic state: Romance ≥ 20 enters it, &lt; 10 leaves it. */
    private void updateInterest(final RelationshipRecord rec, final PartyRef from, final PartyRef to)
    {
        if (rec.state() == RomanticState.NONE && rec.get(Stat.ROMANCE) >= 20)
        {
            setState(from, to, RomanticState.INTERESTED, false);
        }
        else if (rec.state() == RomanticState.INTERESTED && rec.get(Stat.ROMANCE) < 10)
        {
            setState(from, to, RomanticState.NONE, false);
        }
    }

    /**
     * Sets a romantic/family state through the state-change event and RomanceGate.
     *
     * @param mutual also set the reverse record (courting, engaged, married, ...).
     * @return true if the state was set.
     */
    public boolean setState(final PartyRef from, final PartyRef to, final RomanticState next, final boolean mutual)
    {
        final RelationshipRecord rec = getOrCreate(from, to);
        final RomanticState previous = rec.state();
        if (previous == next)
        {
            return true;
        }
        if (NeoForge.EVENT_BUS.post(new RelationshipStateChangeEvent(colony, from, to, previous, next)).isCanceled())
        {
            return false;
        }
        if (next.romantic() && !canRomance(from, to))
        {
            return false;
        }
        rec.setStateUnchecked(next);
        if (mutual)
        {
            getOrCreate(to, from).setStateUnchecked(next);
        }
        markDirty();
        return true;
    }

    @Override
    public RomanticState state(final PartyRef from, final PartyRef to)
    {
        return get(from, to).state();
    }

    @Override
    public Tier tier(final PartyRef from, final PartyRef to)
    {
        return get(from, to).tier();
    }

    public void remember(final PartyRef from, final PartyRef to, final String eventId, final int valence, final boolean permanent)
    {
        getOrCreate(from, to).remember(new Memory(eventId, today(), valence, permanent));
        markDirty();
    }

    /** Marks that the two parties were together today (affects "days apart" drift), both directions if records exist. */
    public void touch(final PartyRef a, final PartyRef b)
    {
        final long today = today();
        final RelationshipRecord ab = book().find(a.key(), b.key());
        final RelationshipRecord ba = book().find(b.key(), a.key());
        if (ab != null)
        {
            ab.touch(today);
        }
        if (ba != null)
        {
            ba.touch(today);
        }
        markDirty();
    }

    /** Citizen left the colony for good: drop its records (MineColonies' own data is untouched). */
    public void forgetCitizen(final int citizenId)
    {
        book().forget("c:" + citizenId);
        markDirty();
    }

    public void clearColony()
    {
        final ColonyRelationsSavedData s = saved();
        if (s != null)
        {
            s.clear();
        }
        CACHE.values().remove(this);
    }

    /** Placeholder for a pair that has never met. */
    private record Empty(PartyRef from, PartyRef to) implements IRelationship
    {
        @Override
        public float get(final Stat stat)
        {
            return 0f;
        }

        @Override
        public Tier tier()
        {
            return Tier.STRANGER;
        }

        @Override
        public RomanticState state()
        {
            return RomanticState.NONE;
        }

        @Override
        public List<Memory> memories()
        {
            return List.of();
        }

        @Override
        public StatChange lastChange(final Stat stat)
        {
            return null;
        }

        @Override
        public boolean exists()
        {
            return false;
        }
    }
}
