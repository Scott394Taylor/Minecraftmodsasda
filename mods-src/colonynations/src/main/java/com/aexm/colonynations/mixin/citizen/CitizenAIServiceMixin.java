package com.aexm.colonynations.mixin.citizen;

import com.aexm.colonynations.clergy.EntityAIService;
import com.aexm.colonynations.core.ServiceKeeper;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.core.entity.ai.workers.CitizenAI;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The one Mixin into MineColonies that Scott allowed (Religion decision D-R1, 2026-12-07: "Add one Mixin for services";
 * docs/religion/risks-and-questions.md): citizens walk to the temple at service and festival times. MineColonies has no
 * API for a new citizen activity (religion ground-truth Q2.7): its high-level citizen AI
 * ({@code core/entity/ai/workers/CitizenAI.java} at tag v1.21.1-1.1.1420) decides between sleep, food, sickness,
 * mourning, work and idle in the private {@code calculateNextState()} and offers no hook.
 * <ul>
 *   <li>Constructor, at its return: adds {@link EntityAIService}'s two states for this citizen, the way MineColonies adds
 *       its own minimal AIs there.</li>
 *   <li>{@code calculateNextState()}, at its return: when MineColonies chose work or idle and {@link ServiceKeeper#decide}
 *       says the citizen attends a service now, the citizen goes there instead. Every other choice (sleep, food,
 *       sickness, a raid, mourning) stays MineColonies'.</li>
 * </ul>
 * Server side only in practice (the AI runs on the server). The config is not required, so if a MineColonies update
 * renames either target the game logs an error and runs without services instead of stopping (R-R30). The marker
 * interface {@link ServiceKeeper.Hooked} tells the server whether the Mixin applied; without it real colonies get no
 * service benefit either (D-R36, Rule 9: no benefit without its cost).
 */
@Mixin(value = CitizenAI.class, remap = false)
public abstract class CitizenAIServiceMixin implements ServiceKeeper.Hooked
{
    @Shadow
    @Final
    private EntityCitizen citizen;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void colonynations$addServiceAI(final EntityCitizen entity, final CallbackInfo ci)
    {
        new EntityAIService(entity);
    }

    @Inject(method = "calculateNextState", at = @At("RETURN"), cancellable = true)
    private void colonynations$service(final CallbackInfoReturnable<IState> cir)
    {
        final IState service = ServiceKeeper.decide(citizen, cir.getReturnValue());
        if (service != null)
        {
            cir.setReturnValue(service);
        }
    }
}
