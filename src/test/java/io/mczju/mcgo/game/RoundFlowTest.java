package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoundFlowTest {

    @Test
    void sevenWinMatchSwapsAfterSixAndOvertimesAtSixSix() {
        assertEquals(RoundFlow.Next.NEXT_ROUND,
                RoundFlow.afterRound(3, 7, 2, 1, false));
        assertEquals(RoundFlow.Next.HALF_SWAP,
                RoundFlow.afterRound(6, 7, 4, 2, false));
        assertEquals(RoundFlow.Next.NEXT_ROUND,
                RoundFlow.afterRound(6, 7, 4, 2, true));
        assertEquals(RoundFlow.Next.OVERTIME,
                RoundFlow.afterRound(12, 7, 6, 6, true));
        assertEquals(RoundFlow.Next.MATCH_END,
                RoundFlow.afterRound(13, 7, 7, 6, true));
    }

    @Test
    void earlyWinEndsMatch() {
        assertEquals(RoundFlow.Next.MATCH_END,
                RoundFlow.afterRound(10, 7, 7, 3, true));
    }

    @Test
    void evenWinRoundsKeepTotalOdd() {
        // 6 胜制 = 11 局；半场 5 回合，5-5 后第 11 局加时。
        assertEquals(RoundFlow.Next.HALF_SWAP,
                RoundFlow.afterRound(5, 6, 3, 2, false));
        assertEquals(RoundFlow.Next.OVERTIME,
                RoundFlow.afterRound(10, 6, 5, 5, true));
        assertEquals(RoundFlow.Next.MATCH_END,
                RoundFlow.afterRound(11, 6, 6, 5, true));
    }
}
