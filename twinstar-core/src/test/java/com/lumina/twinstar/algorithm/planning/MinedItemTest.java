package com.lumina.twinstar.algorithm.planning;

import com.lumina.twinstar.algorithm.TestGraphs;
import com.lumina.twinstar.algorithm.cache.Snapshot;
import com.lumina.twinstar.algorithm.model.Amount;
import com.lumina.twinstar.algorithm.model.Deadline;
import com.lumina.twinstar.algorithm.model.LogMath;
import com.lumina.twinstar.algorithm.model.Overlay;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Raw iron ⇄ raw iron block: only a loop without an outside input makes them, and it does not grow,
 * so they are mined (priced by their stock), not impossible (found by recipeBench: 327 such items
 * in a small dev pack).
 */
class MinedItemTest {
    static final int RAW = 1, RAW_BLOCK = 2, INGOT = 3, ORE = 4;
    static final int UNPACK = 0, PACK = 1, SMELT_RAW = 2;

    private static TestGraphs iron() {
        TestGraphs g = new TestGraphs();
        g.pattern(b -> b.input(RAW_BLOCK, 1).output(RAW, 9));
        g.pattern(b -> b.input(RAW, 9).output(RAW_BLOCK, 1));
        g.pattern(b -> b.input(RAW, 1).output(INGOT, 1));
        return g;
    }

    private static Plan plan(TestGraphs g, int target, long n) {
        Snapshot s = g.flush();
        return Planner.plan(s, g.stockSnapshot(), target, Amount.of(n), new Overlay(), Deadline.NONE);
    }

    @Test
    void theLoopIsMinedNotImpossible() {
        Snapshot s = iron().stock(RAW, 100).flush();
        for (int x : new int[]{RAW, RAW_BLOCK}) {
            assertTrue(s.isMined(x), "item " + x);
            assertNotEquals(LogMath.INF, s.logCost(x));
            assertEquals(-1, s.scc(x));
        }
        assertNotEquals(LogMath.INF, s.logCost(INGOT));
    }

    @Test
    void orderingRawIronTakesABlockApart() {
        Plan p = plan(iron().stock(RAW_BLOCK, 10), RAW, 1);
        assertTrue(p.isComplete(), p.toString());
        assertEquals(Amount.ONE, p.patternTimes.get(UNPACK));
        assertEquals(Amount.ONE, p.pulled.get(RAW_BLOCK));
    }

    @Test
    void rawIronInStorageIsSmelted() {
        Plan p = plan(iron().stock(RAW, 100), INGOT, 10);
        assertTrue(p.isComplete(), p.toString());
        assertEquals(Amount.of(10), p.patternTimes.get(SMELT_RAW));
        assertEquals(Amount.of(10), p.pulled.get(RAW));
    }

    @Test
    void blocksAreTakenApartWhenRawIronRunsOut() {
        Plan p = plan(iron().stock(RAW, 3).stock(RAW_BLOCK, 2), INGOT, 10);
        assertTrue(p.isComplete(), p.toString());
        assertEquals(Amount.of(3), p.pulled.get(RAW));
        assertEquals(Amount.ONE, p.patternTimes.get(UNPACK));
    }

    @Test
    void nothingInStorageReportsTheItemItself() {
        Plan p = plan(iron(), INGOT, 10);
        assertEquals(Amount.of(10), p.missing.get(RAW), p.toString());
        assertEquals(Amount.ZERO, p.missing.get(RAW_BLOCK), p.toString());
    }

    @Test
    void stockChangesAreIncremental() {
        TestGraphs g = iron().stock(RAW, 100);
        g.flush();
        g.stock(RAW, 0).stock(RAW_BLOCK, 5);
        Snapshot inc = g.flush();
        assertFalse(g.theory.lastFlushStats().rebuilt(), "a price change of a mined item needs no rebuild");
        Snapshot full = g.theory.rebuild();
        for (int x : new int[]{RAW, RAW_BLOCK, INGOT})
            assertTrue(LogMath.sameWithin(inc.logCost(x), full.logCost(x), 1e-9), "item " + x);
    }

