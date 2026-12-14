package io.mczju.mcgo.game;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 隐身粒子只在位移时生成；静止/只转视角不生成。 */
class InvisibilityParticlesTest {

    @Test
    void 静止和转视角不算移动() {
        Location a = new Location(null, 0, 64, 0, 0, 0);
        Location still = new Location(null, 0, 64, 0, 90, 45);
        assertFalse(InvisibilityParticles.moved(a, still));
    }

    @Test
    void 位移超过阈值才生成粒子() {
        Location a = new Location(null, 0, 64, 0);
        Location tiny = new Location(null, 0.05, 64, 0);
        Location moved = new Location(null, 0.2, 64, 0);
        assertFalse(InvisibilityParticles.moved(a, tiny));
        assertTrue(InvisibilityParticles.moved(a, moved));
    }
}
