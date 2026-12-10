package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 暴走阈值：20%、至少 1、小房间退化为「最后 1 人」。 */
class BerserkRulesTest {

    @Test
    void 十六人局剩三人触发() {
        assertEquals(3, BerserkRules.threshold(16));
        assertFalse(BerserkRules.shouldTrigger(4, 16));
        assertTrue(BerserkRules.shouldTrigger(3, 16));
    }

    @Test
    void 四人局剩最后一人触发() {
        assertEquals(1, BerserkRules.threshold(4));
        assertFalse(BerserkRules.shouldTrigger(2, 4));
        assertTrue(BerserkRules.shouldTrigger(1, 4));
    }

    @Test
    void 全员存活不触发() {
        assertFalse(BerserkRules.shouldTrigger(16, 16));
        assertFalse(BerserkRules.shouldTrigger(4, 4));
    }

    @Test
    void 无人或异常输入不触发() {
        assertFalse(BerserkRules.shouldTrigger(0, 16));
        assertFalse(BerserkRules.shouldTrigger(3, 0));
        assertEquals(0, BerserkRules.threshold(0));
    }
}
