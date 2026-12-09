package io.mczju.mcgo.game;

/**
 * 局内经济公式（纯函数，与 {@code docs/design/07} §1 同步）。
 *
 * <p>奖励回合数每个半场从 1 开始；加时沿用下半场计数。
 * 所有值都带封顶，避免第 13 回合“输比赢赚”。
 */
public final class EconomyRules {

    public static final int START_COINS = 1000;
    public static final int MAX_COINS = 12000;

    private EconomyRules() {
    }

    public static int killReward(int rewardRound) {
        return Math.min(300, 100 + 50 * Math.max(0, rewardRound));
    }

    public static int winReward(int rewardRound) {
        return Math.min(3000, 1000 + 500 * Math.max(0, rewardRound));
    }

    public static int lossReward(int rewardRound) {
        return Math.min(1500, 500 + 250 * Math.max(0, rewardRound));
    }

    public static int plantReward(int rewardRound) {
        return Math.min(1500, 300 + 300 * Math.max(0, rewardRound));
    }

    public static int defuseReward(int rewardRound) {
        return plantReward(rewardRound);
    }

    public static int add(int current, int amount) {
        if (amount <= 0) {
            return current;
        }
        return Math.min(MAX_COINS, current + amount);
    }
}
