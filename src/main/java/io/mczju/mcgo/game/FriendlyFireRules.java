package io.mczju.mcgo.game;

/** 友伤开关判定（纯函数）：关闭后同队互不伤害。 */
public final class FriendlyFireRules {

    private FriendlyFireRules() {
    }

    public static boolean damageAllowed(boolean friendlyFire, boolean sameTeam) {
        return friendlyFire || !sameTeam;
    }
}
