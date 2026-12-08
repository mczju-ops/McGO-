package io.mczju.mcgo.weapon;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FalloffProfileTest {

    private FalloffProfile near() {
        return FalloffProfile.of(List.of(
                Map.of("up-to", 8.0, "multiplier", 1.0),
                Map.of("up-to", 16.0, "multiplier", 0.7),
                Map.of("up-to", 24.0, "multiplier", 0.7),
                Map.of("up-to", 72.0, "multiplier", 0.4)
        ));
    }

    @Test
    void nearPresetIsStepped() {
        FalloffProfile profile = near();
        assertEquals(1.0, profile.multiplier(8.0), 0.0001);
        assertEquals(0.7, profile.multiplier(8.1), 0.0001);
        assertEquals(0.7, profile.multiplier(24.0), 0.0001);
        assertEquals(0.4, profile.multiplier(24.1), 0.0001);
    }

    @Test
    void beyondMaxIsZero() {
        assertEquals(0.0, near().multiplier(100.0), 0.0001);
    }
}
