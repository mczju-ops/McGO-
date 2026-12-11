package io.mczju.mcgo.weapon;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 开火减速只对突击步枪/机枪/Him-416c 生效。 */
class FireSlowdownTest {

    @Test
    void 突击步枪与机枪生效() {
        assertTrue(FireSlowdown.appliesTo("RIFLE", "kravager"));
        assertTrue(FireSlowdown.appliesTo("LMG", "mace1"));
        assertTrue(FireSlowdown.appliesTo("PISTOL", "him416c"));
    }

    @Test
    void 其它枪不生效() {
        assertFalse(FireSlowdown.appliesTo("PISTOL", "block19"));
        assertFalse(FireSlowdown.appliesTo("SMG", "creeper47"));
        assertFalse(FireSlowdown.appliesTo("SNIPER", "awither"));
        assertFalse(FireSlowdown.appliesTo("SHOTGUN", "magma1014"));
    }
}
