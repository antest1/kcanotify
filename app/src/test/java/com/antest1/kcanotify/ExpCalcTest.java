package com.antest1.kcanotify;

import static org.junit.Assert.assertEquals;

import com.antest1.kcanotify.viewmodel.ExpCalcViewModel;

import org.junit.Test;

public class ExpCalcTest {
    @Test
    public void mapExpAppliesRankMultipliers() {
        assertEquals(120, ExpCalcViewModel.getMapExp("100", false, false, ExpCalcViewModel.RANK_S));
        assertEquals(100, ExpCalcViewModel.getMapExp("100", false, false, ExpCalcViewModel.RANK_A));
        assertEquals(100, ExpCalcViewModel.getMapExp("100", false, false, ExpCalcViewModel.RANK_B));
        assertEquals(80, ExpCalcViewModel.getMapExp("100", false, false, ExpCalcViewModel.RANK_C));
        assertEquals(70, ExpCalcViewModel.getMapExp("100", false, false, ExpCalcViewModel.RANK_D));
    }

    @Test
    public void mapExpAppliesMvpAndFlagship() {
        assertEquals(2, ExpCalcViewModel.getMapExp("1", true, false, ExpCalcViewModel.RANK_A));
        assertEquals(15, ExpCalcViewModel.getMapExp("10", false, true, ExpCalcViewModel.RANK_A));
        assertEquals(3, ExpCalcViewModel.getMapExp("1", true, true, ExpCalcViewModel.RANK_S));
    }

    @Test
    public void mapExpUsesSafeFallbacks() {
        assertEquals(1, ExpCalcViewModel.getMapExp("", false, false, ExpCalcViewModel.RANK_A));
        assertEquals(1, ExpCalcViewModel.getMapExp("0", false, false, ExpCalcViewModel.RANK_A));
        assertEquals(123456789,
                ExpCalcViewModel.getMapExp("1234567890", false, false, ExpCalcViewModel.RANK_A));
    }

    @Test
    public void screenResultUsesRemainingExpAndCeil() {
        ExpCalcViewModel.ScreenResult result =
                ExpCalcViewModel.calcScreen(0, 1000, "30", false, false,
                        ExpCalcViewModel.RANK_A);
        assertEquals(30, result.mapExp);
        assertEquals(1000, result.remainExp);
        assertEquals(34, result.counter);

        result = ExpCalcViewModel.calcScreen(100, 50, "10", false, false,
                ExpCalcViewModel.RANK_A);
        assertEquals(0, result.remainExp);
        assertEquals(0, result.counter);

        result = ExpCalcViewModel.calcScreen(0, 100, "30", true, true,
                ExpCalcViewModel.RANK_S);
        assertEquals(108, result.mapExp);
        assertEquals(1, result.counter);
    }

    @Test
    public void levelAndRankListsMatchTheXml() {
        String[] ranks = ExpCalcViewModel.getRankList();
        assertEquals(5, ranks.length);
        assertEquals("S", ranks[0]);
        assertEquals("D", ranks[4]);
        assertEquals(188, ExpCalcViewModel.LEVEL_MAX);
    }
}
