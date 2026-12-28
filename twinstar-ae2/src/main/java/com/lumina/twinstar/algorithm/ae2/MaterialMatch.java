package com.lumina.twinstar.algorithm.ae2;

import org.jetbrains.annotations.Nullable;

/** Whether the materials written in a pattern are those of a recipe (plain numbers, no Minecraft classes). */
final class MaterialMatch {
    private MaterialMatch() {
    }

    /**
     * How many runs of a recipe giving {@code perRun} make {@code written} of its result; 0 when no whole number does. A run gives
     * what the pattern says, so 1 plank written for a log would lose the other 3.
     */
    static long runs(long written, long perRun) {
        return written > 0 && perRun > 0 && written % perRun == 0 ? written / perRun : 0;
    }

    /**
     * Each need {@code runs} times, each from a material that is right for it: a max flow from the needs to the materials (a few
     * nodes, small numbers). Nothing may be left over: a run uses up all the pattern lists, so a diamond written next to the log of
     * the planks would be gone for nothing.
     *
     * @param fits    [need][material]: the material is right for the need
     * @param amounts of each material
     */
    static boolean matches(boolean[][] fits, long runs, long[] amounts) {
        return share(fits, runs, amounts) != null;
    }

    /** As {@link #matches}: [need][material], how many runs' worth of the need the material supplies; null when they do not match. */
    static long @Nullable [][] share(boolean[][] fits, long runs, long[] amounts) {
        int n = fits.length, m = amounts.length;
        // nodes: 0 source, 1..n needs, n+1..n+m materials, n+m+1 sink
        int size = n + m + 2, sink = size - 1;
        long[][] cap = new long[size][size];
        for (int i = 0; i < n; i++) {
            cap[0][1 + i] = runs;
            for (int j = 0; j < m; j++)
                if (fits[i][j])
                    cap[1 + i][1 + n + j] = Long.MAX_VALUE / 4;
        }
        for (int j = 0; j < m; j++)
            cap[1 + n + j][sink] = amounts[j];
        long flow = 0, want = Math.multiplyExact(runs, (long) n), given = 0;
        for (long amount : amounts)
            given = Math.addExact(given, amount);
        if (given != want)
            return null;
        while (flow < want) {
            int[] prev = new int[size];
            java.util.Arrays.fill(prev, -1);
            prev[0] = 0;
            java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
            queue.add(0);
            while (!queue.isEmpty() && prev[sink] < 0) {
                int u = queue.poll();
                for (int v = 0; v < size; v++)
                    if (prev[v] < 0 && cap[u][v] > 0) {
                        prev[v] = u;
                        queue.add(v);
                    }
            }
            if (prev[sink] < 0)
                break;
            long push = Long.MAX_VALUE;
            for (int v = sink; v != 0; v = prev[v])
                push = Math.min(push, cap[prev[v]][v]);
            for (int v = sink; v != 0; v = prev[v]) {
                cap[prev[v]][v] -= push;
                cap[v][prev[v]] += push;
            }
            flow += push;
        }
        if (flow < want)
            return null;
        long[][] share = new long[n][m];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < m; j++)
                share[i][j] = cap[1 + n + j][1 + i];
        return share;
    }
}
