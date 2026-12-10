package io.mczju.mcgo.game.ghost;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 幽灵显形：只有受伤后 1 秒内显形；疾跑不显形（靠脚步/粒子暴露）。 */
class GhostRevealTest {

    @Test
    void 受伤后一秒内显形() {
        assertTrue(GhostReveal.shouldReveal(120, 100));
    }

    @Test
    void 一秒后恢复隐身() {
        assertFalse(GhostReveal.shouldReveal(100, 100));
        assertFalse(GhostReveal.shouldReveal(90, 100));
    }

    @Test
    void 从未受伤永远隐身() {
        assertFalse(GhostReveal.shouldReveal(0, 100));
    }
}
