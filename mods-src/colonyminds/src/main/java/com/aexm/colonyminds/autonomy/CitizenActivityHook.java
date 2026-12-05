package com.aexm.colonyminds.autonomy;

import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.minecolonies.api.entity.ai.statemachine.AIEventTarget;
import com.minecolonies.api.entity.ai.statemachine.states.AIBlockingEventType;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.api.entity.ai.statemachine.states.EntityState;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.ITickRateStateMachine;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.TickingTransition;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.minecolonies.core.entity.pathfinding.navigation.EntityNavigationUtils;
import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Adds Colony Minds' states to a citizen's AI (docs B "Attaching to the citizen AI safely", A3).
 * <p>
 * Uses {@code EntityCitizen#getCitizenAI()} (public, core). Attaches only once the entity's state controller
 * is {@code ACTIVE_SERVER}, which is after {@code EntityCitizen#initTasks()} built MineColonies' {@code CitizenAI},
 * so MineColonies' own decision transition is registered first and always checked first.
 */
public final class CitizenActivityHook
{
    private static final Map<EntityCitizen, CitizenActivityHook> ATTACHED = new WeakHashMap<>();

    private final EntityCitizen citizen;
    private ActivityState pending;
    private BlockPos target;
    private long dwellUntil;
    private long startedAt;

    private CitizenActivityHook(final EntityCitizen citizen)
    {
        this.citizen = citizen;
    }

    /** Server thread. Safe to call every turn; attaches once per entity instance. */
    public static CitizenActivityHook attachIfReady(final EntityCitizen citizen)
    {
        final CitizenActivityHook existing = ATTACHED.get(citizen);
        if (existing != null)
        {
            return existing;
        }
        if (citizen.level().isClientSide() || citizen.getEntityStateController().getState() != EntityState.ACTIVE_SERVER)
        {
            return null;
        }
        final CitizenActivityHook hook = new CitizenActivityHook(citizen);
        hook.register(citizen.getCitizenAI());
        ATTACHED.put(citizen, hook);
        return hook;
    }

    /** Called by the decision layer: start this leisure activity at the next IDLE check. */
    public void request(final Activity activity, final BlockPos where, final long dwellTicks)
    {
        this.pending = ActivityState.of(activity);
        this.target = where == null ? null : where.immutable();
        this.dwellUntil = dwellTicks;
    }

    private void register(final ITickRateStateMachine<IState> ai)
    {
        // Leisure: only from IDLE, only when something is pending. Returning null leaves MineColonies' wander in charge.
        ai.addTransition(new AIEventTarget<IState>(AIBlockingEventType.EVENT,
            () -> pending != null && ai.getState() == CitizenAIState.IDLE && ColonyMindsConfig.loaded() && ColonyMindsConfig.LEISURE_LAYER.get(),
            this::startPending, 20));

        for (final ActivityState s : new ActivityState[] {ActivityState.CM_VISIT_FRIEND, ActivityState.CM_GATHER_AT_LEISURE,
            ActivityState.CM_STUDY, ActivityState.CM_REST_AT_HOME, ActivityState.CM_STROLL_SAFE})
        {
            ai.addTransition(new TickingTransition<IState>(s, () -> true, this::tickLeisure, 20));
        }

        // Emergencies run before MineColonies' own event transition (AI_BLOCKING is checked first).
        ai.addTransition(new AIEventTarget<IState>(AIBlockingEventType.AI_BLOCKING,
            () -> reactionsOn() && citizen.isOnFire() && !citizen.isInWater() && ai.getState() != ActivityState.CM_ESCAPE_FIRE,
            () -> start(ActivityState.CM_ESCAPE_FIRE), 10));
        ai.addTransition(new AIEventTarget<IState>(AIBlockingEventType.AI_BLOCKING,
            () -> reactionsOn() && citizen.isInWater() && citizen.getAirSupply() < citizen.getMaxAirSupply() * 0.3 && ai.getState() != ActivityState.CM_SURFACE,
            () -> start(ActivityState.CM_SURFACE), 10));
        for (final ActivityState s : new ActivityState[] {ActivityState.CM_ESCAPE_FIRE, ActivityState.CM_SURFACE, ActivityState.CM_RETREAT, ActivityState.CM_SHELTER})
        {
            ai.addTransition(new TickingTransition<IState>(s, () -> true, () -> tickEmergency(s), 10));
        }
    }

    private boolean reactionsOn()
    {
        return ColonyMindsConfig.loaded() && ColonyMindsConfig.PATHING_ENABLED.get() && ColonyMindsConfig.REACTIONS.get();
    }

    private IState startPending()
    {
        final ActivityState next = pending;
        pending = null;
        if (next == null || target == null)
        {
            return null;
        }
        startedAt = citizen.level().getGameTime();
        dwellUntil = startedAt + 600 + dwellUntil;
        return next;
    }

    private IState start(final ActivityState state)
    {
        startedAt = citizen.level().getGameTime();
        target = null;
        return state;
    }

    /** Walk to the target, stay a while, then hand control back to MineColonies. */
    private IState tickLeisure()
    {
        if (target == null || citizen.level().getGameTime() > dwellUntil)
        {
            return CitizenAIState.IDLE;
        }
        EntityNavigationUtils.walkToPos(citizen, target, 3, true);
        return null;
    }

    /** Stub bodies: each reaction ends after its condition clears or a timeout (docs A3). */
    private IState tickEmergency(final ActivityState state)
    {
        final long elapsed = citizen.level().getGameTime() - startedAt;
        final boolean done = switch (state)
        {
            case CM_ESCAPE_FIRE -> !citizen.isOnFire() || elapsed > 100;
            case CM_SURFACE -> citizen.getAirSupply() > citizen.getMaxAirSupply() * 0.8 || elapsed > 200;
            case CM_RETREAT, CM_SHELTER -> elapsed > 200;
            default -> true;
        };
        if (done)
        {
            return CitizenAIState.IDLE;
        }
        if (state == ActivityState.CM_SURFACE)
        {
            EntityNavigationUtils.walkToPos(citizen, citizen.blockPosition().above(3), 1, false);
        }
        // CM_ESCAPE_FIRE / CM_RETREAT / CM_SHELTER targets are chosen by the scheduler (water, home, guard tower).
        return null;
    }
}
