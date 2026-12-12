package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EconomyRulesTest {

    @Test
    void killCapsAt300() {
        assertEquals(150, EconomyRules.killReward(1));
        assertEquals(300, EconomyRules.killReward(4));
        assertEquals(300, EconomyRules.killReward(9));
    }

    @Test
    void winLossCaps() {
        assertEquals(1500, EconomyRules.winReward(1));
        assertEquals(3000, EconomyRules.winReward(4));
        assertEquals(3000, EconomyRules.winReward(7));
        assertEquals(750, EconomyRules.lossReward(1));
        assertEquals(1500, EconomyRules.lossReward(4));
        assertEquals(1500, EconomyRules.lossReward(7));
    }

    @Test
    void plantAndDefuseCapAt1500() {
        assertEquals(600, EconomyRules.plantReward(1));
        assertEquals(1500, EconomyRules.plantReward(4));
        assertEquals(EconomyRules.plantReward(5), EconomyRules.defuseReward(5));
    }

    @Test
    void holdingCapIs12000() {
        assertEquals(12000, EconomyRules.add(11000, 5000));
        assertEquals(1000, EconomyRules.add(1000, 0));
    }

    @Test
    void comebackTriggersEveryThreeLosses() {
        assertEquals(3000, EconomyRules.COME_BACK_REWARD);
        assertEquals(false, EconomyRules.shouldComeback(2));
        assertEquals(true, EconomyRules.shouldComeback(3));
        assertEquals(false, EconomyRules.shouldComeback(4));
        assertEquals(true, EconomyRules.shouldComeback(6));
    }
}
