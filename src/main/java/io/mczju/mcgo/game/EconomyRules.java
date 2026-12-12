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
    /** 连续 3 回合失败方的追赶资金。 */
    public static final int COMEBACK_REWARD = 3000;
    /** 兼容调用方命名；新代码统一用 {@link #COMEBACK_REWARD}。 */
    @Deprecated
    public static final int COME_BACK_REWARD = COMEBACK_REWARD;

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

    /** 连续失败 3、6、9… 回合时各触发一次；同一段 3 回合内不重复。 */
    public static boolean shouldComeback(int consecutiveLosses) {
        return consecutiveLosses > 0 && consecutiveLosses % 3 == 0;
    }

    public static int add(int current, int amount) {
        if (amount <= 0) {
            return current;
        }
        return Math.min(MAX_COINS, current + amount);
    }
}
