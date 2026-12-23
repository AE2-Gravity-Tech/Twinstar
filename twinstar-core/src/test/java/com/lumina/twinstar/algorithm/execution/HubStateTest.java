package com.lumina.twinstar.algorithm.execution;

import com.lumina.bridge.key.Key;
import com.lumina.bridge.key.TestKeys;
import com.lumina.twinstar.algorithm.TestGraphs;
import com.lumina.twinstar.algorithm.model.Amount;
import com.lumina.twinstar.algorithm.model.Deadline;
import com.lumina.twinstar.algorithm.model.Overlay;
import com.lumina.twinstar.algorithm.model.PatternLocation;
import com.lumina.twinstar.algorithm.planning.Planner;
import com.lumina.twinstar.port.PatternSite;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubStateTest {
    private final HubState hub = new HubState();
    private final Site site = new Site();
    private final KeyIndex index = new KeyIndex();
    private final ExecutionEnv env = new ExecutionEnv(index, null, null, null, p -> List.of(site), List.of(),
            null, 0, Long.MAX_VALUE, null);

    private static final class Site implements PatternSite {
        boolean accept;
        /** of the first material, what the machine keeps though it refuses */
        long keeps;
        long offerLimit = 3;

        @Override
        public ReusableBatch prepareReusable(Object pattern, long wanted) {
            long runs = Math.min(offerLimit, wanted);
            return new ReusableBatch(runs, () -> {
                taken.add(runs);
                return accept && (room < 0 || runs <= room);
            });
        }

        int pushes;
        /** runs it still takes this tick; negative: no limit */
        long room = -1;
        final java.util.List<Long> taken = new java.util.ArrayList<>();

        public int priority() {
            return 0;
        }

        public boolean isBusy() {
            return false;
        }

        public boolean isHub() {
            return false;
        }

        public long maxRuns(Object pattern, long wanted) {
            return room < 0 ? wanted : Math.min(wanted, room);
        }

        public boolean push(Object pattern, List<Map<Key, Long>> inputs) {
            throw new AssertionError("Expected fixed inputs");
        }

        public boolean pushFixed(Object pattern, Key[] keys, long[] amounts, long runs) {
            pushes++;
            assertEquals(TestKeys.item(0), keys[0]);
            if ("reusable".equals(pattern)) {
                assertEquals(1, runs);
                assertArrayEquals(new long[]{2, 1}, amounts);
                return accept;
            }
            if ("template".equals(pattern)) {
                assertArrayEquals(new long[]{7 * runs, runs, runs}, amounts);
                taken.add(runs);
                return true;
            }
            if ("large".equals(pattern)) {
                assertEquals(1, runs);
                assertArrayEquals(new long[]{Long.MAX_VALUE}, amounts);
                return accept;
            }
            assertEquals(TestKeys.item(1), keys[1]);
            assertArrayEquals(new long[]{2 * runs, 3 * runs}, amounts);
            amounts[0] -= keeps;
            if (room >= 0) {
                if (runs > room)
                    return false;
                room -= runs;
                taken.add(runs);
            }
            return accept;
        }
    }

    private Job job() {
        index.idOf(TestKeys.item(0));
        index.idOf(TestKeys.item(1));
        TestGraphs graph = new TestGraphs();
        graph.pattern(b -> b.input(0, 2).input(1, 3).output(2, 1).source("pattern"));
        graph.stock(0, 8).stock(1, 12);
        var snap = graph.flush();
        var plan = Planner.plan(snap, graph.stockSnapshot(), 2, Amount.of(4), new Overlay(), Deadline.NONE);
        return new Job(1, plan, snap, 0);
    }

    private Amount send(Job job) {
        return hub.dispatchEven(job, new Task(0, 1, -1, Amount.of(4)), job.snap.pattern(0), Amount.of(4),
                env, Long.MAX_VALUE);
    }

    private Job reusableJob() {
        index.idOf(TestKeys.item(0));
        index.idOf(TestKeys.item(1));
        TestGraphs graph = new TestGraphs();
        graph.pattern(b -> b.input(0, 2).container(1, 1).output(2, 4)
                .where(PatternLocation.EXTERNAL_CRAFT).source("reusable"));
        graph.stock(0, 8).stock(1, 1);
        var snap = graph.flush();
        var plan = Planner.plan(snap, graph.stockSnapshot(), 2, Amount.of(16), new Overlay(), Deadline.NONE);
        Job job = new Job(1, plan, snap, 0);
        hub.restore(job, 0);
        return job;
    }

    @Test
    void refusedReusableBatchRetriesWithFewerRuns() {
        var job = reusableJob();
        site.accept = true;
        site.offerLimit = 4;
        site.room = 2;
        assertEquals(Amount.of(2), send(job));
        assertEquals(List.of(4L, 2L), site.taken);
        assertEquals(0, site.pushes);
        assertEquals(Amount.of(4), job.inventory.get(0));
        assertEquals(Amount.ZERO, job.inventory.get(1));
        assertEquals(Amount.ONE, hub.requestedAmount(1));
        assertEquals(Amount.of(8), hub.requestedAmount(2));
    }

    @Test
    void refusedReusableBatchFallsBackToOneRun() {
        var job = reusableJob();
        site.accept = true;
        site.room = 1;
        assertEquals(Amount.ONE, send(job));
        assertEquals(List.of(3L), site.taken);
        assertEquals(1, site.pushes);
        assertEquals(Amount.of(6), job.inventory.get(0));
        assertEquals(Amount.ZERO, job.inventory.get(1));
        assertEquals(Amount.ONE, hub.requestedAmount(1));
        assertEquals(Amount.of(4), hub.requestedAmount(2));
    }

    @Test
    void returnedInputIsReservedOnceAndReturnedOnceForTheAcceptedBatch() {
        var job = reusableJob();
        var before = job.occupancy;
        var tick = new ExecutionEnv(index, null, (amount, simulate) -> amount, null,
                p -> List.of(site), List.of(), null, 0, 1_000_000_000L, null);
        hub.hubTick(tick);
        assertEquals(Amount.of(8), job.inventory.get(0));
        assertEquals(Amount.ONE, job.inventory.get(1));
        assertEquals(before, job.occupancy);
        assertFalse(hub.isRequestingAny());

        site.accept = true;
        hub.hubTick(tick);
        assertEquals(Amount.of(2), job.inventory.get(0));
        assertEquals(Amount.ZERO, job.inventory.get(1));
        assertEquals(before.sub(Amount.of(10)), hub.used);
        assertEquals(Amount.ONE, hub.requestedAmount(1));
        assertEquals(Amount.of(12), hub.requestedAmount(2));
        assertEquals(1, site.pushes);
    }

    @Test
    void externalTemplateDuplicationReusesTheSeedAfterEachDelivery() {
        for (int item = 0; item < 3; item++) {
            index.idOf(TestKeys.item(item));
        }
        var graph = new TestGraphs();
        graph.pattern(b -> b.input(0, 7).input(1, 1).input(2, 1).output(1, 2)
                .where(PatternLocation.EXTERNAL_CRAFT).source("template"));
        graph.stock(0, 224000).stock(1, 1).stock(2, 32000);
        var snap = graph.flush();
        var plan = Planner.plan(snap, graph.stockSnapshot(), 1, Amount.of(32001), new Overlay(), Deadline.NONE);
        var job = new Job(1, plan, snap, 0);
        hub.restore(job, 0);
        var tick = new ExecutionEnv(index, null, (amount, simulate) -> amount, null,
                p -> List.of(site), List.of(), null, 0, 1_000_000_000L, null);
        long sent = 0;
        for (int i = 0; i < 32 && sent < 32000; i++) {
            hub.hubTick(tick);
            long total = site.taken.stream().mapToLong(Long::longValue).sum();
            assertTrue(total > sent);
            var produced = Amount.of(2 * (total - sent));
            assertEquals(produced, hub.onInsert(1, produced, i));
            sent = total;
        }
        assertEquals(32000, sent);
        assertEquals(Amount.ZERO, job.inventory.get(0));
        assertEquals(Amount.ZERO, job.inventory.get(2));
    }

    @Test
    void refusedBatchRestoresInputsAndCapacity() {
        Job job = job();
        hub.restore(job, 0);
        Amount before = job.occupancy;
        assertEquals(Amount.ZERO, send(job));
        assertEquals(1, site.pushes);
        assertEquals(Amount.of(8), job.inventory.get(0));
        assertEquals(Amount.of(12), job.inventory.get(1));
        assertEquals(before, job.occupancy);
        assertEquals(before, hub.used);
        assertFalse(hub.isRequestingAny());
        site.accept = true;
        assertEquals(Amount.of(4), send(job));
        assertTrue(job.inventory.isEmpty());
        assertEquals(before.sub(Amount.of(20)), hub.used);
        assertEquals(Amount.of(4), hub.requestedAmount(2));
        assertEquals(Amount.of(1), hub.onInsert(2, Amount.ONE, 1));
        assertEquals(Amount.of(3), hub.requestedAmount(2));
        hub.cancel(job, env);
        assertFalse(hub.isRequestingAny());
    }

    @Test
    void refusedRunGivesBackOnlyWhatTheMachineLeft() {
        Job job = job();
        hub.restore(job, 0);
        site.keeps = 1;
        assertEquals(Amount.ZERO, send(job));
        assertEquals(Amount.of(7), job.inventory.get(0));
        assertEquals(Amount.of(12), job.inventory.get(1));
        assertFalse(hub.isRequestingAny());
    }

    @Test
    void cancelWithAFullNetworkLeavesOnlyTheStoredItems() {
        Job job = job();
        hub.restore(job, 0);
        Stock full = new Stock() {
            public Amount insert(Key key, Amount amount) {
                return Amount.ZERO;
            }

            public Amount extract(Key key, Amount amount) {
                return Amount.ZERO;
            }

            public boolean isInfinite(Key key) {
                return false;
            }
        };
        hub.cancel(job, new ExecutionEnv(index, full, null, null, p -> List.of(site), List.of(), null, 0, Long.MAX_VALUE, null));
        // what did not fit waits for room; nothing is still "to be crafted"
        assertEquals(Amount.of(8), job.inventory.get(0));
        assertTrue(job.tasks().isEmpty());
        assertTrue(job.drawLater().isEmpty());
    }

    @Test
    void shortSecondSlotRollsBackFirstSlotBeforeHalving() {
        Job job = job();
        job.inventory.set(1, Amount.of(6));
        site.accept = true;
        assertEquals(Amount.of(2), send(job));
        assertEquals(1, site.pushes);
        assertEquals(Amount.of(4), job.inventory.get(0));
        assertEquals(Amount.ZERO, job.inventory.get(1));
    }

    @Test
    void aLimitPerTickDoesNotShrinkTheNextBatch() {
        index.idOf(TestKeys.item(0));
        index.idOf(TestKeys.item(1));
        TestGraphs graph = new TestGraphs();
        graph.pattern(b -> b.input(0, 2).input(1, 3).output(2, 1).source("pattern"));
        graph.stock(0, 16).stock(1, 24);
        var snap = graph.flush();
        var plan = Planner.plan(snap, graph.stockSnapshot(), 2, Amount.of(8), new Overlay(), Deadline.NONE);
        Job job = new Job(1, plan, snap, 0);
        hub.restore(job, 0);
        site.accept = true;
        for (int tick = 0; tick < 2; tick++) {
            site.room = 3;
            assertEquals(Amount.of(3), hub.dispatchEven(job, new Task(0, 1, -1, Amount.of(8)), snap.pattern(0),
                    Amount.of(8 - 3 * tick), env, Long.MAX_VALUE));
        }
        assertEquals(List.of(3L, 3L), site.taken);
    }

    @Test
    void restoreAndUnloadRebuildOutstandingTotals() {
        Job first = job();
        Job second = job();
        first.outstanding.add(2, Amount.of(3));
        second.outstanding.add(2, Amount.of(5));
        hub.restore(first, 0);
        hub.restore(second, 0);
        assertEquals(Amount.of(8), hub.requestedAmount(2));
        hub.forgetAll();
        assertFalse(hub.isRequestingAny());
        hub.restore(second, 0);
        assertEquals(Amount.of(5), hub.requestedAmount(2));
    }

    @Test
    void overflowingSlotSplitsIntoExactSingleRuns() {
        index.idOf(TestKeys.item(0));
        TestGraphs graph = new TestGraphs();
        Amount total = Amount.of(BigInteger.valueOf(Long.MAX_VALUE).shiftLeft(1));
        graph.pattern(b -> b.input(0, Long.MAX_VALUE).output(2, 1).source("large"));
        graph.stock(0, total);
        var snap = graph.flush();
        var plan = Planner.plan(snap, graph.stockSnapshot(), 2, Amount.of(2), new Overlay(), Deadline.NONE);
        Job job = new Job(1, plan, snap, 0);
        hub.restore(job, 0);
        assertEquals(total, job.inventory.get(0));
        site.accept = true;
        assertEquals(Amount.of(2), hub.dispatchEven(job, new Task(0, 1, -1, Amount.of(2)), snap.pattern(0),
                Amount.of(2), env, Long.MAX_VALUE));
        assertEquals(2, site.pushes);
        assertTrue(job.inventory.isEmpty());
        assertEquals(plan.usage.sub(total), hub.used);
    }
}
