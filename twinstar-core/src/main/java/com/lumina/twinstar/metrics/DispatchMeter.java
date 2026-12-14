package com.lumina.twinstar.metrics;

import java.util.IdentityHashMap;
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
    private final IdentityHashMap<Class<?>, ProviderStats> byProvider = new IdentityHashMap<>();

    private static final class ProviderStats {
        long pushes, runs, refused, reused, counters, calls;
    }

    public void providerPush(Class<?> type, long setup, long call, boolean accepted, long count, boolean reused) {
        push(setup, call, accepted, count);
        ProviderStats stats = byProvider.computeIfAbsent(type, ignored -> new ProviderStats());
        stats.pushes++;
        stats.counters += setup;
        stats.calls += call;
        if (accepted)
            stats.runs += Math.min(count, Long.MAX_VALUE - stats.runs);
        else
            stats.refused++;
        if (reused) {
            stats.reused++;
            reused();
        }
    }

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
        byProvider.forEach((type, stats) -> log.accept("[TwinStar provider] type=" + type.getName()
                + " pushes=" + stats.pushes + " acceptedRuns=" + stats.runs + " refused=" + stats.refused
                + " reused=" + stats.reused + (known ? " counters=" + stats.counters + " providerCall=" + stats.calls
                : " bytes=unknown")));
        byProvider.clear();
        start = total = machines = feeding = external = counters = providers = 0;
        pushes = refused = runs = reused = 0;
        known = true;
    }
}
