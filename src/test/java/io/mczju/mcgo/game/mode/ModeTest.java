package io.mczju.mcgo.game.mode;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mode 的解析与语义（1.1 / 0011）。 */
class ModeTest {

    @Test
    void 五种模式都能从房间字符串解析() {
        assertEquals(Mode.FFA, Mode.fromRoomValue("FFA"));
        assertEquals(Mode.TDM, Mode.fromRoomValue("TDM"));
        assertEquals(Mode.DEFUSE, Mode.fromRoomValue("DEFUSE"));
        assertEquals(Mode.BIOCHEM, Mode.fromRoomValue("BIOCHEM"));
        assertEquals(Mode.GHOST, Mode.fromRoomValue("GHOST"));
    }

    @Test
    void 解析忽略大小写与首尾空格() {
        assertEquals(Mode.FFA, Mode.fromRoomValue(" ffa "));
        assertEquals(Mode.DEFUSE, Mode.fromRoomValue("defuse"));
        assertEquals(Mode.GHOST, Mode.fromRoomValue("Ghost"));
    }

    @Test
    void 未知或空模式直接抛错而不是静默落回TDM() {
        assertThrows(IllegalArgumentException.class, () -> Mode.fromRoomValue("BIOHAZARD"));
        assertThrows(IllegalArgumentException.class, () -> Mode.fromRoomValue(""));
        assertThrows(IllegalArgumentException.class, () -> Mode.fromRoomValue("   "));
        assertThrows(IllegalArgumentException.class, () -> Mode.fromRoomValue(null));
    }

    @Test
    void 宽容版只在脏数据上返回兜底值() {
        assertEquals(Mode.TDM, Mode.fromRoomValueOrDefault("BIOHAZARD", Mode.TDM));
        assertEquals(Mode.GHOST, Mode.fromRoomValueOrDefault("GHOST", Mode.TDM));
    }

    @Test
    void 购买口径与回合概念() {
        assertEquals(Mode.BuyPolicy.FREE, Mode.FFA.buyPolicy());
        assertEquals(Mode.BuyPolicy.FREE, Mode.TDM.buyPolicy());
        assertEquals(Mode.BuyPolicy.ROUND_ECONOMY, Mode.DEFUSE.buyPolicy());
        assertEquals(Mode.BuyPolicy.BUDGET, Mode.BIOCHEM.buyPolicy());
        assertEquals(Mode.BuyPolicy.NONE, Mode.GHOST.buyPolicy());

        assertFalse(Mode.FFA.roundBased());
        assertFalse(Mode.TDM.roundBased());
        assertTrue(Mode.DEFUSE.roundBased());
        assertTrue(Mode.BIOCHEM.roundBased());
        assertTrue(Mode.GHOST.roundBased());
    }

    @Test
    void 人数上限与队伍语义() {
        assertEquals(20, Mode.FFA.maxPlayers());
        assertEquals(20, Mode.TDM.maxPlayers());
        assertEquals(10, Mode.TDM.maxPlayersPerTeam());
        // 2026-12-12：爆破/幽灵取消 10 人限制，恢复到 20 人 / 每队 10。
        assertEquals(20, Mode.DEFUSE.maxPlayers());
        assertEquals(10, Mode.DEFUSE.maxPlayersPerTeam());
        assertEquals(20, Mode.BIOCHEM.maxPlayers());
        assertEquals(20, Mode.GHOST.maxPlayers());
        assertEquals(10, Mode.GHOST.maxPlayersPerTeam());
        assertFalse(Mode.BIOCHEM.teamBased());
        assertTrue(Mode.TDM.teamBased());
    }
}
