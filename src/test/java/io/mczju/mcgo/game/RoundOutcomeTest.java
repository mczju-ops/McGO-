package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoundOutcomeTest {

    @Test
    void bombExplosionBeatsEverything() {
        assertEquals(RoundOutcome.Outcome.ATTACKERS_WIN,
                RoundOutcome.decide(true, true, 0, 0, true, true));
    }

    @Test
    void defuseBeatsEliminationAndTime() {
        assertEquals(RoundOutcome.Outcome.DEFENDERS_WIN,
                RoundOutcome.decide(false, true, 0, 3, true, true));
    }

    @Test
    void defendersWipedMeansAttackersWin() {
        assertEquals(RoundOutcome.Outcome.ATTACKERS_WIN,
                RoundOutcome.decide(false, false, 2, 0, false, false));
    }

    @Test
    void attackersWipedBeforePlantMeansDefendersWin() {
        assertEquals(RoundOutcome.Outcome.DEFENDERS_WIN,
                RoundOutcome.decide(false, false, 0, 2, false, false));
    }

    @Test
    void attackersWipedAfterPlantDoesNotEndRound() {
        assertEquals(RoundOutcome.Outcome.NONE,
                RoundOutcome.decide(false, false, 0, 2, false, true));
    }

    @Test
    void timeExpiredWithoutPlantMeansDefendersWin() {
        assertEquals(RoundOutcome.Outcome.DEFENDERS_WIN,
                RoundOutcome.decide(false, false, 2, 2, true, false));
        assertEquals(RoundOutcome.Outcome.NONE,
                RoundOutcome.decide(false, false, 2, 2, true, true));
    }
}
