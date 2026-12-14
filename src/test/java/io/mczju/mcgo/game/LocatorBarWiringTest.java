package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 定位栏关闭的接线守卫（08 §4.3、10 §10.4、ADR 0027）。
 *
 * <p>没有 Bukkit 运行时的单测只能做源码/接线守卫；真正的属性行为由测试服双客户端冒烟验证。
 */
class LocatorBarWiringTest {

    @Test
    void serviceZeroesBothWaypointAttributesWithTransientModifiers() throws IOException {
        String service = source("src/main/java/io/mczju/mcgo/game/LocatorBarService.java");
        assertTrue(service.contains("Attribute.WAYPOINT_RECEIVE_RANGE"));
        assertTrue(service.contains("Attribute.WAYPOINT_TRANSMIT_RANGE"));
        assertTrue(service.contains("addTransientModifier"));
        assertTrue(service.contains("MULTIPLY_SCALAR_1"));
        assertTrue(service.contains("HIDE_FACTOR = -1.0"));
        assertFalse(service.contains("setBaseValue("), "定位栏不能改 base value，否则会随 playerdata 残留");
        assertFalse(service.contains("addModifier("), "定位栏只能加 transient 修饰符，不能加 permanent 修饰符");
    }

    @Test
    void sessionHidesOnJoinAndRestoresOnLeaveAndStop() throws IOException {
        String session = source("src/main/java/io/mczju/mcgo/game/MatchSession.java");
        assertTrue(session.contains("this.setLocatorBarHidden(bukkitPlayer, true);"), "进房必须关闭定位栏");
        assertTrue(session.contains("this.setLocatorBarHidden(ext.player(), true);"), "开局必须再套用一次");
        assertTrue(count(session, "this.setLocatorBarHidden(player.player(), false);") >= 2,
                "onLeave 与 stop 都必须恢复定位栏");
        assertFalse(session.contains("setGameRule"), "不能用世界级 locator_bar 规则");
    }

    @Test
    void leavePathsAndPluginShutdownAreWired() throws IOException {
        String wait = source("src/main/java/io/mczju/mcgo/game/McgoWaitStrategy.java");
        String quit = source("src/main/java/io/mczju/mcgo/game/McgoQuitStrategy.java");
        String plugin = source("src/main/java/io/mczju/mcgo/McGOPlugin.java");
        assertTrue(wait.contains("locatorBar().restore("), "等待区离开必须恢复定位栏");
        assertTrue(quit.contains("locatorBar().restore("), "对局中退出必须恢复定位栏");
        assertTrue(plugin.contains("new LocatorBarService(this)"));
        assertTrue(plugin.contains("locatorBarService.shutdown()"), "关服/停用必须兜底还原");
        assertTrue(plugin.contains("public LocatorBarService locatorBar()"));
    }

    private String source(String path) throws IOException {
        return Files.readString(Path.of(path));
    }

    private int count(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }
}
