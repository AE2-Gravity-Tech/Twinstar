package com.lumina.twinstar.metrics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatchMeterTest {
    @Test
    void nestedCallsAreCountedOnceAndShortOrdersFlush() {
        var lines = new ArrayList<String>();
        var meter = new DispatchMeter(lines::add);
        meter.machines(80);
        meter.dispatch(true, 120);
        meter.push(200, 300, true, 10);
        meter.push(50, 20, false, 5);
        meter.reused();
        meter.dispatch(false, 600);
        meter.tick(false, 900, 1, 100);
        assertTrue(lines.isEmpty());
        meter.tick(false, 100, 900, 1_000_000_001L);
        assertEquals("[TwinStar dispatch] windowMs=1000 pushes=2 reused=1 refused=1 acceptedRuns=10 bytes=1000"
                + " machineTick=80 machineDispatch=120 counters=250 providerCall=320 dispatchOther=30 hubOther=200",
                lines.get(0));
        meter.tick(true, -1, 2_000_000_000L, 2_001_000_000L);
        assertEquals("[TwinStar dispatch] windowMs=1 pushes=0 reused=0 refused=0 acceptedRuns=0 bytes=unknown", lines.get(1));
    }
}
