package io.mczju.mcgo.weapon;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 幽灵备弹：换弹装填量与总弹量口径。 */
class AmmoReserveTest {

    @Test
    void 无限备弹时补满弹匣() {
        assertEquals(10, AmmoReserve.load(30, 20, -1, false));
        assertEquals(1, AmmoReserve.load(8, 7, -1, true));
    }

    @Test
    void 有限备弹按缺口扣() {
        assertEquals(5, AmmoReserve.load(30, 20, 5, false));
        assertEquals(1, AmmoReserve.load(8, 7, 3, true));
    }

    @Test
    void 备弹不足时只装剩下的() {
        assertEquals(5, AmmoReserve.load(30, 20, 5, false));
        assertEquals(0, AmmoReserve.load(30, 20, 0, false));
    }

    @Test
    void 满弹匣没有可装填量() {
        assertEquals(0, AmmoReserve.load(30, 30, 5, false));
    }

    @Test
    void 幽灵初始备弹默认两个备弹匣() {
        assertEquals(60, AmmoReserve.ghostInitial(30, 0));
        assertEquals(32, AmmoReserve.ghostInitial(16, 0));
        assertEquals(10, AmmoReserve.ghostInitial(5, 0));
    }

    @Test
    void 幽灵绝对总弹量覆盖默认() {
        // Nether：总弹量固定 200 = 一个弹匣，没有备弹。
        assertEquals(0, AmmoReserve.ghostInitial(200, 200));
        assertEquals(0, AmmoReserve.ghostInitial(30, 30));
        assertEquals(30, AmmoReserve.ghostInitial(30, 60));
    }
}
