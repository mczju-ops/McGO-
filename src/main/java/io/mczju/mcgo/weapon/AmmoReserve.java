package io.mczju.mcgo.weapon;

/**
 * 幽灵模式的备弹/总弹量规则（纯函数）。
 *
 * <p>幽灵模式每把枪的总弹量默认 = 弹匣 × {@link #GHOST_TOTAL_MAGAZINES}（装填 1 匣 + 备弹 2 匣）；
 * weapons.yml 可用 {@code ghost-total-ammo} 指定绝对总弹量（Nether = 200，即没有备弹）。
 * 创建枪时把备弹写进物品 PDC，换弹时按缺口扣。没有备弹 PDC 的枪保持无限换弹，
 * 所以其他模式完全不受影响。
 */
public final class AmmoReserve {

    /** 幽灵模式每把枪的总弹量默认 = 弹匣 × 该值（装填 1 匣 + 备弹 2 匣）。 */
    public static final int GHOST_TOTAL_MAGAZINES = 3;

    private AmmoReserve() {
    }

    /**
     * 幽灵枪创建时的初始备弹。
     *
     * @param ghostTotalAmmo weapons.yml 的 {@code ghost-total-ammo}；0 = 按弹匣 × 3 计算，
     *                       大于 0 时用绝对总弹量（Nether = 200 → 没有备弹）
     */
    public static int ghostInitial(int magazine, int ghostTotalAmmo) {
        int total = ghostTotalAmmo > 0 ? ghostTotalAmmo : magazine * GHOST_TOTAL_MAGAZINES;
        return Math.max(0, total - magazine);
    }

    /**
     * 本次换弹能装填多少发。
     *
     * @param reserve       备弹；负数表示无限备弹（非幽灵模式）
     * @param shellByShell  是否逐发装填
     */
    public static int load(int magazine, int ammo, int reserve, boolean shellByShell) {
        int missing = shellByShell ? 1 : Math.max(0, magazine - ammo);
        if (reserve < 0) {
            return missing;
        }
        return Math.min(missing, Math.max(0, reserve));
    }
}
