package io.mczju.mcgo.game.bio;

/**
 * 生命提升 V 的数值口径（docs/design/14 §6.5）。
 *
 * <p>用 {@code HEALTH_BOOST} amplifier 4 表达 +20 最大生命；**不补当前生命**。
 */
public final class HealthBoostRules {

    /** Health Boost V = amplifier 4。 */
    public static final int AMPLIFIER = 4;
    /** 每级 +4，V = +20。 */
    public static final double BONUS_HEALTH = 20.0;
    /** 基础 20 + 20 = 40。 */
    public static final double MAX_HEALTH = 40.0;
    /** 低血提示：最大生命的 30%（40 血时 12）。 */
    public static final double LOW_HEALTH_RATIO = 0.30;

    private HealthBoostRules() {
    }

    public static double lowHealthThreshold(double maxHealth) {
        return Math.max(1.0, maxHealth * LOW_HEALTH_RATIO);
    }

    public static boolean isLowHealth(double health, double maxHealth) {
        return maxHealth > 0 && health <= lowHealthThreshold(maxHealth);
    }
}
