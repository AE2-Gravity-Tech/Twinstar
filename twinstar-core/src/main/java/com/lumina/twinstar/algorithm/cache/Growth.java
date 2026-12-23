package com.lumina.twinstar.algorithm.cache;

import java.util.List;
import java.util.Random;

/**
 * Does a loop grow: is there a mix of its recipes after which no member is down and the members together are up?
 * One method for a loop of two items and of hundreds: a simplex in floating point over
 * <pre>largest Σ (N x)  with  −N x ≤ 0,  Σ x ≤ 1,  x ≥ 0</pre>
 * where N says what one run of each recipe adds of each member. Running nothing is always allowed, so there is
 * nothing to find first: the answer is yes as soon as the sum rises above nothing.
 */
final class Growth {
    /** a gain below this is rounding */
    private static final double GAIN = 1e-9;
    /** the members' zero limits are shifted apart by about this much, or the pivots could circle */
    private static final double APART = 1e-13;
    private static final double TINY = 1e-11;

    private Growth() {
    }

    /** {@code recipes}: for each its net amount per member, as (member, amount) pairs in the two arrays. */
    record Column(int[] member, double[] amount) {
    }

    static boolean grows(int members, List<Column> recipes, long deadline) {
        return grown(members, recipes, deadline) != null;
    }

    /**
     * The members the first growing mix found is up in, or null when the loop does not grow. A loop of hundreds of
     * members can hold a small part that grows beside a part that only uses itself up (coolant: 500 liquid helium in,
     * 250 helium back): only what the growth itself yields is made by the loop. Never empty: when the gain is spread too
     * thin to tell, the member up the most.
     */
    static boolean[] grown(int members, List<Column> recipes, long deadline) {
        int n = recipes.size();
        if (n == 0)
            return null;
        int rows = members + 1;                 // one per member, and the one that bounds the mix
        int width = n + rows;                   // recipes, then one slack per row
        double[][] t = new double[rows][width];
        double[] limit = new double[rows];
        double[] gain = new double[width];
        Random shift = new Random(1);
        for (int j = 0; j < n; j++) {
            Column c = recipes.get(j);
            double size = 0;
            for (double a : c.amount())
                size = Math.max(size, Math.abs(a));
            if (size == 0)
                continue;
            for (int s = 0; s < c.member().length; s++) {
                double a = c.amount()[s] / size;    // a recipe counted in its own unit: only the mix changes
                t[c.member()[s]][j] -= a;
                gain[j] += a;
            }
            t[members][j] = 1;
        }
        for (int i = 0; i < rows; i++) {
            t[i][n + i] = 1;
            limit[i] = i < members ? APART * (1 + shift.nextDouble()) : 1;
        }
        double total = 0;
        int[] used = new int[width];
        int[] basis = new int[rows];
        for (int i = 0; i < rows; i++)
            basis[i] = n + i;
        for (int pivot = 0; pivot < 20 * width && (pivot % 64 != 0 || System.nanoTime() < deadline); pivot++) {
            int in = -1;
            double best = GAIN;
            for (int j = 0; j < width; j++)
                if (gain[j] > best) {
                    best = gain[j];
                    in = j;
                }
            if (in < 0)
                return null;
            int out = -1;
            double ratio = Double.POSITIVE_INFINITY;
            for (int i = 0; i < rows; i++) {
                double a = t[i][in];
                if (a <= TINY)
                    continue;
                double r = limit[i] / a;
                if (r < ratio || r == ratio && a > t[out][in]) {
                    ratio = r;
                    out = i;
                }
            }
            if (out < 0)
                return all(members);    // the sum rises without end: cannot tell which part, so the whole loop
            double a = t[out][in];
            double[] row = t[out];
            int count = 0;
            for (int j = 0; j < width; j++)
                if (row[j] != 0) {
                    row[j] /= a;
                    used[count++] = j;
                }
            limit[out] /= a;
            for (int i = 0; i < rows; i++) {
                double f = t[i][in];
                if (i == out || f == 0)
                    continue;
                for (int c = 0; c < count; c++) {
                    int j = used[c];
                    t[i][j] -= f * row[j];
                    if (Math.abs(t[i][j]) < TINY)
                        t[i][j] = 0;
                }
                limit[i] = Math.max(0, limit[i] - f * limit[out]);
            }
            basis[out] = in;
            double f = gain[in];
            total += f * limit[out];
            if (total > GAIN)
                return up(members, recipes, basis, limit, n);
            for (int c = 0; c < count; c++)
                gain[used[c]] -= f * row[used[c]];
            gain[in] = 0;
        }
        return null;
    }

    /** What the mix of the basis adds to each member, in the units the columns were scaled to. */
    private static boolean[] up(int members, List<Column> recipes, int[] basis, double[] limit, int n) {
        double[] net = new double[members];
        for (int i = 0; i < basis.length; i++) {
            int j = basis[i];
            if (j >= n || limit[i] <= 0)
                continue;
            Column c = recipes.get(j);
            double size = 0;
            for (double a : c.amount())
                size = Math.max(size, Math.abs(a));
            for (int s = 0; s < c.member().length; s++)
                net[c.member()[s]] += limit[i] * c.amount()[s] / size;
        }
        boolean[] up = new boolean[members];
        boolean any = false;
        int most = 0;
        for (int m = 0; m < members; m++) {
            any |= up[m] = net[m] > TINY;
            if (net[m] > net[most])
                most = m;
        }
        if (!any)
            up[most] = true;
        return up;
    }

    private static boolean[] all(int members) {
        boolean[] up = new boolean[members];
        java.util.Arrays.fill(up, true);
        return up;
    }
}
