package com.aexm.colonyfreight.api;

import com.aexm.colonyfreight.dispatch.Classification;
import com.aexm.colonyfreight.dispatch.TaskFacts;
import org.jetbrains.annotations.Nullable;

/**
 * A priority rule another mod can register through {@link IColonyFreightApi#registerPriorityRule}.
 * Rules run after the player's own rules and before the built-in ones; the first non-null answer wins.
 * Called on the server thread, often: keep it cheap and side-effect free.
 */
@FunctionalInterface
public interface IPriorityRule
{
    @Nullable
    Classification classify(TaskFacts facts);
}
