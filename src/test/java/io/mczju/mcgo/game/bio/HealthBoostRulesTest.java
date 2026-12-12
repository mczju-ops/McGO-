package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HealthBoostRulesTest {

    @Test
    void healthBoostVAddsTwenty() {
        assertEquals(4, HealthBoostRules.AMPLIFIER);
        assertEquals(20.0, HealthBoostRules.BONUS_HEALTH, 0.0001);
        assertEquals(40.0, HealthBoostRules.MAX_HEALTH, 0.0001);
    }

    @Test
    void lowHealthIsThirtyPercent() {
        assertEquals(12.0, HealthBoostRules.lowHealthThreshold(40.0), 0.0001);
        assertTrue(HealthBoostRules.isLowHealth(12.0, 40.0));
        assertFalse(HealthBoostRules.isLowHealth(12.1, 40.0));
    }
}