    @Test
    void anOutsideSourceMakesItCraftableAgain() {
        TestGraphs g = iron().stock(ORE, 50);
        assertTrue(g.flush().isMined(RAW));
        g.pattern(b -> b.input(ORE, 1).output(RAW, 2));      // e.g. an ore-doubling machine
        Snapshot s = g.flush();
        assertFalse(s.isMined(RAW));
        Plan p = plan(g, INGOT, 4);
        assertTrue(p.isComplete(), p.toString());
        assertEquals(Amount.of(2), p.pulled.get(ORE));
    }

    static final int SALT = 10, CHLORINE = 11, ACID = 12, BORIC = 13, FLUOROBORIC = 14, METHANE = 15, BORAX = 16, HF = 17, NITRITE = 18;

    /**
     * GregTech Leisure: salt is only given back by a recipe that uses up fluoroboric acid, so salt → chlorine →
     * hydrochloric acid → boric acid → fluoroboric acid → salt is a loop nothing outside feeds. Only chlorine is a mere
     * conversion (of salt); the others take borax, methane, hydrofluoric acid… from outside and are made as usual.
     */
    private static TestGraphs boron() {
        TestGraphs g = new TestGraphs();
        g.pattern(b -> b.input(SALT, 2).output(CHLORINE, 1));
        g.pattern(b -> b.input(CHLORINE, 2).input(METHANE, 1).output(ACID, 1));
        g.pattern(b -> b.input(BORAX, 23).input(ACID, 2).output(BORIC, 4));
        g.pattern(b -> b.input(BORIC, 1).input(HF, 4).output(FLUOROBORIC, 1));
        g.pattern(b -> b.input(NITRITE, 4).input(ACID, 1).input(FLUOROBORIC, 2).output(SALT, 2));
        for (int x : new int[]{SALT, CHLORINE, ACID, METHANE, BORAX, HF, NITRITE})
            g.stock(x, 1_000_000_000L);
        return g;
    }

    @Test
    void onlyTheConversionInALoopWithOutsideInputsIsMined() {
        Snapshot s = boron().flush();
        assertTrue(s.isMined(CHLORINE));
        for (int x : new int[]{ACID, BORIC, FLUOROBORIC})
            assertFalse(s.isMined(x), "item " + x);
    }

    @Test
    void minedItemTellsTheLoopThatTurnsItRound() {
        Snapshot s = boron().flush();
        // chlorine → hydrochloric acid → salt, and the salt pattern makes chlorine again
        assertArrayEquals(new int[]{CHLORINE, ACID, SALT}, s.minedCycle(CHLORINE));
        assertEquals(0, s.minedCycle(ACID).length);
        assertEquals(1, s.minedLoopCount());
    }

    @Test
    void fluoroboricAcidIsMadeFromBoricAcidNotReportedMissing() {
        // a little boric acid in storage: the old code took it as the boric acid there is and capped the order with it
        Plan p = plan(boron().stock(BORIC, 3), FLUOROBORIC, 1000);
        assertTrue(p.isComplete(), p.toString());
        assertEquals(Amount.of(1000), p.patternTimes.get(3));
        assertEquals(Amount.of(250), p.patternTimes.get(2));     // 997 boric acid made, 3 from storage, 1 short of a run
        assertEquals(Amount.of(250 * 23), p.pulled.get(BORAX));
    }

    static final int HELIUM = 30, LIQUID_HELIUM = 31, CRYSTAL = 32, COOLED = 33;

    /**
     * GregTech coolant with byproducts kept: cooling takes 500 liquid helium and gives 250 helium back beside its
     * product, and liquid helium is made from helium. A crystal that grows by itself (1 → 2) and can be made from
     * liquid helium puts all of it in one loop: the loop grows, but only the crystal does.
     */
    private static TestGraphs coolant() {
        TestGraphs g = new TestGraphs();
        g.pattern(b -> b.input(HELIUM, 1000).output(LIQUID_HELIUM, 1000));
        g.pattern(b -> b.input(CRYSTAL, 1).input(LIQUID_HELIUM, 500).output(COOLED, 1).output(HELIUM, 250));
        g.pattern(b -> b.input(CRYSTAL, 1).output(CRYSTAL, 2));
        g.pattern(b -> b.input(LIQUID_HELIUM, 1000).output(CRYSTAL, 1));
        g.stock(HELIUM, 1_000_000_000_000L);
        g.stock(CRYSTAL, 1);
        return g;
    }

