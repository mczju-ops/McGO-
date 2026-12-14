package io.mczju.mcgo.game;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void 粒子频率约为原来的四分之一且蹲下更少() {
        assertEquals(20, InvisibilityParticles.GHOST_INTERVAL_TICKS);
        assertEquals(80, InvisibilityParticles.SHADOW_INTERVAL_TICKS);
        assertEquals(20, InvisibilityParticles.intervalTicks(false, false));
        assertEquals(80, InvisibilityParticles.intervalTicks(true, false));
        assertEquals(40, InvisibilityParticles.intervalTicks(false, true));
        assertEquals(160, InvisibilityParticles.intervalTicks(true, true));
    }
}
