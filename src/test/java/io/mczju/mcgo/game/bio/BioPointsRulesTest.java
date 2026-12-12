package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BioPointsRulesTest {

    @Test
    void humanWinOnlyHumansGetPoint() {
        assertTrue(BioPointsRules.getsRoundPoint(true, false, false, true));
        assertFalse(BioPointsRules.getsRoundPoint(true, true, false, true));
        assertFalse(BioPointsRules.getsRoundPoint(true, true, true, true));
    }

    @Test
    void zombieWinEvenEliminatedZombieGetsPoint() {
        assertTrue(BioPointsRules.getsRoundPoint(false, true, false, true));
        assertTrue(BioPointsRules.getsRoundPoint(false, true, true, true));
        assertFalse(BioPointsRules.getsRoundPoint(false, false, false, true));
    }

    @Test
    void spectatorWhoNeverEnteredGetsNothing() {
        assertFalse(BioPointsRules.getsRoundPoint(true, false, false, false));
        assertFalse(BioPointsRules.getsRoundPoint(false, true, false, false));
    }
}
