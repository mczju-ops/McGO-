package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 友伤关闭时同队互免，异队仍然可以打。 */
class FriendlyFireRulesTest {

    @Test
    void 友伤开启时同队也受伤() {
        assertTrue(FriendlyFireRules.damageAllowed(true, true));
        assertTrue(FriendlyFireRules.damageAllowed(true, false));
    }

    @Test
    void 友伤关闭时同队免疫() {
        assertFalse(FriendlyFireRules.damageAllowed(false, true));
        assertTrue(FriendlyFireRules.damageAllowed(false, false));
    }
}
