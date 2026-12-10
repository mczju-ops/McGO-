package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tab 列对齐：中文按 2 个半角、数字右对齐。 */
class TabColumnsTest {

    @Test
    void 中文按两格算英文按一格() {
        assertEquals(5, TabColumns.displayWidth("玩家A"));
        assertEquals(4, TabColumns.displayWidth("abcd"));
        assertEquals(0, TabColumns.displayWidth(""));
    }

    @Test
    void 名字补空格到固定宽度() {
        String padded = TabColumns.padName("玩家A", 10);
        assertEquals("玩家A" + " ".repeat(5), padded);
        // 超长不截断
        assertEquals("玩家玩家玩家", TabColumns.padName("玩家玩家玩家", 4));
    }

    @Test
    void 数字与排名右对齐() {
        assertEquals("  12", TabColumns.number(12, 4));
        assertEquals("9999", TabColumns.number(9999, 4));
        assertEquals(" 9999", TabColumns.number(9999, 5));
        assertEquals("  #3", TabColumns.rank(3));
        assertEquals(" #12", TabColumns.rank(12));
    }
}
