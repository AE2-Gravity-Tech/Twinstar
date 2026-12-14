package com.lumina.twinstar.metrics;

import java.util.function.Consumer;

/**
 * Optional per-hub allocation breakdown (-Dtwinstar.profileDispatch=true). All measurements
 * are on the server thread. Counter creation and provider calls are inside external dispatch.
 */
public final class DispatchMeter {
    private final Consumer<String> log;
    private long start, total, machines, feeding, external, counters, providers;
    private long pushes, refused, runs, reused;
    private boolean known = true;

    public DispatchMeter(Consumer<String> log) {
        this.log = log;
    }

    public void machines(long bytes) {
        known &= bytes >= 0;
        machines += bytes;
    }

    public void dispatch(boolean machine, long bytes) {
        known &= bytes >= 0;
        if (machine)
            feeding += bytes;
        else
            external += bytes;
    }

    public void push(long setup, long call, boolean accepted, long count) {
        known &= setup >= 0 && call >= 0;
        counters += setup;
        providers += call;
        pushes++;
        if (accepted)
            runs += Math.min(count, Long.MAX_VALUE - runs);
        else
            refused++;
    }

    public void reused() {
        reused++;
    }

    public void tick(boolean finished, long bytes, long begin, long end) {
        known &= bytes >= 0;
        if (start == 0)
            start = begin;
        total += bytes;
        if (!finished && end - start < 1_000_000_000L)
            return;
        log.accept("[TwinStar dispatch] windowMs=" + (end - start) / 1_000_000
                    + " pushes=" + pushes + " reused=" + reused + " refused=" + refused + " acceptedRuns=" + runs
                    + (known ? " bytes=" + total + " machineTick=" + machines + " machineDispatch=" + feeding
                    + " counters=" + counters + " providerCall=" + providers
                    + " dispatchOther=" + (external - counters - providers)
                    + " hubOther=" + (total - machines - feeding - external) : " bytes=unknown"));
        start = total = machines = feeding = external = counters = providers = 0;
        pushes = refused = runs = reused = 0;
        known = true;
    }
}
