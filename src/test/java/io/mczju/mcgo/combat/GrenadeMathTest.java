package io.mczju.mcgo.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrenadeMathTest {

    @Test
    void heDamageMatchesDesignTable() {
        assertEquals(60.0, GrenadeMath.heDamage(0.0), 0.0001);
        assertEquals(50.0, GrenadeMath.heDamage(1.0), 0.0001);
        assertEquals(40.0, GrenadeMath.heDamage(2.9), 0.0001);
        assertEquals(10.0, GrenadeMath.heDamage(5.0), 0.0001);
        assertEquals(0.0, GrenadeMath.heDamage(5.1), 0.0001);
    }

    @Test
    void flashDurationAndBackFacing() {
        assertEquals(160, GrenadeMath.flashDuration(0.0, 0));
        assertEquals(133, GrenadeMath.flashDuration(3.0, 0));
        assertEquals(70, GrenadeMath.flashDuration(10.0, 0));
        assertEquals(66, GrenadeMath.flashDuration(3.0, 180));
        assertEquals(30, GrenadeMath.flashDuration(16.0, 0));
        assertEquals(0, GrenadeMath.flashDuration(16.1, 0));
    }
}
