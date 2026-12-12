package io.mczju.mcgo.game.bio;

/**
 * 进化触发纯函数（docs/design/14 §4.1）。
 *
 * <p>用户 2026-12-13 裁定：**每次感染都进化**，死亡清空。
 * 所以不判断「本回合是否已进化」，只判断「这一下是不是僵尸感染人类」。
 */
public final class BioEvolutionRules {

    private BioEvolutionRules() {
    }

    public static boolean shouldEvolve(boolean infectorIsZombie,
                                       boolean victimWasHuman,
                                       boolean samePlayer) {
        return infectorIsZombie && victimWasHuman && !samePlayer;
    }
}
