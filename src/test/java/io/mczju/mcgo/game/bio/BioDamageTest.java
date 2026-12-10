package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 致死判定必须把抗性算进去（否则开着暴走也会被一刀判成感染）。 */
class BioDamageTest {

    @Test
    void 抗性每级减两成() {
        assertEquals(20.0, BioDamage.afterResistance(20.0, -1), 0.0001);
        assertEquals(16.0, BioDamage.afterResistance(20.0, 0), 0.0001);
        assertEquals(4.0, BioDamage.afterResistance(20.0, 3), 0.0001);
        assertEquals(0.0, BioDamage.afterResistance(20.0, 4), 0.0001);
    }

    @Test
    void 满血人类没抗性会被一刀判死() {
        assertTrue(BioDamage.lethal(20.0, 20.0, 0.0, -1));
    }

    @Test
    void 暴走抗性四后同一刀不会判死() {
        assertFalse(BioDamage.lethal(20.0, 20.0, 0.0, 3));
    }

    @Test
    void 吸收先扣再比较() {
        assertFalse(BioDamage.lethal(20.0, 20.0, 12.0, -1));
        assertFalse(BioDamage.lethal(20.0, 20.0, 12.0, 3));
    }
}
