package com.lumina.twinstar.port;

import com.lumina.bridge.key.Key;

import java.util.List;
import java.util.Map;

/**
 * One place that takes a pattern's runs (on 1.21.1 an AE2 crafting provider). Equal sites are the same place.
 */
public interface PatternSite {
    /** Higher goes first. */
    int priority();

    boolean isBusy();

    /** The hub's own, not a machine on the network. */
    boolean isHub();

    /** One synchronous offer. Consumables scale with runs, unchanged containers leave and return once. */
    record ReusableBatch(long runs, java.util.function.BooleanSupplier submit) {}

    /** No transfer until submit. Null keeps ordinary single-run dispatch. */
    default ReusableBatch prepareReusable(Object pattern, long wanted) {
        return null;
    }

    /** How many runs of {@code pattern} one push here may carry, of {@code wanted}. */
    default long maxRuns(Object pattern, long wanted) {
        return 1;
    }

    /**
     * Sends one run, or as many as {@link #maxRuns} allows with their inputs added up. {@code inputs}: slot by slot, what goes in (an empty slot sends nothing, a null one is skipped).
     * False when it is refused; a site whose machine kept part of a refused run's materials takes those out of {@code inputs},
     * and the engine gives back what is left there.
     */
    boolean push(Object pattern, List<Map<Key, Long>> inputs);

    /** {@link #push(Object, List)} with the number of runs {@code inputs} are for. */
    default boolean push(Object pattern, List<Map<Key, Long>> inputs, long runs) {
        return push(pattern, inputs);
    }

    /**
     * {@link #push(Object, List, long)} for a site that may take only some of the runs: how many it took (0 to {@code runs}).
     * The engine gives the materials of the others back to the job. The default is all or none.
     */
    default long pushRuns(Object pattern, List<Map<Key, Long>> inputs, long runs) {
        return push(pattern, inputs, runs) ? runs : 0;
    }

    /** {@link #pushFixed} with how many runs were taken, as {@link #pushRuns}. */
    default long pushFixedRuns(Object pattern, Key[] keys, long[] amounts, long runs) {
        return pushFixed(pattern, keys, amounts, runs) ? runs : 0;
    }

    /**
     * One key per slot. The arrays belong to the caller and are valid only during the call. As with {@link #push(Object, List)},
     * {@code amounts} holds what is left of the materials after a refusal.
     * Existing sites still receive independent slot maps.
     */
    default boolean pushFixed(Object pattern, Key[] keys, long[] amounts, long runs) {
        List<Map<Key, Long>> inputs = new java.util.ArrayList<>(keys.length);
        for (int i = 0; i < keys.length; i++) {
            Map<Key, Long> slot = new java.util.LinkedHashMap<>();
            slot.put(keys[i], amounts[i]);
            inputs.add(slot);
        }
        return push(pattern, inputs, runs);
    }
}