    @Test
    void heliumGivenBackByCoolingComesFromStock() {
        Snapshot s = coolant().flush();
        assertTrue(s.isMined(HELIUM));
        for (int x : new int[]{LIQUID_HELIUM, CRYSTAL, COOLED}) {
            assertFalse(s.isMined(x), "item " + x);
            assertNotEquals(LogMath.INF, s.logCost(x), "item " + x);
        }
    }

    @Test
    void liquidHeliumIsMadeFromHeliumInStock() {
        Plan p = plan(coolant(), LIQUID_HELIUM, 5000);
        assertTrue(p.isComplete(), p.toString());
        assertEquals(Amount.of(5), p.patternTimes.get(0));
        assertEquals(Amount.of(5000), p.pulled.get(HELIUM));
    }

    static final int ACETIC = 40, ANHYDRIDE = 41, ETHENONE = 42, SULFURIC = 43, SUCCINIC = 44, SUCCINIC_ANHYDRIDE = 45,
            SEED_CRYSTAL = 46, ESTER = 47, SEED = 48, WHEAT = 49;

    /**
     * GregTech acetylation with byproducts kept: acetic acid → ethenone → acetic anhydride, and every pattern that uses
     * the anhydride gives the acetic acid back (2000 for 1000). A crystal growing by itself sits in the same loop.
     */
    private static TestGraphs acetyl() {
        TestGraphs g = new TestGraphs();
        g.pattern(b -> b.input(SULFURIC, 1000).input(ACETIC, 1000).output(ETHENONE, 1000));
        g.pattern(b -> b.input(ETHENONE, 1000).input(ACETIC, 1000).output(ANHYDRIDE, 1000));
        g.pattern(b -> b.input(SUCCINIC, 14).input(ANHYDRIDE, 1000).output(SUCCINIC_ANHYDRIDE, 11).output(ACETIC, 2000));
        g.pattern(b -> b.input(SEED_CRYSTAL, 1).output(SEED_CRYSTAL, 2));
        g.pattern(b -> b.input(ANHYDRIDE, 1000).output(SEED_CRYSTAL, 1));
        g.pattern(b -> b.input(SEED_CRYSTAL, 1).input(SUCCINIC_ANHYDRIDE, 1).output(ESTER, 1).output(ACETIC, 1000));
        g.stock(ACETIC, 1_000_000_000L);
        g.stock(SULFURIC, 1_000_000_000L);
        g.stock(SUCCINIC, 1_000_000_000L);
        g.stock(SEED_CRYSTAL, 1);
        return g;
    }

    @Test
    void aceticAcidGivenBackIsTakenFromStockEvenBesideAGrowingPart() {
        Snapshot s = acetyl().flush();
        assertTrue(s.isMined(ACETIC));
        for (int x : new int[]{ETHENONE, ANHYDRIDE, SUCCINIC_ANHYDRIDE, SEED_CRYSTAL, ESTER}) {
            assertFalse(s.isMined(x), "item " + x);
            assertNotEquals(LogMath.INF, s.logCost(x), "item " + x);
        }
    }

    @Test
    void seedsAFarmMultipliesStillGrow() {
        TestGraphs g = new TestGraphs();
        g.pattern(b -> b.input(SEED, 1).output(WHEAT, 1).output(SEED, 2));
        g.stock(SEED, 1);
        assertFalse(g.flush().isMined(SEED));
        Plan p = plan(g, SEED, 10);
        assertTrue(p.isComplete(), p.toString());
        assertTrue(p.patternTimes.get(0).signum() > 0, p.toString());
    }

    @Test
    void heliumInStorageIsTakenUpFrontNotWaitedForFromCooling() {
        // 100 coolings give 25,000 helium back; counting on it would make liquid helium wait for the cooling it feeds
        Plan p = plan(coolant(), COOLED, 100);
        assertTrue(p.isComplete(), p.toString());
        assertEquals(Amount.of(50_000), p.pulled.get(HELIUM));
        assertTrue(p.recycles.isEmpty(), p.toString());
    }
}
