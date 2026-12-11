package io.mczju.mcgo.weapon;

/**
 * 开枪时的移动减速规则（纯函数）。
 *
 * <p>用户 2026-12-11 要求：Him-416c、突击步枪（RIFLE）和机枪（LMG）开火时降低移速；
 * 手枪/冲锋枪/狙击/霰弹保持原样。用「开火后短暂减速、持续开火持续刷新」模拟压枪时的步伐沉重感。
 */
public final class FireSlowdown {

    /** 减速持续 tick（0.3 秒），持续开火会被每发刷新。 */
    public static final int SLOW_TICKS = 6;
    /** 移速倍率：-30%。 */
    public static final double MULTIPLIER = -0.30;

    private FireSlowdown() {
    }

    public static boolean appliesTo(String category, String weaponId) {
        if ("him416c".equalsIgnoreCase(weaponId)) {
            return true;
        }
        return "RIFLE".equalsIgnoreCase(category) || "LMG".equalsIgnoreCase(category);
    }
}
