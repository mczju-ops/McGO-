package io.mczju.mcgo.player;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McGOPlayerDataTest {

    @Test
    void defaultsUnlockFourSkillsAndMigrateToV3() {
        McGOPlayerData data = new McGOPlayerData();
        data.ensureDefaults();
        assertTrue(data.unlockedZombieSkills.containsAll(
                List.of("berserk", "flash", "smoke", "poison")));
        assertEquals("berserk", data.selectedZombieSkill);
        assertEquals(3, data.dataVersion);
        assertFalse(data.bioStateDirty);
    }

    @Test
    void lockedSelectedFallsBackToBerserk() {
        McGOPlayerData data = new McGOPlayerData();
        data.ensureDefaults();
        data.selectedZombieSkill = "harden"; // 未购买
        data.ensureDefaults();
        assertEquals("berserk", data.selectedZombieSkill);
    }

    @Test
    void paidSelectionSurvivesWhenUnlocked() {
        McGOPlayerData data = new McGOPlayerData();
        data.ensureDefaults();
        data.unlockedZombieSkills.add("harden");
        data.selectedZombieSkill = "harden";
        data.ensureDefaults();
        assertEquals("harden", data.selectedZombieSkill);
    }
}
