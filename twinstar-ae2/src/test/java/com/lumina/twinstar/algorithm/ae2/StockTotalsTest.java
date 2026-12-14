package com.lumina.twinstar.algorithm.ae2;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class StockTotalsTest {
    @Test
    void countsOrdinaryStorageOnceAcrossSaturatedAndWrappedKeys() {
        var scans = new AtomicInteger();
        var totals = new StockTotals<>(() -> {
            scans.incrementAndGet();
            return Map.of("iron", BigInteger.valueOf(5000000), "gold", BigInteger.TEN);
        });
        assertEquals(BigInteger.valueOf(40), totals.exact("copper", 40, BigInteger.TEN));
        assertEquals(0, scans.get());
        var huge = BigInteger.TEN.pow(25);
        assertEquals(huge.add(BigInteger.valueOf(5000000)), totals.exact("iron", Long.MAX_VALUE, huge));
        assertEquals(huge.add(BigInteger.TEN), totals.exact("gold", Long.MIN_VALUE, huge));
        assertEquals(huge, totals.exact("coal", Long.MAX_VALUE, huge));
        assertEquals(1, scans.get());
    }

    @Test
    void ordinaryStoragesPastALongAreSummedWithoutAnyBigStorage() {
        var twice = BigInteger.valueOf(Long.MAX_VALUE).shiftLeft(1);
        var totals = new StockTotals<>(() -> Map.of("water", twice));
        assertEquals(twice, totals.exact("water", Long.MAX_VALUE, BigInteger.ZERO));
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE), totals.exact("lava", Long.MAX_VALUE, BigInteger.ZERO));
    }
}
