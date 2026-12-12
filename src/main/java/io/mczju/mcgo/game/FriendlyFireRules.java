package io.mczju.mcgo.game;

/** 友伤开关判定（纯函数）：关闭后同队互不伤害。 */
public final class FriendlyFireRules {

    private FriendlyFireRules() {
    }

    public static boolean damageAllowed(boolean friendlyFire, boolean sameTeam) {
        return friendlyFire || !sameTeam;
    }

    /**
     * 生化阵营伤害：人类之间互不伤害；只要有一方是僵尸就放行。
     *
     * <p>僵尸对僵尸目前也放行（用户只点名“人类之间”），如要一并关闭改成
     * {@code attackerZombie != victimZombie} 即可。
     */
    public static boolean bioDamageAllowed(boolean attackerZombie, boolean victimZombie) {
        return attackerZombie || victimZombie;
    }
}
