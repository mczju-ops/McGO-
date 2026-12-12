package io.mczju.mcgo.economy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoCoinRulesTest {

    @Test
    void matchRewardIsCompletePlusWin() {
        assertEquals(500, GoCoinRules.matchReward(false));
        assertEquals(1000, GoCoinRules.matchReward(true));
    }

    @Test
    void bioMatchRewardIsFixedThousand() {
        assertEquals(1000, GoCoinRules.BIO_MATCH_COMPLETE);
    }

    @Test
    void ffaRewardIsPerThreeMinutes() {
        assertEquals(0, GoCoinRules.ffaReward(0));
        assertEquals(100, GoCoinRules.ffaReward(1));
        assertEquals(600, GoCoinRules.ffaReward(6));
    }

    @Test
    void balanceIsCapped() {
        assertEquals(999_999, GoCoinRules.add(999_000, 5_000));
        assertEquals(0, GoCoinRules.add(-10, 0));
        assertEquals(5000, GoCoinRules.add(5000, -100));
    }

    @Test
    void zeroKillStreakBlocksAtThree() {
        assertFalse(GoCoinRules.zeroKillBlocks(2));
        assertTrue(GoCoinRules.zeroKillBlocks(3));
        assertTrue(GoCoinRules.zeroKillBlocks(4));
    }
}
