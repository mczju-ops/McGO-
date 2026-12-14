package io.mczju.mcgo.weapon;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 枪械命中减速默认值：1 秒缓慢 III，并限制异常配置。 */
class HitSlowTest {

    @Test
    void 默认一秒缓慢三() {
        assertEquals(20, HitSlow.DEFAULT_TICKS);
        assertEquals(2, HitSlow.DEFAULT_AMPLIFIER);
    }

    @Test
    void 配置范围归一() {
        assertEquals(0, HitSlow.clampTicks(-1));
        assertEquals(HitSlow.MAX_TICKS, HitSlow.clampTicks(999));
        assertEquals(0, HitSlow.clampAmplifier(-1));
        assertEquals(HitSlow.MAX_AMPLIFIER, HitSlow.clampAmplifier(99));
    }
}
