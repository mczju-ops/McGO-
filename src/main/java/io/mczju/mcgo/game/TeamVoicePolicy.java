package io.mczju.mcgo.game;

import io.mczju.mcgo.game.mode.Mode;

/**
 * 队伍语音的纯规则：哪些模式、哪些阶段由 McGO 接管 SVC 语音组。
 *
 * <p>把规则抽出来是为了可单测，也避免 {@link MatchSession} 里散落
 * {@code isTdm() || isDefuse() || isGhost()} 这种容易漏改的判断。
 *
 * <p>产品口径（2026-12-11）：爆破、TDM、幽灵用红蓝队伍麦；FFA、生化不接管，
 * 继续走公共麦；等待区/倒计时/已结束也不接管。
 */
public final class TeamVoicePolicy {

    private TeamVoicePolicy() {
    }

    /** 只有红蓝队伍模式才用队伍麦；生化的“人类/僵尸”不算红蓝队伍。 */
    public static boolean usesTeamVoice(Mode mode) {
        return mode == Mode.DEFUSE || mode == Mode.TDM || mode == Mode.GHOST;
    }

    /** 对局内阶段：PREP / 加时 PREP / LIVE / ROUND_END；WAITING、COUNTDOWN、ENDED 不算。 */
    public static boolean isInGamePhase(MatchPhase phase) {
        return phase == MatchPhase.PREP
                || phase == MatchPhase.OVERTIME_PREP
                || phase == MatchPhase.LIVE
                || phase == MatchPhase.ROUND_END;
    }

    /** 当前是否应该同步语音组。 */
    public static boolean shouldSync(Mode mode, MatchPhase phase) {
        return usesTeamVoice(mode) && isInGamePhase(phase);
    }
}
