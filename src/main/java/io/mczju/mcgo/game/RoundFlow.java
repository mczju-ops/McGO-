package io.mczju.mcgo.game;

/**
 * 爆破回合流转纯函数。
 *
 * <p>与 {@code docs/design/02} §5.1/§5.7/§5.8 同步：
 * 每半场 {@code winRounds-1} 回合；双方各 {@code winRounds-1} 胜进入 1 局加时；
 * 先到 {@code winRounds} 胜或打完总回合即结束。
 */
public final class RoundFlow {

    public enum Next {
        /** 还有下一回合。 */
        NEXT_ROUND,
        /** 刚打完上半场，进入半场交换。 */
        HALF_SWAP,
        /** 双方各差一胜，进入加时准备。 */
        OVERTIME,
        /** 有一方达到获胜局数（或总回合耗尽）。 */
        MATCH_END
    }

    private RoundFlow() {
    }

    public static Next afterRound(int roundNumber, int winRounds, int redWins, int blueWins, boolean halfSwapped) {
        int totalRounds = winRounds * 2 - 1;
        if (redWins >= winRounds || blueWins >= winRounds || roundNumber >= totalRounds) {
            return Next.MATCH_END;
        }
        if (!halfSwapped && roundNumber == winRounds - 1) {
            return Next.HALF_SWAP;
        }
        if (roundNumber == totalRounds - 1 && redWins == blueWins) {
            return Next.OVERTIME;
        }
        return Next.NEXT_ROUND;
    }
}
