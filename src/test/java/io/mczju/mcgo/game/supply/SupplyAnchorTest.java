package io.mczju.mcgo.game.supply;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 补给箱锚点：实体放在方块最小角、拾取只认脚下那一格。 */
class SupplyAnchorTest {

    @Test
    void 方块中心的绑定点换算成最小角() {
        // BindingCommands.center() 存的是 blockX+0.5 / y / blockZ+0.5
        assertArrayEquals(new int[]{105, 64, 210}, SupplyAnchor.cornerOf(105.5, 64.0, 210.5));
        assertArrayEquals(new int[]{-6, 63, -1}, SupplyAnchor.cornerOf(-5.5, 63.0, -0.5));
    }

    @Test
    void 踩在那一格才算拾取() {
        assertTrue(SupplyAnchor.isStandingOn(105.2, 64.0, 210.8, 105, 64, 210));
        assertTrue(SupplyAnchor.isStandingOn(105.99, 64.0, 210.01, 105, 64, 210));
    }

    @Test
    void 踩在隔壁一格不拾取() {
        assertFalse(SupplyAnchor.isStandingOn(106.2, 64.0, 210.8, 105, 64, 210));
        assertFalse(SupplyAnchor.isStandingOn(105.2, 65.4, 210.8, 105, 64, 210));
    }
}
