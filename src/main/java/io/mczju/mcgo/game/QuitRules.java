package io.mczju.mcgo.game;

/**
 * 退出判负纯函数（ADR 0002 / {@code docs/design/02} §7.2）。
 *
 * <p>顺序：先判“本局已无真人→中止”，再判“对局未运行/不在名册→不处理”，
 * 最后才是“移除并检查某队是否走空”。
 */
public final class QuitRules {

    public enum Decision {
        /** 不做任何对局级处理。 */
        NONE,
        /** 本局已无真人：中止整局，不计胜负。 */
        ABORT_MATCH,
        /** 正常移除离开者；由调用方继续判断队伍是否走空。 */
        REMOVE
    }

    private QuitRules() {
    }

    public static Decision decide(int remainingRealPlayers, boolean matchRunning, boolean leaverOnRoster) {
        if (!matchRunning || !leaverOnRoster) {
            return Decision.NONE;
        }
        if (remainingRealPlayers <= 0) {
            return Decision.ABORT_MATCH;
        }
        return Decision.REMOVE;
    }
}
