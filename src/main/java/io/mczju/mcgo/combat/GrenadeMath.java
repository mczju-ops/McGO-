package io.mczju.mcgo.combat;

/**
 * 投掷物数值纯函数（与 {@code docs/design/06} §3 同步）。
 */
public final class GrenadeMath {

    public static final double HE_RADIUS = 5.0;
    public static final double FLASH_RADIUS = 16.0;

    private GrenadeMath() {
    }

    /**
     * 高爆伤害：基础公式翻倍，{@code 10 + 10 × (5 - 距离)}；5 格外 0。
     * 0 格 60、1 格 50、2 格 40、3 格 30、4 格 20、5 格 10。
     */
    public static double heDamage(double distance) {
        if (distance < 0 || distance > HE_RADIUS) {
            return 0.0;
        }
        int steps = (int) Math.floor(distance);
        return 10.0 + 10.0 * (5 - Math.min(5, steps));
    }

    /**
     * 闪光时长：贴脸最长 160t（8s），随距离线性衰减，16 格外无效。
     * 背对（视线与“玩家→爆点”夹角 &gt; 120°）减半。
     */
    public static int flashDuration(double distance, double angleToBlastDegrees) {
        if (distance < 0 || distance > FLASH_RADIUS) {
            return 0;
        }
        int duration = 160 - 9 * (int) Math.floor(distance);
        duration = Math.max(30, Math.min(160, duration));
        if (angleToBlastDegrees > 120.0) {
            duration = Math.max(0, duration / 2);
        }
        return duration;
    }
}
