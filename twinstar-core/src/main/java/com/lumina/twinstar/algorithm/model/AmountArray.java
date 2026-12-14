package com.lumina.twinstar.algorithm.model;

import java.math.BigInteger;
import java.util.HashMap;

/**
 * One amount per item id (B's need / done / avail / ledger, a cycle's stock, ...). Callers only see
 * {@link Amount}; inside, a {@code long[]} is the fast path and slots that overflowed are kept aside.
 */
public sealed class AmountArray permits AmountArray.Working {
    private final long[] small;
    private HashMap<Integer, BigInteger> big;   // null until some slot overflows; holds only overflowed slots

    public AmountArray(int size) {
        this.small = new long[size];
    }

    private AmountArray(long[] small, HashMap<Integer, BigInteger> big) {
        this.small = small;
        this.big = big;
    }

    public int size() {
        return small.length;
    }

    /** Dense arrays visit all slots. Pass-local arrays visit only slots written in this pass. */
    public int touchedCount() {
        return size();
    }

    public int touchedAt(int index) {
        return index;
    }

    public boolean isBig(int i) {
        return big != null && big.containsKey(i);
    }

    public Amount get(int i) {
        if (i < 0 || i >= small.length)
            return Amount.ZERO;
        if (big != null) {
            BigInteger b = big.get(i);
            if (b != null)
                return Amount.of(b);
        }
        return Amount.of(small[i]);
    }

    public int signum(int i) {
        if (i < 0 || i >= small.length)
            return 0;
        if (big != null) {
            BigInteger b = big.get(i);
            if (b != null)
                return b.signum();
        }
        return Long.signum(small[i]);
    }

    public void set(int i, Amount v) {
        if (v.isBig()) {
            if (big == null)
                big = new HashMap<>();
            big.put(i, v.bigValue());
            small[i] = 0;
        } else {
            if (big != null)
                big.remove(i);
            small[i] = v.longValue();
        }
    }

    public void add(int i, Amount v) {
        if (!v.isBig() && !isBig(i)) {
            long a = small[i];
            long b = v.longValue();
            long r = a + b;
            if (((a ^ r) & (b ^ r)) >= 0) {
                small[i] = r;
                return;
            }
        }
        set(i, get(i).add(v));
    }

    public void sub(int i, Amount v) {
        set(i, get(i).sub(v));
    }

    public AmountArray copy() {
        return new AmountArray(small.clone(), big == null ? null : new HashMap<>(big));
    }

    /** A copy resized to {@code size}; new slots are zero, slots past {@code size} are dropped. */
    public AmountArray resized(int size) {
        AmountArray r = new AmountArray(size);
        int n = Math.min(size, small.length);
        System.arraycopy(small, 0, r.small, 0, n);
        if (big != null)
            big.forEach((k, v) -> {
                if (k < size)
                    r.set(k, Amount.of(v));
            });
        return r;
    }

    /**
     * A pass reads a stable parent until it writes a slot. Trials finish before the parent
     * resumes, so discarding a trial rolls back every write, including explicit zeroes.
     */
    public static final class Working extends AmountArray {
        private static final int SHIFT = 7;
        private static final int WIDTH = 1 << SHIFT;
        private final int length;
        private final AmountArray parent;
        private final Amount[][] pages;
        private int[] touched = new int[16];
        private int count;

        public Working(int length) {
            this(length, null);
        }

        public Working(int length, AmountArray parent) {
            super(0);
            this.length = length;
            this.parent = parent;
            pages = new Amount[(length + WIDTH - 1) >>> SHIFT][];
        }

        @Override
        public int size() {
            return length;
        }

        @Override
        public Amount get(int i) {
            if (i < 0 || i >= length)
                return Amount.ZERO;
            Amount[] page = pages[i >>> SHIFT];
            Amount value = page == null ? null : page[i & (WIDTH - 1)];
            return value != null ? value : parent == null ? Amount.ZERO : parent.get(i);
        }

        @Override
        public int signum(int i) {
            return get(i).signum();
        }

        @Override
        public boolean isBig(int i) {
            return get(i).isBig();
        }

        @Override
        public void set(int i, Amount value) {
            java.util.Objects.checkIndex(i, length);
            int p = i >>> SHIFT;
            if (pages[p] == null)
                pages[p] = new Amount[WIDTH];
            int slot = i & (WIDTH - 1);
            if (pages[p][slot] == null) {
                if (count == touched.length)
                    touched = java.util.Arrays.copyOf(touched, count * 2);
                touched[count++] = i;
            }
            pages[p][slot] = value;
        }

        @Override
        public void add(int i, Amount value) {
            set(i, get(i).add(value));
        }

        @Override
        public int touchedCount() {
            return count;
        }

        @Override
        public int touchedAt(int index) {
            return touched[index];
        }

        @Override
        public AmountArray copy() {
            return resized(length);
        }

        @Override
        public AmountArray resized(int size) {
            AmountArray result = new AmountArray(size);
            for (int i = 0; i < Math.min(length, size); i++)
                result.set(i, get(i));
            return result;
        }
    }
}
