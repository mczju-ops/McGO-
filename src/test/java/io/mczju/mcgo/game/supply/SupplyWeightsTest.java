package io.mczju.mcgo.game.supply;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 补给权重：边界落在正确的档位。 */
class SupplyWeightsTest {

    private static final int[] WEIGHTS = {20, 20, 15, 10, 10, 15, 10};

    @Test
    void 总和正确() {
        assertEquals(100, SupplyWeights.total(WEIGHTS));
    }

    @Test
    void 边界落在对应下标() {
        assertEquals(0, SupplyWeights.pick(WEIGHTS, 0));
        assertEquals(0, SupplyWeights.pick(WEIGHTS, 19));
        assertEquals(1, SupplyWeights.pick(WEIGHTS, 20));
        assertEquals(2, SupplyWeights.pick(WEIGHTS, 40));
        assertEquals(5, SupplyWeights.pick(WEIGHTS, 80));
        assertEquals(6, SupplyWeights.pick(WEIGHTS, 99));
    }

    @Test
    void 越界取模不崩() {
        assertEquals(0, SupplyWeights.pick(WEIGHTS, 100));
        assertEquals(6, SupplyWeights.pick(WEIGHTS, 199));
    }

    @Test
    void 全零权重退化为第一个() {
        assertEquals(0, SupplyWeights.pick(new int[]{0, 0, 0}, 5));
    }
}
