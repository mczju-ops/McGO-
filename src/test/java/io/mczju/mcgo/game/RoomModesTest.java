package io.mczju.mcgo.game;

import io.mczju.mcgo.game.mode.Mode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 模式白名单：CSV 解析 + 按点位的推导（docs/design/13 §2.1）。 */
class RoomModesTest {

    @Test
    void 只绑FFA点位的房间只能打FFA() {
        assertEquals(List.of(Mode.FFA), RoomModes.derive(false, false, true, false, false, false));
    }

    @Test
    void 红蓝点加包点推出TDM和爆破() {
        assertEquals(List.of(Mode.TDM, Mode.DEFUSE),
                RoomModes.derive(true, true, false, true, false, false));
    }

    @Test
    void 生化需要bio点且补给点至少五个() {
        assertFalse(RoomModes.derive(false, false, false, false, true, false).contains(Mode.BIOCHEM));
        assertTrue(RoomModes.derive(false, false, false, false, true, true).contains(Mode.BIOCHEM));
    }

    @Test
    void 幽灵需要红蓝加包点加补给() {
        assertEquals(List.of(Mode.TDM, Mode.DEFUSE, Mode.GHOST),
                RoomModes.derive(true, true, false, true, false, true));
    }

    @Test
    void 什么都绑不了时返回空() {
        assertTrue(RoomModes.derive(false, false, false, false, false, false).isEmpty());
    }

    @Test
    void 解析CSV时忽略空白与未知项() {
        assertEquals(List.of(Mode.FFA, Mode.TDM), RoomModes.parse(" FFA , tdm "));
        assertEquals(List.of(Mode.GHOST), RoomModes.parse("GHOST,BIOHAZARD"));
        assertEquals(List.of(Mode.FFA), RoomModes.parse("FFA,FFA"));
        assertTrue(RoomModes.parse("").isEmpty());
        assertTrue(RoomModes.parse(null).isEmpty());
    }
}
