package io.mczju.mcgo.weapon;

/**
 * 小刀的面板数值与「为什么是这些数」。
 *
 * <p><b>坑（2026-12-11 实机踩到）：</b>给物品 {@code addAttributeModifier} 之后，材质自带的属性
 * **会整组被替换掉**，不是叠加。所以铁剑原本的 +6 攻击力、-2.4 攻速都不再存在，
 * 只剩「玩家基础 + 我们自己写的修饰符」：
 * <ul>
 *   <li>攻击力：玩家基础 1 → 想打 20 点就必须写 <b>+19</b>（写 +13 只有 14 点）；</li>
 *   <li>攻速：玩家基础 4.0 → 想保证 1.6 就必须写 <b>-2.4</b>（不写就是 4.0，砍得飞快）。</li>
 * </ul>
 * 不同皮肤材质（盾牌 4.0、斧 0.8…）在这个前提下没区别，因为我们把攻速显式钉死了。
 */
public final class KnifeStats {

    /** 玩家自身的基础攻击力（不带武器）。 */
    public static final double PLAYER_BASE_ATTACK_DAMAGE = 1.0;
    /** 目标：小刀一刀 20 点。 */
    public static final double TARGET_DAMAGE = 20.0;
    /** 需要写在物品上的攻击力修饰符。 */
    public static final double ATTACK_DAMAGE_MODIFIER = TARGET_DAMAGE - PLAYER_BASE_ATTACK_DAMAGE;

    /** 玩家自身的基础攻速。 */
    public static final double PLAYER_BASE_ATTACK_SPEED = 4.0;
    /** 目标：攻速 1.6（原版剑的攻速，满蓄力 0.625s）。 */
    public static final double TARGET_ATTACK_SPEED = 1.6;
    /** 需要写在物品上的攻速修饰符。 */
    public static final double ATTACK_SPEED_MODIFIER = TARGET_ATTACK_SPEED - PLAYER_BASE_ATTACK_SPEED;

    /** 跳劈倍率（原版暴击）。 */
    public static final double CRIT_MULTIPLIER = 1.5;

    private KnifeStats() {
    }

    /** 平砍伤害（满蓄力、无暴击）。 */
    public static double damage() {
        return PLAYER_BASE_ATTACK_DAMAGE + ATTACK_DAMAGE_MODIFIER;
    }

    /** 跳劈伤害（满蓄力 + 原版暴击）。 */
    public static double critDamage() {
        return damage() * CRIT_MULTIPLIER;
    }

    /** 满蓄力所需秒数（20 tick = 1 秒）。 */
    public static double fullChargeSeconds() {
        return 20.0 / TARGET_ATTACK_SPEED / 20.0;
    }
}
