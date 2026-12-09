package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 防止有人把 MGC 默认死亡策略接回来：死亡必须放行，不能 setCancelled。 */
class DeathStrategyTest {

    @Test
    void deathStrategyDoesNotCancelDeath() throws IOException {
        String pool = pool("io/mczju/mcgo/game/McgoDeathStrategy.class");
        assertFalse(pool.contains("setCancelled"), "McgoDeathStrategy 不能取消 PlayerDeathEvent");
        assertTrue(pool.contains("onPlayerDeath"));
    }

    @Test
    void mcgoGameWiresCustomDeathStrategy() throws IOException {
        String pool = pool("io/mczju/mcgo/game/McGOGame.class");
        assertTrue(pool.contains("McgoDeathStrategy"));
    }

    private String pool(String resource) throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "缺少 class：" + resource);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
