package com.lumina.twinstar.platform;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;

/**
 * One server-thread scratch buffer per ordinary AE2 provider. Only a single run of an AE2
 * processing pattern is eligible. A machine may keep the array even when it refuses the run.
 */
public final class ProviderInputs {
    public interface Owner {
        ProviderInputs twinstar$inputs();
    }

    private KeyCounter[] counters;
    private AEKey[] keys;
    private long[] amounts;
    private boolean active;
    private boolean escaped;
    private boolean reused;

    /** A nested push must use independent counters. */
    public boolean begin(int size) {
        if (active)
            return false;
        reused = counters != null && counters.length == size;
        if (!reused) {
            counters = new KeyCounter[size];
            keys = new AEKey[size];
            amounts = new long[size];
        }
        active = true;
        escaped = false;
        return true;
    }

    public void set(int slot, AEKey key, long amount) {
        // KeyCounter.clear retains its per-primary-key maps. Replace the slot when the
        // material changes so alternating recipes never accumulate old key variants.
        if (keys[slot] != key) {
            counters[slot] = new KeyCounter();
            keys[slot] = key;
            reused = false;
        } else {
            counters[slot].clear();
        }
        counters[slot].set(key, amount);
        amounts[slot] = amount;
    }

    public boolean reused() {
        return reused;
    }

    public KeyCounter[] counters() {
        return counters;
    }

    public AEKey key(int slot) {
        return keys[slot];
    }

    public long amount(int slot) {
        return amounts[slot];
    }

    public boolean owns(KeyCounter[] inputs) {
        return active && inputs == counters;
    }

    public void handedToMachine(KeyCounter[] inputs) {
        if (owns(inputs))
            escaped = true;
    }

    public void end(boolean completed) {
        if (escaped || !completed) {
            counters = null;
            keys = null;
            amounts = null;
        }
        active = false;
    }
}
