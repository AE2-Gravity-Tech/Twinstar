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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Crafting patterns the hub finishes with their recipe run for real: nothing appears or goes that the recipe does not say. */
class RealRunTest {
    private static final int DUST = 0, REUSED = 1, PRODUCT = 2, BUCKET = 3, WORN = 4;

    /** The hub offers the pattern itself. */
    private static final PatternSite HUB = new PatternSite() {
        public int priority() {
            return 0;
        }

        public boolean isBusy() {
            return false;
        }

        public boolean isHub() {
            return true;
        }

        public long maxRuns(Object pattern, long wanted) {
            return 0;
        }

        public boolean push(Object pattern, List<Map<Key, Long>> inputs) {
            throw new AssertionError("made by the hub itself");
        }
    };

    /** A recipe that always gives the same. */
    private record Fixed(int[] items, long[] amounts) implements RealCrafting {
        public boolean handles(Object pattern) {
            return true;
        }

        public Outcome craft(Object pattern, int[] slotItems) {
            Amount[] out = new Amount[amounts.length];
            java.util.Arrays.setAll(out, i -> Amount.of(amounts[i]));
            return new Outcome(items.clone(), out);
        }

        public int worn(int before, Outcome after) {
            return -1;
        }
    }

    /** A tool good for {@code uses} runs: item REUSED when new, then WORN, WORN + 1, ... */
    private record Wearing(int uses, int kept) implements RealCrafting {
        public boolean handles(Object pattern) {
            return true;
        }

        public Outcome craft(Object pattern, int[] slotItems) {
            int used = slotItems[1] == REUSED ? 1 : slotItems[1] - WORN + 2;
            int[] items = used >= uses ? new int[]{PRODUCT} : new int[]{PRODUCT, WORN + used - 1};
            if (kept >= 0) {
                items = java.util.Arrays.copyOf(items, items.length + 1);
                items[items.length - 1] = kept;
            }
            Amount[] out = new Amount[items.length];
            java.util.Arrays.fill(out, Amount.ONE);
            return new Outcome(items, out);
        }

        public int worn(int before, Outcome after) {
            if (before != REUSED && before < WORN)
                return -1;
            for (int i = 0; i < after.items().length; i++)
                if (after.items()[i] >= WORN && after.items()[i] != kept)
                    return i;
            return -1;
        }
    }

    /** What the job and the network hold after {@code n} products were made. */
    private static Map<Integer, Long> run(RealCrafting crafting, long n, Consumer<TestGraphs> graphOf) {
        HubState hub = new HubState();
        KeyIndex index = new KeyIndex();
        for (int i = 0; i < 10; i++)
            index.idOf(TestKeys.item(i));
        Map<Integer, Long> net = new HashMap<>();
        TestGraphs graph = new TestGraphs();
        graphOf.accept(graph);
        var snap = graph.flush();
        var plan = Planner.plan(snap, graph.stockSnapshot(), PRODUCT, Amount.of(n), new Overlay(), Deadline.NONE);
        Job job = new Job(1, plan, snap, 0);
        hub.restore(job, 0);
        Stock stock = new Stock() {
            public Amount insert(Key key, Amount amount) {
                net.merge(index.idOf(key), amount.saturatedLong(), Long::sum);
                return amount;
            }

            public Amount extract(Key key, Amount amount) {
                return Amount.ZERO;
            }

            public boolean isInfinite(Key key) {
                return false;
            }
        };
        var env = new ExecutionEnv(index, stock, (amount, simulate) -> amount, null, p -> List.of(HUB), List.of(), null, 0, 1_000_000_000L, crafting);
        for (int i = 0; i < 5; i++)
            hub.hubTick(env);
        for (int i = 0; i < 10; i++)
            if (job.inventory.get(i).signum() > 0)
                net.merge(i, job.inventory.get(i).saturatedLong(), Long::sum);
        return net;
    }

    @Test
    void whatComesBackUnchangedIsNotAddedAgain() {
        // a master infusion crystal: the pattern keeps one copy for all runs, and the recipe gives it back each time
        var held = run(new Fixed(new int[]{PRODUCT, REUSED}, new long[]{1, 1}), 8, g -> {
            g.pattern(b -> b.input(DUST, 1).container(REUSED, 1).output(PRODUCT, 1).where(PatternLocation.HUB_INTERNAL).source("p"));
            g.stock(DUST, 8).stock(REUSED, 1);
        });
        assertEquals(Map.of(PRODUCT, 8L, REUSED, 1L), held);
    }

    @Test
    void aToolIsUsedUntilItBreaks() {
        var held = run(new Wearing(4, -1), 8, g -> {
            g.pattern(b -> b.input(DUST, 1).input(REUSED, 1).output(PRODUCT, 1).where(PatternLocation.HUB_INTERNAL).source("p"));
            g.stock(DUST, 8).stock(REUSED, 8);
        });
        assertEquals(Map.of(PRODUCT, 8L, REUSED, 6L), held);
    }

    @Test
    void manyRunsWithAToolAreMadeInParts() {
        var held = run(new Wearing(100, -1), 2500, g -> {
            g.pattern(b -> b.input(DUST, 1).input(REUSED, 1).output(PRODUCT, 1).where(PatternLocation.HUB_INTERNAL).source("p"));
            g.stock(DUST, 2500).stock(REUSED, 2500);
        });
        assertEquals(Map.of(PRODUCT, 2500L, REUSED, 2475L), held);
    }

    @Test
    void whatComesBackUnchangedNextToAToolIsNotAddedAgain() {
        var held = run(new Wearing(4, 5 + WORN), 4, g -> {
            g.pattern(b -> b.input(DUST, 1).input(REUSED, 1).container(5 + WORN, 1).output(PRODUCT, 1).where(PatternLocation.HUB_INTERNAL).source("p"));
            g.stock(DUST, 4).stock(REUSED, 4).stock(5 + WORN, 1);
        });
        assertEquals(Map.of(PRODUCT, 4L, REUSED, 3L, 5 + WORN, 1L), held);
    }
}
