package io.mczju.mcgo.game.ghost;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 幽灵显形：疾跑必显形；受伤后 1 秒内显形；之后恢复隐身。 */
class GhostRevealTest {

    @Test
    void 疾跑立刻显形() {
        assertTrue(GhostReveal.shouldReveal(true, 0, 100));
    }

    @Test
    void 受伤后一秒内显形() {
        assertTrue(GhostReveal.shouldReveal(false, 120, 100));
    }

    @Test
    void 一秒后恢复隐身() {
        assertFalse(GhostReveal.shouldReveal(false, 100, 100));
        assertFalse(GhostReveal.shouldReveal(false, 90, 100));
    }
}
