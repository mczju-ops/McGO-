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

    @Test
    void 生化人类之间互不伤害() {
        assertFalse(FriendlyFireRules.bioDamageAllowed(false, false));
    }

    @Test
    void 生化人类与僵尸互相可以伤害() {
        assertTrue(FriendlyFireRules.bioDamageAllowed(false, true));
        assertTrue(FriendlyFireRules.bioDamageAllowed(true, false));
    }

    @Test
    void 生化石尸之间目前仍可伤害() {
        assertTrue(FriendlyFireRules.bioDamageAllowed(true, true));
    }
}
