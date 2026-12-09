package io.mczju.mcgo.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrenadeMathTest {

    @Test
    void heDamageMatchesDesignTable() {
        assertEquals(30.0, GrenadeMath.heDamage(0.0), 0.0001);
        assertEquals(25.0, GrenadeMath.heDamage(1.0), 0.0001);
        assertEquals(20.0, GrenadeMath.heDamage(2.9), 0.0001);
        assertEquals(5.0, GrenadeMath.heDamage(5.0), 0.0001);
        assertEquals(0.0, GrenadeMath.heDamage(5.1), 0.0001);
    }

    @Test
    void flashDurationAndBackFacing() {
        assertEquals(30, GrenadeMath.flashDuration(0.0, 0));
        assertEquals(130, GrenadeMath.flashDuration(10.0, 0));
        assertEquals(60, GrenadeMath.flashDuration(3.0, 0));
        assertEquals(30, GrenadeMath.flashDuration(3.0, 180));
        assertEquals(0, GrenadeMath.flashDuration(10.1, 0));
    }
}
