package io.mczju.mcgo.game.bio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BioEvolutionRulesTest {

    @Test
    void zombieInfectingHumanEvolvesEveryTime() {
        assertTrue(BioEvolutionRules.shouldEvolve(true, true, false));
    }

    @Test
    void environmentOrSamePlayerDoesNotEvolve() {
        assertFalse(BioEvolutionRules.shouldEvolve(false, true, false));
        assertFalse(BioEvolutionRules.shouldEvolve(true, false, false));
        assertFalse(BioEvolutionRules.shouldEvolve(true, true, true));
    }
}
