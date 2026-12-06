package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.RelationsService;

import java.util.ArrayList;
import java.util.List;

/** The life-path rules' view of the real store: every call lands in {@link RelationsService}. */
public final class ServiceRelations implements Relations
{
    private final RelationsService svc;
    private final int colonyId;

    public ServiceRelations(final RelationsService svc)
    {
        this.svc = svc;
        this.colonyId = svc.colony().getID();
    }

    private PartyRef c(final int id)
    {
        return PartyRef.citizen(colonyId, id);
    }

    @Override
    public float get(final int from, final int to, final Stat stat)
    {
        return svc.get(c(from), c(to)).get(stat);
    }

    @Override
    public float modify(final int from, final int to, final Stat stat, final float amount, final String reason)
    {
        final float applied = svc.modify(c(from), c(to), stat, amount, Reason.of(reason));
        svc.touch(c(from), c(to));
        return applied;
    }

    @Override
    public RomanticState state(final int from, final int to)
    {
        return svc.state(c(from), c(to));
    }

    @Override
    public boolean setBond(final int a, final int b, final RomanticState state)
    {
        if (state.romantic() && !svc.canRomance(c(a), c(b)))
        {
            return false;
        }
        return svc.setState(c(a), c(b), state, true);
    }

    @Override
    public void remember(final int from, final int to, final String eventId, final int valence, final boolean permanent)
    {
        // The rules name memories by their short id; stored ids carry the namespace (memory.colonyrelations.<id>).
        svc.remember(c(from), c(to), eventId.indexOf(':') < 0 ? ColonyRelations.MOD_ID + ":" + eventId : eventId, valence, permanent);
    }

    @Override
    public List<Integer> known(final int from)
    {
        final List<Integer> out = new ArrayList<>();
        for (final IRelationship r : svc.recordsOf(c(from)))
        {
            if (r.to().isCitizen())
            {
                out.add(r.to().citizenId());
            }
        }
        return out;
    }

    @Override
    public List<Trait> traits(final int citizenId)
    {
        return svc.traits(citizenId);
    }

    @Override
    public long mark(final String key, final long fallback)
    {
        return svc.book().mark(key, fallback);
    }

    @Override
    public void setMark(final String key, final long value)
    {
        svc.book().setMark(key, value);
        svc.markDirty();
    }

    @Override
    public void clearMark(final String key)
    {
        svc.book().clearMark(key);
        svc.markDirty();
    }
}
