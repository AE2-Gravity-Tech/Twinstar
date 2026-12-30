package com.lumina.twinstar.algorithm.ae2;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MaterialMatchTest {
    /** 1 log makes 4 planks: one need, the log is right for it and a diamond is not. */
    private static final boolean[][] LOG = {{true}};
    private static final boolean[][] LOG_AND_DIAMOND = {{true, false}};

    @Test
    void theRecipesOwnMaterialsMatch() {
        assertTrue(MaterialMatch.matches(LOG, 1, new long[]{1}));
        assertTrue(MaterialMatch.matches(LOG, 16, new long[]{16}));
    }

    @Test
    void theProductIsWholeRunsOfTheRecipe() {
        assertEquals(1, MaterialMatch.runs(4, 4));
        assertEquals(16, MaterialMatch.runs(64, 4));
        assertEquals(9, MaterialMatch.runs(9, 1));
        assertEquals(0, MaterialMatch.runs(1, 4), "1 log -> 1 plank loses 3");
        assertEquals(0, MaterialMatch.runs(5, 4), "2 logs -> 5 planks loses 3");
        assertEquals(0, MaterialMatch.runs(0, 4));
    }

    @Test
    void anItemTheRecipeDoesNotUseIsRefused() {
        assertFalse(MaterialMatch.matches(LOG_AND_DIAMOND, 1, new long[]{1, 1}));
    }

    @Test
    void moreOfAMaterialThanTheRunsUseIsRefused() {
        assertFalse(MaterialMatch.matches(LOG, 1, new long[]{2}));
    }

    @Test
    void tooLittleIsRefused() {
        assertFalse(MaterialMatch.matches(LOG, 2, new long[]{1}));
        assertFalse(MaterialMatch.matches(LOG_AND_DIAMOND, 1, new long[]{0, 1}));
    }

    @Test
    void differentItemsMayShareTheNeedsOfATag() {
        // a chest of 5 oak and 3 birch planks: every need takes both
        boolean[][] chest = new boolean[8][];
        java.util.Arrays.setAll(chest, i -> new boolean[]{true, true});
        assertTrue(MaterialMatch.matches(chest, 1, new long[]{5, 3}));
        assertTrue(MaterialMatch.matches(chest, 2, new long[]{13, 3}));
        assertFalse(MaterialMatch.matches(chest, 1, new long[]{8, 1}));
    }

    @Test
    void theSharesFillEveryNeedAndUseUpEveryMaterial() {
        long[][] share = MaterialMatch.share(new boolean[][]{{true, true}, {true, false}}, 3, new long[]{5, 1});
        assertArrayEquals(new long[][]{{2, 1}, {3, 0}}, share);
    }

    @Test
    void aMaterialOnlyOneNeedTakesIsLeftForIt() {
        // need 0 takes either, need 1 only the first
        boolean[][] fits = {{true, true}, {true, false}};
        assertTrue(MaterialMatch.matches(fits, 3, new long[]{3, 3}));
        assertTrue(MaterialMatch.matches(fits, 3, new long[]{5, 1}));
        assertFalse(MaterialMatch.matches(fits, 3, new long[]{2, 4}));
    }
}
