package io.mczju.mcgo.combat;

import org.bukkit.util.Vector;

/** 纯函数：伤害、吸收、锥形判定；不碰 Bukkit 服务端，方便单测。 */
public final class CombatMath {

    private CombatMath() {
    }

    public static double damage(double base, double falloffMultiplier, double headshotMultiplier, boolean headshot) {
        double value = base * falloffMultiplier;
        if (headshot) {
            value *= headshotMultiplier;
        }
        return Math.max(0.0, value);
    }

    /**
     * 先扣吸收（护甲 II/III），再扣血。
     *
     * @return {@code [healthDamage, absorptionLeft]}
     */
    public static double[] applyAbsorption(double damage, double absorption) {
        double remaining = Math.max(0.0, damage);
        double absorbLeft = Math.max(0.0, absorption);
        if (absorbLeft > 0) {
            double absorbed = Math.min(absorbLeft, remaining);
            absorbLeft -= absorbed;
            remaining -= absorbed;
        }
        return new double[]{remaining, absorbLeft};
    }

    /** 目标是否落在以 {@code direction} 为中轴、半角 {@code angleDegrees/2} 的锥体内。 */
    public static boolean inCone(Vector eye, Vector direction, Vector target, double angleDegrees, double range) {
        Vector toTarget = target.clone().subtract(eye);
        double distance = toTarget.length();
        if (distance <= 0 || distance > range) {
            return false;
        }
        Vector normalized = direction.clone().normalize();
        double angle = normalized.angle(toTarget.clone().normalize());
        return angle <= Math.toRadians(angleDegrees / 2.0);
    }
}
