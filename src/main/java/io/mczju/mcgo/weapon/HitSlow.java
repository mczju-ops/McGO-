package io.mczju.mcgo.weapon;

/**
 * 枪械命中减速的默认值与安全区间。
 *
 * <p>2026-12-14 用户裁定：被枪械命中的目标获得 **1 秒缓慢 II**（Potion SLOWNESS，
 * amplifier 1 = 缓慢 II）。命中即刷新，包含友伤目标、幽灵和生化目标；硬化只免疫击退。
 */
public final class HitSlow {

    /** 默认 1 秒（20 tick）。 */
    public static final int DEFAULT_TICKS = 20;
    /** 默认缓慢 II（amplifier 1）。 */
    public static final int DEFAULT_AMPLIFIER = 1;
    /** 最长 10 秒，防止误配导致永久减速。 */
    public static final int MAX_TICKS = 200;
    /** 原版缓慢最高 IV；这里限制到 IV，避免异常等级。 */
    public static final int MAX_AMPLIFIER = 4;

    private HitSlow() {
    }

    public static int clampTicks(int raw) {
        return Math.max(0, Math.min(MAX_TICKS, raw));
    }

    public static int clampAmplifier(int raw) {
        return Math.max(0, Math.min(MAX_AMPLIFIER, raw));
    }
}
