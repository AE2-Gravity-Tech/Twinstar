package com.lumina.twinstar.algorithm.ae2;

import java.math.BigInteger;
import java.util.Map;
import java.util.function.Supplier;

/** One server-thread read pass. Read ordinary inventories separately only if AE2 lost precision. */
final class StockTotals<K> {
    private final Supplier<Map<K, BigInteger>> readOrdinary;
    private Map<K, BigInteger> ordinary;

    StockTotals(Supplier<Map<K, BigInteger>> readOrdinary) {
        this.readOrdinary = readOrdinary;
    }

    BigInteger exact(K key, long reported, BigInteger big) {
        // An unsaturated counter already includes the big disks. A stale cache may lag their writes.
        if (reported >= 0 && reported < Long.MAX_VALUE && big.bitLength() < 64)
            return big.max(BigInteger.valueOf(reported));
        if (ordinary == null)
            ordinary = readOrdinary.get();
        BigInteger sum = big.add(ordinary.getOrDefault(key, BigInteger.ZERO));
        // never less than what AE2 itself counts: the scan may not see every kind of storage
        return sum.max(BigInteger.valueOf(Math.max(0, reported)));
    }
}
