package io.mczju.mcgo.game;

import io.mczju.mcgo.game.mode.Mode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamVoicePolicyTest {

    @Test
    void 只有爆破TDM幽灵使用队伍语音() {
        assertTrue(TeamVoicePolicy.usesTeamVoice(Mode.DEFUSE));
        assertTrue(TeamVoicePolicy.usesTeamVoice(Mode.TDM));
        assertTrue(TeamVoicePolicy.usesTeamVoice(Mode.GHOST));

        assertFalse(TeamVoicePolicy.usesTeamVoice(Mode.FFA));
        assertFalse(TeamVoicePolicy.usesTeamVoice(Mode.BIOCHEM));
    }

    @Test
    void 等待倒计时和已结束不接管() {
        for (Mode mode : Mode.values()) {
            assertFalse(TeamVoicePolicy.shouldSync(mode, MatchPhase.WAITING));
            assertFalse(TeamVoicePolicy.shouldSync(mode, MatchPhase.COUNTDOWN));
            assertFalse(TeamVoicePolicy.shouldSync(mode, MatchPhase.ENDED));
        }
    }

    @Test
    void 对局内阶段只对三个队伍模式生效() {
        MatchPhase[] inGame = {
                MatchPhase.PREP,
                MatchPhase.OVERTIME_PREP,
                MatchPhase.LIVE,
                MatchPhase.ROUND_END
        };
        for (Mode mode : Mode.values()) {
            for (MatchPhase phase : inGame) {
                assertEquals(TeamVoicePolicy.usesTeamVoice(mode),
                        TeamVoicePolicy.shouldSync(mode, phase));
            }
        }
    }
}
