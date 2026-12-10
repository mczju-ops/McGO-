package io.mczju.mcgo.game.bio;

/**
 * 暴走触发阈值（纯函数）。
 *
 * <p>规则：`存活人类 ≤ max(1, floor(开局人类 × 20%))`。
 * 用「≤」而不是草案的「<」：5 人房 floor(4×0.2)=0，严格小于永远不成立；
 * 改成 ≤ 后小房间自然退化成「最后 1 人暴走」。
 */
public final class BerserkRules {

    private BerserkRules() {
    }

    public static int threshold(int initialHumans) {
        if (initialHumans <= 0) {
            return 0;
        }
        return Math.max(1, (int) Math.floor(initialHumans * 0.2));
    }

    public static boolean shouldTrigger(int aliveHumans, int initialHumans) {
        if (aliveHumans <= 0 || initialHumans <= 0) {
            return false;
        }
        return aliveHumans <= threshold(initialHumans);
    }
}
