package com.lumina.twinstar.algorithm.model;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;

/**
 * Sparse id → amount (missing list, a job's inventory, ...). Zero entries are removed. Iteration is
 * in ascending id order so the same input always gives the same output.
 */
public final class AmountMap {
    private static final int[] EMPTY_KEYS = new int[0];
    private final TreeMap<Integer, Amount> map = new TreeMap<>();

    /** Java memory of the map (see {@link Mem}): one tree entry, one boxed id and the amount per item. */
    public long memoryBytes() {
        long b = Mem.obj(4) + Mem.treeMap(map.size());
        for (Map.Entry<Integer, Amount> e : map.entrySet())
            b += Mem.boxedInt(e.getKey()) + e.getValue().memoryBytes();
        return b;
    }

    /** Sets the bit of every id in the map (kinds of items, counted without allocating a key array). */
    public void markKeys(java.util.BitSet into) {
        for (Integer k : map.keySet())
            into.set(k);
    }

    public Amount get(int id) {
        return map.getOrDefault(id, Amount.ZERO);
    }

    public void set(int id, Amount v) {
        if (v.isZero())
            map.remove(id);
        else
            map.put(id, v);
    }

    public void add(int id, Amount v) {
        if (!v.isZero())
            set(id, get(id).add(v));
    }

    public void sub(int id, Amount v) {
        if (!v.isZero())
            set(id, get(id).sub(v));
    }

    /** Deduct a positive machine input if present, without boxing its amount on the long path. */
    public boolean trySubtract(int id, long amount) {
        Amount have = get(id);
        if (amount <= 0 || have.signum() <= 0)
            return false;
        if (have.isBig())
            set(id, have.sub(Amount.of(amount)));
        else if (have.longValue() >= amount)
            set(id, Amount.of(have.longValue() - amount));
        else
            return false;
        return true;
    }

    public Amount remove(int id) {
        Amount v = map.remove(id);
        return v == null ? Amount.ZERO : v;
    }

    public boolean contains(int id) {
        return map.containsKey(id);
    }

    public boolean isEmpty() {
        return map.isEmpty();
    }

    public int size() {
        return map.size();
    }

    public int[] keys() {
        if (map.isEmpty())
            return EMPTY_KEYS;
        int[] keys = new int[map.size()];
        int i = 0;
        for (int key : map.keySet())
            keys[i++] = key;
        return keys;
    }

    public void forEach(BiConsumer<Integer, Amount> action) {
        map.forEach(action);
    }

    public Iterable<Map.Entry<Integer, Amount>> entries() {
        return map.entrySet();
    }

    public Amount total() {
        Amount t = Amount.ZERO;
        for (Amount v : map.values())
            t = t.add(v);
        return t;
    }

    public AmountMap copy() {
        AmountMap r = new AmountMap();
        r.map.putAll(map);
        return r;
    }

    public void clear() {
        map.clear();
    }

    @Override
    public String toString() {
        return map.toString();
    }
}
