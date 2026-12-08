package io.mczju.mcgo.combat;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatMathTest {

    @Test
    void headshotMultipliesAfterFalloff() {
        assertEquals(5.6, CombatMath.damage(4.0, 0.7, 2.0, true), 0.0001);
        assertEquals(2.8, CombatMath.damage(4.0, 0.7, 2.0, false), 0.0001);
    }

    @Test
    void absorptionEatsDamageFirst() {
        double[] result = CombatMath.applyAbsorption(10.0, 8.0);
        assertEquals(2.0, result[0], 0.0001);
        assertEquals(0.0, result[1], 0.0001);
    }

    @Test
    void absorptionCanFullyAbsorb() {
        double[] result = CombatMath.applyAbsorption(5.0, 8.0);
        assertEquals(0.0, result[0], 0.0001);
        assertEquals(3.0, result[1], 0.0001);
    }

    @Test
    void coneChecksRangeAndAngle() {
        Vector eye = new Vector(0, 0, 0);
        Vector direction = new Vector(1, 0, 0);
        assertTrue(CombatMath.inCone(eye, direction, new Vector(4, 0, 0), 60, 8));
        assertFalse(CombatMath.inCone(eye, direction, new Vector(9, 0, 0), 60, 8));
        // 45° 超出 60° 锥的半角 30°
        assertFalse(CombatMath.inCone(eye, direction, new Vector(4, 4, 0), 60, 8));
        // 约 26.6°，在 30° 内
        assertTrue(CombatMath.inCone(eye, direction, new Vector(4, 2, 0), 60, 8));
    }
}
