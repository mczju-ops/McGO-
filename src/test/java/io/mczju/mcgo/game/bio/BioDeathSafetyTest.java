package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 2026-12-13 实机崩溃回归：
 * 僵尸被小刀击杀时，onBioDeath → clearOnDeath → setHealth 再次触发 PlayerDeathEvent，
 * 形成递归直到 StackOverflow。死亡回调里禁止 setHealth。
 */
class BioDeathSafetyTest {

    @Test
    void clearOnDeathDoesNotWriteHealth() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/io/mczju/mcgo/game/bio/ZombieSkillService.java"));
        int start = source.indexOf("public void clearOnDeath");
        int end = source.indexOf("public void restore", start);
        assertTrue(start >= 0 && end > start, "找不到 clearOnDeath 方法");
        String method = source.substring(start, end);
        assertFalse(method.contains("player.setHealth("),
                "clearOnDeath 不能调用 player.setHealth（会递归触发 PlayerDeathEvent）");
    }

    @Test
    void bioKitGuardsHealthWritesWhenDead() throws IOException {
        String pool = pool("io/mczju/mcgo/game/bio/BioKit.class");
        assertTrue(pool.contains("isDead"), "BioKit 的 setHealth 必须判 isDead");
    }

    private String pool(String resource) throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "缺少 class：" + resource);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
