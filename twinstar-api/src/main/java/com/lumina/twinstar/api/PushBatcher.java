package com.lumina.twinstar.api;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.KeyCounter;
import com.lumina.twinstar.port.PatternSite.ReusableBatch;

/**
 * Says which crafting providers take several runs of a pattern in one push: the pattern itself, with the inputs of
 * all those runs. Registered with {@link PushBatchers}; without one the engine pushes one run at a time.
 */
public interface PushBatcher {
    /** Fixed first-choice inputs only. A self-returning input is shared across all runs of the offer. */
    default ReusableBatch prepareReusable(ICraftingProvider provider, IPatternDetails pattern, long wanted) {
        return null;
    }

    /** How many runs one push to {@code provider} may carry, of {@code wanted}; 1 or less: no batching. */
    long maxRuns(ICraftingProvider provider, IPatternDetails pattern, long wanted);

    /**
     * Sends {@code runs} (2 or more) runs, for a provider this batcher allowed that many: {@code inputs}, slot by
     * slot, hold the materials of all of them. Override it where the provider takes a batch through its own entry
     * point; the default is the ordinary push, for a provider that reads the count from what it gets.
     * False when refused, and then nothing of {@code inputs} may have been taken.
     */
    default boolean push(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs, long runs) {
        return provider.pushPattern(pattern, inputs);
    }

    /**
     * Like {@link #push} for a provider that may take only some of the runs (a machine that is full part-way): how many
     * it took, 0 to {@code runs}. The materials of the runs it did not take go back to the job, so none may be kept for them.
     * The default is all or none.
     */
    default long pushRuns(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs, long runs) {
        return push(provider, pattern, inputs, runs) ? runs : 0;
    }
}
