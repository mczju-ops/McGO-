package io.mczju.mcgo.combat;

/**
 * 投掷物数值纯函数（与 {@code docs/design/06} §3 同步）。
 */
public final class GrenadeMath {

    public static final double HE_RADIUS = 5.0;
    public static final double FLASH_RADIUS = 10.0;

    private GrenadeMath() {
    }

    /**
     * 雷伤害：{@code 5 + 5 × (5 - 距离)}，距离向下取整；5 格外 0。
     * 0 格 30、1 格 25、2 格 20、3 格 15、4 格 10、5 格 5。
     */
    public static double heDamage(double distance) {
        if (distance < 0 || distance > HE_RADIUS) {
            return 0.0;
        }
        int steps = (int) Math.floor(distance);
        return 5.0 + 5.0 * (5 - Math.min(5, steps));
    }

    /**
     * 闪光时长：{@code 30 + 10 × floor(距离)} tick，10 格外 0，最长 130t；
     * 背对（视线与“玩家→爆点”夹角 &gt; 120°）减半。
     */
    public static int flashDuration(double distance, double angleToBlastDegrees) {
        if (distance < 0 || distance > FLASH_RADIUS) {
            return 0;
        }
        int duration = 30 + 10 * (int) Math.floor(distance);
        duration = Math.min(130, duration);
        if (angleToBlastDegrees > 120.0) {
            duration = Math.max(0, duration / 2);
        }
        return duration;
    }
}
