package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuitRulesTest {

    @Test
    void emptyMatchAbortsFirst() {
        assertEquals(QuitRules.Decision.ABORT_MATCH,
                QuitRules.decide(0, true, true));
    }

    @Test
    void notRunningOrNotOnRosterDoesNothing() {
        assertEquals(QuitRules.Decision.NONE,
                QuitRules.decide(3, false, true));
        assertEquals(QuitRules.Decision.NONE,
                QuitRules.decide(3, true, false));
    }

    @Test
    void normalLeaveIsRemoveOnly() {
        assertEquals(QuitRules.Decision.REMOVE,
                QuitRules.decide(1, true, true));
    }
}
