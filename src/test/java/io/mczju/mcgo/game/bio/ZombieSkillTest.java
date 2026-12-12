package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZombieSkillTest {

    @Test
    void idsAreUniqueAndComplete() {
        Set<String> ids = new HashSet<>();
        for (ZombieSkill skill : ZombieSkill.values()) {
            assertTrue(ids.add(skill.id()), "重复 id：" + skill.id());
            assertNotNull(skill.roleName());
            assertNotNull(skill.displayName());
            assertNotNull(skill.chestColor());
            assertNotNull(skill.icon());
            assertTrue(skill.cooldownSeconds() > 0);
        }
        assertEquals(9, ZombieSkill.values().length);
    }

    @Test
    void defaultUnlockedAndPaidSetsMatchSpec() {
        Set<String> defaults = new HashSet<>();
        Set<String> paid = new HashSet<>();
        for (ZombieSkill skill : ZombieSkill.values()) {
            if (skill.defaultUnlocked()) {
                defaults.add(skill.id());
                assertEquals(0, skill.price());
            } else {
                paid.add(skill.id());
                assertEquals(1000, skill.price());
            }
        }
        assertEquals(Set.of("berserk", "flash", "smoke", "poison"), defaults);
        assertEquals(Set.of("grenade", "disguise", "leap", "regen", "harden"), paid);
    }

    @Test
    void cooldownsMatchDesign() {
        assertEquals(20, ZombieSkill.GRENADE.cooldownSeconds());
        assertEquals(20, ZombieSkill.FLASH.cooldownSeconds());
        assertEquals(20, ZombieSkill.SMOKE.cooldownSeconds());
        assertEquals(20, ZombieSkill.POISON.cooldownSeconds());
        assertEquals(30, ZombieSkill.BERSERK.cooldownSeconds());
        assertEquals(30, ZombieSkill.REGEN.cooldownSeconds());
        assertEquals(30, ZombieSkill.HARDEN.cooldownSeconds());
        assertEquals(40, ZombieSkill.DISGUISE.cooldownSeconds());
        assertEquals(40, ZombieSkill.LEAP.cooldownSeconds());
    }

    @Test
    void lookupFallsBackToBerserk() {
        assertNull(ZombieSkill.byId("nope"));
        assertEquals(ZombieSkill.BERSERK, ZombieSkill.byIdOrDefault(null));
        assertEquals(ZombieSkill.BERSERK, ZombieSkill.byIdOrDefault("nope"));
        assertEquals(ZombieSkill.REGEN, ZombieSkill.byIdOrDefault("REGEN"));
        assertFalse(ZombieSkill.REGEN.defaultUnlocked());
    }
}
