package io.mczju.mcgo.game.supply;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 补给点抽样：不重复、数量受点位限制。 */
class SupplyPickerTest {

    @Test
    void 从二十个点里随机抽五个不重复() {
        List<Integer> picked = SupplyPicker.pickIndices(20, 5, new Random(42));
        assertEquals(5, picked.size());
        assertEquals(5, new HashSet<>(picked).size());
        assertTrue(picked.stream().allMatch(i -> i >= 0 && i < 20));
    }

    @Test
    void 点位不够时全给() {
        assertEquals(List.of(0, 1, 2), SupplyPicker.pickIndices(3, 5, new Random(7)));
    }

    @Test
    void 非法输入返回空() {
        assertTrue(SupplyPicker.pickIndices(0, 5).isEmpty());
        assertTrue(SupplyPicker.pickIndices(5, 0).isEmpty());
        assertTrue(SupplyPicker.pickIndices(-1, 5).isEmpty());
    }

    @Test
    void 结果升序便于按点位顺序生成() {
        List<Integer> picked = SupplyPicker.pickIndices(10, 4, new Random(1));
        for (int i = 1; i < picked.size(); i++) {
            assertTrue(picked.get(i - 1) < picked.get(i));
        }
    }
}
